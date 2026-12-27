#!/usr/bin/env node

import { createServer } from "node:http";
import { Buffer } from "node:buffer";
import { existsSync, mkdirSync, mkdtempSync, readFileSync, rmSync, statSync, writeFileSync } from "node:fs";
import { dirname, extname, isAbsolute, join, relative, resolve, sep } from "node:path";
import { tmpdir } from "node:os";
import { spawn } from "node:child_process";
import { fileURLToPath } from "node:url";
import { gzipSync } from "node:zlib";
import { fingerprintDifferenceRatio, isChartDrawn, measureChartPixels } from "./chart-pixels.mjs";
import {
  FOEHN_SECTOR_POINTS,
  GATE_CUT_WAIT_MILLIS,
  foehnGateClockOffsetMillis,
  gateAnswerDate,
  foehnPressureBody,
  forecastFixtureForToday,
  isFoehnPressureRequest,
  repeatForecastDay,
  setGateMockClock,
  TERRAIN_CELL_URL,
  terrainCellBody,
  withDailyHigh,
} from "./forecast-fixture.mjs";

const repositoryRoot = resolve(dirname(fileURLToPath(import.meta.url)), "../..");
const configPath = resolve(repositoryRoot, process.argv[2] ?? "config/web-release-gates.json");
const config = JSON.parse(readFileSync(configPath, "utf8"));
const distDirectory = resolveFromRepository(config.distDirectory);
const reportPath = resolve(
  repositoryRoot,
  process.env.WEB_RELEASE_REPORT_DIR ?? "webApp/build/reports/release-gates",
  "browser.json",
);
// Opt-in: WEB_GATE_CPU_THROTTLE=<rate> slows the CPU of the page by that factor during the checks that
// resize the window (place history, panes, phone landscape), to reproduce a busy machine. Off by default.
const cpuThrottleRate = Number(process.env.WEB_GATE_CPU_THROTTLE ?? 1);
if (!Number.isFinite(cpuThrottleRate) || cpuThrottleRate < 1) {
  throw new Error(`WEB_GATE_CPU_THROTTLE must be a number of at least 1, not ${process.env.WEB_GATE_CPU_THROTTLE}`);
}
const forecastFixturePath = resolve(
  repositoryRoot,
  "app/src/fixtures/simulated/brauneck_icon_seamless_20260418.json",
);
const MOCK_LOCATION = Object.freeze({
  name: "Brauneck, Bavaria, Germany",
  latitude: 47.6631,
  longitude: 11.5217,
});
const MOCK_FAVORITE = { ...MOCK_LOCATION, id: "place:47.6631:11.5217", isFavorite: true };
// 150 m north of the mock location: near enough to belong to a favorite saved there.
const NEARBY_LOCATION = Object.freeze({ ...MOCK_LOCATION, latitude: 47.66445 });
const MAP_STYLE_HOST = "tiles.openfreemap.org";
const GEOCODING_HOST = "geocoding-api.open-meteo.com";
const OTHER_MAP_HOSTS = ["tile.opentopomap.org", "gibs.earthdata.nasa.gov", "server.arcgisonline.com"];
// Nothing outside the distribution answers for real, so an outage elsewhere cannot fail this gate.
const EXTERNAL_REQUESTS = [{ urlPattern: "https://*", requestStage: "Request" }];
// One transparent pixel.
const MAP_TILE =
  "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==";
const PANE_BORDER_WIDTH = 24;
const PANE_BORDER_NAME = "Resize map and forecast";
const PANE_CONTROL_NAMES = ["Close forecast", "Refresh", "Open forecast help", "Forecast model: ICON Seamless"];
const NAVIGATION_NAMES = ["Favorites", "Map", "Forecast", "Settings"];
const STATE_SUFFIXES = ["selected", "not selected"];
const FAVORITES_STORAGE_KEY = "cbp.kmp.favorites";
const FORECAST_LOAD_ERROR =
  "No connection to the forecast service. Check your internet connection and try again.";
const REFRESH_FAILED_OFFLINE = "Could not refresh: no connection.";
// The caption below the model button: the source, and the age only of an outdated forecast, which is spoken as such.
const FORECAST_CAPTION = /by open-meteo\.com(?: · \d+\s(?:min|h|days)\sold)?$/u;
// Open-Meteo's metadata file of one model, for example /data/dwd_icon_d2/static/meta.json.
const MODEL_RUN_PATH = /^\/data\/([a-z0-9_]+)\/static\/meta\.json$/u;
// The help row with the run the mock answers for Brauneck: ICON Seamless takes its ICON D2 member there.
const MODEL_RUN_ROW = /^Model run - .+ \(ICON D2\)$/u;
const OUTDATED_CAPTION = /^Outdated forecast\. by open-meteo\.com · 3\sh\sold$/u;
const USER_STATE_STORAGE_KEY = "cbp.kmp.user-state";
const TERRAIN_STORAGE_KEY = "cbp.kmp.terrain-heights";
const RENAMED_FAVORITE = "Brauneck west launch";
const STORAGE_NOTICE = "Saved in this browser";
const NOT_STORED_NOTICE = "Changes not saved";
const ANDROID_APP_BUTTON = "Get the Android app";
// Longer than a run of this gate, also on a slow machine.
const LONGEST_RUN_MILLIS = 6 * 60_000;
const DAY_CHIP = /^(?:Today|Mon|Tue|Wed|Thu|Fri|Sat|Sun)\s*\d/u;
const TOP_ALTITUDE_EXPRESSION =
  `(JSON.parse(localStorage.getItem("${USER_STATE_STORAGE_KEY}") ?? "{}").floats?.forecast_visible_top_altitude_km ?? 0)`;
// The modifier bit of the DevTools protocol.
const SHIFT_KEY = 8;
const TEXT_INPUT_ROLES = new Set(["textbox", "searchbox"]);
const INTERACTIVE_ROLES = new Set([
  "button",
  "checkbox",
  "combobox",
  "link",
  "menuitemradio",
  "option",
  "radio",
  "searchbox",
  "slider",
  "switch",
  "tab",
  "textbox",
]);
const COMPRESSIBLE_EXTENSIONS = new Set([
  ".css",
  ".html",
  ".js",
  ".json",
  ".map",
  ".mjs",
  ".svg",
  ".wasm",
]);
const CONTENT_TYPES = new Map([
  [".css", "text/css; charset=utf-8"],
  [".html", "text/html; charset=utf-8"],
  [".ico", "image/x-icon"],
  [".js", "text/javascript; charset=utf-8"],
  [".json", "application/json; charset=utf-8"],
  [".map", "application/json; charset=utf-8"],
  [".mjs", "text/javascript; charset=utf-8"],
  [".png", "image/png"],
  [".svg", "image/svg+xml"],
  [".wasm", "application/wasm"],
  [".webmanifest", "application/manifest+json; charset=utf-8"],
]);
// Compose replaces the DOM node of a control when it lays out again, so a node of the last snapshot
// can be gone, or not laid out yet, when its box is read.
const GONE_NODE = /Could not compute box model|No node with given id|Node with given id does not belong/u;
const failures = [];
const runtimeExceptions = [];
const consoleMessages = [];
const networkFailures = [];
const transfers = [];
const requestedUrls = [];
let chrome;
let browser;
let server;
let profileDirectory;
let manualInputValues = null;
let selectionState = null;
// How long the waits for a settled reading took; a wait that ran out shows a layout that kept moving.
const settledReadings = { count: 0, totalMillis: 0, longestMillis: 0, unsettled: 0 };

class CdpClient {
  static async connect(url) {
    const client = new CdpClient(url);
    await client.opened;
    return client;
  }

  constructor(url) {
    this.nextId = 1;
    this.pending = new Map();
    this.listeners = new Map();
    this.socket = new WebSocket(url);
    this.opened = new Promise((resolveOpen, reject) => {
      this.socket.addEventListener("open", resolveOpen, { once: true });
      this.socket.addEventListener("error", reject, { once: true });
    });
    this.socket.addEventListener("message", (event) => this.handleMessage(event.data));
  }

  send(method, params = {}) {
    const id = this.nextId++;
    this.socket.send(JSON.stringify({ id, method, params }));
    return new Promise((resolveResult, reject) => {
      this.pending.set(id, { resolve: resolveResult, reject });
    });
  }

  on(method, listener) {
    const listeners = this.listeners.get(method) ?? [];
    listeners.push(listener);
    this.listeners.set(method, listeners);
  }

  close() {
    this.socket.close();
  }

