import { isPlacesListOpen, saveFirstFavorite } from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import { FAVORITES_STORAGE_KEY, MOCK_LOCATION, config } from "../lib/config.mjs";
import {
  clickAccessibleControl,
  findAccessibleControl,
  localStorageHas,
  reloadCurrentPage,
  waitForAccessibility,
} from "../lib/page.mjs";

export async function exerciseSavedFavorite(client, appUrl) {
  check("no favorite is stored before the first save", !await localStorageHas(client, FAVORITES_STORAGE_KEY));
  await saveFirstFavorite(client, appUrl);
  const favoriteStorageBeforeReload = await localStorageHas(client, FAVORITES_STORAGE_KEY);
  check("favorite is written to durable browser storage", favoriteStorageBeforeReload);

  // On a phone the list of favorites opens from the Favorites chip on the map, as in the Android app. It is
  // the list of places: the name of a favorite is the button that opens its forecast.
  const favoritesListShows = (nodes) =>
    isPlacesListOpen(nodes) && findAccessibleControl(nodes, MOCK_LOCATION.name) !== undefined;
  const waitFavoritesList = (label) =>
    waitForAccessibility(client, favoritesListShows, config.browser.interactionTimeoutMillis, label)
      .then(() => true, () => false);
  await clickAccessibleControl(client, "Open map", config.browser.interactionTimeoutMillis);
  await clickAccessibleControl(client, "Favorites", config.browser.interactionTimeoutMillis);
  const favoriteBeforeReload = await waitFavoritesList("Favorites dialog");
  check("Favorites dialog displays the saved location", favoriteBeforeReload, MOCK_LOCATION.name);
  await clickAccessibleControl(client, "Close", config.browser.interactionTimeoutMillis);

  await reloadCurrentPage(client);
  await clickAccessibleControl(client, "Favorites", config.browser.interactionTimeoutMillis);
  const favoriteAfterReload = await waitFavoritesList("Favorites dialog after reload");
  const favoriteStorageAfterReload = await localStorageHas(client, FAVORITES_STORAGE_KEY);
  check("favorite remains visible after reload", favoriteAfterReload, MOCK_LOCATION.name);
  check("favorite storage remains present after reload", favoriteStorageAfterReload);
  await clickAccessibleControl(client, "Close", config.browser.interactionTimeoutMillis);
  return {
    name: MOCK_LOCATION.name,
    visibleBeforeReload: favoriteBeforeReload,
    visibleAfterReload: favoriteAfterReload,
    storageBeforeReload: favoriteStorageBeforeReload,
    storageAfterReload: favoriteStorageAfterReload,
  };
}
