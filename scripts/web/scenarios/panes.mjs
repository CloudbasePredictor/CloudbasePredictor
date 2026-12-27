import {
  exerciseMapLayers,
  findChart,
  forecastUrl,
  hasMap,
  mapBounds,
  openWithFavorites,
  railPage,
  waitForForecastReady,
  waitForMap,
} from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import { MOCK_LOCATION, PANE_BORDER_NAME, PANE_BORDER_WIDTH, PANE_CONTROL_NAMES, config } from "../lib/config.mjs";
import {
  accessibilitySnapshot,
  clickAccessibleControl,
  clickControlWithMouse,
  clickPoint,
  cutControls,
  dragMouse,
  evaluate,
  findAccessibleControl,
  findAccessibleNode,
  findBounds,
  nodeBounds,
  pressKey,
  reloadCurrentPage,
  resizeWindow,
  settleLayout,
  settledReading,
  waitForAccessibility,
  waitForAccessibleControl,
  waitForBrowserPaint,
  waitForExpression,
} from "../lib/page.mjs";
import { delay } from "../lib/util.mjs";
import { checkForecastWaitsForMap } from "./forecast-waits-for-map.mjs";

/** The forecast and the map side by side or above each other, in one page that is never loaded again. */
export async function exercisePanes(client, appUrl, apiMocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  const { rendererName } = config.browser.forecastModes.find(({ routeValue }) => routeValue === "thermic");
  const resize = (width, height) => resizeWindow(client, { width, height, mobile: false });
  const chartBounds = () => findBounds(client, (nodes) => findChart(nodes, rendererName));
  const isSameMap = () => evaluate(client, `document.querySelector(".cloudbase-map-root")?.dataset.first === "yes"`);
  const waitForPage = (slug) =>
    waitForExpression(client, `location.hash.startsWith("#/${slug}")`, timeout, `${slug} page`);

  await openWithFavorites(client, forecastUrl(appUrl, MOCK_LOCATION, "thermic"), { width: 1280, height: 800 });
  await resize(1280, 800);
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast beside the map");
  await waitForMap(client, "map beside the forecast");
  await delay(1_000);
  await evaluate(client, `document.querySelector(".cloudbase-map-root").dataset.first = "yes"`);
  const requests = apiMocks.forecastRequests;
  const start = await mapBounds(client);
  const startHash = await evaluate(client, "location.hash");
  const chart = await chartBounds();
  check(
    "1280x800 shows the forecast with the map on its right",
    chart?.height >= 640 && chart.x >= 80 && chart.x + chart.width <= start.x && start.width >= 280 && start.height === 800,
    JSON.stringify({ chart, start }),
  );
  const cut = await cutControls(client, PANE_CONTROL_NAMES, { width: start.x, height: 800 });
  check("1280x800 controls of the forecast are whole beside the map", cut.length === 0, cut.join("; "));
  const page = await railPage(client);
  check(
    "beside the map the forecast is the page, which the rail highlights alone, and both panes close",
    page.forecast && !page.map && page.closesForecast && page.closesMap,
    JSON.stringify(page),
  );

  // The pointer runs far into the map, which must not move with it.
  const border = { x: start.x - PANE_BORDER_WIDTH / 2, y: 500 };
  await dragMouse(client, border, { x: border.x + 120, y: 420 });
  await delay(1_500);
  const dragged = await mapBounds(client);
  check("the border follows the mouse", Math.abs(dragged.x - start.x - 120) <= 2, JSON.stringify({ start, dragged }));
  check(
    "dragging the border moves neither the map nor the forecast",
    await isSameMap() && await evaluate(client, "location.hash") === startHash && apiMocks.forecastRequests === requests,
    `${apiMocks.forecastRequests - requests} requests`,
  );
  const handle = findAccessibleNode(await accessibilitySnapshot(client), PANE_BORDER_NAME);
  const touch = handle && await nodeBounds(client, handle.backendDOMNodeId, "border");
  check("the border has a name and is wide enough for a finger", touch?.width >= 48, JSON.stringify(touch));
  let stepped = dragged;
  let tabs = 0;
  for (; tabs < 40 && stepped.x === dragged.x; tabs++) {
    await pressKey(client, "Tab", 9);
    await pressKey(client, "ArrowLeft", 37);
    await delay(200);
    stepped = await mapBounds(client);
  }
  check("an arrow key moves the border", stepped.x < dragged.x - 20, JSON.stringify({ dragged, stepped, tabs }));

  await resize(800, 1280);
  const below = await mapBounds(client);
  const above = await chartBounds();
  check(
    "800x1280 shows the forecast with the map below it",
    above?.height >= 500 && above.y + above.height <= below.y && below.x === 80 && below.height >= 200,
    JSON.stringify({ above, below }),
  );
  await resize(1280, 800);
  const again = await mapBounds(client);
  check("each arrangement keeps its own border", Math.abs(again.x - stepped.x) <= 1, JSON.stringify({ stepped, again }));
  check(
    "resizing the window keeps the map and the loaded forecast",
    await isSameMap() && apiMocks.forecastRequests === requests,
    `${apiMocks.forecastRequests - requests} requests`,
  );

  await clickPoint(client, await evaluate(client, `(() => {
    const { x, y, width, height } = document.querySelector(".cloudbase-map-close").getBoundingClientRect();
    return { x: x + width / 2, y: y + height / 2 };
  })()`));
  await waitForAccessibility(
    client,
    (nodes) => findAccessibleControl(nodes, "Close forecast") === undefined,
    timeout,
    "no close button on the only pane",
  );
  await delay(500);
  const alone = await chartBounds();
  check("closing the map gives its room to the chart", !await hasMap(client) && alone.width >= 1_100, JSON.stringify(alone));
  check("the only pane cannot be closed", true);
  await reloadCurrentPage(client);
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast after a reload");
  await delay(1_000);
  check("a closed map stays closed after a reload", !await hasMap(client));
  await clickControlWithMouse(client, "Map", timeout);
  await waitForMap(client, "map from the rail");
  const reopened = await mapBounds(client);
  check("the border is remembered after a reload", Math.abs(reopened.x - stepped.x) <= 1, JSON.stringify(reopened));
  await clickControlWithMouse(client, "Map", timeout);
  const mapAgain = await settledReading(client, () => mapBounds(client));
  check(
    "Map in the rail leaves the map beside the forecast as it is",
    Math.abs(mapAgain.x - reopened.x) <= 1 && await evaluate(client, `location.hash.startsWith("#/forecast")`),
    JSON.stringify(mapAgain),
  );

  await clickControlWithMouse(client, "Close forecast", timeout);
  await waitForPage("map");
  await delay(700);
  const mapAlone = await mapBounds(client);
  const closeDisplay = await evaluate(client, `getComputedStyle(document.querySelector(".cloudbase-map-close")).display`);
  check(
    "closing the forecast leaves the map, which cannot be closed",
    mapAlone.x === 80 && mapAlone.width === 1_200 && closeDisplay === "none",
    JSON.stringify({ mapAlone, closeDisplay }),
  );
  await evaluate(client, "history.back()");
  await waitForPage("forecast");
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast after going back");
  check("the browser goes back to the closed forecast", await hasMap(client));
  await clickControlWithMouse(client, "Close forecast", timeout);
  await waitForPage("map");
  await clickControlWithMouse(client, "Forecast", timeout);
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast from the rail");
  check("the rail brings the forecast back", await hasMap(client));

  // The border goes away while the mouse still holds it: with the window, and with the browser's Back.
  const isMapPassive = () => evaluate(client, `document.querySelector(".cloudbase-map-passive") !== null`);
  const holdBorder = async () => {
    await delay(700);
    const { x } = await mapBounds(client);
    const from = { x: x - PANE_BORDER_WIDTH / 2, y: 500 };
    await client.send("Input.dispatchMouseEvent", { type: "mouseMoved", ...from });
    await client.send("Input.dispatchMouseEvent", { type: "mousePressed", ...from, button: "left", clickCount: 1 });
    for (const step of [20, 40, 60]) {
      await client.send("Input.dispatchMouseEvent", { type: "mouseMoved", x: from.x - step, y: 500, button: "left", buttons: 1 });
      await waitForBrowserPaint(client);
    }
    await delay(300);
    return { before: x, held: (await mapBounds(client)).x, isPassive: await isMapPassive() };
  };
  const release = () =>
    client.send("Input.dispatchMouseEvent", { type: "mouseReleased", x: 100, y: 500, button: "left", clickCount: 1 });
  const cutByResize = await holdBorder();
  await resize(360, 740);
  await release();
  await evaluate(client, `location.hash = "#/map"`);
  await waitForMap(client, "map after a drag that the window cut short");
  await delay(700);
  check(
    "a border that the window takes away during its drag leaves a map that takes input",
    cutByResize.isPassive && cutByResize.held < cutByResize.before - 40 && !await isMapPassive(),
    JSON.stringify(cutByResize),
  );
  await resize(1280, 800);
  await clickControlWithMouse(client, "Settings", timeout);
  await waitForPage("settings");
  await clickControlWithMouse(client, "Map", timeout);
  await waitForPage("map");
  await waitForMap(client, "map after the settings");
  await delay(700);
  check("a map opened by its address is still alone after the settings", (await mapBounds(client)).width === 1_200);
  await evaluate(client, `location.hash = ${JSON.stringify(startHash)}`);
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast after the settings");
  const cutByBack = await holdBorder();
  await evaluate(client, "history.back()");
  await waitForPage("map");
  // The address changes before the panes do.
  const mapWidth = `document.querySelector('[data-testid="web-map-host"]')?.getBoundingClientRect().width`;
  await waitForExpression(client, `${mapWidth} === 1200`, timeout, "map alone during a drag");
  await release();
  await delay(700);
  await waitForMap(client, "map after going back during a drag");
  check("going back during a drag leaves a map that takes input", cutByBack.isPassive && !await isMapPassive());
  await evaluate(client, "history.forward()");
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast after an unfinished drag");
  await delay(500);
  const unfinished = await mapBounds(client);
  check(
    "a drag that was cut short does not move the border",
    Math.abs(unfinished.x - cutByBack.before) <= 1,
    JSON.stringify({ cutByResize, cutByBack, unfinished }),
  );

  await checkForecastWaitsForMap(client, appUrl, apiMocks);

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
  // The browser keeps 50 entries, which the checks before this one have used up.
  await client.send("Page.resetNavigationHistory");
  const beforeMoves = await historyState();
  const moves = [await moveMap(80), await moveMap(-60), await moveMap(70)];
  check(
    "all moves of the map share one history entry",
    moves.every(({ index }) => index === beforeMoves.index + 1) && new Set(moves.map(({ url }) => url)).size === 3,
    JSON.stringify({ beforeMoves, moves }),
  );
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
  apiMocks.location = MOCK_LOCATION;

  await openWithFavorites(client, appUrl, { width: 1280, height: 800 });
  await waitForMap(client, "map beside a forecast without a place");
  await waitForPage("forecast");
  await clickControlWithMouse(client, "Close forecast", timeout);
  await waitForPage("map");
  await delay(700);
  check("a forecast without a place can be closed for the map", (await mapBounds(client)).width === 1_200);
  await clickControlWithMouse(client, "Forecast", timeout);
  await waitForPage("forecast");
  await waitForAccessibleControl(client, "Close forecast", timeout);
  const promptPage = await railPage(client);
  check(
    "beside a forecast without a place the map is the page and only the prompt closes",
    promptPage.map && !promptPage.forecast && promptPage.closesForecast && !promptPage.closesMap,
    JSON.stringify(promptPage),
  );
  // The map has its close button beside a forecast of a place.
  await evaluate(client, `location.hash = ${JSON.stringify(new URL(forecastUrl(appUrl, MOCK_LOCATION, "thermic")).hash)}`);
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast beside the map again");
  // The layers are a menu behind one of the map buttons at the bottom right; exerciseMapLayers fails
  // on a menu that leaves the map or controls that cover each other. The map beside the forecast
  // takes 40 % of the window less the rail: 480, 481, 518, 560 and 598 px, and 260 px at the least.
  const switchers = {};
  for (const language of ["English", "Русский"]) {
    if (language !== "English") {
      await clickControlWithMouse(client, "Settings", timeout);
      await waitForPage("settings");
      await clickAccessibleControl(client, `Language option: ${language}`, timeout);
      await evaluate(client, "history.back()");
      await waitForPage("forecast");
      await waitForMap(client, "map beside the forecast in Russian");
      await settleLayout(client);
    }
    switchers[language] = [];
    for (const width of [1_304, 1_307, 1_400, 1_504, 1_600]) {
      await resize(width, 800);
      switchers[language].push(await exerciseMapLayers(client));
    }
  }
  await resize(1_400, 800);
  await evaluate(client, `document.querySelector(".cloudbase-map-root").style.width = "260px"`);
  await settleLayout(client);
  switchers.narrow = await exerciseMapLayers(client);
  await evaluate(client, `document.querySelector(".cloudbase-map-root").style.width = ""`);
  await settleLayout(client);
  return { chart, start, dragged, stepped, above, below, alone, mapAlone };
}
