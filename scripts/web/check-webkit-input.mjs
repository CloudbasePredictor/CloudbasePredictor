#!/usr/bin/env node

import { createServer } from "node:http";
import { existsSync, mkdirSync, readFileSync, statSync, writeFileSync } from "node:fs";
import { dirname, extname, isAbsolute, relative, resolve, sep } from "node:path";
import { fileURLToPath } from "node:url";
import { devices, webkit } from "playwright";
import { fingerprintDifferenceRatio, isChartDrawn, measureChartPixels } from "./chart-pixels.mjs";
import { foehnPressureBody, forecastFixtureForToday, isFoehnPressureRequest } from "./forecast-fixture.mjs";

const repositoryRoot = resolve(dirname(fileURLToPath(import.meta.url)), "../..");
const configPath = resolve(repositoryRoot, process.argv[2] ?? "config/web-release-gates.json");
const config = JSON.parse(readFileSync(configPath, "utf8"));
const distDirectory = resolveFromRepository(config.distDirectory);
const reportPath = resolve(
  repositoryRoot,
  process.env.WEB_RELEASE_REPORT_DIR ?? "webApp/build/reports/release-gates",
  "webkit-input.json",
);
const forecastFixturePath = resolve(
  repositoryRoot,
  "app/src/main/assets/simulated/brauneck_icon_seamless_20260418.json",
);
const terrainHeightsBody = readFileSync(
  resolve(repositoryRoot, "app/src/main/assets/simulated/brauneck_terrain_heights.json"),
  "utf8",
);
const DEVICE_NAME = "iPhone 15";
const POLL_INTERVAL_MILLIS = 100;
const TEXT_INPUT_PROBE = "Brauneck";
const MOCK_LOCATION = Object.freeze({
  name: "Brauneck, Bavaria, Germany",
  latitude: 47.6631,
  longitude: 11.5217,
});
const TYPED_COORDINATES = `${MOCK_LOCATION.latitude}, ${MOCK_LOCATION.longitude}`;
const FAVORITES_STORAGE_KEY = "cbp.kmp.favorites";
const MODEL_RUN_PATH = /^\/data\/([a-z0-9_]+)\/static\/meta\.json$/u;
// WebKit exposes the help as one text, so the row is found inside it: the label, a time and the member.
const MODEL_RUN_ROW = /Model run - [^()]+ \(ICON D2\)/u;
const CONTENT_TYPES = new Map([
  [".css", "text/css; charset=utf-8"],
  [".html", "text/html; charset=utf-8"],
  [".ico", "image/x-icon"],
  [".js", "text/javascript; charset=utf-8"],
  [".json", "application/json; charset=utf-8"],
  [".mjs", "text/javascript; charset=utf-8"],
  [".png", "image/png"],
  [".svg", "image/svg+xml"],
  [".wasm", "application/wasm"],
  [".webmanifest", "application/manifest+json; charset=utf-8"],
]);

const checks = [];
const failures = [];
const runtimeErrors = [];
const consoleErrors = [];
const apiState = {
  forecastRequests: [],
  modelRunPaths: [],
  failures: [],
};
let browser;
let context;
let server;
let browserVersion = null;
let baseUrl = null;
let userAgent = null;
let deviceHasTouch = null;
let maxTouchPoints = null;
let touchEvents = [];
let inputEvents = [];
let typedValue = null;
let typedCoordinates = null;
let savedFavorites = null;
let forecastViews = null;