  handleMessage(data) {
    const message = JSON.parse(String(data));
    if (message.id) {
      const pending = this.pending.get(message.id);
      if (!pending) return;
      this.pending.delete(message.id);
      if (message.error) pending.reject(new Error(`${message.error.message} (${message.error.code})`));
      else pending.resolve(message.result);
      return;
    }
    for (const listener of this.listeners.get(message.method) ?? []) listener(message.params);
  }
}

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

  const shareableHash = "#/?lat=47.6631&lon=11.5217&name=Release%20Gate&model=icon_seamless&view=thermic&day=0&hour=12";
  const navigationStarted = performance.now();
  await browser.send("Page.navigate", { url: `${baseUrl}${shareableHash}` });
  await waitForExpression(
    browser,
    `(() => {
      const viewport = document.querySelector("#cloudbase-app")?.firstElementChild;
      const bounds = viewport?.getBoundingClientRect();
      return document.readyState === "complete" &&
        viewport != null &&
        bounds != null &&
        bounds.width > 0 &&
        bounds.height > 0;
    })()`,
    config.browser.startupBudgetMillis,
    "Compose application startup",
  );
  const startupMillis = Math.round(performance.now() - navigationStarted);
  const forecastReadyAccessibility = await waitForForecastReady(
    browser,
    config.browser.forecastReadyTimeoutMillis,
    "initial forecast",
  );
  const forecastReadyMillis = Math.round(performance.now() - navigationStarted);
  await waitForTransferQuiet();
  const initialTransferCount = transfers.length;
  const initialTransfers = transfers.slice(0, initialTransferCount);
  const initialTransferBytes = sum(initialTransfers.map((transfer) => transfer.bytes));
  const initialTransferGzipBytes = sum(initialTransfers.map((transfer) => transfer.gzipBytes));

  const documentState = await evaluate(browser, `({
    title: document.title,
    language: document.documentElement.lang,
    viewport: document.querySelector('meta[name="viewport"]')?.content ?? "",
    manifest: document.querySelector('link[rel="manifest"]')?.getAttribute("href") ?? "",
    favicon: document.querySelector('link[rel="icon"]')?.getAttribute("href") ?? "",
    hash: location.hash,
    viewportWidth: document.querySelector("#cloudbase-app")?.firstElementChild?.getBoundingClientRect().width ?? 0,
    viewportHeight: document.querySelector("#cloudbase-app")?.firstElementChild?.getBoundingClientRect().height ?? 0
  })`);
  check("document title", documentState.title === "Cloudbase Predictor", documentState.title);
  check("document language", documentState.language === "en", documentState.language);
  check("responsive viewport metadata", documentState.viewport.includes("width=device-width"));
  check("web app manifest", documentState.manifest.length > 0, documentState.manifest);
  check(
    "favicon is linked and published",
    documentState.favicon.length > 0 && existsSync(join(distDirectory, documentState.favicon)),
    documentState.favicon,
  );
  check("shareable forecast URL survives startup", documentState.hash === shareableHash, documentState.hash);
  check(
    "Compose viewport is visible",
    documentState.viewportWidth > 0 && documentState.viewportHeight > 0,
    `${documentState.viewportWidth}x${documentState.viewportHeight}`,
  );
  check(
    "loaded forecast UI is ready (not a canvas-only loading or error state)",
    forecastReadyAccessibility !== null,
  );
  check(
    `forecast ready <= ${config.browser.forecastReadyTimeoutMillis} ms`,
    forecastReadyMillis <= config.browser.forecastReadyTimeoutMillis,
    `${forecastReadyMillis} ms`,
  );
  check(
    `startup <= ${config.browser.startupBudgetMillis} ms`,
    startupMillis <= config.browser.startupBudgetMillis,
    `${startupMillis} ms`,
  );
  check(
    `initial transfer <= ${formatBytes(config.bundle.maximumInitialTransferBytes)}`,
    initialTransferBytes <= config.bundle.maximumInitialTransferBytes,
    formatBytes(initialTransferBytes),
  );
  check(
    `initial gzip transfer <= ${formatBytes(config.bundle.maximumInitialTransferGzipBytes)}`,
    initialTransferGzipBytes <= config.bundle.maximumInitialTransferGzipBytes,
    formatBytes(initialTransferGzipBytes),
  );

  const initialExceptions = [...runtimeExceptions];
  check("startup has no uncaught browser exceptions", initialExceptions.length === 0, initialExceptions.join("; "));

  const accessibility = forecastReadyAccessibility;
  const interactiveNodes = accessibility.filter((node) => INTERACTIVE_ROLES.has(node.role));
  const unnamedInteractiveNodes = interactiveNodes.filter((node) => node.name.trim().length === 0);
  check(
    `at least ${config.browser.minimumNamedInteractiveNodes} named interactive controls`,
    interactiveNodes.length - unnamedInteractiveNodes.length >= config.browser.minimumNamedInteractiveNodes,
    String(interactiveNodes.length - unnamedInteractiveNodes.length),
  );
  check(
    `at most ${config.browser.maximumUnnamedInteractiveNodes} unnamed interactive controls`,
    unnamedInteractiveNodes.length <= config.browser.maximumUnnamedInteractiveNodes,
    unnamedInteractiveNodes.map((node) => node.role).join(", "),
  );
  for (const requiredName of config.browser.requiredNavigationNames) {
    check(
      `accessible navigation control: ${requiredName}`,
      interactiveNodes.some((node) => node.name.trim() === requiredName),
    );
  }
  check(
    "deterministic forecast fixture was requested",
    apiMocks.forecastRequests > 0,
    String(apiMocks.forecastRequests),
  );
  check(
    "the forecast download asks for the ICON D2 run past the redirect",
    apiMocks.modelRunPaths.length > 0 && apiMocks.modelRunPaths.every((path) => path === "dwd_icon_d2_native"),
    apiMocks.modelRunPaths.join(", "),
  );

  const forecastModeResults = await exerciseForecastModes(browser);

  // Forecast model selector: pill opens an in-canvas sheet listing every model with Best Effort
  // last (mirrors Android's model list). Opened and closed without changing the model so
  // the deterministic forecast request contract (icon_seamless) is preserved.
  await clickAccessibleControl(browser, "Forecast model: ICON Seamless", config.browser.interactionTimeoutMillis);
  await waitForAccessibleControl(
    browser,
    "Forecast model option: ICON Seamless selected",
    config.browser.interactionTimeoutMillis,
    "forecast model sheet",
  );
  const modelSheetNodes = await accessibilitySnapshot(browser);
  const modelSheetListsBestEffort =
    findAccessibleControl(modelSheetNodes, "Forecast model option: Best Effort not selected") !== undefined;
  check("forecast model sheet lists all models including Best Effort", modelSheetListsBestEffort);
  await clickAccessibleControl(browser, "Close", config.browser.interactionTimeoutMillis);

  // Launch sites are on by default, like on Android. Turn them off before the first map visit: the
  // favorite journey below then sees no launch site merged with the saved location, and the map
  // must not request launch-site data while the feature is disabled. The persistence journey turns
  // them on again.
  const launchSitesControlName = config.browser.persistenceSelections
    .find((selection) => selection.id === "launch-sites").controlName;
  // On a phone the settings open from the map, so go there by address to keep the map unvisited.
  await evaluate(browser, `location.hash = location.hash.replace(/^#[^?]*/u, "#/settings")`);
  const defaultLaunchSitesNodes = await waitForAccessibility(
    browser,
    (nodes) => findAccessibleControl(nodes, launchSitesControlName) !== undefined,
    config.browser.interactionTimeoutMillis,
    "launch-site toggle",
  );
  const defaultLaunchSitesControl = findAccessibleControl(defaultLaunchSitesNodes, launchSitesControlName);
  check(
    "launch sites are shown by default",
    accessibleNodeMatchesState(defaultLaunchSitesControl, "checked"),
    describeAccessibleState(defaultLaunchSitesControl),
  );
  await clickAccessibleControl(browser, launchSitesControlName, config.browser.interactionTimeoutMillis);
  await waitForAccessibility(
    browser,
    (nodes) => accessibleControlHasExpectedState(nodes, {
      controlName: launchSitesControlName,
      expectedState: "unchecked",
    }),
    config.browser.interactionTimeoutMillis,
    "launch sites turned off",
  );
  const disabledMapTransfersStart = transfers.length;

  await clickAccessibleControl(browser, "Back", config.browser.interactionTimeoutMillis);
  await waitForExpression(
    browser,
    `document.querySelector(".cloudbase-map-root") !== null &&
      document.querySelector(".cloudbase-map-canvas") !== null`,
    config.browser.mapMountTimeoutMillis,
    "MapLibre DOM adapter mount",
  );
  await waitForExpression(
    browser,
    `document.querySelector(".cloudbase-map-canvas canvas") !== null`,
    config.browser.mapMountTimeoutMillis,
    "MapLibre canvas mount",
  );
  await waitForTransferQuiet();
  const mapState = await evaluate(browser, `({
    rootLabel: document.querySelector(".cloudbase-map-root")?.getAttribute("aria-label") ?? "",
    geolocationLabel: document.querySelector(".cloudbase-map-geolocate")?.getAttribute("aria-label") ?? "",
    mapCanvasCount: document.querySelectorAll(".cloudbase-map-canvas canvas").length
  })`);
  check("map adapter has an accessible label", mapState.rootLabel.length > 0, mapState.rootLabel);
  check(
    "map geolocation control has an accessible label",
    mapState.geolocationLabel.length > 0,
    mapState.geolocationLabel,
  );
  check("MapLibre canvas mounts", mapState.mapCanvasCount > 0, String(mapState.mapCanvasCount));
  const disabledLaunchTransfers = transfers
    .slice(disabledMapTransfersStart)
    .filter((transfer) => transfer.path.startsWith("data/launch-sites"));
  check(
    "launch-site data is not requested on the map while disabled",
    disabledLaunchTransfers.length === 0,
    disabledLaunchTransfers.map((transfer) => transfer.path).join(", "),
  );

  // The map camera is written to the durable user-state document on load, so it can be restored
  // (default Berlin) on the next open/reload, matching Android's SharedPreferencesMapCameraStore.
  let cameraPersisted = false;
  try {
    await waitForExpression(
      browser,
      `(localStorage.getItem(${JSON.stringify(USER_STATE_STORAGE_KEY)}) ?? "").includes("map_camera_latitude")`,
      config.browser.interactionTimeoutMillis,
      "map camera persistence",
    );
    cameraPersisted = true;
  } catch {
    cameraPersisted = false;
  }
  check("map camera is persisted to durable storage after opening the map", cameraPersisted);

  // The map offers its layers in a menu behind one of its buttons at the bottom right.
  const hasLayerMenu = findAccessibleControl(await accessibilitySnapshot(browser), "Map layer") !== undefined;
  if (hasLayerMenu) await clickAccessibleControl(browser, "Map layer", config.browser.interactionTimeoutMillis);
  const mapAccessibility = await accessibilitySnapshot(browser);
  const geolocationControl = findAccessibleControl(mapAccessibility, "Near me");
  check(
    "map geolocation control is present in the accessibility tree",
    geolocationControl !== undefined,
  );
  for (const layerName of config.browser.requiredMapLayerNames) {
    check(
      `accessible map-layer control: ${layerName}`,
      findAccessibleControl(mapAccessibility, layerName) !== undefined,
    );
  }
  const initialLayerControl = findAccessibleControl(mapAccessibility, "Streets");
  check(
    "default map layer exposes pressed accessibility state",
    accessibleNodeMatchesState(initialLayerControl, "selected"),
    describeAccessibleState(initialLayerControl),
  );
  if (hasLayerMenu) await clickAccessibleControl(browser, "Map layer", config.browser.interactionTimeoutMillis);
  // The manual-add form is the map's only text input: it accepts a name plus coordinates in decimal,
  // DMS, or N/E notation and saves the result as a favorite, exactly like Android's ManualFavoriteDialog.
  await clickAccessibleControl(browser, "Add a location manually", config.browser.interactionTimeoutMillis);
  const manualFormAccessibility = await waitForAccessibility(
    browser,
    (nodes) => findAccessibleTextInput(nodes, "Favorite name") !== undefined &&
      findAccessibleTextInput(nodes, "Coordinates") !== undefined,
    config.browser.interactionTimeoutMillis,
    "manual-favorite form",
  );
  const manualNameInput = findAccessibleTextInput(manualFormAccessibility, "Favorite name");
  const manualCoordinatesInput = findAccessibleTextInput(manualFormAccessibility, "Coordinates");
  check("accessible manual-favorite name input", manualNameInput !== undefined);
  check("accessible manual-favorite coordinates input", manualCoordinatesInput !== undefined);
  check(
    "manual-favorite inputs are focusable",
    manualNameInput?.backendDOMNodeId !== undefined && manualCoordinatesInput?.backendDOMNodeId !== undefined,
  );
  await exerciseTextInput(browser, manualNameInput.backendDOMNodeId, MOCK_LOCATION.name);
  await exerciseTextInput(
    browser,
    manualCoordinatesInput.backendDOMNodeId,
    `${MOCK_LOCATION.latitude}, ${MOCK_LOCATION.longitude}`,
  );
  const typedManualInput = await accessibilitySnapshot(browser);
  manualInputValues = {
    name: findAccessibleTextInput(typedManualInput, "Favorite name")?.value ?? "",
    coordinates: findAccessibleTextInput(typedManualInput, "Coordinates")?.value ?? "",
  };
  check(
    "manual-favorite form accepts keyboard input",
    manualInputValues.name === MOCK_LOCATION.name &&
      manualInputValues.coordinates === `${MOCK_LOCATION.latitude}, ${MOCK_LOCATION.longitude}`,
    JSON.stringify(manualInputValues),
  );

  await clickAccessibleControl(browser, "Save", config.browser.interactionTimeoutMillis);
  const favoriteMarkerSelector =
    `.cloudbase-map-canvas [aria-label=${JSON.stringify(MOCK_LOCATION.name)}]`;
  await waitForExpression(
    browser,
    `document.querySelector(${JSON.stringify(favoriteMarkerSelector)}) !== null &&
      document.querySelector(".cloudbase-map-manual-form")?.style.display === "none"`,
    config.browser.interactionTimeoutMillis,
    "favorite saved from the manual-add form",
  );
  check("manually added location is written to durable browser storage", await localStorageHas(browser, FAVORITES_STORAGE_KEY));
  // The first save tells where favorites are stored. exerciseFavoriteEditor saves again later,
  // before and after a reload, and expects no second notice.
  await waitForAccessibility(browser, hasStorageNotice, config.browser.interactionTimeoutMillis, "storage notice");
  await clickControlWithMouse(browser, "OK", config.browser.interactionTimeoutMillis);
  await waitForAccessibility(
    browser,
    (nodes) => !hasStorageNotice(nodes),
    config.browser.interactionTimeoutMillis,
    "storage notice closed over the map",
  );

  // Tapping the favorite marker selects it (Android snaps to a favorite within ~200 m of the tap).
  await evaluate(browser, `document.querySelector(${JSON.stringify(favoriteMarkerSelector)}).click()`);
  await waitForExpression(
    browser,
    `document.querySelector(".cloudbase-map-selection-card")?.style.display === "flex" &&
      document.querySelector(".cloudbase-map-confirm")?.disabled === false &&
      document.querySelector(".cloudbase-map-selection-label")?.textContent === ${JSON.stringify(MOCK_LOCATION.name)}`,
    config.browser.interactionTimeoutMillis,
    "deterministic map selection",
  );
  selectionState = await evaluate(browser, `({
    label: document.querySelector(".cloudbase-map-selection-label")?.textContent ?? "",
    confirmLabel: document.querySelector(".cloudbase-map-confirm")?.textContent ?? ""
  })`);
  check(
    "tapping a favorite marker selects that location",
    selectionState.label === MOCK_LOCATION.name,
    selectionState.label,
  );
  check(
    "map selection exposes Show forecast",
    selectionState.confirmLabel === "Show forecast",
    selectionState.confirmLabel,
  );

  await waitForTransferQuiet();
  const mapTransferEndCount = transfers.length;
  const mapTransfers = transfers.slice(initialTransferCount, mapTransferEndCount);
  const mapLazyAssetPattern = new RegExp(config.browser.mapLazyAssetPattern, "iu");
  const isMapLibreTransfer = (transfer) => transferMatchesMapLibre(
    transfer,
    mapLazyAssetPattern,
    config.browser.mapLazyAssetMarkers ?? [],
  );
  check(
    "MapLibre assets are absent from initial startup transfers",
    initialTransfers.every((transfer) => !isMapLibreTransfer(transfer)),
    initialTransfers.map((transfer) => transfer.path).join(", "),
  );
  check(
    "MapLibre chunk loads only after opening the map",
    mapTransfers.some(isMapLibreTransfer),
    mapTransfers.map((transfer) => transfer.path).join(", "),
  );

  await clickAccessibleControl(browser, "Show forecast", config.browser.interactionTimeoutMillis);
  const confirmedForecastAccessibility = await waitForForecastReady(
    browser,
    config.browser.forecastReadyTimeoutMillis,
    "forecast selected from the map",
  );
  const confirmedHash = await evaluate(browser, "location.hash");
  check(
    "map selection navigates to a complete shareable forecast URL",
    isCompleteForecastHash(confirmedHash, MOCK_LOCATION),
    confirmedHash,
  );
  check(
    "confirmed forecast belongs to a favorite",
    findAccessibleControl(confirmedForecastAccessibility, "Edit favorite") !== undefined,
  );
  await evaluate(browser, "globalThis.__cloudbaseCopiedText = null");
  await clickAccessibleControl(browser, "Edit favorite", config.browser.interactionTimeoutMillis);
  await clickAccessibleControl(browser, "Copy link", config.browser.interactionTimeoutMillis);
  // The address of today follows the calendar and names no hour that nobody chose; a link that is sent names
  // the day and the hour on the screen.
  const confirmedDay = firstShownDay(confirmedForecastAccessibility, apiMocks.today);
  const expectedShareUrl = `${baseUrl}${confirmedHash}&hour=12`.replace("day=0", `date=${confirmedDay}`);
  await waitForExpression(
    browser,
    `globalThis.__cloudbaseCopiedText === ${JSON.stringify(expectedShareUrl)}`,
    config.browser.interactionTimeoutMillis,
    "Copy link clipboard write",
  );
  const copiedShareUrl = await evaluate(browser, "globalThis.__cloudbaseCopiedText");
  check("Copy link writes the complete shareable URL", copiedShareUrl === expectedShareUrl, copiedShareUrl);

  const chartControls = await exerciseChartControls(browser);
  const favoriteRename = await exerciseFavoriteEditor(browser);
  const mapPanel = await exerciseForecastMapPanel(browser);
  const favoriteStorageBeforeReload = await localStorageHas(browser, FAVORITES_STORAGE_KEY);
  check("favorite is written to durable browser storage", favoriteStorageBeforeReload);

  // On a phone the list of favorites opens from the Favorites chip on the map, as in the Android app. It is
  // the list of places: the name of a favorite is the button that opens its forecast.
  const favoritesListShows = (nodes) =>
    isPlacesListOpen(nodes) && findAccessibleControl(nodes, MOCK_LOCATION.name) !== undefined;
  const waitFavoritesList = (label) =>
    waitForAccessibility(browser, favoritesListShows, config.browser.interactionTimeoutMillis, label)
      .then(() => true, () => false);
  await clickAccessibleControl(browser, "Open map", config.browser.interactionTimeoutMillis);
  await clickAccessibleControl(browser, "Favorites", config.browser.interactionTimeoutMillis);
  const favoriteBeforeReload = await waitFavoritesList("Favorites dialog");
  check("Favorites dialog displays the saved location", favoriteBeforeReload, MOCK_LOCATION.name);
  await clickAccessibleControl(browser, "Close", config.browser.interactionTimeoutMillis);

  await reloadCurrentPage(browser);
  await clickAccessibleControl(browser, "Favorites", config.browser.interactionTimeoutMillis);
  const favoriteAfterReload = await waitFavoritesList("Favorites dialog after reload");
  const favoriteStorageAfterReload = await localStorageHas(browser, FAVORITES_STORAGE_KEY);
  check("favorite remains visible after reload", favoriteAfterReload, MOCK_LOCATION.name);
  check("favorite storage remains present after reload", favoriteStorageAfterReload);
  await clickAccessibleControl(browser, "Close", config.browser.interactionTimeoutMillis);

  await clickAccessibleControl(browser, "Settings", config.browser.interactionTimeoutMillis);
  await waitForAccessibility(
    browser,
    (nodes) => nodes.some((node) => node.name.trim() === "Settings") &&
      config.browser.persistenceSelections.every(
        (selection) => findAccessibleControl(nodes, selection.controlName) !== undefined,
      ),
    config.browser.interactionTimeoutMillis,
    "Settings controls",
  );
  const preferenceResultsBeforeReload = await selectAndVerifyPreferences(browser);
  const preferenceStorageBeforeReload = await localStorageHas(browser, USER_STATE_STORAGE_KEY);
  check("preferences are written to durable browser storage", preferenceStorageBeforeReload);

  await reloadCurrentPage(browser);
  await waitForAccessibility(
    browser,
    (nodes) => nodes.some((node) => node.name.trim() === "Settings") &&
      config.browser.persistenceSelections.every(
        (selection) => accessibleControlHasExpectedState(nodes, selection),
      ),
    config.browser.interactionTimeoutMillis,
    "persisted Settings controls",
  );
  const preferenceResultsAfterReload = await readPreferenceStates(browser);
  const preferenceStorageAfterReload = await localStorageHas(browser, USER_STATE_STORAGE_KEY);
  for (const result of preferenceResultsAfterReload) {
    check(`${result.id} preference survives reload`, result.matches, result.state);
  }
  check("preference storage remains present after reload", preferenceStorageAfterReload);

  // --- ParaglidingEarth launch-site snapshot journey ---
  // The build-time snapshot must be published in the same distribution and be structurally valid.
  const launchManifestFile = join(distDirectory, "data", "launch-sites", "manifest.json");
  const launchSnapshotPresent = existsSync(launchManifestFile);
  check("launch-site snapshot is published in the distribution", launchSnapshotPresent);
  if (launchSnapshotPresent) {
    const launchManifest = JSON.parse(readFileSync(launchManifestFile, "utf8"));
    check(
      "launch-site manifest declares a positive site count",
      Number(launchManifest.siteCount) > 0,
      String(launchManifest.siteCount),
    );
    check(
      "launch-site manifest declares ParaglidingEarth attribution and license",
      launchManifest.source?.name === "ParaglidingEarth" &&
        String(launchManifest.source?.license ?? "").length > 0,
      `${launchManifest.source?.name} / ${launchManifest.source?.license}`,
    );
  }

  // Launch sites are on by default, but their data loads only with the map: nothing under
  // data/launch-sites is requested while the forecast route starts up.
  check(
    "launch-site data is not requested during forecast startup",
    initialTransfers.every((transfer) => !transfer.path.startsWith("data/launch-sites")),
    initialTransfers.filter((transfer) => transfer.path.startsWith("data/launch-sites")).map((transfer) => transfer.path).join(", "),
  );

  // The persistence journey turned "Show paragliding launch sites" back on; open the map (route is
  // centered on the deterministic location) and confirm the tiles for the viewport are loaded.
  const launchTransfersStart = transfers.length;
  await clickAccessibleControl(browser, "Back", config.browser.interactionTimeoutMillis);
  await waitForExpression(
    browser,
    `document.querySelector(".cloudbase-map-canvas canvas") !== null`,
    config.browser.mapMountTimeoutMillis,
    "map re-mount with launch sites enabled",
  );
  // The map must be VISIBLY composited, not merely mounted: MapLibre's lazy-loaded CSS once
  // overrode the host's position and collapsed it to zero height, so the fully drawn canvas was
  // clipped to a grey rectangle on every platform while all DOM-presence checks stayed green.
  const mapCanvasGeometry = await evaluate(browser, `(() => {
    const host = document.querySelector(".cloudbase-map-canvas");
    const canvas = document.querySelector(".cloudbase-map-canvas canvas");
    const rect = canvas ? canvas.getBoundingClientRect() : null;
    return {
      hostHeight: host ? host.clientHeight : 0,
      hostPosition: host ? getComputedStyle(host).position : "",
      canvasWidth: rect ? Math.round(rect.width) : 0,
      canvasHeight: rect ? Math.round(rect.height) : 0
    };
  })()`);
  check(
    "map canvas is visibly composited",
    mapCanvasGeometry.hostPosition === "absolute" &&
      mapCanvasGeometry.hostHeight >= 200 &&
      mapCanvasGeometry.canvasWidth >= 200 &&
      mapCanvasGeometry.canvasHeight >= 200,
    `host=${mapCanvasGeometry.hostHeight}px/${mapCanvasGeometry.hostPosition} ` +
      `canvas=${mapCanvasGeometry.canvasWidth}x${mapCanvasGeometry.canvasHeight}`,
  );
  await waitForExpression(
    browser,
    `document.querySelectorAll(".cloudbase-launch-marker").length > 0`,
    config.browser.mapMountTimeoutMillis,
    "launch-site markers",
  );
  const launchMarkerState = await evaluate(browser, `({
    markerCount: document.querySelectorAll(".cloudbase-launch-marker").length,
    attributionVisible: document.querySelector(".cloudbase-map-launch-attribution")?.style.display === "block",
    attributionText: document.querySelector(".cloudbase-map-launch-attribution")?.textContent ?? ""
  })`);
  check(
    "launch-site markers render after enabling the feature",
    launchMarkerState.markerCount > 0,
    String(launchMarkerState.markerCount),
  );
  check(
    "launch-site attribution is visible with ParaglidingEarth and CC BY-SA 3.0",
    launchMarkerState.attributionVisible &&
      launchMarkerState.attributionText.includes("ParaglidingEarth") &&
      launchMarkerState.attributionText.includes("CC BY-SA 3.0"),
    launchMarkerState.attributionText,
  );

  await waitForTransferQuiet();
  const launchDataTransfers = transfers
    .slice(launchTransfersStart)
    .filter((transfer) => transfer.path.startsWith("data/launch-sites"));
  check(
    "launch-site manifest is fetched from the same-origin snapshot",
    launchDataTransfers.some((transfer) => transfer.path === "data/launch-sites/manifest.json"),
    launchDataTransfers.map((transfer) => transfer.path).join(", "),
  );
  check(
    "launch-site tiles are fetched from the same-origin snapshot",
    launchDataTransfers.some((transfer) => transfer.path.startsWith("data/launch-sites/tiles/")),
    launchDataTransfers.map((transfer) => transfer.path).join(", "),
  );

  // Clicking a launch marker opens a detailed selection card with attribution and Show forecast.
  await evaluate(
    browser,
    `document.querySelector(".cloudbase-launch-marker").dispatchEvent(new MouseEvent("click", { bubbles: true }))`,
  );
  await waitForExpression(
    browser,
    `document.querySelector(".cloudbase-map-selection-detail")?.style.display === "block"`,
    config.browser.interactionTimeoutMillis,
    "launch-site selection card",
  );
  const launchCard = await evaluate(browser, `({
    label: document.querySelector(".cloudbase-map-selection-label")?.textContent ?? "",
    detail: document.querySelector(".cloudbase-map-selection-detail")?.textContent ?? "",
    source: document.querySelector(".cloudbase-map-selection-source")?.textContent ?? "",
    confirmLabel: document.querySelector(".cloudbase-map-confirm")?.textContent ?? "",
    confirmEnabled: document.querySelector(".cloudbase-map-confirm")?.disabled === false
  })`);
  check("launch-site selection card shows the site name", launchCard.label.length > 0, launchCard.label);
  check(
    "launch-site selection card shows launch details",
    /Altitude|Wind|Activities/u.test(launchCard.detail),
    launchCard.detail.replace(/\n/gu, " | "),
  );
  check(
    "launch-site selection card shows ParaglidingEarth attribution",
    launchCard.source.includes("ParaglidingEarth") && launchCard.source.includes("CC BY-SA 3.0"),
    launchCard.source,
  );
  check(
    "launch-site selection exposes an enabled Show forecast control",
    launchCard.confirmLabel === "Show forecast" && launchCard.confirmEnabled,
    `${launchCard.confirmLabel} (enabled=${launchCard.confirmEnabled})`,
  );

  await exercisePlacesSheets(browser, apiMocks);

  // The browser must never contact ParaglidingEarth directly — the snapshot is same-origin only.
  const paraglidingRequests = requestedUrls.filter((url) => /paragliding\.?earth|paraglidingearth\.com/iu.test(url));
  check(
    "browser never requests ParaglidingEarth directly",
    paraglidingRequests.length === 0,
    paraglidingRequests.join(", "),
  );

  await clickAccessibleControl(browser, "Settings", config.browser.interactionTimeoutMillis);
  await clickAccessibleControl(browser, "About", config.browser.interactionTimeoutMillis);
  const aboutSourceControl = await waitForAccessibleControl(
    browser,
    "Source code on GitHub",
    config.browser.interactionTimeoutMillis,
    "About screen",
  );
  const aboutForecastAttribution = findAccessibleControl(
    await accessibilitySnapshot(browser),
    "Open-Meteo",
  );
  check("About screen exposes the source-code link", aboutSourceControl !== undefined);
  check("About screen exposes data-source attribution", aboutForecastAttribution !== undefined);

  // --- Offline forecast and recovery ---
  // A location without a cached forecast, opened while the network is down, must show the load
  // error with Retry rather than a spinner, and Retry must load the forecast once the network is
  // back. The page is left first so the forecast cache can be cleared without an open connection.
  await browser.send("Page.navigate", { url: "about:blank" });
  await waitForExpression(browser, `location.href === "about:blank"`, config.browser.interactionTimeoutMillis, "leave app");
  await browser.send("Storage.clearDataForOrigin", { origin, storageTypes: "indexeddb" });
  apiMocks.offline = true;
  const offlineRequestsBefore = apiMocks.offlineRequests;
  await browser.send("Page.navigate", { url: `${baseUrl}${shareableHash}` });
  const offlineErrorNodes = await waitForAccessibility(
    browser,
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
  await clickAccessibleControl(browser, "Retry", config.browser.interactionTimeoutMillis);
  const recoveredNodes = await waitForForecastReady(browser, config.browser.forecastReadyTimeoutMillis, "forecast after Retry");
  offlineState.recovered = !recoveredNodes.some((node) => node.name.trim() === FORECAST_LOAD_ERROR);
  check("Retry loads the forecast once the network is back", offlineState.recovered);

  // A forecast saved three hours ago is due for a refresh. Without a network the page must still
  // show it with its age, marked as outdated, and say so when the user refreshes in vain.
  const leaveApp = async () => {
    await browser.send("Page.navigate", { url: "about:blank" });
    await waitForExpression(browser, `location.href === "about:blank"`, config.browser.interactionTimeoutMillis, "leave app");
  };
  await leaveApp();
  await browser.send("Storage.clearDataForOrigin", { origin, storageTypes: "indexeddb" });
  const earlierClock = await browser.send("Page.addScriptToEvaluateOnNewDocument", {
    source: `{ const now = Date.now.bind(Date); Date.now = () => now() - ${3 * 3_600_000}; }`,
  });
  apiMocks.modelRunClockOffsetMillis = -3 * 3_600_000;
  // A week, so that the saved forecast has a day after tomorrow; the refresh below answers a week too,
  // or it would be refused for having fewer days than the saved one.
  apiMocks.repeatsDay = true;
  await browser.send("Page.navigate", { url: `${baseUrl}${shareableHash}` });
  await waitForForecastReady(browser, config.browser.forecastReadyTimeoutMillis, "forecast to save");
  await browser.send("Page.removeScriptToEvaluateOnNewDocument", { identifier: earlierClock.identifier });
  apiMocks.modelRunClockOffsetMillis = 0;
  await leaveApp();
  // Its run is due for today and tomorrow, but not a day old: while the refresh is on its way, the
  // day after tomorrow is current and today outdated. A download time alone would age both.
  let answerRefresh;
  apiMocks.forecastGate = new Promise((resolve) => { answerRefresh = resolve; });
  await browser.send("Page.navigate", { url: `${baseUrl}${shareableHash.replace("day=0", "day=2")}` });
  const captionOf = (nodes) => nodes.find((node) => FORECAST_CAPTION.test(node.name.trim()))?.name.trim();
  const laterDayCaption = captionOf(await waitForAccessibility(
    browser,
    (nodes) => isForecastReadyAccessibility(nodes) && captionOf(nodes) !== undefined,
    config.browser.forecastReadyTimeoutMillis,
    "the day after tomorrow of the saved forecast",
  ));
  await browser.send("Page.navigate", { url: `${baseUrl}${shareableHash}` });
  const todayCaption = captionOf(await waitForAccessibility(
    browser,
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
  await browser.send("Page.navigate", { url: `${baseUrl}${shareableHash}` });
  const savedNodes = await waitForAccessibility(
    browser,
    (nodes) => isForecastReadyAccessibility(nodes) && nodes.some((node) => OUTDATED_CAPTION.test(node.name.trim())),
    config.browser.forecastReadyTimeoutMillis,
    "saved forecast without a network",
  );
  offlineState.showsSavedForecast = isForecastReadyAccessibility(savedNodes) &&
    !savedNodes.some((node) => node.name.includes(REFRESH_FAILED_OFFLINE));
  check("without a network the saved forecast is shown as outdated", offlineState.showsSavedForecast);
  await clickAccessibleControl(browser, "Refresh", config.browser.interactionTimeoutMillis);
  await waitForAccessibility(
    browser,
    (nodes) => nodes.some((node) => node.name.includes(REFRESH_FAILED_OFFLINE)),
    config.browser.forecastReadyTimeoutMillis,
    "message after a refresh without a network",
  );
  apiMocks.offline = false;
  await clickAccessibleControl(browser, "Refresh", config.browser.interactionTimeoutMillis);
  await waitForAccessibility(
    browser,
    (nodes) => isForecastReadyAccessibility(nodes) && !nodes.some((node) => OUTDATED_CAPTION.test(node.name.trim())),
    config.browser.forecastReadyTimeoutMillis,
    "refresh after the network is back",
  );
  // The checks below expect the recorded day alone again, which a shorter download cannot replace.
  apiMocks.repeatsDay = false;
  await leaveApp();
  await browser.send("Storage.clearDataForOrigin", { origin, storageTypes: "indexeddb" });
  await browser.send("Page.navigate", { url: `${baseUrl}${shareableHash}` });
  await waitForForecastReady(browser, config.browser.forecastReadyTimeoutMillis, "forecast of the recorded day again");

  // --- Interface language ---
  // Choosing a language translates the interface at once and survives a reload. The fresh profile
  // starts in English, so the German names are absent until the choice is made.
  await clickAccessibleControl(browser, "Open map", config.browser.interactionTimeoutMillis);
  await clickAccessibleControl(browser, "Settings", config.browser.interactionTimeoutMillis);
  const germanNavigation = ["Zurück", "Info"];
  const hasGermanNavigation = (nodes) =>
    germanNavigation.every((name) => findAccessibleControl(nodes, name)?.name.trim() === name);
  const languageState = {
    germanBeforeSelection: hasGermanNavigation(await accessibilitySnapshot(browser)),
    germanAfterSelection: false,
    germanAfterReload: false,
  };
  check("interface starts in English", !languageState.germanBeforeSelection);
  await clickAccessibleControl(browser, "Language option: Deutsch", config.browser.interactionTimeoutMillis);
  languageState.germanAfterSelection = hasGermanNavigation(await waitForAccessibility(
    browser,
    (nodes) => hasGermanNavigation(nodes) &&
      findAccessibleControl(nodes, "Sprache option: Deutsch ausgewählt") !== undefined,
    config.browser.interactionTimeoutMillis,
    "German interface",
  ));
  check("choosing Deutsch translates the navigation", languageState.germanAfterSelection);
  await reloadCurrentPage(browser);
  languageState.germanAfterReload = hasGermanNavigation(await waitForAccessibility(
    browser,
    hasGermanNavigation,
    config.browser.forecastReadyTimeoutMillis,
    "German interface after reload",
  ));
  check("interface language survives reload", languageState.germanAfterReload);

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
  await exerciseStuveHour(browser, baseUrl, apiMocks);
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
    startupMillis,
    forecastReadyMillis,
    initialTransferBytes,
    initialTransferGzipBytes,
    initialTransfers,
    mapTransfers,
    accessibility: {
      interactiveNodeCount: interactiveNodes.length,
      namedInteractiveNodeCount: interactiveNodes.length - unnamedInteractiveNodes.length,
      unnamedInteractiveNodes,
      manualFavoriteInput: manualInputValues,
    },
    parity: {
      forecastModes: forecastModeResults,
      confirmedHash,
      shareControlName: "Copy link",
      copiedShareUrl,
      sharedFavorites,
      mapSelection: selectionState,
      favorite: {
        name: MOCK_LOCATION.name,
        visibleBeforeReload: favoriteBeforeReload,
        visibleAfterReload: favoriteAfterReload,
        storageBeforeReload: favoriteStorageBeforeReload,
        storageAfterReload: favoriteStorageAfterReload,
      },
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
      preferences: {
        beforeReload: preferenceResultsBeforeReload,
        afterReload: preferenceResultsAfterReload,
        storageBeforeReload: preferenceStorageBeforeReload,
        storageAfterReload: preferenceStorageAfterReload,
      },
    },
    deterministicApiMocks: {
      forecastFixture: toPosix(relative(repositoryRoot, forecastFixturePath)),
      forecastRequests: apiMocks.forecastRequests,
      forecastRequestParams: apiMocks.forecastRequestParams,
      offlineRequests: apiMocks.offlineRequests,
      failures: apiMocks.failures,
    },
    initialExceptions,
    runtimeExceptions,
    consoleMessages,
    networkFailures,
    passed: failures.length === 0,
    failures,
  };
  mkdirSync(dirname(reportPath), { recursive: true });
  writeFileSync(reportPath, `${JSON.stringify(report, null, 2)}\n`);

  console.log(`Startup: ${startupMillis} ms`);
  console.log(`Forecast ready: ${forecastReadyMillis} ms`);
  if (cpuThrottleRate > 1) console.log(`CPU throttled ${cpuThrottleRate}x in the window resize checks`);
  console.log(
    `Settled readings: ${settledReadings.count}, ${settledReadings.totalMillis} ms in all, ` +
      `longest ${settledReadings.longestMillis} ms, ` +
      `${settledReadings.unsettled} still moving after 8 s`,
  );
  console.log(
    `Initial transfer: ${formatBytes(initialTransferBytes)} raw, ` +
      `${formatBytes(initialTransferGzipBytes)} gzip`,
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

/** Child processes of a stopped browser can still write there for a moment, which says nothing about the app. */
function removeProfile(directory) {
  try {
    rmSync(directory, { recursive: true, force: true, maxRetries: 10, retryDelay: 200 });
  } catch (error) {
    console.warn(`Could not remove temporary Chromium profile: ${error}`);
  }
}

function resolveFromRepository(path) {
  return isAbsolute(path) ? resolve(path) : resolve(repositoryRoot, path);
}

// At midnight at the forecast location the app drops the finished day and loads the forecast again. Checks
// that count requests or choose a day by its place would fail, so a run that would meet midnight starts after it.
async function waitOutMidnight() {
  const forecastBody = forecastFixtureForToday(forecastFixturePath);
  const dateAt = (millis) => JSON.parse(forecastBody(new Date(millis))).daily.time[0];
  const endDate = dateAt(Date.now() + LONGEST_RUN_MILLIS);
  if (dateAt(Date.now()) === endDate) return;
  console.log("Waiting for midnight at the forecast location");
  while (dateAt(Date.now()) !== endDate) await delay(1_000);
}

function installDeterministicApiMocks(client) {
  if (!existsSync(forecastFixturePath)) {
    throw new Error(`Forecast fixture does not exist: ${relative(repositoryRoot, forecastFixturePath)}`);
  }
  const forecastBody = forecastFixtureForToday(forecastFixturePath);
  const state = {
    forecastRequests: 0,
    forecastRequestParams: [],
    // Requests for the metadata file of a model, which names its latest run, and their paths.
    modelRunRequests: 0,
    modelRunPaths: [],
    // When the last of them was answered, by the real clock.
    lastModelRunAtMillis: 0,
    // The answered run is this much earlier than the real clock, as for a page whose clock is set back.
    modelRunClockOffsetMillis: 0,
    // The forecast and the foehn answers are dated this much later than the real clock, for a page whose clock is set
    // ahead.
    pageClockOffsetMillis: 0,
    // The cell of each requested file of the terrain grid, such as "47/11".
    terrainRequests: [],
    // The points of each foehn pressure request: [[latitude, longitude], ...].
    foehnRequests: [],
    failures: [],
    offline: false,
    offlineRequests: 0,
    // null while the forecast may be for any place, as after a tap on a launch site of the live dataset.
    location: MOCK_LOCATION,
    model: "icon_seamless",
    // The number of days asked for, and answered when there is more than the recorded one.
    forecastDays: 7,
    // True to repeat the recorded day also for 7 days.
    repeatsDay: false,
    // With several days: the index of one that is much warmer than the others.
    warmDay: undefined,
    // The daily high in the answers for a model, to tell its forecast from the recorded one.
    dailyHighs: {},
    // Today at the forecast location. The gate may run over midnight, so never keep this value.
    get today() { return JSON.parse(forecastBody(gateAnswerDate(this))).daily.time[0]; },
    // While this promise is pending the forecast gets no answer.
    forecastGate: undefined,
    // "ok", "style-down" or "tiles-down".
    mapProvider: "ok",
    failedTiles: 0,
    // The town search of the map: "ok", "offline" or "error", and the names asked for.
    geocoding: "ok",
    geocodingQueries: [],
  };

  client.on("Fetch.requestPaused", (params) => {
    void fulfillDeterministicApiRequest(client, params, forecastBody, state)
      .catch(async (error) => {
        const message = error instanceof Error ? error.message : String(error);
        // The page navigated away while the request was paused: nobody waits for the answer.
        if (message.includes("Invalid InterceptionId")) return;
        state.failures.push(message);
        try {
          await client.send("Fetch.failRequest", {
            requestId: params.requestId,
            errorReason: "Failed",
          });
        } catch {
          // The request may already have been completed while reporting the mock failure.
        }
      });
  });
  return state;
}

// Like Open-Meteo: the DWD paths redirect to their native grid, and the file names the latest run.
// The run came 90 minutes after it started, half an hour before the page clock, shifted by
// modelRunClockOffsetMillis, so the next one is due three hours later.
async function fulfillModelRunRequest(client, params, url, state) {
  const method = params.request.method;
  const [, metaPath] = url.pathname.match(MODEL_RUN_PATH);
  const corsHeaders = [
    { name: "Access-Control-Allow-Headers", value: "*" },
    { name: "Access-Control-Allow-Methods", value: "GET, OPTIONS" },
    { name: "Access-Control-Allow-Origin", value: "*" },
  ];
  const answer = (responseCode, responsePhrase, headers, body = "") => client.send("Fetch.fulfillRequest", {
    requestId: params.requestId,
    responseCode,
    responsePhrase,
    responseHeaders: [...corsHeaders, ...headers],
    body: Buffer.from(body, "utf8").toString("base64"),
  });
  if (method === "OPTIONS") {
    await answer(200, "OK", []);
    return;
  }
  if (metaPath.startsWith("dwd_") && !metaPath.endsWith("_native")) {
    const target = new URL(url);
    target.pathname = `/data/${metaPath}_native/static/meta.json`;
    await answer(307, "Temporary Redirect", [{ name: "Location", value: target.href }]);
    return;
  }
  state.modelRunRequests++;
  state.modelRunPaths.push(metaPath);
  state.lastModelRunAtMillis = Date.now();
  const nowSeconds = Math.floor((Date.now() + state.modelRunClockOffsetMillis) / 1_000);
  const availableAt = nowSeconds - 30 * 60;
  const metadata = {
    last_run_initialisation_time: availableAt - 90 * 60,
    last_run_availability_time: availableAt,
    last_run_modification_time: availableAt,
    update_interval_seconds: 3 * 3_600,
    temporal_resolution_seconds: 3_600,
  };
  await answer(200, "OK", [{ name: "Content-Type", value: "application/json; charset=utf-8" }], JSON.stringify(metadata));
}

async function fulfillDeterministicApiRequest(client, params, forecastBody, state) {
  const url = new URL(params.request.url);
  if (url.pathname.endsWith(".wasm")) {
    await state.answerModule(params.requestId, url.pathname);
    return;
  }
  const method = params.request.method;
  const isPreflight = method === "OPTIONS";
  let body;
  if (url.hostname === "api.open-meteo.com" && MODEL_RUN_PATH.test(url.pathname)) {
    await fulfillModelRunRequest(client, params, url, state);
    return;
  }
  if (url.hostname === "api.open-meteo.com" && isFoehnPressureRequest(url)) {
    if (method !== "OPTIONS") recordFoehnRequest(url, state);
    if (state.offline) {
      await client.send("Fetch.failRequest", { requestId: params.requestId, errorReason: "InternetDisconnected" });
      return;
    }
    body = isPreflight ? "{}" : foehnPressureBody(url, gateAnswerDate(state));
  } else if (url.hostname === "api.open-meteo.com") {
    validateForecastMockRequest(url, method, state);
    if (!isPreflight) await state.forecastGate;
    if (state.offline) {
      if (!isPreflight) state.offlineRequests++;
      await client.send("Fetch.failRequest", { requestId: params.requestId, errorReason: "InternetDisconnected" });
      return;
    }
    body = isPreflight ? "{}" : forecastBody(gateAnswerDate(state));
    if (!isPreflight && (state.forecastDays > 7 || state.repeatsDay)) {
      body = repeatForecastDay(body, state.forecastDays, state.warmDay);
    }
    const dailyHigh = state.dailyHighs[url.searchParams.get("models")];
    if (!isPreflight && dailyHigh !== undefined) body = withDailyHigh(body, dailyHigh);
  } else if (url.hostname === GEOCODING_HOST) {
    if (!isPreflight) state.geocodingQueries.push(url.searchParams.get("name"));
    if (state.geocoding === "offline") {
      await client.send("Fetch.failRequest", { requestId: params.requestId, errorReason: "InternetDisconnected" });
      return;
    }
    if (state.geocoding === "error" && !isPreflight) {
      await client.send("Fetch.fulfillRequest", {
        requestId: params.requestId,
        responseCode: 500,
        responseHeaders: [{ name: "Access-Control-Allow-Origin", value: "*" }],
        body: Buffer.from("{}").toString("base64"),
      });
      return;
    }
    body = isPreflight ? "{}" : geocodingBody(url.searchParams.get("name"));
  } else if (TERRAIN_CELL_URL.test(url.href)) {
    const [, south, west] = url.href.match(TERRAIN_CELL_URL);
    if (!isPreflight) state.terrainRequests.push(`${south}/${west}`);
    if (state.offline) {
      await client.send("Fetch.failRequest", { requestId: params.requestId, errorReason: "InternetDisconnected" });
      return;
    }
    body = isPreflight ? "{}" : terrainCellBody(Number(south), Number(west));
  } else if (url.hostname === MAP_STYLE_HOST) {
    const isTile = url.pathname.startsWith("/styles/tile/");
    if (state.mapProvider === "style-down" || (isTile && state.mapProvider === "tiles-down")) {
      if (isTile) state.failedTiles++;
      await client.send("Fetch.failRequest", { requestId: params.requestId, errorReason: "InternetDisconnected" });
      return;
    }
    body = isTile ? MAP_TILE : JSON.stringify({
      version: 8,
      sources: {
        tiles: { type: "raster", tiles: [`https://${MAP_STYLE_HOST}/styles/tile/{z}/{x}/{y}.png`], tileSize: 256 },
      },
      layers: [
        { id: "background", type: "background", paint: { "background-color": "#dfeccd" } },
        { id: "tiles", type: "raster", source: "tiles" },
      ],
    });
  } else if (OTHER_MAP_HOSTS.some((host) => url.hostname.endsWith(host))) {
    body = MAP_TILE;
  } else {
    throw new Error(`Unexpected request to ${url.origin}${url.pathname}`);
  }

  await client.send("Fetch.fulfillRequest", {
    requestId: params.requestId,
    responseCode: 200,
    responsePhrase: "OK",
    responseHeaders: [
      { name: "Access-Control-Allow-Headers", value: "*" },
      { name: "Access-Control-Allow-Methods", value: "GET, OPTIONS" },
      { name: "Access-Control-Allow-Origin", value: "*" },
      { name: "Cache-Control", value: "no-store" },
      { name: "Content-Type", value: body === MAP_TILE ? "image/png" : "application/json; charset=utf-8" },
      { name: "Timing-Allow-Origin", value: "*" },
    ],
    body: Buffer.from(body, body === MAP_TILE ? "base64" : "utf8").toString("base64"),
  });
}

/** Towns of the mock geocoder: one town whose name starts with the typed text, none for anything else. */
function geocodingBody(name) {
  const town = { name: "Braunsried", latitude: 48.27, longitude: 10.62, admin1: "Bavaria", country: "Germany" };
  return JSON.stringify(town.name.toLowerCase().startsWith((name ?? "").toLowerCase()) ? { results: [town] } : {});
}

/** The foehn request names only the fixed points of one sector, never the place of the user. */
function recordFoehnRequest(url, state) {
  const [latitudes, longitudes] = ["latitude", "longitude"]
    .map((name) => (url.searchParams.get(name) ?? "").split(",").map(Number));
  const points = latitudes.map((latitude, index) => [latitude, longitudes[index]]);
  state.foehnRequests.push(points);
  const isSector = FOEHN_SECTOR_POINTS.some((sector) =>
    points.length === sector.length && sector.every((point, index) =>
      Math.abs(point[0] - points[index][0]) < 1e-6 && Math.abs(point[1] - points[index][1]) < 1e-6));
  if (!isSector) state.failures.push(`Unexpected foehn points: ${JSON.stringify(points)}`);
  const expected = { models: "icon_seamless", forecast_days: "5", timezone: "Europe/Zurich" };
  for (const [name, value] of Object.entries(expected)) {
    if (url.searchParams.get(name) !== value) {
      state.failures.push(`Unexpected foehn ${name}: ${url.searchParams.get(name)}`);
    }
  }
}

function validateForecastMockRequest(url, method, state) {
  if (method !== "GET" && method !== "OPTIONS") {
    state.failures.push(`Unexpected forecast method: ${method}`);
    return;
  }
  if (url.pathname !== "/v1/forecast") {
    state.failures.push(`Unexpected forecast endpoint: ${url.pathname}`);
  }
  if (method === "OPTIONS") return;

  const request = {
    latitude: url.searchParams.get("latitude"),
    longitude: url.searchParams.get("longitude"),
    model: url.searchParams.get("models"),
    forecastDays: url.searchParams.get("forecast_days"),
    timezone: url.searchParams.get("timezone"),
    hasHourlyChartData: url.searchParams.get("hourly")?.includes("temperature_1000hPa") === true,
  };
  state.forecastRequests++;
  state.forecastRequestParams.push(request);
  if (state.location !== null && Math.abs(Number(request.latitude) - state.location.latitude) >= 0.000001) {
    state.failures.push(`Unexpected forecast latitude: ${request.latitude}`);
  }
  if (state.location !== null && Math.abs(Number(request.longitude) - state.location.longitude) >= 0.000001) {
    state.failures.push(`Unexpected forecast longitude: ${request.longitude}`);
  }
  if (request.model !== state.model) {
    state.failures.push(`Unexpected forecast model: ${request.model}`);
  }
  if (request.forecastDays !== String(state.forecastDays)) {
    state.failures.push(`Unexpected forecast horizon: ${request.forecastDays}`);
  }
  if (request.timezone !== "auto") {
    state.failures.push(`Unexpected forecast timezone: ${request.timezone}`);
  }
  if (!request.hasHourlyChartData) {
    state.failures.push("Forecast request does not include pressure-level chart data");
  }
}


async function exerciseForecastModes(client) {
  const results = [];
  const fingerprints = [];
  for (const mode of config.browser.forecastModes) {
    await clickAccessibleControl(client, mode.controlName, config.browser.interactionTimeoutMillis);
    await waitForExpression(
      client,
      `new URLSearchParams(location.hash.split("?")[1] ?? "").get("view") === ${JSON.stringify(mode.routeValue)}`,
      config.browser.interactionTimeoutMillis,
      `${mode.controlName} shareable route state`,
    );
    await waitForAccessibility(
      client,
      (snapshot) => isForecastReadyAccessibility(snapshot) &&
        accessibleControlHasExpectedState(snapshot, {
          controlName: mode.controlName,
          expectedState: "selected",
        }),
      config.browser.interactionTimeoutMillis,
      `${mode.controlName} accessible selected state`,
    );
    await waitForBrowserPaint(client);
    const nodes = await waitForAccessibility(
      client,
      // The previous chart fades out, so both are there for a moment.
      (snapshot) => config.browser.forecastModes.every(({ rendererName }) =>
        (findChart(snapshot, rendererName) !== undefined) === (rendererName === mode.rendererName)),
      config.browser.interactionTimeoutMillis,
      `${mode.controlName} renderer accessibility node`,
    );
    const control = findAccessibleControl(nodes, mode.controlName);
    const renderer = findChart(nodes, mode.rendererName);
    const unexpectedRendererNames = config.browser.forecastModes
      .filter((candidate) => candidate.rendererName !== mode.rendererName)
      .map((candidate) => candidate.rendererName)
      .filter((name) => findChart(nodes, name) !== undefined);
    const accessibleSelected = accessibleNodeMatchesState(control, "selected");
    const visual = await captureRendererVisualMetrics(client, mode.rendererName);
    const visualConfig = config.browser.chartVisual;
    const rendererBoundsVisible =
      visual.bounds.width >= visualConfig.minimumWidthCssPixels &&
      visual.bounds.height >= visualConfig.minimumHeightCssPixels;
    const nonBlankPixels = isChartDrawn(visual, visualConfig);
    const comparisons = fingerprints.map((previous) => ({
      comparedWith: previous.controlName,
      differenceRatio: fingerprintDifferenceRatio(visual.fingerprint, previous.fingerprint),
    }));
    const fingerprintHash = hashFingerprint(visual.fingerprint);
    const result = {
      controlName: mode.controlName,
      routeValue: mode.routeValue,
      rendererName: mode.rendererName,
      unexpectedRendererNames,
      accessibleSelected,
      accessibleState: describeAccessibleState(control),
      visual: {
        bounds: visual.bounds,
        screenshotPixels: `${visual.pixelWidth}x${visual.pixelHeight}`,
        sampledPixels: visual.sampledPixels,
        uniqueQuantizedColors: visual.uniqueQuantizedColors,
        nonDominantPixelRatio: visual.nonDominantPixelRatio,
        luminanceRange: visual.luminanceRange,
        edgePixelRatio: visual.edgePixelRatio,
        fingerprintHash,
        comparisons,
      },
    };
    check(
      `${mode.controlName} control activates the expected chart renderer`,
      accessibleSelected,
      result.accessibleState,
    );
    check(
      `${mode.controlName} exposes only its renderer`,
      unexpectedRendererNames.length === 0,
      unexpectedRendererNames.join(", "),
    );
    check(
      `${mode.controlName} chart occupies a visible browser region`,
      rendererBoundsVisible,
      `${visual.bounds.width.toFixed(1)}x${visual.bounds.height.toFixed(1)} CSS px`,
    );
    check(
      `${mode.controlName} chart paints nonblank browser pixels`,
      nonBlankPixels,
      `${visual.uniqueQuantizedColors} colors, ` +
        `${formatRatio(visual.nonDominantPixelRatio)} non-dominant, ` +
        `${formatRatio(visual.edgePixelRatio)} edges`,
    );
    if (mode.routeValue === "cloud") {
      check(
        "Cloud chart starts with the sunshine row at the top of the chart",
        visual.topLeftSunPixels > 0,
        `${visual.topLeftSunPixels} sun-colored pixels in the first row label`,
      );
    }
    for (const comparison of comparisons) {
      check(
        `${mode.controlName} chart pixels differ from ${comparison.comparedWith}`,
        comparison.differenceRatio >= visualConfig.minimumPairwiseFingerprintDifferenceRatio,
        formatRatio(comparison.differenceRatio),
      );
    }
    fingerprints.push({
      controlName: mode.controlName,
      fingerprint: visual.fingerprint,
    });
    results.push(result);
  }
  return results;
}

// Help of every view, and mouse-wheel zoom of the altitude range. The help title is absent until the
// button is pressed. The wheel is sent as a real input event at the chart.
async function exerciseChartControls(client) {
  const timeout = config.browser.interactionTimeoutMillis;
  const helpTitles = [];
  for (const mode of config.browser.forecastModes) {
    await clickAccessibleControl(client, mode.controlName, timeout);
    await waitForAccessibility(
      client,
      (nodes) => findChart(nodes, mode.rendererName) !== undefined,
      timeout,
      `${mode.controlName} view before its help`,
    );
    const absentBefore = findAccessibleNode(await accessibilitySnapshot(client), mode.helpTitle) === undefined;
    await clickControlWithMouse(client, "Open forecast help", timeout);
    await waitForAccessibility(
      client,
      (nodes) => findAccessibleNode(nodes, mode.helpTitle) !== undefined,
      timeout,
      `${mode.controlName} help`,
    );
    check(`${mode.controlName} help opens with its own content`, absentBefore, mode.helpTitle);
    if (helpTitles.length === 0) {
      const runRow = (await accessibilitySnapshot(client)).filter((node) => MODEL_RUN_ROW.test(node.name.trim()));
      check("the help names the model run with its member", runRow.length > 0, runRow.map((node) => node.name).join("; "));
    }
    helpTitles.push(mode.helpTitle);
    await clickControlWithMouse(client, "Close", timeout);
    await waitForAccessibility(
      client,
      (nodes) => findAccessibleNode(nodes, mode.helpTitle) === undefined,
      timeout,
      `${mode.controlName} help closes`,
    );
  }

  // The last mode is Cloud: it has no altitude axis, so the wheel must not touch the stored range.
  // One notch on Thermic afterwards must account for the whole change.
  const [cloud] = config.browser.forecastModes.filter((mode) => mode.routeValue === "cloud");
  const [thermic] = config.browser.forecastModes.filter((mode) => mode.routeValue === "thermic");
  await clickAccessibleControl(client, thermic.controlName, timeout);
  await wheelOverRenderer(client, thermic, 1);
  await waitForExpression(client, `${TOP_ALTITUDE_EXPRESSION} > 0`, timeout, "stored altitude range after wheel down");
  await waitForBrowserPaint(client);
  const before = await evaluate(client, TOP_ALTITUDE_EXPRESSION);
  await clickAccessibleControl(client, cloud.controlName, timeout);
  await wheelOverRenderer(client, cloud, -1);
  await clickAccessibleControl(client, thermic.controlName, timeout);
  await wheelOverRenderer(client, thermic, -1);
  await waitForExpression(client, `${TOP_ALTITUDE_EXPRESSION} < ${before}`, timeout, "wheel up zooms the Thermic chart in");
  await delay(300);
  const after = await evaluate(client, TOP_ALTITUDE_EXPRESSION);
  check(
    "wheel zooms the altitude range by one step on Thermic and not on Cloud",
    Math.abs(before / after - 1.15) < 0.01,
    `${before} -> ${after}`,
  );
  return { helpTitles, topAltitudeKm: { before, after } };
}

async function wheelOverRenderer(client, mode, notches) {
  await waitForAccessibility(
    client,
    (snapshot) => findChart(snapshot, mode.rendererName) !== undefined,
    config.browser.interactionTimeoutMillis,
    `${mode.controlName} view before the wheel`,
  );
  await waitForBrowserPaint(client);
  const bounds = await chartBounds(client, mode.rendererName);
  await client.send("Input.dispatchMouseEvent", {
    type: "mouseWheel",
    x: bounds.x + bounds.width / 2,
    y: bounds.y + bounds.height / 2,
    deltaX: 0,
    // Chromium divides an injected delta by the emulated pixel ratio; a real notch arrives as 100.
    deltaY: notches * 100 * await evaluate(client, "devicePixelRatio"),
  });
  await waitForBrowserPaint(client);
}

function asksToDelete(nodes, name) {
  return findAccessibleNode(nodes, `Delete ${name} from favorites?`) !== undefined;
}

// The dialog below the question can have buttons with the same names; those of the question come last.
function questionButton(nodes, name) {
  return nodes.findLast((node) => node.role === "button" && node.name.trim() === name);
}

async function answerDeletion(client, place, answer, timeout) {
  await waitForAccessibility(client, (snapshot) => asksToDelete(snapshot, place), timeout, `question about ${place}`);
  await waitForBrowserPaint(client);
  const bounds = await requiredBounds(client, answer, questionButton);
  await clickPoint(client, { x: bounds.x + bounds.width / 2, y: bounds.y + bounds.height / 2 });
  await waitForAccessibility(client, (snapshot) => !asksToDelete(snapshot, place), timeout, `${answer} for ${place}`);
}

// Renames the saved favorite, deletes it, and saves it again under its first name.
async function exerciseFavoriteEditor(client) {
  const timeout = config.browser.interactionTimeoutMillis;
  const readNames = () => evaluate(
    client,
    `JSON.parse(localStorage.getItem(${JSON.stringify(FAVORITES_STORAGE_KEY)}) ?? '{"places":[]}').places
      .map((place) => place.name)`,
  );
  const saveAs = async (openName, name) => {
    await clickControlWithMouse(client, openName, timeout);
    const nodes = await waitForAccessibility(
      client,
      (snapshot) => findAccessibleTextInput(snapshot, "Favorite name") !== undefined,
      timeout,
      `${openName} dialog`,
    );
    const input = findAccessibleTextInput(nodes, "Favorite name");
    await exerciseTextInput(client, input.backendDOMNodeId, name);
    await clickControlWithMouse(client, "Save", timeout);
    await waitForExpression(
      client,
      `(localStorage.getItem(${JSON.stringify(FAVORITES_STORAGE_KEY)}) ?? "").includes(${JSON.stringify(name)}) &&
        new URLSearchParams(location.hash.split("?")[1] ?? "").get("name") === ${JSON.stringify(name)}`,
      timeout,
      `favorite saved as ${name}`,
    );
    await delay(500);
    check(`saving as ${name} shows no second storage notice`, !hasStorageNotice(await accessibilitySnapshot(client)));
    return input.value;
  };

  const namesBefore = await readNames();
  const prefilled = await saveAs("Edit favorite", RENAMED_FAVORITE);
  const namesAfter = await readNames();
  check("favorite editor is prefilled with the current name", prefilled === MOCK_LOCATION.name, prefilled);
  check(
    "renaming a favorite neither loses nor duplicates it",
    namesBefore.length === 1 && namesBefore[0] === MOCK_LOCATION.name &&
      namesAfter.length === 1 && namesAfter[0] === RENAMED_FAVORITE,
    `${JSON.stringify(namesBefore)} -> ${JSON.stringify(namesAfter)}`,
  );
  await reloadCurrentPage(client);
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "renamed favorite after reload");
  check(
    "forecast shows the new favorite name after reload",
    await accessibilityContainsName(client, RENAMED_FAVORITE),
  );

  // The question names the saved place, and Cancel gives the typed name back.
  const typedName = "Typed but not saved";
  await clickControlWithMouse(client, "Edit favorite", timeout);
  const nameField = await waitForAccessibility(
    client,
    (snapshot) => findAccessibleTextInput(snapshot, "Favorite name") !== undefined,
    timeout,
    "favorite editor before deletion",
  );
  await exerciseTextInput(client, findAccessibleTextInput(nameField, "Favorite name").backendDOMNodeId, typedName);
  await clickControlWithMouse(client, "Delete", timeout);
  await answerDeletion(client, RENAMED_FAVORITE, "Cancel", timeout);
  const afterCancel = await waitForAccessibility(
    client,
    (snapshot) => findAccessibleTextInput(snapshot, "Favorite name") !== undefined,
    timeout,
    "favorite editor after Cancel",
  );
  const keptName = findAccessibleTextInput(afterCancel, "Favorite name").value;
  check(
    "Cancel keeps the favorite and the typed name in its editor",
    keptName === typedName && (await readNames())[0] === RENAMED_FAVORITE,
    keptName,
  );
  await clickControlWithMouse(client, "Delete", timeout);
  await answerDeletion(client, RENAMED_FAVORITE, "Delete", timeout);
  const afterDeletion = await waitForAccessibility(
    client,
    (snapshot) => findAccessibleControl(snapshot, "Save favorite") !== undefined &&
      findAccessibleTextInput(snapshot, "Favorite name") === undefined,
    timeout,
    "favorite control after deletion",
  );
  check(
    "a confirmed deletion closes the question and the editor",
    !asksToDelete(afterDeletion, RENAMED_FAVORITE) && (await readNames()).length === 0,
  );
  await saveAs("Save favorite", MOCK_LOCATION.name);
  await waitForAccessibleControl(client, "Edit favorite", timeout, "favorite control after saving");
  return { prefilled, namesBefore, namesAfter };
}

// Opens the map under the chart with a real drag. The chart must shrink and end above the map, and
// the crosshair must be visible in the browser's pixels: Compose drew it below the HTML map before.
async function exerciseForecastMapPanel(client) {
  const timeout = config.browser.interactionTimeoutMillis;
  const [thermic] = config.browser.forecastModes.filter((mode) => mode.routeValue === "thermic");
  const chartBounds = () => requiredBounds(client, thermic.rendererName, findChart);
  await clickAccessibleControl(client, thermic.controlName, timeout);
  await waitForAccessibility(
    client,
    (nodes) => findChart(nodes, thermic.rendererName) !== undefined,
    timeout,
    "Thermic view before the map panel",
  );
  const closed = await chartBounds();
  await openMapPanel(client, closed);
  await delay(500);
  const open = await chartBounds();
  const map = await evaluate(client, `(() => {
    const bounds = document.querySelector(".cloudbase-forecast-map").getBoundingClientRect();
    return { x: bounds.x, y: bounds.y, width: bounds.width, height: bounds.height };
  })()`);
  check(
    "chart shrinks and ends above the open map",
    open.height < closed.height && open.height >= 100 && open.y + open.height <= map.y,
    `chart ${closed.height} -> ${open.height} px, bottom ${open.y + open.height}, map top ${map.y}`,
  );

  // By default the browser takes a touch over once the finger moves. The finger drags the panel down, and a drag
  // that is interrupted all the same must not leave it half open.
  const handle = { x: open.x + open.width / 2, y: open.y + open.height + 12 };
  await sendTouch(client, "touchStart", [handle]);
  for (let moved = 4; moved <= 80; moved += 4) {
    await sendTouch(client, "touchMove", [{ x: handle.x, y: handle.y + moved }]);
    await waitForBrowserPaint(client);
  }
  // The accessibility tree follows the drawing a little later.
  await delay(500);
  const dragged = await chartBounds();
  check(
    "a finger drags the map panel",
    dragged.height >= open.height + 40,
    `chart ${open.height} -> ${dragged.height} px after 80 px`,
  );
  await sendTouch(client, "touchCancel", []);
  const isOpenAgain = ({ height }) => Math.abs(height - open.height) <= 1;
  const cancelledAt = performance.now();
  let rested = await chartBounds();
  // A busy machine starts the way back late.
  while (!isOpenAgain(rested) && performance.now() - cancelledAt < timeout) {
    await delay(250);
    rested = await chartBounds();
  }
  check(
    "map panel opens again after an interrupted drag",
    isOpenAgain(rested),
    `chart ${dragged.height} -> ${rested.height} px`,
  );

  // The selected point's red dot lies under the crosshair, so look at the arm outside the dot.
  const center = { x: map.x + map.width / 2, y: map.y + map.height / 2 };
  const crosshair = await evaluate(client, `(() => {
    const element = document.querySelector(".cloudbase-panel-crosshair");
    return element === null ? null : element.getBoundingClientRect().width;
  })()`);
  const darkPixels = await countDarkPixels(client, { x: center.x - 12, y: center.y - 12, width: 24, height: 24 });
  check(
    "map panel shows its crosshair above the map",
    crosshair !== null && darkPixels > 0,
    `${darkPixels} dark pixels at the center`,
  );
  const panel = await evaluate(client, `({
    favoriteLabels: [...document.querySelectorAll(".cloudbase-panel-point.favorite")].map((point) => point.textContent),
    attribution: document.querySelector(".cloudbase-forecast-map .cloudbase-map-attribution")?.innerText ?? "",
    message: document.querySelector(".cloudbase-forecast-map .cloudbase-map-status")?.innerText ?? ""
  })`);
  check(
    "map panel labels favorites",
    panel.favoriteLabels.includes(MOCK_LOCATION.name),
    JSON.stringify(panel.favoriteLabels),
  );
  check("map panel shows the map attribution", panel.attribution.includes("OpenStreetMap"), panel.attribution);
  check("map panel has no message before a move", panel.message === "", panel.message);
  const from = { x: map.x + map.width / 4, y: center.y };
  await dragMouse(client, from, { x: from.x + 5, y: from.y });
  await waitForExpression(
    client,
    `(document.querySelector(".cloudbase-forecast-map .cloudbase-map-status")?.innerText ?? "")
      .includes("move at least 200 m")`,
    timeout,
    "message about an ignored map move",
  );
  check("map panel explains an ignored move", true);
  return { closed, open, map, darkPixels, ...panel };
}

/** Drags the handle right below the chart with the bounds [chart]. */
async function openMapPanel(client, chart) {
  const handle = { x: chart.x + chart.width / 2, y: chart.y + chart.height + 12 };
  await dragMouse(client, handle, { x: handle.x, y: handle.y - 300 });
  await waitForExpression(
    client,
    `document.querySelector(".cloudbase-forecast-map canvas") !== null`,
    config.browser.mapMountTimeoutMillis,
    "map panel under the chart",
  );
}

// The favorites dialog opens by itself over the map. The map is HTML above the canvas, so the
// accessibility tree and element.click() worked even while the map hid the dialog and took its taps.
// Therefore compare pixels and send real mouse input.
async function exerciseDialogsOverMap(client, appUrl) {
  const timeout = config.browser.interactionTimeoutMillis;
  const places = [
    { id: "place:47.8000:11.7000", name: "Upper", latitude: 47.8, longitude: 11.7, isFavorite: true },
    { id: "place:47.9000:11.8000", name: "Middle", latitude: 47.9, longitude: 11.8, isFavorite: true },
    { ...MOCK_LOCATION, id: "place:47.6631:11.5217", isFavorite: true },
  ];
  await evaluate(client, `(() => {
    localStorage.clear();
    localStorage.setItem(
      ${JSON.stringify(FAVORITES_STORAGE_KEY)},
      ${JSON.stringify(JSON.stringify({ schemaVersion: 1, places }))}
    );
  })()`);
  // The favorites are the list of places: a heading, and the name of each favorite as the button of its forecast.
  const isDialogOpen = (nodes) => isPlacesListOpen(nodes) && findAccessibleControl(nodes, MOCK_LOCATION.name) !== undefined;
  const results = [];
  const storedFavorites = () => evaluate(client, `localStorage.getItem(${JSON.stringify(FAVORITES_STORAGE_KEY)})`);
  // Each viewport removes the place right above the mock location.
  for (const { star, removed, ...size } of [
    { star: "Favorites", removed: "Middle", width: 390, height: 844, mobile: true },
    { star: "Favorites", removed: "Upper", width: 1280, height: 800, mobile: false },
  ]) {
    const label = `${size.width}x${size.height}`;
    await client.send("Emulation.setDeviceMetricsOverride", { ...size, deviceScaleFactor: 1 });
    await client.send("Page.navigate", { url: "about:blank" });
    await waitForExpression(client, `location.href === "about:blank"`, timeout, "leave app");
    await client.send("Page.navigate", { url: appUrl });
    await waitForExpression(
      client,
      `document.querySelector(".cloudbase-map-canvas canvas") !== null`,
      config.browser.mapMountTimeoutMillis,
      `${label} start map`,
    );
    const nodes = await waitForAccessibility(client, isDialogOpen, timeout, `${label} favorites at start`);
    const kept = JSON.parse(await storedFavorites()).places.map(({ name }) => name);
    check(
      `${label} the favorites are the list of places, by name`,
      kept.every((name) => findAccessibleControl(nodes, name) !== undefined),
      kept.join(", "),
    );
    await delay(500);
    const close = await nodeBounds(client, findAccessibleControl(nodes, "Close").backendDOMNodeId);
    // Empty part of the card, left of Close.
    const cardArea = { x: close.x - 60, y: close.y + 8, width: 24, height: 24 };
    const withDialog = await capturePixels(client, cardArea);
    // A click on the card where it has no control is no click outside.
    await clickPoint(client, { x: cardArea.x + cardArea.width / 2, y: cardArea.y + cardArea.height / 2 });
    await delay(500);
    check(`${label} a click on the empty card keeps the favorites list`, isDialogOpen(await accessibilitySnapshot(client)));
    await clickPoint(client, { x: close.x + close.width / 2, y: close.y + close.height / 2 });
    await waitForAccessibility(client, (snapshot) => !isDialogOpen(snapshot), timeout, `${label} Close takes the click`);
    await delay(500);
    const withoutDialog = await capturePixels(client, cardArea);
    check(`${label} favorites dialog is drawn above the map`, withDialog !== withoutDialog);

    await clickControlWithMouse(client, star, timeout);
    const reopened = await waitForAccessibility(client, isDialogOpen, timeout, `${label} favorites from the star`);
    // Above the sheet, which stands at the bottom of the window.
    const sheetTop = (await nodeBounds(client, reopened.find(isPlacesHeading).backendDOMNodeId)).y;
    await clickPoint(client, { x: size.width / 2, y: Math.max(20, sheetTop / 2) });
    await waitForAccessibility(client, (snapshot) => !isDialogOpen(snapshot), timeout, `${label} click outside closes`);
    const selected = await evaluate(
      client,
      `document.querySelector(".cloudbase-map-selection-card")?.style.display === "flex"`,
    );
    check(`${label} click outside the dialog does not reach the map`, !selected);

    await clickControlWithMouse(client, star, timeout);
    await waitForAccessibility(client, isDialogOpen, timeout, `${label} favorites before Escape`);
    // The keys go to the page once it has the focus; the chip that opened the list is a button of the map.
    await delay(500);
    await clickPoint(client, { x: cardArea.x + cardArea.width / 2, y: cardArea.y + cardArea.height / 2 });
    await pressKey(client, "Escape", 27);
    await waitForAccessibility(client, (snapshot) => !isDialogOpen(snapshot), timeout, `${label} Escape closes the list`);

    // The "⋮" of a row deletes its favorite after the question; the list stays open.
    await clickControlWithMouse(client, star, timeout);
    await waitForAccessibility(client, isDialogOpen, timeout, `${label} favorites before a removal`);
    const beforeRemoval = await storedFavorites();
    await clickControlWithMouse(client, `Actions for ${removed}`, timeout);
    // The second tap of a double tap on Delete must not answer the question that the first one opens.
    await waitForBrowserPaint(client);
    const deleteAction = await requiredBounds(client, "Delete");
    const deleteCenter = { x: deleteAction.x + deleteAction.width / 2, y: deleteAction.y + deleteAction.height / 2 };
    await clickPoint(client, deleteCenter);
    await clickPoint(client, deleteCenter);
    await delay(1_000);
    check(`${label} a double tap on Delete removes nothing`, await storedFavorites() === beforeRemoval);
    if (!asksToDelete(await accessibilitySnapshot(client), removed)) {
      await waitForAccessibility(client, isDialogOpen, timeout, `${label} favorites after a double tap`);
      await clickControlWithMouse(client, `Actions for ${removed}`, timeout);
      await clickControlWithMouse(client, "Delete", timeout);
    }
    // A click on the text of the question is no answer.
    const asking = await waitForAccessibility(client, (nodes) => asksToDelete(nodes, removed), timeout, `${label} question`);
    await delay(300);
    const questionText = await nodeBounds(
      client,
      findAccessibleNode(asking, `Delete ${removed} from favorites?`).backendDOMNodeId,
    );
    await clickPoint(client, { x: questionText.x + questionText.width / 2, y: questionText.y + questionText.height / 2 });
    await delay(500);
    const afterText = await accessibilitySnapshot(client);
    check(
      `${label} a click on the text of the question keeps the question and the list`,
      asksToDelete(afterText, removed) && isPlacesListOpen(afterText) && await storedFavorites() === beforeRemoval,
    );
    await answerDeletion(client, removed, "Delete", timeout);
    const withoutRemoved = await waitForAccessibility(
      client,
      (snapshot) => findAccessibleControl(snapshot, `Actions for ${removed}`) === undefined,
      timeout,
      `${label} favorite removed`,
    );
    const stored = await storedFavorites();
    check(
      `${label} a confirmed removal takes only its favorite and leaves the list open`,
      isDialogOpen(withoutRemoved) && !stored.includes(removed) && stored.includes(MOCK_LOCATION.name),
      stored,
    );

    // All of the name opens the forecast, its right end as well as its middle.
    await delay(500);
    const next = findAccessibleControl(await accessibilitySnapshot(client), MOCK_LOCATION.name);
    const row = await nodeBounds(client, next.backendDOMNodeId);
    await clickPoint(client, { x: row.x + (size.mobile ? row.width - 10 : row.width / 2), y: row.y + row.height / 2 });
    await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, `${label} forecast from favorites`);
    const hash = await evaluate(client, "location.hash");
    check(`${label} favorite opens its forecast`, isCompleteForecastHash(hash, MOCK_LOCATION), hash);
    results.push({ viewport: label, visible: withDialog !== withoutDialog, hash });
  }
  return results;
}

/** The heading of the list of places, on the forecast screen and as the favorites over the map. */
function isPlacesHeading(node) {
  return node.role === "heading" && node.name.trim() === "Places";
}

function isPlacesListOpen(nodes) {
  return nodes.some(isPlacesHeading);
}

// A screen reader or voice access clicks the element of a control in the accessibility tree, and
// that click bubbles up through the elements of the card and of the scrim behind it. It must work
// the control and leave the dialog open, as a mouse click does.
async function exerciseDialogsThroughAccessibility(client, appUrl, apiMocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  const places = [
    { id: "place:47.8000:11.7000", name: "Upper", latitude: 47.8, longitude: 11.7, isFavorite: true },
    { ...MOCK_LOCATION, id: "place:47.6631:11.5217", isFavorite: true },
  ];
  await evaluate(client, `(() => {
    localStorage.clear();
    localStorage.setItem(
      ${JSON.stringify(FAVORITES_STORAGE_KEY)},
      ${JSON.stringify(JSON.stringify({ schemaVersion: 1, places }))}
    );
  })()`);
  await client.send("Emulation.setDeviceMetricsOverride", { width: 390, height: 844, deviceScaleFactor: 1, mobile: true });
  await client.send("Page.navigate", { url: "about:blank" });
  await waitForExpression(client, `location.href === "about:blank"`, timeout, "leave app");
  await client.send("Page.navigate", { url: appUrl });
  const isListOpen = (nodes) => isPlacesListOpen(nodes) && findAccessibleControl(nodes, MOCK_LOCATION.name) !== undefined;
  await waitForAccessibility(client, isListOpen, config.browser.forecastReadyTimeoutMillis, "favorites at start");
  // Polls until the click has had its effect on the list, then reports whether the list is still open.
  const listAfter = async (done, label) => {
    const nodes = await waitForAccessibility(client, (snapshot) => done(snapshot) || !isListOpen(snapshot), timeout, label);
    await delay(300);
    return isListOpen(await accessibilitySnapshot(client)) && done(nodes);
  };

  const result = {};
  // No forecast is saved yet: each favorite offers to load one. The first row of the list may be either place.
  await waitForAccessibleControl(client, "Load forecast", timeout, "Load forecast in the favorites");
  apiMocks.location = null;
  await clickAccessibleControl(client, "Load forecast", timeout);
  result.loadKeepsList = await listAfter(
    (snapshot) => snapshot.filter((node) => node.role === "button" && node.name.trim() === "Load forecast").length < 2,
    "the first forecast of the list",
  );
  apiMocks.location = MOCK_LOCATION;
  check("an accessibility click on Load forecast loads it and keeps the favorites list", result.loadKeepsList);

  if (isListOpen(await accessibilitySnapshot(client))) {
    await clickAccessibleControl(client, "Close", timeout);
    result.closeCloses = await waitForAccessibility(client, (snapshot) => !isListOpen(snapshot), timeout, "Close")
      .then(() => true, () => false);
    check("an accessibility click on Close closes the favorites list", result.closeCloses);
  }
  return result;
}

// A phone in landscape is too short for a whole dialog. The content must give way, not the buttons:
// they have to keep their size inside the screen and take a real click.
async function exerciseDialogsOnShortScreen(client, appUrl) {
  const timeout = config.browser.interactionTimeoutMillis;
  const size = { width: 740, height: 360 };
  const places = [
    { ...MOCK_LOCATION, id: "place:47.6631:11.5217", isFavorite: true },
    ...Array.from({ length: 11 }, (_, index) => ({
      id: `place:47.${7000 + index}:11.6000`,
      name: `Launch ${index + 1}`,
      latitude: 47.7 + index / 10_000,
      longitude: 11.6,
      isFavorite: true,
    })),
  ];
  await evaluate(client, `(() => {
    localStorage.clear();
    localStorage.setItem(
      ${JSON.stringify(FAVORITES_STORAGE_KEY)},
      ${JSON.stringify(JSON.stringify({ schemaVersion: 1, places }))}
    );
  })()`);
  await client.send("Emulation.setDeviceMetricsOverride", { ...size, deviceScaleFactor: 1, mobile: true });
  await client.send("Page.navigate", { url: "about:blank" });
  await waitForExpression(client, `location.href === "about:blank"`, timeout, "leave app");
  const route = new URLSearchParams({
    lat: MOCK_LOCATION.latitude,
    lon: MOCK_LOCATION.longitude,
    name: MOCK_LOCATION.name,
    model: "icon_seamless",
    view: "thermic",
    day: 0,
    hour: 12,
  });
  await client.send("Page.navigate", { url: `${appUrl}#/forecast?${route}` });
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast on a short screen");

  const label = `${size.width}x${size.height}`;
  const results = [];
  for (const { opener, dialog, buttons } of [
    { opener: "Edit favorite", dialog: "favorite editor", buttons: ["Cancel", "Delete", "Save"] },
    { opener: "Forecast model: ICON Seamless", dialog: "model list", buttons: ["Close"] },
    { opener: "Favorites", dialog: "favorites list", buttons: ["Close"] },
  ]) {
    const isOpen = (nodes) => findAccessibleControl(nodes, buttons[0]) !== undefined;
    await clickControlWithMouse(client, opener, timeout);
    await waitForAccessibility(client, isOpen, timeout, `${label} ${dialog}`);
    await delay(500);
    const nodes = await accessibilitySnapshot(client);
    const bounds = [];
    for (const name of buttons) {
      bounds.push({ name, ...await nodeBounds(client, findAccessibleControl(nodes, name).backendDOMNodeId) });
    }
    const reachable = bounds.every(({ x, y, width, height }) =>
      width >= 40 && height >= 36 && x >= 0 && y >= 0 && x + width <= size.width && y + height <= size.height);
    check(`${label} ${dialog} keeps its buttons on screen`, reachable, JSON.stringify(bounds));
    results.push({ dialog, bounds });
    if (reachable) {
      await clickControlWithMouse(client, buttons[0], timeout);
    } else {
      // The scrim beside the card.
      await clickPoint(client, { x: 20, y: size.height / 2 });
    }
    await waitForAccessibility(client, (snapshot) => !isOpen(snapshot), timeout, `${label} ${dialog} closes`);
  }

  // The first favorite must show at once, and the last must scroll into reach. Without a place on screen the
  // list of places stands by name.
  await clickControlWithMouse(client, "Favorites", timeout);
  const byName = places.map(({ name }) => name).sort((a, b) => (a.toLowerCase() < b.toLowerCase() ? -1 : 1));
  const first = await waitForAccessibleControl(client, byName[0], timeout, `${label} favorites`);
  await delay(500);
  const firstBounds = await nodeBounds(client, first.backendDOMNodeId);
  const isReachable = ({ y, height }) => height >= 36 && y >= 0 && y + height <= size.height;
  check(`${label} favorites list shows the first favorite`, isReachable(firstBounds), JSON.stringify(firstBounds));
  await client.send("Input.dispatchMouseEvent", {
    type: "mouseWheel",
    x: firstBounds.x + firstBounds.width / 2,
    y: firstBounds.y,
    deltaX: 0,
    deltaY: 5_000,
  });
  // The list scrolls and lays out the row in its own time, later on a busy machine.
  let lastBounds = null;
  await checkEventually(
    `${label} favorites list scrolls its rows into reach`,
    async () => (lastBounds = await findBounds(
      client,
      (snapshot) => findAccessibleControl(snapshot, byName.at(-1)),
      { absentMillis: 0 },
    )),
    (bounds) => bounds !== null && isReachable(bounds),
  );
  results.push({ dialog: "favorites row", bounds: [firstBounds, lastBounds] });
  return results;
}

// The labels in the charts are pixels only, so look at their ink. The page opens 150 m from the
// favorite, as after a small move of the map.
async function exerciseNarrowScreen(client, appUrl, apiMocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  apiMocks.location = NEARBY_LOCATION;
  await openWithFavorites(client, forecastUrl(appUrl, NEARBY_LOCATION, "wind"), { width: 360, height: 740 });
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast near a favorite");
  // The chart moves and is drawn in its own time, later on a busy machine: each reading looks up the
  // place of the chart again, and a reading counts once three in a row agree.
  const settledInk = async (mode, readInk) => {
    const { rendererName } = config.browser.forecastModes.find(({ routeValue }) => routeValue === mode);
    await waitForAccessibility(
      client,
      (snapshot) => findChart(snapshot, rendererName) !== undefined,
      timeout,
      `${mode} on a narrow screen`,
    );
    return settledReading(client, async () => {
      const chart = await findBounds(client, (snapshot) => findChart(snapshot, rendererName));
      return chart === null ? null : { chart, ...await readInk(chart) };
    });
  };

  // The altitude axis column, 60 px wide, where the orange and the cyan label stand.
  const { ccl, freezingLevel } = await settledInk("wind", async (wind) => {
    const axis = await readPixels(client, { x: wind.x, y: wind.y, width: 59, height: wind.height });
    return {
      ccl: inkRows(axis, ([red, , blue]) => red - blue > 110),
      freezingLevel: inkRows(axis, ([red, , blue]) => blue - red > 110),
    };
  }) ?? {};
  check(
    "CCL and 0 °C labels do not overlap",
    ccl != null && freezingLevel != null && (ccl.bottom < freezingLevel.top || freezingLevel.bottom < ccl.top),
    JSON.stringify({ ccl, freezingLevel }),
  );

  const stuveControl = config.browser.forecastModes.find(({ routeValue }) => routeValue === "stuve").controlName;
  await clickAccessibleControl(client, stuveControl, timeout);
  // The wind column, 58 px wide at the right edge: barbs, a gap, then the speeds.
  const { barbInk, gapInk, speedInk } = await settledInk("stuve", async (stuve) => {
    const column = await readPixels(client, {
      x: stuve.x + stuve.width - 58,
      y: stuve.y,
      width: 58,
      height: stuve.height,
    });
    const inkPerColumn = Array.from({ length: column.width }, (_, x) =>
      column.pixels.filter((pixel, index) => index % column.width === x && Math.max(...pixel) < 160).length);
    return {
      barbInk: sum(inkPerColumn.slice(0, 27)),
      gapInk: sum(inkPerColumn.slice(27, 30)),
      speedInk: sum(inkPerColumn.slice(30)),
    };
  }) ?? {};
  check(
    "Stüve wind speeds stand clear of the barbs",
    barbInk > 50 && speedInk > 20 && gapInk === 0,
    `dark pixels: barbs ${barbInk}, gap ${gapInk}, speeds ${speedInk}`,
  );

  const nodes = await accessibilitySnapshot(client);
  const keepsStar = findAccessibleControl(nodes, "Edit favorite") !== undefined;
  check("a point 150 m from a favorite keeps its star", keepsStar);
  await clickControlWithMouse(client, keepsStar ? "Edit favorite" : "Save favorite", timeout);
  const dialog = await waitForAccessibility(
    client,
    (snapshot) => findAccessibleTextInput(snapshot, "Favorite name") !== undefined,
    timeout,
    "favorite editor near a favorite",
  );
  const prefilled = findAccessibleTextInput(dialog, "Favorite name").value;
  check("a point 150 m from a favorite keeps its name", prefilled === MOCK_LOCATION.name, prefilled);
  await exerciseTextInput(
    client,
    findAccessibleTextInput(dialog, "Favorite name").backendDOMNodeId,
    RENAMED_FAVORITE,
  );
  await clickControlWithMouse(client, "Save", timeout);
  await waitForExpression(
    client,
    `(localStorage.getItem(${JSON.stringify(FAVORITES_STORAGE_KEY)}) ?? "").includes(${JSON.stringify(RENAMED_FAVORITE)})`,
    timeout,
    "favorite saved near a favorite",
  );
  const places = await evaluate(
    client,
    `JSON.parse(localStorage.getItem(${JSON.stringify(FAVORITES_STORAGE_KEY)})).places`,
  );
  check(
    "saving near a favorite updates it instead of adding a second one",
    places.length === 1 && places[0].latitude === MOCK_LOCATION.latitude,
    JSON.stringify(places),
  );

  // The same point with a name of its own, as from a launch site or a shared link.
  const named = `${forecastUrl(appUrl, NEARBY_LOCATION, "thermic")}&name=Garland%20launch`;
  await openWithFavorites(client, named, { width: 360, height: 740 });
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "named place near a favorite");
  const isSeparate = findAccessibleControl(await accessibilitySnapshot(client), "Save favorite") !== undefined;
  // The place name opens the list of places, which leads to the favorites.
  await clickControlWithMouse(client, "Places: Garland launch", timeout);
  const hasOthers = await waitForAccessibleControl(client, MOCK_LOCATION.name, timeout, "list of the named place")
    .then(() => true, () => false);
  check("the list of places of an unsaved place leads to the favorites", isSeparate && hasOthers);
  await pressKey(client, "Escape", 27);
  await clickControlWithMouse(client, isSeparate ? "Save favorite" : "Edit favorite", timeout);
  await waitForAccessibleControl(client, "Cancel", timeout, "editor of the named place");
  await clickControlWithMouse(client, "Save", timeout);
  await waitForExpression(
    client,
    `(localStorage.getItem(${JSON.stringify(FAVORITES_STORAGE_KEY)}) ?? "").includes("Garland launch")`,
    timeout,
    "named place saved",
  ).catch(() => {});
  const namedPlaces = await evaluate(
    client,
    `JSON.parse(localStorage.getItem(${JSON.stringify(FAVORITES_STORAGE_KEY)})).places.map(({ name }) => name).sort()`,
  );
  check(
    "a named place near a favorite is saved beside it without renaming it",
    namedPlaces.join("|") === `${MOCK_LOCATION.name}|Garland launch`,
    namedPlaces.join(", "),
  );
  apiMocks.location = MOCK_LOCATION;
  return { ccl, freezingLevel, barbInk, gapInk, speedInk, prefilled, places, namedPlaces };
}

