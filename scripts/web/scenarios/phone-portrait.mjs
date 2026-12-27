import { chartBounds, forecastUrl, openWithFavorites, waitForForecastReady } from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import { MOCK_LOCATION, config } from "../lib/config.mjs";
import {
  INTERACTIVE_ROLES,
  accessibilitySnapshot,
  clickAccessibleControl,
  clickControlWithMouse,
  cutControls,
  findAccessibleControl,
  pressKey,
  waitForAccessibility,
  waitForAccessibleControl,
} from "../lib/page.mjs";
import { delay } from "../lib/util.mjs";

// A phone in portrait has no navigation bars: the forecast leads to the map, and the map to the
// favorites and the settings. The other favorites are in reach from the star on every forecast.
export async function exercisePhonePortrait(client, appUrl, apiMocks) {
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
