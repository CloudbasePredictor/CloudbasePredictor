import { findChart, forecastUrl, openWithFavorites, waitForForecastReady } from "../lib/app.mjs";
import { check, checkEventually } from "../lib/checks.mjs";
import { MOCK_LOCATION, config } from "../lib/config.mjs";
import {
  accessibilitySnapshot,
  clickControlWithMouse,
  evaluate,
  findAccessibleControl,
  reloadCurrentPage,
  waitForAccessibility,
  waitForExpression,
  waitForStillControl,
} from "../lib/page.mjs";

// Choosing a model in the sheet must request the forecast of that model and show it. The answer for
// the chosen model has a daily high of its own, which the chart tells a screen reader. No other check
// may load that model, or its saved forecast is shown without a request.
export async function exerciseModelChoice(client, appUrl, apiMocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  const { rendererName } = config.browser.forecastModes.find(({ routeValue }) => routeValue === "thermic");
  const showsChosen = (nodes) =>
    findAccessibleControl(nodes, "Forecast model: ECMWF IFS") !== undefined &&
    findChart(nodes, rendererName)?.name.includes("High 44.4°C") === true;
  apiMocks.dailyHighs = { ecmwf_ifs025: 44.4 };

  await openWithFavorites(client, forecastUrl(appUrl, MOCK_LOCATION, "thermic"), { width: 360, height: 740 });
  const before = await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast before the choice");
  const chartBefore = findChart(before, rendererName)?.name;
  check("the first model shows its own forecast", chartBefore !== undefined && !showsChosen(before), chartBefore);

  await clickControlWithMouse(client, "Forecast model: ICON Seamless", timeout);
  await waitForStillControl(client, "Forecast model option: ECMWF IFS not selected", timeout);
  const requestsBefore = apiMocks.forecastRequestParams.length;
  apiMocks.model = "ecmwf_ifs025";
  apiMocks.forecastDays = 10;
  await clickControlWithMouse(client, "Forecast model option: ECMWF IFS not selected", timeout);
  const after = await waitForAccessibility(client, showsChosen, timeout, "forecast of the chosen model");
  const requested = apiMocks.forecastRequestParams.slice(requestsBefore).map(({ model }) => model);
  check("choosing a model requests its forecast", requested.join() === "ecmwf_ifs025", requested.join());
  const chartAfter = findChart(after, rendererName).name;
  check("choosing a model shows its forecast", showsChosen(after), chartAfter);
  await waitForExpression(client, `location.hash.includes("model=ecmwf_ifs025")`, timeout, "address of the chosen model");

  await reloadCurrentPage(client);
  await checkEventually(
    "the chosen model survives a reload",
    async () => ({ shown: showsChosen(await accessibilitySnapshot(client)), hash: await evaluate(client, "location.hash") }),
    ({ shown, hash }) => shown && hash.includes("model=ecmwf_ifs025"),
  );

  apiMocks.model = "icon_seamless";
  apiMocks.forecastDays = 7;
  apiMocks.dailyHighs = {};
  return { requested, chartBefore, chartAfter };
}
