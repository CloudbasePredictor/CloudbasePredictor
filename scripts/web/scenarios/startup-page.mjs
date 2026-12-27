import { EXTERNAL_REQUESTS } from "../lib/api-mocks.mjs";
import { forecastUrl, isForecastReadyAccessibility, waitForForecastReady } from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import { openMockedPage } from "../lib/chrome.mjs";
import { MOCK_LOCATION, config } from "../lib/config.mjs";
import {
  accessibilitySnapshot,
  clickControlWithMouse,
  evaluate,
  openWithScript,
  waitForExpression,
} from "../lib/page.mjs";
import { transfers } from "../lib/run-state.mjs";
import { delay } from "../lib/util.mjs";

// The plain page around the app: it is never empty while the app loads, fails to load or cannot run.
export async function exerciseStartup(debuggerUrl, appUrl) {
  const { client, mocks } = await openMockedPage(debuggerUrl);
  const timeout = config.browser.interactionTimeoutMillis;
  const url = forecastUrl(appUrl, MOCK_LOCATION, "thermic");
  const screen = () => evaluate(client, `(() => {
    const screen = document.querySelector("#cloudbase-startup");
    if (screen === null) return null;
    const { x, y, width, height } = screen.getBoundingClientRect();
    return {
      text: screen.innerText,
      covers: x === 0 && y === 0 && width === innerWidth && height === innerHeight,
      reload: screen.querySelector("button").offsetHeight > 0,
    };
  })()`);
  const waitForText = (text, label) => waitForExpression(
    client, `document.querySelector("#cloudbase-startup")?.innerText.includes(${JSON.stringify(text)})`, timeout, label,
  );
  // The module gets no answer until `release`, as on a slow connection, or fails.
  const interceptModule = (answer) => {
    mocks.answerModule = answer;
    return client.send("Fetch.enable", {
      patterns: [...EXTERNAL_REQUESTS, { urlPattern: "*.wasm", requestStage: "Request" }],
    });
  };
  const states = {};
  try {
    let release;
    const released = new Promise((resolve) => { release = resolve; });
    await interceptModule(async (requestId) => {
      await released;
      await client.send("Fetch.continueRequest", { requestId });
    });
    await client.send("Page.navigate", { url });
    await waitForText("Loading…", "loading screen");
    await evaluate(client, `setTimeout(() => { Promise.reject(new Error("other")); throw new Error("other script"); });`);
    await delay(500);
    states.loading = await screen();
    check("a loading screen covers the page and stays through an error of another script", states.loading.covers && !states.loading.reload && states.loading.text.includes("Loading…"), JSON.stringify(states.loading));
    release();
    await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "app after the loading screen");
    check("the loading screen leaves with the app on the screen", await screen() === null);
    await evaluate(client, `setTimeout(() => { Promise.reject(new Error("late")); throw new Error("after startup"); });`);
    await delay(500);
    const nodes = await accessibilitySnapshot(client);
    check("an error after startup leaves the app alone", await screen() === null && isForecastReadyAccessibility(nodes));

    // The app and the drawing library are two modules, and either download can fail.
    const modules = [...new Set(transfers.map(({ path }) => path).filter((path) => path.endsWith(".wasm")))];
    check("the app consists of two modules", modules.length === 2, modules.join());
    for (const failing of modules) {
      await client.send("Page.navigate", { url: "about:blank" });
      await interceptModule((requestId, path) => path.endsWith(failing)
        ? client.send("Fetch.failRequest", { requestId, errorReason: "ConnectionReset" })
        : client.send("Fetch.continueRequest", { requestId }));
      await client.send("Page.navigate", { url });
      await waitForText("The app could not start.", `failed download of ${failing}`);
      states.failed = await screen();
      check("a failed download offers to reload", states.failed.covers && states.failed.reload, failing);
    }
    await interceptModule((requestId) => client.send("Fetch.continueRequest", { requestId }));
    await clickControlWithMouse(client, "Reload", timeout);
    await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "app after Reload");
    check("Reload starts the app once the download works", await screen() === null);

    await openWithScript(client, url, "HTMLCanvasElement.prototype.getContext = () => null;");
    await waitForText("The app could not start.", "app without WebGL");
    check("an error while the app starts offers to reload", (await screen()).reload);

    const downloads = transfers.length;
    await openWithScript(client, url, "WebAssembly.validate = () => false;");
    await waitForText("This browser cannot run the app.", "unsupported browser");
    await delay(1_000);
    states.unsupported = await screen();
    const downloaded = transfers.slice(downloads).filter(({ path }) => path.endsWith(".wasm")).length;
    check("an unsupported browser is told so", states.unsupported.covers && !states.unsupported.reload);
    check("an unsupported browser does not download the app", downloaded === 0, String(downloaded));
    check("startup pages have no mock failures", mocks.failures.length === 0, mocks.failures.join("; "));
    return states;
  } finally {
    client.close();
  }
}
