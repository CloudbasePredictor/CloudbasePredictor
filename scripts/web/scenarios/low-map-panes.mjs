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

// The map takes 200 px under the forecast, with its credits in one line and in two, and 214 px beside it. In the
// lowest of the narrow ones only the layers and Near me have room.
const WINDOWS = [
  { width: 700, height: 590, map: [620, 200] },
  { width: 600, height: 600, map: [520, 202] },
  { width: 640, height: 360, map: [214, 360] },
  { width: 640, height: 260, map: [214, 260], fonts: [21], isLowest: true },
  { width: 740, height: 330, fonts: [16] },
  { width: 844, height: 340, fonts: [16] },
  { width: 1100, height: 340, fonts: [16] },
  { width: 844, height: 390, fonts: [21] },
];

/** The buttons that every map pane shows. */
const LAST_BUTTONS = ["cloudbase-map-layer-menu-button", "cloudbase-map-geolocate"];

/**
 * In the lowest and the narrowest map pane the close button of the map stays free and takes a click: with the map
 * turned, which adds the north button, with the card of a launch site, and at a larger font. The menu of the layers
 * opens inside the pane and each of its layers can be chosen. [font] is the font size of the browser in px.
 */
export async function exerciseLowMapPanes(client, appUrl, apiMocks, font) {
  const timeout = config.browser.interactionTimeoutMillis;
  // The forecast of the launch site beside the favorite.
  apiMocks.location = null;
  const layouts = [];
  await client.send("Page.setFontSizes", { fontSizes: { standard: font, fixed: font } });
  for (const { width, height, map, isLowest = false } of WINDOWS.filter(({ fonts }) => !fonts || fonts.includes(font))) {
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
    layouts.push(await checkCloseButton(client, label, { map, isLowest, hasCard: false }));

    await evaluate(client, `document.querySelector(".maplibregl-canvas").focus()`);
    await pressKey(client, "ArrowLeft", 37, SHIFT_KEY);
    await waitForExpression(
      client,
      `document.querySelector(".cloudbase-map-north-reset").style.display === "flex"`,
      timeout,
      `north at ${label}`,
    );
    layouts.push(await checkCloseButton(client, `${label}, turned`, { map, isLowest, hasCard: false }));

    // The widest row of buttons.
    await checkLayerMenu(client, `${label}, turned`);

    await showLaunchSiteCard(client, label);
    layouts.push(await checkCloseButton(client, `${label}, turned with a card`, { map, isLowest, hasCard: true }));
    await evaluate(client, `document.querySelector(".cloudbase-map-selection-close").click()`);
    await evaluate(client, `document.querySelector(".cloudbase-map-north-reset").click()`);
    await waitForExpression(
      client,
      `document.querySelector(".cloudbase-map-north-reset").style.display === "none"`,
      timeout,
      `back to north at ${label}`,
    );
    await showLaunchSiteCard(client, label);
    const withCard = await checkCloseButton(client, `${label}, card`, { map, isLowest, hasCard: true });
    layouts.push(withCard);
    // On a narrow pane the buttons give way to the card.
    if (withCard.buttons.length > 0) await checkLayerMenu(client, `${label}, card`);

    await clickPoint(client, await elementCenter(client, ".cloudbase-map-close"));
    const isClosed = await waitForExpression(
      client, `document.querySelector(".cloudbase-map-root") === null`, timeout, `closed map at ${label}`,
    ).then(() => true, () => false);
    check(`${label}: a click on the close button closes the map`, isClosed);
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
async function checkCloseButton(client, label, { map, isLowest, hasCard }) {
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
      underSearch: buttons.filter((button) => shown(".cloudbase-map-search").some((search) =>
        button.left < search.right && button.right > search.left && button.top < search.bottom)).map(({ name }) => name),
      isCardCloseFree: shown(".cloudbase-map-selection-close").every(({ left, top, right, bottom }) =>
        points.every(([x, y]) => document.querySelector(".cloudbase-map-selection-close")
          .contains(document.elementFromPoint(left + (right - left) * x, top + (bottom - top) * y)))),
      buttons: buttons.map(({ name }) => name),
      outside: buttons.filter((button) => button.left < root.left || button.right > root.right ||
        button.top < root.top || button.bottom > root.bottom).map(({ name }) => name),
    };
  })()`);
  if (map) check(`${label}: the map pane is ${map.join("x")} px`, layout.map.join() === map.join(), layout.map.join("x"));
  check(
    `${label}: the close button of the map is free`,
    layout.hits.every(Boolean) && layout.covering.length === 0,
    JSON.stringify(layout),
  );
  check(`${label}: no map button lies under the search`, layout.underSearch.length === 0, JSON.stringify(layout));
  if (hasCard) {
    check(`${label}: the card's own close button takes a click`, layout.isCardCloseFree, JSON.stringify(layout));
  } else {
    const expected = isLowest ? LAST_BUTTONS : ["cloudbase-map-add-point", ...LAST_BUTTONS];
    check(
      `${label}: the map buttons are whole on the map`,
      layout.outside.length === 0 && expected.every((name) => layout.buttons.some((shown) => shown.includes(name))),
      JSON.stringify(layout.outside),
    );
  }
  return { label, ...layout };
}

/** Every layer of the menu is whole on the map, after a scroll of a menu higher than the pane, and takes a click. */
async function checkLayerMenu(client, label) {
  const count = await evaluate(client, `document.querySelectorAll(".cloudbase-map-layer-option").length`);
  const cut = [];
  const notChosen = [];
  // The last one is the first layer, which the next check starts with.
  for (let index = count - 1; index >= 0; index--) {
    await clickPoint(client, await elementCenter(client, ".cloudbase-map-layer-menu-button"));
    const option = await evaluate(client, `(() => {
      const option = document.querySelectorAll(".cloudbase-map-layer-option")[${index}];
      option.scrollIntoView({ block: "nearest" });
      const root = document.querySelector(".cloudbase-map-root").getBoundingClientRect();
      const { left, top, right, bottom } = option.getBoundingClientRect();
      const points = [[left + 4, top + 4], [right - 4, bottom - 4], [(left + right) / 2, (top + bottom) / 2]];
      return {
        name: option.textContent,
        x: (Math.max(left, root.left) + Math.min(right, root.right)) / 2,
        y: (top + bottom) / 2,
        isWhole: left >= root.left && right <= root.right && top >= root.top && bottom <= root.bottom &&
          points.every(([x, y]) => option.contains(document.elementFromPoint(x, y))),
      };
    })()`);
    if (!option.isWhole) cut.push(option.name);
    await clickPoint(client, option);
    const isChosen = await waitForExpression(
      client,
      `document.querySelector(".cloudbase-map-layer-option.active")?.textContent === ${JSON.stringify(option.name)} &&
        document.querySelector(".cloudbase-map-layer-menu").style.display === "none"`,
      3_000,
      `${option.name} at ${label}`,
    ).then(() => true, () => false);
    if (!isChosen) notChosen.push(option.name);
  }
  check(`${label}: every layer of the menu is whole on the map`, count === 4 && cut.length === 0, cut.join(", "));
  check(`${label}: every layer of the menu can be chosen`, notChosen.length === 0, notChosen.join(", "));
}
