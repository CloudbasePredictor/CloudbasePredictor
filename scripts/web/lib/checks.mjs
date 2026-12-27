import { config } from "./config.mjs";
import { checks, failures } from "./run-state.mjs";
import { saveScreenshot } from "./screenshots.mjs";
import { delay } from "./util.mjs";

export function check(label, passed, detail = "") {
  console.log(`${passed ? "PASS" : "FAIL"}  ${label}${detail ? ` (${detail})` : ""}`);
  checks.push({ label, passed: Boolean(passed), ...(detail ? { detail } : {}) });
  if (passed) return;
  failures.push(`${label}${detail ? `: ${detail}` : ""}`);
  saveScreenshot();
}

/** Polls the asserted value itself, so that a slow machine does not fail the check; see "Assert transitions". */
export async function checkEventually(label, read, accept, timeoutMillis = config.browser.interactionTimeoutMillis) {
  const deadline = performance.now() + timeoutMillis;
  let value = await read();
  while (!accept(value) && performance.now() < deadline) {
    await delay(100);
    value = await read();
  }
  // A screenshot is too long to print.
  const detail = typeof value === "string" ? value : JSON.stringify(value) ?? "";
  check(label, Boolean(accept(value)), detail.length > 500 ? "" : detail);
}
