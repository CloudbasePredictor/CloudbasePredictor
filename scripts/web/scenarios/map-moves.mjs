import { forecastUrl, mapBounds, openWithFavorites, recentLatitudes, waitForForecastReady, waitForMap } from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import { MOCK_LOCATION, USER_STATE_STORAGE_KEY, config } from "../lib/config.mjs";
import { clickPoint, dragMouse, evaluate, sendTouch, waitForExpression } from "../lib/page.mjs";
import { delay } from "../lib/util.mjs";

const readPlace = (client) => evaluate(client, `(() => {
  const parameters = new URLSearchParams(location.hash.split("?")[1]);
  return { latitude: Number(parameters.get("lat")), longitude: Number(parameters.get("lon")) };
})()`);

/** Until the map rests on the place of the forecast. */
async function waitForRestingMap(client) {
  await waitForExpression(client, `(() => {
    const { strings } = JSON.parse(localStorage.getItem(${JSON.stringify(USER_STATE_STORAGE_KEY)}));
    const parameters = new URLSearchParams(location.hash.split("?")[1]);
    return Math.abs(strings.map_camera_latitude - parameters.get("lat")) < 0.0001 &&
      Math.abs(strings.map_camera_longitude - parameters.get("lon")) < 0.0001;
  })()`, config.browser.interactionTimeoutMillis, "map on the place of the forecast");
}

/** A drag right after a tap moves the map all the way, and the forecast opens where the map then is, not at the tap. */
async function dragRightAfterTap(client, input) {
  const { x, y, width, height } = await mapBounds(client);
  const tap = { x: x + width / 2 - 110, y: y + height / 2 + 70 };
  const from = { x: x + width / 2 + 60, y: y + height / 2 + 100 };
  const distance = 120;
  const to = { x: from.x - distance, y: from.y };
  await waitForRestingMap(client);
  const zoom = await readZoom(client);
  const hash = await evaluate(client, "location.hash");
  const before = await readPlace(client);
  if (input === "mouse") {
    await clickPoint(client, tap);
    await delay(80);
    await dragMouse(client, from, to);
  } else {
    await sendTouch(client, "touchStart", [tap]);
    await sendTouch(client, "touchEnd", []);
    await delay(80);
    await sendTouch(client, "touchStart", [from]);
    for (let step = 1; step <= 8; step++) {
      await delay(40);
      await sendTouch(client, "touchMove", [{ x: from.x + ((to.x - from.x) * step) / 8, y: from.y }]);
    }
    // Rest before the release so the map does not glide on.
    await delay(300);
    await sendTouch(client, "touchEnd", []);
  }
  const { interactionTimeoutMillis } = config.browser;
  await waitForExpression(client, `location.hash !== ${JSON.stringify(hash)}`, interactionTimeoutMillis, `place after the ${input}`);
  await waitForRestingMap(client);
  const after = await readPlace(client);
  const moved = ((after.longitude - before.longitude) * 512 * 2 ** zoom) / 360;
  check(
    `a drag right after a tap beside a forecast wins over the tap (${input})`,
    Math.abs(moved - distance) < 15 && Math.abs(after.latitude - before.latitude) < 0.002,
    JSON.stringify({ before, after, moved }),
  );
}

const readZoom = (client) => evaluate(
  client,
  `Number(JSON.parse(localStorage.getItem(${JSON.stringify(USER_STATE_STORAGE_KEY)})).strings.map_camera_zoom)`,
);

/** A double click beside the pin zooms in around its point as the wheel does; that point is not chosen as the place. */
async function zoomByDoubleClick(client) {
  const readState = async () => ({ ...await readPlace(client), zoom: await readZoom(client) });
  await waitForRestingMap(client);
  const before = await readState();
  const { x, y, width, height } = await mapBounds(client);
  const offset = 120;
  const point = { x: x + width / 2 + offset, y: y + height / 2, button: "left" };
  await client.send("Input.dispatchMouseEvent", { ...point, type: "mouseMoved", button: "none" });
  for (const clickCount of [1, 2]) {
    for (const type of ["mousePressed", "mouseReleased"]) {
      await client.send("Input.dispatchMouseEvent", { ...point, type, clickCount });
    }
  }
  await delay(3_000);
  const after = await readState();
  // MapLibre draws the world 512 px wide at zoom 0. The center comes half the way to the point.
  const longitudeOfPoint = before.longitude + (offset * 360) / (512 * 2 ** before.zoom);
  const part = (after.longitude - before.longitude) / (longitudeOfPoint - before.longitude);
  check(
    "a double click on the map beside a forecast zooms in and does not choose the point",
    Math.abs(after.zoom - before.zoom - 1) < 0.01 && Math.abs(part - 0.5) < 0.05,
    JSON.stringify({ before, after, part }),
  );
}