function hasStorageNotice(nodes) {
  return findAccessibleNode(nodes, STORAGE_NOTICE) !== undefined;
}

// Everyone here already has a favorite and saves it again. The buttons must stay on the screen and
// take a real click; Apple devices are not offered the Android app; a failed save has another notice.
async function exerciseStorageNotice(client, appUrl) {
  const timeout = config.browser.interactionTimeoutMillis;
  const { userAgent } = await client.send("Browser.getVersion");
  const macUserAgent =
    "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.5 Safari/605.1.15";
  const saveAgain = async (size) => {
    await openWithFavorites(client, forecastUrl(appUrl, MOCK_LOCATION, "thermic"), size);
    await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast before saving again");
    await recordOpenedLinks(client);
  };
  const save = async () => {
    await clickControlWithMouse(client, "Edit favorite", timeout);
    await clickControlWithMouse(client, "Save", timeout);
  };
  const closed = (label) =>
    waitForAccessibility(client, (nodes) => !hasStorageNotice(nodes), timeout, `${label} storage notice closes`);
  const pressKey = async (key, code, text) => {
    const event = { key, code: key, windowsVirtualKeyCode: code, nativeVirtualKeyCode: code };
    await client.send("Input.dispatchKeyEvent", { type: "keyDown", ...event, ...(text ? { text } : {}) });
    await client.send("Input.dispatchKeyEvent", { type: "keyUp", ...event });
    await waitForBrowserPaint(client);
  };
  const results = [];

  for (const { isApple, ...size } of [
    { width: 320, height: 568, isApple: false },
    { width: 640, height: 320, isApple: false },
    { width: 1280, height: 800, isApple: false },
    { width: 360, height: 740, isApple: true },
  ]) {
    const label = `${size.width}x${size.height}${isApple ? " Apple" : ""}`;
    await client.send("Emulation.setUserAgentOverride", { userAgent: isApple ? macUserAgent : userAgent });
    await saveAgain(size);
    await save();
    await waitForAccessibility(client, hasStorageNotice, timeout, `${label} storage notice`);
    await delay(500);
    const nodes = await accessibilitySnapshot(client);
    const offersApp = findAccessibleControl(nodes, ANDROID_APP_BUTTON) !== undefined;
    const namesApp = nodes.some(({ name }) => name.includes("Android"));
    check(`${label} storage notice offers the Android app only off Apple devices`,
      offersApp === !isApple && namesApp === !isApple, JSON.stringify({ offersApp, namesApp }));
    const pane = size.width === 1280 ? await mapBounds(client) : undefined;
    // The scrim behind the notice darkens the map beside the forecast.
    const overMapArea = pane && { x: pane.x + pane.width / 2, y: pane.height - 120, width: 24, height: 24 };
    const overMap = pane && await capturePixels(client, overMapArea);
    const bounds = [];
    for (const name of offersApp ? [ANDROID_APP_BUTTON, "OK"] : ["OK"]) {
      bounds.push({ name, ...await nodeBounds(client, findAccessibleControl(nodes, name).backendDOMNodeId) });
    }
    check(
      `${label} storage notice keeps its buttons on screen`,
      bounds.every(({ x, y, width, height }) =>
        width >= 40 && height >= 36 && x >= 0 && y >= 0 && x + width <= size.width && y + height <= size.height),
      JSON.stringify(bounds),
    );
    if (offersApp) {
      await clickControlWithMouse(client, ANDROID_APP_BUTTON, timeout);
      await closed(label);
      const opened = JSON.stringify(await evaluate(client, "globalThis.__cloudbaseOpened"));
      check(
        `${label} Android app opens in a new tab`,
        opened === JSON.stringify([["https://cloudbasepredictor.github.io/landing/#install", "_blank"]]),
        opened,
      );
    } else {
      await clickControlWithMouse(client, "OK", timeout);
      await closed(label);
    }
    if (pane !== undefined) {
      await delay(500);
      check(`${label} storage notice is drawn above the map pane`, overMap !== await capturePixels(client, overMapArea));
    }
    results.push({ label, offersApp, bounds });
  }
  await client.send("Emulation.setUserAgentOverride", { userAgent });

  // With the keyboard: the app button takes the first Tab; the card itself is no stop.
  await saveAgain({ width: 360, height: 740 });
  await save();
  await waitForAccessibility(client, hasStorageNotice, timeout, "storage notice for the keyboard");
  await pressKey("Tab", 9);
  await pressKey("Enter", 13, "\r");
  await closed("keyboard");
  const openedByKey = await evaluate(client, "globalThis.__cloudbaseOpened.length");
  check("storage notice opens the Android app from the keyboard", openedByKey === 1, String(openedByKey));

  // A full storage: the favorite is not stored, and the notice says so. The next page that can save shows the usual one.
  await saveAgain({ width: 360, height: 740 });
  await evaluate(client, `(() => {
    const original = Storage.prototype.setItem;
    Storage.prototype.setItem = function (key, value) {
      if (key === ${JSON.stringify(FAVORITES_STORAGE_KEY)}) throw new DOMException("Full", "QuotaExceededError");
      return original.call(this, key, value);
    };
  })()`);
  await save();
  await waitForAccessibility(
    client, (nodes) => nodes.some(({ name }) => name.includes(NOT_STORED_NOTICE)), timeout, "notice of a failed save",
  );
  check("a failed save does not claim to be stored", !hasStorageNotice(await accessibilitySnapshot(client)));
  await reloadCurrentPage(client);
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast after a failed save");
  await save();
  await waitForAccessibility(client, hasStorageNotice, timeout, "storage notice after a failed save");
  await pressKey("Escape", 27);
  await closed("Escape");
  return results;
}

async function exerciseFullMap(client, origin, appUrl, apiMocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  await client.send("Page.addScriptToEvaluateOnNewDocument", {
    source: `(() => {
      globalThis.__cloudbaseLocationRequests = 0;
      for (const name of ["watchPosition", "getCurrentPosition"]) {
        const original = Geolocation.prototype[name];
        Geolocation.prototype[name] = function (...args) {
          globalThis.__cloudbaseLocationRequests++;
          return original.apply(this, args);
        };
      }
    })();`,
  });
  const mapUrl = `${appUrl}#/map?${new URLSearchParams({ lat: MOCK_LOCATION.latitude, lon: MOCK_LOCATION.longitude, name: MOCK_LOCATION.name })}`;
  const openMap = async () => {
    await openWithFavorites(client, mapUrl, { width: 320, height: 568 });
    await waitForExpression(
      client,
      `document.querySelector(".cloudbase-map-root .maplibregl-marker") !== null`,
      config.browser.mapMountTimeoutMillis,
      "pins on the map tab",
    );
  };
  const elementCenter = (selector) => evaluate(client, `(() => {
    const element = document.querySelector(${JSON.stringify(selector)});
    if (element === null) return null;
    const bounds = element.getBoundingClientRect();
    const center = { x: bounds.x + bounds.width / 2, y: bounds.y + bounds.height / 2 };
    // Only what a tap at this point would really hit counts.
    const hit = document.elementFromPoint(center.x, center.y);
    return { ...center, isHit: hit !== null && element.contains(hit) };
  })()`);
  const statusExpression = `(document.querySelector(".cloudbase-map-root .cloudbase-map-status")?.innerText ?? "")`;

  apiMocks.mapProvider = "style-down";
  await openMap();
  await waitForExpression(client, `${statusExpression}.includes("reported an error")`, timeout, "map error");
  const retry = await elementCenter(".cloudbase-map-retry");
  check("a map that failed to load offers Retry", retry?.isHit === true, JSON.stringify(retry));
  // A short notice must not take the error and its Retry away.
  await evaluate(client, `(() => {
    document.querySelector(".cloudbase-map-add-point").click();
    document.querySelector("[data-testid=manual-favorite-name]").value = "Added while broken";
    document.querySelector("[data-testid=manual-favorite-coordinates]").value = "47.7, 11.6";
    document.querySelector(".cloudbase-map-manual-save").click();
  })()`);
  await waitForExpression(client, `${statusExpression}.includes("Added while broken")`, timeout, "added notice");
  await clickControlWithMouse(client, "OK", timeout);
  // The second favorite opens the list of favorites, as at a start on the map, after the storage notice.
  const added = await waitForAccessibility(
    client,
    (nodes) => isPlacesListOpen(nodes) && findAccessibleControl(nodes, "Added while broken") !== undefined,
    timeout,
    "favorites after adding",
  );
  // Above the sheet, which stands at the bottom of the window.
  const addedSheetTop = (await nodeBounds(client, added.find(isPlacesHeading).backendDOMNodeId)).y;
  await clickPoint(client, { x: 8, y: Math.max(20, addedSheetTop / 2) });
  await waitForAccessibility(client, (nodes) => !isPlacesListOpen(nodes), timeout, "favorites close after adding");
  await delay(500);
  const messageWithNotice = await evaluate(client, statusExpression);
  const retryWithNotice = await elementCenter(".cloudbase-map-retry");
  check(
    "a notice leaves the map error and Retry in place",
    messageWithNotice.includes("reported an error") && retryWithNotice?.isHit === true,
    JSON.stringify({ messageWithNotice, retryWithNotice }),
  );
  apiMocks.mapProvider = "ok";
  if (retry !== null) {
    await evaluate(client, `document.querySelector(".cloudbase-map-retry")?.click()`);
    await waitForExpression(client, `!${statusExpression}.includes("map")`, timeout, "map after Retry").catch(() => {});
  }
  const afterRetry = await evaluate(client, `({
    message: ${statusExpression},
    maps: document.querySelectorAll(".cloudbase-map-canvas canvas").length,
    labels: [...document.querySelectorAll(".cloudbase-favorite-marker .cloudbase-map-point-label")]
      .filter((label) => label.getBoundingClientRect().width > 0)
      .map((label) => label.textContent)
  })`);
  check("Retry loads the map", !afterRetry.message.includes("map") && afterRetry.maps === 1, JSON.stringify(afterRetry));
  check("map tab names the favorite pins", afterRetry.labels.includes(MOCK_LOCATION.name), afterRetry.labels.join(", "));

  const credits = await evaluate(client, `[".cloudbase-map-launch-attribution", ".cloudbase-map-attribution"].map((name) => {
    const { x, y, width, height } = document.querySelector(".cloudbase-map-root " + name).getBoundingClientRect();
    return { x, y, width, height };
  })`);
  check(
    "launch-site and map credits stand clear of each other at 320 px",
    credits.every(({ x, width }) => width > 0 && x >= 0 && x + width <= 320) &&
      (credits[0].y + credits[0].height <= credits[1].y || credits[1].y + credits[1].height <= credits[0].y ||
        credits[0].x + credits[0].width <= credits[1].x),
    JSON.stringify(credits),
  );

  const locationState = `({
    requests: globalThis.__cloudbaseLocationRequests,
    dots: document.querySelectorAll(".cloudbase-device-location").length
  })`;
  const beforePermission = await evaluate(client, locationState);
  check(
    "map does not ask for the location by itself",
    beforePermission.requests === 0 && beforePermission.dots === 0,
    JSON.stringify(beforePermission),
  );
  const close = await elementCenter(".cloudbase-map-selection-close");
  check("selection card has a close button", close?.isHit === true, JSON.stringify(close));
  if (close !== null) await clickPoint(client, close);
  await delay(300);
  const isCardShown = `document.querySelector(".cloudbase-map-selection-card")?.style.display === "flex"`;
  check("close button hides the selection card", !await evaluate(client, isCardShown));

  const nearMe = await exerciseNearMe(client, origin, openMap, elementCenter, apiMocks);
  const position = { latitude: MOCK_LOCATION.latitude + 0.002, longitude: MOCK_LOCATION.longitude, accuracy: 10 };
  await client.send("Browser.grantPermissions", { origin, permissions: ["geolocation"] });
  await client.send("Emulation.setGeolocationOverride", position);
  await openMap();
  await waitForExpression(
    client,
    `document.querySelector(".cloudbase-device-location") !== null`,
    timeout,
    "own position on the map",
  );
  const before = await elementCenter(".cloudbase-device-location");
  await client.send("Emulation.setGeolocationOverride", { ...position, latitude: position.latitude + 0.002 });
  await waitForExpression(
    client,
    `(() => {
      const bounds = document.querySelector(".cloudbase-device-location")?.getBoundingClientRect();
      return bounds !== undefined && bounds.y + bounds.height / 2 < ${before.y - 3};
    })()`,
    timeout,
    "own position moving north",
  );
  check("map follows the allowed position with a dot", true);
  await client.send("Emulation.clearGeolocationOverride");
  await client.send("Browser.resetPermissions");

  apiMocks.mapProvider = "tiles-down";
  await openMap();
  await waitForExpression(client, `document.querySelector(".cloudbase-map-retry") !== null`, timeout, "tile errors");
  await evaluate(client, `document.querySelector(".cloudbase-map-retry").dataset.first = "yes"`);
  // Beside the message and the selection card.
  const dragMap = () => dragMouse(client, { x: 40, y: 150 }, { x: 40, y: 290 });
  const failedBefore = apiMocks.failedTiles;
  await dragMap();
  await dragMap();
  await delay(500);
  const isSameRetry = await evaluate(client, `document.querySelector(".cloudbase-map-retry")?.dataset.first === "yes"`);
  check(
    "further tile errors keep the same Retry button",
    isSameRetry && apiMocks.failedTiles > failedBefore,
    `${apiMocks.failedTiles - failedBefore} more failed tiles`,
  );
  apiMocks.mapProvider = "ok";
  await dragMap();
  await dragMap();
  await waitForExpression(client, `${statusExpression} === ""`, timeout, "map recovery").catch(() => {});
  const messageAfterRecovery = await evaluate(client, statusExpression);
  check("the map error goes away once tiles load again", messageAfterRecovery === "", messageAfterRecovery);

  const tappedFavorites = await exerciseFavoritesOnMap(client, appUrl, apiMocks);
  await exerciseSortByDistanceFromDevice(client, origin, mapUrl, forecastUrl(appUrl, MOCK_LOCATION, "thermic"));
  await exerciseMapChipsFit(client, mapUrl);
  const zoom = await exerciseZoomButtons(client, mapUrl);
  await exerciseMapSearch(client, mapUrl, apiMocks);
  return { zoom, tappedFavorites, retry, messageWithNotice, afterRetry, credits, beforePermission, close, nearMe, isSameRetry };
}

