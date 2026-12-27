import { isPlacesHeading, isPlacesListOpen, openWithFavorites, waitForForecastReady } from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import { MOCK_FAVORITE, MOCK_LOCATION, config } from "../lib/config.mjs";
import {
  clickAccessibleControl,
  clickControlWithMouse,
  clickPoint,
  evaluate,
  findAccessibleControl,
  nodeBounds,
  waitForAccessibility,
  waitForExpression,
} from "../lib/page.mjs";

// Once the map has found the device, the favorites on the map and the list of places of the forecast say how far
// each is from it and offer to sort them by that distance; by name, Brauneck comes before Zurich.
export async function exerciseSortByDistanceFromDevice(client, origin, mapUrl, forecastAddress) {
  const timeout = config.browser.interactionTimeoutMillis;
  const zurich = { id: "place:47.3769:8.5417", name: "Zurich", latitude: 47.3769, longitude: 8.5417, isFavorite: true };
  // Far from the device; by name, and from the place of the forecast, it comes before Zurich.
  const garmisch = { id: "place:47.4917:11.0955", name: "Garmisch", latitude: 47.4917, longitude: 11.0955, isFavorite: true };
  const sortName = "Nearest to me";
  const rowTop = async (nodes, name) => {
    // The row says the distance after the name; the heading of the forecast has the name alone.
    const row = nodes.find((node) => node.role === "button" && node.name.trim().startsWith(`${name} `));
    return row === undefined ? null : (await nodeBounds(client, row.backendDOMNodeId)).y;
  };
  const sortsByDevice = async (label, farther) => {
    const offered = await waitForAccessibility(
      client,
      (nodes) => findAccessibleControl(nodes, sortName) !== undefined,
      timeout,
      `${label}: ${sortName}`,
    );
    const before = [await rowTop(offered, farther), await rowTop(offered, zurich.name)];
    const isFromYou = offered.some((node) => node.name.includes("from you"));
    await clickAccessibleControl(client, sortName, timeout);
    const sorted = await waitForAccessibility(
      client,
      (nodes) => nodes.some((node) => node.name.trim().toLowerCase() === "by distance from you"),
      timeout,
      `${label}: sorted by distance`,
    );
    const after = [await rowTop(sorted, farther), await rowTop(sorted, zurich.name)];
    return { before, after, isFromYou };
  };

  // The location is allowed only once the list has been seen without it: a map that may use it finds the
  // device by itself, maybe before the list opens.
  await client.send("Browser.resetPermissions");
  await openWithFavorites(client, mapUrl, { width: 390, height: 844 }, [MOCK_FAVORITE, garmisch, zurich]);
  await waitForExpression(
    client,
    `document.querySelector(".cloudbase-map-root .maplibregl-marker") !== null`,
    config.browser.mapMountTimeoutMillis,
    "pins before the device is found",
  );
  // Whether the favorites open at the start is a setting; a tap on the chip opens them either way. They open
  // by themselves a moment after the pins, and then cover the chip, so the tap waits for that moment to pass.
  const opensByItself = await waitForAccessibility(client, isPlacesListOpen, 5_000, "favorites at start")
    .then(() => true, () => false);
  if (!opensByItself) await clickAccessibleControl(client, "Favorites", timeout);
  const unlocated = await waitForAccessibility(
    client,
    (nodes) => isPlacesListOpen(nodes) && findAccessibleControl(nodes, zurich.name) !== undefined,
    timeout,
    "favorites before the device is found",
  );
  check(
    "the favorites offer no sort by distance before the device is found",
    findAccessibleControl(unlocated, sortName) === undefined,
  );
  // Above the sheet, which stands at the bottom of the window.
  const sheetTop = (await nodeBounds(client, unlocated.find(isPlacesHeading).backendDOMNodeId)).y;
  await clickPoint(client, { x: 195, y: Math.max(20, sheetTop / 2) });
  await waitForAccessibility(client, (nodes) => !isPlacesListOpen(nodes), timeout, "favorites closed");
  await client.send("Browser.grantPermissions", { origin, permissions: ["geolocation"] });
  await client.send("Emulation.setGeolocationOverride", { latitude: 47.37, longitude: 8.54, accuracy: 10 });
  await evaluate(client, `document.querySelector(".cloudbase-map-geolocate").click()`);
  await waitForExpression(client, `document.querySelector(".cloudbase-device-location") !== null`, timeout, "device");
  await clickAccessibleControl(client, "Favorites", timeout);
  const map = await sortsByDevice("map favorites", MOCK_LOCATION.name);
  check(
    "the favorites of the map measure from the device and sort by that distance",
    map.isFromYou && map.before[0] < map.before[1] && map.after[1] < map.after[0],
    JSON.stringify(map),
  );

  // The list stays open when the page changes, and would pass for the one of the forecast.
  await clickControlWithMouse(client, "Close", timeout);
  await waitForAccessibility(client, (nodes) => !isPlacesListOpen(nodes), timeout, "favorites of the map closed");

  // The forecast of the same page, where the map is no longer on screen, keeps where the device was.
  await evaluate(client, `location.hash = ${JSON.stringify(new URL(forecastAddress).hash)}`);
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast after the map");
  await clickControlWithMouse(client, `Places: ${MOCK_LOCATION.name}`, timeout);
  // The place of the forecast stays on top; the favorites below it change places.
  const forecast = await sortsByDevice("list of places", garmisch.name);
  check(
    "the list of places of the forecast sorts by the distance from the device",
    forecast.before[0] < forecast.before[1] && forecast.after[1] < forecast.after[0],
    JSON.stringify(forecast),
  );
  await client.send("Emulation.clearGeolocationOverride");
  await client.send("Browser.resetPermissions");
}
