import {
  closeStorageNotice,
  forecastUrl,
  openWithFavorites,
  recentLatitudes,
  saveShownPlace,
  waitForForecastReady,
} from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import { openMockedPage } from "../lib/chrome.mjs";
import { FAVORITES_STORAGE_KEY, MOCK_FAVORITE, MOCK_LOCATION, config } from "../lib/config.mjs";
import {
  accessibilitySnapshot,
  clickAccessibleControl,
  clickControlWithMouse,
  evaluate,
  reloadCurrentPage,
  waitForAccessibility,
  waitForAccessibleControl,
} from "../lib/page.mjs";
import { runtimeExceptions } from "../lib/run-state.mjs";
import { delay } from "../lib/util.mjs";

// Favorites that cannot be read, and favorites that two tabs save at the same time.
export async function exerciseBrokenFavorites(client, appUrl, apiMocks, debuggerUrl) {
  const timeout = config.browser.interactionTimeoutMillis;
  const url = forecastUrl(appUrl, MOCK_LOCATION, "thermic");
  const hasText = (nodes, text) => nodes.some((node) => node.name.includes(text));
  const good = { ...MOCK_FAVORITE, id: "place:good", name: "Good hill", latitude: 46.5 };
  await openWithFavorites(client, `${appUrl}#/forecast`, { width: 390, height: 844 }, [good, { id: "bad", latitude: "north" }]);
  await waitForAccessibility(client, (nodes) => hasText(nodes, "Favorites missing"), timeout, "notice of a bad favorite");
  await clickControlWithMouse(client, "OK", timeout);
  await reloadCurrentPage(client);
  await waitForAccessibleControl(client, "Favorite locations", timeout, "page after the notice");
  await delay(1_000);
  check("a favorite that cannot be read is told once", !hasText(await accessibilitySnapshot(client), "Favorites missing"));
  await clickControlWithMouse(client, "Favorite locations", timeout);
  await waitForAccessibleControl(client, "Good hill", timeout, "good favorite beside a bad one");
  check("a favorite that cannot be read does not hide the others", true);
  await clickControlWithMouse(client, "Close", timeout);

  // Each tab saves one; both must be in the storage and in the open list of the first tab.
  const { client: otherTab, mocks: otherMocks, errors: otherErrors } = await openMockedPage(debuggerUrl);
  await otherTab.send("Page.navigate", { url: `${url}&name=${encodeURIComponent(MOCK_LOCATION.name)}` });
  await waitForForecastReady(otherTab, config.browser.forecastReadyTimeoutMillis, "second tab");
  await saveShownPlace(otherTab, timeout);
  await client.send("Page.bringToFront");
  // The list opens by itself here, as at every start with two favorites. The button lies behind it.
  await waitForAccessibleControl(client, MOCK_LOCATION.name, timeout, "favorite of the other tab");
  const stored = await evaluate(client, `JSON.parse(localStorage.getItem(${JSON.stringify(FAVORITES_STORAGE_KEY)})).places.map((p) => p.name)`);
  check("two tabs keep each other's favorites", stored.join() === `${MOCK_LOCATION.name},Good hill`, stored.join());

  // The first tab opens another place: it keeps the one of the second tab, which shows both at once.
  apiMocks.location = null;
  await clickControlWithMouse(client, good.name, timeout);
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "place opened in the first tab");
  const recent = await recentLatitudes(client);
  check("two tabs keep each other's recent places", recent.join() === `${good.latitude},${MOCK_LOCATION.latitude}`, recent.join());
  await otherTab.send("Page.bringToFront");
  await closeStorageNotice(otherTab, timeout, "second tab after its first favorite");
  await clickControlWithMouse(otherTab, "Open map", timeout);
  await clickAccessibleControl(otherTab, "Recent", timeout);
  await waitForAccessibleControl(otherTab, good.name, timeout, "recent place of the first tab");
  check("a tab shows the recent places of another one", true);

  const errors = [...runtimeExceptions, ...otherErrors];
  const mockFailures = [...apiMocks.failures, ...otherMocks.failures];
  check("unusual states have no uncaught errors", errors.length === 0, errors.join("; "));
  check("unusual states have no mock failures", mockFailures.length === 0, mockFailures.join("; "));
  return { stored };
}
