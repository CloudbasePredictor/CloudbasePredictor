import { isPlacesListOpen } from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import { FAVORITES_STORAGE_KEY, MOCK_LOCATION, config } from "../lib/config.mjs";
import {
  accessibilitySnapshot,
  clickAccessibleControl,
  evaluate,
  findAccessibleControl,
  waitForAccessibility,
  waitForAccessibleControl,
  waitForExpression,
} from "../lib/page.mjs";
import { delay } from "../lib/util.mjs";

// A screen reader or voice access clicks the element of a control in the accessibility tree, and
// that click bubbles up through the elements of the card and of the scrim behind it. It must work
// the control and leave the dialog open, as a mouse click does.
export async function exerciseDialogsThroughAccessibility(client, appUrl, apiMocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  const places = [
    { id: "place:47.8000:11.7000", name: "Upper", latitude: 47.8, longitude: 11.7, isFavorite: true },
    { ...MOCK_LOCATION, id: "place:47.6631:11.5217", isFavorite: true },
  ];
  await evaluate(client, `(() => {
    localStorage.clear();
    localStorage.setItem(
      ${JSON.stringify(FAVORITES_STORAGE_KEY)},
      ${JSON.stringify(JSON.stringify({ schemaVersion: 1, places }))}
    );
  })()`);
  await client.send("Emulation.setDeviceMetricsOverride", { width: 390, height: 844, deviceScaleFactor: 1, mobile: true });
  await client.send("Page.navigate", { url: "about:blank" });
  await waitForExpression(client, `location.href === "about:blank"`, timeout, "leave app");
  await client.send("Page.navigate", { url: appUrl });
  const isListOpen = (nodes) => isPlacesListOpen(nodes) && findAccessibleControl(nodes, MOCK_LOCATION.name) !== undefined;
  await waitForAccessibility(client, isListOpen, config.browser.forecastReadyTimeoutMillis, "favorites at start");
  // Polls until the click has had its effect on the list, then reports whether the list is still open.
  const listAfter = async (done, label) => {
    const nodes = await waitForAccessibility(client, (snapshot) => done(snapshot) || !isListOpen(snapshot), timeout, label);
    await delay(300);
    return isListOpen(await accessibilitySnapshot(client)) && done(nodes);
  };

  const result = {};
  // No forecast is saved yet: each favorite offers to load one. The first row of the list may be either place.
  await waitForAccessibleControl(client, "Load forecast", timeout, "Load forecast in the favorites");
  apiMocks.location = null;
  await clickAccessibleControl(client, "Load forecast", timeout);
  result.loadKeepsList = await listAfter(
    (snapshot) => snapshot.filter((node) => node.role === "button" && node.name.trim() === "Load forecast").length < 2,
    "the first forecast of the list",
  );
  apiMocks.location = MOCK_LOCATION;
  check("an accessibility click on Load forecast loads it and keeps the favorites list", result.loadKeepsList);

  if (isListOpen(await accessibilitySnapshot(client))) {
    await clickAccessibleControl(client, "Close", timeout);
    result.closeCloses = await waitForAccessibility(client, (snapshot) => !isListOpen(snapshot), timeout, "Close")
      .then(() => true, () => false);
    check("an accessibility click on Close closes the favorites list", result.closeCloses);
  }
  return result;
}