// Near me, the location button at the bottom right, with the location of the browser in each of its states: a
// refusal says where to allow it, the question of the browser shows while it is open, a fix that does not come
// is waited for until the card says so, and a fix that comes then shows "My location" at the device, whose
// "Show forecast" opens the forecast there. Escape, as Back, closes the card.
async function exerciseNearMe(client, origin, openMap, elementCenter, apiMocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  // NEAR_ME_TIMEOUT of the shared code: how long Near me waits for a fix.
  const nearMeTimeoutMillis = 15_000;
  const card = `document.querySelector(".cloudbase-map-selection-card")`;
  const cardState = `(() => {
    const card = ${card};
    const confirm = card.querySelector(".cloudbase-map-confirm");
    return {
      status: card.dataset.nearMe ?? null,
      shown: card.style.display === "flex",
      label: card.querySelector(".cloudbase-map-selection-label").textContent,
      detail: card.querySelector(".cloudbase-map-selection-detail").textContent,
      action: confirm.style.display === "none" ? null : confirm.textContent,
      history: globalThis.__cloudbaseNearMeHistory ?? [],
    };
  })()`;
  const tapNearMe = async () => {
    await clickPoint(client, await elementCenter(".cloudbase-map-geolocate"));
  };
  const waitForStatus = (status, label, waitMillis = timeout) =>
    waitForExpression(client, `${card}?.dataset.nearMe === ${JSON.stringify(status)}`, waitMillis, label);
  // Every state the card passes through, also those that last only a moment.
  const recordStates = () => evaluate(client, `(() => {
    globalThis.__cloudbaseNearMeHistory = [];
    const card = ${card};
    new MutationObserver(() => {
      const status = card.dataset.nearMe;
      if (status !== undefined && globalThis.__cloudbaseNearMeHistory.at(-1) !== status) {
        globalThis.__cloudbaseNearMeHistory.push(status);
      }
    }).observe(card, { attributes: true, attributeFilter: ["data-near-me"] });
  })()`);
  const setPermission = (setting) => client.send("Browser.setPermission", {
    origin, permission: { name: "geolocation" }, setting,
  });

  await setPermission("denied");
  await openMap();
  await tapNearMe();
  await waitForStatus("DENIED", "Near me refused");
  const denied = await evaluate(client, cardState);
  check(
    "Near me without the permission says to allow it in the site settings and offers to try again",
    denied.shown && denied.label === "My location" && denied.detail.includes("site settings") &&
      denied.action === "Try again",
    JSON.stringify(denied),
  );

  // A browser without a window for its question refuses at once; the page here sees one that stays open.
  const { identifier: prompt } = await client.send("Page.addScriptToEvaluateOnNewDocument", {
    source: `(() => {
      const status = new EventTarget();
      status.state = "prompt";
      globalThis.__cloudbasePermission = status;
      navigator.permissions.query = () => Promise.resolve(status);
      Geolocation.prototype.watchPosition = () => 1;
    })();`,
  });
  await openMap();
  await recordStates();
  await tapNearMe();
  await waitForStatus("ASKING", "Near me asks");
  const asking = await evaluate(client, cardState);
  check(
    "Near me shows that the browser asks for the location while it does, without a button",
    asking.shown && asking.label === "My location" && asking.detail.includes("question of your browser") &&
      asking.action === null,
    JSON.stringify(asking),
  );
  // The browser keeps saying that it asks, and no fix comes: the question too ends with a way to try again.
  await waitForStatus("TIMED_OUT", "Near me gives up on a question without an answer", nearMeTimeoutMillis + timeout);
  const unanswered = await evaluate(client, cardState);
  check(
    "a question of the browser that never ends times out and offers to try again",
    unanswered.history.join() === "ASKING,TIMED_OUT" && unanswered.action === "Try again",
    JSON.stringify(unanswered),
  );
  // The answer of the user, at last: no.
  await evaluate(client, `(() => {
    globalThis.__cloudbasePermission.state = "denied";
    globalThis.__cloudbasePermission.dispatchEvent(new Event("change"));
  })()`);
  await waitForStatus("DENIED", "Near me refused in the question");
  await client.send("Page.removeScriptToEvaluateOnNewDocument", { identifier: prompt });

  // A browser that keeps saying that it asks after the user allowed: the position it gave proves the grant, so a
  // second tap, on a device that does not move, shows My location again rather than the question.
  const { identifier: stillPrompt } = await client.send("Page.addScriptToEvaluateOnNewDocument", {
    source: `(() => {
      const status = new EventTarget();
      status.state = "prompt";
      navigator.permissions.query = () => Promise.resolve(status);
      Geolocation.prototype.watchPosition = (success) => {
        setTimeout(() => success({
          coords: { latitude: ${MOCK_LOCATION.latitude}, longitude: ${MOCK_LOCATION.longitude}, accuracy: 10 },
          timestamp: Date.now(),
        }), 300);
        return 1;
      };
    })();`,
  });
  await openMap();
  await tapNearMe();
  await waitForStatus("FOUND", "Near me with a browser that still says it asks");
  await pressKey(client, "Escape", 27);
  await waitForExpression(client, `${card}.style.display === "none"`, timeout, "card closed before the second tap");
  await recordStates();
  await tapNearMe();
  await waitForStatus("FOUND", "a second Near me with a browser that still says it asks");
  const again = await evaluate(client, cardState);
  check(
    "a second Near me shows My location without the question when the browser still says that it asks",
    again.shown && !again.history.includes("ASKING"),
    JSON.stringify(again),
  );
  await client.send("Page.removeScriptToEvaluateOnNewDocument", { identifier: stillPrompt });

  await client.send("Browser.grantPermissions", { origin, permissions: ["geolocation"] });
  // Without coordinates the browser reports that the position is unavailable.
  await client.send("Emulation.setGeolocationOverride", {});
  await openMap();
  await recordStates();
  await tapNearMe();
  await waitForStatus("WAITING", "Near me waits for a fix");
  const waiting = await evaluate(client, cardState);
  check(
    "Near me waits for a fix with a message and without a button",
    waiting.detail.includes("Finding your location") && waiting.action === null,
    JSON.stringify(waiting),
  );
  await waitForStatus("TIMED_OUT", "Near me gives up waiting", nearMeTimeoutMillis + timeout);
  const timedOut = await evaluate(client, cardState);
  check(
    "Near me says that no fix came and offers to try again",
    timedOut.detail.includes("No location yet") && timedOut.action === "Try again",
    JSON.stringify(timedOut),
  );

  const position = { latitude: MOCK_LOCATION.latitude + 0.01, longitude: MOCK_LOCATION.longitude + 0.01, accuracy: 10 };
  await client.send("Emulation.setGeolocationOverride", position);
  await waitForStatus("FOUND", "a fix that comes late");
  await waitForExpression(client, `document.querySelector(".cloudbase-device-location") !== null`, timeout, "dot");
  // The map flies there.
  await delay(2_000);
  const found = await evaluate(client, `(() => {
    const map = document.querySelector(".cloudbase-map-canvas").getBoundingClientRect();
    const dot = document.querySelector(".cloudbase-device-location").getBoundingClientRect();
    return {
      card: ${cardState},
      dx: Math.abs(dot.x + dot.width / 2 - (map.x + map.width / 2)),
      dy: Math.abs(dot.y + dot.height / 2 - (map.y + map.height / 2)),
    };
  })()`);
  const coordinates = `${position.latitude.toFixed(4)}, ${position.longitude.toFixed(4)}`;
  check(
    "a fix that comes late shows My location with its coordinates in the middle of the map",
    found.card.label === "My location" && found.card.detail === coordinates && found.card.action === "Show forecast" &&
      found.dx < 40 && found.dy < 40,
    JSON.stringify(found),
  );

  // Escape closes the topmost layer only: what opens over the card goes first, the card stays.
  const escapeKeepsTheCard = async (name, open, isOpen) => {
    await open();
    await waitForExpression(client, isOpen, timeout, `${name} open over the card`);
    await pressKey(client, "Escape", 27);
    await waitForExpression(client, `!(${isOpen})`, timeout, `${name} closed by Escape`).catch(() => {});
    const state = await evaluate(client, `({ open: ${isOpen}, card: ${cardState} })`);
    check(
      `Escape with the ${name} over the My location card closes only the ${name}`,
      !state.open && state.card.shown && state.card.status === "FOUND",
      JSON.stringify(state),
    );
  };
  await escapeKeepsTheCard(
    "layer menu",
    async () => clickPoint(client, await elementCenter(".cloudbase-map-layer-menu-button")),
    `document.querySelector(".cloudbase-map-layer-menu").style.display === "flex"`,
  );
  await escapeKeepsTheCard(
    "add form",
    async () => clickPoint(client, await elementCenter(".cloudbase-map-add-point")),
    `document.querySelector("[data-testid=manual-favorite-form]").style.display === "flex"`,
  );
  await escapeKeepsTheCard(
    "Recent sheet",
    async () => {
      await clickAccessibleControl(client, "Recent", timeout);
      // The keys go to the sheet once the page of Compose has the focus; the chip that opened it is a button of the map.
      await delay(500);
      await evaluate(client, `[...document.querySelectorAll("*")].map((element) => element.shadowRoot?.querySelector("canvas"))
        .find(Boolean)?.focus()`);
    },
    `document.querySelector(".cloudbase-map-root").hasAttribute("inert")`,
  );

  // Escape, as Back, closes the card once nothing is over it; the button keeps the focus after the tap.
  await tapNearMe();
  await waitForStatus("FOUND", "Near me again");
  await pressKey(client, "Escape", 27);
  await waitForExpression(client, `${card}.style.display === "none"`, timeout, "card closed by Escape").catch(() => {});
  const closed = await evaluate(client, cardState);
  check("Escape closes the My location card", !closed.shown, JSON.stringify(closed));

  await tapNearMe();
  await waitForStatus("FOUND", "Near me for the forecast");
  // The forecast of the device is not the place that the mocks expect.
  apiMocks.location = null;
  const requestsBefore = apiMocks.forecastRequestParams.length;
  await clickPoint(client, await elementCenter(".cloudbase-map-confirm"));
  await waitForExpression(client, `location.hash.startsWith("#/forecast")`, timeout, "forecast of my location");
  const hash = await evaluate(client, "location.hash");
  // Its request comes before the mocks expect their place again.
  const askedForMyLocation = () => apiMocks.forecastRequestParams.slice(requestsBefore)
    .some((request) => Math.abs(Number(request.latitude) - position.latitude) < 1e-3);
  for (let waited = 0; !askedForMyLocation() && waited < timeout; waited += 100) await delay(100);
  apiMocks.location = MOCK_LOCATION;
  const route = new URLSearchParams(hash.slice(hash.indexOf("?") + 1));
  check(
    "Show forecast of My location opens the forecast at the device",
    Math.abs(Number(route.get("lat")) - position.latitude) < 1e-3 &&
      Math.abs(Number(route.get("lon")) - position.longitude) < 1e-3,
    hash,
  );
  await client.send("Emulation.clearGeolocationOverride");
  await client.send("Browser.resetPermissions");
  return { denied, asking, unanswered, waiting, timedOut, found, closed, hash };
}

// On a phone the search bar ends before the settings button and the chips fit whole in the row under them:
// Favorites may show its star alone, the row does not scroll, and each chip ends by the edge of that button.
async function exerciseMapChipsFit(client, mapUrl) {
  await openWithFavorites(client, mapUrl, { width: 390, height: 844 });
  await waitForMap(client, "map for its chips");
  await settleLayout(client);
  const state = await evaluate(client, `(() => {
    const row = document.querySelector(".cloudbase-map-chips");
    const box = row.getBoundingClientRect();
    const settings = document.querySelector(".cloudbase-map-settings").getBoundingClientRect();
    const search = document.querySelector(".cloudbase-map-search").getBoundingClientRect();
    const chips = [...row.querySelectorAll(".cloudbase-map-chip")]
      .filter((chip) => getComputedStyle(chip).display !== "none")
      .map((chip) => {
        const bounds = chip.getBoundingClientRect();
        return { name: chip.getAttribute("aria-label"), left: bounds.left, right: bounds.right };
      });
    return {
      fit: row.dataset.fit, rowRight: box.right, rowTop: box.top, settingsLeft: settings.left, chips,
      settingsRight: settings.right, searchRight: search.right, searchBottom: search.bottom,
      scrolls: row.scrollWidth > row.clientWidth,
    };
  })()`);
  check(
    "390 px: the search bar ends before the settings button",
    state.searchRight <= state.settingsLeft,
    JSON.stringify(state),
  );
  check(
    "390 px: the map chips fit whole under the search bar",
    state.fit !== "scroll" && !state.scrolls && state.chips.length === 3 && state.rowTop >= state.searchBottom - 1 &&
      state.chips.every(({ right }) => right <= Math.min(state.rowRight, state.settingsRight + 1)),
    JSON.stringify(state),
  );
}

// The search of the map, a field at its top: two letters search, a town comes from the geocoder and a favorite
// from the device, the arrows walk the results and Enter shows the place with its card. Escape closes the
// results, then empties the field. Without a network or with a failing geocoder the favorites stay with a note,
// and a text that matches nothing says so.
async function exerciseMapSearch(client, mapUrl, apiMocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  const field = `document.querySelector(".cloudbase-map-search-input")`;
  const panel = `document.querySelector(".cloudbase-map-search-panel")`;
  const searchState = () => evaluate(client, `(() => {
    const panel = ${panel};
    return {
      text: ${field}.value,
      expanded: ${field}.getAttribute("aria-expanded"),
      active: ${field}.getAttribute("aria-activedescendant"),
      focused: document.activeElement === ${field},
      open: panel.style.display !== "none",
      rows: [...panel.querySelectorAll("[role=option]")].map((row) => ({
        title: row.querySelector(".cloudbase-map-search-row-title").textContent,
        detail: row.querySelector(".cloudbase-map-search-row-detail").textContent,
        selected: row.getAttribute("aria-selected"),
      })),
      notice: panel.querySelector(".cloudbase-map-search-notice").style.display === "none" ? "" :
        panel.querySelector(".cloudbase-map-search-notice").textContent,
      message: panel.querySelector(".cloudbase-map-search-message").style.display === "none" ? "" :
        panel.querySelector(".cloudbase-map-search-message").textContent,
      card: document.querySelector(".cloudbase-map-selection-card")?.style.display === "flex",
      label: document.querySelector(".cloudbase-map-selection-label")?.textContent ?? "",
    };
  })()`);
  const waitSearch = (predicate, label) => waitForExpression(client, `(() => {
    const panel = ${panel};
    const rows = [...panel.querySelectorAll("[role=option]")].map((row) => row.textContent);
    const message = panel.querySelector(".cloudbase-map-search-message");
    const notice = panel.querySelector(".cloudbase-map-search-notice");
    return (${predicate})({
      open: panel.style.display !== "none", rows,
      message: message.style.display === "none" ? "" : message.textContent,
      notice: notice.style.display === "none" ? "" : notice.textContent,
      text: ${field}.value,
    });
  })()`, timeout, label);
  const center = (selector) => evaluate(client, `(() => {
    const bounds = document.querySelector(${JSON.stringify(selector)}).getBoundingClientRect();
    return { x: bounds.x + bounds.width / 2, y: bounds.y + bounds.height / 2 };
  })()`);
  const tap = async (point) => {
    await sendTouch(client, "touchStart", [point]);
    await sendTouch(client, "touchEnd", []);
  };
  // The search is closed, and the chips take clicks again.
  const isClosed = `(() => {
    const chips = document.querySelector(".cloudbase-map-chips");
    return ${panel}.style.display === "none" && ${field}.getAttribute("aria-expanded") === "false" &&
      !chips.hasAttribute("inert") && getComputedStyle(chips).display !== "none";
  })()`;
  const type = async (text) => {
    await evaluate(client, `${field}.select()`);
    if (text === "") {
      await pressKey(client, "Backspace", 8);
    } else {
      await client.send("Input.insertText", { text });
    }
  };

  // A place of the search opens its forecast in the pane of a wide window, wherever it is.
  const forecastLocation = apiMocks.location;
  apiMocks.location = null;
  for (const width of [390, 1440]) {
    apiMocks.geocoding = "ok";
    await openWithFavorites(client, mapUrl, { width, height: width === 390 ? 844 : 900 });
    await waitForMap(client, `map for the search at ${width} px`);
    const field_ = await evaluate(client, `(() => {
      const input = ${field};
      return input === null ? null : {
        role: input.getAttribute("role"), label: input.getAttribute("aria-label"),
        controls: input.getAttribute("aria-controls"), placeholder: input.placeholder,
      };
    })()`);
    check(
      `${width} px: the search field is a labelled combobox over the map`,
      field_?.role === "combobox" && field_.label === "Search places" && field_.controls !== null,
      JSON.stringify(field_),
    );
    // The focus alone, such as by Tab, does not open the results; a click does.
    await evaluate(client, `${field}.focus()`);
    await delay(300);
    const focusedOnly = await searchState();
    check(`${width} px: the focus alone does not open the search`, focusedOnly.focused && !focusedOnly.open,
      JSON.stringify(focusedOnly));
    await clickPoint(client, await center(".cloudbase-map-search-input"));
    await waitSearch(`({ open, message }) => open && message.startsWith("Favorites, launch sites and towns")`, "hint");
    check(`${width} px: an empty field says what the search looks through`, true);

    await type("Br");
    await waitSearch(`({ rows }) => rows.some((row) => row.startsWith("Braunsried"))`, "town of two letters");
    const results = await searchState();
    check(
      `${width} px: two letters find the favorite and a town of the geocoder`,
      results.rows.some(({ title }) => title === MOCK_LOCATION.name) &&
        results.rows.some(({ title, detail }) => title === "Braunsried" && detail.includes("Bavaria, Germany")),
      JSON.stringify(results.rows),
    );
    check(`${width} px: the geocoder is asked with the typed text`, apiMocks.geocodingQueries.includes("Br"),
      apiMocks.geocodingQueries.join(","));

    // An Enter that confirms the text of an input method, such as for Chinese, is that method's: it picks nothing.
    await pressKey(client, "ArrowDown", 40);
    const beforeComposing = await searchState();
    await client.send("Input.dispatchKeyEvent", {
      type: "rawKeyDown", key: "Enter", code: "Enter", windowsVirtualKeyCode: 229, nativeVirtualKeyCode: 229,
    });
    await client.send("Input.dispatchKeyEvent", { type: "keyUp", key: "Enter", code: "Enter", windowsVirtualKeyCode: 229 });
    const composing = await searchState();
    check(
      `${width} px: an Enter while an input method composes picks no row`,
      composing.open && composing.expanded === "true" && composing.label === beforeComposing.label,
      JSON.stringify({ beforeComposing, composing }),
    );
    await pressKey(client, "ArrowUp", 38);

    // The back arrow closes the search, with the mouse and with a finger, and the chips are back.
    await clickPoint(client, await center(".cloudbase-map-search-back"));
    await waitForExpression(client, isClosed, timeout, "search closed by the back arrow").catch(() => {});
    check(`${width} px: a click on the back arrow closes the search and gives the chips back`,
      await evaluate(client, isClosed), JSON.stringify(await searchState()));
    await clickPoint(client, await center(".cloudbase-map-search-input"));
    await waitSearch(`({ open }) => open`, "search opened by a click");
    await tap(await center(".cloudbase-map-search-back"));
    await waitForExpression(client, isClosed, timeout, "search closed by a tap on the back arrow").catch(() => {});
    check(`${width} px: a tap on the back arrow closes the search and gives the chips back`,
      await evaluate(client, isClosed), JSON.stringify(await searchState()));
    const refocused = await searchState();
    check(`${width} px: the search stays closed after its back arrow, with its text`,
      !refocused.open && refocused.text === "Br", JSON.stringify(refocused));

    // Another tab in front takes the focus of the page, but not the search.
    await clickPoint(client, await center(".cloudbase-map-search-input"));
    await waitSearch(`({ open }) => open`, "search opened before another tab");
    const { targetId } = await client.send("Target.createTarget", { url: "about:blank" });
    await waitForExpression(client, `document.visibilityState === "hidden"`, timeout, "another tab in front");
    await delay(300);
    const behind = await searchState();
    await client.send("Target.closeTarget", { targetId });
    await client.send("Page.bringToFront");
    await waitForExpression(client, `document.hasFocus()`, timeout, "focus back from another tab");
    await delay(300);
    const returned = await searchState();
    check(`${width} px: a switch to another tab and back keeps the search open`,
      behind.open && returned.open && returned.focused, JSON.stringify({ behind, returned }));

    // The focus moving out of the bar by Tab or Shift+Tab closes the search, also when the results scroll, which
    // makes a box a stop of Tab by itself.
    const inBar = `document.querySelector(".cloudbase-map-search").contains(document.activeElement)`;
    for (const { keys, modifiers, scrolls } of [
      { keys: "Tab", modifiers: 0, scrolls: false },
      { keys: "Tab", modifiers: 0, scrolls: true },
      { keys: "Shift+Tab", modifiers: 8, scrolls: true },
    ]) {
      const label = `${keys} out of the search bar${scrolls ? " with results that scroll" : ""}`;
      await clickPoint(client, await center(".cloudbase-map-search-input"));
      await waitSearch(`({ open, rows }) => open && rows.length > 1`, `search opened before ${label}`);
      if (scrolls) {
        await evaluate(client, `Object.assign(${panel}.style, { bottom: "auto", height: "80px" })`);
        await waitForExpression(client, `${panel}.scrollHeight > ${panel}.clientHeight`, timeout, "results that scroll");
      }
      for (let step = 0; step < 4 && await evaluate(client, inBar); step++) await pressKey(client, "Tab", 9, modifiers);
      await waitForExpression(client, isClosed, timeout, `search closed by ${label}`).catch(() => {});
      const tabbed = await searchState();
      check(`${width} px: ${label} closes the search`,
        !(await evaluate(client, inBar)) && !tabbed.open, JSON.stringify(tabbed));
      await evaluate(client, `Object.assign(${panel}.style, { bottom: "", height: "" })`);
    }
    if (width >= 1000) {
      // Beside the panel the map takes no clicks while it is open: a press there closes the search.
      await clickPoint(client, await center(".cloudbase-map-search-input"));
      await waitSearch(`({ open }) => open`, "search opened before a press beside it");
      const beforePress = await searchState();
      const beside = await evaluate(client, `(() => {
        const bounds = ${panel}.getBoundingClientRect();
        return { x: bounds.right + (innerWidth - bounds.right) / 2, y: bounds.top + bounds.height / 2 };
      })()`);
      await clickPoint(client, beside);
      await waitForExpression(client, isClosed, timeout, "search closed by a press beside it").catch(() => {});
      await delay(500);
      const pressed = await searchState();
      // The press only closes the search: it picks no place on the map.
      check(`${width} px: a press on the map beside the results closes the search and picks nothing`,
        !pressed.open && pressed.label === beforePress.label && pressed.card === beforePress.card,
        JSON.stringify({ beside, pressed }));
    }

    // The mouse empties the field with its clear button and opens a row.
    await clickPoint(client, await center(".cloudbase-map-search-input"));
    await waitSearch(`({ open }) => open`, "search opened again");
    await clickPoint(client, await center(".cloudbase-map-search-clear"));
    await waitSearch(`({ text, open }) => text === "" && open`, "field emptied by its clear button");
    check(`${width} px: the clear button empties the field and keeps the search open`, true);
    // The arrow chooses the favorite before the towns answer; when they come, the favorite stays chosen.
    await type("Br");
    await waitSearch(`({ rows }) => rows.length > 0`, "favorite before the towns");
    await pressKey(client, "ArrowDown", 40);
    const early = (await searchState()).rows.find(({ selected }) => selected === "true")?.title ?? null;
    await waitSearch(`({ rows }) => rows.some((row) => row.startsWith("Braunsried"))`, "town after the clear button");
    const late = (await searchState()).rows.find(({ selected }) => selected === "true")?.title ?? null;
    check(`${width} px: the row the arrow chose stays chosen when the towns arrive`, early !== null && late === early,
      JSON.stringify({ early, late }));
    await pressKey(client, "ArrowUp", 38);

    await pressKey(client, "ArrowDown", 40);
    await pressKey(client, "ArrowDown", 40);
    const walked = await searchState();
    const town = walked.rows.findIndex(({ title }) => title === "Braunsried");
    check(
      `${width} px: the arrow keys walk the results`,
      walked.active !== null && walked.rows.filter(({ selected }) => selected === "true").length === 1 &&
        walked.focused,
      JSON.stringify(walked),
    );
    // Back to the town, wherever it stands in the list.
    for (let step = walked.rows.findIndex(({ selected }) => selected === "true"); step !== town;) {
      await pressKey(client, step < town ? "ArrowDown" : "ArrowUp", step < town ? 40 : 38);
      step += step < town ? 1 : -1;
    }
    await pressKey(client, "Enter", 13);
    await waitForExpression(
      client,
      `document.querySelector(".cloudbase-map-selection-label")?.textContent?.startsWith("Braunsried") === true`,
      timeout,
      "card of the town",
    );
    const picked = await searchState();
    // Beside the forecast the pane opens the forecast of the place instead of its card.
    check(
      `${width} px: Enter selects the place and closes the results`,
      picked.label.startsWith("Braunsried") && (picked.card || width > 390) && !picked.open &&
        picked.expanded === "false" && picked.text === "Br",
      JSON.stringify(picked),
    );

    // The field keeps the focus after a pick; a click opens the results again.
    await evaluate(client, `${field}.click()`);
    await waitSearch(`({ open }) => open`, "search again");
    await pressKey(client, "Escape", 27);
    await waitSearch(`({ open }) => !open`, "results closed");
    const closed = await searchState();
    check(`${width} px: Escape closes the results and keeps the text`, closed.text === "Br", JSON.stringify(closed));
    await pressKey(client, "Escape", 27);
    await waitSearch(`({ text }) => text === ""`, "field emptied");
    check(`${width} px: a second Escape empties the field`, true);

    await type("Br");
    // The map still flies to the town of Enter, so the distances of the rows change under the mouse.
    await waitSearch(`({ rows }) => rows.some((row) => row.startsWith("Braunsried"))`, "town for the mouse");
    const favoriteRow = `[...${panel}.querySelectorAll("[role=option]")]
      .find((row) => row.textContent.startsWith("Brauneck"))`;
    await evaluate(client, `${favoriteRow}.scrollIntoView({ block: "nearest" })`);
    await clickPoint(client, await evaluate(client, `(() => {
      const bounds = ${favoriteRow}.getBoundingClientRect();
      return { x: bounds.x + bounds.width / 2, y: bounds.y + bounds.height / 2 };
    })()`));
    await waitForExpression(client, isClosed, timeout, "search closed by a click on a row").catch(() => {});
    const clicked = await searchState();
    check(
      `${width} px: a click on a row shows the place and closes the search`,
      !clicked.open && clicked.label.startsWith("Brauneck"),
      JSON.stringify(clicked),
    );
    await evaluate(client, `${field}.click()`);
    await waitSearch(`({ open }) => open`, "search again after the mouse");

    await type("xq");
    await waitSearch(`({ message }) => message.startsWith("Nothing found")`, "nothing found");
    check(`${width} px: a text that matches nothing says so`, true);

    apiMocks.geocoding = "offline";
    await type("Bra");
    await waitSearch(
      `({ notice, rows }) => notice.startsWith("No connection") && rows.some((row) => row.startsWith(${JSON.stringify(MOCK_LOCATION.name)}))`,
      "offline notice",
    );
    check(`${width} px: without a network the favorites stay and the search says that towns need it`, true);

    apiMocks.geocoding = "error";
    await type("Brau");
    await waitSearch(`({ notice }) => notice.startsWith("Towns could not be searched")`, "geocoder error");
    check(`${width} px: a failing geocoder keeps the favorites and says that towns failed`, true);
    apiMocks.geocoding = "ok";
    await pressKey(client, "Escape", 27);
    await pressKey(client, "Escape", 27);
  }
  apiMocks.location = forecastLocation;
}

// + and − at the bottom right: a mouse click and the + and − keys while the map has the focus step one whole level
// around the middle of the map; each button turns off at its limit and then does nothing, without losing the focus.
// At every size they stand whole and apart from the other buttons, the card and the credits.
async function exerciseZoomButtons(client, mapUrl) {
  const timeout = config.browser.interactionTimeoutMillis;
  const camera = () => evaluate(client, `(() => {
    const strings = JSON.parse(localStorage.getItem(${JSON.stringify(USER_STATE_STORAGE_KEY)}) ?? "{}").strings ?? {};
    const read = (key) => Number(strings[key]);
    return { latitude: read("map_camera_latitude"), longitude: read("map_camera_longitude"), zoom: read("map_camera_zoom") };
  })()`);
  const buttonState = () => evaluate(client, `[".cloudbase-map-zoom-in", ".cloudbase-map-zoom-out"].map((name) => {
    const button = document.querySelector(name);
    return { name: button?.getAttribute("aria-label"), off: button?.getAttribute("aria-disabled") === "true" };
  })`);
  const waitForZoom = (zoom, label) => checkEventually(label, camera, (value) => Math.abs(value.zoom - zoom) < 0.01);
  const clickButton = async (name) => {
    const center = await evaluate(client, `(() => {
      const bounds = document.querySelector(${JSON.stringify(name)}).getBoundingClientRect();
      return { x: bounds.x + bounds.width / 2, y: bounds.y + bounds.height / 2 };
    })()`);
    await clickPoint(client, center);
  };

  await openWithFavorites(client, mapUrl, { width: 390, height: 844 });
  await waitForMap(client, "map for its zoom buttons");
  await waitForExpression(client, `document.querySelector(".cloudbase-map-root .maplibregl-marker") !== null`, timeout, "pins");
  await checkLayout(client, "390 px");
  const start = await camera();
  check("the map opens a place at zoom 10", Math.abs(start.zoom - 10) < 0.01, JSON.stringify(start));
  const names = await buttonState();
  check(
    "+ and − are named and on",
    names[0].name === "Zoom in" && names[1].name === "Zoom out" && !names[0].off && !names[1].off,
    JSON.stringify(names),
  );

  await clickButton(".cloudbase-map-zoom-in");
  await waitForZoom(11, "a click on + zooms in one level");
  await clickButton(".cloudbase-map-zoom-out");
  await waitForZoom(10, "a click on − zooms out one level");
  const afterClicks = await camera();
  check(
    "the zoom buttons keep the middle of the map",
    Math.abs(afterClicks.latitude - start.latitude) < 1e-6 && Math.abs(afterClicks.longitude - start.longitude) < 1e-6,
    JSON.stringify({ start, afterClicks }),
  );
  // Two quick clicks add up to two whole levels.
  await clickButton(".cloudbase-map-zoom-in");
  await clickButton(".cloudbase-map-zoom-in");
  await waitForZoom(12, "two quick clicks on + zoom in two levels");

  await evaluate(client, `document.querySelector(".maplibregl-canvas").focus()`);
  await pressKey(client, "=", 187);
  await waitForZoom(13, "the + key zooms the focused map in");
  await pressKey(client, "-", 189);
  await waitForZoom(12, "the − key zooms the focused map out");

  // With the keys, two levels at a time, each once the one before has ended, until a press moves nothing more.
  const pressUntilStopped = async (key, keyCode) => {
    for (let step = 0; step < 14; step++) {
      const before = (await camera()).zoom;
      await pressKey(client, key, keyCode, SHIFT_KEY);
      const deadline = performance.now() + 1_500;
      while ((await camera()).zoom === before && performance.now() < deadline) await delay(100);
      if ((await camera()).zoom === before) return before;
    }
    return (await camera()).zoom;
  };
  // MapLibre's own limits: 22 at the closest; at the farthest, where the 512 px world is as high as the map,
  // below 0 on a map lower than that, but never below MapLibre's least zoom of -2.
  const farthest = () => evaluate(
    client,
    `Math.max(-2, Math.log2(document.querySelector(".cloudbase-map-canvas").clientHeight / 512))`,
  );
  const closestReached = await pressUntilStopped("=", 187);
  check("the keys stop at MapLibre's closest level, 22", Math.abs(closestReached - 22) < 0.01, String(closestReached));
  await checkEventually("+ turns off at the closest level", buttonState, ([zoomIn, zoomOut]) => zoomIn.off && !zoomOut.off);
  await evaluate(client, `document.querySelector(".cloudbase-map-zoom-in").focus()`);
  await pressKey(client, "Enter", 13);
  await clickButton(".cloudbase-map-zoom-in");
  await delay(800);
  const atClosest = {
    zoom: (await camera()).zoom,
    focus: await evaluate(client, `document.activeElement?.className ?? ""`),
  };
  check(
    "an off + does nothing and keeps the focus",
    Math.abs(atClosest.zoom - 22) < 0.01 && atClosest.focus.includes("cloudbase-map-zoom-in"),
    JSON.stringify(atClosest),
  );

  const checkFarthest = async (label) => {
    await evaluate(client, `document.querySelector(".maplibregl-canvas").focus()`);
    const reached = await pressUntilStopped("-", 189);
    const expected = await farthest();
    check(`${label}: the keys stop where MapLibre stops zooming out`, Math.abs(reached - expected) < 0.02,
      JSON.stringify({ reached, expected }));
    await checkEventually(`${label}: − turns off there and + stays on`, buttonState,
      ([zoomIn, zoomOut]) => !zoomIn.off && zoomOut.off);
    await clickButton(".cloudbase-map-zoom-out");
    await delay(800);
    check(`${label}: an off − does nothing`, Math.abs((await camera()).zoom - reached) < 0.01, JSON.stringify(await camera()));
    return reached;
  };
  const atFarthest = await checkFarthest("390x844");
  await clickButton(".cloudbase-map-zoom-in");
  await waitForZoom(Math.floor(atFarthest + 0.01) + 1, "+ zooms in again from the farthest level");
  // A map taller than the world at zoom 2 stops zooming out above 2.
  await resizeWindow(client, { width: 1000, height: 2300, mobile: false });
  await waitForMap(client, "map at 1000x2300");
  const tallFarthest = await checkFarthest("1000x2300");

  const sizes = [];
  for (const size of [{ width: 320, height: 568 }, { width: 1440, height: 900 }, { width: 640, height: 320 }, { width: 740, height: 360 }]) {
    await resizeWindow(client, { ...size, mobile: size.width < 1000 });
    await waitForMap(client, `map at ${size.width}x${size.height}`);
    sizes.push(await checkLayout(client, `${size.width}x${size.height}`));
  }
  const withCard = [];
  for (const size of [{ width: 375, height: 500 }, { width: 375, height: 548 }]) {
    withCard.push(await checkCardOnTurnedMap(client, size));
  }
  return { start, afterClicks, atClosest, atFarthest, tallFarthest, sizes, withCard };
}

/**
 * On a short upright phone with the map turned, so that north shows above the layers, + and − give way to the
 * card of a tapped point: the card shows whole, with its "Show forecast" button inside it.
 */
async function checkCardOnTurnedMap(client, size) {
  const label = `${size.width}x${size.height} turned map with a card`;
  await resizeWindow(client, { ...size, mobile: true });
  await waitForMap(client, `map at ${size.width}x${size.height}`);
  await evaluate(client, `document.querySelector(".maplibregl-canvas").focus()`);
  await pressKey(client, "ArrowLeft", 37, SHIFT_KEY);
  await waitForExpression(
    client,
    `getComputedStyle(document.querySelector(".cloudbase-map-north-reset")).display !== "none"`,
    config.browser.interactionTimeoutMillis,
    `${label}: north`,
  );
  const point = { x: size.width / 2 - 40, y: size.height / 2 };
  for (const type of ["mousePressed", "mouseReleased"]) {
    await client.send("Input.dispatchMouseEvent", { type, ...point, button: "left", clickCount: 1 });
  }
  await waitForExpression(
    client,
    `document.querySelector(".cloudbase-map-selection-card")?.style.display === "flex"`,
    config.browser.interactionTimeoutMillis,
    `${label}: card`,
  );
  const layout = await checkLayout(client, label);
  const card = await evaluate(client, `(() => {
    const card = document.querySelector(".cloudbase-map-selection-card");
    const box = (element) => {
      const { left, top, right, bottom } = element.getBoundingClientRect();
      return { left, top, right, bottom };
    };
    return {
      card: box(card),
      confirm: box(document.querySelector(".cloudbase-map-confirm")),
      scrollHeight: card.scrollHeight,
      clientHeight: card.clientHeight,
    };
  })()`);
  check(
    `${label}: the card shows whole, "Show forecast" inside it`,
    card.scrollHeight <= card.clientHeight + 1 && card.confirm.top >= card.card.top - 0.5 &&
      card.confirm.bottom <= card.card.bottom + 0.5 && card.confirm.bottom > card.confirm.top,
    JSON.stringify(card),
  );
  // Back to north and no card for what comes next.
  await evaluate(client, `document.querySelector(".cloudbase-map-north-reset").click()`);
  await evaluate(client, `document.querySelector(".cloudbase-map-selection-close")?.click()`);
  return { ...layout, card };
}

