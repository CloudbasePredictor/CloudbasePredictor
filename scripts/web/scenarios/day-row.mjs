import {
  dateAfter,
  findChart,
  firstShownDay,
  forecastUrl,
  mapBounds,
  openWithFavorites,
  waitForForecastReady,
} from "../lib/app.mjs";
import { check, checkEventually } from "../lib/checks.mjs";
import { DAY_CHIP, MOCK_LOCATION, PANE_BORDER_WIDTH, TERRAIN_STORAGE_KEY, config } from "../lib/config.mjs";
import {
  accessibilitySnapshot,
  clickPoint,
  findAccessibleNode,
  nodeBounds,
  requiredBounds,
  resizeWindow,
  waitForBrowserPaint,
  waitForExpression,
} from "../lib/page.mjs";
import { captureChart } from "../lib/pixels.mjs";
import { delay } from "../lib/util.mjs";

// A forecast of 14 days is wider than most screens: the selected day must be in sight, every day
// must be known to a screen reader, and an ordinary wheel must reach the last one.
export async function exerciseDayRow(client, appUrl, apiMocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  const { rendererName } = config.browser.forecastModes.find(({ routeValue }) => routeValue === "thermic");
  const findDays = (nodes) =>
    nodes.filter(({ role, name }) => role === "button" && DAY_CHIP.test(name));
  const link = (day) =>
    forecastUrl(appUrl, MOCK_LOCATION, "thermic").replace("icon_seamless", apiMocks.model).replace("day=0", `day=${day}`);
  const openDay = async (day, size) => {
    await openWithFavorites(client, link(day), size);
    await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, `day ${day}`);
    // The Thermic chart of a new place changes once when its terrain heights come after the forecast.
    await waitForExpression(
      client, `localStorage.getItem(${JSON.stringify(TERRAIN_STORAGE_KEY)}) !== null`, timeout, "terrain heights",
    );
    await delay(1_000);
    return accessibilitySnapshot(client);
  };
  // The bounds are cut at the edges, so a chip that is cut ends exactly there.
  const isWhole = ({ x, width }, screenWidth) => width > 0 && x > 0 && x + width < screenWidth;
  apiMocks.model = "gfs_seamless";
  apiMocks.forecastDays = 14;
  apiMocks.warmDay = 3;

  const lateNodes = await openDay(9, { width: 360, height: 740 });
  const lateDays = findDays(lateNodes);
  check("every day is in the accessibility tree", lateDays.length === 14, `${lateDays.length} days`);
  // The row starts at today and glides to the day of the link once the forecast is there.
  let late;
  await checkEventually(
    "360x740 link to a late day shows its chip",
    async () => {
      late = await requiredBounds(client, "day of the link", (nodes) => findDays(nodes)[9], "border");
      return late;
    },
    (bounds) => isWhole(bounds, 360),
  );
  const [, lateDate] = lateDays[9].name.match(/(\d+ \w+)$/u);
  const chartName = findChart(lateNodes, rendererName)?.name;
  check("the chart tells a screen reader the shown day", chartName?.startsWith(`${lateDate} in `), chartName);

  const size = { width: 1024, height: 768 };
  const todayBefore = apiMocks.today;
  const dayNodes = await openDay(0, size);
  const days = findDays(dayNodes);
  const firstDay = firstShownDay(dayNodes, apiMocks.today);
  check("the days start today", firstDay >= todayBefore, `${days[0]?.name} on ${apiMocks.today}`);
  const first = await nodeBounds(client, days[0].backendDOMNodeId, "border");

  // The chart itself must be that of the chosen day, not only its name: day 3 is warmer than day 4.
  const readChart = () => captureChart(client, rendererName);
  const chooseDay = async (index) => {
    const { x, y, width, height } = await requiredBounds(client, days[index].name.trim(), findAccessibleNode, "border");
    await clickPoint(client, { x: x + width / 2, y: y + height / 2 });
    const [, date] = days[index].name.match(/(\d+ \w+)$/u);
    await checkEventually(
      `the chart names day ${index} after a click on it`,
      async () => findChart(await accessibilitySnapshot(client), rendererName)?.name,
      (name) => name?.startsWith(`${date} in `),
    );
    await waitForBrowserPaint(client);
  };
  await chooseDay(4);
  const ordinaryDay = await readChart();
  await chooseDay(3);
  await checkEventually("a click on a warmer day draws another chart", readChart, (chart) => chart !== ordinaryDay);
  await chooseDay(4);
  await checkEventually("a click on the ordinary day draws its chart again", readChart, (chart) => chart === ordinaryDay);

  // With mobile emulation Chromium does not always pass the wheel on to the page.
  await resizeWindow(client, { ...size, mobile: false });
  // The days end where the forecast ends: at the border before the map.
  const paneEnd = (await mapBounds(client)).x - PANE_BORDER_WIDTH;
  const overDays = { x: paneEnd / 2, y: first.y + first.height / 2 };
  await client.send("Input.dispatchMouseEvent", { type: "mouseMoved", ...overDays });
  let last;
  let notches = 0;
  for (; notches < 20 && !(last && isWhole(last, paneEnd)); notches++) {
    await client.send("Input.dispatchMouseEvent", { type: "mouseWheel", ...overDays, deltaX: 0, deltaY: 100 });
    await delay(300);
    last = await requiredBounds(client, "last day", (nodes) => findDays(nodes).at(-1), "border");
  }
  check("1024x768 wheel over the days reaches the last one", isWhole(last, paneEnd), JSON.stringify({ ...last, notches }));
  await clickPoint(client, { x: last.x + last.width / 2, y: last.y + last.height / 2 });
  await waitForExpression(client, `location.hash.includes("date=${dateAfter(firstDay, 13)}")`, timeout, "last day selected with the mouse");
  const [, lastDate] = findDays(await accessibilitySnapshot(client)).at(-1).name.match(/(\d+ \w+)$/u);
  await checkEventually(
    "the chart names the last day after a click on it",
    async () => findChart(await accessibilitySnapshot(client), rendererName)?.name,
    (name) => name?.startsWith(`${lastDate} in `),
  );

  apiMocks.model = "icon_seamless";
  apiMocks.forecastDays = 7;
  apiMocks.warmDay = undefined;
  return { late, last, chartName, lastDate };
}
