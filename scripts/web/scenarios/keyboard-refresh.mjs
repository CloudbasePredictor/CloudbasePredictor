import { forecastUrl, openWithTerrain, waitForForecastReady } from "../lib/app.mjs";
import { check, checkEventually } from "../lib/checks.mjs";
import { MOCK_LOCATION, config } from "../lib/config.mjs";
import { advancePageClock } from "../lib/page-clock.mjs";
import {
  INTERACTIVE_ROLES,
  accessibilitySnapshot,
  findAccessibleControl,
  pressKey,
  waitForAccessibility,
} from "../lib/page.mjs";
import { tabToControl } from "../lib/pixels.mjs";
import { delay } from "../lib/util.mjs";

/**
 * Refresh keeps the keyboard focus while it runs and afterwards, and starts no second download. As in
 * keyboard-focus.mjs the control is reached by Tab, and what Enter does tells where the focus is.
 */
export async function exerciseKeyboardRefresh(client, appUrl, apiMocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  const results = {};
  // Refresh: pressed while it runs it is ignored, says that it runs, and keeps the focus for the next press.
  await openWithTerrain(client, forecastUrl(appUrl, MOCK_LOCATION, "thermic"), { width: 1440, height: 900 });
  results.refreshTabs = await tabToControl(client, "Refresh");
  check("Tab reaches Refresh", results.refreshTabs !== null);
  // A run that is newer than the forecast, and that a download now has for certain: Refresh downloads.
  // Refresh reads the runs again only once the ones it read last are a minute old.
  const runsReadAgain = () => advancePageClock(client, 61_000);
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
  return results;
}