/**
 * + and − stand whole on the map, apart from each other and from the other map buttons, the chips, the card and
 * the credits: in the column of the location button, or beside it on a short map, − level with it.
 */
async function checkLayout(client, label) {
  await settleLayout(client);
  const layout = await evaluate(client, `(() => {
    const visible = (element) => element !== null && element.getClientRects().length > 0 &&
      getComputedStyle(element).visibility !== "hidden";
    const box = (element) => {
      const { left, top, right, bottom } = element.getBoundingClientRect();
      return { left, top, right, bottom };
    };
    const root = box(document.querySelector(".cloudbase-map-root"));
    const zoom = [".cloudbase-map-zoom-in", ".cloudbase-map-zoom-out"].map((name) => document.querySelector(name));
    const others = [
      ".cloudbase-map-add-point", ".cloudbase-map-north-reset", ".cloudbase-map-layer-menu-button",
      ".cloudbase-map-geolocate", ".cloudbase-map-settings", ".cloudbase-map-close", ".cloudbase-map-chip",
      ".cloudbase-map-selection-card", ".cloudbase-map-attribution", ".cloudbase-map-launch-attribution",
    ].flatMap((name) => [...document.querySelectorAll(".cloudbase-map-root " + name)])
      .filter(visible)
      .map((element) => ({ name: element.className, ...box(element) }));
    const hits = zoom.filter(visible).map((button) => {
      const { left, top, right, bottom } = box(button);
      const hit = document.elementFromPoint((left + right) / 2, (top + bottom) / 2);
      return hit !== null && button.contains(hit);
    });
    return {
      root,
      zoom: zoom.filter(visible).map(box),
      others,
      hits,
      location: box(document.querySelector(".cloudbase-map-geolocate")),
      hasCard: visible(document.querySelector(".cloudbase-map-selection-card")),
    };
  })()`);
  const overlaps = (a, b) => a.left < b.right && b.left < a.right && a.top < b.bottom && b.top < a.bottom;
  const [zoomIn, zoomOut] = layout.zoom;
  const isShown = layout.zoom.length === 2;
  const clashes = isShown
    ? layout.zoom.flatMap((button) => layout.others.filter((other) => overlaps(button, other)).map(({ name }) => name))
    : [];
  const inside = layout.zoom.every(({ left, top, right, bottom }) =>
    left >= layout.root.left && right <= layout.root.right && top >= layout.root.top && bottom <= layout.root.bottom);
  const inColumn = isShown && Math.abs(zoomIn.left - layout.location.left) < 1 && zoomOut.bottom <= layout.location.top;
  const beside = isShown && Math.abs(zoomOut.bottom - layout.location.bottom) < 1 && zoomOut.right <= layout.location.left;
  check(
    `${label}: + and − stand whole and free beside the other map controls`,
    // A narrow short map leaves them out only for the card.
    (isShown || layout.hasCard) && inside && clashes.length === 0 && layout.hits.every(Boolean) &&
      (!isShown || (zoomIn.bottom <= zoomOut.top && (inColumn || beside))),
    JSON.stringify({ zoom: layout.zoom, location: layout.location, clashes, hits: layout.hits }),
  );
  return { label, zoom: layout.zoom, inColumn, beside };
}

// Once the map has found the device, the favorites on the map and the list of places of the forecast say how far
// each is from it and offer to sort them by that distance; by name, Brauneck comes before Zurich.
async function exerciseSortByDistanceFromDevice(client, origin, mapUrl, forecastAddress) {
  const timeout = config.browser.interactionTimeoutMillis;
  const zurich = { id: "place:47.3769:8.5417", name: "Zurich", latitude: 47.3769, longitude: 8.5417, isFavorite: true };
  const sortName = "Nearest to me";
  const rowTop = async (nodes, name) => {
    const row = nodes.find((node) => node.role === "button" && node.name.trim().startsWith(`${name}, `)) ??
      findAccessibleNode(nodes, name);
    return row === undefined ? null : (await nodeBounds(client, row.backendDOMNodeId)).y;
  };
  const sortsByDevice = async (label) => {
    const offered = await waitForAccessibility(
      client,
      (nodes) => findAccessibleControl(nodes, sortName) !== undefined,
      timeout,
      `${label}: ${sortName}`,
    );
    const before = [await rowTop(offered, MOCK_LOCATION.name), await rowTop(offered, zurich.name)];
    const isFromYou = offered.some((node) => node.name.includes("from you"));
    await clickAccessibleControl(client, sortName, timeout);
    const sorted = await waitForAccessibility(
      client,
      (nodes) => nodes.some((node) => node.name.trim().toLowerCase() === "by distance from you"),
      timeout,
      `${label}: sorted by distance`,
    );
    const after = [await rowTop(sorted, MOCK_LOCATION.name), await rowTop(sorted, zurich.name)];
    return { before, after, isFromYou };
  };

  // The location is allowed only once the list has been seen without it: a map that may use it finds the
  // device by itself, maybe before the list opens.
  await client.send("Browser.resetPermissions");
  await openWithFavorites(client, mapUrl, { width: 390, height: 844 }, [MOCK_FAVORITE, zurich]);
  await waitForExpression(
    client,
    `document.querySelector(".cloudbase-map-root .maplibregl-marker") !== null`,
    config.browser.mapMountTimeoutMillis,
    "pins before the device is found",
  );
  // Whether the favorites open at the start is a setting; a tap on the chip opens them either way. They open
  // by themselves a moment after the pins, and then cover the chip, so the tap waits for that moment to pass.
  const opensByItself = await waitForAccessibility(client, isPlacesListOpen, 5_000, "favorites at start")
    .then(() => true, () => false);
  if (!opensByItself) await clickAccessibleControl(client, "Favorites", timeout);
  const unlocated = await waitForAccessibility(
    client,
    (nodes) => isPlacesListOpen(nodes) && findAccessibleControl(nodes, zurich.name) !== undefined,
    timeout,
    "favorites before the device is found",
  );
  check(
    "the favorites offer no sort by distance before the device is found",
    findAccessibleControl(unlocated, sortName) === undefined,
  );
  // Above the sheet, which stands at the bottom of the window.
  const sheetTop = (await nodeBounds(client, unlocated.find(isPlacesHeading).backendDOMNodeId)).y;
  await clickPoint(client, { x: 195, y: Math.max(20, sheetTop / 2) });
  await waitForAccessibility(client, (nodes) => !isPlacesListOpen(nodes), timeout, "favorites closed");
  await client.send("Browser.grantPermissions", { origin, permissions: ["geolocation"] });
  await client.send("Emulation.setGeolocationOverride", { latitude: 47.37, longitude: 8.54, accuracy: 10 });
  await evaluate(client, `document.querySelector(".cloudbase-map-geolocate").click()`);
  await waitForExpression(client, `document.querySelector(".cloudbase-device-location") !== null`, timeout, "device");
  await clickAccessibleControl(client, "Favorites", timeout);
  const map = await sortsByDevice("map favorites");
  check(
    "the favorites of the map measure from the device and sort by that distance",
    map.isFromYou && map.before[0] < map.before[1] && map.after[1] < map.after[0],
    JSON.stringify(map),
  );

  // The forecast of the same page, where the map is no longer on screen, keeps where the device was.
  await evaluate(client, `location.hash = ${JSON.stringify(new URL(forecastAddress).hash)}`);
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast after the map");
  await clickControlWithMouse(client, `Places: ${MOCK_LOCATION.name}`, timeout);
  const forecast = await sortsByDevice("list of places");
  check(
    "the list of places of the forecast sorts by the distance from the device",
    forecast.after[1] < forecast.after[0],
    JSON.stringify(forecast),
  );
  await client.send("Emulation.clearGeolocationOverride");
  await client.send("Browser.resetPermissions");
}

// A favorite must open as itself: from the flag it shares with a launch site, and from its own pin
// although another favorite within reach comes first in the list.
async function exerciseFavoritesOnMap(client, appUrl, apiMocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  const directory = join(distDirectory, "data", "launch-sites");
  const [tile] = JSON.parse(readFileSync(join(directory, "manifest.json"), "utf8")).tiles;
  const [site] = JSON.parse(readFileSync(join(directory, tile.path), "utf8")).features;
  const [longitude, siteLatitude] = site.geometry.coordinates;
  const favorite = (name, metersNorth) => {
    const latitude = Number((siteLatitude + metersNorth / 111_195).toFixed(6));
    return { id: `place:${name}`, name, latitude, longitude, isFavorite: true };
  };
  const results = [];
  for (const { label, places } of [
    { label: "flag shared with a launch site", places: [favorite("My hill", 20)] },
    { label: "pin near an earlier favorite", places: [favorite("Farther hill", 1_150), favorite("My hill", 1_000)] },
  ]) {
    const target = places.at(-1);
    apiMocks.location = target;
    const query = new URLSearchParams({ lat: target.latitude, lon: target.longitude });
    await openWithFavorites(client, `${appUrl}#/map?${query}`, { width: 320, height: 568 }, places);
    const isShared = label.startsWith("flag");
    const pin = `[...document.querySelectorAll(".cloudbase-favorite-marker")].find((element) =>
      element.title === "My hill" && element.classList.contains("cloudbase-launch-marker") === ${isShared})`;
    await waitForExpression(client, `(${pin}) !== undefined`, config.browser.mapMountTimeoutMillis, label);
    await evaluate(client, `(${pin}).click()`);
    await waitForExpression(
      client,
      `document.querySelector(".cloudbase-map-selection-detail")?.style.display === ${JSON.stringify(isShared ? "block" : "none")}`,
      timeout,
      `${label}: selection`,
    );
    await delay(300);
    await evaluate(client, `document.querySelector(".cloudbase-map-confirm").click()`);
    await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, `${label}: forecast`);
    const name = await evaluate(client, `new URLSearchParams(location.hash.split("?")[1]).get("name")`);
    const hasStar = findAccessibleControl(await accessibilitySnapshot(client), "Edit favorite") !== undefined;
    check(`${label} opens the favorite`, name === "My hill" && hasStar, JSON.stringify({ name, hasStar }));
    results.push({ label, name, hasStar });
  }
  apiMocks.location = MOCK_LOCATION;
  return results;
}

// Without a GPU Chromium composites in software, and there an opaque map hid the 16 px below it.
async function exerciseSoftwareCompositing(appUrl) {
  const software = await launchChrome(["--use-gl=swiftshader"]);
  let client;
  try {
    client = await CdpClient.connect(await createPage(software.debuggerUrl, "about:blank"));
    const mocks = installDeterministicApiMocks(client);
    await Promise.all([
      client.send("Page.enable"),
      client.send("Runtime.enable"),
      client.send("DOM.enable"),
      client.send("Accessibility.enable"),
      client.send("Fetch.enable", { patterns: EXTERNAL_REQUESTS }),
    ]);
    const size = { width: 360, height: 740 };
    await client.send("Emulation.setDeviceMetricsOverride", { ...size, deviceScaleFactor: 1, mobile: true });
    await client.send("Page.navigate", { url: forecastUrl(appUrl, MOCK_LOCATION, "thermic") });
    await waitForForecastReady(
      client,
      config.browser.forecastReadyTimeoutMillis,
      "forecast without a GPU",
    );
    const { rendererName } = config.browser.forecastModes.find(({ routeValue }) => routeValue === "thermic");
    await openMapPanel(client, await chartBounds(client, rendererName));
    await delay(1_000);
    // The strip shows only while the whole page is captured, as on a real screen.
    const { pixels } = await readPixels(client, undefined);
    const mapBottom = await evaluate(
      client,
      `document.querySelector(".cloudbase-forecast-map").getBoundingClientRect().bottom`,
    );
    const colorAt = (y) => pixels[Math.round(y) * size.width + 3].join(",");
    const colors = { belowMap: colorAt(mapBottom + 6), besideDays: colorAt(mapBottom + 40) };
    check(
      "no strip between the map and the days",
      mapBottom + 40 < size.height && colors.belowMap === colors.besideDays && mocks.failures.length === 0,
      JSON.stringify({ mapBottom, ...colors, failures: mocks.failures }),
    );
    return colors;
  } finally {
    client?.close();
    await stopChrome(software.process);
    removeProfile(software.profileDirectory);
  }
}

// A phone in portrait has no navigation bars: the forecast leads to the map, and the map to the
// favorites and the settings. The other favorites are in reach from the star on every forecast.
// "Share all" in the favorites copies a link with the places after #, and the page of such a link asks before it adds them.
async function exerciseSharedFavorites(client, appUrl, apiMocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  const size = { width: 390, height: 844 };
  await openWithFavorites(client, `${appUrl}#/map`, size);
  await clickAccessibleControl(client, "Favorites", timeout);
  await clickAccessibleControl(client, "Share all", timeout);
  // Through the accessibility tree, as a screen reader clicks: the dialog must stay open.
  await evaluate(client, "globalThis.__cloudbaseCopiedText = null");
  await clickAccessibleControl(client, "Copy link", timeout);
  await waitForExpression(client, "globalThis.__cloudbaseCopiedText !== null", timeout, "favorites link clipboard write");
  const copiedLink = await evaluate(client, "globalThis.__cloudbaseCopiedText");
  const expectedLink = "https://cloudbasepredictor.github.io/CloudbasePredictor/favorites/" +
    `#1~${MOCK_FAVORITE.latitude},${MOCK_FAVORITE.longitude},Brauneck%2C+Bavaria%2C+Germany~n1`;
  check("Copy link writes the link of the favorites", copiedLink === expectedLink, copiedLink);
  await clickAccessibleControl(client, "Show QR code", timeout);
  const qrCode = await waitForAccessibility(
    client,
    (nodes) => findAccessibleControl(nodes, "Hide QR code") !== undefined &&
      findAccessibleNode(nodes, "Scan it with the camera of another phone.") !== undefined,
    timeout,
    "QR code of the favorites link",
  ).then(() => true, () => false);
  check("Show QR code shows the QR code of the link in the same window", qrCode);
  await clickControlWithMouse(client, "Close", timeout);

  // The saved favorite and three new places, opened through the page that the link names.
  // The last field counts the places, so the new ones go before it and the count becomes 4.
  const linked = [
    { name: "Pilatus Kulm", latitude: 46.9792, longitude: 8.2555 },
    { name: "Rigi Kulm", latitude: 47.0549, longitude: 8.4862 },
    { name: "Stanserhorn", latitude: 46.9313, longitude: 8.3473 },
  ];
  const fragment = copiedLink.split("#")[1].replace(/~n1$/, "") +
    linked.map(({ name, latitude, longitude }) => `~${latitude},${longitude},${name.replace(/ /g, "+")}`).join("") +
    `~n${linked.length + 1}`;
  await client.send("Page.navigate", { url: `${appUrl}favorites/#${fragment}` });
  await waitForAccessibleControl(
    client, "Add selected (3)", config.browser.forecastReadyTimeoutMillis, "shared favorites dialog",
  );
  const nodes = await accessibilitySnapshot(client);
  const asked = {
    newPlaces: linked.every(({ name }) => findPlaceControl(nodes, name) !== undefined),
    ticked: linked.map(({ name }) => accessibleToggleValue(findAccessibleControl(nodes, `Add ${name}`))),
    alreadySaved: findAccessibleNode(nodes, "Already saved") !== undefined &&
      findPlaceControl(nodes, MOCK_LOCATION.name) !== undefined,
    hash: await evaluate(client, "location.hash"),
  };
  check("a link of favorites lists its new places", asked.newPlaces, JSON.stringify(asked));
  check("every new place of a link is ticked at first", asked.ticked.every((value) => value === true), JSON.stringify(asked));
  check("a link of favorites lists the place that is saved already", asked.alreadySaved, JSON.stringify(asked));
  check("a link of favorites leaves the address", asked.hash === "#/map", asked.hash);

  // One place taken off, another one opened once: its forecast, nothing saved, and Back to the same list.
  await clickAccessibleControl(client, "Add Rigi Kulm", timeout);
  await waitForAccessibleControl(client, "Add selected (2)", timeout, "a place taken off the link");
  apiMocks.location = null;
  const stanserhorn = linked[2];
  await clickBackendNode(client, (await waitForPlaceControl(client, stanserhorn.name, timeout)).backendDOMNodeId);
  const forecastNodes = await waitForForecastReady(
    client, config.browser.forecastReadyTimeoutMillis, "forecast of a place of a link",
  );
  const openedOnce = {
    hash: await evaluate(client, "location.hash"),
    stored: await evaluate(client, `JSON.parse(localStorage.getItem(${JSON.stringify(FAVORITES_STORAGE_KEY)})).places.length`),
    listShown: findAccessibleControl(forecastNodes, "Add selected (2)") !== undefined,
    savable: findAccessibleControl(forecastNodes, "Save favorite") !== undefined,
  };
  check(
    "a place of a link opens its forecast",
    openedOnce.hash.startsWith("#/forecast") && openedOnce.hash.includes(`${stanserhorn.latitude}`) && !openedOnce.listShown,
    JSON.stringify(openedOnce),
  );
  check("a place of a link opened once is not saved", openedOnce.stored === 1 && openedOnce.savable, JSON.stringify(openedOnce));
  await evaluate(client, "history.back()");
  const backNodes = await waitForAccessibility(
    client,
    (snapshot) => findAccessibleControl(snapshot, "Add selected (2)") !== undefined,
    timeout,
    "shared favorites dialog after Back",
  ).catch(() => []);
  const back = {
    shown: findAccessibleControl(backNodes, "Add selected (2)") !== undefined,
    ticked: linked.map(({ name }) => accessibleToggleValue(findAccessibleControl(backNodes, `Add ${name}`))),
    hash: await evaluate(client, "location.hash"),
  };
  apiMocks.location = MOCK_LOCATION;
  check(
    "Back from the forecast brings the list back with its ticks",
    back.shown && JSON.stringify(back.ticked) === JSON.stringify([true, false, true]),
    JSON.stringify(back),
  );

  await clickAccessibleControl(client, "Add selected (2)", timeout);
  await waitForExpression(
    client,
    `JSON.parse(localStorage.getItem(${JSON.stringify(FAVORITES_STORAGE_KEY)})).places.length === 3`,
    timeout,
    "ticked shared favorites saved",
  );
  const names = await evaluate(
    client,
    `JSON.parse(localStorage.getItem(${JSON.stringify(FAVORITES_STORAGE_KEY)})).places.map((place) => place.name)`,
  );
  check(
    "Add selected adds the ticked places first, in the order of the link, and keeps the saved favorite",
    JSON.stringify(names) === JSON.stringify(["Pilatus Kulm", "Stanserhorn", MOCK_LOCATION.name]),
    JSON.stringify(names),
  );
  await reloadCurrentPage(client);
  await delay(1000);
  const askedAgain = findAccessibleControl(await accessibilitySnapshot(client), "Add selected") !== undefined;
  check("a reload does not ask about the link again", !askedAgain);

  // A messenger that cuts the link short: nothing of it is offered.
  await client.send("Page.navigate", { url: `${appUrl}favorites/#${fragment.slice(0, -12)}` });
  const incompleteText = "This link is incomplete, so nothing was added. Ask for the link again.";
  const cutShort = await waitForAccessibility(
    client,
    (cutNodes) => findAccessibleNode(cutNodes, incompleteText) !== undefined,
    config.browser.forecastReadyTimeoutMillis,
    "incomplete favorites link",
  ).then(async () => findAccessibleControl(await accessibilitySnapshot(client), "Add selected") === undefined, () => false);
  check("a link cut short says so and offers nothing to add", cutShort);
  await clickControlWithMouse(client, "Close", timeout);
  return { copiedLink, qrCode, asked, openedOnce, back, names, cutShort };
}

// The name of a place in the list of a link: a control that opens its forecast, named by the place and
// its coordinates.
function findPlaceControl(nodes, name) {
  return nodes.find((node) => node.role === "button" && node.name.trim().startsWith(name));
}

async function waitForPlaceControl(client, name, timeoutMillis) {
  const nodes = await waitForAccessibility(
    client,
    (snapshot) => findPlaceControl(snapshot, name) !== undefined,
    timeoutMillis,
    `${name} in the list of a link`,
  );
  return findPlaceControl(nodes, name);
}

async function exercisePhonePortrait(client, appUrl, apiMocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  const { rendererName } = config.browser.forecastModes.find(({ routeValue }) => routeValue === "thermic");
  const charts = {};
  for (const [size, minimumHeight] of [[{ width: 360, height: 740 }, 520], [{ width: 320, height: 568 }, 350]]) {
    const label = `${size.width}x${size.height}`;
    await openWithFavorites(client, forecastUrl(appUrl, MOCK_LOCATION, "thermic"), size);
    const nodes = await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, `${label} forecast`);
    await delay(500);
    const stars = ["Favorites", "Favorite locations", "Edit favorite"]
      .filter((name) => findAccessibleControl(nodes, name) !== undefined);
    check(`${label} forecast has one star`, stars.join() === "Edit favorite", stars.join(", "));
    const chart = await chartBounds(client, rendererName);
    check(`${label} chart gets the height`, chart.height >= minimumHeight, JSON.stringify(chart));
    // A phone has the place above the views, and there help stays in the place row.
    const names = [
      "Edit favorite", ...config.browser.forecastModes.map(({ controlName }) => controlName), "Refresh", "Open map",
      "Open forecast help", "Forecast model: ICON Seamless", "Today",
    ];
    const cut = await cutControls(client, names, size);
    check(`${label} controls are whole and on screen`, cut.length === 0, cut.join("; "));
    charts[label] = chart;
  }

  const size = { width: 320, height: 568 };
  await clickControlWithMouse(client, "Open map", timeout);
  await waitForAccessibleControl(client, "Favorites", timeout, "Favorites chip on the map");
  const cutOnMap = await cutControls(
    client,
    ["Favorites", "Map layer", "Settings", "Near me", "Add a location manually", "Show forecast"],
    size,
  );
  check("320x568 map controls are whole and on screen", cutOnMap.length === 0, cutOnMap.join("; "));
  await clickControlWithMouse(client, "Settings", timeout);
  await waitForAccessibleControl(client, "Language option: Deutsch", timeout, "settings from the map");
  await clickAccessibleControl(client, "About", timeout);
  await waitForAccessibleControl(client, "Source code on GitHub", timeout, "About from the settings");
  await clickControlWithMouse(client, "Back", timeout);
  await waitForAccessibleControl(client, "Language option: Deutsch", timeout, "settings after About");
  await clickControlWithMouse(client, "Back", timeout);
  await clickControlWithMouse(client, "Show forecast", timeout);
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast after the settings");
  check("map, settings and About are in reach without navigation bars", true);

  await openWithFavorites(client, `${appUrl}#/forecast`, size);
  await waitForAccessibleControl(client, "Open map", timeout, "forecast without a place");
  await clickControlWithMouse(client, "Favorite locations", timeout);
  await waitForAccessibleControl(client, MOCK_LOCATION.name, timeout, "favorites without a place");
  check("favorites are in reach without a place", true);

  // A place that is not in the cache, first without an answer, then with a failed one.
  // The place name opens the list of places: the favorite stands there beside the place on screen.
  const checkFavorites = async (label) => {
    await clickControlWithMouse(client, "Places:", timeout);
    // The row of the favorite in the list is a button: its name, or one of its days.
    const isFavorite = (node) => INTERACTIVE_ROLES.has(node.role) && node.name.trim().startsWith(MOCK_LOCATION.name);
    const isInReach = await waitForAccessibility(
      client,
      (nodes) => nodes.some(isFavorite),
      timeout,
      label,
    ).then(() => true, () => false);
    const names = isInReach ? "" : (await accessibilitySnapshot(client)).map((node) => node.name.trim())
      .filter((name) => name.length > 0).join(" | ").slice(0, 600);
    check(`favorites are in reach ${label}`, isInReach, names);
    await pressKey(client, "Escape", 27);
  };
  apiMocks.location = { ...MOCK_LOCATION, latitude: 46.1234 };
  let answer;
  apiMocks.forecastGate = new Promise((resolve) => { answer = resolve; });
  await openWithFavorites(client, forecastUrl(appUrl, apiMocks.location, "thermic"), size);
  await checkFavorites("while the forecast loads");
  apiMocks.offline = true;
  answer();
  apiMocks.forecastGate = undefined;
  await waitForAccessibleControl(client, "Retry", config.browser.forecastReadyTimeoutMillis, "failed forecast");
  await checkFavorites("after a failed forecast");
  apiMocks.offline = false;
  apiMocks.location = MOCK_LOCATION;
  return charts;
}

// A name too long for its room shrinks before it is cut: on a phone and beside the map of a wide window
// the whole name of the mock place is drawn, so it ends in the last letter, not in an ellipsis. After the
// name stands the ▾ that tells that it opens the list of places.
async function exercisePlaceName(client, appUrl) {
  const results = {};
  for (const size of [{ width: 390, height: 844 }, { width: 1440, height: 900 }]) {
    const label = `${size.width}x${size.height}`;
    await openWithFavorites(client, forecastUrl(appUrl, MOCK_LOCATION, "thermic"), size);
    const nodes = await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, `${label} forecast`);
    await delay(500);
    const button = nodes.find((node) => node.role === "button" && node.name.trim() === `Places: ${MOCK_LOCATION.name}`);
    const bounds = button && await requiredBounds(client, button.name.trim(), findAccessibleNode, "border");
    const ending = bounds && await textEnding(client, bounds, { endsInHint: true });
    check(`${label} shows the whole place name`, ending?.isWhole === true, JSON.stringify({ bounds, ending }));
    check(`${label} shows the ▾ after the place name`, ending?.hasHint === true, JSON.stringify(ending));
    results[label] = ending;
  }
  return results;
}

/**
 * How the dark text inside [clip] ends: an ellipsis ends in three dots on the baseline, far lower than
 * the text, while every letter of a name is at least as high as an "e". With [endsInHint] the last mark
 * is the ▾ after the text, a point down, and the text ends before it.
 */
async function textEnding(client, clip, { endsInHint = false } = {}) {
  const { width, pixels } = await readPixels(client, clip);
  const inkRowsOfColumn = Array.from({ length: width }, () => []);
  pixels.forEach((pixel, index) => {
    if (Math.max(...pixel) < 110) inkRowsOfColumn[index % width].push(Math.floor(index / width));
  });
  const marks = [];
  inkRowsOfColumn.forEach((rows, column) => {
    if (rows.length === 0) return;
    const last = marks[marks.length - 1];
    if (last !== undefined && last.end === column - 1) {
      last.end = column;
      last.rows.push(...rows);
    } else {
      marks.push({ start: column, end: column, rows: [...rows] });
    }
  });
  const span = (rows) => Math.max(...rows) - Math.min(...rows) + 1;
  // A ▾ is widest at its top and comes to a point: its top row is far wider than its bottom row.
  const rowWidth = ({ start, end }, row) => inkRowsOfColumn.slice(start, end + 1).filter((rows) => rows.includes(row)).length;
  const hint = marks[marks.length - 1];
  const hasHint = endsInHint && hint !== undefined && hint.end - hint.start + 1 >= span(hint.rows) &&
    rowWidth(hint, Math.min(...hint.rows)) >= 2 * rowWidth(hint, Math.max(...hint.rows));
  if (hasHint) marks.pop();
  if (marks.length === 0) return { isWhole: false, marks: 0, hasHint };
  const textHeight = span(marks.flatMap(({ rows }) => rows));
  const lastHeight = span(marks[marks.length - 1].rows);
  return { isWhole: lastHeight >= textHeight * 0.4, marks: marks.length, textHeight, lastHeight, hasHint };
}

// An empty place on the map of a phone: the pin moves from the middle of the map to the point that was
// clicked, the card names the coordinates, and "Show forecast" asks for exactly those.
async function exerciseMapTap(client, appUrl, apiMocks) {
  const size = { width: 360, height: 740 };
  const query = new URLSearchParams({ lat: MOCK_LOCATION.latitude, lon: MOCK_LOCATION.longitude, name: MOCK_LOCATION.name });
  await openWithFavorites(client, `${appUrl}#/map?${query}`, size);
  // The card names the chosen place, and the pin with that title is not a favorite.
  const readMap = () => evaluate(client, `(() => {
    const center = (element) => {
      const { x, y, width, height } = element.getBoundingClientRect();
      return { x: x + width / 2, y: y + height / 2 };
    };
    const canvas = document.querySelector(".cloudbase-map-canvas canvas");
    const card = document.querySelector(".cloudbase-map-selection-card");
    const name = document.querySelector(".cloudbase-map-selection-label")?.textContent;
    const pin = [...document.querySelectorAll(".maplibregl-marker:not(.cloudbase-favorite-marker)")]
      .find((element) => element.title === name);
    if (!canvas || !pin || card?.style.display !== "flex") return null;
    return { name, map: center(canvas), pin: center(pin) };
  })()`);
  await waitForExpression(
    client,
    `document.querySelector(".cloudbase-map-canvas canvas") !== null &&
      document.querySelector(".cloudbase-map-root .cloudbase-map-status")?.innerText === ""`,
    config.browser.mapMountTimeoutMillis,
    "loaded map before the click",
  );
  const before = await readMap();
  check("map starts with the place of its link", before?.name === MOCK_LOCATION.name, JSON.stringify(before));
  const move = { x: -90, y: -110 };
  const target = { x: before.map.x + move.x, y: before.map.y + move.y };
  const isEmpty = await evaluate(client, `document.elementFromPoint(${target.x}, ${target.y})?.tagName === "CANVAS"`);
  check("the clicked place on the map is empty", isEmpty, JSON.stringify(target));

  await clickPoint(client, target);
  let after = null;
  await checkEventually(
    "a click on an empty place moves the pin there",
    async () => (after = await readMap()),
    (state) => state !== null && /^-?[\d.]+, -?[\d.]+$/u.test(state.name) &&
      Math.abs(state.pin.x - before.pin.x - move.x) <= 2 && Math.abs(state.pin.y - before.pin.y - move.y) <= 2,
  );
  // The card rounds the coordinates to four decimals, about 10 m; the forecast is for the clicked point.
  const [latitude, longitude] = (after?.name ?? "").split(", ").map(Number);
  const isNamed = (request) => Math.abs(Number(request.latitude) - latitude) <= 0.00005 &&
    Math.abs(Number(request.longitude) - longitude) <= 0.00005;
  // The exact point is not known from the card, so the request is checked against the card below.
  apiMocks.location = null;
  const earlierRequests = apiMocks.forecastRequestParams.length;
  await clickControlWithMouse(client, "Show forecast", config.browser.interactionTimeoutMillis);
  await checkEventually(
    "Show forecast requests the clicked coordinates that the card names",
    () => apiMocks.forecastRequestParams.slice(earlierRequests),
    (requests) => requests.length === 1 && isNamed(requests[0]) && /^-?\d+\.\d{4}, -?\d+\.\d{4}$/u.test(after?.name ?? ""),
  );
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast of the clicked place");
  apiMocks.location = MOCK_LOCATION;
  return { before, after };
}

// A forecast of 14 days is wider than most screens: the selected day must be in sight, every day
// must be known to a screen reader, and an ordinary wheel must reach the last one.
async function exerciseDayRow(client, appUrl, apiMocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  const { rendererName } = config.browser.forecastModes.find(({ routeValue }) => routeValue === "thermic");
  const findDays = (nodes) =>
    nodes.filter(({ role, name }) => role === "button" && DAY_CHIP.test(name));
  const link = (day) =>
    forecastUrl(appUrl, MOCK_LOCATION, "thermic").replace("icon_seamless", apiMocks.model).replace("day=0", `day=${day}`);
  const openDay = async (day, size) => {
    await openWithFavorites(client, link(day), size);
    await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, `day ${day}`);
    // The Thermic chart of a new place changes once when its terrain heights come after the forecast.
    await waitForExpression(
      client, `localStorage.getItem(${JSON.stringify(TERRAIN_STORAGE_KEY)}) !== null`, timeout, "terrain heights",
    );
    await delay(1_000);
    return accessibilitySnapshot(client);
  };
  // The bounds are cut at the edges, so a chip that is cut ends exactly there.
  const isWhole = ({ x, width }, screenWidth) => width > 0 && x > 0 && x + width < screenWidth;
  apiMocks.model = "gfs_seamless";
  apiMocks.forecastDays = 14;
  apiMocks.warmDay = 3;

  const lateNodes = await openDay(9, { width: 360, height: 740 });
  const lateDays = findDays(lateNodes);
  check("every day is in the accessibility tree", lateDays.length === 14, `${lateDays.length} days`);
  const late = await nodeBounds(client, lateDays[9].backendDOMNodeId, "border");
  check("360x740 link to a late day shows its chip", isWhole(late, 360), JSON.stringify(late));
  const [, lateDate] = lateDays[9].name.match(/(\d+ \w+)$/u);
  const chartName = findChart(lateNodes, rendererName)?.name;
  check("the chart tells a screen reader the shown day", chartName?.startsWith(`${lateDate} in `), chartName);

  const size = { width: 1024, height: 768 };
  const todayBefore = apiMocks.today;
  const dayNodes = await openDay(0, size);
  const days = findDays(dayNodes);
  const firstDay = firstShownDay(dayNodes, apiMocks.today);
  check("the days start today", firstDay >= todayBefore, `${days[0]?.name} on ${apiMocks.today}`);
  const first = await nodeBounds(client, days[0].backendDOMNodeId, "border");

  // The chart itself must be that of the chosen day, not only its name: day 3 is warmer than day 4.
  const readChart = () => captureChart(client, rendererName);
  const chooseDay = async (index) => {
    const { x, y, width, height } = await requiredBounds(client, days[index].name.trim(), findAccessibleNode, "border");
    await clickPoint(client, { x: x + width / 2, y: y + height / 2 });
    const [, date] = days[index].name.match(/(\d+ \w+)$/u);
    await checkEventually(
      `the chart names day ${index} after a click on it`,
      async () => findChart(await accessibilitySnapshot(client), rendererName)?.name,
      (name) => name?.startsWith(`${date} in `),
    );
    await waitForBrowserPaint(client);
  };
  await chooseDay(4);
  const ordinaryDay = await readChart();
  await chooseDay(3);
  await checkEventually("a click on a warmer day draws another chart", readChart, (chart) => chart !== ordinaryDay);
  await chooseDay(4);
  await checkEventually("a click on the ordinary day draws its chart again", readChart, (chart) => chart === ordinaryDay);

  // With mobile emulation Chromium does not always pass the wheel on to the page.
  await resizeWindow(client, { ...size, mobile: false });
  // The days end where the forecast ends: at the border before the map.
  const paneEnd = (await mapBounds(client)).x - PANE_BORDER_WIDTH;
  const overDays = { x: paneEnd / 2, y: first.y + first.height / 2 };
  await client.send("Input.dispatchMouseEvent", { type: "mouseMoved", ...overDays });
  let last;
  let notches = 0;
  for (; notches < 20 && !(last && isWhole(last, paneEnd)); notches++) {
    await client.send("Input.dispatchMouseEvent", { type: "mouseWheel", ...overDays, deltaX: 0, deltaY: 100 });
    await delay(300);
    last = await requiredBounds(client, "last day", (nodes) => findDays(nodes).at(-1), "border");
  }
  check("1024x768 wheel over the days reaches the last one", isWhole(last, paneEnd), JSON.stringify({ ...last, notches }));
  await clickPoint(client, { x: last.x + last.width / 2, y: last.y + last.height / 2 });
  await waitForExpression(client, `location.hash.includes("date=${dateAfter(firstDay, 13)}")`, timeout, "last day selected with the mouse");
  const [, lastDate] = findDays(await accessibilitySnapshot(client)).at(-1).name.match(/(\d+ \w+)$/u);
  await checkEventually(
    "the chart names the last day after a click on it",
    async () => findChart(await accessibilitySnapshot(client), rendererName)?.name,
    (name) => name?.startsWith(`${lastDate} in `),
  );

  apiMocks.model = "icon_seamless";
  apiMocks.forecastDays = 7;
  apiMocks.warmDay = undefined;
  return { late, last, chartName, lastDate };
}

