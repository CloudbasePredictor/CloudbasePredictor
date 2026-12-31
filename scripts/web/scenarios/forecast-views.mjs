import { fingerprintDifferenceRatio, isChartDrawn } from "../chart-pixels.mjs";
import { findChart, isForecastReadyAccessibility } from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import { config } from "../lib/config.mjs";
import {
  accessibilitySnapshot,
  accessibleControlHasExpectedState,
  accessibleNodeMatchesState,
  clickAccessibleControl,
  describeAccessibleState,
  findAccessibleControl,
  waitForAccessibility,
  waitForAccessibleControl,
  waitForBrowserPaint,
  waitForExpression,
} from "../lib/page.mjs";
import { captureRendererVisualMetrics, hashFingerprint } from "../lib/pixels.mjs";
import { formatRatio } from "../lib/util.mjs";

export async function exerciseForecastModes(client, apiMocks) {
  const requestsBefore = apiMocks.forecastRequests;
  const results = [];
  const fingerprints = [];
  for (const mode of config.browser.forecastModes) {
    await clickAccessibleControl(client, mode.controlName, config.browser.interactionTimeoutMillis);
    await waitForExpression(
      client,
      `new URLSearchParams(location.hash.split("?")[1] ?? "").get("view") === ${JSON.stringify(mode.routeValue)}`,
      config.browser.interactionTimeoutMillis,
      `${mode.controlName} shareable route state`,
    );
    await waitForAccessibility(
      client,
      (snapshot) => isForecastReadyAccessibility(snapshot) &&
        accessibleControlHasExpectedState(snapshot, {
          controlName: mode.controlName,
          expectedState: "selected",
        }),
      config.browser.interactionTimeoutMillis,
      `${mode.controlName} accessible selected state`,
    );
    await waitForBrowserPaint(client);
    const nodes = await waitForAccessibility(
      client,
      // The previous chart fades out, so both are there for a moment.
      (snapshot) => config.browser.forecastModes.every(({ rendererName }) =>
        (findChart(snapshot, rendererName) !== undefined) === (rendererName === mode.rendererName)),
      config.browser.interactionTimeoutMillis,
      `${mode.controlName} renderer accessibility node`,
    );
    const control = findAccessibleControl(nodes, mode.controlName);
    const renderer = findChart(nodes, mode.rendererName);
    const unexpectedRendererNames = config.browser.forecastModes
      .filter((candidate) => candidate.rendererName !== mode.rendererName)
      .map((candidate) => candidate.rendererName)
      .filter((name) => findChart(nodes, name) !== undefined);
    const accessibleSelected = accessibleNodeMatchesState(control, "selected");
    const visual = await captureRendererVisualMetrics(client, mode.rendererName);
    const visualConfig = config.browser.chartVisual;
    const rendererBoundsVisible =
      visual.bounds.width >= visualConfig.minimumWidthCssPixels &&
      visual.bounds.height >= visualConfig.minimumHeightCssPixels;
    const nonBlankPixels = isChartDrawn(visual, visualConfig);
    const comparisons = fingerprints.map((previous) => ({
      comparedWith: previous.controlName,
      differenceRatio: fingerprintDifferenceRatio(visual.fingerprint, previous.fingerprint),
    }));
    const fingerprintHash = hashFingerprint(visual.fingerprint);
    const result = {
      controlName: mode.controlName,
      routeValue: mode.routeValue,
      rendererName: mode.rendererName,
      unexpectedRendererNames,
      accessibleSelected,
      accessibleState: describeAccessibleState(control),
      visual: {
        bounds: visual.bounds,
        screenshotPixels: `${visual.pixelWidth}x${visual.pixelHeight}`,
        sampledPixels: visual.sampledPixels,
        uniqueQuantizedColors: visual.uniqueQuantizedColors,
        nonDominantPixelRatio: visual.nonDominantPixelRatio,
        luminanceRange: visual.luminanceRange,
        edgePixelRatio: visual.edgePixelRatio,
        fingerprintHash,
        comparisons,
      },
    };
    check(
      `${mode.controlName} control activates the expected chart renderer`,
      accessibleSelected,
      result.accessibleState,
    );
    check(
      `${mode.controlName} exposes only its renderer`,
      unexpectedRendererNames.length === 0,
      unexpectedRendererNames.join(", "),
    );
    check(
      `${mode.controlName} chart occupies a visible browser region`,
      rendererBoundsVisible,
      `${visual.bounds.width.toFixed(1)}x${visual.bounds.height.toFixed(1)} CSS px`,
    );
    check(
      `${mode.controlName} chart paints nonblank browser pixels`,
      nonBlankPixels,
      `${visual.uniqueQuantizedColors} colors, ` +
        `${formatRatio(visual.nonDominantPixelRatio)} non-dominant, ` +
        `${formatRatio(visual.edgePixelRatio)} edges`,
    );
    if (mode.routeValue === "cloud") {
      check(
        "Cloud chart starts with the sunshine row at the top of the chart",
        visual.topLeftSunPixels > 0,
        `${visual.topLeftSunPixels} sun-colored pixels in the first row label`,
      );
    }
    for (const comparison of comparisons) {
      check(
        `${mode.controlName} chart pixels differ from ${comparison.comparedWith}`,
        comparison.differenceRatio >= visualConfig.minimumPairwiseFingerprintDifferenceRatio,
        formatRatio(comparison.differenceRatio),
      );
    }
    fingerprints.push({
      controlName: mode.controlName,
      fingerprint: visual.fingerprint,
    });
    results.push(result);
  }
  check("switching through all four chart modes sends no forecast requests",
    apiMocks.forecastRequests === requestsBefore, `${apiMocks.forecastRequests - requestsBefore} more`);
  return results;
}

export async function exerciseModelSheet(client) {
  // Forecast model selector: pill opens an in-canvas sheet listing every model with Best Effort
  // last (mirrors Android's model list). Opened and closed without changing the model so
  // the deterministic forecast request contract (icon_seamless) is preserved.
  await clickAccessibleControl(client, "Forecast model: ICON Seamless", config.browser.interactionTimeoutMillis);
  await waitForAccessibleControl(
    client,
    "Forecast model option: ICON Seamless selected",
    config.browser.interactionTimeoutMillis,
    "forecast model sheet",
  );
  const modelSheetNodes = await accessibilitySnapshot(client);
  const modelSheetListsBestEffort =
    findAccessibleControl(modelSheetNodes, "Forecast model option: Best Effort not selected") !== undefined;
  check("forecast model sheet lists all models including Best Effort", modelSheetListsBestEffort);
  await clickAccessibleControl(client, "Close", config.browser.interactionTimeoutMillis);
}
