import { isForecastReadyAccessibility, waitForForecastReady } from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import {
  FORECAST_CAPTION,
  FORECAST_LOAD_ERROR,
  OUTDATED_CAPTION,
  REFRESH_FAILED_OFFLINE,
  SHAREABLE_HASH,
  config,
} from "../lib/config.mjs";
import {
  clickAccessibleControl,
  findAccessibleControl,
  waitForAccessibility,
  waitForExpression,
} from "../lib/page.mjs";
import { delay } from "../lib/util.mjs";

export async function exerciseOffline(client, origin, appUrl, apiMocks) {
  // --- Offline forecast and recovery ---
  // A location without a cached forecast, opened while the network is down, must show the load
  // error with Retry rather than a spinner, and Retry must load the forecast once the network is
  // back. The page is left first so the forecast cache can be cleared without an open connection.
  await client.send("Page.navigate", { url: "about:blank" });
  await waitForExpression(client, `location.href === "about:blank"`, config.browser.interactionTimeoutMillis, "leave app");
  await client.send("Storage.clearDataForOrigin", { origin, storageTypes: "indexeddb" });
  apiMocks.offline = true;
  const offlineRequestsBefore = apiMocks.offlineRequests;
  await client.send("Page.navigate", { url: `${appUrl}${SHAREABLE_HASH}` });
  const offlineErrorNodes = await waitForAccessibility(
    client,
    (nodes) => nodes.some((node) => node.name.trim() === FORECAST_LOAD_ERROR) &&
      findAccessibleControl(nodes, "Retry") !== undefined,
    config.browser.forecastReadyTimeoutMillis,
    "offline forecast error",
  );
  const offlineState = {
    failedRequests: apiMocks.offlineRequests - offlineRequestsBefore,
    showsError: offlineErrorNodes.some((node) => node.name.trim() === FORECAST_LOAD_ERROR),
    showsRetry: findAccessibleControl(offlineErrorNodes, "Retry") !== undefined,
    showsForecast: isForecastReadyAccessibility(offlineErrorNodes),
    recovered: false,
  };
  check("offline forecast load reached the network layer", offlineState.failedRequests > 0, String(offlineState.failedRequests));
  check("offline forecast shows the load error with Retry", offlineState.showsError && offlineState.showsRetry);
  check("offline forecast without a cached copy shows no forecast", !offlineState.showsForecast);
  apiMocks.offline = false;
  await clickAccessibleControl(client, "Retry", config.browser.interactionTimeoutMillis);
  const recoveredNodes = await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast after Retry");
  offlineState.recovered = !recoveredNodes.some((node) => node.name.trim() === FORECAST_LOAD_ERROR);
  check("Retry loads the forecast once the network is back", offlineState.recovered);
  // By itself the foehn waits half a minute for its next try.
  const waitForFoehn = (label) => waitForAccessibility(
    client,
    (nodes) => nodes.some(({ name }) =>
      name.trim().startsWith(config.browser.foehn.stripNamePrefix) && !name.includes("no data")),
    config.browser.interactionTimeoutMillis,
    label,
  );
  await waitForFoehn("foehn strip after Retry");

  // The same without a tap: the forecast and its foehn load once when the browser has its network again, and not
  // again at the next return, when they are there.
  await client.send("Page.navigate", { url: "about:blank" });
  await waitForExpression(client, `location.href === "about:blank"`, config.browser.interactionTimeoutMillis, "leave app");
  await client.send("Storage.clearDataForOrigin", { origin, storageTypes: "indexeddb" });
  apiMocks.offline = true;
  await client.send("Page.navigate", { url: `${appUrl}${SHAREABLE_HASH}` });
  await waitForAccessibility(
    client,
    (nodes) => nodes.some((node) => node.name.trim() === FORECAST_LOAD_ERROR),
    config.browser.forecastReadyTimeoutMillis,
    "offline forecast error before the network returns",
  );
  apiMocks.offline = false;
  const requestsBeforeReturn = apiMocks.forecastRequests;
  const foehnRequestsBeforeReturn = apiMocks.foehnRequests.length;
  const returnNetwork = async () => {
    for (const offline of [true, false]) {
      await client.send("Network.emulateNetworkConditions", { offline, latency: 0, downloadThroughput: -1, uploadThroughput: -1 });
      await delay(300);
    }
  };
  await returnNetwork();
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast after the network returned");
  await waitForFoehn("foehn strip after the network returned");
  await returnNetwork();
  await delay(1_500);
  offlineState.requestsAfterReturn = apiMocks.forecastRequests - requestsBeforeReturn;
  check(
    "the return of the network loads the open forecast once",
    offlineState.requestsAfterReturn === 1,
    String(offlineState.requestsAfterReturn),
  );
  offlineState.foehnRequestsAfterReturn = apiMocks.foehnRequests.length - foehnRequestsBeforeReturn;
  check(
    "the return of the network loads the foehn once",
    offlineState.foehnRequestsAfterReturn === 1,
    String(offlineState.foehnRequestsAfterReturn),
  );

  // A forecast saved three hours ago is due for a refresh. Without a network the page must still
  // show it with its age, marked as outdated, and say so when the user refreshes in vain.
  const leaveApp = async () => {
    await client.send("Page.navigate", { url: "about:blank" });
    await waitForExpression(client, `location.href === "about:blank"`, config.browser.interactionTimeoutMillis, "leave app");
  };
  await leaveApp();
  await client.send("Storage.clearDataForOrigin", { origin, storageTypes: "indexeddb" });
  const earlierClock = await client.send("Page.addScriptToEvaluateOnNewDocument", {
    source: `{ const now = Date.now.bind(Date); Date.now = () => now() - ${3 * 3_600_000}; }`,
  });
  apiMocks.modelRunClockOffsetMillis = -3 * 3_600_000;
  await client.send("Page.navigate", { url: `${appUrl}${SHAREABLE_HASH}` });
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast to save");
  await client.send("Page.removeScriptToEvaluateOnNewDocument", { identifier: earlierClock.identifier });
  apiMocks.modelRunClockOffsetMillis = 0;
  await leaveApp();
  // Its run is due for today and tomorrow, but not a day old: while the refresh is on its way, the
  // day after tomorrow is current and today outdated. A download time alone would age both.
  let answerRefresh;
  apiMocks.forecastGate = new Promise((resolve) => { answerRefresh = resolve; });
  await client.send("Page.navigate", { url: `${appUrl}${SHAREABLE_HASH.replace("day=0", "day=2")}` });
  const captionOf = (nodes) => nodes.find((node) => FORECAST_CAPTION.test(node.name.trim()))?.name.trim();
  const laterDayCaption = captionOf(await waitForAccessibility(
    client,
    (nodes) => isForecastReadyAccessibility(nodes) && captionOf(nodes) !== undefined,
    config.browser.forecastReadyTimeoutMillis,
    "the day after tomorrow of the saved forecast",
  ));
  await client.send("Page.navigate", { url: `${appUrl}${SHAREABLE_HASH}` });
  const todayCaption = captionOf(await waitForAccessibility(
    client,
    (nodes) => isForecastReadyAccessibility(nodes) && OUTDATED_CAPTION.test(captionOf(nodes) ?? ""),
    config.browser.forecastReadyTimeoutMillis,
    "today of the saved forecast",
  ));
  offlineState.runAgesDays = { laterDayCaption, todayCaption };
  check(
    "the run keeps the day after tomorrow current while today is outdated",
    !OUTDATED_CAPTION.test(laterDayCaption) && OUTDATED_CAPTION.test(todayCaption),
    `${laterDayCaption} / ${todayCaption}`,
  );
  await leaveApp();
  answerRefresh();
  apiMocks.forecastGate = undefined;
  await delay(500);
  apiMocks.offline = true;
  await client.send("Page.navigate", { url: `${appUrl}${SHAREABLE_HASH}` });
  const savedNodes = await waitForAccessibility(
    client,
    (nodes) => isForecastReadyAccessibility(nodes) && nodes.some((node) => OUTDATED_CAPTION.test(node.name.trim())),
    config.browser.forecastReadyTimeoutMillis,
    "saved forecast without a network",
  );
  offlineState.showsSavedForecast = isForecastReadyAccessibility(savedNodes) &&
    !savedNodes.some((node) => node.name.includes(REFRESH_FAILED_OFFLINE));
  check("without a network the saved forecast is shown as outdated", offlineState.showsSavedForecast);
  await clickAccessibleControl(client, "Refresh", config.browser.interactionTimeoutMillis);
  await waitForAccessibility(
    client,
    (nodes) => nodes.some((node) => node.name.includes(REFRESH_FAILED_OFFLINE)),
    config.browser.forecastReadyTimeoutMillis,
    "message after a refresh without a network",
  );
  apiMocks.offline = false;
  await clickAccessibleControl(client, "Refresh", config.browser.interactionTimeoutMillis);
  await waitForAccessibility(
    client,
    (nodes) => isForecastReadyAccessibility(nodes) && !nodes.some((node) => OUTDATED_CAPTION.test(node.name.trim())),
    config.browser.forecastReadyTimeoutMillis,
    "refresh after the network is back",
  );
  return offlineState;
}