// Foehn near the Alps: the strip above the time axis on a day with a level, Thermic and Wind alike, the sheet
// behind it, the marks of the days, no strip on a day without foehn, and nothing at all at a place outside the
// region, which asks for no pressure either. The answer is the invented series of forecast-fixture.mjs.
async function exerciseFoehn(client, appUrl, apiMocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  const { stripNamePrefix, sheetChartNamePrefix, dayMarkNames, outsideLocation } = config.browser.foehn;
  // North of the ridge winter (November to February in Central Europe) shows "possible" at most.
  const zurichMonth = Number(new Intl.DateTimeFormat("en", { timeZone: "Europe/Zurich", month: "numeric" }).format(new Date()));
  const season = [11, 12, 1, 2].includes(zurichMonth) ? config.browser.foehn.winter : config.browser.foehn.summer;
  const { sheetTitle, expectedDayMarks, topLevelWord } = season;
  const size = { width: 390, height: 844 };
  const stripOf = (nodes) =>
    nodes.find(({ role, name }) => INTERACTIVE_ROLES.has(role) && name.trim().startsWith(stripNamePrefix));
  const marksOf = (nodes) => nodes.map(({ name }) => name.trim()).filter((name) => dayMarkNames.includes(name));
  const open = async (location, view, day) => {
    await openWithFavorites(client, forecastUrl(appUrl, location, view).replace("day=0", `day=${day}`), size);
    await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, `foehn ${view} day ${day}`);
  };

  // The recorded forecast has one day; the marks need the next days too. A saved forecast of one day
  // would be shown instead, so the forecasts saved before are dropped, here and again at the end.
  const clearSavedForecasts = async () => {
    await client.send("Page.navigate", { url: "about:blank" });
    await waitForExpression(client, `location.href === "about:blank"`, timeout, "leave app");
    const { origin } = new URL(appUrl);
    await client.send("Storage.clearDataForOrigin", { origin, storageTypes: "indexeddb" });
    // A page of the origin, whose storage the next opening prepares.
    await client.send("Page.navigate", { url: `${appUrl}build-info.json` });
    await waitForExpression(client, `location.origin === ${JSON.stringify(origin)}`, timeout, "origin");
  };
  await clearSavedForecasts();
  apiMocks.repeatsDay = true;
  for (const view of ["thermic", "wind"]) {
    await open(MOCK_LOCATION, view, 0);
    await checkEventually(
      `${view}: the day of the strongest foehn has the strip above the time axis`,
      async () => stripOf(await accessibilitySnapshot(client))?.name,
      (name) => name?.includes(topLevelWord) === true,
    );
  }
  await checkEventually(
    "the days near the Alps carry their foehn marks",
    async () => marksOf(await accessibilitySnapshot(client)),
    (marks) => JSON.stringify(marks) === JSON.stringify(expectedDayMarks),
  );
  check(
    "the foehn pressure is asked for with the fixed points of a sector",
    apiMocks.foehnRequests.length >= 1,
    JSON.stringify(apiMocks.foehnRequests.at(-1)),
  );

  check("the foehn sheet is closed at first", findAccessibleNode(await accessibilitySnapshot(client), sheetTitle) === undefined);
  await clickControlWithMouse(client, stripNamePrefix.trim(), timeout);
  await checkEventually(
    "a click on the strip opens the foehn sheet with its pressure curve",
    async () => {
      const nodes = await accessibilitySnapshot(client);
      return findAccessibleNode(nodes, sheetTitle) !== undefined &&
        nodes.some(({ name }) => name.trim().startsWith(sheetChartNamePrefix));
    },
    (open) => open,
  );
  await pressKey(client, "Escape", 27);
  await checkEventually(
    "Escape closes the foehn sheet",
    async () => findAccessibleNode(await accessibilitySnapshot(client), sheetTitle) === undefined,
    (closed) => closed,
  );

  // Day 2 has no foehn: no strip, while the marks show that the foehn is known.
  await open(MOCK_LOCATION, "thermic", 2);
  await checkEventually(
    "a day without foehn knows the foehn of the other days",
    async () => marksOf(await accessibilitySnapshot(client)),
    (marks) => marks.length === expectedDayMarks.length,
  );
  check("a day without foehn has no strip", stripOf(await accessibilitySnapshot(client)) === undefined);

  const hiddenTab = await exerciseFoehnInHiddenTab(client, apiMocks, () => open(MOCK_LOCATION, "thermic", 0));

  // Munich lies too far from the main ridge.
  const requestsBefore = apiMocks.foehnRequests.length;
  apiMocks.location = outsideLocation;
  await open(outsideLocation, "thermic", 0);
  // Read again until the strip and the marks stay the same, so that a late foehn state would still be seen.
  await settledReading(client, async () => {
    const nodes = await accessibilitySnapshot(client);
    return [stripOf(nodes)?.name ?? null, marksOf(nodes)];
  });
  const outside = await accessibilitySnapshot(client);
  check("a place outside the region has no foehn strip", stripOf(outside) === undefined);
  check("a place outside the region has no foehn marks", marksOf(outside).length === 0, JSON.stringify(marksOf(outside)));
  check(
    "a place outside the region asks for no foehn pressure",
    apiMocks.foehnRequests.length === requestsBefore,
    `${apiMocks.foehnRequests.length - requestsBefore} requests`,
  );
  apiMocks.location = MOCK_LOCATION;
  apiMocks.repeatsDay = false;
  await clearSavedForecasts();
  return { foehnRequests: apiMocks.foehnRequests.length, hiddenTab };
}

// The foehn is asked for again when the next model run is due, three hours later, but not in a hidden tab, which
// catches up when it is shown. The page runs with a clock that the check moves and with hours of waiting cut to a
// second, the step in which the app waits for a wall-clock time; an answer that is not due yet is not asked for again,
// however often the page looks. The clock starts half an hour after a model run: from the wall clock, a run due within
// the last step would be waited for in real time.
async function exerciseFoehnInHiddenTab(client, apiMocks, open) {
  const startOffsetMillis = foehnGateClockOffsetMillis(Date.now());
  const page = await client.send("Page.addScriptToEvaluateOnNewDocument", {
    source: `{
      const now = Date.now.bind(Date);
      const wait = window.setTimeout.bind(window);
      window.gateClockOffsetMillis = ${startOffsetMillis};
      Date.now = () => now() + window.gateClockOffsetMillis;
      window.setTimeout = (task, millis, ...rest) => wait(task, millis >= ${GATE_CUT_WAIT_MILLIS} ? 1_000 : millis, ...rest);
      let visibility = "visible";
      Object.defineProperty(document, "visibilityState", { get: () => visibility });
      window.gateSetVisibility = (value) => {
        visibility = value;
        document.dispatchEvent(new Event("visibilitychange", { bubbles: true }));
      };
    }`,
  });
  const requestsAfter = async (expression, isEnough) => {
    const before = apiMocks.foehnRequests.length;
    await evaluate(client, expression);
    const deadline = Date.now() + (isEnough ? config.browser.interactionTimeoutMillis : 5_000);
    while (Date.now() < deadline && !(isEnough && apiMocks.foehnRequests.length > before)) await delay(100);
    // The answer is saved with the time it came at, so the clock must not move before that.
    await delay(1_000);
    return apiMocks.foehnRequests.length - before;
  };
  // The answers are dated by the page clock: started after 21 UTC, it is already the next day in the Alps.
  const moveClock = (hours) => {
    const offsetMillis = startOffsetMillis + hours * 3_600_000;
    setGateMockClock(apiMocks, offsetMillis);
    return `void (window.gateClockOffsetMillis = ${offsetMillis})`;
  };
  setGateMockClock(apiMocks, startOffsetMillis);
  await open();
  const requests = {
    notDue: await requestsAfter("void 0", false),
    shown: await requestsAfter(moveClock(4), true),
    hidden: await requestsAfter(`window.gateSetVisibility("hidden"); ${moveClock(8)}`, false),
    shownAgain: await requestsAfter(`window.gateSetVisibility("visible")`, true),
  };
  await client.send("Page.removeScriptToEvaluateOnNewDocument", { identifier: page.identifier });
  setGateMockClock(apiMocks, 0);
  check(
    "the foehn is asked for when the next model run is due, but not in a hidden tab",
    JSON.stringify(requests) === JSON.stringify({ notDue: 0, shown: 1, hidden: 0, shownAgain: 1 }),
    JSON.stringify(requests),
  );
  return requests;
}

// Choosing a model in the sheet must request the forecast of that model and show it. The answer for
// the chosen model has a daily high of its own, which the chart tells a screen reader. No other check
// may load that model, or its saved forecast is shown without a request.
async function exerciseModelChoice(client, appUrl, apiMocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  const { rendererName } = config.browser.forecastModes.find(({ routeValue }) => routeValue === "thermic");
  const showsChosen = (nodes) =>
    findAccessibleControl(nodes, "Forecast model: ECMWF IFS") !== undefined &&
    findChart(nodes, rendererName)?.name.includes("High 44.4°C") === true;
  apiMocks.dailyHighs = { ecmwf_ifs025: 44.4 };

  await openWithFavorites(client, forecastUrl(appUrl, MOCK_LOCATION, "thermic"), { width: 360, height: 740 });
  const before = await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast before the choice");
  const chartBefore = findChart(before, rendererName)?.name;
  check("the first model shows its own forecast", chartBefore !== undefined && !showsChosen(before), chartBefore);

  await clickControlWithMouse(client, "Forecast model: ICON Seamless", timeout);
  await waitForStillControl(client, "Forecast model option: ECMWF IFS not selected", timeout);
  const requestsBefore = apiMocks.forecastRequestParams.length;
  apiMocks.model = "ecmwf_ifs025";
  apiMocks.forecastDays = 10;
  await clickControlWithMouse(client, "Forecast model option: ECMWF IFS not selected", timeout);
  const after = await waitForAccessibility(client, showsChosen, timeout, "forecast of the chosen model");
  const requested = apiMocks.forecastRequestParams.slice(requestsBefore).map(({ model }) => model);
  check("choosing a model requests its forecast", requested.join() === "ecmwf_ifs025", requested.join());
  const chartAfter = findChart(after, rendererName).name;
  check("choosing a model shows its forecast", showsChosen(after), chartAfter);
  await waitForExpression(client, `location.hash.includes("model=ecmwf_ifs025")`, timeout, "address of the chosen model");

  await reloadCurrentPage(client);
  await checkEventually(
    "the chosen model survives a reload",
    async () => ({ shown: showsChosen(await accessibilitySnapshot(client)), hash: await evaluate(client, "location.hash") }),
    ({ shown, hash }) => shown && hash.includes("model=ecmwf_ifs025"),
  );

  apiMocks.model = "icon_seamless";
  apiMocks.forecastDays = 7;
  apiMocks.dailyHighs = {};
  return { requested, chartBefore, chartAfter };
}

// Places in one cell of the terrain grid share the request for its file, a place asks once and not again after a
// reload, and flat land takes no request.
async function exerciseTerrainRequests(client, appUrl, apiMocks) {
  const at = (latitude) => forecastUrl(appUrl, { ...MOCK_LOCATION, latitude }, "thermic");
  // The index of the grid has a file for the cell 46/11 and calls 48/11 flat.
  const [first, second, flat] = [46.11, 46.22, 48.22];
  const requestsFor = (cell) => apiMocks.terrainRequests.filter((asked) => asked === cell).length;
  const { forecastReadyTimeoutMillis: timeout } = config.browser;
  const waitForHeights = (latitude) => waitForExpression(
    client,
    `(localStorage.getItem(${JSON.stringify(TERRAIN_STORAGE_KEY)}) ?? "").includes(${JSON.stringify(`place:${latitude}`)})`,
    timeout,
    `terrain heights at ${latitude}`,
  );
  const goTo = (latitude) =>
    evaluate(client, `location.hash = ${JSON.stringify(new URL(at(latitude)).hash)}`);
  apiMocks.location = null;
  // Other checks open places in these cells too.
  apiMocks.terrainRequests.length = 0;

  await openWithFavorites(client, at(first), { width: 360, height: 740 });
  await waitForForecastReady(client, timeout, "place with new terrain heights");
  await waitForHeights(first);
  await goTo(second);
  await waitForHeights(second);
  check("two places in one cell share its terrain file", requestsFor("46/11") === 1, `${requestsFor("46/11")} requests`);

  await client.send("Page.reload");
  await waitForForecastReady(client, timeout, "place with saved terrain heights");
  await delay(1_000);
  check("a place asks for its terrain once", requestsFor("46/11") === 1, `${requestsFor("46/11")} requests`);

  await goTo(flat);
  await checkEventually(
    "the place on flat land loads its forecast",
    () => apiMocks.forecastRequestParams.some(({ latitude }) => Number(latitude) === flat),
    Boolean,
  );
  await waitForForecastReady(client, timeout, "place on flat land");
  await delay(1_000);
  check("flat land takes no terrain request", requestsFor("48/11") === 0, `${requestsFor("48/11")} requests`);
  apiMocks.location = MOCK_LOCATION;
  return { mountains: requestsFor("46/11"), flat: requestsFor("48/11") };
}

// The slider of Stüve and a link with an hour must both draw the diagram of that hour. The slider
// itself is missing in the accessibility tree; the text below it tells the hour.
async function exerciseStuveHour(client, appUrl, mocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  const { rendererName } = config.browser.forecastModes.find(({ routeValue }) => routeValue === "stuve");
  const size = { width: 360, height: 740 };
  const open = async (hour) => {
    const link = forecastUrl(appUrl, MOCK_LOCATION, "stuve").replace("hour=12", `hour=${hour}`);
    await openWithFavorites(client, link, size);
    return waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, `Stüve at ${hour}`);
  };
  const readHour = async () => (await accessibilitySnapshot(client)).find(({ name }) => /^\d\d:00$/u.test(name))?.name;
  const readChart = () => captureChart(client, rendererName);

  await open(12);
  await checkEventually("Stüve opens at the hour of its link", readHour, (hour) => hour === "12:00");
  await waitForBrowserPaint(client);
  const noon = await readChart();
  const moves = async (hour, timeoutMillis) => {
    await pressKey(client, "ArrowRight", 39);
    return waitForExpression(client, `location.hash.includes("hour=${hour}")`, timeoutMillis, `hour ${hour}`)
      .then(() => true, () => false);
  };
  // The slider is near the end of the page: step back to it until an arrow key moves the hour. On a slow
  // machine the address may follow only after the next step, which has left the slider. Its next hours
  // then never come, and the search starts again in a fresh page and waits longer at every step.
  const moveToAfternoon = async (stepMillis) => {
    let isMoving = false;
    for (let step = 0; step < 10 && !isMoving; step++) {
      await pressKey(client, "Tab", 9, SHIFT_KEY);
      isMoving = await moves(13, stepMillis);
    }
    for (const hour of [14, 15]) {
      if (!isMoving) return false;
      // The next key counts from the hour on the screen.
      await waitForAccessibility(client, (nodes) => findAccessibleNode(nodes, `${hour - 1}:00`), timeout, `${hour - 1}:00`);
      await waitForBrowserPaint(client);
      isMoving = await moves(hour, timeout);
    }
    return isMoving;
  };
  if (!await moveToAfternoon(500)) {
    await open(12);
    await waitForBrowserPaint(client);
    await moveToAfternoon(3_000);
  }
  await checkEventually("an arrow key moves the hour of Stüve", readHour, (hour) => hour === "15:00");
  await checkEventually("the Stüve diagram follows the slider", readChart, (chart) => chart !== noon);
  await waitForBrowserPaint(client);
  const afternoon = await readChart();

  // The hour is remembered for its place: fresh pages, with the storage that the slider left.
  const other = { latitude: 46.9792, longitude: 8.2555 };
  for (const [what, location, query, expected] of [
    ["the place opens again at the hour of the slider", MOCK_LOCATION, "", "15:00"],
    ["another place opens at noon", other, "", "12:00"],
    ["the hour of a link wins over the remembered one", MOCK_LOCATION, "&hour=12", "12:00"],
    ["a link leaves the remembered hour as it was", MOCK_LOCATION, "", "15:00"],
  ]) {
    await client.send("Page.navigate", { url: "about:blank" });
    await waitForExpression(client, `location.href === "about:blank"`, timeout, "leave app");
    mocks.location = location;
    await client.send("Page.navigate", { url: forecastUrl(appUrl, location, "stuve").replace("&hour=12", query) });
    await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, `Stüve: ${what}`);
    await checkEventually(what, readHour, (hour) => hour === expected);
  }

  await open(15);
  await checkEventually("a link with an hour opens Stüve at that hour", readHour, (hour) => hour === "15:00");
  await checkEventually(
    "a link with an hour draws the diagram of that hour", readChart, (chart) => chart === afternoon && chart !== noon,
  );
}

// Units and theme chosen in the settings must reach the forecast. Its axis is drawn, not text, so the
// pixels of the axis tell the unit.
async function exerciseSettingsOnForecast(client, appUrl) {
  const { rendererName } = config.browser.forecastModes.find(({ routeValue }) => routeValue === "thermic");
  const timeout = config.browser.interactionTimeoutMillis;
  const ready = () => waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast after the settings");
  const choose = async (option) => {
    await evaluate(client, `location.hash = "#/settings"`);
    await clickAccessibleControl(client, option, timeout);
    await waitForAccessibleControl(client, `${option} selected`, timeout);
    await evaluate(client, "history.back()");
    await ready();
  };
  const readAxis = () => captureChart(client, rendererName, 40);
  // The background in the header, in a corner of the chart and in the sheet with the days.
  const readBackground = async () => {
    const chart = await chartBounds(client, rendererName);
    const places = {
      header: { x: 2, y: 4 },
      controls: { x: 2, y: chart.y - 8 },
      chart: { x: chart.x, y: chart.y + chart.height - 4 },
      days: { x: 2, y: 734 },
    };
    const brightness = {};
    for (const [name, place] of Object.entries(places)) {
      const { pixels } = await readPixels(client, { ...place, width: 4, height: 4 });
      const values = pixels.map((pixel) => Math.max(...pixel));
      brightness[name] = [Math.min(...values), Math.max(...values)];
    }
    return brightness;
  };
  const isLight = (brightness) => Object.values(brightness).flat().every((value) => value > 200);
  const isDark = (brightness) => Object.values(brightness).flat().every((value) => value < 100);

  await openWithFavorites(client, forecastUrl(appUrl, MOCK_LOCATION, "thermic"), { width: 360, height: 740 });
  await ready();
  await waitForBrowserPaint(client);
  const metric = await readAxis();
  await choose("Display units option: Imperial");
  await checkEventually("imperial units change the altitude axis", readAxis, (axis) => axis !== metric);
  await choose("Display units option: Metric · km/h");
  await checkEventually("metric units bring the first axis back", readAxis, (axis) => axis === metric);

  await checkEventually("the forecast is light at first", readBackground, isLight);
  await choose("Theme option: Dark");
  await checkEventually("the dark theme darkens the forecast", readBackground, isDark);
  await reloadCurrentPage(client);
  await ready();
  await checkEventually("the forecast is dark after a reload", readBackground, isDark);
}

// The links of About open their pages in a new tab; the chat depends on the language.
async function exerciseAboutLinks(client, appUrl) {
  const timeout = config.browser.interactionTimeoutMillis;
  const size = { width: 360, height: 740 };
  const results = [];
  const expectLink = async (name, url) => {
    await recordOpenedLinks(client);
    await clickControlWithMouse(client, name, timeout);
    await waitForExpression(client, "globalThis.__cloudbaseOpened.length > 0", timeout, `${name} link`);
    const opened = JSON.stringify(await evaluate(client, "globalThis.__cloudbaseOpened"));
    check(`${name} opens its page in a new tab`, opened === JSON.stringify([[url, "_blank"]]), opened);
    results.push({ name, opened });
  };

  await openWithFavorites(client, `${appUrl}#/about`, size);
  await expectLink("Project website", "https://cloudbasepredictor.github.io/landing/?lang=en");
  await expectLink("Source code on GitHub", "https://github.com/CloudbasePredictor/CloudbasePredictor");
  await expectLink("Privacy policy", "https://cloudbasepredictor.github.io/CloudbasePredictor/privacy/");
  const privacy = await fetch(`${appUrl}privacy/`);
  check("the linked privacy policy is part of the site",
    privacy.ok && (await privacy.text()).includes("<h1>Privacy policy</h1>"), String(privacy.status));
  await expectLink("Feedback and discussion", "https://t.me/cloudbasepredictor_en");

  await openWithFavorites(client, `${appUrl}#/settings`, size);
  await clickAccessibleControl(client, "Language option: Русский", timeout);
  await clickAccessibleControl(client, "О программе", timeout);
  await expectLink("Сайт проекта", "https://cloudbasepredictor.github.io/landing/?lang=ru");
  await expectLink("Отзывы и обсуждение", "https://t.me/cloudbasepredictor_ru");
  return results;
}

// Fingers on a phone. The mouse checks above never reach the touch gestures of the charts and the days.
async function exerciseTouch(client, appUrl, apiMocks) {
  const size = { width: 360, height: 740 };
  // The emulated screen may be higher than the browser window. Below the edge of the window the browser
  // takes a swipe for a scroll of its own and cancels it for the page.
  const { windowId, bounds } = await client.send("Browser.getWindowForTarget");
  await client.send("Browser.setWindowBounds", { windowId, bounds: { width: 1200, height: 1000 } });
  const pinch = await exerciseTouchPinch(client, appUrl, size);
  const tap = await exerciseTouchTap(client, appUrl, size);
  const swipe = await exerciseTouchSwipe(client, appUrl, size, apiMocks);
  await client.send("Browser.setWindowBounds", { windowId, bounds: { width: bounds.width, height: bounds.height } });
  return { pinch, tap, swipe };
}

// The stored altitude range is absent in a fresh page: fingers moving apart must store a lower top, and
// fingers moving together a higher one.
async function exerciseTouchPinch(client, appUrl, size) {
  const chart = await openChart(client, appUrl, "thermic", size);
  const center = { x: chart.x + chart.width / 2, y: chart.y + chart.height / 2 };
  const fingers = (distance) => [{ ...center, y: center.y - distance / 2 }, { ...center, y: center.y + distance / 2 }];
  const readTop = () => evaluate(client, TOP_ALTITUDE_EXPRESSION);
  const initial = await readTop();
  check("no altitude range is stored before the pinch", initial === 0, String(initial));
  await moveTouch(client, fingers(100), fingers(140));
  let zoomedIn = 0;
  await checkEventually("fingers moving apart zoom the Thermic chart in", async () => (zoomedIn = await readTop()), (top) => top > 0);
  await moveTouch(client, fingers(140), fingers(100));
  let zoomedOut = 0;
  await checkEventually(
    `fingers moving together zoom the Thermic chart out from ${zoomedIn} km`,
    async () => (zoomedOut = await readTop()),
    (top) => top > zoomedIn * 1.3,
  );
  return { zoomedIn, zoomedOut };
}

// A tap leaves the values of the tapped level below the axis, in the colors of their curves.
async function exerciseTouchTap(client, appUrl, size) {
  const chart = await openChart(client, appUrl, "stuve", size);
  const valueRow = { x: chart.x, y: chart.y + chart.height - 14, width: chart.width, height: 14 };
  const countColored = async () => (await readPixels(client, valueRow)).pixels
    .filter((pixel) => Math.max(...pixel) - Math.min(...pixel) > 60).length;
  const before = await countColored();
  check("Stüve shows no values before the tap", before === 0, `${before} colored pixels`);
  const point = { x: chart.x + chart.width * 0.4, y: chart.y + chart.height / 2 };
  await sendTouch(client, "touchStart", [point]);
  await sendTouch(client, "touchEnd", []);
  // The values also follow a finger that is down: let the end of the tap reach the screen first.
  await waitForBrowserPaint(client);
  let after = 0;
  await checkEventually("a tap on Stüve shows the values", async () => (after = await countColored()), (count) => count >= 50);
  return { before, after };
}

// 14 days are wider than the screen. A swipe moves them and selects none. A day beyond the edge has no
// width in the accessibility tree, and one that is cut ends exactly there.
async function exerciseTouchSwipe(client, appUrl, size, apiMocks) {
  apiMocks.model = "gfs_seamless";
  apiMocks.forecastDays = 14;
  await openChart(client, appUrl, "thermic", size, apiMocks.model);
  const findSixthDay = (nodes) => nodes.filter(({ role, name }) => role === "button" && DAY_CHIP.test(name))[5];
  const readDay = () => findBounds(client, findSixthDay, { box: "border" });
  const readHash = () => evaluate(client, "location.hash");
  const before = await readDay();
  const hash = await readHash();
  check("the sixth day starts beyond the edge of the screen", before?.width === 0, JSON.stringify(before));
  await waitForAccessibleControl(client, "Today", config.browser.interactionTimeoutMillis);
  const row = await requiredBounds(client, "Today", findAccessibleControl, "border");
  const y = row.y + row.height / 2;
  await moveTouch(client, [{ x: 320, y }], [{ x: 60, y }]);
  let after;
  await checkEventually(
    "a swipe over the days brings the sixth one on screen",
    async () => (after = await readDay()),
    (day) => day?.width > 0 && day.x > 0 && day.x + day.width < size.width,
  );
  // The address may follow a choice late: watch it for a while.
  let hashAfter = await readHash();
  for (const end = performance.now() + 2_000; hashAfter === hash && performance.now() < end;) {
    await delay(100);
    hashAfter = await readHash();
  }
  check("the swipe selects no other day", hashAfter === hash, hashAfter);
  apiMocks.model = "icon_seamless";
  apiMocks.forecastDays = 7;
  return { before, after };
}

/** Opens the forecast on [view] in a fresh page and returns the bounds of its chart. */
async function openChart(client, appUrl, view, size, model = "icon_seamless") {
  const { rendererName } = config.browser.forecastModes.find(({ routeValue }) => routeValue === view);
  await openWithFavorites(client, forecastUrl(appUrl, MOCK_LOCATION, view).replace("icon_seamless", model), size);
  await waitForAccessibility(
    client,
    (snapshot) => isForecastReadyAccessibility(snapshot) && findChart(snapshot, rendererName) !== undefined,
    config.browser.forecastReadyTimeoutMillis,
    `${view} chart for touch`,
  );
  await waitForBrowserPaint(client);
  return chartBounds(client, rendererName);
}

function sendTouch(client, type, points) {
  return client.send("Input.dispatchTouchEvent", { type, touchPoints: points.map((point, id) => ({ ...point, id })) });
}

/** Moves one finger per point of [from] to the same point of [to], in steps that the page draws. */
async function moveTouch(client, from, to) {
  const steps = 8;
  await sendTouch(client, "touchStart", from);
  for (let step = 1; step <= steps; step++) {
    await waitForBrowserPaint(client);
    await sendTouch(client, "touchMove", from.map(({ x, y }, index) => ({
      x: x + ((to[index].x - x) * step) / steps,
      y: y + ((to[index].y - y) * step) / steps,
    })));
  }
  await sendTouch(client, "touchEnd", []);
}

// The notices are files of their own, so opening the dialog needs the network and may fail.
async function exerciseLicenseDialog(client, appUrl) {
  const timeout = config.browser.interactionTimeoutMillis;
  const showsNotices = (nodes) => nodes.some((node) => node.name.includes("Apache License"));
  await openWithFavorites(client, `${appUrl}#/about`, { width: 360, height: 740 });
  await client.send("Network.setBlockedURLs", { urls: ["*third_party_licenses_platform*"] });
  await clickAccessibleControl(client, "Open-source licenses", timeout);
  const failed = await waitForAccessibility(
    client, (nodes) => findAccessibleControl(nodes, "Retry") !== undefined, timeout, "failed license notices",
  );
  check("license notices that cannot be loaded show an error with Retry",
    failed.some((node) => node.name.startsWith("Could not refresh")) && !showsNotices(failed));
  await client.send("Network.setBlockedURLs", { urls: [] });
  await clickControlWithMouse(client, "Retry", timeout);
  const loaded = await waitForAccessibility(client, showsNotices, timeout, "license notices after Retry");
  check("the license dialog shows the notices", findAccessibleControl(loaded, "Retry") === undefined);
  await clickAccessibleControl(client, "Close", timeout);
  await waitForAccessibility(client, (nodes) => !showsNotices(nodes), timeout, "About after the licenses");
}

// Back of the browser and the Back buttons of the pages must agree.
// The list of places manages the favorites: the "⋮" of a row, by mouse and by keyboard, opens, renames,
// copies the link of and deletes the place, and the header shares them all.
async function exercisePlaceActions(client, appUrl) {
  const timeout = config.browser.interactionTimeoutMillis;
  const size = { width: 360, height: 740 };
  const second = { id: "place:47.8000:11.7000", name: "Second", latitude: 47.8, longitude: 11.7, isFavorite: true };
  const renamed = "Second hill";
  const storedNames = () => evaluate(
    client,
    `JSON.parse(localStorage.getItem(${JSON.stringify(FAVORITES_STORAGE_KEY)})).places.map((p) => p.name).sort()`,
  );
  const actionNames = (nodes) =>
    // The web copies a link where Android shares it.
    ["Open", "Rename", "Copy link", "Delete"].filter((name) => findAccessibleControl(nodes, name) !== undefined);

  await openWithFavorites(client, forecastUrl(appUrl, MOCK_LOCATION, "thermic"), size, [MOCK_FAVORITE, second]);
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "favorite with place actions");
  await clickControlWithMouse(client, `Places: ${MOCK_LOCATION.name}`, timeout);
  await waitForAccessibleControl(client, "Share all", timeout, "Share all of the list of places");

  // The mouse on the "⋮" of the second place.
  await clickRestingControlWithMouse(client, `Actions for ${second.name}`, timeout);
  const byMouse = actionNames(await waitForAccessibility(
    client, (snapshot) => findAccessibleControl(snapshot, "Rename") !== undefined, timeout, "actions by mouse",
  ));
  check("the row button opens open, rename, copy link and delete", byMouse.length === 4, byMouse.join(", "));
  await clickControlWithMouse(client, "Cancel", timeout);
  await waitForAccessibility(
    client, (snapshot) => findAccessibleControl(snapshot, "Rename") === undefined, timeout, "actions closed",
  );

  // A screen reader clicks the element of the button in the accessibility tree.
  const named = await waitForAccessibleControl(client, `Actions for ${second.name}`, timeout);
  await clickBackendNode(client, named.backendDOMNodeId);
  const byScreenReader = await waitForAccessibility(
    client, (snapshot) => findAccessibleControl(snapshot, "Rename") !== undefined, timeout, "actions by screen reader",
  ).then(() => true, () => false);
  check("an accessibility click on the row button opens its actions", byScreenReader);
  await clickControlWithMouse(client, "Cancel", timeout);
  await waitForAccessibility(
    client, (snapshot) => findAccessibleControl(snapshot, "Rename") === undefined, timeout, "actions closed again",
  );

  // The keyboard: Tab walks the list until the button shows the focus, and Enter opens its actions. The
  // canvas keeps the focus to itself, so the focus is told by the mark that the button draws.
  await client.send("Input.dispatchMouseEvent", { type: "mouseMoved", x: 1, y: 1 });
  const button = await waitForAccessibleControl(client, `Actions for ${second.name}`, timeout);
  const buttonBounds = await nodeBounds(client, button.backendDOMNodeId, "border");
  await waitForBrowserPaint(client);
  const unfocused = (await readPixels(client, buttonBounds)).pixels;
  const looksFocused = async () => {
    const { pixels } = await readPixels(client, buttonBounds);
    const changed = pixels.filter((pixel, index) => pixel.some((value, channel) =>
      Math.abs(value - unfocused[index][channel]) > 8)).length;
    return changed > pixels.length * 0.2;
  };
  let tabs = 0;
  let isFocused = false;
  for (; tabs < 12 && !isFocused; tabs++) {
    await pressKey(client, "Tab", 9);
    await delay(200);
    await waitForBrowserPaint(client);
    isFocused = await looksFocused();
  }
  if (isFocused) await pressKey(client, "Enter", 13);
  const byKeyboard = isFocused && await waitForAccessibility(
    client, (snapshot) => findAccessibleControl(snapshot, "Rename") !== undefined, timeout, "actions by keyboard",
  ).then(() => true, () => false);
  check("Tab reaches the row button and Enter opens its actions", byKeyboard, `${tabs} tabs`);

  // Rename keeps one favorite under the new name; the list stays open.
  await clickControlWithMouse(client, "Rename", timeout);
  const nodes = await waitForAccessibility(
    client, (snapshot) => findAccessibleTextInput(snapshot, "Favorite name") !== undefined, timeout, "rename dialog",
  );
  const input = findAccessibleTextInput(nodes, "Favorite name");
  const prefilled = input.value;
  await exerciseTextInput(client, input.backendDOMNodeId, renamed);
  await clickControlWithMouse(client, "Save", timeout);
  await waitForAccessibleControl(client, `Actions for ${renamed}`, timeout, "renamed row");
  // The first save of this browser tells where favorites are kept.
  await delay(500);
  if (hasStorageNotice(await accessibilitySnapshot(client))) {
    await clickControlWithMouse(client, "OK", timeout);
    await waitForAccessibility(client, (snapshot) => !hasStorageNotice(snapshot), timeout, "storage notice closes");
  }
  const afterRename = await storedNames();
  check("rename is prefilled with the saved name", prefilled === second.name, prefilled);
  check(
    "rename from the list keeps one favorite under the new name",
    afterRename.join("|") === [MOCK_LOCATION.name, renamed].sort().join("|"),
    afterRename.join(", "),
  );

  // Delete asks first, then the row goes.
  await clickControlWithMouse(client, `Actions for ${renamed}`, timeout);
  await clickControlWithMouse(client, "Delete", timeout);
  await answerDeletion(client, renamed, "Delete", timeout);
  await waitForAccessibility(
    client,
    (snapshot) => findAccessibleControl(snapshot, `Actions for ${renamed}`) === undefined,
    timeout,
    "deleted row",
  );
  const afterDelete = await storedNames();
  check("delete from the list removes only that favorite", afterDelete.join("|") === MOCK_LOCATION.name, afterDelete.join(", "));

  // Share all is the dialog of the map.
  await clickControlWithMouse(client, "Share all", timeout);
  const sharesAll = await waitForAccessibility(
    client, (snapshot) => findAccessibleNode(snapshot, "Share favorites") !== undefined, timeout, "share all dialog",
  ).then(() => true, () => false);
  check("Share all opens the dialog that shares the favorites", sharesAll);
  return { byMouse, byScreenReader, byKeyboard, afterRename, afterDelete, sharesAll };
}

async function exerciseHistory(client, appUrl, apiMocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  const size = { width: 360, height: 740 };
  const second = { id: "place:47.8000:11.7000", name: "Second", latitude: 47.8, longitude: 11.7, isFavorite: true };
  const waitForPage = (slug) =>
    waitForExpression(client, `location.hash.startsWith("#/${slug}")`, timeout, `${slug} page`);

  await openWithFavorites(client, forecastUrl(appUrl, MOCK_LOCATION, "thermic"), size, [MOCK_FAVORITE, second]);
  const nodes = await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "first favorite");
  const name = `Places: ${MOCK_LOCATION.name}`;
  const roles = nodes.filter((node) => node.name.trim() === name).map(({ role }) => role).sort();
  check("the place name is a heading and a button", roles.join() === "button,heading", roles.join());
  // The place name opens the list of places. The second favorite has no saved forecast: the list offers to
  // load it, then a tap on one of its days opens that place on that day.
  await clickControlWithMouse(client, name, timeout);
  apiMocks.location = second;
  await clickRestingControlWithMouse(client, "Load forecast", timeout);
  const secondDay = await waitForAccessibility(
    client,
    (snapshot) => snapshot.some((node) => node.role === "button" && node.name.trim().startsWith("Second, ")),
    timeout,
    "days of the second favorite",
  ).then(() => true, () => false);
  check("a forecast loaded in the list of places shows its days", secondDay);
  await clickControlWithMouse(client, "Second,", timeout);
  await waitForAccessibleControl(client, "Places: Second", timeout, "second favorite");
  await clickControlWithMouse(client, "Edit favorite", timeout);
  await waitForAccessibleControl(client, "Cancel", timeout, "editor of the second favorite");
  apiMocks.location = MOCK_LOCATION;
  await evaluate(client, "history.back()");
  await waitForAccessibleControl(client, name, timeout, "first favorite again");
  await delay(500);
  const isOpen = findAccessibleControl(await accessibilitySnapshot(client), "Cancel") !== undefined;
  check("going back closes the editor of the other place", !isOpen);

  // With one favorite, so that the map does not open the list of them by itself.
  await openWithFavorites(client, forecastUrl(appUrl, MOCK_LOCATION, "thermic"), size);
  await clickControlWithMouse(client, "Open map", timeout);
  await clickControlWithMouse(client, "Settings", timeout);
  await waitForPage("settings");
  await clickAccessibleControl(client, "About", timeout);
  await waitForPage("about");
  await clickControlWithMouse(client, "Back", timeout);
  await waitForPage("settings");
  await clickControlWithMouse(client, "Back", timeout);
  await waitForPage("map");
  await evaluate(client, "history.back()");
  await waitForPage("forecast");
  check("the browser goes back past pages left with their Back button", true);

  await openWithFavorites(client, `${appUrl}#/settings`, size);
  await waitForAccessibleControl(client, "Language option: Deutsch", timeout, "settings from a link");
  await clickControlWithMouse(client, "Back", timeout);
  await waitForPage("map");
  const { currentIndex, entries } = await client.send("Page.getNavigationHistory");
  const before = entries[currentIndex - 1]?.url;
  check("Back on linked settings opens the map in their place", before === "about:blank", before);
  return { roles };
}

/** A page of its own with the mocks, whose uncaught errors do not count as those of the journey above. */
async function openMockedPage(debuggerUrl) {
  const client = await CdpClient.connect(await createPage(debuggerUrl, "about:blank"));
  const mocks = installDeterministicApiMocks(client);
  const errors = [];
  client.on("Runtime.exceptionThrown", ({ exceptionDetails }) =>
    errors.push(exceptionDetails?.exception?.description ?? exceptionDetails?.text));
  await Promise.all([
    client.send("Page.enable"),
    client.send("Runtime.enable"),
    client.send("DOM.enable"),
    client.send("Accessibility.enable"),
    client.send("Fetch.enable", { patterns: EXTERNAL_REQUESTS }),
    client.send("Emulation.setDeviceMetricsOverride", { width: 390, height: 844, deviceScaleFactor: 1, mobile: true }),
  ]);
  return { client, mocks, errors };
}

/** Opens [url] with [source] run before the app. */
async function openWithScript(client, url, source) {
  const { identifier } = await client.send("Page.addScriptToEvaluateOnNewDocument", { source });
  await client.send("Page.navigate", { url: "about:blank" });
  await client.send("Page.navigate", { url });
  await waitForExpression(
    client, `location.href !== "about:blank" && document.readyState !== "loading"`,
    config.browser.startupBudgetMillis, "page with a script",
  );
  await client.send("Page.removeScriptToEvaluateOnNewDocument", { identifier });
}

