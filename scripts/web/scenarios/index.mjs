import { forecastUrl, mapUrlOf, openSharedForecast } from "../lib/app.mjs";
import { MOCK_LOCATION } from "../lib/config.mjs";
import { exerciseAboutLinks, exerciseAboutScreen } from "./about.mjs";
import { exerciseAfterMidnight, exerciseTodayOfBrowser } from "./after-midnight.mjs";
import { exerciseBrokenFavorites } from "./broken-favorites.mjs";
import { exerciseChartControls } from "./chart-controls.mjs";
import { exerciseDayLinks } from "./day-links.mjs";
import { exerciseDayRow } from "./day-row.mjs";
import { exerciseDialogsThroughAccessibility } from "./dialogs-accessibility.mjs";
import { exerciseDialogsOverMap } from "./dialogs-over-map.mjs";
import { exerciseDialogsOnShortScreen } from "./dialogs-short-screen.mjs";
import { exerciseFavoriteEditor } from "./favorite-editor.mjs";
import { exerciseFavoritesOnMap } from "./favorites-on-map.mjs";
import { exerciseFirstMap } from "./first-map.mjs";
import { exerciseFirstStart } from "./first-start.mjs";
import { exerciseFoehn } from "./foehn.mjs";
import { exerciseForecastModes, exerciseModelSheet } from "./forecast-views.mjs";
import { exerciseWaitBesideMapPane, exerciseWaitOverMapPanel } from "./forecast-waits-for-map.mjs";
import { exerciseFullMap } from "./full-map.mjs";
import { exerciseHistory } from "./history.mjs";
import { exerciseHistoryLimit } from "./history-limit.mjs";
import { exerciseKeyboardFocus } from "./keyboard-focus.mjs";
import { exerciseKeyboardRefresh } from "./keyboard-refresh.mjs";
import { exerciseLanguage } from "./language.mjs";
import { exerciseLaunchSites } from "./launch-sites.mjs";
import { exerciseLaunchTranslations } from "./launch-translations.mjs";
import { exerciseLicenseDialog } from "./licenses.mjs";
import { exerciseLowMapPanes } from "./low-map-panes.mjs";
import { exerciseMapChipsFit } from "./map-chips.mjs";
import { exerciseMapLayersMenu } from "./map-layers.mjs";
import { exerciseMapMoves } from "./map-moves.mjs";
import { exerciseForecastMapPanel } from "./map-panel.mjs";
import { exerciseMapSearch } from "./map-search.mjs";
import { exerciseMapSheetsAndAddress } from "./map-sheets-address.mjs";
import { exerciseMapTap } from "./map-tap.mjs";
import { exerciseModelChoice } from "./model-choice.mjs";
import { exerciseNarrowScreen } from "./narrow-screen.mjs";
import { exerciseNearMe } from "./near-me.mjs";
import { exerciseOffline } from "./offline.mjs";
import { exerciseOpenedPlaces } from "./opened-places.mjs";
import { exercisePanes } from "./panes.mjs";
import { exercisePhoneLandscape } from "./phone-landscape.mjs";
import { exercisePhonePortrait } from "./phone-portrait.mjs";
import { exercisePlaceActions } from "./place-actions.mjs";
import { exercisePlaceName } from "./place-name.mjs";
import { exercisePlacesSheets } from "./places-sheets.mjs";
import { exercisePreferences } from "./preferences.mjs";
import { exerciseSavedFavorite } from "./saved-favorite.mjs";
import { exerciseSettingsOnForecast } from "./settings-on-forecast.mjs";
import { exerciseSharedFavorites } from "./shared-favorites.mjs";
import { exerciseSoftwareCompositing } from "./software-compositing.mjs";
import { exerciseSortByDistanceFromDevice } from "./sort-by-distance.mjs";
import { exerciseStartup } from "./startup-page.mjs";
import { exerciseStorageNotice } from "./storage-notice.mjs";
import { exerciseStuveHour } from "./stuve-hour.mjs";
import { exerciseMissingTerrain, exerciseTerrainRequests } from "./terrain.mjs";
import { exerciseTouch } from "./touch.mjs";
import { exerciseUnresponsiveDatabase } from "./unresponsive-database.mjs";
import { exerciseWideWindows } from "./wide-windows.mjs";
import { exerciseZoomButtons } from "./zoom-buttons.mjs";

