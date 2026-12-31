import { existsSync, mkdtempSync, rmSync } from "node:fs";
import { join } from "node:path";
import { tmpdir } from "node:os";
import { spawn } from "node:child_process";
import { EXTERNAL_REQUESTS, installDeterministicApiMocks, installMockLaunchSiteVerification } from "./api-mocks.mjs";
import { CdpClient } from "./cdp-client.mjs";
import { installPageClock } from "./page-clock.mjs";
import { delay } from "./util.mjs";

export async function launchChrome(extraArguments = []) {
  const executable = findChrome();
  const profile = mkdtempSync(join(tmpdir(), "cloudbase-web-gate-"));
  const args = [
    "--headless=new",
    "--no-sandbox",
    "--disable-dev-shm-usage",
    "--no-first-run",
    "--no-default-browser-check",
    // This disposable test profile must not wait for an unavailable desktop keyring to open cookies.
    "--password-store=basic",
    "--enable-unsafe-swiftshader",
    "--use-gl=angle",
    "--use-angle=swiftshader",
    ...extraArguments,
    "--remote-debugging-port=0",
    `--user-data-dir=${profile}`,
    "about:blank",
  ];
  const process = spawn(executable, args, { stdio: ["ignore", "ignore", "pipe"] });
  const debuggerUrl = await new Promise((resolveUrl, reject) => {
    const timeout = setTimeout(() => reject(new Error("Timed out waiting for Chromium DevTools")), 15_000);
    let stderr = "";
    process.stderr.setEncoding("utf8");
    process.stderr.on("data", (chunk) => {
      stderr += chunk;
      const match = stderr.match(/DevTools listening on (ws:\/\/[^\s]+)/u);
      if (match) {
        clearTimeout(timeout);
        resolveUrl(match[1]);
      }
    });
    process.once("exit", (code, endedBy) => {
      clearTimeout(timeout);
      const lines = stderr.trim().split("\n");
      // A stack trace may follow the reason.
      const lastWords = lines.find((line) => line.includes("FATAL")) ?? lines.at(-1);
      reject(new Error(`Chromium exited before DevTools was ready (${endedBy ?? `exit ${code}`}): ${lastWords}`));
    });
  });
  await waitForFirstPage(debuggerUrl);
  return { process, debuggerUrl, profileDirectory: profile };
}

/**
 * Waits for the page that Chromium opens by itself. A page created before it gets a window of its own, and then a new
 * tab can land in the other window, where it hides nothing.
 */
async function waitForFirstPage(debuggerUrl, timeoutMillis = 15_000) {
  const deadline = performance.now() + timeoutMillis;
  while (performance.now() < deadline) {
    const targets = await (await fetch(`http://${new URL(debuggerUrl).host}/json/list`)).json();
    if (targets.some(({ type }) => type === "page")) return;
    await delay(50);
  }
  throw new Error("Timed out waiting for the first page of Chromium");
}

export async function stopChrome(chromeProcess) {
  if (chromeProcess.exitCode !== null) return;
  const exited = new Promise((resolveExit) => chromeProcess.once("exit", resolveExit));
  chromeProcess.kill("SIGTERM");
  await Promise.race([exited, delay(2000)]);
  if (chromeProcess.exitCode === null) chromeProcess.kill("SIGKILL");
}

function findChrome() {
  const candidates = [
    process.env.CHROME_BIN,
    process.env.CHROMIUM_PATH,
    "/usr/bin/google-chrome",
    "/usr/bin/google-chrome-stable",
    "/usr/bin/chromium",
    "/usr/bin/chromium-browser",
  ].filter(Boolean);
  const executable = candidates.find(existsSync);
  if (!executable) {
    throw new Error("Chromium was not found. Set CHROME_BIN to a Chrome or Chromium executable.");
  }
  return executable;
}

export async function createPage(debuggerUrl, url) {
  const endpoint = new URL(debuggerUrl);
  const response = await fetch(
    `http://${endpoint.host}/json/new?${encodeURIComponent(url)}`,
    { method: "PUT" },
  );
  if (!response.ok) throw new Error(`Could not create Chromium page: HTTP ${response.status}`);
  return (await response.json()).webSocketDebuggerUrl;
}

/** Child processes of a stopped browser can still write there for a moment, which says nothing about the app. */
export function removeTemporary(directory) {
  try {
    rmSync(directory, { recursive: true, force: true, maxRetries: 10, retryDelay: 200 });
  } catch (error) {
    console.warn(`Could not remove temporary files: ${error}`);
  }
}

/** A page of its own with the mocks, whose uncaught errors and mock failures only its caller sees. */
export async function openMockedPage(debuggerUrl) {
  const client = await CdpClient.connect(await createPage(debuggerUrl, "about:blank"));
  const mocks = installDeterministicApiMocks(client);
  const errors = [];
  client.on("Runtime.exceptionThrown", ({ exceptionDetails }) =>
    errors.push(exceptionDetails?.exception?.description ?? exceptionDetails?.text));
  await Promise.all([
    installPageClock(client),
    installMockLaunchSiteVerification(client),
    client.send("Page.enable"),
    client.send("Runtime.enable"),
    client.send("DOM.enable"),
    client.send("Accessibility.enable"),
    client.send("Fetch.enable", { patterns: EXTERNAL_REQUESTS }),
    client.send("Emulation.setDeviceMetricsOverride", { width: 390, height: 844, deviceScaleFactor: 1, mobile: true }),
  ]);
  return { client, mocks, errors };
}
