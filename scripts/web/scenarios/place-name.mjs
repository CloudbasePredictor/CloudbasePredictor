import { forecastUrl, openWithFavorites, waitForForecastReady } from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import { MOCK_LOCATION, config } from "../lib/config.mjs";
import { findAccessibleNode, requiredBounds } from "../lib/page.mjs";
import { textEnding } from "../lib/pixels.mjs";
import { delay } from "../lib/util.mjs";

// A name too long for its room shrinks before it is cut: on a phone and beside the map of a wide window
// the whole name of the mock place is drawn, so it ends in the last letter, not in an ellipsis. After the
// name stands the ▾ that tells that it opens the list of places.
export async function exercisePlaceName(client, appUrl) {
  const results = {};
  for (const size of [{ width: 390, height: 844 }, { width: 1440, height: 900 }]) {
    const label = `${size.width}x${size.height}`;
    await openWithFavorites(client, forecastUrl(appUrl, MOCK_LOCATION, "thermic"), size);
    const nodes = await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, `${label} forecast`);
    await delay(500);
    const button = nodes.find((node) => node.role === "button" && node.name.trim() === `Places: ${MOCK_LOCATION.name}`);
    const bounds = button && await requiredBounds(client, button.name.trim(), findAccessibleNode, "border");
    const ending = bounds && await textEnding(client, bounds, { endsInHint: true });
    check(`${label} shows the whole place name`, ending?.isWhole === true, JSON.stringify({ bounds, ending }));
    check(`${label} shows the ▾ after the place name`, ending?.hasHint === true, JSON.stringify(ending));
    results[label] = ending;
  }
  return results;
}
