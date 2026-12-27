import { chartBounds, forecastUrl, openWithFavorites, waitForForecastReady } from "../lib/app.mjs";
import { checkEventually } from "../lib/checks.mjs";
import { MOCK_LOCATION, config } from "../lib/config.mjs";
import {
  clickAccessibleControl,
  evaluate,
  reloadCurrentPage,
  waitForAccessibleControl,
  waitForBrowserPaint,
} from "../lib/page.mjs";
import { captureChart, readPixels } from "../lib/pixels.mjs";

// Units and theme chosen in the settings must reach the forecast. Its axis is drawn, not text, so the
// pixels of the axis tell the unit.
export async function exerciseSettingsOnForecast(client, appUrl) {
  const { rendererName } = config.browser.forecastModes.find(({ routeValue }) => routeValue === "thermic");
  const timeout = config.browser.interactionTimeoutMillis;
  const ready = () => waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast after the settings");
  const choose = async (option) => {
    await evaluate(client, `location.hash = "#/settings"`);
    await clickAccessibleControl(client, option, timeout);
    await waitForAccessibleControl(client, `${option} selected`, timeout);
    await evaluate(client, "history.back()");
    await ready();
  };
  const readAxis = () => captureChart(client, rendererName, 40);
  // The background in the header, in a corner of the chart and in the sheet with the days.
  const readBackground = async () => {
    const chart = await chartBounds(client, rendererName);
    const places = {
      header: { x: 2, y: 4 },
      controls: { x: 2, y: chart.y - 8 },
      chart: { x: chart.x, y: chart.y + chart.height - 4 },
      days: { x: 2, y: 734 },
    };
    const brightness = {};
    for (const [name, place] of Object.entries(places)) {
      const { pixels } = await readPixels(client, { ...place, width: 4, height: 4 });
      const values = pixels.map((pixel) => Math.max(...pixel));
      brightness[name] = [Math.min(...values), Math.max(...values)];
    }
    return brightness;
  };
  const isLight = (brightness) => Object.values(brightness).flat().every((value) => value > 200);
  const isDark = (brightness) => Object.values(brightness).flat().every((value) => value < 100);

  await openWithFavorites(client, forecastUrl(appUrl, MOCK_LOCATION, "thermic"), { width: 360, height: 740 });
  await ready();
  await waitForBrowserPaint(client);
  const metric = await readAxis();
  await choose("Display units option: Imperial");
  await checkEventually("imperial units change the altitude axis", readAxis, (axis) => axis !== metric);
  await choose("Display units option: Metric · km/h");
  await checkEventually("metric units bring the first axis back", readAxis, (axis) => axis === metric);

  await checkEventually("the forecast is light at first", readBackground, isLight);
  await choose("Theme option: Dark");
  await checkEventually("the dark theme darkens the forecast", readBackground, isDark);
  await reloadCurrentPage(client);
  await ready();
  await checkEventually("the forecast is dark after a reload", readBackground, isDark);
}
