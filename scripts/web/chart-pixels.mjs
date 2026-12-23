/** The help and model buttons with their caption lie over the top of a chart and would pass for a drawing. */
export const CHART_BUTTONS_HEIGHT = 80;

/**
 * Measures the screenshot of a chart below its first [skippedTop] CSS pixels. Both browser gates run this function inside the page, which
 * decodes the PNG, so it must not use anything from outside its own body.
 */
export async function measureChartPixels({ base64Png, cssWidth, skippedTop }) {
  const binary = atob(base64Png);
  const bytes = new Uint8Array(binary.length);
  for (let index = 0; index < binary.length; index++) bytes[index] = binary.charCodeAt(index);
  const image = await createImageBitmap(new Blob([bytes], { type: "image/png" }));
  const canvas = new OffscreenCanvas(image.width, image.height);
  const context = canvas.getContext("2d", { willReadFrequently: true });
  context.drawImage(image, 0, 0);
  const imageData = context.getImageData(0, 0, image.width, image.height).data;
  const pixelsPerCssPixel = image.width / cssWidth;
  const firstRow = Math.round(skippedTop * pixelsPerCssPixel);
  const step = Math.max(1, Math.floor(Math.sqrt((image.width * image.height) / 30000)));
  const histogram = new Map();
  let sampledPixels = 0;
  let luminanceMin = 255;
  let luminanceMax = 0;
  let edgePixels = 0;
  let edgeComparisons = 0;
  const colorDistance = (first, second) =>
    Math.abs(imageData[first] - imageData[second]) +
    Math.abs(imageData[first + 1] - imageData[second + 1]) +
    Math.abs(imageData[first + 2] - imageData[second + 2]);
  for (let y = firstRow; y < image.height; y += step) {
    for (let x = 0; x < image.width; x += step) {
      const offset = (y * image.width + x) * 4;
      const red = imageData[offset];
      const green = imageData[offset + 1];
      const blue = imageData[offset + 2];
      const key = ((red >> 4) << 8) | ((green >> 4) << 4) | (blue >> 4);
      histogram.set(key, (histogram.get(key) ?? 0) + 1);
      const luminance = 0.2126 * red + 0.7152 * green + 0.0722 * blue;
      luminanceMin = Math.min(luminanceMin, luminance);
      luminanceMax = Math.max(luminanceMax, luminance);
      sampledPixels++;
      if (x >= step) {
        edgePixels += colorDistance(offset, offset - step * 4) >= 36 ? 1 : 0;
        edgeComparisons++;
      }
      if (y >= firstRow + step) {
        edgePixels += colorDistance(offset, offset - step * image.width * 4) >= 36 ? 1 : 0;
        edgeComparisons++;
      }
    }
  }
  // Label column (60 px wide) of a first row that starts below the buttons over the chart.
  let topLeftSunPixels = 0;
  for (let y = 0; y < 104 * pixelsPerCssPixel; y++) {
    for (let x = 0; x < 58 * pixelsPerCssPixel; x++) {
      const offset = (y * image.width + x) * 4;
      const isSunColored = imageData[offset] > 200 &&
        imageData[offset + 1] > 100 && imageData[offset + 1] < 200 &&
        imageData[offset + 2] < 100;
      if (isSunColored) topLeftSunPixels++;
    }
  }
  const dominantPixels = Math.max(...histogram.values());
  const fingerprintSize = 24;
  const fingerprintCanvas = new OffscreenCanvas(fingerprintSize, fingerprintSize);
  const fingerprintContext = fingerprintCanvas.getContext("2d", { willReadFrequently: true });
  const measuredRows = image.height - firstRow;
  fingerprintContext.drawImage(image, 0, firstRow, image.width, measuredRows, 0, 0, fingerprintSize, fingerprintSize);
  const fingerprintData = fingerprintContext.getImageData(
    0,
    0,
    fingerprintSize,
    fingerprintSize,
  ).data;
  const fingerprint = [];
  for (let offset = 0; offset < fingerprintData.length; offset += 4) {
    fingerprint.push(
      ((fingerprintData[offset] >> 4) << 8) |
        ((fingerprintData[offset + 1] >> 4) << 4) |
        (fingerprintData[offset + 2] >> 4),
    );
  }
  image.close();
  return {
    pixelWidth: canvas.width,
    pixelHeight: canvas.height,
    sampledPixels,
    uniqueQuantizedColors: histogram.size,
    nonDominantPixelRatio: sampledPixels === 0 ? 0 : 1 - dominantPixels / sampledPixels,
    luminanceRange: luminanceMax - luminanceMin,
    edgePixelRatio: edgeComparisons === 0 ? 0 : edgePixels / edgeComparisons,
    fingerprint,
    topLeftSunPixels,
  };
}

/** Whether [metrics] show a drawn chart rather than an empty area, by the limits in [visualConfig]. */
export function isChartDrawn(metrics, visualConfig) {
  return metrics.uniqueQuantizedColors >= visualConfig.minimumQuantizedColors &&
    metrics.nonDominantPixelRatio >= visualConfig.minimumNonDominantPixelRatio &&
    metrics.edgePixelRatio >= visualConfig.minimumEdgePixelRatio;
}

/** The share of points in which two charts differ: 0 for the same picture, 1 for nothing in common. */
export function fingerprintDifferenceRatio(first, second) {
  if (first.length !== second.length || first.length === 0) return 1;
  let different = 0;
  for (let index = 0; index < first.length; index++) {
    if (first[index] !== second[index]) different++;
  }
  return different / first.length;
}