try {
  assertRequiredInputs();
  const staticServer = await startStaticServer();
  server = staticServer.server;
  baseUrl = `http://127.0.0.1:${staticServer.port}${normalizeBasePath(config.basePath)}`;

  const device = devices[DEVICE_NAME];
  if (!device) throw new Error(`Playwright does not define the ${DEVICE_NAME} device profile`);
  browser = await webkit.launch({ headless: true });
  browserVersion = browser.version();
  context = await browser.newContext({
    ...device,
    locale: "en-US",
    serviceWorkers: "block",
    timezoneId: "Europe/Berlin",
  });
  await installDeterministicRoutes(context);

  const page = await context.newPage();
  page.on("pageerror", (error) => runtimeErrors.push(error.stack ?? error.message));
  page.on("crash", () => runtimeErrors.push("The WebKit page crashed"));
  page.on("console", (message) => {
    if (message.type() === "error") consoleErrors.push(message.text());
  });

  const shareableHash = "#/?lat=47.6631&lon=11.5217&name=Release%20Gate&model=icon_seamless&view=thermic&day=0&hour=12";
  await page.goto(`${baseUrl}${shareableHash}`, {
    waitUntil: "load",
    timeout: config.browser.forecastReadyTimeoutMillis,
  });
  userAgent = await page.evaluate(() => navigator.userAgent);
  deviceHasTouch = device.hasTouch === true;
  maxTouchPoints = await page.evaluate(() => navigator.maxTouchPoints);
  check(
    "Mobile Safari device profile is active",
    /AppleWebKit/u.test(userAgent) && /Mobile/u.test(userAgent) && /Safari/u.test(userAgent),
    userAgent,
  );
  check(
    "Mobile Safari device profile requests touch input",
    deviceHasTouch,
    `hasTouch=${String(device.hasTouch)}`,
  );

  forecastViews = await exerciseForecastViews(page);
  await exerciseModelRunHelp(page);

  const mapControl = page.getByRole("button", { name: "Open map", exact: true });
  await mapControl.waitFor({
    state: "attached",
    timeout: config.browser.forecastReadyTimeoutMillis,
  });
  await mapControl.evaluate((element) => element.click());

  // The manual-add form is the map's only text input. It is a native DOM input layered over the
  // Skiko canvas, which is exactly the combination Mobile Safari has historically broken.
  const addPoint = page.locator(".cloudbase-map-add-point");
  await addPoint.waitFor({
    state: "visible",
    timeout: config.browser.mapMountTimeoutMillis,
  });
  await addPoint.tap();

  const nameInput = page.locator('[data-testid="manual-favorite-name"]');
  const coordinatesInput = page.locator('[data-testid="manual-favorite-coordinates"]');
  await nameInput.waitFor({
    state: "visible",
    timeout: config.browser.interactionTimeoutMillis,
  });
  check("native manual-favorite inputs are visible", await nameInput.isVisible() && await coordinatesInput.isVisible());
  check(
    "manual-favorite inputs have accessible names",
    (await nameInput.getAttribute("aria-label")) === "Favorite name" &&
      (await coordinatesInput.getAttribute("aria-label")) === "Coordinates",
  );

  await nameInput.evaluate((element) => {
    globalThis.__cloudbaseWebKitInputEvents = [];
    globalThis.__cloudbaseWebKitTouchEvents = [];
    for (const type of ["beforeinput", "input", "keydown", "keyup", "change"]) {
      element.addEventListener(type, () => globalThis.__cloudbaseWebKitInputEvents.push(type));
    }
    for (const type of ["touchstart", "touchend", "pointerdown", "pointerup"]) {
      element.addEventListener(type, (event) => {
        globalThis.__cloudbaseWebKitTouchEvents.push({
          type,
          pointerType: event.pointerType ?? null,
        });
      });
    }
  });
  await nameInput.tap();
  touchEvents = await page.evaluate(() => globalThis.__cloudbaseWebKitTouchEvents ?? []);
  check(
    "touch activation dispatches touch input events",
    touchEvents.some((event) => event.type === "touchstart" || event.pointerType === "touch"),
    JSON.stringify(touchEvents),
  );
  check(
    "touch activation focuses the manual-favorite name input",
    await nameInput.evaluate((element) => document.activeElement === element),
  );
  await nameInput.pressSequentially(TEXT_INPUT_PROBE, { delay: 30 });
  typedValue = await nameInput.inputValue();
  inputEvents = await page.evaluate(() => globalThis.__cloudbaseWebKitInputEvents ?? []);
  check("manual-favorite input accepts WebKit keyboard input", typedValue === TEXT_INPUT_PROBE, typedValue);
  check("WebKit dispatches input events", inputEvents.includes("input"), inputEvents.join(", "));

  await coordinatesInput.tap();
  await coordinatesInput.pressSequentially(TYPED_COORDINATES, { delay: 30 });
  typedCoordinates = await coordinatesInput.inputValue();
  check("manual-favorite coordinates accept WebKit keyboard input", typedCoordinates === TYPED_COORDINATES, typedCoordinates);

  // Saving proves the typed text reached Kotlin: the coordinates are parsed in :shared and the
  // favorite is written to durable storage, which is what a real Safari user would get.
  //
  // Assert the transition, never the end state. An earlier revision waited for the map selection
  // card to become visible and then read its label -- but the deep link had already opened that
  // card, so the wait returned immediately and the read raced Kotlin's state update. It passed or
  // failed depending on machine speed, and when it landed in the deploy workflow it skipped the
  // Pages deploy without turning any commit red. So: prove the value is absent, act, then poll for
  // it.
  const storageBeforeSave = await readFavorites(page);
  check(
    "durable storage has no probe favorite before saving",
    !storageBeforeSave.includes(TEXT_INPUT_PROBE),
    storageBeforeSave,
  );

  await page.locator(".cloudbase-map-manual-save").tap();
  await checkEventually(
    "manual-favorite form closes on save",
    async () => {
      const display = await page
        .locator(".cloudbase-map-manual-form")
        .evaluate((element) => element.style.display);
      const validationError = (await page.locator(".cloudbase-map-manual-error").textContent())?.trim() ?? "";
      return { passed: display === "none", detail: validationError || `display=${display}` };
    },
    config.browser.interactionTimeoutMillis,
  );
  // onAddFavorite suspends into the Kotlin favorite store, so the localStorage write lands after
  // the form hides. Poll storage itself instead of treating the closed form as a proxy for it.
  await checkEventually(
    "typed favorite is parsed and written to durable storage",
    async () => {
      savedFavorites = await readFavorites(page);
      return {
        passed:
          savedFavorites.includes(TEXT_INPUT_PROBE) &&
          savedFavorites.includes(String(MOCK_LOCATION.latitude)),
        detail: savedFavorites,
      };
    },
    config.browser.interactionTimeoutMillis,
  );
  // The first save tells where favorites are stored. An iPhone has no use for the Android app.
  const noticeControl = (name) => page.getByRole("button", { name, exact: true });
  await checkEventually(
    "storage notice follows the first saved favorite",
    async () => ({ passed: await noticeControl("OK").count() === 1 }),
    config.browser.interactionTimeoutMillis,
  );
  check(
    "storage notice offers no Android app on an iPhone",
    await noticeControl("Get the Android app").count() === 0,
  );
  check("deterministic API routes have no contract failures", apiState.failures.length === 0, apiState.failures.join("; "));
  check("WebKit journey has no uncaught runtime errors", runtimeErrors.length === 0, runtimeErrors.join("; "));
} catch (error) {
  const message = error instanceof Error ? error.stack ?? error.message : String(error);
  failures.push(message);
  console.error(message);
} finally {
  if (context) await context.close().catch(() => undefined);
  if (browser) await browser.close().catch(() => undefined);
  if (server) await new Promise((resolveClose) => server.close(resolveClose));

  const report = {
    schemaVersion: 1,
    config: toPosix(relative(repositoryRoot, configPath)),
    engine: "webkit",
    browserVersion,
    device: DEVICE_NAME,
    baseUrl,
    userAgent,
    touch: {
      deviceHasTouch,
      maxTouchPoints,
      events: touchEvents,
    },
    input: {
      probe: TEXT_INPUT_PROBE,
      typedValue,
      typedCoordinates,
      events: inputEvents,
      savedFavorites,
    },
    forecastViews,
    api: apiState,
    runtimeErrors,
    consoleErrors,
    checks,
    passed: failures.length === 0,
    failures,
  };
  mkdirSync(dirname(reportPath), { recursive: true });
  writeFileSync(reportPath, `${JSON.stringify(report, null, 2)}\n`);
  console.log(`WebKit input report: ${toPosix(relative(repositoryRoot, reportPath))}`);
  if (failures.length > 0) {
    console.error(`WebKit mobile-input release gate failed with ${failures.length} failure(s).`);
    process.exitCode = 1;
  } else {
    console.log(`WebKit mobile-input release gate passed (${browserVersion}, ${DEVICE_NAME}).`);
  }
}

