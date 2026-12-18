#!/usr/bin/env node

// Captures the Google Play phone screenshots from a release build running on a
// connected 1080x1920 emulator or device.
//
// The script installs the given APK on a clean state, drives the app through
// adb (uiautomator dumps and input events), and writes opaque 24-bit PNGs to
// docs/store/images/phoneScreenshots/. Raw captures and the device's Roboto
// font (used by render-graphics.mjs) go to build/store/.
//
// Forecast views use the app's "Simulated" data source: a bundled Open-Meteo
// ICON Seamless snapshot for Brauneck (18 April 2026). The device clock is set
// to that day while those views are captured so the day chips match the data,
// and restored afterwards. Map views need network access for map tiles.
//
// Usage: node scripts/store/capture-screenshots.mjs --apk <signed release APK>
// Environment: ADB (default: $ANDROID_HOME/platform-tools/adb or adb), plus the
// usual ANDROID_SERIAL / ANDROID_ADB_SERVER_PORT when several devices exist.

import { execFileSync } from "node:child_process";
import { existsSync, mkdirSync, writeFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const repositoryRoot = resolve(dirname(fileURLToPath(import.meta.url)), "../..");
const workDirectory = join(repositoryRoot, "build/store");
const rawDirectory = join(workDirectory, "raw");
const fontDirectory = join(workDirectory, "fonts");
const outputDirectory = join(repositoryRoot, "docs/store/images/phoneScreenshots");

const PACKAGE = "com.cloudbasepredictor";
const ACTIVITY = `${PACKAGE}/.MainActivity`;
const SCREEN = { width: 1080, height: 1920 };
const CENTER = { x: SCREEN.width / 2, y: SCREEN.height / 2 };

// Launch sites from the bundled ParaglidingEarth snapshot (exact coordinates,
// so favourites merge with the launch-site markers).
const BRAUNECK = { name: "Brauneck", lat: 47.6634, lon: 11.5233 };
const MANUAL_FAVOURITES = [
  { name: "Wallberg", lat: 47.6611, lon: 11.7907 },
  { name: "Pilatus Kulm", lat: 46.9792, lon: 8.25549 },
  { name: "Rigi Kulm", lat: 47.0549, lon: 8.4862 },
  { name: "Stanserhorn", lat: 46.9313, lon: 8.34734 },
];
// Map overview: Lake Lucerne, one of the densest launch-site areas in the data.
const MAP_OVERVIEW_CENTER = { lat: 46.935, lon: 8.43 };
// Somewhere off screen, so the location dot does not cover the markers.
const PARKED_LOCATION = { lat: 0.5, lon: 0.5 };
// Local time of the simulated forecast snapshot (Europe/Berlin, CEST).
const SIMULATED_TIME_UTC = "2026-04-18T08:30:00Z";
const SIMULATED_TIME_ZONE = "Europe/Berlin";
const DEMO_CLOCK = "1030";

const MAP_SETTLE_MS = 9000;
const VIEW_SETTLE_MS = 2500;

function parseArguments(argv) {
  const options = { apk: null };
  for (let index = 0; index < argv.length; index += 1) {
    const argument = argv[index];
    if (argument === "--apk") {
      options.apk = argv[index + 1];
      index += 1;
    } else if (argument === "--help" || argument === "-h") {
      console.log("Usage: node scripts/store/capture-screenshots.mjs --apk <signed release APK>");
      process.exit(0);
    } else {
      throw new Error(`Unknown argument: ${argument}`);
    }
  }
  if (!options.apk) {
    throw new Error("--apk <signed release APK> is required");
  }
  options.apk = resolve(options.apk);
  if (!existsSync(options.apk)) {
    throw new Error(`APK not found: ${options.apk}`);
  }
  return options;
}

function adbBinary() {
  if (process.env.ADB) return process.env.ADB;
  const sdk = process.env.ANDROID_HOME || process.env.ANDROID_SDK_ROOT;
  if (sdk && existsSync(join(sdk, "platform-tools/adb"))) return join(sdk, "platform-tools/adb");
  return "adb";
}

const ADB = adbBinary();

function adb(args, { allowFailure = false, encoding = "utf8", timeoutMs = 120000 } = {}) {
  try {
    return execFileSync(ADB, args, {
      encoding,
      maxBuffer: 64 * 1024 * 1024,
      stdio: ["ignore", "pipe", "pipe"],
      timeout: timeoutMs,
      killSignal: "SIGKILL",
    });
  } catch (error) {
    if (allowFailure) return "";
    throw new Error(`adb ${args.join(" ")} failed: ${error.stderr || error.message}`);
  }
}

function shell(command, options) {
  return adb(["shell", command], options);
}

function sleep(milliseconds) {
  Atomics.wait(new Int32Array(new SharedArrayBuffer(4)), 0, 0, milliseconds);
}

function decodeXml(value) {
  return value
    .replaceAll("&quot;", "\"")
    .replaceAll("&apos;", "'")
    .replaceAll("&lt;", "<")
    .replaceAll("&gt;", ">")
    .replaceAll("&amp;", "&");
}

function readNodes() {
  for (let attempt = 0; attempt < 5; attempt += 1) {
    // uiautomator occasionally hangs on the emulator; retry after a timeout.
    const output = shell("uiautomator dump /sdcard/store-ui.xml", { allowFailure: true, timeoutMs: 20000 });
    if (output.includes("dumped to")) {
      const xml = adb(["exec-out", "cat", "/sdcard/store-ui.xml"]);
      return [...xml.matchAll(/<node [^>]*>/g)].map((match) => {
        const attribute = (name) => decodeXml(match[0].match(new RegExp(`${name}="([^"]*)"`))?.[1] ?? "");
        const [left, top, right, bottom] = attribute("bounds").match(/\d+/g).map(Number);
        return {
          text: attribute("text"),
          description: attribute("content-desc"),
          x: Math.round((left + right) / 2),
          y: Math.round((top + bottom) / 2),
        };
      });
    }
    sleep(1000);
  }
  throw new Error("uiautomator dump failed");
}

// Dismisses "System UI isn't responding" and similar ANR dialogs, which the
// software-rendered emulator shows now and then.
function dismissSystemDialogs(nodes) {
  if (!nodes.some((node) => /isn.t responding/i.test(node.text))) return false;
  const wait = nodes.find((node) => node.text === "Wait");
  if (!wait) return false;
  shell(`input tap ${wait.x} ${wait.y}`);
  sleep(1000);
  return true;
}

function findNode(label, { timeoutMs = 15000 } = {}) {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    const nodes = readNodes();
    if (dismissSystemDialogs(nodes)) continue;
    const node = nodes.find((candidate) => candidate.text === label || candidate.description === label);
    if (node) return node;
    sleep(700);
  }
  throw new Error(`UI element not found: ${label}`);
}

