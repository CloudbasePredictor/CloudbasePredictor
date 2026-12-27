import { measureChartPixels } from "../chart-pixels.mjs";
import { chartBounds } from "./app.mjs";
import { config } from "./config.mjs";
import {
  accessibilitySnapshot,
  evaluate,
  findAccessibleControl,
  nodeBounds,
  pressKey,
  waitForAccessibility,
  waitForBrowserPaint,
  waitForStillControl,
} from "./page.mjs";
import { delay } from "./util.mjs";

// Without a clip: the whole viewport.
export async function capturePixels(client, clip) {
  const screenshot = await client.send("Page.captureScreenshot", {
    format: "png",
    fromSurface: true,
    captureBeyondViewport: false,
    ...(clip === undefined ? {} : { clip: { ...clip, scale: 1 } }),
  });
  return screenshot.data;
}

/** The pixels of the shown chart, or of its left [width] pixels. */
export async function captureChart(client, rendererName, width) {
  const bounds = await chartBounds(client, rendererName);
  return capturePixels(client, { ...bounds, width: width ?? bounds.width });
}

export async function countDarkPixels(client, clip) {
  const { pixels } = await readPixels(client, clip);
  return pixels.filter((pixel) => Math.max(...pixel) < 110).length;
}

/** The screen inside [clip] as [red, green, blue] per pixel, row by row. */
export async function readPixels(client, clip) {
  const png = await capturePixels(client, clip);
  return evaluate(client, `(async () => {
    const bytes = Uint8Array.from(atob(${JSON.stringify(png)}), (character) => character.charCodeAt(0));
    const image = await createImageBitmap(new Blob([bytes], { type: "image/png" }));
    const context = new OffscreenCanvas(image.width, image.height).getContext("2d");
    context.drawImage(image, 0, 0);
    const { data } = context.getImageData(0, 0, image.width, image.height);
    const pixels = [];
    for (let index = 0; index < data.length; index += 4) {
      pixels.push([data[index], data[index + 1], data[index + 2]]);
    }
    return { width: image.width, pixels };
  })()`);
}

/** First and last row of [image] with a pixel that [isInk] accepts. */
export function inkRows({ width, pixels }, isInk) {
  const rows = pixels.flatMap((pixel, index) => (isInk(pixel) ? [Math.floor(index / width)] : []));
  return rows.length === 0 ? null : { top: rows[0], bottom: rows[rows.length - 1] };
}

/**
 * How the dark text inside [clip] ends: an ellipsis ends in three dots on the baseline, far lower than
 * the text, while every letter of a name is at least as high as an "e". With [endsInHint] the last mark
 * is the ▾ after the text, a point down, and the text ends before it.
 */
export async function textEnding(client, clip, { endsInHint = false } = {}) {
  const { width, pixels } = await readPixels(client, clip);
  const inkRowsOfColumn = Array.from({ length: width }, () => []);
  pixels.forEach((pixel, index) => {
    if (Math.max(...pixel) < 110) inkRowsOfColumn[index % width].push(Math.floor(index / width));
  });
  const marks = [];
  inkRowsOfColumn.forEach((rows, column) => {
    if (rows.length === 0) return;
    const last = marks[marks.length - 1];
    if (last !== undefined && last.end === column - 1) {
      last.end = column;
      last.rows.push(...rows);
    } else {
      marks.push({ start: column, end: column, rows: [...rows] });
    }
  });
  const span = (rows) => Math.max(...rows) - Math.min(...rows) + 1;
  // A ▾ is widest at its top and comes to a point: its top row is far wider than its bottom row.
  const rowWidth = ({ start, end }, row) => inkRowsOfColumn.slice(start, end + 1).filter((rows) => rows.includes(row)).length;
  const hint = marks[marks.length - 1];
  const hasHint = endsInHint && hint !== undefined && hint.end - hint.start + 1 >= span(hint.rows) &&
    rowWidth(hint, Math.min(...hint.rows)) >= 2 * rowWidth(hint, Math.max(...hint.rows));
  if (hasHint) marks.pop();
  if (marks.length === 0) return { isWhole: false, marks: 0, hasHint };
  const textHeight = span(marks.flatMap(({ rows }) => rows));
  const lastHeight = span(marks[marks.length - 1].rows);
  return { isWhole: lastHeight >= textHeight * 0.4, marks: marks.length, textHeight, lastHeight, hasHint };
}

export async function captureRendererVisualMetrics(client, rendererName) {
  const bounds = await chartBounds(client, rendererName);
  const layoutMetrics = await client.send("Page.getLayoutMetrics");
  const viewport = layoutMetrics.cssVisualViewport ?? layoutMetrics.visualViewport;
  const viewportLeft = viewport.pageX ?? 0;
  const viewportTop = viewport.pageY ?? 0;
  const viewportRight = viewportLeft + viewport.clientWidth;
  const viewportBottom = viewportTop + viewport.clientHeight;
  const left = Math.max(bounds.x, viewportLeft);
  const top = Math.max(bounds.y, viewportTop);
  const right = Math.min(bounds.x + bounds.width, viewportRight);
  const bottom = Math.min(bounds.y + bounds.height, viewportBottom);
  const width = right - left;
  const height = bottom - top;
  if (width <= 0 || height <= 0) {
    throw new Error(`Chart renderer is outside the visual viewport: ${width}x${height}`);
  }

  const screenshot = await client.send("Page.captureScreenshot", {
    format: "png",
    fromSurface: true,
    captureBeyondViewport: false,
    clip: { x: left, y: top, width, height, scale: 1 },
  });
  const measured = { base64Png: screenshot.data, cssWidth: width };
  const pixels = await evaluate(client, `(${measureChartPixels})(${JSON.stringify(measured)})`);
  return {
    bounds: { x: left, y: top, width, height },
    ...pixels,
  };
}

export function hashFingerprint(fingerprint) {
  let hash = 2166136261;
  for (const value of fingerprint) {
    hash ^= value;
    hash = Math.imul(hash, 16777619);
  }
  return (hash >>> 0).toString(16).padStart(8, "0");
}

/**
 * Presses Tab until the control named [name] shows the focus mark, at most [maxTabs] times; the number of
 * presses, or null. The canvas keeps the DOM focus, so the mark the control draws tells where the focus is.
 */
export async function tabToControl(client, name, maxTabs = 40, find = findAccessibleControl) {
  const timeout = config.browser.interactionTimeoutMillis;
  await client.send("Input.dispatchMouseEvent", { type: "mouseMoved", x: 1, y: 1 });
  await waitForAccessibility(client, (nodes) => find(nodes, name) !== undefined, timeout, `${name} to tab to`);
  await waitForStillControl(client, name, timeout).catch(() => {});
  const node = find(await accessibilitySnapshot(client), name);
  const bounds = await nodeBounds(client, node.backendDOMNodeId, "border");
  await waitForBrowserPaint(client);
  const unfocused = (await readPixels(client, bounds)).pixels;
  for (let tabs = 1; tabs <= maxTabs; tabs++) {
    await pressKey(client, "Tab", 9);
    await delay(150);
    await waitForBrowserPaint(client);
    const { pixels } = await readPixels(client, bounds);
    const changed = pixels.filter((pixel, index) => pixel.some((value, channel) =>
      Math.abs(value - unfocused[index][channel]) > 8)).length;
    if (changed > pixels.length * 0.2) return tabs;
  }
  return null;
}
