import { mkdirSync, writeFileSync } from "node:fs";
import { Buffer } from "node:buffer";
import { resolve } from "node:path";
import { CdpClient } from "./cdp-client.mjs";
import { screenshotDirectory } from "./config.mjs";
import { delay } from "./util.mjs";

// A scenario that fails all over needs no more to be understood.
const MAXIMUM_SCREENSHOTS = 5;
const SCREENSHOT_TIMEOUT_MILLIS = 10_000;

let prefix = "scenario";
const pending = [];

/** The pictures of this process start with [name]. */
export function startScreenshots(name) {
  prefix = name;
}

/**
 * Takes a picture of the page that was used last. The request goes out at once, before anything the scenario does
 * next, so the picture shows the page as it was when the check failed.
 */
export function saveScreenshot() {
  const client = CdpClient.lastUsed;
  if (client === undefined || pending.length === MAXIMUM_SCREENSHOTS) return;
  const file = resolve(screenshotDirectory, `${prefix}${pending.length > 0 ? `-${pending.length + 1}` : ""}.png`);
  pending.push(client.sendAlone("Page.captureScreenshot", { format: "png" }, SCREENSHOT_TIMEOUT_MILLIS)
    .then(({ data }) => {
      mkdirSync(screenshotDirectory, { recursive: true });
      writeFileSync(file, Buffer.from(data, "base64"));
      console.log(`Screenshot: ${file}`);
    })
    .catch((error) => console.log(`No screenshot: ${error.message}`)));
}

/** Waits for the pictures; a browser that hangs gives none. */
export async function finishScreenshots() {
  await Promise.race([Promise.all(pending), delay(SCREENSHOT_TIMEOUT_MILLIS)]);
}
