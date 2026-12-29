import {
  chartBounds,
  findChart,
  forecastUrl,
  openMapPanel,
  openWithFavorites,
  userStateWith,
  waitForForecastReady,
} from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import { MOCK_FAVORITE, MOCK_LOCATION, PHONE_SIZE, config } from "../lib/config.mjs";
import {
  clickAccessibleControl,
  dragMouse,
  evaluate,
  sendTouch,
  waitForAccessibility,
  waitForBrowserPaint,
  waitForExpression,
} from "../lib/page.mjs";
import { isDark, readPixels } from "../lib/pixels.mjs";
import { delay, formatRatio } from "../lib/util.mjs";

// Opens the map under the chart with a real drag. The chart must shrink and end above the map, and
// the crosshair must be visible in the browser's pixels: Compose drew it below the HTML map before.
export async function exerciseForecastMapPanel(client, appUrl) {
  const timeout = config.browser.interactionTimeoutMillis;
  // Without launch sites, whose flags have dark pixels of their own near the crosshair.
  await openWithFavorites(
    client,
    forecastUrl(appUrl, MOCK_LOCATION, "thermic"),
    PHONE_SIZE,
    [MOCK_FAVORITE],
    userStateWith({ show_launch_sites: false }),
  );
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast with a map panel");
  const [thermic] = config.browser.forecastModes.filter((mode) => mode.routeValue === "thermic");
  const readChart = () => chartBounds(client, thermic.rendererName);
  await clickAccessibleControl(client, thermic.controlName, timeout);
  await waitForAccessibility(
    client,
    (nodes) => findChart(nodes, thermic.rendererName) !== undefined,
    timeout,
    "Thermic view before the map panel",
  );
  const closed = await readChart();
  await openMapPanel(client, closed);
  await delay(500);
  const open = await readChart();
  const map = await evaluate(client, `(() => {
    const bounds = document.querySelector(".cloudbase-forecast-map").getBoundingClientRect();
    return { x: bounds.x, y: bounds.y, width: bounds.width, height: bounds.height };
  })()`);
  check(
    "chart shrinks and ends above the open map",
    open.height < closed.height && open.height >= 100 && open.y + open.height <= map.y,
    `chart ${closed.height} -> ${open.height} px, bottom ${open.y + open.height}, map top ${map.y}`,
  );

  // By default the browser takes a touch over once the finger moves. The finger drags the panel down, and a drag
  // that is interrupted all the same must not leave it half open.
  const handle = { x: open.x + open.width / 2, y: open.y + open.height + 12 };
  await sendTouch(client, "touchStart", [handle]);
  for (let moved = 4; moved <= 80; moved += 4) {
    await sendTouch(client, "touchMove", [{ x: handle.x, y: handle.y + moved }]);
    await waitForBrowserPaint(client);
  }
  // The accessibility tree follows the drawing a little later.
  await delay(500);
  const dragged = await readChart();
  check(
    "a finger drags the map panel",
    dragged.height >= open.height + 40,
    `chart ${open.height} -> ${dragged.height} px after 80 px`,
  );
  await sendTouch(client, "touchCancel", []);
  const isOpenAgain = ({ height }) => Math.abs(height - open.height) <= 1;
  const cancelledAt = performance.now();
  let rested = await readChart();
  // A busy machine starts the way back late.
  while (!isOpenAgain(rested) && performance.now() - cancelledAt < timeout) {
    await delay(250);
    rested = await readChart();
  }
  check(
    "map panel opens again after an interrupted drag",
    isOpenAgain(rested),
    `chart ${dragged.height} -> ${rested.height} px`,
  );

  // The two arms of the crosshair, dark over the map and over the red dot of the selected point: each strip lies within
  // one arm and above the label of the point, whose letters are dark too.
  const center = { x: map.x + map.width / 2, y: map.y + map.height / 2 };
  const crosshair = await evaluate(client, `(() => {
    const element = document.querySelector(".cloudbase-panel-crosshair");
    return element === null ? null : element.getBoundingClientRect().width;
  })()`);
  const darkParts = [];
  for (const [width, height] of [[16, 2], [2, 16]]) {
    const { pixels } = await readPixels(client, { x: center.x - width / 2, y: center.y - height / 2, width, height });
    darkParts.push(pixels.filter(isDark).length / pixels.length);
  }
  check(
    "map panel shows its crosshair above the map",
    crosshair !== null && darkParts.every((part) => part >= 0.7),
    `dark parts of its arms: ${darkParts.map(formatRatio).join(", ")}`,
  );
  const panel = await evaluate(client, `({
    favoriteLabels: [...document.querySelectorAll(".cloudbase-panel-point.favorite")].map((point) => point.textContent),
    pointNames: [...document.querySelectorAll(".cloudbase-panel-point")].map((point) => point.getAttribute("aria-label")),
    attribution: document.querySelector(".cloudbase-forecast-map .cloudbase-map-attribution")?.innerText ?? "",
    message: document.querySelector(".cloudbase-forecast-map .cloudbase-map-status")?.innerText ?? ""
  })`);
  check(
    "map panel labels favorites",
    panel.favoriteLabels.includes(MOCK_LOCATION.name),
    JSON.stringify(panel.favoriteLabels),
  );
  check(
    "a screen reader hears the points of the map panel by their names",
    panel.pointNames.join() === `${MOCK_LOCATION.name},${MOCK_LOCATION.name}`,
    JSON.stringify(panel.pointNames),
  );
  check("map panel shows the map attribution", panel.attribution.includes("OpenStreetMap"), panel.attribution);
  check("map panel has no message before a move", panel.message === "", panel.message);
  const from = { x: map.x + map.width / 4, y: center.y };
  await dragMouse(client, from, { x: from.x + 5, y: from.y });
  await waitForExpression(
    client,
    `(document.querySelector(".cloudbase-forecast-map .cloudbase-map-status")?.innerText ?? "")
      .includes("move at least 200 m")`,
    timeout,
    "message about an ignored map move",
  );
  check("map panel explains an ignored move", true);
  return { closed, open, map, darkParts, ...panel };
}
