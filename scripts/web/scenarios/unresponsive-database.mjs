import { forecastUrl, openWithFavorites, waitForForecastReady } from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import { MOCK_LOCATION, config } from "../lib/config.mjs";
import { clickControlWithMouse, openWithScript } from "../lib/page.mjs";
import { runtimeExceptions } from "../lib/run-state.mjs";
import { delay } from "../lib/util.mjs";

// Storage that never answers: the forecast loads all the same, and Refresh asks for what is newer.
export async function exerciseUnresponsiveDatabase(client, appUrl, apiMocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  const url = forecastUrl(appUrl, MOCK_LOCATION, "thermic");
  apiMocks.repeatsDay = true;
  await openWithFavorites(client, `${appUrl}build-info.json`, { width: 390, height: 844 });
  const openWithoutAnswers = async () => {
    await openWithScript(client, url, "IDBFactory.prototype.open = () => ({});");
    await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast with a database that does not answer");
  };
  await openWithoutAnswers();
  let requests = apiMocks.forecastRequests;
  const runRequests = apiMocks.modelRunRequests;
  await clickControlWithMouse(client, "Refresh", timeout);
  for (let waited = 0; apiMocks.modelRunRequests === runRequests && waited < timeout; waited += 100) await delay(100);
  await delay(1_000);
  check(
    "Refresh without a newer model run asks for the runs only",
    apiMocks.modelRunRequests > runRequests && apiMocks.forecastRequests === requests,
  );
  // Runs that are available just now can be newer than the forecast.
  apiMocks.modelRunClockOffsetMillis = 30 * 60_000;
  await openWithoutAnswers();
  requests = apiMocks.forecastRequests;
  await clickControlWithMouse(client, "Refresh", timeout);
  for (let waited = 0; apiMocks.forecastRequests === requests && waited < timeout; waited += 100) await delay(100);
  apiMocks.modelRunClockOffsetMillis = 0;
  check("a database that does not answer stops neither the forecast nor Refresh", apiMocks.forecastRequests > requests);

  check("unusual states have no uncaught errors", runtimeExceptions.length === 0, runtimeExceptions.join("; "));
  check("unusual states have no mock failures", apiMocks.failures.length === 0, apiMocks.failures.join("; "));
}