// The plain page around the app: it is never empty while the app loads, fails to load or cannot run.
async function exerciseStartup(debuggerUrl, appUrl) {
  const { client, mocks } = await openMockedPage(debuggerUrl);
  const timeout = config.browser.interactionTimeoutMillis;
  const url = forecastUrl(appUrl, MOCK_LOCATION, "thermic");
  const screen = () => evaluate(client, `(() => {
    const screen = document.querySelector("#cloudbase-startup");
    if (screen === null) return null;
    const { x, y, width, height } = screen.getBoundingClientRect();
    return {
      text: screen.innerText,
      covers: x === 0 && y === 0 && width === innerWidth && height === innerHeight,
      reload: screen.querySelector("button").offsetHeight > 0,
    };
  })()`);
  const waitForText = (text, label) => waitForExpression(
    client, `document.querySelector("#cloudbase-startup")?.innerText.includes(${JSON.stringify(text)})`, timeout, label,
  );
  // The module gets no answer until `release`, as on a slow connection, or fails.
  const interceptModule = (answer) => {
    mocks.answerModule = answer;
    return client.send("Fetch.enable", {
      patterns: [...EXTERNAL_REQUESTS, { urlPattern: "*.wasm", requestStage: "Request" }],
    });
  };
  const states = {};
  try {
    let release;
    const released = new Promise((resolve) => { release = resolve; });
    await interceptModule(async (requestId) => {
      await released;
      await client.send("Fetch.continueRequest", { requestId });
    });
    await client.send("Page.navigate", { url });
    await waitForText("Loading…", "loading screen");
    await evaluate(client, `setTimeout(() => { Promise.reject(new Error("other")); throw new Error("other script"); });`);
    await delay(500);
    states.loading = await screen();
    check("a loading screen covers the page and stays through an error of another script", states.loading.covers && !states.loading.reload && states.loading.text.includes("Loading…"), JSON.stringify(states.loading));
    release();
    await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "app after the loading screen");
    check("the loading screen leaves with the app on the screen", await screen() === null);
    await evaluate(client, `setTimeout(() => { Promise.reject(new Error("late")); throw new Error("after startup"); });`);
    await delay(500);
    const nodes = await accessibilitySnapshot(client);
    check("an error after startup leaves the app alone", await screen() === null && isForecastReadyAccessibility(nodes));

    // The app and the drawing library are two modules, and either download can fail.
    const modules = [...new Set(transfers.map(({ path }) => path).filter((path) => path.endsWith(".wasm")))];
    check("the app consists of two modules", modules.length === 2, modules.join());
    for (const failing of modules) {
      await client.send("Page.navigate", { url: "about:blank" });
      await interceptModule((requestId, path) => path.endsWith(failing)
        ? client.send("Fetch.failRequest", { requestId, errorReason: "ConnectionReset" })
        : client.send("Fetch.continueRequest", { requestId }));
      await client.send("Page.navigate", { url });
      await waitForText("The app could not start.", `failed download of ${failing}`);
      states.failed = await screen();
      check("a failed download offers to reload", states.failed.covers && states.failed.reload, failing);
    }
    await interceptModule((requestId) => client.send("Fetch.continueRequest", { requestId }));
    await clickControlWithMouse(client, "Reload", timeout);
    await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "app after Reload");
    check("Reload starts the app once the download works", await screen() === null);

    await openWithScript(client, url, "HTMLCanvasElement.prototype.getContext = () => null;");
    await waitForText("The app could not start.", "app without WebGL");
    check("an error while the app starts offers to reload", (await screen()).reload);

    const downloads = transfers.length;
    await openWithScript(client, url, "WebAssembly.validate = () => false;");
    await waitForText("This browser cannot run the app.", "unsupported browser");
    await delay(1_000);
    states.unsupported = await screen();
    const downloaded = transfers.slice(downloads).filter(({ path }) => path.endsWith(".wasm")).length;
    check("an unsupported browser is told so", states.unsupported.covers && !states.unsupported.reload);
    check("an unsupported browser does not download the app", downloaded === 0, String(downloaded));
    check("startup pages have no mock failures", mocks.failures.length === 0, mocks.failures.join("; "));
    return states;
  } finally {
    client.close();
  }
}

// Links to a certain day, storage that fails in some way, and Safari's limit for the address bar.
async function exerciseUnusualStates(debuggerUrl, appUrl) {
  const { client, mocks, errors } = await openMockedPage(debuggerUrl);
  const timeout = config.browser.interactionTimeoutMillis;
  const ready = config.browser.forecastReadyTimeoutMillis;
  const url = forecastUrl(appUrl, MOCK_LOCATION, "thermic");
  const { rendererName } = config.browser.forecastModes.find(({ routeValue }) => routeValue === "thermic");
  const hasText = (nodes, text) => nodes.some((node) => node.name.includes(text));
  mocks.repeatsDay = true;
  const links = {};
  let otherTab;
  try {
    // A page of this origin, to prepare its storage from.
    await client.send("Page.navigate", { url: `${appUrl}build-info.json` });
    await waitForExpression(client, `location.origin === ${JSON.stringify(new URL(appUrl).origin)}`, timeout, "origin");
    // A saved forecast counts the days it asked for. One from the checks before, which got a single
    // recorded day, would still be current and leave the links below without their days.
    await client.send("Storage.clearDataForOrigin", { origin: new URL(appUrl).origin, storageTypes: "indexeddb" });
    // Each link is made from the date before the page opens, and [shown] also knows the first day on the page.
    for (const { link, shown, message } of [
      { link: (today) => `date=${dateAfter(today, 2)}`, shown: (today) => dateAfter(today, 2) },
      { link: () => "day=2", shown: (_, first) => dateAfter(first, 2) },
      {
        link: (today) => `date=${dateAfter(today, -3)}`, shown: (_, first) => first,
        message: (today) => `${dayLabel(dateAfter(today, -3))} is over.`,
      },
      {
        link: (today) => `date=${dateAfter(today, 20)}`, shown: (_, first) => dateAfter(first, 6),
        message: (today) => `The forecast does not reach ${dayLabel(dateAfter(today, 20))} yet.`,
      },
    ]) {
      const today = mocks.today;
      const day = link(today);
      await openWithFavorites(client, url.replace("day=0", day), { width: 390, height: 844 });
      let address;
      const nodes = await waitForAccessibility(
        client,
        (nodes) => {
          const first = firstShownDay(nodes, mocks.today);
          if (first === undefined || first < today) return false;
          const date = shown(today, first);
          address = date === first ? "day=0" : `date=${date}`;
          return findChart(nodes, rendererName)?.name.startsWith(date === first ? "Today in " : `${dayLabel(date)} in `) &&
            (!message || hasText(nodes, message(today)));
        },
        ready,
        `link with ${day}`,
      );
      await waitForExpression(client, `location.hash.includes(${JSON.stringify(address)})`, timeout, `address of ${day}`);
      links[day] = findChart(nodes, rendererName).name;
      const isTold = hasText(nodes, "Showing");
      check(`a link with ${day} shows the right day`, isTold === (message !== undefined), JSON.stringify(links[day]));
    }

    await client.send("Storage.clearDataForOrigin", { origin: new URL(appUrl).origin, storageTypes: "indexeddb" });
    const openWithoutAnswers = async () => {
      await openWithScript(client, url, "IDBFactory.prototype.open = () => ({});");
      await waitForForecastReady(client, ready, "forecast with a database that does not answer");
    };
    await openWithoutAnswers();
    let requests = mocks.forecastRequests;
    const runRequests = mocks.modelRunRequests;
    await clickControlWithMouse(client, "Refresh", timeout);
    for (let waited = 0; mocks.modelRunRequests === runRequests && waited < timeout; waited += 100) await delay(100);
    await delay(1_000);
    check(
      "Refresh without a newer model run asks for the runs only",
      mocks.modelRunRequests > runRequests && mocks.forecastRequests === requests,
    );
    // Runs that are available just now can be newer than the forecast.
    mocks.modelRunClockOffsetMillis = 30 * 60_000;
    await openWithoutAnswers();
    requests = mocks.forecastRequests;
    await clickControlWithMouse(client, "Refresh", timeout);
    for (let waited = 0; mocks.forecastRequests === requests && waited < timeout; waited += 100) await delay(100);
    mocks.modelRunClockOffsetMillis = 0;
    check("a database that does not answer stops neither the forecast nor Refresh", mocks.forecastRequests > requests);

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
    await waitForForecastReady(client, ready, "forecast with a history limit");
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
    otherTab = (await openMockedPage(debuggerUrl)).client;
    await otherTab.send("Page.navigate", { url: `${url}&name=${encodeURIComponent(MOCK_LOCATION.name)}` });
    await waitForForecastReady(otherTab, ready, "second tab");
    await saveShownPlace(otherTab, timeout);
    await client.send("Page.bringToFront");
    // The list opens by itself here, as at every start with two favorites. The button lies behind it.
    await waitForAccessibleControl(client, MOCK_LOCATION.name, timeout, "favorite of the other tab");
    const stored = await evaluate(client, `JSON.parse(localStorage.getItem(${JSON.stringify(FAVORITES_STORAGE_KEY)})).places.map((p) => p.name)`);
    check("two tabs keep each other's favorites", stored.join() === `${MOCK_LOCATION.name},Good hill`, stored.join());

    check("unusual states have no uncaught errors", errors.length === 0, errors.join("; "));
    check("unusual states have no mock failures", mocks.failures.length === 0, mocks.failures.join("; "));
    return { links, refused, stored };
  } finally {
    otherTab?.close();
    client.close();
  }
}

async function saveShownPlace(client, timeoutMillis) {
  await clickControlWithMouse(client, "Save favorite", timeoutMillis);
  await waitForAccessibleControl(client, "Cancel", timeoutMillis, "favorite editor");
  await clickControlWithMouse(client, "Save", timeoutMillis);
}

function dateAfter(date, days) {
  return new Date(Date.parse(date) + days * 86_400_000).toISOString().slice(0, 10);
}

/** [date] as the app writes it, such as "23 Dec". */
function dayLabel(date) {
  return new Date(`${date}T00:00Z`)
    .toLocaleDateString("en-GB", { day: "numeric", month: "short", timeZone: "UTC" }).replace("Sept", "Sep");
}

/**
 * The date of the first day on the page. A page from before midnight still starts on the day before
 * [today]; for any other day the result is undefined.
 */
function firstShownDay(nodes, today) {
  const first = nodes.find(({ role, name }) => role === "button" && DAY_CHIP.test(name))?.name;
  return [today, dateAfter(today, -1)].find((date) => first?.endsWith(dayLabel(date)) && first.startsWith("Today"));
}

/** The controls in [names] that are missing, too small to press, or not wholly inside the screen. */
/**
 * The controls of [names] that are not whole inside the area. The bounds of a node end where it is cut
 * off, so a control at least 30 px both ways is whole only when it ends strictly inside the area.
 */
async function cutControls(client, names, { x = 0, y = 0, width, height }) {
  const nodes = await accessibilitySnapshot(client);
  const cut = [];
  for (const name of names) {
    const bounds = await findBounds(client, (snapshot) => findAccessibleControl(snapshot, name), { box: "border", nodes });
    const isWhole = bounds !== null && bounds.width >= 30 && bounds.height >= 30 && bounds.x >= x && bounds.y >= y &&
      bounds.x + bounds.width <= x + width && bounds.y + bounds.height <= y + height;
    if (!isWhole) cut.push(`${name} ${JSON.stringify(bounds)}`);
  }
  return cut;
}

/** The forecast and the map side by side or above each other, in one page that is never loaded again. */
async function exercisePanes(client, appUrl, apiMocks) {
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

/**
 * A stop of the map in the pause after a load waits for its turn under a timer and then loads by itself, a tap on the
 * pin of the shown place takes it back, and a closed map does not. Each window in a page of its own, which starts with a
 * pace of its own: five loads make the pause 5 seconds long, enough for a slow machine.
 */
async function checkForecastWaitsForMap(client, appUrl, apiMocks) {
  await openForecastToMove(client, appUrl, apiMocks, { width: 1280, height: 800 });
  await waitForMap(client, "map that the forecast follows");
  await checkTimerOfWaitingForecast(client, apiMocks);
  await checkOpenedPlaceEndsTheWait(client, apiMocks);
  await checkClosedMapPaneKeepsTheWait(client, apiMocks);
  await openForecastToMove(client, appUrl, apiMocks, { width: 390, height: 844 });
  await checkClosedMapPanelKeepsTheWait(client, apiMocks);
  await checkTurnKeepsTheWait(client, apiMocks, ".cloudbase-forecast-map", { width: 1280, height: 800 });
  await waitForMap(client, "map pane of the wide window");
  await checkTurnKeepsTheWait(client, apiMocks, ".cloudbase-map-root", { width: 390, height: 844 });
  apiMocks.location = MOCK_LOCATION;
}

/** The places that a moved map asks for differ from the mocked one. */
async function openForecastToMove(client, appUrl, apiMocks, size) {
  apiMocks.location = MOCK_LOCATION;
  await openWithFavorites(client, forecastUrl(appUrl, MOCK_LOCATION, "thermic"), size);
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast that follows its map");
  apiMocks.location = null;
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
  await dragMap(client, ".cloudbase-map-root", -61);
  await evaluate(client, `document.querySelector(".cloudbase-map-close").click()`);
  await waitForExpression(client, `document.querySelector(".cloudbase-map-root") === null`, timeout, "closed map pane");
  const isEarly = apiMocks.forecastRequests !== requests;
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
  await openMapPanel(client, await requiredBounds(client, thermic.rendererName, findChart));
  await waitForSteadyBox(client, map);
  await makeForecastPauseLong(client, apiMocks, map, [41, -53, 45, -59, 39]);
  const requests = apiMocks.forecastRequests;
  const place = await evaluate(client, "location.hash");
  await dragMap(client, map, -33);
  const { x, y, width } = await elementBounds(client, map);
  const handle = { x: x + width / 2, y: y - 12 };
  await dragMouse(client, handle, { x: handle.x, y: handle.y + 300 });
  await waitForExpression(client, `document.querySelector("${map}") === null`, timeout, "closed map panel");
  const isEarly = apiMocks.forecastRequests !== requests;
  await waitForForecastRequest(apiMocks, requests);
  await waitForExpression(client, `location.hash !== ${JSON.stringify(place)}`, timeout, "forecast of the closed map");
  check(
    "a move of the map panel loads after the panel is closed too",
    !isEarly && apiMocks.forecastRequests === requests + 1,
    JSON.stringify({ isEarly, requests: apiMocks.forecastRequests - requests }),
  );
  await openMapPanel(client, await requiredBounds(client, thermic.rendererName, findChart));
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
  await dragMap(client, map, -43, -31);
  await client.send("Emulation.setDeviceMetricsOverride", { ...size, deviceScaleFactor: 1, mobile: false });
  await waitForExpression(client, `document.querySelector("${map}") === null`,
    config.browser.interactionTimeoutMillis, `map of the layout before ${size.width} px`);
  const isEarly = apiMocks.forecastRequests !== requests;
  await waitForForecastRequest(apiMocks, requests);
  await waitForExpression(client, `location.hash !== ${JSON.stringify(place)}`,
    config.browser.interactionTimeoutMillis, "forecast of the map before the turn");
  check(
    `a move of the map loads after the window turns to ${size.width} px too`,
    !isEarly && apiMocks.forecastRequests === requests + 1,
    JSON.stringify({ isEarly, requests: apiMocks.forecastRequests - requests }),
  );
}

/** Moves the map to places that no other check asks for: a saved forecast would not count. */
async function makeForecastPauseLong(client, apiMocks, map, distances) {
  for (const distance of distances) {
    const requests = apiMocks.forecastRequests;
    await dragMap(client, map, distance);
    await waitForForecastRequest(apiMocks, requests);
    check("the forecast follows a map that rests", apiMocks.forecastRequests === requests + 1, map);
  }
}

async function waitForForecastRequest(apiMocks, before) {
  const deadline = performance.now() + config.browser.interactionTimeoutMillis;
  while (apiMocks.forecastRequests === before && performance.now() < deadline) await delay(50);
}

/** Drags from beside the middle, where the pins are. */
async function dragMap(client, map, distance, down = distance) {
  const { x, y, width, height } = await elementBounds(client, map);
  const from = { x: x + width / 2, y: y + height * 0.65 };
  await dragMouse(client, from, { x: from.x + distance, y: from.y + down });
}

function elementBounds(client, selector) {
  return evaluate(client, `(() => {
    const { x, y, width, height } = document.querySelector(${JSON.stringify(selector)}).getBoundingClientRect();
    return { x, y, width, height };
  })()`);
}

/** A panel that opens is animated: its map can be used once it keeps its size. */
async function waitForSteadyBox(client, selector) {
  const deadline = performance.now() + config.browser.interactionTimeoutMillis;
  let last;
  let since = performance.now();
  while (performance.now() - since < 300 && performance.now() < deadline) {
    const box = JSON.stringify(await elementBounds(client, selector));
    if (box !== last) since = performance.now();
    last = box;
    await delay(50);
  }
}

/** Every layer of a narrow map can be chosen from the menu, and none of its controls covers another one. */
async function exerciseMapLayers(client) {
  const state = await evaluate(client, `(async () => {
    const root = document.querySelector(".cloudbase-map-root").getBoundingClientRect();
    const controls = [...document.querySelectorAll(
      ".cloudbase-map-root :is(button, select), .cloudbase-map-credits"
    )].map((element) => {
      const box = element.getBoundingClientRect();
      // A chip scrolled past the end of its row is clipped by the row; only what shows counts.
      const row = element.closest(".cloudbase-map-chips")?.getBoundingClientRect();
      const left = row ? Math.max(box.left, row.left) : box.left;
      const right = row ? Math.min(box.right, row.right) : box.right;
      return { name: element.className, element, left, top: box.top, right, bottom: box.bottom };
    }).filter(({ left, right }) => right > left);
    const outside = controls.filter(({ left, top, right, bottom }) =>
      left < root.left || right > root.right || top < root.top || bottom > root.bottom);
    const covered = controls.flatMap((a, index) => controls.slice(index + 1)
      .filter((b) => !a.element.contains(b.element) && !b.element.contains(a.element) &&
        a.left < b.right && a.right > b.left && a.top < b.bottom && a.bottom > b.top)
      .map((b) => a.name + " / " + b.name));
    const menuButton = document.querySelector(".cloudbase-map-layer-menu-button");
    const options = [...document.querySelectorAll(".cloudbase-map-layer-option")];
    const names = options.map((option) => option.textContent).reverse();
    const layers = [];
    const menuOutside = [];
    for (let index = options.length - 1; index >= 0; index--) {
      const chosen = options[index].textContent;
      menuButton.click();
      const menu = document.querySelector(".cloudbase-map-layer-menu").getBoundingClientRect();
      if (menu.left < root.left || menu.right > root.right || menu.top < root.top || menu.bottom > root.bottom) {
        menuOutside.push(JSON.stringify(menu));
      }
      options[index].click();
      // The map switches its layer in its own time, later on a busy machine: up to 3 seconds.
      const active = () => document.querySelector(".cloudbase-map-layer-option.active")?.textContent;
      for (let waited = 0; waited < 3000 && active() !== chosen; waited += 50) {
        await new Promise((done) => setTimeout(done, 50));
      }
      layers.push(active());
    }
    const isMenuClosed = getComputedStyle(document.querySelector(".cloudbase-map-layer-menu")).display === "none";
    return {
      isMenuClosed, menuOutside, width: root.width, outside: outside.map(({ name }) => name), covered, layers, names,
    };
  })()`);
  check(
    `a map ${state.width} px wide (${state.names.at(-1)}) keeps its controls apart and offers every layer`,
    state.outside.length === 0 && state.covered.length === 0 && state.menuOutside.length === 0 && state.isMenuClosed &&
      state.layers.length === 4 && state.layers.join() === state.names.join(),
    JSON.stringify(state),
  );
  return state;
}

/**
 * Desktop windows and the cramped ones of a half screen or open developer tools: a desktop, the
 * narrowest window with the panes side by side and the lowest window that is not short. In each the rail,
 * the forecast and the map stand apart in order, the forecast's controls are whole inside its pane, the
 * chart gets the height and draws in every view, and the rail highlights the forecast alone. On the
 * desktop the settings and About stay in a band in the middle. One picture per window goes to the reports.
 */
async function exerciseWideWindows(client, appUrl) {
  const timeout = config.browser.interactionTimeoutMillis;
  const pictures = resolve(dirname(reportPath), "wide");
  mkdirSync(pictures, { recursive: true });
  const save = async (name) => writeFileSync(resolve(pictures, `${name}.png`), Buffer.from(await capturePixels(client), "base64"));
  const results = [];
  // Below the header the row of days; the header has two rows and the name above them in a narrow pane.
  // The Stüve chart gives up a row more to its hour slider.
  const stuveHourRow = 80;
  const windows = [
    { width: 1_920, height: 1_080, chartBudget: 170 },
    { width: 841, height: 701, chartBudget: 210 },
    { width: 1_001, height: 479, chartBudget: 210 },
  ];
  await openWithFavorites(client, forecastUrl(appUrl, MOCK_LOCATION, "thermic"), windows[0]);
  for (const { width, height, chartBudget } of windows) {
    const label = `${width}x${height}`;
    await resizeWindow(client, { width, height, mobile: false });
    await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, `forecast at ${label}`);
    await waitForMap(client, `map beside the forecast at ${label}`);
    await settleLayout(client);
    const nodes = await accessibilitySnapshot(client);
    const rail = [];
    for (const name of NAVIGATION_NAMES) {
      rail.push(await railItemBounds(client, nodes, name));
    }
    check(
      `${label} rail holds its four items within 80 px`,
      rail.every((item) => item !== null && item.x >= 0 && item.x + item.width <= 80 + 1),
      JSON.stringify(rail),
    );
    const map = await mapBounds(client);
    const forecastPane = { x: 80, y: 0, width: map.x - PANE_BORDER_WIDTH - 80, height };
    const views = [];
    for (const mode of config.browser.forecastModes) {
      await clickControlWithMouse(client, mode.controlName, timeout);
      await waitForAccessibility(client, (snapshot) => findChart(snapshot, mode.rendererName) !== undefined, timeout, `${mode.controlName} at ${label}`);
      await waitForBrowserPaint(client);
      const visual = await captureRendererVisualMetrics(client, mode.rendererName);
      const chart = visual.bounds;
      views.push({ view: mode.routeValue, chart, drawn: isChartDrawn(visual, config.browser.chartVisual) });
    }
    check(
      `${label} shows the chart, then the map of at least 280 px, apart`,
      views.every(({ chart }) => chart.x >= 80 && chart.x + chart.width <= map.x) && map.width >= 280 &&
        map.x + map.width <= width + 1 && map.height >= height - 1,
      JSON.stringify({ views, map }),
    );
    check(
      `${label} chart gets the height and draws in every view`,
      views.every(({ view, chart, drawn }) =>
        drawn && chart.height >= height - chartBudget - (view === "stuve" ? stuveHourRow : 0)),
      JSON.stringify(views),
    );
    const cut = await cutControls(client, PANE_CONTROL_NAMES, forecastPane);
    check(`${label} controls of the forecast are whole inside its pane`, cut.length === 0, cut.join("; "));
    const page = await railPage(client);
    check(
      `${label} rail highlights the forecast alone`,
      page.forecast && !page.map && page.closesForecast && page.closesMap,
      JSON.stringify(page),
    );
    await save(`forecast__${label}`);
    results.push({ label, rail, map, views, cut, page });
  }

  // The settings and About of a desktop: a band of at most 1,080 px in the middle beside the rail, the
  // settings in two columns. Text lines end where they end, so the band shows in where the content starts.
  const bandLeft = 80 + (1_920 - 80 - 1_080) / 2;
  for (const slug of ["settings", "about"]) {
    await evaluate(client, `location.hash = "#/${slug}"`);
    await waitForExpression(client, `location.hash.startsWith("#/${slug}")`, timeout, `${slug} page`);
    await resizeWindow(client, { width: 1_920, height: 1_080, mobile: false });
    const nodes = (await accessibilitySnapshot(client))
      .filter((node) => INTERACTIVE_ROLES.has(node.role) && !NAVIGATION_NAMES.some((name) => node.name.trim().startsWith(name)));
    const bounds = [];
    for (const node of nodes) {
      const box = await findBounds(client, (snapshot) => snapshot.find((candidate) => candidate.backendDOMNodeId === node.backendDOMNodeId), {
        box: "border",
        absentMillis: 0,
      });
      if (box !== null && box.width > 0 && box.height > 0) bounds.push({ name: node.name, ...box });
    }
    const left = Math.min(...bounds.map((box) => box.x));
    const right = Math.max(...bounds.map((box) => box.x + box.width));
    const columns = new Set(bounds.filter((box) => box.width >= 200).map((box) => Math.round(box.x / 20))).size;
    check(
      `the ${slug} of a desktop stay in a band of at most 1,080 px in the middle`,
      bounds.length >= 3 && left >= bandLeft - 1 && right <= 1_920 - (bandLeft - 80) + 1,
      JSON.stringify({ left, right, band: [bandLeft, 1_920 - (bandLeft - 80)] }),
    );
    if (slug === "settings") check("the settings of a desktop stand in two columns", columns >= 2, JSON.stringify(bounds));
    const cut = bounds.filter((box) => box.y < 0 || box.x + box.width > 1_920);
    check(`no control of the ${slug} is cut`, cut.length === 0, JSON.stringify(cut));
    await save(`${slug}__1920x1080`);
    results.push({ label: slug, left, right, columns, cut });
  }
  return results;
}

/**
 * The keyboard focus stays on a control while the page changes around it: a refresh that runs, a window
 * that narrows until the header takes two rows, a phone that is turned, and a forecast that arrives. The
 * canvas keeps the DOM focus to itself, so a control is reached by Tab until it shows the focus mark, and
 * whether it kept the focus is told by what Enter does afterwards.
 */
