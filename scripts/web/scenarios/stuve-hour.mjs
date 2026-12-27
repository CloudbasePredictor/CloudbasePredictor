import { forecastUrl, openWithFavorites, waitForForecastReady } from "../lib/app.mjs";
import { checkEventually } from "../lib/checks.mjs";
import { MOCK_LOCATION, config } from "../lib/config.mjs";
import {
  SHIFT_KEY,
  accessibilitySnapshot,
  findAccessibleNode,
  pressKey,
  waitForAccessibility,
  waitForBrowserPaint,
  waitForExpression,
} from "../lib/page.mjs";
import { captureChart } from "../lib/pixels.mjs";

// The slider of Stüve and a link with an hour must both draw the diagram of that hour. The slider
// itself is missing in the accessibility tree; the text below it tells the hour.
export async function exerciseStuveHour(client, appUrl, apiMocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  const { rendererName } = config.browser.forecastModes.find(({ routeValue }) => routeValue === "stuve");
  const size = { width: 360, height: 740 };
  const open = async (hour) => {
    const link = forecastUrl(appUrl, MOCK_LOCATION, "stuve").replace("hour=12", `hour=${hour}`);
    await openWithFavorites(client, link, size);
    return waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, `Stüve at ${hour}`);
  };
  const readHour = async () => (await accessibilitySnapshot(client)).find(({ name }) => /^\d\d:00$/u.test(name))?.name;
  const readChart = () => captureChart(client, rendererName);

  await open(12);
  await checkEventually("Stüve opens at the hour of its link", readHour, (hour) => hour === "12:00");
  await waitForBrowserPaint(client);
  const noon = await readChart();
  const moves = async (hour, timeoutMillis) => {
    await pressKey(client, "ArrowRight", 39);
    return waitForExpression(client, `location.hash.includes("hour=${hour}")`, timeoutMillis, `hour ${hour}`)
      .then(() => true, () => false);
  };
  // The slider is near the end of the page: step back to it until an arrow key moves the hour. On a slow
  // machine the address may follow only after the next step, which has left the slider. Its next hours
  // then never come, and the search starts again in a fresh page and waits longer at every step.
  const moveToAfternoon = async (stepMillis) => {
    let isMoving = false;
    for (let step = 0; step < 10 && !isMoving; step++) {
      await pressKey(client, "Tab", 9, SHIFT_KEY);
      isMoving = await moves(13, stepMillis);
    }
    for (const hour of [14, 15]) {
      if (!isMoving) return false;
      // The next key counts from the hour on the screen.
      await waitForAccessibility(client, (nodes) => findAccessibleNode(nodes, `${hour - 1}:00`), timeout, `${hour - 1}:00`);
      await waitForBrowserPaint(client);
      isMoving = await moves(hour, timeout);
    }
    return isMoving;
  };
  if (!await moveToAfternoon(500)) {
    await open(12);
    await waitForBrowserPaint(client);
    await moveToAfternoon(3_000);
  }
  await checkEventually("an arrow key moves the hour of Stüve", readHour, (hour) => hour === "15:00");
  await checkEventually("the Stüve diagram follows the slider", readChart, (chart) => chart !== noon);
  await waitForBrowserPaint(client);
  const afternoon = await readChart();

  // The hour is remembered for its place: fresh pages, with the storage that the slider left.
  const other = { latitude: 46.9792, longitude: 8.2555 };
  for (const [what, location, query, expected] of [
    ["the place opens again at the hour of the slider", MOCK_LOCATION, "", "15:00"],
    ["another place opens at noon", other, "", "12:00"],
    ["the hour of a link wins over the remembered one", MOCK_LOCATION, "&hour=12", "12:00"],
    ["a link leaves the remembered hour as it was", MOCK_LOCATION, "", "15:00"],
  ]) {
    await client.send("Page.navigate", { url: "about:blank" });
    await waitForExpression(client, `location.href === "about:blank"`, timeout, "leave app");
    apiMocks.location = location;
    await client.send("Page.navigate", { url: forecastUrl(appUrl, location, "stuve").replace("&hour=12", query) });
    await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, `Stüve: ${what}`);
    await checkEventually(what, readHour, (hour) => hour === expected);
  }

  await open(15);
  await checkEventually("a link with an hour opens Stüve at that hour", readHour, (hour) => hour === "15:00");
  await checkEventually(
    "a link with an hour draws the diagram of that hour", readChart, (chart) => chart === afternoon && chart !== noon,
  );
}
