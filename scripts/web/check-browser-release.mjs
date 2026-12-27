#!/usr/bin/env node

import { existsSync, mkdirSync, writeFileSync } from "node:fs";
import { dirname, join, relative } from "node:path";
import { EXTERNAL_REQUESTS, installDeterministicApiMocks, waitOutMidnight } from "./lib/api-mocks.mjs";
import { CdpClient } from "./lib/cdp-client.mjs";
import { check } from "./lib/checks.mjs";
import { createPage, launchChrome, removeProfile, stopChrome } from "./lib/chrome.mjs";
import {
  config,
  configPath,
  cpuThrottleRate,
  distDirectory,
  forecastFixturePath,
  reportPath,
  repositoryRoot,
} from "./lib/config.mjs";
import { INTERACTIVE_ROLES, accessibilitySnapshot, evaluate } from "./lib/page.mjs";
import {
  consoleMessages,
  failures,
  networkFailures,
  requestedUrls,
  runtimeExceptions,
  settledReadings,
  transfers,
} from "./lib/run-state.mjs";
import { normalizeBasePath, startStaticServer } from "./lib/static-server.mjs";
import { formatBytes, toPosix } from "./lib/util.mjs";
import { exerciseAboutLinks, exerciseAboutScreen } from "./scenarios/about.mjs";
import { exerciseChartControls } from "./scenarios/chart-controls.mjs";
import { exerciseDayRow } from "./scenarios/day-row.mjs";
import { exerciseDialogsThroughAccessibility } from "./scenarios/dialogs-accessibility.mjs";
import { exerciseDialogsOverMap } from "./scenarios/dialogs-over-map.mjs";
import { exerciseDialogsOnShortScreen } from "./scenarios/dialogs-short-screen.mjs";
import { exerciseFavoriteEditor } from "./scenarios/favorite-editor.mjs";
import { exerciseFirstMap } from "./scenarios/first-map.mjs";
import { exerciseFirstStart } from "./scenarios/first-start.mjs";
import { exerciseFoehn } from "./scenarios/foehn.mjs";
import { exerciseForecastModes, exerciseModelSheet } from "./scenarios/forecast-views.mjs";
import { exerciseFullMap } from "./scenarios/full-map.mjs";
import { exerciseHistory } from "./scenarios/history.mjs";
import { exerciseKeyboardFocus } from "./scenarios/keyboard-focus.mjs";
import { exerciseLanguage } from "./scenarios/language.mjs";
import { exerciseLaunchSites } from "./scenarios/launch-sites.mjs";
import { exerciseLicenseDialog } from "./scenarios/licenses.mjs";
import { exerciseForecastMapPanel } from "./scenarios/map-panel.mjs";
import { exerciseMapTap } from "./scenarios/map-tap.mjs";
import { exerciseModelChoice } from "./scenarios/model-choice.mjs";
import { exerciseNarrowScreen } from "./scenarios/narrow-screen.mjs";
import { exerciseOffline } from "./scenarios/offline.mjs";
import { exercisePanes } from "./scenarios/panes.mjs";
import { exercisePhoneLandscape } from "./scenarios/phone-landscape.mjs";
import { exercisePhonePortrait } from "./scenarios/phone-portrait.mjs";
import { exercisePlaceActions } from "./scenarios/place-actions.mjs";
import { exercisePlaceName } from "./scenarios/place-name.mjs";
import { exercisePreferences } from "./scenarios/preferences.mjs";
import { exerciseSavedFavorite } from "./scenarios/saved-favorite.mjs";
import { exerciseSettingsOnForecast } from "./scenarios/settings-on-forecast.mjs";
import { exerciseSharedFavorites } from "./scenarios/shared-favorites.mjs";
import { exerciseSoftwareCompositing } from "./scenarios/software-compositing.mjs";
import { exerciseStartup } from "./scenarios/startup-page.mjs";
import { exerciseStorageNotice } from "./scenarios/storage-notice.mjs";
import { exerciseStuveHour } from "./scenarios/stuve-hour.mjs";
import { exerciseTerrainRequests } from "./scenarios/terrain.mjs";
import { exerciseTouch } from "./scenarios/touch.mjs";
import { exerciseUnusualStates } from "./scenarios/unusual-states.mjs";
import { exerciseWideWindows } from "./scenarios/wide-windows.mjs";

