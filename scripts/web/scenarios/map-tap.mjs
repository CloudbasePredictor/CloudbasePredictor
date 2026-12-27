import { openWithFavorites, waitForForecastReady } from "../lib/app.mjs";
import { check, checkEventually } from "../lib/checks.mjs";
import { MOCK_LOCATION, config } from "../lib/config.mjs";
import { clickControlWithMouse, clickPoint, evaluate, waitForExpression } from "../lib/page.mjs";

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
    `document.querySelector(".cloudbase-map-canvas canvas") !== null &&
      document.querySelector(".cloudbase-map-root .cloudbase-map-status")?.innerText === ""`,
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
  return { before, after };
}
