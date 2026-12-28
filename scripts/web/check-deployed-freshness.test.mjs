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
const DAY_MILLIS = 24 * 60 * 60 * 1000;

/** Runs the real CLI against a local site and reads the statuses consumed by the workflow. */
async function runCheck(t, { build, dataset, ageDays = 1, graceMinutes = 0, source } = {}) {
  const dir = await mkdtemp(path.join(os.tmpdir(), "web-freshness-"));
  t.after(() => rm(dir, { recursive: true, force: true }));
  const outputPath = path.join(dir, "outputs");
  const requests = [];
  const routes = new Map([
    ["/build-info.json", build ?? { body: { commit: HEAD, version: "1.0.0" } }],
    ["/data/launch-sites/manifest.json", dataset ?? {
      body: { generatedAt: new Date(Date.now() - ageDays * DAY_MILLIS).toISOString(), siteCount: 12345 },
    }],
  ]);
  const server = createServer((request, response) => {
    requests.push(request.url);
    const route = request.url.startsWith("/source?") ? source : routes.get(request.url);
    if (route?.disconnect) {
      request.socket.destroy();
      return;
    }
    response.writeHead(route?.status ?? 200, { "Content-Type": "application/json" });
    const body = route?.body ?? null;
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
        PARAGLIDING_EARTH_SNAPSHOT_URL: `http://127.0.0.1:${server.address().port}/source?north=90`,
        GITHUB_OUTPUT: outputPath,
      },
    }, (error, stdout, stderr) => resolve({ exitCode: error?.code ?? 0, stdout, stderr }));
  });
  const outputs = Object.fromEntries((await readFile(outputPath, "utf8")).trim().split("\n")
    .map((line) => line.split("=")));
  return { ...result, outputs, requests };
}

const cases = [
  { name: "both checks pass", site: "success", dataset: "success", options: {} },
  { name: "only the site is behind", site: "failure", dataset: "success",
    options: { build: { body: { commit: DIFFERENT_COMMIT } } } },
  { name: "a site behind inside the grace window passes", site: "success", dataset: "success",
    options: { build: { body: { commit: DIFFERENT_COMMIT } }, graceMinutes: 1_000_000_000 } },
  { name: "only the dataset is stale", site: "success", dataset: "failure", options: { ageDays: 46 } },
  { name: "an old dataset passes while the source is down", site: "success", dataset: "success",
    options: { ageDays: 46, source: { status: 503 } } },
  { name: "an old dataset passes while the source gives no answer", site: "success", dataset: "success",
    options: { ageDays: 46, source: { disconnect: true } } },
  { name: "an old dataset fails when the source refuses the request", site: "success", dataset: "failure",
    options: { ageDays: 46, source: { status: 404 } } },
  { name: "a missing manifest fails also while the source is down", site: "success", dataset: "failure",
    options: { dataset: { status: 404 }, source: { status: 503 } } },
  { name: "metadata fetch failure still evaluates the dataset", site: "failure", dataset: "success",
    options: { build: { disconnect: true } } },
  { name: "metadata fetch failure still reports a stale dataset", site: "failure", dataset: "failure",
    options: { build: { disconnect: true }, ageDays: 46 } },
  { name: "both checks fail", site: "failure", dataset: "failure",
    options: { build: { body: { commit: DIFFERENT_COMMIT } }, ageDays: 46 } },
  { name: "missing build metadata fails only the site check", site: "failure", dataset: "success",
    options: { build: { status: 404 } } },
  { name: "a metadata server error fails only the site check", site: "failure", dataset: "success",
    options: { build: { status: 503 } } },
  { name: "invalid metadata JSON fails only the site check", site: "failure", dataset: "success",
    options: { build: { body: "not JSON" } } },
  { name: "a missing commit fails only the site check", site: "failure", dataset: "success",
    options: { build: { body: {} } } },
  { name: "a missing manifest fails only the dataset check", site: "success", dataset: "failure",
    options: { dataset: { status: 404 } } },
  { name: "invalid manifest JSON fails only the dataset check", site: "success", dataset: "failure",
    options: { dataset: { body: "not JSON" } } },
  { name: "a manifest without a date fails only the dataset check", site: "success", dataset: "failure",
    options: { dataset: { body: {} } } },
  { name: "a manifest fetch failure fails only the dataset check", site: "success", dataset: "failure",
    options: { dataset: { disconnect: true } } },
  { name: "the 45 day limit is inclusive", site: "success", dataset: "success", options: { ageDays: 45 } },
];

for (const scenario of cases) {
  test(scenario.name, async (t) => {
    const result = await runCheck(t, scenario.options);
    assert.equal(result.exitCode, scenario.site === "failure" || scenario.dataset === "failure" ? 1 : 0,
      result.stderr);
    assert.deepEqual(result.outputs, { site_status: scenario.site, dataset_status: scenario.dataset });
    assert.ok(result.requests.includes("/build-info.json"), "must evaluate the deployed commit");
    assert.ok(result.requests.includes("/data/launch-sites/manifest.json"), "must evaluate the dataset");
    if (scenario.options.ageDays >= 46 && scenario.dataset === "failure") assert.match(result.stderr, /dataset on the live site is 46 days old/u);
    assert.equal(result.requests.some((url) => url.startsWith("/source?")), scenario.options.ageDays >= 46,
      "must ask the source only about an old dataset");
    if (scenario.options.graceMinutes > 0) assert.match(result.stdout, /a deploy is plausibly still in flight/u);
  });
}