// The forecast link opens on Thermic, so the charts of the other views are absent until their buttons
// are tapped. A chart counts as shown when it alone is on the page, its picture is not blank and,
// after a tap, not that of the view before.
async function exerciseForecastViews(page) {
  const modes = config.browser.forecastModes;
  const linked = modes.find(({ routeValue }) => routeValue === "thermic");
  const results = [];
  let previous = null;
  for (const mode of [linked, ...modes.filter((candidate) => candidate !== linked)]) {
    if (mode !== linked) {
      check(`${mode.controlName} chart is absent before its button is tapped`, await findChart(page, mode).count() === 0);
      const control = await page.getByRole("button", { name: `${mode.controlName} not selected`, exact: true }).boundingBox();
      await page.touchscreen.tap(control.x + control.width / 2, control.y + control.height / 2);
    }
    let shown = null;
    await checkEventually(
      `${mode.controlName} view draws its chart`,
      async () => {
        shown = await readChart(page, mode, previous);
        return { passed: shown.isDrawn, detail: shown.detail };
      },
      config.browser.forecastReadyTimeoutMillis,
    );
    results.push({ view: mode.routeValue, detail: shown?.detail });
    previous = shown?.fingerprint ?? previous;
  }
  return results;
}

// The forecast asked for the ICON D2 run, and the help names that run with the member of ICON
// Seamless at Brauneck.
async function exerciseModelRunHelp(page) {
  check(
    "the forecast download asks for the ICON D2 run",
    apiState.modelRunPaths.length > 0 && apiState.modelRunPaths.every((path) => path === "dwd_icon_d2"),
    apiState.modelRunPaths.join(", "),
  );
  const tapButton = async (name) => {
    const bounds = await page.getByRole("button", { name, exact: true }).boundingBox();
    await page.touchscreen.tap(bounds.x + bounds.width / 2, bounds.y + bounds.height / 2);
  };
  await tapButton("Open forecast help");
  const runRow = page.getByText(MODEL_RUN_ROW).or(page.getByLabel(MODEL_RUN_ROW));
  await checkEventually(
    "the help names the model run with its member",
    async () => ({ passed: await runRow.count() > 0, detail: `${await runRow.count()} rows` }),
    config.browser.interactionTimeoutMillis,
  );
  await tapButton("Close");
}

