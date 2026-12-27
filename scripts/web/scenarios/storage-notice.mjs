import { forecastUrl, hasStorageNotice, mapBounds, openWithFavorites, waitForForecastReady } from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import { ANDROID_APP_BUTTON, FAVORITES_STORAGE_KEY, MOCK_LOCATION, NOT_STORED_NOTICE, config } from "../lib/config.mjs";
import {
  accessibilitySnapshot,
  clickControlWithMouse,
  evaluate,
  findAccessibleControl,
  nodeBounds,
  recordOpenedLinks,
  reloadCurrentPage,
  waitForAccessibility,
  waitForBrowserPaint,
} from "../lib/page.mjs";
import { capturePixels } from "../lib/pixels.mjs";
import { delay } from "../lib/util.mjs";

// Everyone here already has a favorite and saves it again. The buttons must stay on the screen and
// take a real click; Apple devices are not offered the Android app; a failed save has another notice.
export async function exerciseStorageNotice(client, appUrl) {
  const timeout = config.browser.interactionTimeoutMillis;
  const { userAgent } = await client.send("Browser.getVersion");
  const macUserAgent =
    "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.5 Safari/605.1.15";
  const saveAgain = async (size) => {
    await openWithFavorites(client, forecastUrl(appUrl, MOCK_LOCATION, "thermic"), size);
    await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast before saving again");
    await recordOpenedLinks(client);
  };
  const save = async () => {
    await clickControlWithMouse(client, "Edit favorite", timeout);
    await clickControlWithMouse(client, "Save", timeout);
  };
  const closed = (label) =>
    waitForAccessibility(client, (nodes) => !hasStorageNotice(nodes), timeout, `${label} storage notice closes`);
  const pressKey = async (key, code, text) => {
    const event = { key, code: key, windowsVirtualKeyCode: code, nativeVirtualKeyCode: code };
    await client.send("Input.dispatchKeyEvent", { type: "keyDown", ...event, ...(text ? { text } : {}) });
    await client.send("Input.dispatchKeyEvent", { type: "keyUp", ...event });
    await waitForBrowserPaint(client);
  };
  const results = [];

  for (const { isApple, ...size } of [
    { width: 320, height: 568, isApple: false },
    { width: 640, height: 320, isApple: false },
    { width: 1280, height: 800, isApple: false },
    { width: 360, height: 740, isApple: true },
  ]) {
    const label = `${size.width}x${size.height}${isApple ? " Apple" : ""}`;
    await client.send("Emulation.setUserAgentOverride", { userAgent: isApple ? macUserAgent : userAgent });
    await saveAgain(size);
    await save();
    await waitForAccessibility(client, hasStorageNotice, timeout, `${label} storage notice`);
    await delay(500);
    const nodes = await accessibilitySnapshot(client);
    const offersApp = findAccessibleControl(nodes, ANDROID_APP_BUTTON) !== undefined;
    const namesApp = nodes.some(({ name }) => name.includes("Android"));
    check(`${label} storage notice offers the Android app only off Apple devices`,
      offersApp === !isApple && namesApp === !isApple, JSON.stringify({ offersApp, namesApp }));
    const pane = size.width === 1280 ? await mapBounds(client) : undefined;
    // The scrim behind the notice darkens the map beside the forecast.
    const overMapArea = pane && { x: pane.x + pane.width / 2, y: pane.height - 120, width: 24, height: 24 };
    const overMap = pane && await capturePixels(client, overMapArea);
    const bounds = [];
    for (const name of offersApp ? [ANDROID_APP_BUTTON, "OK"] : ["OK"]) {
      bounds.push({ name, ...await nodeBounds(client, findAccessibleControl(nodes, name).backendDOMNodeId) });
    }
    check(
      `${label} storage notice keeps its buttons on screen`,
      bounds.every(({ x, y, width, height }) =>
        width >= 40 && height >= 36 && x >= 0 && y >= 0 && x + width <= size.width && y + height <= size.height),
      JSON.stringify(bounds),
    );
    if (offersApp) {
      await clickControlWithMouse(client, ANDROID_APP_BUTTON, timeout);
      await closed(label);
      const opened = JSON.stringify(await evaluate(client, "globalThis.__cloudbaseOpened"));
      check(
        `${label} Android app opens in a new tab`,
        opened === JSON.stringify([["https://cloudbasepredictor.github.io/landing/#install", "_blank"]]),
        opened,
      );
    } else {
      await clickControlWithMouse(client, "OK", timeout);
      await closed(label);
    }
    if (pane !== undefined) {
      await delay(500);
      check(`${label} storage notice is drawn above the map pane`, overMap !== await capturePixels(client, overMapArea));
    }
    results.push({ label, offersApp, bounds });
  }
  await client.send("Emulation.setUserAgentOverride", { userAgent });

  // With the keyboard: the app button takes the first Tab; the card itself is no stop.
  await saveAgain({ width: 360, height: 740 });
  await save();
  await waitForAccessibility(client, hasStorageNotice, timeout, "storage notice for the keyboard");
  await pressKey("Tab", 9);
  await pressKey("Enter", 13, "\r");
  await closed("keyboard");
  const openedByKey = await evaluate(client, "globalThis.__cloudbaseOpened.length");
  check("storage notice opens the Android app from the keyboard", openedByKey === 1, String(openedByKey));

  // A full storage: the favorite is not stored, and the notice says so. The next page that can save shows the usual one.
  await saveAgain({ width: 360, height: 740 });
  await evaluate(client, `(() => {
    const original = Storage.prototype.setItem;
    Storage.prototype.setItem = function (key, value) {
      if (key === ${JSON.stringify(FAVORITES_STORAGE_KEY)}) throw new DOMException("Full", "QuotaExceededError");
      return original.call(this, key, value);
    };
  })()`);
  await save();
  await waitForAccessibility(
    client, (nodes) => nodes.some(({ name }) => name.includes(NOT_STORED_NOTICE)), timeout, "notice of a failed save",
  );
  check("a failed save does not claim to be stored", !hasStorageNotice(await accessibilitySnapshot(client)));
  await reloadCurrentPage(client);
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast after a failed save");
  await save();
  await waitForAccessibility(client, hasStorageNotice, timeout, "storage notice after a failed save");
  await pressKey("Escape", 27);
  await closed("Escape");
  return results;
}