let chrome;
let browser;
let server;
let profileDirectory;

try {
  if (!existsSync(join(distDirectory, "index.html"))) {
    throw new Error(`Production index does not exist: ${relative(repositoryRoot, distDirectory)}`);
  }

  await waitOutMidnight();
  const staticServer = await startStaticServer();
  server = staticServer.server;
  const origin = `http://127.0.0.1:${staticServer.port}`;
  const baseUrl = `${origin}${normalizeBasePath(config.basePath)}`;
  const launched = await launchChrome();
  chrome = launched.process;
  profileDirectory = launched.profileDirectory;
  browser = await CdpClient.connect(await createPage(launched.debuggerUrl, "about:blank"));

  browser.on("Runtime.exceptionThrown", (params) => {
    runtimeExceptions.push(
      params.exceptionDetails?.exception?.description ??
        params.exceptionDetails?.text ??
        "Uncaught browser exception",
    );
  });
  browser.on("Runtime.consoleAPICalled", (params) => {
    const text = (params.args ?? [])
      .map((argument) => argument.value ?? argument.description ?? argument.type)
      .join(" ");
    consoleMessages.push(`${params.type}: ${text}`);
  });
  browser.on("Network.loadingFailed", (params) => {
    networkFailures.push(`${params.errorText}: ${params.blockedReason ?? params.type ?? "request"}`);
  });
  browser.on("Network.requestWillBeSent", (params) => {
    const requestedUrl = params.request?.url;
    if (requestedUrl) requestedUrls.push(requestedUrl);
  });
  const apiMocks = installDeterministicApiMocks(browser);
  await Promise.all([
    browser.send("Page.enable"),
    browser.send("Runtime.enable"),
    browser.send("DOM.enable"),
    browser.send("Accessibility.enable"),
    browser.send("Network.enable"),
    browser.send("Fetch.enable", { patterns: EXTERNAL_REQUESTS }),
  ]);
  await browser.send("Page.addScriptToEvaluateOnNewDocument", {
    source: `(() => {
      globalThis.__cloudbaseCopiedText = null;
      const clipboard = {
        writeText(value) {
          globalThis.__cloudbaseCopiedText = String(value);
          return Promise.resolve();
        }
      };
      try {
        Object.defineProperty(navigator, "clipboard", { configurable: true, value: clipboard });
      } catch {
        Object.defineProperty(Navigator.prototype, "clipboard", {
          configurable: true,
          get() { return clipboard; }
        });
      }
    })();`,
  });
  await browser.send("Emulation.setDeviceMetricsOverride", {
    width: 390,
    height: 844,
    deviceScaleFactor: 2,
    mobile: true,
  });

  const firstStart = await exerciseFirstStart(browser, baseUrl, apiMocks);
  const { initialTransfers, interactiveNodes, unnamedInteractiveNodes } = firstStart;
  const forecastModeResults = await exerciseForecastModes(browser);
  await exerciseModelSheet(browser);
  const firstMap = await exerciseFirstMap(browser, baseUrl, apiMocks, initialTransfers);
  const chartControls = await exerciseChartControls(browser);
  const favoriteRename = await exerciseFavoriteEditor(browser);
  const mapPanel = await exerciseForecastMapPanel(browser);
  const favorite = await exerciseSavedFavorite(browser);
  const preferences = await exercisePreferences(browser);
  await exerciseLaunchSites(browser, apiMocks, initialTransfers);
  await exerciseAboutScreen(browser);
  const offlineState = await exerciseOffline(browser, origin, baseUrl, apiMocks);
  const languageState = await exerciseLanguage(browser);

  const mapDialogs = await exerciseDialogsOverMap(browser, baseUrl);
  const accessibleDialogs = await exerciseDialogsThroughAccessibility(browser, baseUrl, apiMocks);
  const shortScreenDialogs = await exerciseDialogsOnShortScreen(browser, baseUrl);
  const narrowScreen = await exerciseNarrowScreen(browser, baseUrl, apiMocks);
  const storageNotice = await exerciseStorageNotice(browser, baseUrl);
  const sharedFavorites = await exerciseSharedFavorites(browser, baseUrl, apiMocks);
  const portrait = await exercisePhonePortrait(browser, baseUrl, apiMocks);
  const placeName = await exercisePlaceName(browser, baseUrl);
  const mapTap = await exerciseMapTap(browser, baseUrl, apiMocks);
  const dayRow = await exerciseDayRow(browser, baseUrl, apiMocks);
  // After the day row: the swipe loads the same model, and its saved forecast has no warmer day.
  const touch = await exerciseTouch(browser, baseUrl, apiMocks);
  const modelChoice = await exerciseModelChoice(browser, baseUrl, apiMocks);
  const terrainRequests = await exerciseTerrainRequests(browser, baseUrl, apiMocks);
  // Drops the saved forecasts at the end; the checks before it rely on theirs.
  const foehn = await exerciseFoehn(browser, baseUrl, apiMocks);
  await exerciseStuveHour(browser, baseUrl);
  await exerciseSettingsOnForecast(browser, baseUrl);
  const aboutLinks = await exerciseAboutLinks(browser, baseUrl);
  await exerciseLicenseDialog(browser, baseUrl);
  if (cpuThrottleRate > 1) await browser.send("Emulation.setCPUThrottlingRate", { rate: cpuThrottleRate });
  const history = await exerciseHistory(browser, baseUrl, apiMocks);
  const placeActions = await exercisePlaceActions(browser, baseUrl);
  const panes = await exercisePanes(browser, baseUrl, apiMocks);
  const landscape = await exercisePhoneLandscape(browser, baseUrl, apiMocks);
  const wideWindows = await exerciseWideWindows(browser, baseUrl);
  const keyboardFocus = await exerciseKeyboardFocus(browser, baseUrl, apiMocks);
  if (cpuThrottleRate > 1) await browser.send("Emulation.setCPUThrottlingRate", { rate: 1 });
  const fullMap = await exerciseFullMap(browser, origin, baseUrl, apiMocks);
  const softwareCompositing = await exerciseSoftwareCompositing(baseUrl);
  const startup = await exerciseStartup(launched.debuggerUrl, baseUrl);
  // An app left open here would react to the storage of the next pages first.
  await browser.send("Page.navigate", { url: "about:blank" });
  const unusualStates = await exerciseUnusualStates(launched.debuggerUrl, baseUrl);

  check(
    "deterministic API interception has no failures",
    apiMocks.failures.length === 0,
    apiMocks.failures.join("; "),
  );
  check(
    "complete parity journey has no uncaught browser exceptions",
    runtimeExceptions.length === 0,
    runtimeExceptions.join("; "),
  );
  const consoleErrors = consoleMessages.filter((message) => /^(?:error|assert):/u.test(message));
  check("complete parity journey logs no errors to the console", consoleErrors.length === 0, consoleErrors.join("; "));

  const report = {
    schemaVersion: 1,
    config: toPosix(relative(repositoryRoot, configPath)),
    baseUrl,
    startupMillis: firstStart.startupMillis,
    forecastReadyMillis: firstStart.forecastReadyMillis,
    initialTransferBytes: firstStart.initialTransferBytes,
    initialTransferGzipBytes: firstStart.initialTransferGzipBytes,
    initialTransfers,
    mapTransfers: firstMap.mapTransfers,
    accessibility: {
      interactiveNodeCount: interactiveNodes.length,
      namedInteractiveNodeCount: interactiveNodes.length - unnamedInteractiveNodes.length,
      unnamedInteractiveNodes,
      manualFavoriteInput: firstMap.manualInputValues,
    },
    parity: {
      forecastModes: forecastModeResults,
      confirmedHash: firstMap.confirmedHash,
      shareControlName: "Copy link",
      copiedShareUrl: firstMap.copiedShareUrl,
      sharedFavorites,
      mapSelection: firstMap.selectionState,
      favorite,
      chartControls,
      favoriteRename,
      mapPanel,
      mapDialogs,
      accessibleDialogs,
      shortScreenDialogs,
      narrowScreen,
      storageNotice,
      portrait,
      placeName,
      mapTap,
      touch,
      dayRow,
      foehn,
      modelChoice,
      terrainRequests,
      aboutLinks,
      history,
      placeActions,
      panes,
      landscape,
      wideWindows,
      keyboardFocus,
      fullMap,
      softwareCompositing,
      startup,
      unusualStates,
      offlineRecovery: offlineState,
      language: languageState,
      preferences,
    },
    deterministicApiMocks: {
      forecastFixture: toPosix(relative(repositoryRoot, forecastFixturePath)),
      forecastRequests: apiMocks.forecastRequests,
      forecastRequestParams: apiMocks.forecastRequestParams,
      offlineRequests: apiMocks.offlineRequests,
      failures: apiMocks.failures,
    },
    initialExceptions: firstStart.initialExceptions,
    runtimeExceptions,
    consoleMessages,
    networkFailures,
    passed: failures.length === 0,
    failures,
  };
  mkdirSync(dirname(reportPath), { recursive: true });
  writeFileSync(reportPath, `${JSON.stringify(report, null, 2)}\n`);

  console.log(`Startup: ${firstStart.startupMillis} ms`);
  console.log(`Forecast ready: ${firstStart.forecastReadyMillis} ms`);
  if (cpuThrottleRate > 1) console.log(`CPU throttled ${cpuThrottleRate}x in the window resize checks`);
  console.log(
    `Settled readings: ${settledReadings.count}, ${settledReadings.totalMillis} ms in all, ` +
      `longest ${settledReadings.longestMillis} ms, ` +
      `${settledReadings.unsettled} still moving after 8 s`,
  );
  console.log(
    `Initial transfer: ${formatBytes(firstStart.initialTransferBytes)} raw, ` +
      `${formatBytes(firstStart.initialTransferGzipBytes)} gzip`,
  );
  console.log(`Report: ${toPosix(relative(repositoryRoot, reportPath))}`);
  if (failures.length > 0) {
    console.error(`Browser release gate failed:\n- ${failures.join("\n- ")}`);
    process.exitCode = 1;
  } else {
    console.log("Browser release gate passed.");
  }
} catch (error) {
  const message = error instanceof Error ? error.message : String(error);
  console.error(error instanceof Error ? error.stack : error);
  const browserState = browser
    ? await evaluate(
      browser,
      `({
        readyState: document.readyState,
        rootChildren: document.querySelector("#cloudbase-app")?.childElementCount ?? -1,
        canvases: document.querySelectorAll("canvas").length,
        rootHtml: document.querySelector("#cloudbase-app")?.innerHTML?.slice(0, 1000) ?? "",
        firstChildShadowHtml: document.querySelector("#cloudbase-app")?.firstElementChild?.shadowRoot?.innerHTML?.slice(0, 1000) ?? "",
        bodyText: document.body?.innerText?.slice(0, 500) ?? "",
        location: location.href
      })`,
    ).catch((diagnosticError) => ({ diagnosticError: String(diagnosticError) }))
    : null;
  const accessibilityState = browser
    ? await accessibilitySnapshot(browser)
      .then((nodes) => nodes.filter((node) => INTERACTIVE_ROLES.has(node.role)))
      .catch((diagnosticError) => [{ diagnosticError: String(diagnosticError) }])
    : [];
  const caughtFailures = [
    ...failures,
    message,
    ...runtimeExceptions.map((runtimeError) => `Browser exception: ${runtimeError}`),
    ...networkFailures.map((networkError) => `Network failure: ${networkError}`),
  ];
  console.error(`Browser diagnostics: ${JSON.stringify({
    browserState,
    accessibilityState,
    runtimeExceptions,
    consoleMessages,
    networkFailures,
    transfers,
  })}`);
  mkdirSync(dirname(reportPath), { recursive: true });
  writeFileSync(
    reportPath,
    `${JSON.stringify({
      schemaVersion: 1,
      passed: false,
      failures: caughtFailures,
      browserState,
      accessibilityState,
      runtimeExceptions,
      consoleMessages,
      networkFailures,
      transfers,
    }, null, 2)}\n`,
  );
  process.exitCode = 1;
} finally {
  browser?.close();
  if (chrome) await stopChrome(chrome);
  if (server) await new Promise((resolveClose) => server.close(resolveClose));
  if (profileDirectory) removeProfile(profileDirectory);
}
