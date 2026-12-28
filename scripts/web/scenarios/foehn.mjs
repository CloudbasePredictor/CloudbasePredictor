import { GATE_CUT_WAIT_MILLIS, foehnGateClockOffsetMillis, setGateMockClock } from "../forecast-fixture.mjs";
import { forecastUrl, openWithFavorites, waitForForecastReady } from "../lib/app.mjs";
import { check, checkEventually } from "../lib/checks.mjs";
import { DAY_CHIP, FORECAST_LOAD_ERROR, MOCK_LOCATION, config } from "../lib/config.mjs";
import { pageNow } from "../lib/page-clock.mjs";
import {
  INTERACTIVE_ROLES,
  accessibilitySnapshot,
  clickControlWithMouse,
  evaluate,
  findAccessibleNode,
  pressKey,
  settledReading,
  waitForAccessibility,
} from "../lib/page.mjs";
import { delay } from "../lib/util.mjs";

const UNSAVED_LOCATION = { name: "Algodonales", latitude: 36.8806, longitude: -5.4053 };

// Foehn near the Alps: the strip above the time axis on a day with a level, Thermic and Wind alike, the sheet
// behind it, the marks of the days, no strip on a day without foehn, and nothing at all at a place outside the
// region, which asks for no pressure either. The answer is the invented series of forecast-fixture.mjs.
export async function exerciseFoehn(client, appUrl, apiMocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  const { stripNamePrefix, sheetChartNamePrefix, dayMarkNames, outsideLocation } = config.browser.foehn;
  // North of the ridge winter (November to February in Central Europe) shows "possible" at most.
  const zurichMonth = Number(new Intl.DateTimeFormat("en", { timeZone: "Europe/Zurich", month: "numeric" }).format(new Date(pageNow())));
  const season = [11, 12, 1, 2].includes(zurichMonth) ? config.browser.foehn.winter : config.browser.foehn.summer;
  const { sheetTitle, expectedDayMarks, topLevelWord } = season;
  const size = { width: 390, height: 844 };
  const stripOf = (nodes) =>
    nodes.find(({ role, name }) => INTERACTIVE_ROLES.has(role) && name.trim().startsWith(stripNamePrefix));
  const marksOf = (nodes) => nodes.map(({ name }) => name.trim()).filter((name) => dayMarkNames.includes(name));
  const open = async (location, view, day) => {
    await openWithFavorites(client, forecastUrl(appUrl, location, view).replace("day=0", `day=${day}`), size);
    await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, `foehn ${view} day ${day}`);
  };

  for (const view of ["thermic", "wind"]) {
    await open(MOCK_LOCATION, view, 0);
    await checkEventually(
      `${view}: the day of the strongest foehn has the strip above the time axis`,
      async () => stripOf(await accessibilitySnapshot(client))?.name,
      (name) => name?.includes(topLevelWord) === true,
    );
  }
  await checkEventually(
    "the days near the Alps carry their foehn marks",
    async () => marksOf(await accessibilitySnapshot(client)),
    (marks) => JSON.stringify(marks) === JSON.stringify(expectedDayMarks),
  );
  check(
    "the foehn pressure is asked for with the fixed points of a sector",
    apiMocks.foehnRequests.length >= 1,
    JSON.stringify(apiMocks.foehnRequests.at(-1)),
  );

  check("the foehn sheet is closed at first", findAccessibleNode(await accessibilitySnapshot(client), sheetTitle) === undefined);
  await clickControlWithMouse(client, stripNamePrefix.trim(), timeout);
  await checkEventually(
    "a click on the strip opens the foehn sheet with its pressure curve",
    async () => {
      const nodes = await accessibilitySnapshot(client);
      return findAccessibleNode(nodes, sheetTitle) !== undefined &&
        nodes.some(({ name }) => name.trim().startsWith(sheetChartNamePrefix));
    },
    (open) => open,
  );
  await pressKey(client, "Escape", 27);
  await checkEventually(
    "Escape closes the foehn sheet",
    async () => findAccessibleNode(await accessibilitySnapshot(client), sheetTitle) === undefined,
    (closed) => closed,
  );

  // Day 2 has no foehn: no strip, while the marks show that the foehn is known.
  await open(MOCK_LOCATION, "thermic", 2);
  await checkEventually(
    "a day without foehn knows the foehn of the other days",
    async () => marksOf(await accessibilitySnapshot(client)),
    (marks) => marks.length === expectedDayMarks.length,
  );
  check("a day without foehn has no strip", stripOf(await accessibilitySnapshot(client)) === undefined);

  // Another place that fails to load keeps the days on the screen, but not the marks of the place before.
  apiMocks.offline = true;
  apiMocks.location = UNSAVED_LOCATION;
  await evaluate(client, `location.hash = ${JSON.stringify(new URL(forecastUrl(appUrl, UNSAVED_LOCATION, "thermic")).hash)}`);
  const failed = await waitForAccessibility(
    client,
    (nodes) => nodes.some(({ name }) => name.trim() === FORECAST_LOAD_ERROR),
    config.browser.forecastReadyTimeoutMillis,
    "load error of a place without a forecast",
  );
  check("the days stay while another place fails", failed.some(({ name }) => DAY_CHIP.test(name.trim())));
  check("the foehn marks of the place before do not", marksOf(failed).length === 0, JSON.stringify(marksOf(failed)));
  apiMocks.offline = false;
  apiMocks.location = MOCK_LOCATION;

  const hiddenTab = await exerciseFoehnInHiddenTab(client, apiMocks, () => open(MOCK_LOCATION, "thermic", 0));

  // Munich lies too far from the main ridge.
  const requestsBefore = apiMocks.foehnRequests.length;
  apiMocks.location = outsideLocation;
  await open(outsideLocation, "thermic", 0);
  // Read again until the strip and the marks stay the same, so that a late foehn state would still be seen.
  await settledReading(client, async () => {
    const nodes = await accessibilitySnapshot(client);
    return [stripOf(nodes)?.name ?? null, marksOf(nodes)];
  });
  const outside = await accessibilitySnapshot(client);
  check("a place outside the region has no foehn strip", stripOf(outside) === undefined);
  check("a place outside the region has no foehn marks", marksOf(outside).length === 0, JSON.stringify(marksOf(outside)));
  check(
    "a place outside the region asks for no foehn pressure",
    apiMocks.foehnRequests.length === requestsBefore,
    `${apiMocks.foehnRequests.length - requestsBefore} requests`,
  );
  apiMocks.location = MOCK_LOCATION;
  return { foehnRequests: apiMocks.foehnRequests.length, hiddenTab };
}

