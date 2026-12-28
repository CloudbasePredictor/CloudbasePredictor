import {
  chartBounds,
  dragMap,
  forecastUrl,
  openMapPanel,
  openWithFavorites,
  waitForForecastReady,
  waitForMap,
} from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import { MOCK_LOCATION, config } from "../lib/config.mjs";
import {
  clickControlWithMouse,
  dragMouse,
  elementBounds,
  evaluate,
  waitForExpression,
  waitForSteadyBox,
} from "../lib/page.mjs";
import { delay } from "../lib/util.mjs";

// A stop of the map in the pause after a load waits for its turn under a timer and then loads by itself, a tap on the
// pin of the shown place takes it back, and a closed map does not. Each window in a page of its own, which starts with a
// pace of its own. A map that has to go within the pause does so while the pause is held: a slow machine takes longer to
// draw that than any pause lasts.
const HELD_MILLIS = 60_000;

/** The forecast beside the map pane of a wide window. */
export async function exerciseWaitBesideMapPane(client, appUrl, apiMocks) {
  await openForecastToMove(client, appUrl, apiMocks, { width: 1280, height: 800 });
  await waitForMap(client, "map that the forecast follows");
  await checkTimerOfWaitingForecast(client, apiMocks);
  await checkOpenedPlaceEndsTheWait(client, apiMocks);
  await checkClosedMapPaneKeepsTheWait(client, apiMocks);
}

/** The forecast over the map panel of a phone, and a window that turns to the other layout and back. */
export async function exerciseWaitOverMapPanel(client, appUrl, apiMocks) {
  await openForecastToMove(client, appUrl, apiMocks, { width: 390, height: 844 });
  await checkClosedMapPanelKeepsTheWait(client, apiMocks);
  await checkTurnKeepsTheWait(client, apiMocks, ".cloudbase-forecast-map", { width: 1280, height: 800 });
  await waitForMap(client, "map pane of the wide window");
  await checkTurnKeepsTheWait(client, apiMocks, ".cloudbase-map-root", { width: 390, height: 844 });
}

/** The places that a moved map asks for differ from the mocked one. */
async function openForecastToMove(client, appUrl, apiMocks, size) {
  await client.send("Page.addScriptToEvaluateOnNewDocument", {
    source: `{
      // The app counts the pause by this clock. Set back, it leaves a pause that a timer would wait out for real: that
      // is cut to a second, after which the app looks at the clock again.
      const now = performance.now.bind(performance);
      const wait = window.setTimeout.bind(window);
      window.gateHeldMillis = 0;
      performance.now = () => now() - window.gateHeldMillis;
      window.setTimeout = (task, millis, ...rest) =>
        wait(task, window.gateHeldMillis > 0 && millis > 10_000 ? 1_000 : millis, ...rest);
    }`,
  });
  await openWithFavorites(client, forecastUrl(appUrl, MOCK_LOCATION, "thermic"), size);
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast that follows its map");
  apiMocks.location = null;
}

/** Since the last load no time has passed, until [endPause]. */
function holdPause(client) {
  return evaluate(client, `void (window.gateHeldMillis = ${HELD_MILLIS})`);
}

function endPause(client) {
  return evaluate(client, "void (window.gateHeldMillis = 0)");
}

