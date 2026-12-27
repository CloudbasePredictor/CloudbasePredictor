import { forecastUrl, openWithFavorites, waitForForecastReady } from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import { MOCK_LOCATION, config } from "../lib/config.mjs";
import {
  clickAccessibleControl,
  evaluate,
  openWithScript,
  waitForAccessibility,
  waitForExpression,
} from "../lib/page.mjs";
import { runtimeExceptions } from "../lib/run-state.mjs";

// Safari's limit for the address bar: the browser refuses history calls after 100 of them in 10 seconds.
export async function exerciseHistoryLimit(client, appUrl, apiMocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  const url = forecastUrl(appUrl, MOCK_LOCATION, "thermic");
  const hasText = (nodes, text) => nodes.some((node) => node.name.includes(text));
  apiMocks.repeatsDay = true;
  await openWithFavorites(client, `${appUrl}build-info.json`, { width: 390, height: 844 });
  // The hour slider can reach this limit; the address catches up once it is over.
  await openWithScript(client, url, `(() => {
    const replaceState = history.replaceState;
    globalThis.__cloudbaseHistoryLimit = true;
    globalThis.__cloudbaseRefused = 0;
    history.replaceState = function (...args) {
      if (globalThis.__cloudbaseHistoryLimit) {
        globalThis.__cloudbaseRefused++;
        throw new DOMException("more than 100 times per 10 seconds", "SecurityError");
      }
      return replaceState.apply(this, args);
    };
  })();`);
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast with a history limit");
  for (const mode of ["Wind", "Cloud"]) {
    await clickAccessibleControl(client, mode, timeout);
    await waitForAccessibility(client, (nodes) => hasText(nodes, `${mode} selected`), timeout, `${mode} at the limit`);
  }
  const refused = await evaluate(client, "globalThis.__cloudbaseRefused");
  await evaluate(client, "globalThis.__cloudbaseHistoryLimit = false");
  await waitForExpression(client, `location.hash.includes("view=cloud")`, timeout, "address after the limit");
  check("the app works on at the history limit and the address catches up", refused >= 2, String(refused));

  // A page that is left while the browser still refuses keeps its last view.
  await evaluate(client, "globalThis.__cloudbaseHistoryLimit = true");
  await clickAccessibleControl(client, "Wind", timeout);
  await waitForAccessibility(client, (nodes) => hasText(nodes, "Wind selected"), timeout, "Wind before the map");
  await clickAccessibleControl(client, "Open map", timeout);
  await waitForExpression(client, `!location.hash.includes("/forecast")`, timeout, "map at the limit");
  await evaluate(client, "globalThis.__cloudbaseHistoryLimit = false; history.back();");
  await waitForAccessibility(client, (nodes) => hasText(nodes, "Wind selected"), timeout, "Wind after Back");
  await waitForExpression(client, `location.hash.includes("view=wind")`, timeout, "address of Wind after Back");
  check("Back returns to the last view of a page left at the history limit", true);

  check("unusual states have no uncaught errors", runtimeExceptions.length === 0, runtimeExceptions.join("; "));
  check("unusual states have no mock failures", apiMocks.failures.length === 0, apiMocks.failures.join("; "));
  return { refused };
}
