import {
  exerciseMapLayers,
  findChart,
  forecastUrl,
  hasMap,
  mapBounds,
  openWithFavorites,
  waitForForecastReady,
  waitForMap,
} from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import {
  FORECAST_CAPTION,
  MOCK_LOCATION,
  NAVIGATION_NAMES,
  PANE_BORDER_WIDTH,
  PANE_CONTROL_NAMES,
  config,
} from "../lib/config.mjs";
import {
  accessibilitySnapshot,
  clickAccessibleControl,
  clickControlWithMouse,
  clickPoint,
  cutControls,
  dragMouse,
  evaluate,
  findAccessibleControl,
  findBounds,
  nodeBounds,
  resizeWindow,
  settleLayout,
  settledReading,
  waitForAccessibility,
  waitForAccessibleControl,
  waitForExpression,
} from "../lib/page.mjs";

export async function exercisePhoneLandscape(client, appUrl, apiMocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  const { rendererName } = config.browser.forecastModes.find(({ routeValue }) => routeValue === "thermic");
  const resize = (width, height) => resizeWindow(client, { width, height, mobile: true });
  const boundsOf = (name, find = findAccessibleControl) => findBounds(client, (nodes) => find(nodes, name));
  const results = [];
  await openWithFavorites(client, forecastUrl(appUrl, MOCK_LOCATION, "thermic"), { width: 640, height: 320 });
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast in phone landscape");
  for (const [width, height] of [[640, 320], [667, 375], [740, 360], [844, 390], [932, 430]]) {
    await resize(width, height);
    const label = `${width}x${height}`;
    const chart = await boundsOf(rendererName, findChart);
    check(`${label} chart gets the height`, chart !== null && chart.height >= height - 40, JSON.stringify(chart));
    const names = [...NAVIGATION_NAMES, "Refresh", "Edit favorite", "Open forecast help", "Forecast model: ICON Seamless"];
    const cut = await cutControls(client, names, { width, height });
    check(`${label} controls are whole and on screen`, cut.length === 0, cut.join("; "));
    results.push({ label, chart, cut });
  }

  const settled = (read) => settledReading(client, read);
  await resize(740, 480);
  const chartBelowHeader = await settled(() => boundsOf(rendererName, findChart));
  await resize(740, 479);
  const chartBesideControls = await settled(() => boundsOf(rendererName, findChart));
  check(
    "the controls stand beside the chart below 480 px of height only",
    chartBelowHeader?.x < 100 && chartBelowHeader.y > 40 && chartBesideControls?.x > 280 && chartBesideControls.y < 20,
    JSON.stringify({ chartBelowHeader, chartBesideControls }),
  );
  const navigationAt = async (width) => {
    await resize(width, 740);
    return settled(async () => {
      const nodes = await accessibilitySnapshot(client);
      return ["Map", "Open map"].filter((name) => findAccessibleControl(nodes, name) !== undefined).join(", ");
    });
  };
  const navigation = [await navigationAt(599), await navigationAt(600)];
  check(
    "the rail replaces the map button of the header from 600 px of width",
    navigation[0] === "Open map" && navigation[1] === "Map",
    JSON.stringify(navigation),
  );

  // Turning the phone must keep an open dialog, the open map, and the loaded forecast.
  await resize(360, 740);
  const requestsBefore = apiMocks.forecastRequests;
  await clickControlWithMouse(client, "Edit favorite", timeout);
  await waitForAccessibility(client, (nodes) => findAccessibleControl(nodes, "Cancel") !== undefined, timeout, "editor");
  await resize(740, 360);
  const cancel = await boundsOf("Cancel");
  check("an open dialog survives turning the phone", cancel !== null && cancel.y + cancel.height <= 360, JSON.stringify(cancel));
  if (cancel !== null) await clickControlWithMouse(client, "Cancel", timeout);
  check("a phone in landscape starts with the forecast alone", !await hasMap(client));
  await clickControlWithMouse(client, "Map", timeout);
  await waitForMap(client, "map beside the forecast in phone landscape");
  await settleLayout(client);
  const chartBesideMap = await boundsOf(rendererName, findChart);
  const map = await mapBounds(client);
  check(
    "740x360 open map leaves a readable chart",
    chartBesideMap?.height >= 270 && chartBesideMap.width >= 300 &&
      chartBesideMap.x + chartBesideMap.width <= map.x && map.width >= 200 && map.height === 360,
    JSON.stringify({ chartBesideMap, map }),
  );
  const caption = (await accessibilitySnapshot(client)).find((node) => FORECAST_CAPTION.test(node.name.trim()));
  const captionBounds = caption && await nodeBounds(client, caption.backendDOMNodeId);
  check(
    "740x360 open map leaves the source of the forecast in sight",
    captionBounds?.height >= 12 && captionBounds.x + captionBounds.width <= map.x,
    JSON.stringify({ captionBounds, map }),
  );
  const cutBesideMap = await cutControls(client, PANE_CONTROL_NAMES, { width: map.x, height: 360 });
  check("740x360 controls are whole beside the open map", cutBesideMap.length === 0, cutBesideMap.join("; "));
  const mapControls = await exerciseMapLayers(client);
  const narrowest = { x: map.x - PANE_BORDER_WIDTH / 2, y: 200 };
  await dragMouse(client, narrowest, { x: 735, y: 200 });
  await settleLayout(client);
  const narrowControls = await exerciseMapLayers(client);
  check("the narrowest map is 200 px wide", narrowControls.width === 200, JSON.stringify(narrowControls));
  await resize(360, 740);
  check("a phone in portrait shows the forecast alone", !await hasMap(client));
  await resize(740, 360);
  check("the map is back beside the forecast after turning the phone twice", await hasMap(client));
  check(
    "turning the phone does not load the forecast again",
    apiMocks.forecastRequests === requestsBefore,
    `${requestsBefore} -> ${apiMocks.forecastRequests} requests`,
  );

  await resize(640, 320);
  await clickControlWithMouse(client, "Settings", timeout);
  await waitForAccessibleControl(client, "Language option: Deutsch", timeout, "Settings beside the rail");
  // At the end of a scrolling page.
  await clickAccessibleControl(client, "About", timeout);
  await waitForAccessibleControl(client, "Source code on GitHub", timeout, "About beside the rail");
  await clickControlWithMouse(client, "Map", timeout);
  await waitForMap(client, "map beside the forecast after the settings");
  // The card of a launch site in the narrowest map: beside or below the buttons, never over them, and under the
  // search bar and the chips.
  await waitForExpression(client, `document.querySelector(".cloudbase-launch-marker") !== null`, timeout, "launch site");
  apiMocks.location = null;
  await evaluate(client, `document.querySelector(".cloudbase-launch-marker").click()`);
  await waitForExpression(
    client,
    `document.querySelector(".cloudbase-map-selection-card")?.style.display === "flex"`,
    timeout,
    "card of a launch site beside the forecast",
  );
  const beside = await evaluate(client, `(() => {
    const boundsOf = (name) => document.querySelector(".cloudbase-map-" + name).getBoundingClientRect();
    const card = boundsOf("selection-card");
    const covered = ["close", "geolocate", "add-point", "zoom-in", "zoom-out", "search", "chips"].filter((name) => {
      const button = boundsOf(name);
      return card.left < button.right && card.right > button.left && card.top < button.bottom && card.bottom > button.top;
    });
    return { left: card.left, right: card.right, height: card.height, map: boundsOf("root").left, covered };
  })()`);
  check(
    "640x320 selection card leaves the map buttons, the search bar and the chips free",
    beside.covered.length === 0 && beside.left >= beside.map && beside.height >= 60,
    JSON.stringify(beside),
  );
  await clickControlWithMouse(client, "Close forecast", timeout);
  await waitForExpression(
    client,
    `document.querySelector(".cloudbase-map-root")?.getBoundingClientRect().x === 80`,
    config.browser.mapMountTimeoutMillis,
    "map beside the rail",
  );
  check("Settings, About and Map open beside the rail", true);
  apiMocks.location = MOCK_LOCATION;
  await clickPoint(client, await evaluate(client, `(() => {
    const { x, y, width, height } = document.querySelector(".cloudbase-map-add-point").getBoundingClientRect();
    return { x: x + width / 2, y: y + height / 2 };
  })()`));
  const form = await evaluate(client, `(() => {
    const form = document.querySelector(".cloudbase-map-manual-form");
    form.scrollTop = form.scrollHeight;
    const { x, y, width, height } = form.querySelector(".cloudbase-map-manual-save").getBoundingClientRect();
    const hit = document.elementFromPoint(x + width / 2, y + height / 2);
    return { y, bottom: y + height, isHit: hit?.className === "cloudbase-map-manual-save" };
  })()`);
  check("640x320 manual location form can be saved", form.isHit && form.bottom <= 320, JSON.stringify(form));
  return { results, chartBesideMap, map };
}
