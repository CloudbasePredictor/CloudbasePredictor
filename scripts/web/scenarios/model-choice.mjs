import {
  dateAfter,
  dayLabel,
  findChart,
  firstShownDay,
  forecastUrl,
  openWithFavorites,
  waitForForecastReady,
} from "../lib/app.mjs";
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

// Choosing a model in the sheet must request the forecast of that model and show it on the chosen day, or on
// its last day with a message when it does not reach that far. The answer for
// the chosen model has a daily high of its own, which the chart tells a screen reader. No other check
// may load that model, or its saved forecast is shown without a request.
export async function exerciseModelChoice(client, appUrl, apiMocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  const { rendererName } = config.browser.forecastModes.find(({ routeValue }) => routeValue === "thermic");
  const showsChosen = (nodes) =>
    findAccessibleControl(nodes, "Forecast model: ECMWF IFS") !== undefined &&
    findChart(nodes, rendererName)?.name.includes("High 44.4°C") === true;
  apiMocks.dailyHighs = { ecmwf_ifs025: 44.4 };

  const url = forecastUrl(appUrl, MOCK_LOCATION, "thermic").replace("day=0", "day=3");
  await openWithFavorites(client, url, { width: 360, height: 740 });
  const before = await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast before the choice");
  const chartBefore = findChart(before, rendererName)?.name;
  check("the first model shows its own forecast", chartBefore !== undefined && !showsChosen(before), chartBefore);
  const firstDate = firstShownDay(before, apiMocks.today);
  const chosenDate = dateAfter(firstDate, 3);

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
  const addressOf = async () => ({ chart: findChart(await accessibilitySnapshot(client), rendererName)?.name, hash: await evaluate(client, "location.hash") });
  const isOn = (date) => ({ chart, hash }) => chart?.startsWith(`${dayLabel(date)} in `) === true && hash.includes(`date=${date}`);
  await checkEventually("choosing a model keeps the chosen day", addressOf, isOn(chosenDate));
  await waitForExpression(client, `location.hash.includes("model=ecmwf_ifs025")`, timeout, "address of the chosen model");

  await reloadCurrentPage(client);
  await checkEventually(
    "the chosen model survives a reload",
    async () => ({ shown: showsChosen(await accessibilitySnapshot(client)), hash: await evaluate(client, "location.hash") }),
    ({ shown, hash }) => shown && hash.includes("model=ecmwf_ifs025"),
  );

  // ICON D2 ends tomorrow.
  await clickControlWithMouse(client, "Forecast model: ECMWF IFS", timeout);
  await waitForStillControl(client, "Forecast model option: ICON D2 not selected", timeout);
  apiMocks.model = "icon_d2";
  apiMocks.forecastDays = 2;
  await clickControlWithMouse(client, "Forecast model option: ICON D2 not selected", timeout);
  await waitForAccessibility(
    client,
    (nodes) => nodes.some(({ name }) => name.includes(`The forecast does not reach ${dayLabel(chosenDate)} yet.`)),
    timeout,
    "message about the day that the model does not reach",
  );
  await checkEventually("a model without the chosen day shows its last one", addressOf, isOn(dateAfter(firstDate, 1)));

  apiMocks.model = "icon_seamless";
  apiMocks.forecastDays = 7;
  apiMocks.dailyHighs = {};
  return { requested, chartBefore, chartAfter };
}
