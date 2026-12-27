import {
  exerciseMapLayers,
  forecastUrl,
  mapBounds,
  openWithFavorites,
  railPage,
  waitForForecastReady,
  waitForMap,
} from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import { MOCK_LOCATION, config } from "../lib/config.mjs";
import {
  clickAccessibleControl,
  clickControlWithMouse,
  evaluate,
  resizeWindow,
  settleLayout,
  waitForAccessibleControl,
  waitForExpression,
} from "../lib/page.mjs";
import { delay } from "../lib/util.mjs";

/** The map beside a forecast without a place, and the menu of its layers in narrow maps and two languages. */
export async function exerciseMapLayersMenu(client, appUrl) {
  const timeout = config.browser.interactionTimeoutMillis;
  const resize = (width, height) => resizeWindow(client, { width, height, mobile: false });
  const waitForPage = (slug) =>
    waitForExpression(client, `location.hash.startsWith("#/${slug}")`, timeout, `${slug} page`);
  await openWithFavorites(client, appUrl, { width: 1280, height: 800 });
  await waitForMap(client, "map beside a forecast without a place");
  await waitForPage("forecast");
  await clickControlWithMouse(client, "Close forecast", timeout);
  await waitForPage("map");
  await delay(700);
  check("a forecast without a place can be closed for the map", (await mapBounds(client)).width === 1_200);
  await clickControlWithMouse(client, "Forecast", timeout);
  await waitForPage("forecast");
  await waitForAccessibleControl(client, "Close forecast", timeout);
  const promptPage = await railPage(client);
  check(
    "beside a forecast without a place the map is the page and only the prompt closes",
    promptPage.map && !promptPage.forecast && promptPage.closesForecast && !promptPage.closesMap,
    JSON.stringify(promptPage),
  );
  // The map has its close button beside a forecast of a place.
  await evaluate(client, `location.hash = ${JSON.stringify(new URL(forecastUrl(appUrl, MOCK_LOCATION, "thermic")).hash)}`);
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast beside the map again");
  // The layers are a menu behind one of the map buttons at the bottom right; exerciseMapLayers fails
  // on a menu that leaves the map or controls that cover each other. The map beside the forecast
  // takes 40 % of the window less the rail: 480, 481, 518, 560 and 598 px, and 260 px at the least.
  const switchers = {};
  for (const language of ["English", "Русский"]) {
    if (language !== "English") {
      await clickControlWithMouse(client, "Settings", timeout);
      await waitForPage("settings");
      await clickAccessibleControl(client, `Language option: ${language}`, timeout);
      await evaluate(client, "history.back()");
      await waitForPage("forecast");
      await waitForMap(client, "map beside the forecast in Russian");
      await settleLayout(client);
    }
    switchers[language] = [];
    for (const width of [1_304, 1_307, 1_400, 1_504, 1_600]) {
      await resize(width, 800);
      switchers[language].push(await exerciseMapLayers(client));
    }
  }
  await resize(1_400, 800);
  await evaluate(client, `document.querySelector(".cloudbase-map-root").style.width = "260px"`);
  await settleLayout(client);
  switchers.narrow = await exerciseMapLayers(client);
  await evaluate(client, `document.querySelector(".cloudbase-map-root").style.width = ""`);
  await settleLayout(client);
  return switchers;
}
