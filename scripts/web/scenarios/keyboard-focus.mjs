import { dateAfter, forecastUrl, openWithFavorites, waitForForecastReady } from "../lib/app.mjs";
import { check, checkEventually } from "../lib/checks.mjs";
import {
  DAY_CHIP,
  FAVORITES_STORAGE_KEY,
  MOCK_FAVORITE,
  MOCK_LOCATION,
  TERRAIN_STORAGE_KEY,
  config,
} from "../lib/config.mjs";
import {
  INTERACTIVE_ROLES,
  accessibilitySnapshot,
  evaluate,
  findAccessibleControl,
  findAccessibleNode,
  pressKey,
  resizeWindow,
  waitForAccessibility,
  waitForExpression,
} from "../lib/page.mjs";
import { tabToControl } from "../lib/pixels.mjs";
import { delay } from "../lib/util.mjs";

/**
 * The keyboard focus stays on a control while the page changes around it: a refresh that runs, a window
 * that narrows until the header takes two rows, a phone that is turned, and a forecast that arrives. The
 * canvas keeps the DOM focus to itself, so a control is reached by Tab until it shows the focus mark, and
 * whether it kept the focus is told by what Enter does afterwards.
 */
export async function exerciseKeyboardFocus(client, appUrl, apiMocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  const results = {};
  const hashParam = (name) => evaluate(client, `new URLSearchParams(location.hash.split("?")[1] ?? "").get(${JSON.stringify(name)})`);
  const open = async (view, size) => {
    await openWithFavorites(client, forecastUrl(appUrl, MOCK_LOCATION, view), size);
    await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, `forecast at ${size.width}x${size.height}`);
    await waitForExpression(
      client, `localStorage.getItem(${JSON.stringify(TERRAIN_STORAGE_KEY)}) !== null`, timeout, "terrain heights",
    );
    await delay(1_000);
  };
  const enterSelects = async (label, read, expected) => {
    await pressKey(client, "Enter", 13);
    return checkEventually(label, read, (value) => value === expected);
  };

  // Refresh: pressed while it runs it is ignored, says that it runs, and keeps the focus for the next press.
  await open("thermic", { width: 1440, height: 900 });
  results.refreshTabs = await tabToControl(client, "Refresh");
  check("Tab reaches Refresh", results.refreshTabs !== null);
  // A run that is newer than the forecast, and that a download now has for certain: Refresh downloads.
  // Refresh reads the runs again only once the ones it read last are a minute old.
  const runsReadAgain = () => delay(Math.max(0, apiMocks.lastModelRunAtMillis + 61_000 - Date.now()));
  apiMocks.modelRunClockOffsetMillis = 15 * 60_000;
  await runsReadAgain();
  let answer;
  apiMocks.forecastGate = new Promise((resolve) => { answer = resolve; });
  const before = apiMocks.forecastRequests;
  await pressKey(client, "Enter", 13);
  await checkEventually("Enter on Refresh starts a refresh", () => apiMocks.forecastRequests, (count) => count > before);
  // A running Refresh is named "Refresh, loading forecast…".
  const refreshButton = (nodes) => findAccessibleControl(nodes, "Refresh") ??
    nodes.find((node) => INTERACTIVE_ROLES.has(node.role) && node.name.trim().startsWith("Refresh,"));
  const isRunning = (nodes) => refreshButton(nodes)?.name.toLowerCase().includes("loading forecast") === true;
  const running = await waitForAccessibility(client, isRunning, timeout, "Refresh while it runs")
    .catch(() => accessibilitySnapshot(client));
  const runningButton = refreshButton(running);
  results.runningRefresh = { name: runningButton?.name, description: runningButton?.description, properties: runningButton?.properties };
  check(
    "a running Refresh stays enabled and says that it loads",
    isRunning(running) && runningButton.properties?.disabled !== true,
    JSON.stringify(results.runningRefresh),
  );
  const whileRunning = apiMocks.forecastRequests;
  await pressKey(client, "Enter", 13);
  await delay(500);
  check("Enter on a running Refresh starts no second refresh", apiMocks.forecastRequests === whileRunning,
    `${apiMocks.forecastRequests - whileRunning} more`);
  answer();
  apiMocks.forecastGate = undefined;
  await waitForAccessibility(
    client,
    (nodes) => refreshButton(nodes) !== undefined && !isRunning(nodes),
    config.browser.forecastReadyTimeoutMillis,
    "refresh done",
  );
  await delay(500);
  // No newer model run than the forecast just loaded: Refresh downloads nothing and is done at once,
  // neither stuck as running nor disabled, and keeps the focus.
  const afterRefresh = apiMocks.forecastRequests;
  await pressKey(client, "Enter", 13);
  const upToDate = await waitForAccessibility(
    client,
    (nodes) => refreshButton(nodes) !== undefined && !isRunning(nodes),
    timeout,
    "Refresh without a newer model run",
  ).catch(() => accessibilitySnapshot(client));
  await delay(1_000);
  const idleButton = refreshButton(await accessibilitySnapshot(client));
  results.upToDateRefresh = { name: idleButton?.name, properties: idleButton?.properties };
  check(
    "Refresh without a newer model run downloads nothing and is ready again",
    apiMocks.forecastRequests === afterRefresh && refreshButton(upToDate) !== undefined && !isRunning(upToDate) &&
      idleButton !== undefined && !isRunning([idleButton]) && idleButton.properties?.disabled !== true,
    JSON.stringify({ downloads: apiMocks.forecastRequests - afterRefresh, ...results.upToDateRefresh }),
  );
  // A newer run again: the next Enter still reaches Refresh and downloads.
  apiMocks.modelRunClockOffsetMillis = 30 * 60_000;
  await runsReadAgain();
  await pressKey(client, "Enter", 13);
  await checkEventually("Refresh keeps the focus after it ran", () => apiMocks.forecastRequests, (count) => count > afterRefresh);
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast after the refresh");
  apiMocks.modelRunClockOffsetMillis = 0;

  // A narrower window: the header goes from one row to two, and the chart tab keeps the focus.
  const wind = config.browser.forecastModes.find(({ routeValue }) => routeValue === "wind").controlName;
  const cloud = config.browser.forecastModes.find(({ routeValue }) => routeValue === "cloud").controlName;
  await open("thermic", { width: 1440, height: 900 });
  results.narrowTabs = await tabToControl(client, wind);
  check("Tab reaches the Wind tab", results.narrowTabs !== null);
  await resizeWindow(client, { width: 700, height: 900, mobile: false });
  await resizeWindow(client, { width: 390, height: 844, mobile: false });
  await enterSelects("a chart tab keeps the focus when the window narrows", () => hashParam("view"), "wind");

  // A turned phone: the controls go from the header into the column beside the chart. A week of days.
  apiMocks.repeatsDay = true;
  const origin = new URL(appUrl).origin;
  await client.send("Storage.clearDataForOrigin", { origin, storageTypes: "indexeddb" });
  await open("thermic", { width: 390, height: 844 });
  results.turnTabs = await tabToControl(client, cloud);
  check("Tab reaches the Cloud tab on a phone", results.turnTabs !== null);
  await resizeWindow(client, { width: 844, height: 390, mobile: true });
  await enterSelects("a chart tab keeps the focus when the phone is turned", () => hashParam("view"), "cloud");
  await resizeWindow(client, { width: 390, height: 844, mobile: true });
  const days = (await accessibilitySnapshot(client)).filter(({ role, name }) => role === "button" && DAY_CHIP.test(name));
  results.dayTabs = days.length > 1 ? await tabToControl(client, days[1].name.trim(), 60, findAccessibleNode) : null;
  check("Tab reaches the second day on a phone", results.dayTabs !== null, `${days.length} days`);
  await resizeWindow(client, { width: 844, height: 390, mobile: true });
  // A later day stands in the address by its date.
  await enterSelects(
    "a day keeps the focus when the phone is turned",
    async () => {
      const [day, date] = [await hashParam("day"), await hashParam("date")];
      return day === "1" || date === dateAfter(apiMocks.today, 1) ? "the second day" : `day ${day}, date ${date}`;
    },
    "the second day",
  );
  apiMocks.repeatsDay = false;

  // A forecast that arrives while a chart tab has the focus.
  apiMocks.forecastGate = new Promise((resolve) => { answer = resolve; });
  await evaluate(client, `(() => {
    localStorage.clear();
    localStorage.setItem(${JSON.stringify(FAVORITES_STORAGE_KEY)}, ${JSON.stringify(JSON.stringify({ schemaVersion: 1, places: [MOCK_FAVORITE] }))});
  })()`);
  await client.send("Storage.clearDataForOrigin", { origin, storageTypes: "indexeddb" });
  await client.send("Emulation.setDeviceMetricsOverride", { width: 1440, height: 900, deviceScaleFactor: 1, mobile: false });
  await client.send("Page.navigate", { url: "about:blank" });
  await client.send("Page.navigate", { url: forecastUrl(appUrl, MOCK_LOCATION, "thermic") });
  results.loadTabs = await tabToControl(client, wind);
  check("Tab reaches the Wind tab while the forecast loads", results.loadTabs !== null);
  answer();
  apiMocks.forecastGate = undefined;
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast that arrives");
  await delay(1_000);
  await enterSelects("a chart tab keeps the focus when the forecast arrives", () => hashParam("view"), "wind");
  return results;
}
