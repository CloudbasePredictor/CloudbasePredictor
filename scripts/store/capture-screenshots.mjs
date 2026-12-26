#!/usr/bin/env node

// Captures the phone screenshots for Google Play, F-Droid and the README from a
// release build running on a connected 1080x1920 emulator or device.
//
// The script installs the given APK on a clean state, drives the app through
// adb (uiautomator dumps and input events), and writes opaque 24-bit PNGs to the
// fastlane metadata (F-Droid). Raw captures and the device's Roboto font go to
// build/store/, where render-graphics.mjs takes them for Google Play and the README.
//
// Forecast views use the app's "Simulated" data source: five recorded Open-Meteo
// ICON Seamless days for Brauneck, moved to today by the app; each view is taken
// on the day that shows it best (FORECAST_VIEWS). The device clock
// is set to a fixed day while those views are captured so the day chips stay
// the same, and restored afterwards. Map views need network access for map tiles.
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
const fdroidDirectory = join(repositoryRoot, "fastlane/metadata/android/en-US/images/phoneScreenshots");

const FDROID_SCREENSHOTS = {
  "thermic-light": "01-thermic-light",
  "wind-light": "02-wind-light",
  "stuve-light": "03-stuve-light",
  "cloud-light": "04-cloud-light",
  "thermic-dark": "05-thermic-dark",
  "wind-dark": "06-wind-dark",
  "stuve-dark": "07-stuve-dark",
  "cloud-dark": "08-cloud-dark",
};

const PACKAGE = "com.cloudbasepredictor";
const ACTIVITY = `${PACKAGE}/.MainActivity`;
const SCREEN = { width: 1080, height: 1920 };
const CENTER = { x: SCREEN.width / 2, y: SCREEN.height / 2 };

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
// Saved after the list of places is captured, for the stars of the map overview.
const OVERVIEW_FAVOURITES = [
  { name: "Pilatus Kulm", lat: 46.9792, lon: 8.25549 },
  { name: "Rigi Kulm", lat: 47.0549, lon: 8.4862 },
  { name: "Stanserhorn", lat: 46.9313, lon: 8.34734 },
];
// Map overview: Lake Lucerne, one of the densest launch-site areas in the data.
const MAP_OVERVIEW_CENTER = { lat: 46.935, lon: 8.43 };
// Where the pilot is for the list of places: Lenggries, in the valley below the Brauneck.
const FAVOURITES_LOCATION = { lat: 47.6803, lon: 11.5741 };
// Somewhere off screen, so the location dot does not cover the markers.
const PARKED_LOCATION = { lat: 0.5, lon: 0.5 };
// The fixed local time of the forecast captures (Europe/Berlin, CEST).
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

function typeText(text) {
  // `input text` takes %s for spaces.
  shell(`input text '${text.replaceAll(" ", "%s")}'`);
  sleep(400);
}