// The foehn is asked for again when the next model run is due, three hours later, but not in a hidden tab, which
// catches up when it is shown. The page runs with a clock that the check moves further and with hours of waiting cut to a
// second, the step in which the app waits for a wall-clock time; an answer that is not due yet is not asked for again,
// however often the page looks. The clock starts half an hour after a model run: from the wall clock, a run due within
// the last step would be waited for in real time.
export async function exerciseFoehnInHiddenTab(client, apiMocks, open) {
  const startOffsetMillis = foehnGateClockOffsetMillis(pageNow());
  const page = await client.send("Page.addScriptToEvaluateOnNewDocument", {
    source: `{
      const now = Date.now.bind(Date);
      const wait = window.setTimeout.bind(window);
      window.gateClockOffsetMillis = ${startOffsetMillis};
      Date.now = () => now() + window.gateClockOffsetMillis;
      window.setTimeout = (task, millis, ...rest) => wait(task, millis >= ${GATE_CUT_WAIT_MILLIS} ? 1_000 : millis, ...rest);
      let visibility = "visible";
      Object.defineProperty(document, "visibilityState", { get: () => visibility });
      window.gateSetVisibility = (value) => {
        visibility = value;
        document.dispatchEvent(new Event("visibilitychange", { bubbles: true }));
      };
    }`,
  });
  const requestsAfter = async (expression, isEnough) => {
    const before = apiMocks.foehnRequests.length;
    await evaluate(client, expression);
    const deadline = Date.now() + (isEnough ? config.browser.interactionTimeoutMillis : 5_000);
    while (Date.now() < deadline && !(isEnough && apiMocks.foehnRequests.length > before)) await delay(100);
    // The answer is saved with the time it came at, so the clock must not move before that.
    await delay(1_000);
    return apiMocks.foehnRequests.length - before;
  };
  // The answers are dated by the page clock: started after 21 UTC, it is already the next day in the Alps.
  const moveClock = (hours) => {
    const offsetMillis = startOffsetMillis + hours * 3_600_000;
    setGateMockClock(apiMocks, offsetMillis);
    return `void (window.gateClockOffsetMillis = ${offsetMillis})`;
  };
  setGateMockClock(apiMocks, startOffsetMillis);
  await open();
  const requests = {
    notDue: await requestsAfter("void 0", false),
    shown: await requestsAfter(moveClock(4), true),
    hidden: await requestsAfter(`window.gateSetVisibility("hidden"); ${moveClock(8)}`, false),
    shownAgain: await requestsAfter(`window.gateSetVisibility("visible")`, true),
  };
  await client.send("Page.removeScriptToEvaluateOnNewDocument", { identifier: page.identifier });
  setGateMockClock(apiMocks, 0);
  check(
    "the foehn is asked for when the next model run is due, but not in a hidden tab",
    JSON.stringify(requests) === JSON.stringify({ notDue: 0, shown: 1, hidden: 0, shownAgain: 1 }),
    JSON.stringify(requests),
  );
  return requests;
}