/** The forecast beside the map follows it, and the moves share one step of the browser's history. */
export async function exerciseMapMoves(client, appUrl, apiMocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  // The forecast follows the map; however often the user moves it, one step back is the place before.
  await openWithFavorites(client, forecastUrl(appUrl, MOCK_LOCATION, "thermic"), { width: 1280, height: 800 });
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast before the map moves");
  await waitForMap(client, "map before it moves");
  await delay(1_000);
  apiMocks.location = null;
  const historyState = async () => {
    const { currentIndex, entries } = await client.send("Page.getNavigationHistory");
    return { index: currentIndex, url: entries[currentIndex].url };
  };
  const moveMap = async (distance) => {
    const { x, y, width, height } = await mapBounds(client);
    const from = { x: x + width / 2, y: y + height / 2 + 100 };
    const hash = await evaluate(client, "location.hash");
    await dragMouse(client, from, { x: from.x + distance, y: from.y + distance });
    await waitForExpression(client, `location.hash !== ${JSON.stringify(hash)}`, timeout, "forecast that follows the map");
    return historyState();
  };
  // The browser keeps 50 entries: start with none, so that the index of each is known.
  await client.send("Page.resetNavigationHistory");
  const beforeMoves = await historyState();
  const moves = [await moveMap(80), await moveMap(-60), await moveMap(70)];
  check(
    "all moves of the map share one history entry",
    moves.every(({ index }) => index === beforeMoves.index + 1) && new Set(moves.map(({ url }) => url)).size === 3,
    JSON.stringify({ beforeMoves, moves }),
  );
  const recent = await recentLatitudes(client);
  check("moves of the map leave the recent places alone", recent.join() === `${MOCK_LOCATION.latitude}`, recent.join());
  await delay(500);
  const root = await mapBounds(client);
  await clickPoint(client, { x: root.x + root.width / 4, y: root.y + root.height * 0.7 });
  await waitForExpression(client, `location.href !== ${JSON.stringify(moves[2].url)}`, timeout, "tapped place");
  const tapped = await historyState();
  check("a tap on the map adds a history entry", tapped.index === beforeMoves.index + 2, JSON.stringify(tapped));
  await delay(1_500);
  for (const [label, url] of [["to the moved map", moves[2].url], ["to the place before all moves", beforeMoves.url]]) {
    await evaluate(client, "history.back()");
    await delay(2_000);
    const back = await historyState();
    check(`the browser goes back ${label}`, back.url === url, JSON.stringify({ back, url }));
  }

  // The same while the browser refuses history calls, as Safari does after 100 of them in 10 seconds.
  await evaluate(client, `for (const name of ["pushState", "replaceState"]) {
    history[name] = () => { throw new DOMException("more than 100 times per 10 seconds", "SecurityError"); };
  }`);
  // Places the moves above did not reach: the forecast of one of those is still current and asks nothing.
  const refused = [await moveMap(40)];
  for (const distance of [-30, 50]) {
    const requestsBefore = apiMocks.forecastRequests;
    const { x, y, width, height } = await mapBounds(client);
    const from = { x: x + width / 2, y: y + height / 2 + 100 };
    await dragMouse(client, from, { x: from.x + distance, y: from.y + distance });
    for (let waited = 0; apiMocks.forecastRequests === requestsBefore && waited < timeout; waited += 100) await delay(100);
    check("the forecast follows the map at the history limit", apiMocks.forecastRequests > requestsBefore);
    refused.push(await historyState());
  }
  await evaluate(client, "delete history.pushState; delete history.replaceState");
  await waitForExpression(client, `location.href !== ${JSON.stringify(refused[2].url)}`, timeout, "address after the limit");
  refused.push(await historyState());
  check(
    "map moves at the history limit share one entry too, and its address catches up",
    refused.every(({ index }) => index === beforeMoves.index + 1) &&
      await evaluate(client, "history.state") === "map-move",
    JSON.stringify(refused),
  );
  const next = await moveMap(-50);
  check("a move after the limit stays in that entry", next.index === beforeMoves.index + 1, JSON.stringify(next));
  await evaluate(client, "history.back()");
  await delay(2_000);
  const backAfterLimit = await historyState();
  check("the browser goes back to the place before the refused moves", backAfterLimit.url === beforeMoves.url, JSON.stringify(backAfterLimit));
  await zoomByDoubleClick(client);
  await dragRightAfterTap(client, "mouse");
  await dragRightAfterTap(client, "finger");
  apiMocks.location = MOCK_LOCATION;
}