async function checkTimerOfWaitingForecast(client, apiMocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  const disc = `document.querySelector('.cloudbase-map-root [data-testid="forecast-map-timer"]')`;
  const waitForTimer = async (state) => {
    await waitForExpression(client, `${disc}.dataset.state === ${JSON.stringify(state)}`, timeout, `timer ${state}`);
    return evaluate(client, `(() => {
      const disc = ${disc};
      const box = disc.getBoundingClientRect();
      const map = document.querySelector(".cloudbase-map-root").getBoundingClientRect();
      const credits = document.querySelector(".cloudbase-map-credits").getBoundingClientRect();
      return {
        seconds: disc.textContent.trim(),
        spoken: document.querySelector(".cloudbase-map-root .cloudbase-visually-hidden[role=status]").textContent,
        // Without the scale of its appearing.
        left: disc.offsetLeft,
        aboveCredits: credits.top - map.top - disc.offsetTop - disc.offsetHeight,
        takesTouches: disc.contains(document.elementFromPoint(box.left + box.width / 2, box.top + box.height / 2)),
      };
    })()`);
  };
  await makeForecastPauseLong(client, apiMocks, ".cloudbase-map-root", [37, -51, 43, -57, 35]);
  const requests = apiMocks.forecastRequests;
  let answer;
  apiMocks.forecastGate = new Promise((resolve) => { answer = resolve; });
  try {
    await dragMap(client, ".cloudbase-map-root", -130);
    const waiting = await waitForTimer("waiting");
    const isEarly = apiMocks.forecastRequests !== requests;
    check(
      "a move in the pause after a load waits, and a timer on the map shows the seconds",
      !isEarly && /^[1-5]$/.test(waiting.seconds) && /^The forecast updates in [2-5] seconds$/.test(waiting.spoken),
      JSON.stringify({ isEarly, waiting }),
    );
    check(
      "the timer stands at the bottom left above the credits and takes no touches",
      Math.abs(waiting.left - 12) <= 1 && Math.abs(waiting.aboveCredits - 8) <= 1 && !waiting.takesTouches,
      JSON.stringify(waiting),
    );
    const loading = await waitForTimer("loading");
    await waitForForecastRequest(apiMocks, requests);
    check(
      "then the forecast loads by itself, once, and the timer shows that",
      apiMocks.forecastRequests === requests + 1 && loading.spoken === "Loading forecast…",
      JSON.stringify({ requests: apiMocks.forecastRequests - requests, loading }),
    );
  } finally {
    apiMocks.forecastGate = undefined;
    answer();
  }
  await waitForExpression(client, `${disc}.dataset.state === undefined`, timeout, "timer gone after the load");
}

/** The pin of the favorite is in reach all the time. */
async function checkOpenedPlaceEndsTheWait(client, apiMocks) {
  const pin = `document.querySelector(".cloudbase-favorite-marker")`;
  const openPin = async (label) => {
    await evaluate(client, `${pin}.dispatchEvent(new MouseEvent("click", { bubbles: true }))`);
    await waitForExpression(client, `(() => {
      const pin = ${pin}.getBoundingClientRect();
      const map = document.querySelector(".cloudbase-map-root").getBoundingClientRect();
      return Math.abs(pin.left + pin.width / 2 - map.left - map.width / 2) <= 3;
    })()`, config.browser.interactionTimeoutMillis, label);
  };
  await openPin("map at the opened favorite");
  const requests = apiMocks.forecastRequests;
  await dragMap(client, ".cloudbase-map-root", -47);
  await openPin("map back at the favorite that was shown all the time");
  // To the west of the pin, the first move went to the east. Upwards: the card of the place below would swallow the
  // release of the mouse.
  await dragMap(client, ".cloudbase-map-root", 35, -35);
  await waitForForecastRequest(apiMocks, requests);
  const { longitude } = apiMocks.forecastRequestParams.at(-1);
  check(
    "a tap on the pin of the shown place takes the waiting forecast back",
    apiMocks.forecastRequests === requests + 1 && Number(longitude) < MOCK_LOCATION.longitude,
    JSON.stringify({ requests: apiMocks.forecastRequests - requests, longitude }),
  );
}

/** Beside the rail no map panel takes the place of the closed pane. */
async function checkClosedMapPaneKeepsTheWait(client, apiMocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  const requests = apiMocks.forecastRequests;
  const place = await evaluate(client, "location.hash");
  await holdPause(client);
  await dragMap(client, ".cloudbase-map-root", -61);
  await evaluate(client, `document.querySelector(".cloudbase-map-close").click()`);
  await waitForExpression(client, `document.querySelector(".cloudbase-map-root") === null`, timeout, "closed map pane");
  const isEarly = apiMocks.forecastRequests !== requests;
  await endPause(client);
  await waitForForecastRequest(apiMocks, requests);
  await waitForExpression(client, `location.hash !== ${JSON.stringify(place)}`, timeout, "forecast of the closed pane");
  check(
    "a move of the map pane loads after the pane is closed too",
    !isEarly && apiMocks.forecastRequests === requests + 1,
    JSON.stringify({ isEarly, requests: apiMocks.forecastRequests - requests }),
  );
  // The next pages remember a closed map.
  await clickControlWithMouse(client, "Map", timeout);
  await waitForMap(client, "map pane opened again");
}