async function exerciseKeyboardFocus(client, appUrl, apiMocks) {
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

/**
 * Presses Tab until the control named [name] shows the focus mark, at most [maxTabs] times; the number of
 * presses, or null. The canvas keeps the DOM focus, so the mark the control draws tells where the focus is.
 */
async function tabToControl(client, name, maxTabs = 40, find = findAccessibleControl) {
  const timeout = config.browser.interactionTimeoutMillis;
  await client.send("Input.dispatchMouseEvent", { type: "mouseMoved", x: 1, y: 1 });
  await waitForAccessibility(client, (nodes) => find(nodes, name) !== undefined, timeout, `${name} to tab to`);
  await waitForStillControl(client, name, timeout).catch(() => {});
  const node = find(await accessibilitySnapshot(client), name);
  const bounds = await nodeBounds(client, node.backendDOMNodeId, "border");
  await waitForBrowserPaint(client);
  const unfocused = (await readPixels(client, bounds)).pixels;
  for (let tabs = 1; tabs <= maxTabs; tabs++) {
    await pressKey(client, "Tab", 9);
    await delay(150);
    await waitForBrowserPaint(client);
    const { pixels } = await readPixels(client, bounds);
    const changed = pixels.filter((pixel, index) => pixel.some((value, channel) =>
      Math.abs(value - unfocused[index][channel]) > 8)).length;
    if (changed > pixels.length * 0.2) return tabs;
  }
  return null;
}

/** What the rail highlights, by the state in the names of its items, and which pane has a close button. */
async function railPage(client) {
  const nodes = await accessibilitySnapshot(client);
  const isSelected = (name) => findAccessibleControl(nodes, `${name} selected`)?.name.trim() === `${name} selected`;
  const closesMap = await evaluate(
    client,
    `(() => { const close = document.querySelector(".cloudbase-map-close");
      return close !== null && getComputedStyle(close).display !== "none"; })()`,
  );
  return {
    forecast: isSelected("Forecast"),
    map: isSelected("Map"),
    closesForecast: findAccessibleControl(nodes, "Close forecast") !== undefined,
    closesMap,
  };
}

function hasMap(client) {
  return evaluate(client, `document.querySelector(".cloudbase-map-root") !== null`);
}

function waitForMap(client, label) {
  return waitForExpression(
    client,
    `document.querySelector(".cloudbase-map-canvas canvas") !== null`,
    config.browser.mapMountTimeoutMillis,
    label,
  );
}

function mapBounds(client) {
  return evaluate(client, `(() => {
    const { x, y, width, height } = document.querySelector(".cloudbase-map-root").getBoundingClientRect();
    return { x, y, width, height };
  })()`);
}

async function pressKey(client, key, windowsVirtualKeyCode, modifiers = 0) {
  for (const type of ["rawKeyDown", "keyUp"]) {
    await client.send("Input.dispatchKeyEvent", { type, key, code: key, windowsVirtualKeyCode, modifiers });
  }
}

async function exercisePhoneLandscape(client, appUrl, apiMocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  const { rendererName } = config.browser.forecastModes.find(({ routeValue }) => routeValue === "thermic");
  const resize = (width, height) => resizeWindow(client, { width, height, mobile: true });
  const boundsOf = (name, find = findAccessibleControl) => findBounds(client, (nodes) => find(nodes, name));
  const results = [];
  await openWithFavorites(client, forecastUrl(appUrl, MOCK_LOCATION, "thermic"), { width: 640, height: 320 });
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast in phone landscape");
  for (const [width, height] of [[640, 320], [667, 375], [740, 360], [844, 390], [932, 430]]) {
    await resize(width, height);
    const label = `${width}x${height}`;
    const chart = await boundsOf(rendererName, findChart);
    check(`${label} chart gets the height`, chart !== null && chart.height >= height - 40, JSON.stringify(chart));
    const names = [...NAVIGATION_NAMES, "Refresh", "Edit favorite", "Open forecast help", "Forecast model: ICON Seamless"];
    const cut = await cutControls(client, names, { width, height });
    check(`${label} controls are whole and on screen`, cut.length === 0, cut.join("; "));
    results.push({ label, chart, cut });
  }

  const settled = (read) => settledReading(client, read);
  await resize(740, 480);
  const chartBelowHeader = await settled(() => boundsOf(rendererName, findChart));
  await resize(740, 479);
  const chartBesideControls = await settled(() => boundsOf(rendererName, findChart));
  check(
    "the controls stand beside the chart below 480 px of height only",
    chartBelowHeader?.x < 100 && chartBelowHeader.y > 40 && chartBesideControls?.x > 280 && chartBesideControls.y < 20,
    JSON.stringify({ chartBelowHeader, chartBesideControls }),
  );
  const navigationAt = async (width) => {
    await resize(width, 740);
    return settled(async () => {
      const nodes = await accessibilitySnapshot(client);
      return ["Map", "Open map"].filter((name) => findAccessibleControl(nodes, name) !== undefined).join(", ");
    });
  };
  const navigation = [await navigationAt(599), await navigationAt(600)];
  check(
    "the rail replaces the map button of the header from 600 px of width",
    navigation[0] === "Open map" && navigation[1] === "Map",
    JSON.stringify(navigation),
  );

  // Turning the phone must keep an open dialog, the open map, and the loaded forecast.
  await resize(360, 740);
  const requestsBefore = apiMocks.forecastRequests;
  await clickControlWithMouse(client, "Edit favorite", timeout);
  await waitForAccessibility(client, (nodes) => findAccessibleControl(nodes, "Cancel") !== undefined, timeout, "editor");
  await resize(740, 360);
  const cancel = await boundsOf("Cancel");
  check("an open dialog survives turning the phone", cancel !== null && cancel.y + cancel.height <= 360, JSON.stringify(cancel));
  if (cancel !== null) await clickControlWithMouse(client, "Cancel", timeout);
  check("a phone in landscape starts with the forecast alone", !await hasMap(client));
  await clickControlWithMouse(client, "Map", timeout);
  await waitForMap(client, "map beside the forecast in phone landscape");
  await settleLayout(client);
  const chartBesideMap = await boundsOf(rendererName, findChart);
  const map = await mapBounds(client);
  check(
    "740x360 open map leaves a readable chart",
    chartBesideMap?.height >= 270 && chartBesideMap.width >= 300 &&
      chartBesideMap.x + chartBesideMap.width <= map.x && map.width >= 200 && map.height === 360,
    JSON.stringify({ chartBesideMap, map }),
  );
  const caption = (await accessibilitySnapshot(client)).find((node) => FORECAST_CAPTION.test(node.name.trim()));
  const captionBounds = caption && await nodeBounds(client, caption.backendDOMNodeId);
  check(
    "740x360 open map leaves the source of the forecast in sight",
    captionBounds?.height >= 12 && captionBounds.x + captionBounds.width <= map.x,
    JSON.stringify({ captionBounds, map }),
  );
  const cutBesideMap = await cutControls(client, PANE_CONTROL_NAMES, { width: map.x, height: 360 });
  check("740x360 controls are whole beside the open map", cutBesideMap.length === 0, cutBesideMap.join("; "));
  const mapControls = await exerciseMapLayers(client);
  const narrowest = { x: map.x - PANE_BORDER_WIDTH / 2, y: 200 };
  await dragMouse(client, narrowest, { x: 735, y: 200 });
  await settleLayout(client);
  const narrowControls = await exerciseMapLayers(client);
  check("the narrowest map is 200 px wide", narrowControls.width === 200, JSON.stringify(narrowControls));
  await resize(360, 740);
  check("a phone in portrait shows the forecast alone", !await hasMap(client));
  await resize(740, 360);
  check("the map is back beside the forecast after turning the phone twice", await hasMap(client));
  check(
    "turning the phone does not load the forecast again",
    apiMocks.forecastRequests === requestsBefore,
    `${requestsBefore} -> ${apiMocks.forecastRequests} requests`,
  );

  await resize(640, 320);
  await clickControlWithMouse(client, "Settings", timeout);
  await waitForAccessibleControl(client, "Language option: Deutsch", timeout, "Settings beside the rail");
  // At the end of a scrolling page.
  await clickAccessibleControl(client, "About", timeout);
  await waitForAccessibleControl(client, "Source code on GitHub", timeout, "About beside the rail");
  await clickControlWithMouse(client, "Map", timeout);
  await waitForMap(client, "map beside the forecast after the settings");
  // The card of a launch site in the narrowest map: beside or below the buttons, never over them, and under the
  // search bar and the chips.
  await waitForExpression(client, `document.querySelector(".cloudbase-launch-marker") !== null`, timeout, "launch site");
  apiMocks.location = null;
  await evaluate(client, `document.querySelector(".cloudbase-launch-marker").click()`);
  await waitForExpression(
    client,
    `document.querySelector(".cloudbase-map-selection-card")?.style.display === "flex"`,
    timeout,
    "card of a launch site beside the forecast",
  );
  const beside = await evaluate(client, `(() => {
    const boundsOf = (name) => document.querySelector(".cloudbase-map-" + name).getBoundingClientRect();
    const card = boundsOf("selection-card");
    const covered = ["close", "geolocate", "add-point", "zoom-in", "zoom-out", "search", "chips"].filter((name) => {
      const button = boundsOf(name);
      return card.left < button.right && card.right > button.left && card.top < button.bottom && card.bottom > button.top;
    });
    return { left: card.left, right: card.right, height: card.height, map: boundsOf("root").left, covered };
  })()`);
  check(
    "640x320 selection card leaves the map buttons, the search bar and the chips free",
    beside.covered.length === 0 && beside.left >= beside.map && beside.height >= 60,
    JSON.stringify(beside),
  );
  await clickControlWithMouse(client, "Close forecast", timeout);
  await waitForExpression(
    client,
    `document.querySelector(".cloudbase-map-root")?.getBoundingClientRect().x === 80`,
    config.browser.mapMountTimeoutMillis,
    "map beside the rail",
  );
  check("Settings, About and Map open beside the rail", true);
  apiMocks.location = MOCK_LOCATION;
  await clickPoint(client, await evaluate(client, `(() => {
    const { x, y, width, height } = document.querySelector(".cloudbase-map-add-point").getBoundingClientRect();
    return { x: x + width / 2, y: y + height / 2 };
  })()`));
  const form = await evaluate(client, `(() => {
    const form = document.querySelector(".cloudbase-map-manual-form");
    form.scrollTop = form.scrollHeight;
    const { x, y, width, height } = form.querySelector(".cloudbase-map-manual-save").getBoundingClientRect();
    const hit = document.elementFromPoint(x + width / 2, y + height / 2);
    return { y, bottom: y + height, isHit: hit?.className === "cloudbase-map-manual-save" };
  })()`);
  check("640x320 manual location form can be saved", form.isHit && form.bottom <= 320, JSON.stringify(form));
  return { results, chartBesideMap, map };
}

function forecastUrl(appUrl, location, view) {
  const route = new URLSearchParams({
    lat: location.latitude,
    lon: location.longitude,
    model: "icon_seamless",
    view,
    day: 0,
    hour: 12,
  });
  return `${appUrl}#/forecast?${route}`;
}

/** From now on the page keeps the links it opens in `__cloudbaseOpened` and does not follow them. */
async function recordOpenedLinks(client) {
  await evaluate(client, `(() => {
    globalThis.__cloudbaseOpened = [];
    globalThis.open = (...args) => { globalThis.__cloudbaseOpened.push(args.slice(0, 2).map(String)); return null; };
  })()`);
}

/** Opens [url] in a fresh page with the mock location as the only favorite. */
async function openWithFavorites(client, url, size, places = [MOCK_FAVORITE]) {
  await evaluate(client, `(() => {
    localStorage.clear();
    localStorage.setItem(
      ${JSON.stringify(FAVORITES_STORAGE_KEY)},
      ${JSON.stringify(JSON.stringify({ schemaVersion: 1, places }))}
    );
  })()`);
  await client.send("Emulation.setDeviceMetricsOverride", { ...size, deviceScaleFactor: 1, mobile: true });
  await client.send("Page.navigate", { url: "about:blank" });
  await waitForExpression(
    client,
    `location.href === "about:blank"`,
    config.browser.interactionTimeoutMillis,
    "leave app",
  );
  await client.send("Page.navigate", { url });
}

/** First and last row of [image] with a pixel that [isInk] accepts. */
function inkRows({ width, pixels }, isInk) {
  const rows = pixels.flatMap((pixel, index) => (isInk(pixel) ? [Math.floor(index / width)] : []));
  return rows.length === 0 ? null : { top: rows[0], bottom: rows[rows.length - 1] };
}

async function nodeBounds(client, backendDOMNodeId, box = "content") {
  const { model } = await client.send("DOM.getBoxModel", { backendNodeId: backendDOMNodeId });
  const quad = model[box] ?? model.border;
  const xs = quad.filter((_, index) => index % 2 === 0);
  const ys = quad.filter((_, index) => index % 2 === 1);
  const x = Math.min(...xs);
  const y = Math.min(...ys);
  return { x, y, width: Math.max(...xs) - x, height: Math.max(...ys) - y };
}

/**
 * The bounds of the node that [find] picks from [nodes] or a fresh snapshot. A node that is not there
 * is looked for again for [absentMillis], then the result is null. A node that Compose replaces before
 * its box is read is looked up again, by its exact role and name, for [timeoutMillis]; a node that does
 * not come back, or a box that still cannot be read, then stops the gate.
 */
// The map has a Favorites chip of its own, so of the controls of a name the rail item is the one nearest the
// start of the window.
async function railItemBounds(client, nodes, name) {
  const named = nodes.filter((node) => INTERACTIVE_ROLES.has(node.role) &&
    [name, ...STATE_SUFFIXES.map((state) => `${name} ${state}`)].includes(node.name.trim()));
  const bounds = [];
  for (const node of named) {
    const found = await findBounds(client, (snapshot) => snapshot.find((candidate) => candidate === node) ??
      snapshot.find((candidate) => candidate.role === node.role && candidate.name === node.name), { box: "border", nodes });
    if (found !== null) bounds.push(found);
  }
  return bounds.sort((first, second) => first.x - second.x)[0] ?? null;
}

async function findBounds(client, find, {
  box = "content",
  nodes,
  absentMillis = 2_000,
  timeoutMillis = config.browser.interactionTimeoutMillis,
} = {}) {
  const start = performance.now();
  let snapshot = nodes ?? await accessibilitySnapshot(client);
  let pick = find;
  let goneError;
  let goneName;
  for (;;) {
    const node = pick(snapshot);
    if (node?.backendDOMNodeId !== undefined) {
      try {
        return await nodeBounds(client, node.backendDOMNodeId, box);
      } catch (error) {
        if (!GONE_NODE.test(error?.message ?? "")) throw error;
        goneError = error;
        const { role, name } = node;
        goneName = `${role} "${name}"`;
        // First what [find] picks: a dialog can have buttons named like those of the dialog below it.
        pick = (candidates) => [find(candidates), ...candidates]
          .find((candidate) => candidate?.role === role && candidate.name === name);
      }
    }
    const waited = performance.now() - start;
    if (goneError === undefined) {
      if (waited > absentMillis) return null;
    } else if (waited > timeoutMillis) {
      throw new Error(`${goneName} was replaced and not found again within ${timeoutMillis} ms: ${goneError.message}`);
    }
    await delay(100);
    snapshot = await accessibilitySnapshot(client);
  }
}

/** The bounds of what [find] picks by [name], with a node that Compose replaces looked up again; it must be there. */
async function requiredBounds(client, name, find = findAccessibleControl, box = "content") {
  const bounds = await findBounds(client, (nodes) => find(nodes, name), { box });
  if (bounds === null) throw new Error(`${name} is not on the page`);
  return bounds;
}

/**
 * The value of [read] once the app has stopped changing it: after a resize, a drag or a new pane the
 * app lays out again in its own time, later on a busy machine. A reading counts once three in a row,
 * a quarter of a second apart, agree; after 8 seconds the last one counts, and the check that uses it
 * decides.
 */
async function settledReading(client, read, timeoutMillis = 8_000) {
  const start = performance.now();
  const deadline = start + timeoutMillis;
  let previous = JSON.stringify(await read());
  let agreeing = 1;
  while (performance.now() < deadline && agreeing < 3) {
    await delay(250);
    await waitForBrowserPaint(client);
    const current = JSON.stringify(await read());
    agreeing = current === previous ? agreeing + 1 : 1;
    previous = current;
  }
  const waited = Math.round(performance.now() - start);
  settledReadings.count++;
  settledReadings.totalMillis += waited;
  settledReadings.longestMillis = Math.max(settledReadings.longestMillis, waited);
  if (agreeing < 3) settledReadings.unsettled++;
  return previous === undefined ? undefined : JSON.parse(previous);
}

/**
 * Waits until the page has stopped laying out: the window size and the place of every element of the
 * app, also in shadow roots, stay the same. The insides of the map are left out: tiles and markers
 * move by themselves.
 */
function settleLayout(client) {
  return settledReading(client, () => evaluate(client, `(() => {
    const places = [innerWidth, innerHeight];
    const visit = (root) => {
      for (const element of root.querySelectorAll("*")) {
        if (element.parentElement?.closest(".maplibregl-map, .cloudbase-map-canvas")) continue;
        const { x, y, width, height } = element.getBoundingClientRect();
        places.push(x, y, width, height);
        if (element.shadowRoot) visit(element.shadowRoot);
      }
    };
    visit(document.body);
    return places.map(Math.round).join();
  })()`));
}

/** Gives the page a new window size and waits until it has seen it and laid out again. */
async function resizeWindow(client, { width, height, mobile }) {
  // Never shorter than the 700 ms the checks slept before.
  const earliest = performance.now() + 700;
  await client.send("Emulation.setDeviceMetricsOverride", { width, height, deviceScaleFactor: 1, mobile });
  await waitForExpression(
    client,
    `innerWidth === ${width} && innerHeight === ${height}`,
    config.browser.interactionTimeoutMillis,
    `window of ${width}x${height}`,
  );
  await settleLayout(client);
  await delay(Math.max(0, earliest - performance.now()));
}

/** Waits until the control, for example in a sheet that slides in, has stopped moving. */
async function waitForStillControl(client, name, timeoutMillis) {
  const deadline = performance.now() + timeoutMillis;
  let previous;
  while (performance.now() < deadline) {
    const remaining = () => Math.max(0, deadline - performance.now());
    await waitForAccessibleControl(client, name, remaining());
    const bounds = await findBounds(client, (snapshot) => findAccessibleControl(snapshot, name), {
      absentMillis: Math.min(2_000, remaining()),
      timeoutMillis: remaining(),
    });
    // A control that is gone is not still.
    const place = bounds === null ? undefined : JSON.stringify(bounds);
    if (place !== undefined && place === previous) return;
    previous = place;
    await delay(100);
  }
  throw new Error(`${name} did not stop moving within ${timeoutMillis} ms`);
}

/** Clicks what is on top at the control's place, unlike clickAccessibleControl, which calls click(). */
async function clickControlWithMouse(client, name, timeoutMillis) {
  await waitForAccessibleControl(client, name, timeoutMillis, `${name} control`);
  await waitForBrowserPaint(client);
  const bounds = await findBounds(client, (nodes) => findAccessibleControl(nodes, name), { timeoutMillis });
  if (bounds === null) throw new Error(`${name} control did not complete within ${timeoutMillis} ms`);
  await clickPoint(client, { x: bounds.x + bounds.width / 2, y: bounds.y + bounds.height / 2 });
}

/** The same in a list that has just opened: a click while it still moves in can miss it and close it. */
async function clickRestingControlWithMouse(client, name, timeoutMillis) {
  await waitForAccessibleControl(client, name, timeoutMillis, `${name} control`);
  const bounds = await settledReading(client, () => requiredBounds(client, name));
  await clickPoint(client, { x: bounds.x + bounds.width / 2, y: bounds.y + bounds.height / 2 });
}

async function clickPoint(client, { x, y }) {
  await client.send("Input.dispatchMouseEvent", { type: "mouseMoved", x, y });
  for (const type of ["mousePressed", "mouseReleased"]) {
    await client.send("Input.dispatchMouseEvent", { type, x, y, button: "left", clickCount: 1 });
  }
}

async function dragMouse(client, from, to) {
  const steps = 6;
  await client.send("Input.dispatchMouseEvent", { type: "mouseMoved", ...from });
  await client.send("Input.dispatchMouseEvent", { type: "mousePressed", ...from, button: "left", clickCount: 1 });
  for (let step = 1; step <= steps; step++) {
    await client.send("Input.dispatchMouseEvent", {
      type: "mouseMoved",
      x: from.x + ((to.x - from.x) * step) / steps,
      y: from.y + ((to.y - from.y) * step) / steps,
      button: "left",
      buttons: 1,
    });
    await waitForBrowserPaint(client);
  }
  // Rest before the release so the map does not glide on.
  await delay(300);
  await client.send("Input.dispatchMouseEvent", { type: "mouseReleased", ...to, button: "left", clickCount: 1 });
}

// Without a clip: the whole viewport.
async function capturePixels(client, clip) {
  const screenshot = await client.send("Page.captureScreenshot", {
    format: "png",
    fromSurface: true,
    captureBeyondViewport: false,
    ...(clip === undefined ? {} : { clip: { ...clip, scale: 1 } }),
  });
  return screenshot.data;
}

async function chartBounds(client, rendererName) {
  const bounds = await findBounds(client, (nodes) => findChart(nodes, rendererName));
  if (bounds === null) throw new Error(`No ${rendererName} chart`);
  return bounds;
}

/** The pixels of the shown chart, or of its left [width] pixels. */
async function captureChart(client, rendererName, width) {
  const bounds = await chartBounds(client, rendererName);
  return capturePixels(client, { ...bounds, width: width ?? bounds.width });
}

async function countDarkPixels(client, clip) {
  const { pixels } = await readPixels(client, clip);
  return pixels.filter((pixel) => Math.max(...pixel) < 110).length;
}

/** The screen inside [clip] as [red, green, blue] per pixel, row by row. */
async function readPixels(client, clip) {
  const png = await capturePixels(client, clip);
  return evaluate(client, `(async () => {
    const bytes = Uint8Array.from(atob(${JSON.stringify(png)}), (character) => character.charCodeAt(0));
    const image = await createImageBitmap(new Blob([bytes], { type: "image/png" }));
    const context = new OffscreenCanvas(image.width, image.height).getContext("2d");
    context.drawImage(image, 0, 0);
    const { data } = context.getImageData(0, 0, image.width, image.height);
    const pixels = [];
    for (let index = 0; index < data.length; index += 4) {
      pixels.push([data[index], data[index + 1], data[index + 2]]);
    }
    return { width: image.width, pixels };
  })()`);
}

async function waitForForecastReady(client, timeoutMillis, label) {
  return waitForAccessibility(
    client,
    isForecastReadyAccessibility,
    timeoutMillis,
    `${label} loaded UI`,
  );
}

function isForecastReadyAccessibility(nodes) {
  const hasModeControls = config.browser.forecastModes.every(
    (mode) => findAccessibleControl(nodes, mode.controlName) !== undefined,
  );
  // Help stands in the header, or in the model list where a single row needs its room.
  const hasModel = findAccessibleControl(nodes, "Forecast model:") !== undefined;
  const hasFavorite = ["Save favorite", "Edit favorite"].some(
    (name) => findAccessibleControl(nodes, name) !== undefined,
  );
  const hasCaption = nodes.some((node) => FORECAST_CAPTION.test(node.name.trim()));
  // A fresh forecast shows no age, so the caption is there before the data; a chart says when it has them.
  // Day chips would do too, but some arrangements show the chosen day only.
  const hasChart = config.browser.forecastModes.some(({ rendererName }) => findChart(nodes, rendererName) !== undefined);
  return hasModeControls && hasModel && hasFavorite && hasCaption && hasChart;
}

async function selectAndVerifyPreferences(client) {
  const results = [];
  for (const selection of config.browser.persistenceSelections) {
    let nodes = await accessibilitySnapshot(client);
    const before = findAccessibleControl(nodes, selection.controlName);
    const alreadyMatched = accessibleNodeMatchesState(before, selection.expectedState);
    if (!alreadyMatched) {
      await clickAccessibleControl(client, selection.controlName, config.browser.interactionTimeoutMillis);
      nodes = await waitForAccessibility(
        client,
        (snapshot) => accessibleControlHasExpectedState(snapshot, selection),
        config.browser.interactionTimeoutMillis,
        `${selection.id} preference selection`,
      );
    }
    const control = findAccessibleControl(nodes, selection.controlName);
    const result = {
      id: selection.id,
      controlName: selection.controlName,
      expectedState: selection.expectedState,
      changed: !alreadyMatched,
      matches: accessibleNodeMatchesState(control, selection.expectedState),
      state: describeAccessibleState(control),
    };
    check(
      `${selection.id} preference changes from the fresh-profile default`,
      result.changed,
      result.state,
    );
    check(`${selection.id} preference can be selected`, result.matches, result.state);
    results.push(result);
  }
  return results;
}

async function readPreferenceStates(client) {
  const nodes = await accessibilitySnapshot(client);
  return config.browser.persistenceSelections.map((selection) => {
    const control = findAccessibleControl(nodes, selection.controlName);
    return {
      id: selection.id,
      controlName: selection.controlName,
      expectedState: selection.expectedState,
      matches: accessibleNodeMatchesState(control, selection.expectedState),
      state: describeAccessibleState(control),
    };
  });
}

function accessibleControlHasExpectedState(nodes, selection) {
  return accessibleNodeMatchesState(
    findAccessibleControl(nodes, selection.controlName),
    selection.expectedState,
  );
}

function accessibleNodeMatchesState(node, expectedState) {
  if (!node) return false;
  const value = accessibleToggleValue(node);
  if (expectedState === "selected" || expectedState === "checked") return value === true;
  if (expectedState === "unselected" || expectedState === "unchecked") return value === false;
  throw new Error(`Unsupported accessible state in release-gate config: ${expectedState}`);
}

function accessibleToggleValue(node) {
  for (const property of ["checked", "selected", "pressed"]) {
    const value = node?.properties?.[property];
    if (value === true || value === "true") return true;
    if (value === false || value === "false") return false;
  }
  const accessibleText = `${node?.name ?? ""} ${node?.description ?? ""}`.toLowerCase();
  if (/\b(?:not selected|not checked|unchecked)\b/u.test(accessibleText)) return false;
  if (/\b(?:selected|checked)\b/u.test(accessibleText)) return true;
  return undefined;
}

function describeAccessibleState(node) {
  if (!node) return "control not found";
  const exposed = ["checked", "selected", "pressed"]
    .filter((property) => node.properties?.[property] !== undefined)
    .map((property) => `${property}=${node.properties[property]}`);
  if (exposed.length > 0) return exposed.join(", ");
  const fallback = accessibleToggleValue(node);
  return fallback === undefined ? "selection state not exposed" : `accessible-name state=${fallback}`;
}

// The Recent and Launch sites chips of the map open their sheets over the map. The launch sites are the
// nearest around the map center, numbered like their flags; a row shows the site with its card, and
// closing that card goes back to the sheet. Recent lists the site whose forecast was then opened from
// its card, and Clear empties it.
async function exercisePlacesSheets(client, apiMocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  // The chips carry the same names as the sheets: the subtitle and the empty text tell the sheets apart.
  const sheetOpen = (title) => (nodes) => nodes.some((node) => (title === "Launch sites" ?
    ["Near the map center", "Near you"] :
    ["Clear", "The places whose forecast you open appear here."]).includes(node.name.trim()));
  // An open sheet makes the map behind it inert.
  const waitSheetClosed = (label) => waitForExpression(
    client,
    `document.querySelector(".cloudbase-map-root")?.hasAttribute("inert") === false`,
    timeout,
    label,
  );
  // The map turns inert and the nodes of a sheet come and go at different times: a sheet counts as shown
  // only with both, and as gone only without either, so the nodes of a sheet just closed do not count.
  const waitSheetShown = async (title, label) => {
    await waitForExpression(
      client,
      `document.querySelector(".cloudbase-map-root")?.hasAttribute("inert") === true`,
      timeout,
      label,
    );
    await waitForAccessibility(client, sheetOpen(title), timeout, label);
  };
  const waitSheetGone = async (title, label) => {
    await waitSheetClosed(label);
    await waitForAccessibility(client, (nodes) => !sheetOpen(title)(nodes), timeout, label);
  };
  await clickAccessibleControl(client, "Launch sites", timeout);
  await waitForAccessibility(
    client,
    (nodes) => sheetOpen("Launch sites")(nodes) && nodes.some((node) => /^Add .+ to favorites$/u.test(node.name.trim())),
    timeout,
    "Launch sites sheet with rows",
  );
  // The sheet lays out its rows again as it comes in: a node read before that is no longer the row.
  await delay(500);
  const sitesNodes = await accessibilitySnapshot(client);
  const firstStar = sitesNodes.find((node) => /^Add .+ to favorites$/u.test(node.name.trim()));
  const firstSite = firstStar.name.trim().replace(/^Add /u, "").replace(/ to favorites$/u, "");
  const numbers = await evaluate(
    client,
    `[...document.querySelectorAll(".cloudbase-map-flag-number")].map((badge) => badge.textContent)`,
  );
  check("launch-site flags show the numbers of the sheet", numbers.includes("1"), numbers.join(","));
  const row = sitesNodes.find(
    (node) => INTERACTIVE_ROLES.has(node.role) && node.name.trim().startsWith(firstSite) && !node.name.includes("favorite"),
  );
  check("a launch site that is no favorite yet is a row of the sheet", row?.backendDOMNodeId !== undefined, firstSite);
  await clickBackendNode(client, row.backendDOMNodeId);
  await waitForExpression(
    client,
    `document.querySelector(".cloudbase-map-selection-label")?.textContent === ${JSON.stringify(firstSite)} &&
      document.querySelector(".cloudbase-map-selection-card")?.style.display === "flex"`,
    timeout,
    "card of the launch site of the sheet",
  );
  await waitSheetClosed("a row closes the sheet");
  check("a row of the sheet closes it", true);
  await evaluate(client, `document.querySelector(".cloudbase-map-selection-close").click()`);
  await waitForAccessibility(client, sheetOpen("Launch sites"), timeout, "Launch sites sheet back after the card");
  check("closing the card of a row opens the sheet again", true);
  await delay(500);

  // The forecast of a site, opened from the card of its row, makes it the newest recent place. The sites are the
  // small fixture or the live ones: a site beside the favorite would go by the name of the favorite.
  const siteRowOf = (nodes) => {
    const site = nodes.map((node) => /^Add (.+) to favorites$/u.exec(node.name.trim())?.[1])
      .find((name) => name !== undefined && !name.startsWith(MOCK_LOCATION.name.split(",")[0]));
    return site === undefined ? undefined : nodes.find((node) => INTERACTIVE_ROLES.has(node.role) &&
      node.name.trim().startsWith(site) && !node.name.includes("favorite"));
  };
  const siteRow = siteRowOf(
    await waitForAccessibility(client, (nodes) => siteRowOf(nodes) !== undefined, timeout, "row of a site"),
  );
  await clickBackendNode(client, siteRow.backendDOMNodeId);
  await waitSheetClosed("a row closes the sheet again");
  await waitForExpression(
    client,
    `document.querySelector(".cloudbase-map-selection-card")?.style.display === "flex"`,
    timeout,
    "card of the site of the sheet",
  );
  const recentName = await evaluate(client, `document.querySelector(".cloudbase-map-selection-label")?.textContent ?? ""`);
  // The settings above chose Best Effort, which the request names by leaving the model out.
  const { model, location } = apiMocks;
  apiMocks.model = null;
  apiMocks.location = null;
  await evaluate(client, `document.querySelector(".cloudbase-map-confirm").click()`);
  await waitForExpression(client, `location.hash.startsWith("#/forecast")`, timeout, "forecast of the launch site");
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast of the launch site");
  apiMocks.model = model;
  apiMocks.location = location;
  await clickAccessibleControl(client, "Open map", timeout);
  await waitForExpression(client, `location.hash.startsWith("#/map")`, timeout, "map again");

  await clickAccessibleControl(client, "Recent", timeout);
  const recentNodes = await waitForAccessibility(
    client,
    (nodes) => sheetOpen("Recent")(nodes) && findAccessibleControl(nodes, "Clear") !== undefined,
    timeout,
    "Recent sheet with places",
  );
  const newestName = recentNodes.find((node) => INTERACTIVE_ROLES.has(node.role) && node.name.includes(" · "))?.name.trim();
  check(
    "Recent lists the place whose forecast was opened first",
    newestName?.startsWith(`${recentName} `) === true,
    `${recentName}: ${newestName}`,
  );
  await clickAccessibleControl(client, "Clear", timeout);
  await waitForAccessibility(
    client,
    (nodes) => nodes.some((node) => node.name.trim() === "The places whose forecast you open appear here."),
    timeout,
    "Recent after Clear",
  );
  check("Clear empties the recent places", true);
  await clickAccessibleControl(client, "Close", timeout);
  await waitSheetGone("Recent", "Recent sheet closes");

  // Escape right after a click on a chip, while the page has not been clicked anywhere else: the chip is an
  // element of the page, so it would keep the keys from the sheet.
  for (const chip of ["Recent", "Launch sites"]) {
    await clickControlWithMouse(client, chip, timeout);
    await waitSheetShown(chip, `${chip} sheet opened by a mouse click on its chip`);
    await pressKey(client, "Escape", 27);
    const closed = await waitSheetGone(chip, `${chip} sheet after Escape`).then(() => true, () => false);
    check(`Escape closes the ${chip} sheet right after a click on its chip`, closed);
    if (!closed) {
      await clickAccessibleControl(client, "Close", timeout);
      await waitSheetGone(chip, `${chip} sheet after Close`);
    }
  }
}

async function waitForAccessibleControl(client, name, timeoutMillis, label = name) {
  const nodes = await waitForAccessibility(
    client,
    (snapshot) => findAccessibleControl(snapshot, name) !== undefined,
    timeoutMillis,
    label,
  );
  return findAccessibleControl(nodes, name);
}

async function clickAccessibleControl(client, name, timeoutMillis) {
  const node = await waitForAccessibleControl(client, name, timeoutMillis, `${name} control`);
  if (!node?.backendDOMNodeId) {
    throw new Error(`${name} is accessible but has no DOM node for interaction`);
  }
  await clickBackendNode(client, node.backendDOMNodeId);
}

function findAccessibleControl(nodes, name) {
  const controls = nodes.filter((node) => INTERACTIVE_ROLES.has(node.role));
  // A name with its state, such as "Forecast selected" in the rail, before others that only begin alike.
  return controls.find((node) => node.name.trim() === name) ??
    controls.find((node) => STATE_SUFFIXES.some((state) => node.name.trim() === `${name} ${state}`)) ??
    controls.find((node) => node.name.trim().startsWith(`${name} `));
}

function findAccessibleNode(nodes, name) {
  return nodes.find((node) => node.name.trim() === name);
}

// A chart is named by the weather of the shown day; the end of that text tells the four apart.
function findChart(nodes, rendererName) {
  return nodes.find((node) => node.name.trim().endsWith(rendererName));
}

function findAccessibleTextInput(nodes, name) {
  return nodes.find((node) => TEXT_INPUT_ROLES.has(node.role) && node.name.trim() === name);
}

async function clickBackendNode(client, backendDOMNodeId) {
  const resolved = await client.send("DOM.resolveNode", { backendNodeId: backendDOMNodeId });
  const objectId = resolved.object?.objectId;
  if (objectId) {
    try {
      const result = await client.send("Runtime.callFunctionOn", {
        objectId,
        functionDeclaration: `function () {
          if (this.disabled) throw new Error("Control is disabled");
          this.click();
        }`,
      });
      if (!result.exceptionDetails) return;
    } finally {
      await client.send("Runtime.releaseObject", { objectId });
    }
  }

  try {
    await client.send("DOM.scrollIntoViewIfNeeded", { backendNodeId: backendDOMNodeId });
    const { model } = await client.send("DOM.getBoxModel", { backendNodeId: backendDOMNodeId });
    const quad = model.content ?? model.border;
    const xs = quad.filter((_, index) => index % 2 === 0);
    const ys = quad.filter((_, index) => index % 2 === 1);
    const x = (Math.min(...xs) + Math.max(...xs)) / 2;
    const y = (Math.min(...ys) + Math.max(...ys)) / 2;
    await client.send("Input.dispatchMouseEvent", { type: "mouseMoved", x, y });
    await client.send("Input.dispatchMouseEvent", {
      type: "mousePressed",
      x,
      y,
      button: "left",
      clickCount: 1,
    });
    await client.send("Input.dispatchMouseEvent", {
      type: "mouseReleased",
      x,
      y,
      button: "left",
      clickCount: 1,
    });
  } catch (pointerError) {
    throw new Error(`Could not activate accessible DOM node: ${pointerError}`);
  }
}

async function waitForBrowserPaint(client) {
  await evaluate(
    client,
    "new Promise((resolve) => requestAnimationFrame(() => requestAnimationFrame(resolve)))",
  );
}

async function captureRendererVisualMetrics(client, rendererName) {
  const bounds = await chartBounds(client, rendererName);
  const layoutMetrics = await client.send("Page.getLayoutMetrics");
  const viewport = layoutMetrics.cssVisualViewport ?? layoutMetrics.visualViewport;
  const viewportLeft = viewport.pageX ?? 0;
  const viewportTop = viewport.pageY ?? 0;
  const viewportRight = viewportLeft + viewport.clientWidth;
  const viewportBottom = viewportTop + viewport.clientHeight;
  const left = Math.max(bounds.x, viewportLeft);
  const top = Math.max(bounds.y, viewportTop);
  const right = Math.min(bounds.x + bounds.width, viewportRight);
  const bottom = Math.min(bounds.y + bounds.height, viewportBottom);
  const width = right - left;
  const height = bottom - top;
  if (width <= 0 || height <= 0) {
    throw new Error(`Chart renderer is outside the visual viewport: ${width}x${height}`);
  }

  const screenshot = await client.send("Page.captureScreenshot", {
    format: "png",
    fromSurface: true,
    captureBeyondViewport: false,
    clip: { x: left, y: top, width, height, scale: 1 },
  });
  const measured = { base64Png: screenshot.data, cssWidth: width };
  const pixels = await evaluate(client, `(${measureChartPixels})(${JSON.stringify(measured)})`);
  return {
    bounds: { x: left, y: top, width, height },
    ...pixels,
  };
}

function hashFingerprint(fingerprint) {
  let hash = 2166136261;
  for (const value of fingerprint) {
    hash ^= value;
    hash = Math.imul(hash, 16777619);
  }
  return (hash >>> 0).toString(16).padStart(8, "0");
}

function formatRatio(value) {
  return `${(value * 100).toFixed(1)}%`;
}

async function waitForAccessibility(client, predicate, timeoutMillis, label) {
  const deadline = performance.now() + timeoutMillis;
  while (performance.now() < deadline) {
    const nodes = await accessibilitySnapshot(client);
    if (predicate(nodes)) return nodes;
    await delay(100);
  }
  throw new Error(`${label} did not complete within ${timeoutMillis} ms`);
}

async function accessibilityContainsName(client, name) {
  const nodes = await accessibilitySnapshot(client);
  return nodes.some((node) => node.name.trim() === name);
}

async function localStorageHas(client, key) {
  return evaluate(client, `localStorage.getItem(${JSON.stringify(key)}) !== null`);
}

async function reloadCurrentPage(client) {
  await evaluate(client, "window.__cloudbaseReleaseGateReloadMarker = true");
  await client.send("Page.reload", { ignoreCache: true });
  await waitForExpression(
    client,
    `document.readyState === "complete" &&
      window.__cloudbaseReleaseGateReloadMarker === undefined &&
      document.querySelector("#cloudbase-app")?.childElementCount > 0`,
    config.browser.forecastReadyTimeoutMillis,
    "application reload",
  );
}

function isCompleteForecastHash(hash, location) {
  const marker = hash.indexOf("?");
  if (marker < 0) return false;
  // Forecasts now encode to "#/forecast?…"; legacy share links used the bare "#/?…" form.
  const prefix = hash.slice(0, marker);
  if (prefix !== "#/forecast" && prefix !== "#/") return false;
  const parameters = new URLSearchParams(hash.substring(marker + 1));
  const latitude = Number(parameters.get("lat"));
  const longitude = Number(parameters.get("lon"));
  return Math.abs(latitude - location.latitude) < 0.000001 &&
    Math.abs(longitude - location.longitude) < 0.000001 &&
    parameters.get("name") === location.name &&
    ["model", "view"].every((name) => parameters.has(name)) &&
    (parameters.has("day") || parameters.has("date"));
}

async function startStaticServer() {
  const basePath = normalizeBasePath(config.basePath);
  const gzipCache = new Map();
  const staticServer = createServer((request, response) => {
    try {
      const url = new URL(request.url ?? "/", "http://127.0.0.1");
      if (!url.pathname.startsWith(basePath)) {
        response.writeHead(404).end("Not found");
        return;
      }
      // Like GitHub Pages, a folder answers with its index.html.
      const relativePath = decodeURIComponent(url.pathname.slice(basePath.length)).replace(/(^|\/)$/u, "$1index.html");
      const file = resolve(distDirectory, relativePath);
      if (!isInside(distDirectory, file) || !existsSync(file) || !statSync(file).isFile()) {
        response.writeHead(404).end("Not found");
        return;
      }

      const raw = readFileSync(file);
      const supportsGzip = request.headers["accept-encoding"]?.includes("gzip") === true;
      const shouldCompress = supportsGzip && COMPRESSIBLE_EXTENSIONS.has(extname(file));
      const body = shouldCompress
        ? gzipCache.get(file) ?? gzipCache.set(file, gzipSync(raw, { level: 9 })).get(file)
        : raw;
      transfers.push({
        path: toPosix(relative(distDirectory, file)),
        bytes: raw.length,
        gzipBytes: shouldCompress ? body.length : raw.length,
      });
      response.writeHead(200, {
        "Cache-Control": "no-store",
        "Content-Type": contentType(file),
        "Content-Length": body.length,
        ...(shouldCompress ? { "Content-Encoding": "gzip", "Vary": "Accept-Encoding" } : {}),
      });
      response.end(body);
    } catch (error) {
      response.writeHead(500).end("Internal server error");
      console.error(error);
    }
  });
  await new Promise((resolveListen, reject) => {
    staticServer.once("error", reject);
    staticServer.listen(0, "127.0.0.1", resolveListen);
  });
  return { server: staticServer, port: staticServer.address().port };
}

async function launchChrome(extraArguments = []) {
  const executable = findChrome();
  const profile = mkdtempSync(join(tmpdir(), "cloudbase-web-gate-"));
  const args = [
    "--headless=new",
    "--no-sandbox",
    "--disable-dev-shm-usage",
    "--no-first-run",
    "--no-default-browser-check",
    // This disposable test profile must not wait for an unavailable desktop keyring to open cookies.
    "--password-store=basic",
    "--enable-unsafe-swiftshader",
    "--use-gl=angle",
    "--use-angle=swiftshader",
    ...extraArguments,
    "--remote-debugging-port=0",
    `--user-data-dir=${profile}`,
    "about:blank",
  ];
  const process = spawn(executable, args, { stdio: ["ignore", "ignore", "pipe"] });
  const debuggerUrl = await new Promise((resolveUrl, reject) => {
    const timeout = setTimeout(() => reject(new Error("Timed out waiting for Chromium DevTools")), 15_000);
    let stderr = "";
    process.stderr.setEncoding("utf8");
    process.stderr.on("data", (chunk) => {
      stderr += chunk;
      const match = stderr.match(/DevTools listening on (ws:\/\/[^\s]+)/u);
      if (match) {
        clearTimeout(timeout);
        resolveUrl(match[1]);
      }
    });
    process.once("exit", (code) => {
      clearTimeout(timeout);
      reject(new Error(`Chromium exited before DevTools was ready (exit ${code})`));
    });
  });
  return { process, debuggerUrl, profileDirectory: profile };
}

async function stopChrome(chromeProcess) {
  if (chromeProcess.exitCode !== null) return;
  const exited = new Promise((resolveExit) => chromeProcess.once("exit", resolveExit));
  chromeProcess.kill("SIGTERM");
  await Promise.race([exited, delay(2000)]);
  if (chromeProcess.exitCode === null) chromeProcess.kill("SIGKILL");
}

function findChrome() {
  const candidates = [
    process.env.CHROME_BIN,
    process.env.CHROMIUM_PATH,
    "/usr/bin/google-chrome",
    "/usr/bin/google-chrome-stable",
    "/usr/bin/chromium",
    "/usr/bin/chromium-browser",
  ].filter(Boolean);
  const executable = candidates.find(existsSync);
  if (!executable) {
    throw new Error("Chromium was not found. Set CHROME_BIN to a Chrome or Chromium executable.");
  }
  return executable;
}

async function createPage(debuggerUrl, url) {
  const endpoint = new URL(debuggerUrl);
  const response = await fetch(
    `http://${endpoint.host}/json/new?${encodeURIComponent(url)}`,
    { method: "PUT" },
  );
  if (!response.ok) throw new Error(`Could not create Chromium page: HTTP ${response.status}`);
  return (await response.json()).webSocketDebuggerUrl;
}

async function evaluate(client, expression) {
  const result = await client.send("Runtime.evaluate", {
    expression,
    awaitPromise: true,
    returnByValue: true,
  });
  if (result.exceptionDetails) {
    throw new Error(result.exceptionDetails.text ?? `Evaluation failed: ${expression}`);
  }
  return result.result.value;
}

async function waitForExpression(client, expression, timeoutMillis, label) {
  const deadline = performance.now() + timeoutMillis;
  let lastError;
  while (performance.now() < deadline) {
    try {
      if (await evaluate(client, `Boolean(${expression})`)) return;
    } catch (error) {
      lastError = error;
    }
    await delay(100);
  }
  const detail = lastError instanceof Error ? `: ${lastError.message}` : "";
  throw new Error(`${label} did not complete within ${timeoutMillis} ms${detail}`);
}

async function accessibilitySnapshot(client) {
  const result = await client.send("Accessibility.getFullAXTree");
  return result.nodes
    .filter((node) => !node.ignored)
    .map((node) => ({
      role: node.role?.value ?? "",
      name: node.name?.value ?? "",
      value: String(node.value?.value ?? ""),
      description: node.description?.value ?? "",
      properties: Object.fromEntries(
        (node.properties ?? []).map((property) => [property.name, property.value?.value]),
      ),
      backendDOMNodeId: node.backendDOMNodeId,
    }));
}

async function exerciseTextInput(client, backendDOMNodeId, text) {
  await client.send("DOM.focus", { backendNodeId: backendDOMNodeId });
  await client.send("Input.dispatchKeyEvent", {
    type: "keyDown",
    key: "a",
    code: "KeyA",
    modifiers: 2,
    commands: ["selectAll"],
  });
  await client.send("Input.dispatchKeyEvent", {
    type: "keyUp",
    key: "a",
    code: "KeyA",
    modifiers: 2,
  });
  await client.send("Input.dispatchKeyEvent", { type: "keyDown", key: "Backspace", code: "Backspace", windowsVirtualKeyCode: 8 });
  await client.send("Input.dispatchKeyEvent", { type: "keyUp", key: "Backspace", code: "Backspace" });
  await client.send("Input.insertText", { text });
  await delay(200);
}

function normalizeBasePath(path) {
  return `/${String(path).trim().replace(/^\/+|\/+$/gu, "")}/`;
}

function isInside(parent, child) {
  const path = relative(parent, child);
  return path !== ".." && !path.startsWith(`..${sep}`) && !isAbsolute(path);
}

function transferMatchesMapLibre(transfer, pathPattern, contentMarkers) {
  if (pathPattern.test(transfer.path)) return true;
  if (extname(transfer.path) !== ".js") return false;
  const file = resolve(distDirectory, transfer.path);
  if (!isInside(distDirectory, file) || !existsSync(file)) return false;
  const contents = readFileSync(file, "utf8");
  return contentMarkers.some((marker) => contents.includes(marker));
}

function check(label, passed, detail = "") {
  console.log(`${passed ? "PASS" : "FAIL"}  ${label}${detail ? ` (${detail})` : ""}`);
  if (!passed) failures.push(`${label}${detail ? `: ${detail}` : ""}`);
}

/** Polls the asserted value itself, so that a slow machine does not fail the check; see "Assert transitions". */
async function checkEventually(label, read, accept, timeoutMillis = config.browser.interactionTimeoutMillis) {
  const deadline = performance.now() + timeoutMillis;
  let value = await read();
  while (!accept(value) && performance.now() < deadline) {
    await delay(100);
    value = await read();
  }
  // A screenshot is too long to print.
  const detail = typeof value === "string" ? value : JSON.stringify(value) ?? "";
  check(label, Boolean(accept(value)), detail.length > 500 ? "" : detail);
}

function contentType(file) {
  return CONTENT_TYPES.get(extname(file)) ?? "application/octet-stream";
}

function sum(values) {
  return values.reduce((total, value) => total + value, 0);
}

function formatBytes(bytes) {
  if (bytes < 1000) return `${bytes} B`;
  if (bytes < 1_000_000) return `${(bytes / 1000).toFixed(1)} kB`;
  return `${(bytes / 1_000_000).toFixed(2)} MB`;
}

function toPosix(path) {
  return path.split(sep).join("/");
}

function delay(milliseconds) {
  return new Promise((resolveDelay) => setTimeout(resolveDelay, milliseconds));
}

async function waitForTransferQuiet(quietMillis = 500, timeoutMillis = 5000) {
  const deadline = performance.now() + timeoutMillis;
  let previousCount = transfers.length;
  let quietSince = performance.now();
  while (performance.now() < deadline) {
    await delay(100);
    if (transfers.length !== previousCount) {
      previousCount = transfers.length;
      quietSince = performance.now();
    }
    if (performance.now() - quietSince >= quietMillis) return;
  }
  throw new Error(`Static asset transfers did not become quiet within ${timeoutMillis} ms`);
}
