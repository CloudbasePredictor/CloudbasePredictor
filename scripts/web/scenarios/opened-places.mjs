import { forecastUrl, mapBounds, openWithFavorites, waitForForecastReady, waitForMap } from "../lib/app.mjs";
import { check, checkEventually } from "../lib/checks.mjs";
import { MOCK_LOCATION, USER_STATE_STORAGE_KEY, config } from "../lib/config.mjs";
import {
  clickAccessibleControl,
  clickControlWithMouse,
  clickPoint,
  dragMouse,
  elementCenter,
  evaluate,
  waitForExpression,
} from "../lib/page.mjs";
import { delay } from "../lib/util.mjs";

const timeout = config.browser.interactionTimeoutMillis;

const START = { latitude: 47.65, longitude: 11.4, zoom: 9 };
/** A launch site of the fixture. */
const SITE = { name: "Lenggries Sud", latitude: 47.68, longitude: 11.55 };
const FAVORITE = { id: "place:hill", name: "My hill", latitude: 47.52, longitude: 11.72, isFavorite: true };
const FLAG = `.cloudbase-launch-marker[title="${SITE.name}"]`;
const SEARCH_ROW = ".cloudbase-map-search-panel [role=option]";
/** The second of rest after which a map loads the place in its middle, and the time to notice it. */
const REST_MILLIS = 1_700;

/** The ways to open a place on a map that stands alone; an empty point tells its place by the address. */
const FLAG_WAY = { way: "a launch-site flag", place: SITE, open: async (client) => clickPoint(client, await elementCenter(client, FLAG)) };
const POINT_WAY = {
  way: "an empty point",
  open: async (client) => {
    const { x, y, width, height } = await mapBounds(client);
    await clickPoint(client, { x: x + width * 0.3, y: y + height * 0.45 });
  },
};
const FAVORITES_WAY = {
  way: "the list of favorites",
  place: FAVORITE,
  open: async (client) => {
    await clickAccessibleControl(client, "Favorites", timeout);
    // The sheet lays out its rows again as it comes in.
    await delay(500);
    await clickAccessibleControl(client, FAVORITE.name, timeout);
  },
};
const SEARCH_WAY = {
  way: "the search",
  place: FAVORITE,
  open: async (client) => {
    await clickPoint(client, await elementCenter(client, ".cloudbase-map-search-input"));
    await client.send("Input.insertText", { text: FAVORITE.name });
    await waitForExpression(client, `document.querySelector("${SEARCH_ROW}") !== null`, timeout, "favorite in the search");
    await clickPoint(client, await elementCenter(client, SEARCH_ROW));
  },
};
const LINK_WAY = {
  way: "a link",
  place: MOCK_LOCATION,
  open: (client) => evaluate(client, `location.hash = ${JSON.stringify(new URL(forecastUrl("http://app/", MOCK_LOCATION, "thermic")).hash)}`),
};

/**
 * A place that opens on a map alone: its forecast takes a part of the map while the map flies there, and all the same
 * the map stops at the place and the forecast stays that of the place. A move of the user still takes the forecast
 * along, also one that interrupts the flight.
 */
export async function exerciseOpenedPlaces(client, appUrl, apiMocks) {
  apiMocks.location = null;
  // A phone on its side opens a link without the map.
  for (const { label, size, motion = "", ways } of [
    {
      label: "desktop",
      size: { width: 1280, height: 800 },
      ways: [FLAG_WAY, POINT_WAY, FAVORITES_WAY, SEARCH_WAY, LINK_WAY],
    },
    { label: "reduced motion", size: { width: 1280, height: 800 }, motion: "reduce", ways: [FLAG_WAY, SEARCH_WAY] },
    { label: "tablet", size: { width: 800, height: 1280 }, ways: [FLAG_WAY, FAVORITES_WAY] },
    { label: "phone on its side", size: { width: 740, height: 360 }, ways: [FLAG_WAY, SEARCH_WAY] },
  ]) {
    await client.send("Emulation.setEmulatedMedia", { features: [{ name: "prefers-reduced-motion", value: motion }] });
    for (const { way, place, open } of ways) {
      const step = `${label}, ${way}`;
      await openMapAlone(client, appUrl, size, step);
      const earlierRequests = apiMocks.forecastRequestParams.length;
      await open(client);
      await waitForExpression(client, `location.hash.startsWith("#/forecast")`, timeout, `${step}: forecast`);
      await checkShown(client, step, place ?? toPlace((await shownPlaces(client)).forecast));
      const requests = apiMocks.forecastRequestParams.slice(earlierRequests).map(({ latitude }) => latitude);
      check(`${step}: no other forecast loads`, new Set(requests).size <= 1, requests.join());
    }
  }
  await client.send("Emulation.setEmulatedMedia", { features: [] });
  await openFromRailAfterMove(client, appUrl);
  await interruptFlight(client, appUrl);
}

