// One run for measure-speed.mjs: a static server, a browser with a fresh profile and the mocks of the browser gate, then
// the app start, a forecast and the chart views. It sends { times } or { error } to its parent. The configuration in its
// arguments names the distribution.

import { MOCK_LOCATION, config } from "./config.mjs";
import { forecastUrl, waitForForecastReady } from "./app.mjs";
import { launchChrome, openMockedPage, removeTemporary, stopChrome } from "./chrome.mjs";
import { evaluate } from "./page.mjs";
import { normalizeBasePath, startStaticServer } from "./static-server.mjs";
import { delay } from "./util.mjs";

const RUN_TIMEOUT_MILLIS = 120_000;
const STEP_TIMEOUT_MILLIS = 30_000;
// What the app still does after a step, such as the terrain heights of the thermic chart, must not count for the next.
const REST_MILLIS = 1_000;

const options = await new Promise((resolve) => process.once("message", resolve));
const result = await run(options).then((times) => ({ times }), (error) => ({ error: error.message }));
await new Promise((resolve) => process.send(result, resolve));
process.exit(0);

async function run({ cpuThrottle, delayMillis, gzipDirectory }) {
  let chrome;
  const { server, port } = await startStaticServer({ gzipDirectory });
  try {
    chrome = await launchChrome();
    return await Promise.race([
      measure(chrome.debuggerUrl, `http://127.0.0.1:${port}${normalizeBasePath(config.basePath)}`, cpuThrottle, delayMillis),
      delay(RUN_TIMEOUT_MILLIS).then(() => { throw new Error(`The run did not end within ${RUN_TIMEOUT_MILLIS} ms`); }),
    ]);
  } finally {
    if (chrome) {
      await stopChrome(chrome.process);
      removeTemporary(chrome.profileDirectory);
    }
    server.close();
  }
}

async function measure(debuggerUrl, appUrl, cpuThrottle, delayMillis) {
  const { client, mocks, errors } = await openMockedPage(debuggerUrl);
  const modes = config.browser.forecastModes;
  await client.send("Page.addScriptToEvaluateOnNewDocument", {
    source: `(${installProbe})(${JSON.stringify({
      delayMillis,
      timeoutMillis: STEP_TIMEOUT_MILLIS,
    })})`,
  });
  await client.send("Emulation.setCPUThrottlingRate", { rate: cpuThrottle });
  const times = {};
  // Every step ends in the page itself: polling from here would add up to 100 ms and slow the page down.
  const step = async (metric, expression) => {
    const answer = await evaluate(client, `${expression}.catch((error) => ({ error: error.message }))`);
    if (answer?.error) throw new Error(`${metric}: ${answer.error}`);
    times[metric] = answer;
    await delay(REST_MILLIS);
  };

  await client.send("Page.navigate", { url: appUrl });
  await step("App start to usable map", "speedProbe.mapUsable");
  const thermic = modes.find(({ routeValue }) => routeValue === "thermic");
  const { hash } = new URL(forecastUrl(appUrl, MOCK_LOCATION, thermic.routeValue));
  await step("Open forecast", `speedProbe.openAddress(${JSON.stringify(hash)}, ${JSON.stringify(thermic.rendererName)})`);
  await waitForForecastReady(client, STEP_TIMEOUT_MILLIS, "forecast");
  for (const { controlName, rendererName } of modes) {
    await step(`Switch to ${controlName}`, `speedProbe.openView(${JSON.stringify(controlName)}, ${JSON.stringify(rendererName)})`);
  }
  // A refused request or an error means that the page did other work than the one it is compared with.
  const problems = [...mocks.failures, ...errors];
  if (problems.length > 0) throw new Error(`The page had errors: ${problems.join("; ")}`);
  return times;
}

/** Runs in the page, before the app. All times are those of the page and end once the result is painted. */
function installProbe({ delayMillis, timeoutMillis }) {
  // The slowdown of --delay-head holds the page when the result is there but not painted: earlier, a download that runs
  // at the same time could hide it.
  const block = () => {
    for (const end = performance.now() + delayMillis; performance.now() < end;);
  };
  let app;
  const labelled = () => {
    app ??= [...document.querySelectorAll("#cloudbase-app *")].find(({ shadowRoot }) => shadowRoot !== null)?.shadowRoot;
    return [...app?.querySelectorAll("[aria-label]") ?? []]
      .map((element) => ({ element, name: element.getAttribute("aria-label").trim() }));
  };
  const until = (condition, missing) => new Promise((resolve, reject) => {
    const deadline = performance.now() + timeoutMillis;
    const look = () => {
      if (condition()) {
        block();
        requestAnimationFrame(() => requestAnimationFrame(() => resolve(performance.now())));
      } else if (performance.now() > deadline) reject(new Error(`${missing} within ${timeoutMillis} ms`));
      else requestAnimationFrame(look);
    };
    look();
  });
  const timeOf = async (action, rendererName) => {
    const started = performance.now();
    action();
    // Not until the previous chart has faded out: that takes the same time however fast the app is.
    return await until(() => labelled().some(({ name }) => name.endsWith(rendererName)), `no chart "${rendererName}"`) - started;
  };
  // The app takes its notice away once the style and the tiles in view are loaded. It must have been there: with other
  // words the map would count as loaded at once.
  let wasLoading = false;
  const isMapLoaded = () => {
    const status = document.querySelector(".cloudbase-map-status");
    const isLoading = status?.textContent.includes("Loading map…") ?? false;
    wasLoading ||= isLoading;
    return wasLoading && !isLoading && !status.classList.contains("error");
  };
  globalThis.speedProbe = {
    mapUsable: until(isMapLoaded, "no loaded map"),
    openAddress: (hash, rendererName) => timeOf(() => { location.hash = hash; }, rendererName),
    openView: async (controlName, rendererName) => {
      const control = labelled().find(({ name }) => name === `${controlName} not selected`)?.element;
      if (control === undefined) throw new Error(`no control "${controlName}" to select`);
      return timeOf(() => control.click(), rendererName);
    },
  };
}
