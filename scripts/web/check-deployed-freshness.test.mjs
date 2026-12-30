import { test } from "node:test";
import assert from "node:assert/strict";
import { execFile, execFileSync } from "node:child_process";
import { createServer } from "node:http";
import { mkdtemp, readFile, rm } from "node:fs/promises";
import os from "node:os";
import path from "node:path";
import { fileURLToPath } from "node:url";

const ROOT = fileURLToPath(new URL("../../", import.meta.url));
const SCRIPT = fileURLToPath(new URL("./check-deployed-freshness.mjs", import.meta.url));
const HEAD = execFileSync("git", ["rev-parse", "HEAD"], { cwd: ROOT, encoding: "utf8" }).trim();
const DIFFERENT_COMMIT = "0".repeat(40);

/** Runs the real CLI against a local site and reads the status consumed by the workflow. */
async function runCheck(t, { build, graceMinutes = 0 } = {}) {
  const dir = await mkdtemp(path.join(os.tmpdir(), "web-freshness-"));
  t.after(() => rm(dir, { recursive: true, force: true }));
  const outputPath = path.join(dir, "outputs");
  const server = createServer((request, response) => {
    const route = request.url === "/build-info.json" ? build ?? { body: { commit: HEAD, version: "1.0.0" } } : { status: 404 };
    if (route.disconnect) {
      request.socket.destroy();
      return;
    }
    response.writeHead(route.status ?? 200, { "Content-Type": "application/json" });
    const body = route.body ?? null;
    response.end(typeof body === "string" ? body : JSON.stringify(body));
  });
  await new Promise((resolve) => server.listen(0, "127.0.0.1", resolve));
  t.after(() => new Promise((resolve) => {
    server.close(resolve);
    server.closeAllConnections();
  }));

  const result = await new Promise((resolve) => {
    execFile(process.execPath, [SCRIPT], {
      cwd: ROOT,
      encoding: "utf8",
      timeout: 10000,
      env: {
        PATH: process.env.PATH,
        SITE_URL: `http://127.0.0.1:${server.address().port}`,
        GRACE_MINUTES: String(graceMinutes),
        FETCH_TIMEOUT_MILLIS: "1000",
        GITHUB_OUTPUT: outputPath,
      },
    }, (error, stdout, stderr) => resolve({ exitCode: error?.code ?? 0, stdout, stderr }));
  });
  const outputs = Object.fromEntries((await readFile(outputPath, "utf8")).trim().split("\n")
    .map((line) => line.split("=")));
  return { ...result, outputs };
}

const cases = [
  { name: "the site serves the default branch", site: "success" },
  { name: "a site behind fails", site: "failure", build: { body: { commit: DIFFERENT_COMMIT } } },
  { name: "a site behind inside the grace window passes", site: "success", graceMinutes: 1_000_000_000,
    build: { body: { commit: DIFFERENT_COMMIT } }, output: /a deploy is plausibly still in flight/u },
  { name: "a site that does not answer fails", site: "failure", build: { disconnect: true } },
  { name: "missing build metadata fails", site: "failure", build: { status: 404 } },
  { name: "a metadata server error fails", site: "failure", build: { status: 503 } },
  { name: "invalid metadata JSON fails", site: "failure", build: { body: "not JSON" } },
  { name: "a missing commit fails", site: "failure", build: { body: {} } },
];

for (const { name, site, output, ...options } of cases) {
  test(name, async (t) => {
    const result = await runCheck(t, options);
    assert.equal(result.exitCode, site === "failure" ? 1 : 0, result.stderr);
    assert.deepEqual(result.outputs, { site_status: site });
    if (output) assert.match(result.stdout, output);
  });
}
