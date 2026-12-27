import { openWithFavorites, waitForForecastReady } from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import { MOCK_LOCATION, config } from "../lib/config.mjs";
import { accessibilitySnapshot, evaluate, findAccessibleControl, waitForExpression } from "../lib/page.mjs";
import { LAUNCH_SITES_PATH } from "../lib/static-server.mjs";
import { delay } from "../lib/util.mjs";

// A favorite must open as itself: from the flag it shares with a launch site, and from its own pin
// although another favorite within reach comes first in the list.
export async function exerciseFavoritesOnMap(client, appUrl, apiMocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  // From the server, which gives the page the same ones.
  const readLaunchSites = async (path) => (await fetch(`${appUrl}${LAUNCH_SITES_PATH}/${path}`)).json();
  const [tile] = (await readLaunchSites("manifest.json")).tiles;
  const [site] = (await readLaunchSites(tile.path)).features;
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
    // Beside a flag the card tells the launch site; a pin alone gives its name in place of the point of the address,
    // which would open without a name.
    if (!isShared) {
      await waitForExpression(
        client,
        `document.querySelector(".cloudbase-map-selection-label")?.textContent.includes("My hill") === true`,
        timeout,
        `${label}: name on the card`,
      );
    }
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