async function checkClosedMapPanelKeepsTheWait(client, apiMocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  const map = ".cloudbase-forecast-map";
  const [thermic] = config.browser.forecastModes.filter((mode) => mode.routeValue === "thermic");
  await openMapPanel(client, await chartBounds(client, thermic.rendererName));
  await waitForSteadyBox(client, map);
  await moveMapAndLoad(client, apiMocks, map, 41);
  const requests = apiMocks.forecastRequests;
  const place = await evaluate(client, "location.hash");
  await holdPause(client);
  await dragMap(client, map, -33);
  const { x, y, width } = await elementBounds(client, map);
  const handle = { x: x + width / 2, y: y - 12 };
  await dragMouse(client, handle, { x: handle.x, y: handle.y + 300 });
  await waitForExpression(client, `document.querySelector("${map}") === null`, timeout, "closed map panel");
  const isEarly = apiMocks.forecastRequests !== requests;
  await endPause(client);
  await waitForForecastRequest(apiMocks, requests);
  await waitForExpression(client, `location.hash !== ${JSON.stringify(place)}`, timeout, "forecast of the closed map");
  check(
    "a move of the map panel loads after the panel is closed too",
    !isEarly && apiMocks.forecastRequests === requests + 1,
    JSON.stringify({ isEarly, requests: apiMocks.forecastRequests - requests }),
  );
  await openMapPanel(client, await chartBounds(client, thermic.rendererName));
  await waitForSteadyBox(client, map);
  const offset = await evaluate(client, `(() => {
    const point = document.querySelector(".cloudbase-panel-point:not(.favorite)").getBoundingClientRect();
    const map = document.querySelector("${map}").getBoundingClientRect();
    return {
      x: point.left + point.width / 2 - map.left - map.width / 2,
      y: point.top + point.height / 2 - map.top - map.height / 2,
    };
  })()`);
  check(
    "the map panel opens again at the place of the forecast",
    Math.abs(offset.x) <= 3 && Math.abs(offset.y) <= 3,
    JSON.stringify(offset),
  );
}

/** The window gets the size of the other layout, as when a phone turns: the map panel and the map pane change places. */
async function checkTurnKeepsTheWait(client, apiMocks, map, size) {
  const requests = apiMocks.forecastRequests;
  const place = await evaluate(client, "location.hash");
  await holdPause(client);
  await dragMap(client, map, -43, -31);
  await client.send("Emulation.setDeviceMetricsOverride", { ...size, deviceScaleFactor: 1, mobile: false });
  await waitForExpression(client, `document.querySelector("${map}") === null`,
    config.browser.interactionTimeoutMillis, `map of the layout before ${size.width} px`);
  const isEarly = apiMocks.forecastRequests !== requests;
  await endPause(client);
  await waitForForecastRequest(apiMocks, requests);
  await waitForExpression(client, `location.hash !== ${JSON.stringify(place)}`,
    config.browser.interactionTimeoutMillis, "forecast of the map before the turn");
  check(
    `a move of the map loads after the window turns to ${size.width} px too`,
    !isEarly && apiMocks.forecastRequests === requests + 1,
    JSON.stringify({ isEarly, requests: apiMocks.forecastRequests - requests }),
  );
}

/** Five loads make the pause 5 seconds long. */
async function makeForecastPauseLong(client, apiMocks, map, distances) {
  for (const distance of distances) await moveMapAndLoad(client, apiMocks, map, distance);
}

/** Moves the map to a place that no other check asks for: a saved forecast would not count. */
async function moveMapAndLoad(client, apiMocks, map, distance) {
  const requests = apiMocks.forecastRequests;
  await dragMap(client, map, distance);
  await waitForForecastRequest(apiMocks, requests);
  check("the forecast follows a map that rests", apiMocks.forecastRequests === requests + 1, map);
}

async function waitForForecastRequest(apiMocks, before) {
  const deadline = performance.now() + config.browser.interactionTimeoutMillis;
  while (apiMocks.forecastRequests === before && performance.now() < deadline) await delay(50);
}
