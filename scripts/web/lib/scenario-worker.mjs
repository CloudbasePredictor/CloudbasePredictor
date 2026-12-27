// Runs one scenario for gate.mjs: a static server, a browser with a fresh profile, a page with the network mocks and
// nothing stored. It sends the result to its parent, also when a wait ran out, with a picture of each failure.

import { join } from "node:path";
import { SCENARIOS } from "../scenarios/index.mjs";
import { EXTERNAL_REQUESTS, installDeterministicApiMocks } from "./api-mocks.mjs";
import { CdpClient } from "./cdp-client.mjs";
import { check } from "./checks.mjs";
import { createPage, launchChrome, removeTemporary, stopChrome } from "./chrome.mjs";
import { config, cpuThrottleRate } from "./config.mjs";
import { parseGateArguments } from "./gate-runner.mjs";
import { installPageClock, startPageClockAt } from "./page-clock.mjs";
import { INTERACTIVE_ROLES, accessibilitySnapshot, evaluate, waitForExpression } from "./page.mjs";
import {
  checks,
  consoleMessages,
  failures,
  networkFailures,
  requestedUrls,
  runtimeExceptions,
  settledReadings,
  transfers,
} from "./run-state.mjs";
import { finishScreenshots, saveScreenshot, startScreenshots } from "./screenshots.mjs";
import { LAUNCH_SITES_PATH, normalizeBasePath, startStaticServer } from "./static-server.mjs";
import { delay } from "./util.mjs";

// Several times the longest scenario. A command that the browser never answers would otherwise hold up the job.
const SCENARIO_TIMEOUT_MILLIS = 180_000;

// The gate is gone, however it ended: neither this process nor its browser may outlive it.
process.once("disconnect", () => process.kill(-process.pid, "SIGKILL"));

const [name] = parseGateArguments(process.argv.slice(2)).only;
const scenario = SCENARIOS.find((candidate) => candidate.name === name);
const { attempt, sharedDirectory } = await new Promise((resolve) => process.once("message", resolve));
const result = await runScenario();
await new Promise((resolve) => process.send(result, resolve));
// A scenario that ran out of time may still be waiting.
process.exit(0);

async function runScenario() {
  let chrome;
  let server;
  let page;
  let details;
  let diagnostics;
  if (scenario.startTime) startPageClockAt(scenario.startTime);
  startScreenshots(`${name}${attempt > 1 ? `-attempt-${attempt}` : ""}`);
  try {
    server = await startStaticServer({
      gzipDirectory: sharedDirectory,
      launchSitesDirectory: scenario.publishedLaunchSites ? undefined : join(sharedDirectory, LAUNCH_SITES_PATH),
    });
    chrome = await launchChrome(scenario.chromeArguments);
    const run = async () => {
      page = await openScenarioPage(chrome.debuggerUrl, server.port);
      return scenario.run(page);
    };
    details = await Promise.race([
      run(),
      delay(SCENARIO_TIMEOUT_MILLIS).then(() => {
        throw new Error(`The scenario did not end within ${SCENARIO_TIMEOUT_MILLIS / 1_000} s`);
      }),
    ]);
    if (checks.length === 0) throw new Error("The scenario checked nothing");
  } catch (error) {
    const message = error instanceof Error ? error.message : String(error);
    console.log(`FAIL  ${message}`);
    console.log(error instanceof Error ? error.stack : error);
    failures.push(message);
    saveScreenshot();
    diagnostics = await Promise.race([readDiagnostics(), delay(10_000)]);
  } finally {
    // After a wait that ran out too: a request that the mocks refused often tells why.
    if (page) checkWholeScenario(page.apiMocks);
    await finishScreenshots();
    if (chrome) {
      await stopChrome(chrome.process);
      removeTemporary(chrome.profileDirectory);
    }
    server?.server.close();
  }
  return {
    passed: failures.length === 0,
    failures,
    checks,
    details,
    settledReadings,
    runtimeExceptions,
    consoleMessages,
    networkFailures,
    ...(diagnostics ? { diagnostics, transfers } : {}),
  };
}