/** "Forecast" in the rail goes back to the place of the closed forecast, from wherever the map is meanwhile. */
async function openFromRailAfterMove(client, appUrl) {
  await openWithFavorites(client, forecastUrl(appUrl, MOCK_LOCATION, "thermic"), { width: 1280, height: 800 });
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast before the rail");
  await waitForMap(client, "map before the rail");
  await clickControlWithMouse(client, "Close forecast", timeout);
  await waitForExpression(client, `document.querySelector(".cloudbase-map-root")?.clientWidth === 1200`, timeout, "map alone");
  await delay(700);
  await moveMap(client);
  await checkEventually(
    "the map alone moves away from the place", () => shownPlaces(client), ({ map }) => !isAt(map, MOCK_LOCATION),
  );
  await clickControlWithMouse(client, "Forecast", timeout);
  await waitForExpression(client, `location.hash.startsWith("#/forecast")`, timeout, "forecast from the rail");
  await checkShown(client, "the rail after a move of the map", MOCK_LOCATION);
}

async function interruptFlight(client, appUrl) {
  await openMapAlone(client, appUrl, { width: 1280, height: 800 }, "interrupted flight");
  // The search zooms in to 12, which takes about two seconds.
  await SEARCH_WAY.open(client);
  await waitForExpression(client, `document.querySelector(".cloudbase-map-root").clientWidth < 900`, timeout, "both panes");
  await moveMap(client);
  await checkEventually(
    "a move that interrupts the flight takes the forecast along",
    () => shownPlaces(client),
    ({ forecast, map, zoom }) => zoom < 12 && !isAt(map, FAVORITE) && isAt(forecast, toPlace(map)),
  );
}

async function openMapAlone(client, appUrl, size, label) {
  // The map of the page before would store its own middle again when the window changes.
  await client.send("Page.navigate", { url: `${appUrl}build-info.json` });
  await waitForExpression(client, `location.pathname.endsWith("build-info.json")`, timeout, `${label}: page without the app`);
  await openWithFavorites(client, `${appUrl}#/map`, size, [FAVORITE], {
    schemaVersion: 1,
    strings: {
      map_camera_latitude: `${START.latitude}`,
      map_camera_longitude: `${START.longitude}`,
      map_camera_zoom: `${START.zoom}`,
    },
    booleans: { start_with_favorites: false },
    floats: {},
  });
  await waitForExpression(
    client, `document.querySelector(${JSON.stringify(FLAG)}) !== null`, config.browser.mapMountTimeoutMillis, `${label}: map`,
  );
  await delay(500);
}

/** Drags the map from beside its middle, where the pins are. */
async function moveMap(client) {
  const { x, y, width, height } = await mapBounds(client);
  const from = { x: x + width / 2 + 60, y: y + height / 2 + 60 };
  await dragMouse(client, from, { x: from.x - 100, y: from.y - 80 });
}

/** The place of the forecast by the address, and the middle of the map as it is stored after each move. */
function shownPlaces(client) {
  return evaluate(client, `(() => {
    const address = new URLSearchParams(location.hash.split("?")[1]);
    const { strings } = JSON.parse(localStorage.getItem(${JSON.stringify(USER_STATE_STORAGE_KEY)}));
    return {
      forecast: [Number(address.get("lat")), Number(address.get("lon"))],
      map: [Number(strings.map_camera_latitude), Number(strings.map_camera_longitude)],
      zoom: Number(strings.map_camera_zoom),
    };
  })()`);
}

const toPlace = ([latitude, longitude]) => ({ latitude, longitude });

/** Within about 2 m. */
const isAt = ([latitude, longitude], place) =>
  Math.abs(latitude - place.latitude) < 0.00002 && Math.abs(longitude - place.longitude) < 0.00002;

async function checkShown(client, label, place) {
  const isShown = ({ forecast, map }) => isAt(forecast, place) && isAt(map, place);
  await checkEventually(`${label}: the map stops at the opened place`, () => shownPlaces(client), isShown, 5_000);
  await delay(REST_MILLIS);
  const later = await shownPlaces(client);
  check(`${label}: the forecast stays that of the opened place`, isShown(later), JSON.stringify({ place, ...later }));
}
