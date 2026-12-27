import { EXTERNAL_REQUESTS, installDeterministicApiMocks } from "../lib/api-mocks.mjs";
import { chartBounds, forecastUrl, openMapPanel, waitForForecastReady } from "../lib/app.mjs";
import { CdpClient } from "../lib/cdp-client.mjs";
import { check } from "../lib/checks.mjs";
import { createPage, launchChrome, removeProfile, stopChrome } from "../lib/chrome.mjs";
import { MOCK_LOCATION, config } from "../lib/config.mjs";
import { evaluate } from "../lib/page.mjs";
import { readPixels } from "../lib/pixels.mjs";
import { delay } from "../lib/util.mjs";

// Without a GPU Chromium composites in software, and there an opaque map hid the 16 px below it.
export async function exerciseSoftwareCompositing(appUrl) {
  const software = await launchChrome(["--use-gl=swiftshader"]);
  let client;
  try {
    client = await CdpClient.connect(await createPage(software.debuggerUrl, "about:blank"));
    const mocks = installDeterministicApiMocks(client);
    await Promise.all([
      client.send("Page.enable"),
      client.send("Runtime.enable"),
      client.send("DOM.enable"),
      client.send("Accessibility.enable"),
      client.send("Fetch.enable", { patterns: EXTERNAL_REQUESTS }),
    ]);
    const size = { width: 360, height: 740 };
    await client.send("Emulation.setDeviceMetricsOverride", { ...size, deviceScaleFactor: 1, mobile: true });
    await client.send("Page.navigate", { url: forecastUrl(appUrl, MOCK_LOCATION, "thermic") });
    await waitForForecastReady(
      client,
      config.browser.forecastReadyTimeoutMillis,
      "forecast without a GPU",
    );
    const { rendererName } = config.browser.forecastModes.find(({ routeValue }) => routeValue === "thermic");
    await openMapPanel(client, await chartBounds(client, rendererName));
    await delay(1_000);
    // The strip shows only while the whole page is captured, as on a real screen.
    const { pixels } = await readPixels(client, undefined);
    const mapBottom = await evaluate(
      client,
      `document.querySelector(".cloudbase-forecast-map").getBoundingClientRect().bottom`,
    );
    const colorAt = (y) => pixels[Math.round(y) * size.width + 3].join(",");
    const colors = { belowMap: colorAt(mapBottom + 6), besideDays: colorAt(mapBottom + 40) };
    check(
      "no strip between the map and the days",
      mapBottom + 40 < size.height && colors.belowMap === colors.besideDays && mocks.failures.length === 0,
      JSON.stringify({ mapBottom, ...colors, failures: mocks.failures }),
    );
    return colors;
  } finally {
    client?.close();
    await stopChrome(software.process);
    removeProfile(software.profileDirectory);
  }
}
