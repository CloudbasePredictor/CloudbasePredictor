import { openChart } from "../lib/app.mjs";
import { check, checkEventually } from "../lib/checks.mjs";
import { DAY_CHIP, TOP_ALTITUDE_EXPRESSION, config } from "../lib/config.mjs";
import {
  evaluate,
  findAccessibleControl,
  findBounds,
  moveTouch,
  requiredBounds,
  sendTouch,
  waitForAccessibleControl,
  waitForBrowserPaint,
} from "../lib/page.mjs";
import { readPixels } from "../lib/pixels.mjs";
import { delay } from "../lib/util.mjs";

// Fingers on a phone. The mouse checks of the other scenarios never reach the touch gestures of the charts and the days.
export async function exerciseTouch(client, appUrl, apiMocks) {
  const size = { width: 360, height: 740 };
  // The emulated screen may be higher than the browser window. Below the edge of the window the browser
  // takes a swipe for a scroll of its own and cancels it for the page.
  const { windowId, bounds } = await client.send("Browser.getWindowForTarget");
  await client.send("Browser.setWindowBounds", { windowId, bounds: { width: 1200, height: 1000 } });
  const pinch = await exerciseTouchPinch(client, appUrl, size);
  const tap = await exerciseTouchTap(client, appUrl, size);
  const swipe = await exerciseTouchSwipe(client, appUrl, size, apiMocks);
  await client.send("Browser.setWindowBounds", { windowId, bounds: { width: bounds.width, height: bounds.height } });
  return { pinch, tap, swipe };
}

// The stored altitude range is absent in a fresh page: fingers moving apart must store a lower top, and
// fingers moving together a higher one.
export async function exerciseTouchPinch(client, appUrl, size) {
  const chart = await openChart(client, appUrl, "thermic", size);
  const center = { x: chart.x + chart.width / 2, y: chart.y + chart.height / 2 };
  const fingers = (distance) => [{ ...center, y: center.y - distance / 2 }, { ...center, y: center.y + distance / 2 }];
  const readTop = () => evaluate(client, TOP_ALTITUDE_EXPRESSION);
  const initial = await readTop();
  check("no altitude range is stored before the pinch", initial === 0, String(initial));
  await moveTouch(client, fingers(100), fingers(140));
  let zoomedIn = 0;
  await checkEventually("fingers moving apart zoom the Thermic chart in", async () => (zoomedIn = await readTop()), (top) => top > 0);
  await moveTouch(client, fingers(140), fingers(100));
  let zoomedOut = 0;
  await checkEventually(
    `fingers moving together zoom the Thermic chart out from ${zoomedIn} km`,
    async () => (zoomedOut = await readTop()),
    (top) => top > zoomedIn * 1.3,
  );
  return { zoomedIn, zoomedOut };
}

// A tap leaves the values of the tapped level below the axis, in the colors of their curves.
export async function exerciseTouchTap(client, appUrl, size) {
  const chart = await openChart(client, appUrl, "stuve", size);
  const valueRow = { x: chart.x, y: chart.y + chart.height - 14, width: chart.width, height: 14 };
  const countColored = async () => (await readPixels(client, valueRow)).pixels
    .filter((pixel) => Math.max(...pixel) - Math.min(...pixel) > 60).length;
  const before = await countColored();
  check("Stüve shows no values before the tap", before === 0, `${before} colored pixels`);
  const point = { x: chart.x + chart.width * 0.4, y: chart.y + chart.height / 2 };
  await sendTouch(client, "touchStart", [point]);
  await sendTouch(client, "touchEnd", []);
  // The values also follow a finger that is down: let the end of the tap reach the screen first.
  await waitForBrowserPaint(client);
  let after = 0;
  await checkEventually("a tap on Stüve shows the values", async () => (after = await countColored()), (count) => count >= 50);
  return { before, after };
}

// 14 days are wider than the screen. A swipe moves them and selects none. A day beyond the edge has no
// width in the accessibility tree, and one that is cut ends exactly there.
export async function exerciseTouchSwipe(client, appUrl, size, apiMocks) {
  apiMocks.model = "gfs_seamless";
  apiMocks.forecastDays = 14;
  await openChart(client, appUrl, "thermic", size, apiMocks.model);
  const findSixthDay = (nodes) => nodes.filter(({ role, name }) => role === "button" && DAY_CHIP.test(name))[5];
  const readDay = () => findBounds(client, findSixthDay, { box: "border" });
  const readHash = () => evaluate(client, "location.hash");
  const before = await readDay();
  const hash = await readHash();
  check("the sixth day starts beyond the edge of the screen", before?.width === 0, JSON.stringify(before));
  await waitForAccessibleControl(client, "Today", config.browser.interactionTimeoutMillis);
  const row = await requiredBounds(client, "Today", findAccessibleControl, "border");
  const y = row.y + row.height / 2;
  await moveTouch(client, [{ x: 320, y }], [{ x: 60, y }]);
  let after;
  await checkEventually(
    "a swipe over the days brings the sixth one on screen",
    async () => (after = await readDay()),
    (day) => day?.width > 0 && day.x > 0 && day.x + day.width < size.width,
  );
  // The address may follow a choice late: watch it for a while.
  let hashAfter = await readHash();
  for (const end = performance.now() + 2_000; hashAfter === hash && performance.now() < end;) {
    await delay(100);
    hashAfter = await readHash();
  }
  check("the swipe selects no other day", hashAfter === hash, hashAfter);
  apiMocks.model = "icon_seamless";
  apiMocks.forecastDays = 7;
  return { before, after };
}