function tapLabel(label, options) {
  const node = findNode(label, options);
  shell(`input tap ${node.x} ${node.y}`);
  sleep(700);
}

function tapPoint({ x, y }) {
  shell(`input tap ${Math.round(x)} ${Math.round(y)}`);
  sleep(700);
}

function typeText(text) {
  // `input text` takes %s for spaces.
  shell(`input text '${text.replaceAll(" ", "%s")}'`);
  sleep(400);
}

function hideKeyboard() {
  const shown = shell("dumpsys input_method", { allowFailure: true }).match(/mInputShown=(true|false)/)?.[1];
  if (shown === "true") {
    shell("input keyevent KEYCODE_BACK");
    sleep(500);
  }
}

function zoomMap(steps) {
  // Mouse wheel zoom around the screen centre; negative steps zoom out.
  shell(`input mouse scroll ${CENTER.x} ${CENTER.y} --axis VSCROLL,${steps}`);
  sleep(1500);
}

const LOCATION_PROVIDERS = ["gps", "network", "fused"];

function setUpMockLocation() {
  shell("appops set com.android.shell android:mock_location allow");
  for (const provider of LOCATION_PROVIDERS) {
    shell(`cmd location providers add-test-provider ${provider}`, { allowFailure: true });
    shell(`cmd location providers set-test-provider-enabled ${provider} true`);
  }
}

function setLocation({ lat, lon }) {
  for (const provider of LOCATION_PROVIDERS) {
    shell(`cmd location providers set-test-provider-location ${provider} --location ${lat},${lon}`);
  }
  sleep(500);
}

