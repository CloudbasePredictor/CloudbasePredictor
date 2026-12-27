import { Buffer } from "node:buffer";
import { mkdirSync, writeFileSync } from "node:fs";
import { dirname, resolve } from "node:path";
import { isChartDrawn } from "../chart-pixels.mjs";
import {
  findChart,
  forecastUrl,
  mapBounds,
  openWithFavorites,
  railItemBounds,
  railPage,
  waitForForecastReady,
  waitForMap,
} from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import {
  MOCK_LOCATION,
  NAVIGATION_NAMES,
  PANE_BORDER_WIDTH,
  PANE_CONTROL_NAMES,
  config,
  reportPath,
} from "../lib/config.mjs";
import {
  INTERACTIVE_ROLES,
  accessibilitySnapshot,
  clickControlWithMouse,
  cutControls,
  evaluate,
  findBounds,
  resizeWindow,
  settleLayout,
  waitForAccessibility,
  waitForBrowserPaint,
  waitForExpression,
} from "../lib/page.mjs";
import { capturePixels, captureRendererVisualMetrics } from "../lib/pixels.mjs";

/**
 * Desktop windows and the cramped ones of a half screen or open developer tools: a desktop, the
 * narrowest window with the panes side by side and the lowest window that is not short. In each the rail,
 * the forecast and the map stand apart in order, the forecast's controls are whole inside its pane, the
 * chart gets the height and draws in every view, and the rail highlights the forecast alone. On the
 * desktop the settings and About stay in a band in the middle. One picture per window goes to the reports.
 */
export async function exerciseWideWindows(client, appUrl) {
  const timeout = config.browser.interactionTimeoutMillis;
  const pictures = resolve(dirname(reportPath), "wide");
  mkdirSync(pictures, { recursive: true });
  const save = async (name) => writeFileSync(resolve(pictures, `${name}.png`), Buffer.from(await capturePixels(client), "base64"));
  const results = [];
  // Below the header the row of days; the header has two rows and the name above them in a narrow pane.
  // The Stüve chart gives up a row more to its hour slider.
  const stuveHourRow = 80;
  const windows = [
    { width: 1_920, height: 1_080, chartBudget: 170 },
    { width: 841, height: 701, chartBudget: 210 },
    { width: 1_001, height: 479, chartBudget: 210 },
  ];
  await openWithFavorites(client, forecastUrl(appUrl, MOCK_LOCATION, "thermic"), windows[0]);
  for (const { width, height, chartBudget } of windows) {
    const label = `${width}x${height}`;
    await resizeWindow(client, { width, height, mobile: false });
    await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, `forecast at ${label}`);
    await waitForMap(client, `map beside the forecast at ${label}`);
    await settleLayout(client);
    const nodes = await accessibilitySnapshot(client);
    const rail = [];
    for (const name of NAVIGATION_NAMES) {
      rail.push(await railItemBounds(client, nodes, name));
    }
    check(
      `${label} rail holds its four items within 80 px`,
      rail.every((item) => item !== null && item.x >= 0 && item.x + item.width <= 80 + 1),
      JSON.stringify(rail),
    );
    const map = await mapBounds(client);
    const forecastPane = { x: 80, y: 0, width: map.x - PANE_BORDER_WIDTH - 80, height };
    const views = [];
    for (const mode of config.browser.forecastModes) {
      await clickControlWithMouse(client, mode.controlName, timeout);
      await waitForAccessibility(client, (snapshot) => findChart(snapshot, mode.rendererName) !== undefined, timeout, `${mode.controlName} at ${label}`);
      await waitForBrowserPaint(client);
      const visual = await captureRendererVisualMetrics(client, mode.rendererName);
      const chart = visual.bounds;
      views.push({ view: mode.routeValue, chart, drawn: isChartDrawn(visual, config.browser.chartVisual) });
    }
    check(
      `${label} shows the chart, then the map of at least 280 px, apart`,
      views.every(({ chart }) => chart.x >= 80 && chart.x + chart.width <= map.x) && map.width >= 280 &&
        map.x + map.width <= width + 1 && map.height >= height - 1,
      JSON.stringify({ views, map }),
    );
    check(
      `${label} chart gets the height and draws in every view`,
      views.every(({ view, chart, drawn }) =>
        drawn && chart.height >= height - chartBudget - (view === "stuve" ? stuveHourRow : 0)),
      JSON.stringify(views),
    );
    const cut = await cutControls(client, PANE_CONTROL_NAMES, forecastPane);
    check(`${label} controls of the forecast are whole inside its pane`, cut.length === 0, cut.join("; "));
    const page = await railPage(client);
    check(
      `${label} rail highlights the forecast alone`,
      page.forecast && !page.map && page.closesForecast && page.closesMap,
      JSON.stringify(page),
    );
    await save(`forecast__${label}`);
    results.push({ label, rail, map, views, cut, page });
  }

  // The settings and About of a desktop: a band of at most 1,080 px in the middle beside the rail, the
  // settings in two columns. Text lines end where they end, so the band shows in where the content starts.
  const bandLeft = 80 + (1_920 - 80 - 1_080) / 2;
  for (const slug of ["settings", "about"]) {
    await evaluate(client, `location.hash = "#/${slug}"`);
    await waitForExpression(client, `location.hash.startsWith("#/${slug}")`, timeout, `${slug} page`);
    await resizeWindow(client, { width: 1_920, height: 1_080, mobile: false });
    const nodes = (await accessibilitySnapshot(client))
      .filter((node) => INTERACTIVE_ROLES.has(node.role) && !NAVIGATION_NAMES.some((name) => node.name.trim().startsWith(name)));
    const bounds = [];
    for (const node of nodes) {
      const box = await findBounds(client, (snapshot) => snapshot.find((candidate) => candidate.backendDOMNodeId === node.backendDOMNodeId), {
        box: "border",
        absentMillis: 0,
      });
      if (box !== null && box.width > 0 && box.height > 0) bounds.push({ name: node.name, ...box });
    }
    const left = Math.min(...bounds.map((box) => box.x));
    const right = Math.max(...bounds.map((box) => box.x + box.width));
    const columns = new Set(bounds.filter((box) => box.width >= 200).map((box) => Math.round(box.x / 20))).size;
    check(
      `the ${slug} of a desktop stay in a band of at most 1,080 px in the middle`,
      bounds.length >= 3 && left >= bandLeft - 1 && right <= 1_920 - (bandLeft - 80) + 1,
      JSON.stringify({ left, right, band: [bandLeft, 1_920 - (bandLeft - 80)] }),
    );
    if (slug === "settings") check("the settings of a desktop stand in two columns", columns >= 2, JSON.stringify(bounds));
    const cut = bounds.filter((box) => box.y < 0 || box.x + box.width > 1_920);
    check(`no control of the ${slug} is cut`, cut.length === 0, JSON.stringify(cut));
    await save(`${slug}__1920x1080`);
    results.push({ label: slug, left, right, columns, cut });
  }
  return results;
}
