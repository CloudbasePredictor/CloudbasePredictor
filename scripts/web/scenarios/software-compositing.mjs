import {
  chartBounds,
  forecastUrl,
  mapBounds,
  openMapPanel,
  openWithFavorites,
  waitForForecastReady,
  waitForMap,
} from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import { MOCK_FAVORITE, MOCK_LOCATION, config } from "../lib/config.mjs";
import { evaluate } from "../lib/page.mjs";
import { readPixels } from "../lib/pixels.mjs";
import { delay } from "../lib/util.mjs";

// Without a GPU Chromium composites in software, and there an opaque map hid the 16 px below it, or in the dark theme of
// an upright tablet the header and the chart above it.
export async function exerciseSoftwareCompositing(client, appUrl, apiMocks) {
  const size = { width: 360, height: 740 };
  await client.send("Emulation.setDeviceMetricsOverride", { ...size, deviceScaleFactor: 1, mobile: true });
  await client.send("Page.navigate", { url: forecastUrl(appUrl, MOCK_LOCATION, "thermic") });
  await waitForForecastReady(
    client,
    config.browser.forecastReadyTimeoutMillis,
    "forecast without a GPU",
  );
  const { rendererName } = config.browser.forecastModes.find(({ routeValue }) => routeValue === "thermic");
  await openMapPanel(client, await chartBounds(client, rendererName));
  await delay(1_000);
  // The strip shows only while the whole page is captured, as on a real screen.
  const { pixels } = await readPixels(client, undefined);
  const mapBottom = await evaluate(
    client,
    `document.querySelector(".cloudbase-forecast-map").getBoundingClientRect().bottom`,
  );
  const colorAt = (y) => pixels[Math.round(y) * size.width + 3].join(",");
  const colors = { belowMap: colorAt(mapBottom + 6), besideDays: colorAt(mapBottom + 40) };
  check(
    "no strip between the map and the days",
    mapBottom + 40 < size.height && colors.belowMap === colors.besideDays && apiMocks.failures.length === 0,
    JSON.stringify({ mapBottom, ...colors, failures: apiMocks.failures }),
  );
  return { ...colors, tablet: await exerciseDarkTablet(client, appUrl) };
}

async function exerciseDarkTablet(client, appUrl) {
  await openWithFavorites(
    client,
    forecastUrl(appUrl, MOCK_LOCATION, "wind"),
    { width: 820, height: 1180 },
    [MOCK_FAVORITE],
    { schemaVersion: 1, strings: { theme_preference: "DARK" }, booleans: {}, floats: {} },
  );
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "dark forecast above the map");
  await waitForMap(client, "map below the dark forecast");
  await delay(1_500);
  const mapTop = (await mapBounds(client)).y;
  const { width, pixels } = await readPixels(client, undefined);
  // From the header down to the middle of the chart every band of 40 px has many colors; a blank one has two.
  const colorsOfBands = [];
  for (let top = 0; top + 40 <= mapTop / 2; top += 40) {
    colorsOfBands.push(new Set(pixels.slice(top * width, (top + 40) * width).map((pixel) => pixel.join())).size);
  }
  check(
    "the dark forecast above the map is drawn without a GPU",
    colorsOfBands.length > 5 && colorsOfBands.every((count) => count > 100),
    JSON.stringify({ mapTop, colorsOfBands }),
  );
  return { mapTop, colorsOfBands };
}
