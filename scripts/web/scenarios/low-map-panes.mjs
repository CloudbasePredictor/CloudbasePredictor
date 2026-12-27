import { forecastUrl, hasMap, openWithFavorites, waitForForecastReady, waitForMap } from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import { MOCK_LOCATION, config } from "../lib/config.mjs";
import {
  SHIFT_KEY,
  clickControlWithMouse,
  clickPoint,
  elementCenter,
  evaluate,
  pressKey,
  resizeWindow,
  settleLayout,
  waitForExpression,
} from "../lib/page.mjs";

// The font size of the browser: its default, and 1.3 times that.
const FONT_SIZES = [16, 21];
// The map takes 200 px under the forecast, with its credits in one line and in two, and 214 px beside it.
const WINDOWS = [
  { width: 700, height: 590, map: [620, 200] },
  { width: 600, height: 600, map: [520, 202] },
  { width: 640, height: 360, map: [214, 360] },
];

/**
 * In the lowest and the narrowest map pane the close button of the map stays free and takes a click: with the map
 * turned, which adds the north button, with the card of a launch site, and at a larger font.
 */
export async function exerciseLowMapPanes(client, appUrl, apiMocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  // The forecast of the launch site beside the favorite.
  apiMocks.location = null;
  const layouts = [];
  for (const font of FONT_SIZES) {
    await client.send("Page.setFontSizes", { fontSizes: { standard: font, fixed: font } });
    for (const { width, height, map } of WINDOWS) {
      const label = `${width}x${height}, font ${font}`;
      await openWithFavorites(client, forecastUrl(appUrl, MOCK_LOCATION, "thermic"), { width, height });
      await resizeWindow(client, { width, height, mobile: false });
      await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, `forecast at ${label}`);
      if (!await hasMap(client)) await clickControlWithMouse(client, "Map", timeout);
      await waitForMap(client, `map at ${label}`);
      await waitForExpression(
        client,
        `document.querySelector(".cloudbase-launch-marker") !== null`,
        config.browser.mapMountTimeoutMillis,
        `launch site at ${label}`,
      );
      layouts.push(await checkCloseButton(client, label, { map, hasCard: false }));

      await evaluate(client, `document.querySelector(".maplibregl-canvas").focus()`);
      await pressKey(client, "ArrowLeft", 37, SHIFT_KEY);
      await waitForExpression(
        client,
        `document.querySelector(".cloudbase-map-north-reset").style.display === "flex"`,
        timeout,
        `north at ${label}`,
      );
      layouts.push(await checkCloseButton(client, `${label}, turned`, { map, hasCard: false }));

      await showLaunchSiteCard(client, label);
      layouts.push(await checkCloseButton(client, `${label}, turned with a card`, { map, hasCard: true }));
      await evaluate(client, `document.querySelector(".cloudbase-map-selection-close").click()`);
      await evaluate(client, `document.querySelector(".cloudbase-map-north-reset").click()`);
      await waitForExpression(
        client,
        `document.querySelector(".cloudbase-map-north-reset").style.display === "none"`,
        timeout,
        `back to north at ${label}`,
      );
      await showLaunchSiteCard(client, label);
      layouts.push(await checkCloseButton(client, `${label}, card`, { map, hasCard: true }));

      await clickPoint(client, await elementCenter(client, ".cloudbase-map-close"));
      const isClosed = await waitForExpression(
        client, `document.querySelector(".cloudbase-map-root") === null`, timeout, `closed map at ${label}`,
      ).then(() => true, () => false);
      check(`${label}: a click on the close button closes the map`, isClosed);
    }
  }
  return layouts;
}

async function showLaunchSiteCard(client, label) {
  await evaluate(client, `document.querySelector(".cloudbase-launch-marker").click()`);
  await waitForExpression(
    client,
    `document.querySelector(".cloudbase-map-selection-card")?.style.display === "flex"`,
    config.browser.interactionTimeoutMillis,
    `card at ${label}`,
  );
}

/** No other control lies over or under the close button, and without a card every map button is whole on the map. */
async function checkCloseButton(client, label, { map, hasCard }) {
  await settleLayout(client);
  const layout = await evaluate(client, `(() => {
    const box = (element) => {
      const { left, top, right, bottom } = element.getBoundingClientRect();
      return { left, top, right, bottom };
    };
    const root = box(document.querySelector(".cloudbase-map-root"));
    const close = document.querySelector(".cloudbase-map-close");
    const { left, top, right, bottom } = box(close);
    const points = [[0.5, 0.5], [0.5, 0.1], [0.5, 0.9], [0.1, 0.5], [0.9, 0.5]];
    const hits = points.map(([x, y]) =>
      close.contains(document.elementFromPoint(left + (right - left) * x, top + (bottom - top) * y)));
    const shown = (selector) => [...document.querySelectorAll(".cloudbase-map-root " + selector)]
      .filter((element) => element.getClientRects().length > 0)
      .map((element) => ({ name: element.className, ...box(element) }));
    const buttons = shown(".cloudbase-map-buttons button:not(.cloudbase-map-layer-option)");
    const others = [...buttons, ...shown(".cloudbase-map-search"), ...shown(".cloudbase-map-selection-card")];
    return {
      map: [Math.round(root.right - root.left), Math.round(root.bottom - root.top)],
      close: box(close),
      hits,
      covering: others.filter((other) =>
        other.left < right && other.right > left && other.top < bottom && other.bottom > top).map(({ name }) => name),
      buttons: buttons.map(({ name }) => name),
      outside: buttons.filter((button) => button.left < root.left || button.right > root.right ||
        button.top < root.top || button.bottom > root.bottom).map(({ name }) => name),
    };
  })()`);
  check(`${label}: the map pane is ${map.join("x")} px`, layout.map.join() === map.join(), layout.map.join("x"));
  check(
    `${label}: the close button of the map is free`,
    layout.hits.every(Boolean) && layout.covering.length === 0,
    JSON.stringify(layout),
  );
  if (!hasCard) {
    check(
      `${label}: the map buttons are whole on the map`,
      layout.outside.length === 0 && ["cloudbase-map-add-point", "cloudbase-map-layer-menu-button", "cloudbase-map-geolocate"]
        .every((name) => layout.buttons.some((shown) => shown.includes(name))),
      JSON.stringify(layout.outside),
    );
  }
  return { label, ...layout };
}