function tearDownMockLocation() {
  for (const provider of LOCATION_PROVIDERS) {
    shell(`cmd location providers remove-test-provider ${provider}`, { allowFailure: true });
  }
  shell("appops set com.android.shell android:mock_location default", { allowFailure: true });
}

// Centres the map on a point via the app's "Current location" button.
function centerMapOn(point) {
  setLocation(point);
  tapLabel("Current location");
  sleep(2500);
  setLocation(PARKED_LOCATION);
}

function demoMode(enabled) {
  const broadcast = (extras) => shell(`am broadcast -a com.android.systemui.demo ${extras}`, { allowFailure: true });
  if (!enabled) {
    broadcast("-e command exit");
    return;
  }
  shell("settings put global sysui_demo_allowed 1");
  broadcast("-e command enter");
  broadcast(`-e command clock -e hhmm ${DEMO_CLOCK}`);
  broadcast("-e command network -e wifi show -e level 4 -e fully true");
  broadcast("-e command network -e mobile hide");
  broadcast("-e command battery -e level 100 -e plugged false");
  broadcast("-e command notifications -e visible false");
}

const savedClock = { autoTime: null, timeZone: null };

function setDeviceTime(isoUtc, timeZone) {
  if (savedClock.autoTime === null) {
    savedClock.autoTime = shell("settings get global auto_time").trim();
    savedClock.timeZone = shell("getprop persist.sys.timezone").trim();
  }
  shell("settings put global auto_time 0");
  shell(`cmd alarm set-timezone ${timeZone}`);
  shell(`cmd alarm set-time ${Date.parse(isoUtc)}`);
  sleep(500);
}

function restoreDeviceTime() {
  if (savedClock.autoTime === null) return;
  if (savedClock.timeZone) shell(`cmd alarm set-timezone ${savedClock.timeZone}`, { allowFailure: true });
  shell(`settings put global auto_time ${savedClock.autoTime === "0" ? "0" : "1"}`, { allowFailure: true });
  if (savedClock.autoTime === "0") {
    // Auto time was off before: put the host's clock back explicitly.
    shell(`cmd alarm set-time ${Date.now()}`, { allowFailure: true });
  }
  savedClock.autoTime = null;
}

const captured = [];

function capture(name) {
  sleep(500);
  const png = adb(["exec-out", "screencap", "-p"], { encoding: "buffer" });
  const rawPath = join(rawDirectory, `${name}.png`);
  writeFileSync(rawPath, png);
  captured.push({ name, rawPath });
  console.log(`captured ${name}`);
}

function convertToStorePng({ name, rawPath }) {
  const outputPath = join(outputDirectory, `${name}.png`);
  // Play requires opaque 24-bit PNGs: drop the alpha channel screencap adds.
  execFileSync("magick", [rawPath, "-background", "white", "-alpha", "remove", "-alpha", "off", "-strip", `PNG24:${outputPath}`]);
  const size = execFileSync("magick", ["identify", "-format", "%wx%h %[channels]", outputPath], { encoding: "utf8" });
  console.log(`wrote ${outputPath} (${size})`);
}

function assertDevice() {
  const size = shell("wm size").match(/(\d+)x(\d+)/g)?.pop();
  if (size !== `${SCREEN.width}x${SCREEN.height}`) {
    throw new Error(`Expected a ${SCREEN.width}x${SCREEN.height} display, found ${size}. ` +
      `Use a 1080x1920 emulator, or run: adb shell wm size ${SCREEN.width}x${SCREEN.height}`);
  }
}

function installCleanApp(apk) {
  adb(["uninstall", PACKAGE], { allowFailure: true });
  adb(["install", "-g", apk]);
}

function launchApp() {
  shell(`am start -W -n ${ACTIVITY}`);
  findNode("Settings", { timeoutMs: 30000 });
  sleep(2000);
}

function useSimulatedForecasts() {
  tapLabel("Settings");
  tapLabel("Real");
  tapLabel("Simulated");
  tapLabel("Back");
}

function closeSelectionCard() {
  const close = readNodes().find((node) => node.text === "Close");
  if (close) tapPoint(close);
}