/** The page of the scenario: the size of a phone, on a file of the app's origin, so that its storage can be prepared. */
async function openScenarioPage(debuggerUrl, port) {
  const origin = `http://127.0.0.1:${port}`;
  const appUrl = `${origin}${normalizeBasePath(config.basePath)}`;
  const client = await CdpClient.connect(await createPage(debuggerUrl, "about:blank"));
  client.on("Runtime.exceptionThrown", (params) => {
    runtimeExceptions.push(
      params.exceptionDetails?.exception?.description ??
        params.exceptionDetails?.text ??
        "Uncaught browser exception",
    );
  });
  client.on("Runtime.consoleAPICalled", (params) => {
    const text = (params.args ?? [])
      .map((argument) => argument.value ?? argument.description ?? argument.type)
      .join(" ");
    consoleMessages.push(`${params.type}: ${text}`);
  });
  client.on("Network.loadingFailed", (params) => {
    networkFailures.push(`${params.errorText}: ${params.blockedReason ?? params.type ?? "request"}`);
  });
  client.on("Network.requestWillBeSent", (params) => {
    const requestedUrl = params.request?.url;
    if (requestedUrl) requestedUrls.push(requestedUrl);
  });
  const apiMocks = installDeterministicApiMocks(client);
  await Promise.all([
    client.send("Page.enable"),
    client.send("Runtime.enable"),
    client.send("DOM.enable"),
    client.send("Accessibility.enable"),
    client.send("Network.enable"),
    client.send("Fetch.enable", { patterns: EXTERNAL_REQUESTS }),
  ]);
  await installPageClock(client);
  await client.send("Page.addScriptToEvaluateOnNewDocument", {
    source: `(() => {
      globalThis.__cloudbaseCopiedText = null;
      const clipboard = {
        writeText(value) {
          globalThis.__cloudbaseCopiedText = String(value);
          return Promise.resolve();
        }
      };
      try {
        Object.defineProperty(navigator, "clipboard", { configurable: true, value: clipboard });
      } catch {
        Object.defineProperty(Navigator.prototype, "clipboard", {
          configurable: true,
          get() { return clipboard; }
        });
      }
    })();`,
  });
  await client.send("Emulation.setDeviceMetricsOverride", {
    width: 390,
    height: 844,
    deviceScaleFactor: 2,
    mobile: true,
  });
  await client.send("Page.navigate", { url: `${appUrl}build-info.json` });
  await waitForExpression(
    client, `location.origin === ${JSON.stringify(origin)}`, config.browser.interactionTimeoutMillis, "page of the origin",
  );
  if (scenario.throttled && cpuThrottleRate > 1) {
    await client.send("Emulation.setCPUThrottlingRate", { rate: cpuThrottleRate });
  }
  return { client, origin, appUrl, apiMocks, debuggerUrl };
}

/** What every scenario must leave behind, whatever it looked at. */
function checkWholeScenario(apiMocks) {
  check("deterministic API interception has no failures", apiMocks.failures.length === 0, apiMocks.failures.join("; "));
  check(
    "complete parity journey has no uncaught browser exceptions",
    runtimeExceptions.length === 0,
    runtimeExceptions.join("; "),
  );
  const consoleErrors = consoleMessages.filter((message) => /^(?:error|assert):/u.test(message));
  check("complete parity journey logs no errors to the console", consoleErrors.length === 0, consoleErrors.join("; "));
  // The browser must never contact ParaglidingEarth directly — the snapshot is same-origin only.
  const paraglidingRequests = requestedUrls.filter((url) => /paragliding\.?earth|paraglidingearth\.com/iu.test(url));
  check(
    "browser never requests ParaglidingEarth directly",
    paraglidingRequests.length === 0,
    paraglidingRequests.join(", "),
  );
}

async function readDiagnostics() {
  const client = CdpClient.lastUsed;
  if (client === undefined) return { browserState: null };
  const browserState = await evaluate(client, `({
    readyState: document.readyState,
    rootChildren: document.querySelector("#cloudbase-app")?.childElementCount ?? -1,
    canvases: document.querySelectorAll("canvas").length,
    rootHtml: document.querySelector("#cloudbase-app")?.innerHTML?.slice(0, 1000) ?? "",
    firstChildShadowHtml: document.querySelector("#cloudbase-app")?.firstElementChild?.shadowRoot?.innerHTML?.slice(0, 1000) ?? "",
    bodyText: document.body?.innerText?.slice(0, 500) ?? "",
    location: location.href
  })`).catch((error) => ({ diagnosticError: String(error) }));
  const accessibilityState = await accessibilitySnapshot(client)
    .then((nodes) => nodes.filter((node) => INTERACTIVE_ROLES.has(node.role)))
    .catch((error) => [{ diagnosticError: String(error) }]);
  return { browserState, accessibilityState };
}
