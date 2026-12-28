import { chartBounds, findChart, forecastUrl, openWithFavorites, waitForForecastReady } from "../lib/app.mjs";
import { check, checkEventually } from "../lib/checks.mjs";
import { MOCK_LOCATION, MODEL_RUN_ROW, PHONE_SIZE, STUVE_TOP_ALTITUDE_EXPRESSION, TOP_ALTITUDE_EXPRESSION, config } from "../lib/config.mjs";
import {
  accessibilitySnapshot,
  clickAccessibleControl,
  clickControlWithMouse,
  evaluate,
  findAccessibleNode,
  reloadCurrentPage,
  settledReading,
  waitForAccessibility,
  waitForBrowserPaint,
  waitForExpression,
} from "../lib/page.mjs";
import { captureChart } from "../lib/pixels.mjs";
import { delay } from "../lib/util.mjs";

// Help of every view, and mouse-wheel zoom of the altitude range. The help title is absent until the
// button is pressed. The wheel is sent as a real input event at the chart.
export async function exerciseChartControls(client, appUrl) {
  const timeout = config.browser.interactionTimeoutMillis;
  await openWithFavorites(client, forecastUrl(appUrl, MOCK_LOCATION, "thermic"), PHONE_SIZE);
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast with its help");
  const helpTitles = [];
  for (const mode of config.browser.forecastModes) {
    await clickAccessibleControl(client, mode.controlName, timeout);
    await waitForAccessibility(
      client,
      (nodes) => findChart(nodes, mode.rendererName) !== undefined,
      timeout,
      `${mode.controlName} view before its help`,
    );
    const absentBefore = findAccessibleNode(await accessibilitySnapshot(client), mode.helpTitle) === undefined;
    await clickControlWithMouse(client, "Open forecast help", timeout);
    await waitForAccessibility(
      client,
      (nodes) => findAccessibleNode(nodes, mode.helpTitle) !== undefined,
      timeout,
      `${mode.controlName} help`,
    );
    check(`${mode.controlName} help opens with its own content`, absentBefore, mode.helpTitle);
    if (helpTitles.length === 0) {
      const runRow = (await accessibilitySnapshot(client)).filter((node) => MODEL_RUN_ROW.test(node.name.trim()));
      check("the help names the model run with its member", runRow.length > 0, runRow.map((node) => node.name).join("; "));
    }
    helpTitles.push(mode.helpTitle);
    await clickControlWithMouse(client, "Close", timeout);
    await waitForAccessibility(
      client,
      (nodes) => findAccessibleNode(nodes, mode.helpTitle) === undefined,
      timeout,
      `${mode.controlName} help closes`,
    );
  }

  // The Stüve diagram has a zoom of its own: it opens fitted to the sounding, and the wheel moves only that.
  const stuve = config.browser.forecastModes.find((mode) => mode.routeValue === "stuve");
  await clickAccessibleControl(client, stuve.controlName, timeout);
  await waitForAccessibility(
    client, (nodes) => findChart(nodes, stuve.rendererName) !== undefined, timeout, "Stüve view before the wheel",
  );
  const fitted = await settledReading(client, () => captureChart(client, stuve.rendererName));
  check("the fit of the Stüve diagram is not saved", await evaluate(client, STUVE_TOP_ALTITUDE_EXPRESSION) === 0);
  // Opened again after a notch in it is fitted; the same notch, which gives the saved height, still moves it.
  await wheelOverRenderer(client, stuve, -1);
  await waitForExpression(client, `${STUVE_TOP_ALTITUDE_EXPRESSION} > 0`, timeout, "stored zoom of the Stüve diagram");
  await reloadCurrentPage(client);
  await waitForAccessibility(
    client, (nodes) => findChart(nodes, stuve.rendererName) !== undefined, timeout, "Stüve view after the reload",
  );
  let shown = await settledReading(client, () => captureChart(client, stuve.rendererName));
  for (const notch of ["first", "second"]) {
    await wheelOverRenderer(client, stuve, -1);
    await checkEventually(
      `the ${notch} notch in moves the Stüve diagram opened again`,
      () => captureChart(client, stuve.rendererName), (chart) => chart !== shown,
    );
    shown = await settledReading(client, () => captureChart(client, stuve.rendererName));
  }
  // Two notches back to the fit and one above it, which a reload keeps.
  for (let notch = 0; notch < 3; notch++) await wheelOverRenderer(client, stuve, 1);
  await checkEventually(
    "the wheel zooms the Stüve diagram", () => captureChart(client, stuve.rendererName), (chart) => chart !== fitted,
  );
  const zoomed = await settledReading(client, () => evaluate(client, STUVE_TOP_ALTITUDE_EXPRESSION));
  await reloadCurrentPage(client);
  await wheelOverRenderer(client, stuve, 1);
  await checkEventually(
    "a reload starts the Stüve diagram from the zoom made by hand",
    () => evaluate(client, STUVE_TOP_ALTITUDE_EXPRESSION),
    (top) => Math.abs(top - Math.min(zoomed * 1.15, 12.5)) < 0.01 && top > zoomed,
  );
  const sharedRange = await evaluate(client, TOP_ALTITUDE_EXPRESSION);
  check("the Stüve diagram leaves the altitude range of the other charts alone", sharedRange === 0, String(sharedRange));

  // The last mode is Cloud: it has no altitude axis, so the wheel must not touch the stored range.
  // One notch on Thermic afterwards must account for the whole change.
  const [cloud] = config.browser.forecastModes.filter((mode) => mode.routeValue === "cloud");
  const [thermic] = config.browser.forecastModes.filter((mode) => mode.routeValue === "thermic");
  await clickAccessibleControl(client, thermic.controlName, timeout);
  await wheelOverRenderer(client, thermic, 1);
  await waitForExpression(client, `${TOP_ALTITUDE_EXPRESSION} > 0`, timeout, "stored altitude range after wheel down");
  await waitForBrowserPaint(client);
  const before = await evaluate(client, TOP_ALTITUDE_EXPRESSION);
  await clickAccessibleControl(client, cloud.controlName, timeout);
  await wheelOverRenderer(client, cloud, -1);
  await clickAccessibleControl(client, thermic.controlName, timeout);
  await wheelOverRenderer(client, thermic, -1);
  await waitForExpression(client, `${TOP_ALTITUDE_EXPRESSION} < ${before}`, timeout, "wheel up zooms the Thermic chart in");
  await delay(300);
  const after = await evaluate(client, TOP_ALTITUDE_EXPRESSION);
  check(
    "wheel zooms the altitude range by one step on Thermic and not on Cloud",
    Math.abs(before / after - 1.15) < 0.01,
    `${before} -> ${after}`,
  );
  return { helpTitles, topAltitudeKm: { before, after } };
}

async function wheelOverRenderer(client, mode, notches) {
  await waitForAccessibility(
    client,
    (snapshot) => findChart(snapshot, mode.rendererName) !== undefined,
    config.browser.interactionTimeoutMillis,
    `${mode.controlName} view before the wheel`,
  );
  await waitForBrowserPaint(client);
  const bounds = await chartBounds(client, mode.rendererName);
  await client.send("Input.dispatchMouseEvent", {
    type: "mouseWheel",
    x: bounds.x + bounds.width / 2,
    y: bounds.y + bounds.height / 2,
    deltaX: 0,
    // Chromium divides an injected delta by the emulated pixel ratio; a real notch arrives as 100.
    deltaY: notches * 100 * await evaluate(client, "devicePixelRatio"),
  });
  await waitForBrowserPaint(client);
}
