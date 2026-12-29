import { dateAfter, dayLabel, findChart, forecastUrl, openWithFavorites, waitForForecastReady } from "../lib/app.mjs";
import { check, checkEventually } from "../lib/checks.mjs";
import { DAY_CHIP, MOCK_LOCATION, config } from "../lib/config.mjs";
import { pageNow } from "../lib/page-clock.mjs";
import {
  accessibilitySnapshot,
  clickAccessibleControl,
  clickControlWithMouse,
  evaluate,
  waitForAccessibility,
  waitForExpression,
} from "../lib/page.mjs";

/**
 * Half an hour after midnight at the forecast location the date in UTC, and that of a browser in UTC, is still the day
 * before: the days are those of the place all the same. The scenario starts the page clock at that time.
 */
export async function exerciseAfterMidnight(client, appUrl, apiMocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  const { today } = apiMocks;
  await client.send("Emulation.setTimezoneOverride", { timezoneId: "UTC" });
  await openWithFavorites(client, forecastUrl(appUrl, MOCK_LOCATION, "thermic"), { width: 1024, height: 768 });
  const nodes = await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast after midnight");
  const pageDate = await evaluate(client, "new Date(Date.now()).toLocaleDateString(\"en-CA\")");
  check(
    "the browser is still on the day before",
    pageDate === dateAfter(today, -1) && new Date(pageNow()).toISOString().startsWith(pageDate),
    `${pageDate}, ${today} at the forecast location`,
  );

  const days = nodes.filter(({ role, name }) => role === "button" && DAY_CHIP.test(name)).map(({ name }) => name.trim());
  const expected = Array.from({ length: 7 }, (_, index) => {
    const date = dateAfter(today, index);
    const weekday = new Date(`${date}T00:00Z`).toLocaleDateString("en-GB", { weekday: "short", timeZone: "UTC" });
    return `${index === 0 ? "Today" : weekday} ${dayLabel(date)}`;
  });
  const plain = (name) => name.replace(/\s+/gu, " ");
  check(
    "after midnight the days start with the local today and follow each other",
    days.length === expected.length && days.every((name, index) => plain(name) === expected[index]),
    `${days.map(plain).join(", ")}; expected ${expected.join(", ")}`,
  );

  const { rendererName } = config.browser.forecastModes.find(({ routeValue }) => routeValue === "thermic");
  const readChartName = async () => findChart(await accessibilitySnapshot(client), rendererName)?.name;
  await checkEventually("after midnight the chart shows the local today", readChartName, (name) => name?.startsWith("Today in "));
  await clickControlWithMouse(client, days[1], timeout);
  const tomorrow = dateAfter(today, 1);
  await checkEventually(
    "after midnight the second day is the local tomorrow", readChartName, (name) => name?.startsWith(`${dayLabel(tomorrow)} in `),
  );
  await waitForExpression(client, `location.hash.includes("date=${tomorrow}")`, timeout, "address of the local tomorrow");
  return { today, days };
}

/**
 * It is already tomorrow for the browser in Auckland while the forecast location is still on the day before: "Today" in
 * Favorites is the day of the browser, and a click on it opens the forecast on that day, the second one there. The
 * scenario starts the page clock at 14:00, which is after midnight in Auckland.
 */
export async function exerciseTodayOfBrowser(client, appUrl, apiMocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  await client.send("Emulation.setTimezoneOverride", { timezoneId: "Pacific/Auckland" });
  await openWithFavorites(client, forecastUrl(appUrl, MOCK_LOCATION, "thermic"), { width: 1280, height: 800 });
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast to save");
  const tomorrow = dateAfter(apiMocks.today, 1);
  const pageDate = await evaluate(client, "new Date(Date.now()).toLocaleDateString(\"en-CA\")");
  check("the browser is already on the next day", pageDate === tomorrow, `${pageDate}, ${apiMocks.today} at the location`);
  await clickAccessibleControl(client, "Favorites", timeout);
  const cell = (await waitForAccessibility(
    client, (nodes) => nodes.some(isTodayCell), timeout, "today of the favorite",
  )).find(isTodayCell);
  await clickAccessibleControl(client, cell.name.trim(), timeout);
  const { rendererName } = config.browser.forecastModes.find(({ routeValue }) => routeValue === "thermic");
  await checkEventually(
    "today of the browser opens as the second day of a place that is a day behind",
    async () => findChart(await accessibilitySnapshot(client), rendererName)?.name,
    (name) => name?.startsWith(`${dayLabel(tomorrow)} in `),
  );
  await waitForExpression(client, `location.hash.includes("date=${tomorrow}")`, timeout, "address of today of the browser");
  return { today: apiMocks.today, tomorrow, cell: cell.name };
}

const isTodayCell = ({ role, name }) => role === "button" && name.includes(MOCK_LOCATION.name) && name.includes("Today");