async function readChart(page, mode, previousFingerprint) {
  // The previous chart fades out, so both are there for a moment.
  const names = [];
  for (const candidate of config.browser.forecastModes) {
    if (await findChart(page, candidate).count() > 0) names.push(candidate.controlName);
  }
  if (names.join() !== mode.controlName) return { isDrawn: false, detail: `charts on the page: ${names.join(", ") || "none"}` };
  const visualConfig = config.browser.chartVisual;
  const clip = await findChart(page, mode).boundingBox();
  const base64Png = (await page.screenshot({ clip })).toString("base64");
  const metrics = await page.evaluate(measureChartPixels, {
    base64Png,
    cssWidth: clip.width,
  });
  const difference = previousFingerprint === null ? 1 : fingerprintDifferenceRatio(metrics.fingerprint, previousFingerprint);
  const percent = (ratio) => `${(ratio * 100).toFixed(1)}%`;
  return {
    isDrawn: clip.width >= visualConfig.minimumWidthCssPixels &&
      clip.height >= visualConfig.minimumHeightCssPixels &&
      isChartDrawn(metrics, visualConfig) &&
      difference >= visualConfig.minimumPairwiseFingerprintDifferenceRatio,
    detail: `${clip.width}x${clip.height}, ${metrics.uniqueQuantizedColors} colors, ` +
      `${percent(metrics.nonDominantPixelRatio)} non-dominant, ${percent(metrics.edgePixelRatio)} edges, ` +
      `${percent(difference)} changed`,
    fingerprint: metrics.fingerprint,
  };
}

/** The chart of [mode]: its name ends with a text of its own, after the weather of the shown day. */
function findChart(page, mode) {
  return page.locator(`[aria-label$=${JSON.stringify(mode.rendererName)}]`);
}

function assertRequiredInputs() {
  const indexPath = resolve(distDirectory, "index.html");
  if (!existsSync(indexPath)) {
    throw new Error(`Production index does not exist: ${relative(repositoryRoot, indexPath)}`);
  }
  if (!existsSync(forecastFixturePath)) {
    throw new Error(`Forecast fixture does not exist: ${relative(repositoryRoot, forecastFixturePath)}`);
  }
}

async function installDeterministicRoutes(browserContext) {
  const forecastBody = forecastFixtureForToday(forecastFixturePath);

  await browserContext.route("https://api.open-meteo.com/**", async (route) => {
    const request = route.request();
    const url = new URL(request.url());
    const method = request.method();
    if (method !== "GET" && method !== "OPTIONS") {
      apiState.failures.push(`Unexpected forecast method: ${method}`);
    }
    if (url.pathname === "/v1/elevation") {
      await fulfillJson(route, method === "OPTIONS" ? "{}" : terrainHeightsBody);
      return;
    }
    // The forecast near the Alps also asks for the foehn pressure; it is no forecast request.
    if (isFoehnPressureRequest(url)) {
      await fulfillJson(route, method === "OPTIONS" ? "{}" : foehnPressureBody(url));
      return;
    }
    const modelRunPath = url.pathname.match(MODEL_RUN_PATH);
    if (modelRunPath !== null) {
      await fulfillModelRun(route, method, modelRunPath[1]);
      return;
    }
    if (url.pathname !== "/v1/forecast") {
      apiState.failures.push(`Unexpected forecast endpoint: ${url.pathname}`);
    }
    if (method === "GET") {
      apiState.forecastRequests.push({
        latitude: url.searchParams.get("latitude"),
        longitude: url.searchParams.get("longitude"),
        model: url.searchParams.get("models"),
      });
    }
    await fulfillJson(route, method === "OPTIONS" ? "{}" : forecastBody());
  });

  await browserContext.route("https://tiles.openfreemap.org/styles/liberty**", async (route) => {
    await fulfillJson(route, JSON.stringify({ version: 8, sources: {}, layers: [] }));
  });
}

