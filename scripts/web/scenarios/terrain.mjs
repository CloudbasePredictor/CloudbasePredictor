import { fingerprintDifferenceRatio } from "../chart-pixels.mjs";
import { forecastUrl, openWithFavorites, waitForForecastReady } from "../lib/app.mjs";
import { check, checkEventually } from "../lib/checks.mjs";
import { MOCK_LOCATION, TERRAIN_STORAGE_KEY, config } from "../lib/config.mjs";
import { advancePageClock } from "../lib/page-clock.mjs";
import {
  accessibilitySnapshot,
  clickRestingControlWithMouse,
  evaluate,
  findAccessibleControl,
  findAccessibleNode,
  pressKey,
  waitForExpression,
} from "../lib/page.mjs";
import { captureRendererVisualMetrics } from "../lib/pixels.mjs";
import { delay } from "../lib/util.mjs";

// Places in one cell of the terrain grid share the request for its file, a place asks once and not again after a
// reload, and flat land takes no request.
export async function exerciseTerrainRequests(client, appUrl, apiMocks) {
  const at = (latitude) => forecastUrl(appUrl, { ...MOCK_LOCATION, latitude }, "thermic");
  // The index of the grid has a file for the cell 46/11 and calls 48/11 flat.
  const [first, second, flat] = [46.11, 46.22, 48.22];
  const requestsFor = (cell) => apiMocks.terrainRequests.filter((asked) => asked === cell).length;
  const { forecastReadyTimeoutMillis: timeout } = config.browser;
  const waitForHeights = (latitude) => waitForExpression(
    client,
    `(localStorage.getItem(${JSON.stringify(TERRAIN_STORAGE_KEY)}) ?? "").includes(${JSON.stringify(`place:${latitude}`)})`,
    timeout,
    `terrain heights at ${latitude}`,
  );
  const goTo = (latitude) =>
    evaluate(client, `location.hash = ${JSON.stringify(new URL(at(latitude)).hash)}`);
  apiMocks.location = null;
  // Other checks open places in these cells too.
  apiMocks.terrainRequests.length = 0;

  await openWithFavorites(client, at(first), { width: 360, height: 740 });
  await waitForForecastReady(client, timeout, "place with new terrain heights");
  await waitForHeights(first);
  await goTo(second);
  await waitForHeights(second);
  check("two places in one cell share its terrain file", requestsFor("46/11") === 1, `${requestsFor("46/11")} requests`);

  await client.send("Page.reload");
  await waitForForecastReady(client, timeout, "place with saved terrain heights");
  await delay(1_000);
  check("a place asks for its terrain once", requestsFor("46/11") === 1, `${requestsFor("46/11")} requests`);

  await goTo(flat);
  await checkEventually(
    "the place on flat land loads its forecast",
    () => apiMocks.forecastRequestParams.some(({ latitude }) => Number(latitude) === flat),
    Boolean,
  );
  await waitForForecastReady(client, timeout, "place on flat land");
  await delay(1_000);
  check("flat land takes no terrain request", requestsFor("48/11") === 0, `${requestsFor("48/11")} requests`);
  apiMocks.location = MOCK_LOCATION;
  return { mountains: requestsFor("46/11"), flat: requestsFor("48/11") };
}

const WITHOUT_TERRAIN = "Thermals calculated without surrounding terrain";
const TERRAIN_ROW = "Surrounding terrain - not loaded yet";
// Longer waits of the page are cut to a second: the app looks at the clock then, which the check moves. The message
// stays its ten seconds.
const CUT_WAIT_MILLIS = 20_000;