function openFavouritesDialog() {
  if (readNodes().some((node) => node.text === "Add manually")) return;
  closeSelectionCard();
  tapLabel("Favorites");
  findNode("Add manually");
}

function addManualFavourites() {
  for (const favourite of MANUAL_FAVOURITES) {
    openFavouritesDialog();
    tapLabel("Add manually");
    tapLabel("Name");
    typeText(favourite.name);
    tapLabel("Coordinates");
    typeText(`${favourite.lat}, ${favourite.lon}`);
    hideKeyboard();
    tapLabel("Save");
    findNode(favourite.name);
  }
  // Saving a favourite selects it on the map; close the dialog and its card.
  const cancel = readNodes().find((node) => node.text === "Cancel");
  if (cancel) tapPoint(cancel);
  closeSelectionCard();
}

function captureLaunchSiteCard() {
  centerMapOn(BRAUNECK);
  zoomMap(-1);
  sleep(MAP_SETTLE_MS);
  // The launch-site flag sits on the screen centre; tap just above its anchor.
  tapPoint({ x: CENTER.x + 4, y: CENTER.y - 18 });
  findNode("ParaglidingEarth launch");
  findNode(BRAUNECK.name);
  sleep(1500);
  capture("02-launch-site-card");
}

function captureForecastViews() {
  setDeviceTime(SIMULATED_TIME_UTC, SIMULATED_TIME_ZONE);
  tapLabel("Open");
  findNode("Thermic forecast chart renderer", { timeoutMs: 30000 });
  sleep(VIEW_SETTLE_MS);
  capture("03-thermic-forecast");
  tapLabel("Stuve");
  sleep(VIEW_SETTLE_MS);
  capture("04-stuve-sounding");
  tapLabel("Wind");
  sleep(VIEW_SETTLE_MS);
  capture("05-wind-forecast");
  tapLabel("Cloud");
  sleep(VIEW_SETTLE_MS);
  capture("06-cloud-forecast");

  // Save Brauneck as a favourite from the forecast screen star.
  tapLabel("Favorites");
  tapLabel("Save");
  restoreDeviceTime();
}

function captureMapOverview() {
  tapLabel("Open map");
  sleep(1500);
  closeSelectionCard();
  centerMapOn(MAP_OVERVIEW_CENTER);
  zoomMap(-2);
  sleep(MAP_SETTLE_MS);
  capture("01-map-launch-sites");
}

function captureFavourites() {
  tapLabel("Favorites");
  findNode(BRAUNECK.name);
  sleep(1500);
  capture("07-favourites");
  tapLabel("Cancel");
}

function captureDarkSounding() {
  tapLabel("Settings");
  tapLabel("Auto (system)");
  tapLabel("Dark");
  tapLabel("Back");
  setDeviceTime(SIMULATED_TIME_UTC, SIMULATED_TIME_ZONE);
  tapLabel("Favorites");
  tapLabel(BRAUNECK.name);
  findNode("Stuve", { timeoutMs: 30000 });
  tapLabel("Stuve");
  sleep(VIEW_SETTLE_MS);
  capture("08-stuve-sounding-dark");
  restoreDeviceTime();
}

function pullDeviceFont() {
  mkdirSync(fontDirectory, { recursive: true });
  adb(["pull", "/system/fonts/Roboto-Regular.ttf", join(fontDirectory, "Roboto-Regular.ttf")], { allowFailure: true });
}

function main() {
  const options = parseArguments(process.argv.slice(2));
  mkdirSync(rawDirectory, { recursive: true });
  mkdirSync(outputDirectory, { recursive: true });

  assertDevice();
  pullDeviceFont();
  installCleanApp(options.apk);
  setUpMockLocation();
  setLocation(PARKED_LOCATION);
  demoMode(true);
  try {
    launchApp();
    useSimulatedForecasts();
    addManualFavourites();
    captureLaunchSiteCard();
    captureForecastViews();
    captureMapOverview();
    captureFavourites();
    captureDarkSounding();
  } finally {
    restoreDeviceTime();
    demoMode(false);
    tearDownMockLocation();
  }

  for (const entry of captured.sort((a, b) => a.name.localeCompare(b.name))) {
    convertToStorePng(entry);
  }
}

main();