// Like Open-Meteo, the file names the latest run, which came 90 minutes after it started and half an
// hour ago. Playwright's WebKit cannot fulfill a redirect, so the 307 from the DWD paths to their
// native grid is checked only by the Chromium gate; here the first path answers directly.
async function fulfillModelRun(route, method, metaPath) {
  if (method === "GET") apiState.modelRunPaths.push(metaPath);
  const availableAt = Math.floor(Date.now() / 1_000) - 30 * 60;
  await fulfillJson(route, method === "OPTIONS" ? "{}" : JSON.stringify({
    last_run_initialisation_time: availableAt - 90 * 60,
    last_run_availability_time: availableAt,
    last_run_modification_time: availableAt,
    update_interval_seconds: 3 * 3_600,
    temporal_resolution_seconds: 3_600,
  }));
}

async function fulfillJson(route, body) {
  await route.fulfill({
    status: 200,
    body,
    headers: {
      "Access-Control-Allow-Headers": "*",
      "Access-Control-Allow-Methods": "GET, OPTIONS",
      "Access-Control-Allow-Origin": "*",
      "Cache-Control": "no-store",
      "Content-Type": "application/json; charset=utf-8",
    },
  });
}

async function startStaticServer() {
  const basePath = normalizeBasePath(config.basePath);
  const staticServer = createServer((request, response) => {
    try {
      const url = new URL(request.url ?? "/", "http://127.0.0.1");
      if (!url.pathname.startsWith(basePath)) {
        response.writeHead(404).end("Not found");
        return;
      }
      const relativePath = decodeURIComponent(url.pathname.slice(basePath.length)) || "index.html";
      const file = resolve(distDirectory, relativePath);
      if (!isInside(distDirectory, file) || !existsSync(file) || !statSync(file).isFile()) {
        response.writeHead(404).end("Not found");
        return;
      }
      const body = readFileSync(file);
      response.writeHead(200, {
        "Cache-Control": "no-store",
        "Content-Length": body.length,
        "Content-Type": CONTENT_TYPES.get(extname(file)) ?? "application/octet-stream",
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

function readFavorites(page) {
  return page.evaluate((key) => localStorage.getItem(key) ?? "", FAVORITES_STORAGE_KEY);
}

/**
 * Polls `probe` until it passes, then records the last observation as an ordinary check.
 *
 * The web app renders through Kotlin and Compose, so a DOM side effect (a hidden form, a native
 * input's value) lands *before* the Kotlin state it is supposed to stand for. Asserting straight
 * after an action races that pipeline, and so does waiting on some other condition and then
 * asserting -- especially when that condition was already true beforehand. Poll the same value you
 * assert, so a slow machine waits and a genuine regression still fails with the stale value shown.
 */
async function checkEventually(label, probe, timeoutMillis) {
  const deadline = performance.now() + timeoutMillis;
  let last = { passed: false, detail: "probe never ran" };
  for (;;) {
    try {
      last = await probe();
      if (last.passed) break;
    } catch (error) {
      last = { passed: false, detail: error instanceof Error ? error.message : String(error) };
    }
    if (performance.now() >= deadline) break;
    await delay(POLL_INTERVAL_MILLIS);
  }
  check(label, last.passed, last.detail);
  return last.passed;
}

function check(label, passed, detail = "") {
  const normalizedDetail = detail === undefined || detail === null ? "" : String(detail);
  checks.push({ label, passed, detail: normalizedDetail });
  console.log(`${passed ? "PASS" : "FAIL"}  ${label}${normalizedDetail ? ` (${normalizedDetail})` : ""}`);
  if (!passed) failures.push(`${label}${normalizedDetail ? `: ${normalizedDetail}` : ""}`);
}

function resolveFromRepository(path) {
  return isAbsolute(path) ? resolve(path) : resolve(repositoryRoot, path);
}

function normalizeBasePath(path) {
  return `/${String(path).trim().replace(/^\/+|\/+$/gu, "")}/`;
}

function isInside(parent, child) {
  const path = relative(parent, child);
  return path !== ".." && !path.startsWith(`..${sep}`) && !isAbsolute(path);
}

function toPosix(path) {
  return path.split(sep).join("/");
}

function delay(milliseconds) {
  return new Promise((resolveDelay) => setTimeout(resolveDelay, milliseconds));
}