// The file of the terrain does not load: the thermic chart has its mark, the message comes once, and a click on the
// mark opens the help that says what is missing. The file is asked for again half a minute later, but not in a hidden
// tab; with it the chart changes and mark and message go.
export async function exerciseMissingTerrain(client, appUrl, apiMocks) {
  const { interactionTimeoutMillis: timeout, forecastReadyTimeoutMillis } = config.browser;
  const { rendererName } = config.browser.forecastModes.find(({ routeValue }) => routeValue === "thermic");
  const url = forecastUrl(appUrl, MOCK_LOCATION, "thermic");
  await client.send("Page.addScriptToEvaluateOnNewDocument", {
    source: `{
      const wait = window.setTimeout.bind(window);
      window.setTimeout = (task, millis, ...rest) => wait(task, millis >= ${CUT_WAIT_MILLIS} && !window.gateKeepsWaits ? 1_000 : millis, ...rest);
      let visibility = "visible";
      Object.defineProperty(document, "visibilityState", { get: () => visibility });
      window.gateSetVisibility = (value) => {
        visibility = value;
        document.dispatchEvent(new Event("visibilitychange", { bubbles: true }));
      };
    }`,
  });
  const readings = async () => {
    const nodes = await accessibilitySnapshot(client);
    return {
      mark: findAccessibleControl(nodes, WITHOUT_TERRAIN) !== undefined,
      message: nodes.some(({ role, name }) => role !== "button" && name.trim() === WITHOUT_TERRAIN),
    };
  };
  const showView = (view) => evaluate(client, `location.hash = location.hash.replace(/view=[^&]*/u, "view=${view}")`);
  const setTab = (visibility) => evaluate(client, `window.gateSetVisibility("${visibility}")`);
  const requests = () => apiMocks.terrainRequests.length;

  apiMocks.terrainDown = true;
  await openWithFavorites(client, url, { width: 360, height: 740 });
  await waitForForecastReady(client, forecastReadyTimeoutMillis, "forecast without its terrain");
  await checkEventually("a failed terrain file shows the mark and the message", readings, ({ mark, message }) => mark && message);
  check("the terrain is asked for once at first", requests() === 1, `${requests()} requests`);

  await showView("wind");
  await checkEventually("the wind chart has neither mark nor message", readings, ({ mark, message }) => !mark && !message);
  await showView("thermic");
  await checkEventually("the mark comes back with the thermic chart", readings, ({ mark }) => mark);
  await delay(500);
  check("the message is not repeated", !(await readings()).message);

  // The mark slides in with its chart.
  await clickRestingControlWithMouse(client, WITHOUT_TERRAIN, timeout);
  await checkEventually(
    "a click on the mark opens the help that names the missing terrain",
    async () => findAccessibleNode(await accessibilitySnapshot(client), TERRAIN_ROW) !== undefined,
    Boolean,
  );
  await pressKey(client, "Escape", 27);
  await checkEventually(
    "Escape closes the help",
    async () => findAccessibleNode(await accessibilitySnapshot(client), TERRAIN_ROW) === undefined,
    Boolean,
  );
  await delay(500);
  const before = await captureRendererVisualMetrics(client, rendererName);

  apiMocks.terrainDown = false;
  await setTab("hidden");
  await advancePageClock(client, 31_000);
  await delay(3_000);
  check("a hidden tab does not ask for the terrain", requests() === 1, `${requests()} requests`);
  await setTab("visible");
  await checkEventually("the terrain is asked for again", requests, (count) => count === 2);
  await checkEventually("the mark goes with the heights", readings, ({ mark, message }) => !mark && !message);
  await delay(500);
  const after = await captureRendererVisualMetrics(client, rendererName);
  const difference = fingerprintDifferenceRatio(before.fingerprint, after.fingerprint);
  check("the open chart is calculated again with the terrain", difference > 0.02, `${difference}`);

  // The message goes by itself when the heights come while it is on the screen.
  await evaluate(client, `localStorage.removeItem(${JSON.stringify(TERRAIN_STORAGE_KEY)})`);
  apiMocks.terrainDown = true;
  await client.send("Page.reload");
  await waitForForecastReady(client, forecastReadyTimeoutMillis, "forecast without its terrain again");
  await checkEventually("the message comes again after a new start", readings, ({ message }) => message);

  // Another place of the cell, whose terrain is known to be missing before its forecast is there.
  const other = { ...MOCK_LOCATION, latitude: MOCK_LOCATION.latitude + 0.01 };
  const forecastRequests = apiMocks.forecastRequests;
  let answerForecast;
  apiMocks.location = null;
  apiMocks.forecastGate = new Promise((resolve) => { answerForecast = resolve; });
  // The time limit of the held request is one of the long waits.
  await evaluate(client, "window.gateKeepsWaits = true");
  await evaluate(client, `location.hash = ${JSON.stringify(new URL(forecastUrl(appUrl, other, "thermic")).hash)}`);
  await checkEventually("the other place asks for its forecast", () => apiMocks.forecastRequests > forecastRequests, Boolean);
  await evaluate(client, "window.gateKeepsWaits = false");
  await delay(2_000);
  const whileLoading = await readings();
  check("no mark and no message over a loading forecast", !whileLoading.mark && !whileLoading.message, JSON.stringify(whileLoading));
  answerForecast();
  apiMocks.forecastGate = undefined;
  await checkEventually("they come with the chart", readings, ({ mark, message }) => mark && message);
  apiMocks.location = MOCK_LOCATION;

  apiMocks.terrainDown = false;
  await advancePageClock(client, 61_000);
  await checkEventually("the message goes with the heights", readings, ({ mark, message }) => !mark && !message, 6_000);
  return { terrainRequests: requests() };
}
