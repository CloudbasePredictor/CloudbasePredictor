import {
  findChart,
  forecastUrl,
  isPlacesListOpen,
  mapUrlOf,
  openWithFavorites,
  waitForForecastReady,
  waitForMap,
} from "../lib/app.mjs";
import { check, checkEventually } from "../lib/checks.mjs";
import { MOCK_LOCATION, config } from "../lib/config.mjs";
import {
  accessibilitySnapshot,
  clickAccessibleControl,
  evaluate,
  findAccessibleControl,
  waitForAccessibility,
  waitForExpression,
} from "../lib/page.mjs";
import { delay } from "../lib/util.mjs";

const hasText = (...texts) => (nodes) => nodes.some(({ name }) => texts.includes(name.trim()));

/** What opens over the map, by the controls that lead there and what tells that it is open. */
const SHEETS = [
  { name: "Favorites", clicks: ["Favorites"], isOpen: isPlacesListOpen },
  { name: "Recent", clicks: ["Recent"], isOpen: hasText("The places whose forecast you open appear here.", "Clear") },
  { name: "Launch sites", clicks: ["Launch sites"], isOpen: hasText("Near the map center", "Near you") },
  {
    name: "Share all",
    clicks: ["Favorites", "Share all"],
    isOpen: (nodes) => findAccessibleControl(nodes, "Show QR code") !== undefined,
  },
];

const OTHER_LOCATION = { ...MOCK_LOCATION, name: "Other", latitude: MOCK_LOCATION.latitude + 0.1 };

/**
 * An address of a forecast, by an edited hash and by Back, closes what is open over the map: on a phone, where the map
 * goes with it, and in a wide window, where the map stays beside that forecast. It is not there again on the next map.
 * In the wide window an address of another forecast does the same to what is open over the first one.
 */
export async function exerciseMapSheetsAndAddress(client, appUrl, apiMocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  const forecast = forecastUrl(appUrl, MOCK_LOCATION, "thermic");
  const goTo = async (action, slug) => {
    await evaluate(client, action);
    await waitForExpression(client, `location.hash.startsWith("#/${slug}")`, timeout, `${slug} page`);
  };
  const setHash = (url) => `location.hash = ${JSON.stringify(new URL(url).hash)}`;
  // The address changes at once, but the app hears of it later and then closes what is open: only the pages tell that it
  // has. Until then the map of the page before is still there in the wide window, and so is the chart.
  const goToMap = async (label) => {
    await goTo(setHash(mapUrlOf(appUrl)), "map");
    await waitForAccessibility(
      client,
      (nodes) => config.browser.forecastModes.every(({ rendererName }) => findChart(nodes, rendererName) === undefined),
      timeout,
      `${label} without the forecast`,
    );
    await waitForMap(client, label);
  };
  for (const { label, size } of [
    { label: "phone", size: { width: 390, height: 844 } },
    { label: "wide window", size: { width: 1280, height: 800 } },
  ]) {
    await openWithFavorites(client, forecast, size);
    await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, `forecast before the map, ${label}`);
    for (const { name, clicks, isOpen } of SHEETS) {
      for (const [way, action] of [["an edited address", setHash(forecast)], ["Back", "history.back()"]]) {
        await goToMap(`map for ${name}, ${label}`);
        for (const control of clicks) await clickAccessibleControl(client, control, timeout);
        await waitForAccessibility(client, isOpen, timeout, `${name} over the map, ${label}`);
        await goTo(action, "forecast");
        await checkEventually(
          `${label}: ${way} to a forecast closes ${name}`,
          async () => isOpen(await accessibilitySnapshot(client)),
          (isStillOpen) => !isStillOpen,
        );
        await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, `forecast after ${name}, ${label}`);
      }
      await goToMap(`map after ${name}, ${label}`);
      await delay(500);
      check(`${label}: ${name} stays closed on the next map`, !isOpen(await accessibilitySnapshot(client)));
      await goTo("history.back()", "forecast");
      await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, `forecast before the next, ${label}`);
    }
  }

  // The map stays beside both forecasts of the wide window.
  apiMocks.location = null;
  const other = forecastUrl(appUrl, OTHER_LOCATION, "thermic");
  await evaluate(client, setHash(forecast));
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "first forecast");
  for (const { name, clicks, isOpen } of SHEETS) {
    for (const [way, action, url] of [["an edited address", setHash(other), other], ["Back", "history.back()", forecast]]) {
      for (const control of clicks) await clickAccessibleControl(client, control, timeout);
      await waitForAccessibility(client, isOpen, timeout, `${name} beside a forecast`);
      await evaluate(client, action);
      const { hash } = new URL(url);
      await waitForExpression(client, `location.hash === ${JSON.stringify(hash)}`, timeout, "address of the other forecast");
      await checkEventually(
        `wide window: ${way} to another forecast closes ${name}`,
        async () => isOpen(await accessibilitySnapshot(client)),
        (isStillOpen) => !isStillOpen,
      );
      await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, `other forecast after ${name}`);
    }
  }
}
