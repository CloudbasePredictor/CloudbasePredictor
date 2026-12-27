import { forecastUrl, openWithFavorites, waitForForecastReady } from "../lib/app.mjs";
import { check, checkEventually } from "../lib/checks.mjs";
import { MOCK_LOCATION, TERRAIN_STORAGE_KEY, config } from "../lib/config.mjs";
import { evaluate, waitForExpression } from "../lib/page.mjs";
import { delay } from "../lib/util.mjs";

// Places in one cell of the terrain grid share the request for its file, a place asks once and not again after a
// reload, and flat land takes no request.
export async function exerciseTerrainRequests(client, appUrl, apiMocks) {
  const at = (latitude) => forecastUrl(appUrl, { ...MOCK_LOCATION, latitude }, "thermic");
  // The index of the grid has a file for the cell 46/11 and calls 48/11 flat.
  const [first, second, flat] = [46.11, 46.22, 48.22];
  const requestsFor = (cell) => apiMocks.terrainRequests.filter((asked) => asked === cell).length;
  const { forecastReadyTimeoutMillis: timeout } = config.browser;
  const waitForHeights = (latitude) => waitForExpression(
    client,
    `(localStorage.getItem(${JSON.stringify(TERRAIN_STORAGE_KEY)}) ?? "").includes(${JSON.stringify(`place:${latitude}`)})`,
    timeout,
    `terrain heights at ${latitude}`,
  );
  const goTo = (latitude) =>
    evaluate(client, `location.hash = ${JSON.stringify(new URL(at(latitude)).hash)}`);
  apiMocks.location = null;
  // Other checks open places in these cells too.
  apiMocks.terrainRequests.length = 0;

  await openWithFavorites(client, at(first), { width: 360, height: 740 });
  await waitForForecastReady(client, timeout, "place with new terrain heights");
  await waitForHeights(first);
  await goTo(second);
  await waitForHeights(second);
  check("two places in one cell share its terrain file", requestsFor("46/11") === 1, `${requestsFor("46/11")} requests`);

  await client.send("Page.reload");
  await waitForForecastReady(client, timeout, "place with saved terrain heights");
  await delay(1_000);
  check("a place asks for its terrain once", requestsFor("46/11") === 1, `${requestsFor("46/11")} requests`);

  await goTo(flat);
  await checkEventually(
    "the place on flat land loads its forecast",
    () => apiMocks.forecastRequestParams.some(({ latitude }) => Number(latitude) === flat),
    Boolean,
  );
  await waitForForecastReady(client, timeout, "place on flat land");
  await delay(1_000);
  check("flat land takes no terrain request", requestsFor("48/11") === 0, `${requestsFor("48/11")} requests`);
  apiMocks.location = MOCK_LOCATION;
  return { mountains: requestsFor("46/11"), flat: requestsFor("48/11") };
}
