import { openWithFavorites, waitForForecastReady } from "../lib/app.mjs";
import { check, checkEventually } from "../lib/checks.mjs";
import { MOCK_LOCATION, config } from "../lib/config.mjs";
import { clickControlWithMouse, clickPoint, elementCenter, evaluate, reloadCurrentPage, waitForExpression } from "../lib/page.mjs";

const MAP_IS_LOADED = `document.querySelector(".cloudbase-map-canvas canvas") !== null &&
  document.querySelector(".cloudbase-map-root .cloudbase-map-status")?.innerText === ""`;

// An empty place on the map of a phone: the pin moves from the middle of the map to the point that was
// clicked, the card names the coordinates, and "Show forecast" asks for exactly those.
export async function exerciseMapTap(client, appUrl, apiMocks) {
  const size = { width: 360, height: 740 };
  const query = new URLSearchParams({ lat: MOCK_LOCATION.latitude, lon: MOCK_LOCATION.longitude, name: MOCK_LOCATION.name });
  await openWithFavorites(client, `${appUrl}#/map?${query}`, size);
  // The card names the chosen place, and the pin with that title is not a favorite.
  const readMap = () => evaluate(client, `(() => {
    const center = (element) => {
      const { x, y, width, height } = element.getBoundingClientRect();
      return { x: x + width / 2, y: y + height / 2 };
    };
    const canvas = document.querySelector(".cloudbase-map-canvas canvas");
    const card = document.querySelector(".cloudbase-map-selection-card");
    const name = document.querySelector(".cloudbase-map-selection-label")?.textContent;
    const pin = [...document.querySelectorAll(".maplibregl-marker:not(.cloudbase-favorite-marker)")]
      .find((element) => element.title === name);
    if (!canvas || !pin || card?.style.display !== "flex") return null;
    return { name, map: center(canvas), pin: center(pin) };
  })()`);
  await waitForExpression(
    client,
    MAP_IS_LOADED,
    config.browser.mapMountTimeoutMillis,
    "loaded map before the click",
  );
  const before = await readMap();
  check("map starts with the place of its link", before?.name === MOCK_LOCATION.name, JSON.stringify(before));
  const move = { x: -90, y: -110 };
  const target = { x: before.map.x + move.x, y: before.map.y + move.y };
  const isEmpty = await evaluate(client, `document.elementFromPoint(${target.x}, ${target.y})?.tagName === "CANVAS"`);
  check("the clicked place on the map is empty", isEmpty, JSON.stringify(target));

  await clickPoint(client, target);
  let after = null;
  await checkEventually(
    "a click on an empty place moves the pin there",
    async () => (after = await readMap()),
    (state) => state !== null && /^-?[\d.]+, -?[\d.]+$/u.test(state.name) &&
      Math.abs(state.pin.x - before.pin.x - move.x) <= 2 && Math.abs(state.pin.y - before.pin.y - move.y) <= 2,
  );
  // The card rounds the coordinates to four decimals, about 10 m; the forecast is for the clicked point.
  const [latitude, longitude] = (after?.name ?? "").split(", ").map(Number);
  const isNamed = (request) => Math.abs(Number(request.latitude) - latitude) <= 0.00005 &&
    Math.abs(Number(request.longitude) - longitude) <= 0.00005;
  // The exact point is not known from the card, so the request is checked against the card below.
  apiMocks.location = null;
  const earlierRequests = apiMocks.forecastRequestParams.length;
  await clickControlWithMouse(client, "Show forecast", config.browser.interactionTimeoutMillis);
  await checkEventually(
    "Show forecast requests the clicked coordinates that the card names",
    () => apiMocks.forecastRequestParams.slice(earlierRequests),
    (requests) => requests.length === 1 && isNamed(requests[0]) && /^-?\d+\.\d{4}, -?\d+\.\d{4}$/u.test(after?.name ?? ""),
  );
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast of the clicked place");
  apiMocks.location = MOCK_LOCATION;
  return { before, after, overTheLine: await clickOverTheDateLine(client, appUrl, apiMocks) };
}

// With two favorites the app would start with their list over the map.
const NO_LIST_AT_START = { schemaVersion: 1, booleans: { start_with_favorites: false } };

// MapLibre counts on over the 180th meridian (180.01 for -179.99), where no forecast and no link would take it. The
// map of Taveuni, right before that line: a favorite on each side shows, and a click behind the line gives a place
// that its forecast and a reload keep.
async function clickOverTheDateLine(client, appUrl, apiMocks) {
  const favorite = (name, longitude) => ({ id: `place:${name}`, name, latitude: -16.8, longitude, isFavorite: true });
  const places = [favorite("Before the line", 179.92), favorite("Behind the line", -179.97)];
  const query = new URLSearchParams({ lat: -16.8, lon: 179.95 });
  await openWithFavorites(client, `${appUrl}#/map?${query}`, { width: 360, height: 740 }, places, NO_LIST_AT_START);
  await waitForExpression(client, MAP_IS_LOADED, config.browser.mapMountTimeoutMillis, "loaded map at the date line");
  const pins = await evaluate(client, `[...document.querySelectorAll(".cloudbase-favorite-marker")].map((element) => {
    const { x, width } = element.getBoundingClientRect();
    return { name: element.title, x: x + width / 2 };
  }).sort((a, b) => a.x - b.x)`);
  check(
    "the favorites on both sides of the 180th meridian are on the map",
    pins.map((pin) => pin.name).join() === "Before the line,Behind the line" && pins[0].x > 0 && pins[1].x < 360,
    JSON.stringify(pins),
  );

  const map = await elementCenter(client, ".cloudbase-map-canvas canvas");
  // At the zoom of a link 90 px are about 0.06 degrees.
  await clickPoint(client, { x: map.x + 90, y: map.y - 110 });
  const label = `document.querySelector(".cloudbase-map-selection-label")?.textContent`;
  await checkEventually(
    "a click behind the 180th meridian names the western longitude",
    () => evaluate(client, label),
    (name) => /^-16\.\d{4}, -179\.9\d{3}$/u.test(name ?? ""),
  );
  const longitudeOfCard = Number((await evaluate(client, label)).split(", ")[1]);
  apiMocks.location = null;
  const earlierRequests = apiMocks.forecastRequestParams.length;
  await clickControlWithMouse(client, "Show forecast", config.browser.interactionTimeoutMillis);
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast behind the date line");
  await reloadCurrentPage(client);
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "reloaded forecast behind the date line");
  const longitudes = apiMocks.forecastRequestParams.slice(earlierRequests).map((request) => Number(request.longitude));
  const inAddress = await evaluate(client, `Number(new URLSearchParams(location.hash.split("?")[1]).get("lon"))`);
  check(
    "the forecast behind the 180th meridian and its reload stay at the clicked place",
    longitudes.length > 0 && [...longitudes, inAddress].every((longitude) => Math.abs(longitude - longitudeOfCard) <= 0.0001),
    JSON.stringify({ longitudeOfCard, longitudes, inAddress }),
  );
  apiMocks.location = MOCK_LOCATION;
  return { pins, longitudeOfCard, longitudes, inAddress };
}