// A loaded emulator now and then doubles a typed letter: the field is cleared and filled again until it
// holds exactly the text.
function typeIntoField(label, text) {
  tapLabel(label);
  for (let attempt = 0; attempt < 4; attempt += 1) {
    typeText(text);
    const field = readNodes().find((node) => node.focused);
    if (field?.text === text) return;
    // Without a focused node the field is tapped again; what it holds is cleared either way.
    if (field === undefined) tapLabel(label);
    shell("input keyevent KEYCODE_MOVE_END");
    const length = field?.text.length ?? text.length * 2;
    shell(`input keyevent ${Array(length + 2).fill("KEYCODE_DEL").join(" ")}`);
    sleep(400);
  }
  throw new Error(`${label} does not take the text ${text}`);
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

function capture(name) {
  sleep(500);
  const png = adb(["exec-out", "screencap", "-p"], { encoding: "buffer" });
  const rawPath = join(rawDirectory, `${name}.png`);
  writeFileSync(rawPath, png);
  console.log(`captured ${name}`);
}

function writeScreenshots(directory, screenshots) {
  mkdirSync(directory, { recursive: true });
  for (const [name, fileName] of Object.entries(screenshots)) {
    const outputPath = join(directory, `${fileName}.png`);
    // Opaque 24-bit PNGs: drop the alpha channel screencap adds.
    execFileSync("magick", [join(rawDirectory, `${name}.png`), "-background", "white", "-alpha", "remove", "-alpha", "off", "-strip", `PNG24:${outputPath}`]);
    const size = execFileSync("magick", ["identify", "-format", "%wx%h %[channels]", outputPath], { encoding: "utf8" });
    console.log(`wrote ${outputPath} (${size})`);
  }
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

function addManualFavourites(favourites) {
  for (const favourite of favourites) {
    openFavouritesDialog();
    tapLabel("Add manually");
    typeIntoField("Name", favourite.name);
    typeIntoField("Coordinates", `${favourite.lat}, ${favourite.lon}`);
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
  refreshDemoMode();
  sleep(MAP_SETTLE_MS);
  // The launch-site flag sits on the screen centre; tap just above its anchor.
  tapPoint({ x: CENTER.x + 4, y: CENTER.y - 18 });
  findNode("ParaglidingEarth launch");
  findNode(BRAUNECK.name);
  sleep(1500);
  capture("launch-site-card");
}

// Each view on the recorded day that shows it best (app/src/main/assets/simulated/README.md): thermic and the
// sounding on the thermals day, wind with the foehn strip on the foehn day, clouds on the thunderstorm day.
const FORECAST_VIEWS = [
  { label: "Thermic", name: "thermic", day: 0 },
  { label: "Wind", name: "wind", day: 2 },
  { label: "Stuve", name: "stuve", day: 0 },
  { label: "Cloud", name: "cloud", day: 1 },
];

const WEEKDAY = /^(Today|Tomorrow|Mon|Tue|Wed|Thu|Fri|Sat|Sun)$/;

function selectDay(day) {
  const chips = readNodes()
    .filter((node) => WEEKDAY.test(node.text) && node.y > SCREEN.height / 2)
    .sort((a, b) => a.x - b.x);
  if (!chips[day]) throw new Error(`Day chip ${day} not found`);
  tapPoint(chips[day]);
}

// The sounding raises the altitude range all views share, so it comes after thermic and wind.
function captureForecastViews(theme) {
  findNode("Thermic", { timeoutMs: 30000 });
  tapLabel("Thermic");
  refreshDemoMode();
  findNode("Thermic forecast chart renderer", { timeoutMs: 30000 });
  for (const { label, name, day } of FORECAST_VIEWS) {
    selectDay(day);
    tapLabel(label);
    sleep(VIEW_SETTLE_MS);
    capture(`${name}-${theme}`);
    if (name === "stuve") {
      // A point on the chart shows the values and the parcel path at that height.
      tapPoint({ x: 560, y: 1000 });
      sleep(1500);
      capture(`stuve-point-${theme}`);
    }
  }
}

function captureLightForecasts() {
  setDeviceTime(SIMULATED_TIME_UTC, SIMULATED_TIME_ZONE);
  tapLabel("Show forecast");
  captureForecastViews("light");

  // Save Brauneck as a favourite from the forecast screen star.
  tapLabel("Favorites");
  tapLabel("Save");
  restoreDeviceTime();
}

function openMapFromForecast() {
  tapLabel("Open map");
  sleep(1500);
  closeSelectionCard();
}

function captureMapOverview() {
  centerMapOn(MAP_OVERVIEW_CENTER);
  zoomMap(-2);
  sleep(MAP_SETTLE_MS);
  capture("map-launch-sites");
}

// The favorites are the list of places: on the simulated day, each showcase place shows a week of its own,
// measured from the valley below the Brauneck.
function captureFavourites() {
  setLocation(FAVOURITES_LOCATION);
  setDeviceTime(SIMULATED_TIME_UTC, SIMULATED_TIME_ZONE);
  tapLabel("Favorites");
  findNode(BRAUNECK.name);
  // A row that was never opened asks before it loads its forecast.
  for (let attempt = 0; attempt < SHOWCASE_FAVOURITES.length + 1; attempt += 1) {
    const load = readNodes().find((node) => node.text === "Load forecast");
    if (!load) break;
    tapPoint(load);
    sleep(VIEW_SETTLE_MS);
  }
  sleep(1500);
  capture("favourites");
  // The favorites are a sheet without a Cancel button; Back closes it.
  shell("input keyevent KEYCODE_BACK");
  sleep(700);
  restoreDeviceTime();
  setLocation(PARKED_LOCATION);
}

// Starts from a clean installation, so both themes show the same altitude range.
function captureDarkForecasts(apk) {
  installCleanApp(apk);
  launchApp();
  useSimulatedForecasts();
  tapLabel("Settings");
  tapLabel("Auto (system)");
  tapLabel("Dark");
  tapLabel("Back");
  addManualFavourites([BRAUNECK]);
  setDeviceTime(SIMULATED_TIME_UTC, SIMULATED_TIME_ZONE);
  tapLabel("Favorites");
  tapLabel(BRAUNECK.name);
  captureForecastViews("dark");
  restoreDeviceTime();
}

function pullDeviceFont() {
  mkdirSync(fontDirectory, { recursive: true });
  adb(["pull", "/system/fonts/Roboto-Regular.ttf", join(fontDirectory, "Roboto-Regular.ttf")], { allowFailure: true });
}

function main() {
  const options = parseArguments(process.argv.slice(2));
  mkdirSync(rawDirectory, { recursive: true });

  assertDevice();
  pullDeviceFont();
  installCleanApp(options.apk);
  setUpMockLocation();
  setLocation(PARKED_LOCATION);
  demoMode(true);
  try {
    launchApp();
    useSimulatedForecasts();
    addManualFavourites(SHOWCASE_FAVOURITES);
    captureLaunchSiteCard();
    captureLightForecasts();
    openMapFromForecast();
    captureFavourites();
    addManualFavourites(OVERVIEW_FAVOURITES);
    captureMapOverview();
    captureDarkForecasts(options.apk);
  } finally {
    restoreDeviceTime();
    demoMode(false);
    tearDownMockLocation();
  }

  writeScreenshots(fdroidDirectory, FDROID_SCREENSHOTS);
}

main();
