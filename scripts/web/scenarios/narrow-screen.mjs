import { findChart, forecastUrl, openWithFavorites, waitForForecastReady } from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import { FAVORITES_STORAGE_KEY, MOCK_LOCATION, NEARBY_LOCATION, RENAMED_FAVORITE, config } from "../lib/config.mjs";
import {
  accessibilitySnapshot,
  clickAccessibleControl,
  clickControlWithMouse,
  evaluate,
  exerciseTextInput,
  findAccessibleControl,
  findAccessibleTextInput,
  findBounds,
  pressKey,
  settledReading,
  waitForAccessibility,
  waitForAccessibleControl,
  waitForExpression,
} from "../lib/page.mjs";
import { inkRows, readPixels } from "../lib/pixels.mjs";
import { sum } from "../lib/util.mjs";

// The labels in the charts are pixels only, so look at their ink. The page opens 150 m from the
// favorite, as after a small move of the map.
export async function exerciseNarrowScreen(client, appUrl, apiMocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  apiMocks.location = NEARBY_LOCATION;
  await openWithFavorites(client, forecastUrl(appUrl, NEARBY_LOCATION, "wind"), { width: 360, height: 740 });
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast near a favorite");
  // The chart moves and is drawn in its own time, later on a busy machine: each reading looks up the
  // place of the chart again, and a reading counts once three in a row agree.
  const settledInk = async (mode, readInk) => {
    const { rendererName } = config.browser.forecastModes.find(({ routeValue }) => routeValue === mode);
    await waitForAccessibility(
      client,
      (snapshot) => findChart(snapshot, rendererName) !== undefined,
      timeout,
      `${mode} on a narrow screen`,
    );
    return settledReading(client, async () => {
      const chart = await findBounds(client, (snapshot) => findChart(snapshot, rendererName));
      return chart === null ? null : { chart, ...await readInk(chart) };
    });
  };

  // The altitude axis column, 60 px wide, where the orange and the cyan label stand.
  const { ccl, freezingLevel } = await settledInk("wind", async (wind) => {
    const axis = await readPixels(client, { x: wind.x, y: wind.y, width: 59, height: wind.height });
    return {
      ccl: inkRows(axis, ([red, , blue]) => red - blue > 110),
      freezingLevel: inkRows(axis, ([red, , blue]) => blue - red > 110),
    };
  }) ?? {};
  check(
    "CCL and 0 °C labels do not overlap",
    ccl != null && freezingLevel != null && (ccl.bottom < freezingLevel.top || freezingLevel.bottom < ccl.top),
    JSON.stringify({ ccl, freezingLevel }),
  );

  const stuveControl = config.browser.forecastModes.find(({ routeValue }) => routeValue === "stuve").controlName;
  await clickAccessibleControl(client, stuveControl, timeout);
  // The wind column, 58 px wide at the right edge: barbs, a gap, then the speeds.
  const { barbInk, gapInk, speedInk } = await settledInk("stuve", async (stuve) => {
    const column = await readPixels(client, {
      x: stuve.x + stuve.width - 58,
      y: stuve.y,
      width: 58,
      height: stuve.height,
    });
    const inkPerColumn = Array.from({ length: column.width }, (_, x) =>
      column.pixels.filter((pixel, index) => index % column.width === x && Math.max(...pixel) < 160).length);
    return {
      barbInk: sum(inkPerColumn.slice(0, 27)),
      gapInk: sum(inkPerColumn.slice(27, 30)),
      speedInk: sum(inkPerColumn.slice(30)),
    };
  }) ?? {};
  check(
    "Stüve wind speeds stand clear of the barbs",
    barbInk > 50 && speedInk > 20 && gapInk === 0,
    `dark pixels: barbs ${barbInk}, gap ${gapInk}, speeds ${speedInk}`,
  );

  const nodes = await accessibilitySnapshot(client);
  const keepsStar = findAccessibleControl(nodes, "Edit favorite") !== undefined;
  check("a point 150 m from a favorite keeps its star", keepsStar);
  await clickControlWithMouse(client, keepsStar ? "Edit favorite" : "Save favorite", timeout);
  const dialog = await waitForAccessibility(
    client,
    (snapshot) => findAccessibleTextInput(snapshot, "Favorite name") !== undefined,
    timeout,
    "favorite editor near a favorite",
  );
  const prefilled = findAccessibleTextInput(dialog, "Favorite name").value;
  check("a point 150 m from a favorite keeps its name", prefilled === MOCK_LOCATION.name, prefilled);
  await exerciseTextInput(
    client,
    findAccessibleTextInput(dialog, "Favorite name").backendDOMNodeId,
    RENAMED_FAVORITE,
  );
  await clickControlWithMouse(client, "Save", timeout);
  await waitForExpression(
    client,
    `(localStorage.getItem(${JSON.stringify(FAVORITES_STORAGE_KEY)}) ?? "").includes(${JSON.stringify(RENAMED_FAVORITE)})`,
    timeout,
    "favorite saved near a favorite",
  );
  const places = await evaluate(
    client,
    `JSON.parse(localStorage.getItem(${JSON.stringify(FAVORITES_STORAGE_KEY)})).places`,
  );
  check(
    "saving near a favorite updates it instead of adding a second one",
    places.length === 1 && places[0].latitude === MOCK_LOCATION.latitude,
    JSON.stringify(places),
  );

  // The same point with a name of its own, as from a launch site or a shared link.
  const named = `${forecastUrl(appUrl, NEARBY_LOCATION, "thermic")}&name=Garland%20launch`;
  await openWithFavorites(client, named, { width: 360, height: 740 });
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "named place near a favorite");
  const isSeparate = findAccessibleControl(await accessibilitySnapshot(client), "Save favorite") !== undefined;
  // The place name opens the list of places, which leads to the favorites.
  await clickControlWithMouse(client, "Places: Garland launch", timeout);
  const hasOthers = await waitForAccessibleControl(client, MOCK_LOCATION.name, timeout, "list of the named place")
    .then(() => true, () => false);
  check("the list of places of an unsaved place leads to the favorites", isSeparate && hasOthers);
  await pressKey(client, "Escape", 27);
  await clickControlWithMouse(client, isSeparate ? "Save favorite" : "Edit favorite", timeout);
  await waitForAccessibleControl(client, "Cancel", timeout, "editor of the named place");
  await clickControlWithMouse(client, "Save", timeout);
  await waitForExpression(
    client,
    `(localStorage.getItem(${JSON.stringify(FAVORITES_STORAGE_KEY)}) ?? "").includes("Garland launch")`,
    timeout,
    "named place saved",
  ).catch(() => {});
  const namedPlaces = await evaluate(
    client,
    `JSON.parse(localStorage.getItem(${JSON.stringify(FAVORITES_STORAGE_KEY)})).places.map(({ name }) => name).sort()`,
  );
  check(
    "a named place near a favorite is saved beside it without renaming it",
    namedPlaces.join("|") === `${MOCK_LOCATION.name}|Garland launch`,
    namedPlaces.join(", "),
  );
  apiMocks.location = MOCK_LOCATION;
  return { ccl, freezingLevel, barbInk, gapInk, speedInk, prefilled, places, namedPlaces };
}
