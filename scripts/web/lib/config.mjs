import { readFileSync } from "node:fs";
import { dirname, isAbsolute, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { parseGateArguments } from "./gate-runner.mjs";

export const repositoryRoot = resolve(dirname(fileURLToPath(import.meta.url)), "../../..");
export const configPath = resolve(repositoryRoot, parseGateArguments(process.argv.slice(2)).configPath ?? "config/web-release-gates.json");
export const config = JSON.parse(readFileSync(configPath, "utf8"));
export const distDirectory = resolveFromRepository(config.distDirectory);
export const reportPath = resolve(
  repositoryRoot,
  process.env.WEB_RELEASE_REPORT_DIR ?? "webApp/build/reports/release-gates",
  "browser.json",
);
export const screenshotDirectory = resolve(dirname(reportPath), "screenshots");
// Opt-in: WEB_GATE_CPU_THROTTLE=<rate> slows the CPU of the page by that factor during the checks that
// resize the window (place history, panes, phone landscape), to reproduce a busy machine. Off by default.
export const cpuThrottleRate = Number(process.env.WEB_GATE_CPU_THROTTLE ?? 1);
if (!Number.isFinite(cpuThrottleRate) || cpuThrottleRate < 1) {
  throw new Error(`WEB_GATE_CPU_THROTTLE must be a number of at least 1, not ${process.env.WEB_GATE_CPU_THROTTLE}`);
}
export const forecastFixturePath = resolve(
  repositoryRoot,
  "app/src/fixtures/simulated/brauneck_icon_seamless_20260418.json",
);
// The launch sites of the gate. They lie around the mock location; the nearest is 120 m north of it, so it has a flag
// beside the pin of the favorite.
export const launchSitesFixtureDirectory = resolve(repositoryRoot, "scripts/launch-sites/fixtures/combined");
// The whole database as the APK ships it.
export const bundledLaunchSitesDirectory = resolve(repositoryRoot, "app/src/main/assets/launch-sites");
export const MOCK_LOCATION = Object.freeze({
  name: "Brauneck, Bavaria, Germany",
  latitude: 47.6631,
  longitude: 11.5217,
});
export const MOCK_FAVORITE = { ...MOCK_LOCATION, id: "place:47.6631:11.5217", isFavorite: true };
// 150 m north of the mock location: near enough to belong to a favorite saved there.
export const NEARBY_LOCATION = Object.freeze({ ...MOCK_LOCATION, latitude: 47.66445 });
// The window of a phone, with its pixels.
export const PHONE_SIZE = Object.freeze({ width: 390, height: 844, deviceScaleFactor: 2 });
export const SHAREABLE_HASH =
  "#/?lat=47.6631&lon=11.5217&name=Release%20Gate&model=icon_seamless&view=thermic&day=0&hour=12";
export const PANE_BORDER_WIDTH = 24;
export const PANE_BORDER_NAME = "Resize map and forecast";
export const PANE_CONTROL_NAMES = ["Close forecast", "Refresh", "Open forecast help", "Forecast model: ICON Seamless"];
export const NAVIGATION_NAMES = ["Favorites", "Map", "Forecast", "Settings"];
export const STATE_SUFFIXES = ["selected", "not selected"];
export const FAVORITES_STORAGE_KEY = "cbp.kmp.favorites";
export const FORECAST_LOAD_ERROR =
  "No connection to the forecast service. Check your internet connection and try again.";
export const REFRESH_FAILED_OFFLINE = "Could not refresh: no connection.";
// The caption below the model button: the source, and the age only of an outdated forecast, which is spoken as such.
export const FORECAST_CAPTION = /by open-meteo\.com(?: · \d+\s(?:min|h|days)\sold)?$/u;
// The help row with the run the mock answers for Brauneck: ICON Seamless takes its ICON D2 member there.
export const MODEL_RUN_ROW = /^Model run - .+ \(ICON D2\)$/u;
export const OUTDATED_CAPTION = /^Outdated forecast\. by open-meteo\.com · 3\sh\sold$/u;
export const USER_STATE_STORAGE_KEY = "cbp.kmp.user-state";
export const TERRAIN_STORAGE_KEY = "cbp.kmp.terrain-heights";
export const RENAMED_FAVORITE = "Brauneck west launch";
export const STORAGE_NOTICE = "Saved in this browser";
export const NOT_STORED_NOTICE = "Changes not saved";
export const ANDROID_APP_BUTTON = "Get the Android app";
export const DAY_CHIP = /^(?:Today|Mon|Tue|Wed|Thu|Fri|Sat|Sun)\s*\d/u;
export const TOP_ALTITUDE_EXPRESSION =
  `(JSON.parse(localStorage.getItem("${USER_STATE_STORAGE_KEY}") ?? "{}").floats?.forecast_visible_top_altitude_km ?? 0)`;
export const STUVE_TOP_ALTITUDE_EXPRESSION =
  `(JSON.parse(localStorage.getItem("${USER_STATE_STORAGE_KEY}") ?? "{}").floats?.forecast_stuve_top_altitude_km ?? 0)`;

function resolveFromRepository(path) {
  return isAbsolute(path) ? resolve(path) : resolve(repositoryRoot, path);
}