/**
 * The scenarios of the browser gate. Each gets a browser and a page of its own, with nothing stored and network mocks
 * in their first state, so it runs alone (`--only <name>`), in any order and beside others.
 *
 * - `seconds`: about how long it takes on a GitHub runner, four at a time; the longest start first, and the shards are
 *   balanced by it.
 * - `alone`: it measures time, so nothing else runs meanwhile.
 * - `throttled`: WEB_GATE_CPU_THROTTLE slows its page.
 * - `bundledLaunchSites`: it sees the whole launch-site database, as the APK ships it, instead of the fixture that
 *   every other scenario sees.
 * - `startTime`: when its page clock starts at the forecast location, instead of 10:00.
 * - `chromeArguments`: more arguments for its browser.
 * - `run`: gets the page: its DevTools `client`, the `origin` and the `appUrl` of the site, the `apiMocks`, and the
 *   `debuggerUrl` of the browser for more pages. What it returns goes to the report.
 */
export const SCENARIOS = Object.freeze([
  {
    name: "first-start",
    seconds: 3,
    alone: true,
    run: ({ client, appUrl, apiMocks }) => exerciseFirstStart(client, appUrl, apiMocks),
  },
  {
    name: "forecast-views",
    seconds: 16,
    run: async ({ client, appUrl }) => {
      await openSharedForecast(client, appUrl);
      const forecastModes = await exerciseForecastModes(client);
      await exerciseModelSheet(client);
      return { forecastModes };
    },
  },
  {
    name: "first-map",
    seconds: 13,
    run: ({ client, appUrl, apiMocks }) => exerciseFirstMap(client, appUrl, apiMocks),
  },
  { name: "chart-controls", seconds: 24, run: ({ client, appUrl }) => exerciseChartControls(client, appUrl) },
  { name: "favorite-editor", seconds: 19, run: ({ client, appUrl }) => exerciseFavoriteEditor(client, appUrl) },
  { name: "map-panel", seconds: 20, run: ({ client, appUrl }) => exerciseForecastMapPanel(client, appUrl) },
  { name: "saved-favorite", seconds: 16, run: ({ client, appUrl }) => exerciseSavedFavorite(client, appUrl) },
  { name: "preferences", seconds: 14, run: ({ client, appUrl }) => exercisePreferences(client, appUrl) },
  { name: "launch-sites", seconds: 10, run: ({ client, appUrl, apiMocks }) => exerciseLaunchSites(client, appUrl, apiMocks) },
  {
    name: "bundled-launch-sites",
    seconds: 12,
    bundledLaunchSites: true,
    run: ({ client, appUrl, apiMocks }) => exerciseLaunchSites(client, appUrl, apiMocks),
  },
  { name: "launch-translations", seconds: 10, run: ({ client, appUrl }) => exerciseLaunchTranslations(client, appUrl) },
  {
    name: "places-sheets",
    seconds: 16,
    run: ({ client, appUrl, apiMocks }) => exercisePlacesSheets(client, appUrl, apiMocks),
  },
  {
    name: "about",
    seconds: 12,
    run: async ({ client, appUrl }) => {
      await exerciseAboutScreen(client, appUrl);
      return { aboutLinks: await exerciseAboutLinks(client, appUrl) };
    },
  },
  { name: "licenses", seconds: 6, run: ({ client, appUrl }) => exerciseLicenseDialog(client, appUrl) },
  {
    name: "offline",
    seconds: 29,
    run: ({ client, origin, appUrl, apiMocks }) => exerciseOffline(client, origin, appUrl, apiMocks),
  },
  { name: "language", seconds: 12, run: ({ client, appUrl }) => exerciseLanguage(client, appUrl) },
  { name: "dialogs-over-map", seconds: 27, run: ({ client, appUrl }) => exerciseDialogsOverMap(client, appUrl) },
  {
    name: "dialogs-accessibility",
    seconds: 10,
    run: ({ client, appUrl, apiMocks }) => exerciseDialogsThroughAccessibility(client, appUrl, apiMocks),
  },
  {
    name: "dialogs-short-screen",
    seconds: 16,
    run: ({ client, appUrl }) => exerciseDialogsOnShortScreen(client, appUrl),
  },
  {
    name: "narrow-screen",
    seconds: 22,
    run: ({ client, appUrl, apiMocks }) => exerciseNarrowScreen(client, appUrl, apiMocks),
  },
  { name: "storage-notice", seconds: 44, run: ({ client, appUrl }) => exerciseStorageNotice(client, appUrl) },
  {
    name: "shared-favorites",
    seconds: 18,
    run: ({ client, appUrl, apiMocks }) => exerciseSharedFavorites(client, appUrl, apiMocks),
  },
  {
    name: "phone-portrait",
    seconds: 29,
    run: ({ client, appUrl, apiMocks }) => exercisePhonePortrait(client, appUrl, apiMocks),
  },
  { name: "place-name", seconds: 16, run: ({ client, appUrl }) => exercisePlaceName(client, appUrl) },
  { name: "map-tap", seconds: 16, run: ({ client, appUrl, apiMocks }) => exerciseMapTap(client, appUrl, apiMocks) },
  { name: "day-row", seconds: 34, run: ({ client, appUrl, apiMocks }) => exerciseDayRow(client, appUrl, apiMocks) },
  { name: "touch", seconds: 28, run: ({ client, appUrl, apiMocks }) => exerciseTouch(client, appUrl, apiMocks) },
  {
    name: "model-choice",
    seconds: 13,
    run: ({ client, appUrl, apiMocks }) => exerciseModelChoice(client, appUrl, apiMocks),
  },
  {
    name: "terrain",
    seconds: 14,
    run: ({ client, appUrl, apiMocks }) => exerciseTerrainRequests(client, appUrl, apiMocks),
  },
  {
    name: "missing-terrain",
    seconds: 25,
    run: ({ client, appUrl, apiMocks }) => exerciseMissingTerrain(client, appUrl, apiMocks),
  },
  { name: "foehn", seconds: 37, run: ({ client, appUrl, apiMocks }) => exerciseFoehn(client, appUrl, apiMocks) },
  { name: "stuve-hour", seconds: 35, run: ({ client, appUrl, apiMocks }) => exerciseStuveHour(client, appUrl, apiMocks) },
  {
    name: "settings-on-forecast",
    seconds: 16,
    run: ({ client, appUrl }) => exerciseSettingsOnForecast(client, appUrl),
  },
  {
    name: "history",
    seconds: 23,
    throttled: true,
    run: ({ client, appUrl, apiMocks }) => exerciseHistory(client, appUrl, apiMocks),
  },
  {
    name: "place-actions",
    seconds: 28,
    throttled: true,
    run: ({ client, appUrl }) => exercisePlaceActions(client, appUrl),
  },
  {
    name: "panes",
    seconds: 46,
    throttled: true,
    run: ({ client, appUrl, apiMocks }) => exercisePanes(client, appUrl, apiMocks),
  },
  {
    name: "map-pane-wait",
    seconds: 34,
    throttled: true,
    run: ({ client, appUrl, apiMocks }) => exerciseWaitBesideMapPane(client, appUrl, apiMocks),
  },
  {
    name: "map-panel-wait",
    seconds: 36,
    throttled: true,
    run: ({ client, appUrl, apiMocks }) => exerciseWaitOverMapPanel(client, appUrl, apiMocks),
  },
  {
    name: "map-moves",
    seconds: 34,
    throttled: true,
    run: ({ client, appUrl, apiMocks }) => exerciseMapMoves(client, appUrl, apiMocks),
  },
  {
    name: "opened-places",
    seconds: 85,
    throttled: true,
    run: ({ client, appUrl, apiMocks }) => exerciseOpenedPlaces(client, appUrl, apiMocks),
  },
  {
    name: "map-layers",
    seconds: 37,
    throttled: true,
    run: ({ client, appUrl }) => exerciseMapLayersMenu(client, appUrl),
  },
  {
    name: "low-map-panes",
    seconds: 72,
    throttled: true,
    run: ({ client, appUrl, apiMocks }) => exerciseLowMapPanes(client, appUrl, apiMocks, 16),
  },
  {
    // At 1.3 times the default font.
    name: "low-map-panes-large-font",
    seconds: 58,
    throttled: true,
    run: ({ client, appUrl, apiMocks }) => exerciseLowMapPanes(client, appUrl, apiMocks, 21),
  },
  {
    name: "map-sheets-address",
    seconds: 60,
    run: ({ client, appUrl, apiMocks }) => exerciseMapSheetsAndAddress(client, appUrl, apiMocks),
  },
  {
    name: "phone-landscape",
    seconds: 42,
    throttled: true,
    run: ({ client, appUrl, apiMocks }) => exercisePhoneLandscape(client, appUrl, apiMocks),
  },
  {
    name: "wide-windows",
    seconds: 36,
    throttled: true,
    run: ({ client, appUrl }) => exerciseWideWindows(client, appUrl),
  },
  {
    name: "keyboard-refresh",
    seconds: 23,
    throttled: true,
    run: ({ client, appUrl, apiMocks }) => exerciseKeyboardRefresh(client, appUrl, apiMocks),
  },
  {
    name: "keyboard-focus",
    seconds: 40,
    throttled: true,
    run: ({ client, appUrl, apiMocks }) => exerciseKeyboardFocus(client, appUrl, apiMocks),
  },
  {
    name: "full-map",
    seconds: 18,
    run: ({ client, origin, appUrl, apiMocks }) => exerciseFullMap(client, origin, appUrl, apiMocks),
  },
  {
    name: "near-me",
    seconds: 49,
    run: ({ client, origin, appUrl, apiMocks }) => exerciseNearMe(client, origin, appUrl, apiMocks),
  },
  {
    name: "favorites-on-map",
    seconds: 14,
    run: ({ client, appUrl, apiMocks }) => exerciseFavoritesOnMap(client, appUrl, apiMocks),
  },
  {
    name: "sort-by-distance",
    seconds: 15,
    run: ({ client, origin, appUrl }) =>
      exerciseSortByDistanceFromDevice(client, origin, mapUrlOf(appUrl), forecastUrl(appUrl, MOCK_LOCATION, "thermic")),
  },
  { name: "map-chips", seconds: 6, run: ({ client, appUrl }) => exerciseMapChipsFit(client, mapUrlOf(appUrl)) },
  { name: "zoom-buttons", seconds: 38, run: ({ client, appUrl }) => exerciseZoomButtons(client, mapUrlOf(appUrl)) },
  {
    name: "map-search-phone",
    seconds: 13,
    run: ({ client, appUrl, apiMocks }) => exerciseMapSearch(client, mapUrlOf(appUrl), apiMocks, 390),
  },
  {
    name: "map-search-desktop",
    seconds: 17,
    run: ({ client, appUrl, apiMocks }) => exerciseMapSearch(client, mapUrlOf(appUrl), apiMocks, 1440),
  },
  {
    name: "software-compositing",
    seconds: 12,
    chromeArguments: ["--use-gl=swiftshader"],
    run: ({ client, appUrl, apiMocks }) => exerciseSoftwareCompositing(client, appUrl, apiMocks),
  },
  { name: "startup-page", seconds: 17, run: ({ appUrl, debuggerUrl }) => exerciseStartup(debuggerUrl, appUrl) },
  {
    name: "day-links",
    seconds: 19,
    run: ({ client, appUrl, apiMocks }) => exerciseDayLinks(client, appUrl, apiMocks),
  },
  {
    name: "unresponsive-database",
    seconds: 24,
    run: ({ client, appUrl, apiMocks }) => exerciseUnresponsiveDatabase(client, appUrl, apiMocks),
  },
  {
    name: "after-midnight",
    seconds: 11,
    startTime: "00:30",
    run: ({ client, appUrl, apiMocks }) => exerciseAfterMidnight(client, appUrl, apiMocks),
  },
  {
    name: "today-of-browser",
    seconds: 9,
    startTime: "14:00",
    run: ({ client, appUrl, apiMocks }) => exerciseTodayOfBrowser(client, appUrl, apiMocks),
  },
  {
    name: "history-limit",
    seconds: 10,
    run: ({ client, appUrl, apiMocks }) => exerciseHistoryLimit(client, appUrl, apiMocks),
  },
  {
    name: "broken-favorites",
    seconds: 15,
    run: ({ client, appUrl, apiMocks, debuggerUrl }) =>
      exerciseBrokenFavorites(client, appUrl, apiMocks, debuggerUrl),
  },
]);
