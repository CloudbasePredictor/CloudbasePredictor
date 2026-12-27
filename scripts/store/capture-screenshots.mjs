#!/usr/bin/env node

// Captures the app for the picture set of Google Play, F-Droid, the README and the landing page, in
// the light and the dark theme. Run by capture-pictures.sh, which prepares the emulator and starts
// the stand-in for Open-Meteo; render-graphics.mjs makes the framed pictures from the captures.
//
// - Thermic, wind, sounding and foehn show recorded days (scripts/store/recorded-days/) through the
//   stand-in, with the device clock set to the first of them.
// - The favourites and the clouds use the app's "Simulated" data source.
// - The map needs the real date and network access for its tiles.
//
// The captures (1080x2400) and the device's Roboto font go to build/store/.
//
// Usage: capture-screenshots.mjs APK PROXY   (PROXY: host:port of the stand-in on the device)
// Environment: ADB (default: $ANDROID_HOME/platform-tools/adb or adb), plus the usual
// ANDROID_SERIAL / ANDROID_ADB_SERVER_PORT.

import { execFileSync } from "node:child_process";
import { existsSync, mkdirSync, writeFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const repositoryRoot = resolve(dirname(fileURLToPath(import.meta.url)), "../..");
const workDirectory = join(repositoryRoot, "build/store");
const rawDirectory = join(workDirectory, "raw");
const fontDirectory = join(workDirectory, "fonts");

const PACKAGE = "com.cloudbasepredictor";
const ACTIVITY = `${PACKAGE}/.MainActivity`;
const SCREEN = { width: 1080, height: 2400 };
const CENTER = { x: SCREEN.width / 2, y: SCREEN.height / 2 };

// The recorded places (scripts/store/recorded-days/README.md).
const SAINT_ANDRE = { name: "Saint-André", lat: 43.975, lon: 6.52 };
const GURSCHEN = { name: "Gurschen", lat: 46.6169, lon: 8.59688 };
const THERMAL_DAY_UTC = "2025-06-17T08:30:00Z";
// The point tapped in the sounding of that day, by the dew-point curve at 800 hPa: there no curve runs
// through the values it shows.
const SOUNDING_POINT = { x: 482, y: 1521 };
const FOEHN_WEEK_UTC = "2025-10-21T08:30:00Z";
// Launch sites from the bundled ParaglidingEarth snapshot (exact coordinates,
// so favourites merge with the launch-site markers).
const BRAUNECK = { name: "Brauneck", lat: 47.6634, lon: 11.5233 };
// The showcase places of the simulated data (app/src/main/assets/simulated/README.md): each has a week of
// its own for the list of places; every other place gets the Brauneck days.
const SHOWCASE_FAVOURITES = [
  { name: "Wallberg", lat: 47.6611, lon: 11.7907 },
  { name: "Blomberg", lat: 47.74, lon: 11.505 },
  { name: "Herzogstand", lat: 47.608, lon: 11.329 },
  { name: "Nebelhorn", lat: 47.421, lon: 10.342 },
  { name: "Bassano", lat: 45.804, lon: 11.766 },
];
// Saved after the list of places is captured, for the stars of the map.
const OVERVIEW_FAVOURITES = [
  { name: "Pilatus Kulm", lat: 46.9792, lon: 8.25549 },
  { name: "Rigi Kulm", lat: 47.0549, lon: 8.4862 },
  { name: "Stanserhorn", lat: 46.9313, lon: 8.34734 },
];
// The map: Lake Lucerne, one of the densest launch-site areas in the data.
const MAP_OVERVIEW_CENTER = { lat: 46.935, lon: 8.43 };
// Where the pilot is for the list of places: Lenggries, in the valley below the Brauneck.
const FAVOURITES_LOCATION = { lat: 47.6803, lon: 11.5741 };
// Somewhere off screen, so the location dot does not cover the markers.
const PARKED_LOCATION = { lat: 0.5, lon: 0.5 };
// The day of the simulated captures. All captures are taken at 10:30 local time (CEST).
const SIMULATED_TIME_UTC = "2026-04-18T08:30:00Z";
const TIME_ZONE = "Europe/Berlin";
const DEMO_CLOCK = "1030";
const SHARE_LINK = "https://cloudbasepredictor.github.io/CloudbasePredictor/favorites/";

const MAP_SETTLE_MS = 9000;
const VIEW_SETTLE_MS = 2500;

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
          focused: attribute("focused") === "true",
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

// Centres the map on a point via the app's "Near me" button, then closes the card of the location it shows.
function centerMapOn(point) {
  setLocation(point);
  tapLabel("Near me");
  sleep(2500);
  setLocation(PARKED_LOCATION);
  closeSelectionCard();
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

// A network that connects after demo mode started adds a second Wi-Fi icon.
function refreshDemoMode() {
  demoMode(false);
  sleep(1000);
  demoMode(true);
  sleep(1000);
}

const savedClock = { autoTime: null, timeZone: null };

function setDeviceTime(isoUtc) {
  if (savedClock.autoTime === null) {
    savedClock.autoTime = shell("settings get global auto_time").trim();
    savedClock.timeZone = shell("getprop persist.sys.timezone").trim();
  }
  shell("settings put global auto_time 0");
  shell(`cmd alarm set-timezone ${TIME_ZONE}`);
  shell(`cmd alarm set-time ${Date.parse(isoUtc)}`);
  sleep(500);
}

function restoreDeviceTime() {
  if (savedClock.autoTime === null) return;
  if (savedClock.timeZone) shell(`cmd alarm set-timezone ${savedClock.timeZone}`, { allowFailure: true });
  shell(`settings put global auto_time ${savedClock.autoTime === "0" ? "0" : "1"}`, { allowFailure: true });
  // Automatic time does not always come back at once, so the host's clock is set as well.
  shell(`cmd alarm set-time ${Date.now()}`, { allowFailure: true });
  savedClock.autoTime = null;
}

function capture(name) {
  sleep(500);
  const png = adb(["exec-out", "screencap", "-p"], { encoding: "buffer" });
  const rawPath = join(rawDirectory, `${name}.png`);
  writeFileSync(rawPath, png);
  console.log(`captured ${name}`);
}

function startApp() {
  shell(`am start -W -n ${ACTIVITY}`);
  sleep(MAP_SETTLE_MS);
  refreshDemoMode();
}

// Every group of captures starts from an empty app: the views share an altitude range, which the
// sounding raises, and the forecasts of another source or day must not show.
function startEmptyApp() {
  shell(`pm clear ${PACKAGE}`);
  for (const permission of ["ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION"]) {
    shell(`pm grant ${PACKAGE} android.permission.${permission}`);
  }
  startApp();
}

const isShown = (label) => readNodes().some((node) => node.text === label || node.description === label);

function closeSelectionCard() {
  const close = readNodes().find((node) => node.text === "Close");
  if (close) tapPoint(close);
}

function openFavourites() {
  if (!isShown("Add manually")) tapLabel("Favorites");
  sleep(VIEW_SETTLE_MS);
}

function closeFavourites() {
  if (isShown("Add manually")) shell("input keyevent KEYCODE_BACK");
  sleep(VIEW_SETTLE_MS);
  closeSelectionCard();
}

// Through a share link of the app, which takes any name.
function addFavourites(places) {
  const list = places.map(({ name, lat, lon }) => `${lat},${lon},${encodeURIComponent(name).replaceAll("%20", "+")}`);
  shell(`am start -W -a android.intent.action.VIEW -n ${ACTIVITY} -d '${SHARE_LINK}#1~${list.join("~")}~n${places.length}'`);
  tapLabel(`Add selected (${places.length})`, { timeoutMs: 30000 });
  sleep(VIEW_SETTLE_MS);
}

function useSimulatedForecasts() {
  tapLabel("Settings");
  tapLabel("Real");
  tapLabel("Simulated");
  tapLabel("Back");
}

const WEEKDAY = /^(Today|Tomorrow|Mon|Tue|Wed|Thu|Fri|Sat|Sun)$/;

function selectDay(day) {
  const chips = readNodes()
    .filter((node) => WEEKDAY.test(node.text) && node.y > SCREEN.height / 2)
    .sort((a, b) => a.x - b.x);
  if (!chips[day]) throw new Error(`Day chip ${day} not found`);
  tapPoint(chips[day]);
  sleep(VIEW_SETTLE_MS);
}

function openForecast(place) {
  openFavourites();
  tapLabel(place.name);
  findNode("Thermic", { timeoutMs: 40000 });
  sleep(VIEW_SETTLE_MS);
}

function captureView(label, name) {
  tapLabel(label);
  sleep(VIEW_SETTLE_MS);
  capture(name);
}

function captureThermalDay(theme) {
  setDeviceTime(THERMAL_DAY_UTC);
  startEmptyApp();
  addFavourites([SAINT_ANDRE]);
  openForecast(SAINT_ANDRE);
  captureView("Thermic", `thermic-${theme}`);
  captureView("Wind", `wind-${theme}`);
  tapLabel("Stuve");
  sleep(VIEW_SETTLE_MS);
  tapPoint(SOUNDING_POINT);
  capture(`stuve-${theme}`);
}

function captureFoehnWeek(theme) {
  setDeviceTime(FOEHN_WEEK_UTC);
  startEmptyApp();
  addFavourites([GURSCHEN]);
  openForecast(GURSCHEN);
  tapLabel("Wind");
  selectDay(2);
  capture(`foehn-wind-${theme}`);
  const strip = readNodes().find((node) => node.description.startsWith("Foehn: "));
  if (!strip) throw new Error("The foehn strip is not shown");
  tapPoint(strip);
  sleep(VIEW_SETTLE_MS);
  capture(`foehn-sheet-${theme}`);
}

function captureSimulatedDays(theme) {
  setLocation(FAVOURITES_LOCATION);
  startEmptyApp();
  useSimulatedForecasts();
  addFavourites([BRAUNECK, ...SHOWCASE_FAVOURITES]);
  closeFavourites();
  // The map behind the list, loaded while the date is real.
  tapLabel("Near me");
  sleep(VIEW_SETTLE_MS);
  closeSelectionCard();
  zoomMap(-2);
  sleep(MAP_SETTLE_MS);

  setDeviceTime(SIMULATED_TIME_UTC);
  openFavourites();
  setLocation(FAVOURITES_LOCATION);
  tapLabel("Nearest to me");
  // A row that was never opened asks before it loads its forecast.
  for (let attempt = 0; attempt < SHOWCASE_FAVOURITES.length + 1; attempt += 1) {
    const load = readNodes().find((node) => node.text === "Load forecast");
    if (!load) break;
    tapPoint(load);
    sleep(VIEW_SETTLE_MS);
  }
  refreshDemoMode();
  capture(`favourites-${theme}`);

  openForecast(BRAUNECK);
  tapLabel("Cloud");
  selectDay(1);
  capture(`cloud-${theme}`);
  restoreDeviceTime();
}

function captureMap(theme) {
  startEmptyApp();
  // So the list of places asks nothing of the real service.
  useSimulatedForecasts();
  addFavourites(OVERVIEW_FAVOURITES);
  closeFavourites();
  centerMapOn(MAP_OVERVIEW_CENTER);
  zoomMap(-2);
  sleep(MAP_SETTLE_MS);
  refreshDemoMode();
  capture(`map-${theme}`);
}

function pullDeviceFont() {
  mkdirSync(fontDirectory, { recursive: true });
  adb(["pull", "/system/fonts/Roboto-Regular.ttf", join(fontDirectory, "Roboto-Regular.ttf")]);
}

function main() {
  const [apk, proxy] = process.argv.slice(2);
  if (!proxy) throw new Error("Usage: capture-screenshots.mjs APK PROXY");
  mkdirSync(rawDirectory, { recursive: true });
  pullDeviceFont();
  adb(["uninstall", PACKAGE], { allowFailure: true });
  adb(["install", "-g", apk]);
  setUpMockLocation();
  shell(`wm size ${SCREEN.width}x${SCREEN.height}`);
  try {
    for (const theme of ["light", "dark"]) {
      shell(`cmd uimode night ${theme === "dark" ? "yes" : "no"}`);
      setLocation(PARKED_LOCATION);
      shell(`settings put global http_proxy ${proxy}`);
      captureThermalDay(theme);
      captureFoehnWeek(theme);
      restoreDeviceTime();
      shell("settings put global http_proxy :0");
      captureSimulatedDays(theme);
      captureMap(theme);
    }
  } finally {
    restoreDeviceTime();
    demoMode(false);
    tearDownMockLocation();
    shell("cmd uimode night no");
    shell("wm size reset");
  }
}

main();
