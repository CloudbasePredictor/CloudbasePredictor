import { forecastUrl, openWithFavorites, recentLatitudes, waitForForecastReady } from "../lib/app.mjs";
import { check, checkEventually } from "../lib/checks.mjs";
import { MOCK_FAVORITE, MOCK_LOCATION, config } from "../lib/config.mjs";
import {
  accessibilitySnapshot,
  clickAccessibleControl,
  clickControlWithMouse,
  clickRestingControlWithMouse,
  evaluate,
  findAccessibleControl,
  reloadCurrentPage,
  waitForAccessibility,
  waitForAccessibleControl,
  waitForExpression,
} from "../lib/page.mjs";
import { delay } from "../lib/util.mjs";

// Back of the browser and the Back buttons of the pages must agree.
export async function exerciseHistory(client, appUrl, apiMocks) {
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
  const checkRecent = (label, latitudes) => checkEventually(
    label, () => recentLatitudes(client), (recent) => recent.join() === latitudes.join(),
  );
  await checkRecent("the place of a link is recent", [MOCK_LOCATION.latitude]);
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
  await checkRecent("a place of the list of places is recent", [second.latitude, MOCK_LOCATION.latitude]);
  await clickControlWithMouse(client, "Edit favorite", timeout);
  await waitForAccessibleControl(client, "Cancel", timeout, "editor of the second favorite");
  apiMocks.location = MOCK_LOCATION;
  await evaluate(client, "history.back()");
  await waitForAccessibleControl(client, name, timeout, "first favorite again");
  await checkEventually(
    "going back closes the editor of the other place",
    async () => findAccessibleControl(await accessibilitySnapshot(client), "Cancel") === undefined,
    (isClosed) => isClosed,
  );

  await reloadCurrentPage(client);
  await waitForAccessibleControl(client, name, config.browser.forecastReadyTimeoutMillis, "first favorite after a reload");
  await delay(500);
  const recentAfterReload = await recentLatitudes(client);
  check(
    "going back and a reload leave the order of the recent places",
    recentAfterReload.join() === [second.latitude, MOCK_LOCATION.latitude].join(),
    recentAfterReload.join(),
  );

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
