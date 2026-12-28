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
const REFRESH_RUNS = "/repos/owner/repo/actions/workflows/web-snapshot-refresh.yml/runs?status=success";

/** GitHub's answer when the newest successful weekly refresh is `days` old. */
function refreshed(days) {
  return { body: { workflow_runs: [{ created_at: new Date(Date.now() - days * DAY_MILLIS).toISOString() }] } };
}

/** Runs the real CLI against a local site and reads the statuses consumed by the workflow. */
async function runCheck(t, { build, dataset, ageDays = 1, graceMinutes = 0, refresh = refreshed(3) } = {}) {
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
    const route = request.url.startsWith(REFRESH_RUNS) ? refresh : routes.get(request.url);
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
        GITHUB_API_URL: `http://127.0.0.1:${server.address().port}`,
        GITHUB_REPOSITORY: "owner/repo",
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
  { name: "an old dataset passes while the weekly refresh runs", site: "success", dataset: "success",
    options: { ageDays: 46, refresh: refreshed(13) } },
  { name: "an old dataset fails when the last refresh is too long ago", site: "success", dataset: "failure",
    options: { ageDays: 46, refresh: refreshed(15) }, message: /no successful run in the last 14 days/u },
  { name: "an old dataset fails when no refresh ever succeeded", site: "success", dataset: "failure",
    options: { ageDays: 46, refresh: { body: { workflow_runs: [] } } }, message: /last success: none/u },
  { name: "an old dataset fails when GitHub refuses the request", site: "success", dataset: "failure",
    options: { ageDays: 46, refresh: { status: 403 } }, message: /Cannot tell .* HTTP 403/u },
  { name: "an old dataset fails when GitHub gives no answer", site: "success", dataset: "failure",
    options: { ageDays: 46, refresh: { disconnect: true } }, message: /Cannot tell/u },
  { name: "an old dataset fails when GitHub's answer is not JSON", site: "success", dataset: "failure",
    options: { ageDays: 46, refresh: { body: "not JSON" } }, message: /Cannot tell/u },
  { name: "an old dataset fails when GitHub's answer has no runs", site: "success", dataset: "failure",
    options: { ageDays: 46, refresh: { body: {} } }, message: /Cannot tell .* no list of runs/u },
  { name: "an old dataset fails when the run has no date", site: "success", dataset: "failure",
    options: { ageDays: 46, refresh: { body: { workflow_runs: [{}] } } }, message: /Cannot tell .* without a date/u },
  { name: "metadata fetch failure still evaluates the dataset", site: "failure", dataset: "success",
    options: { build: { disconnect: true } } },
  { name: "metadata fetch failure still reports a stale dataset", site: "failure", dataset: "failure",
    options: { build: { disconnect: true }, ageDays: 46, refresh: refreshed(15) } },
  { name: "both checks fail", site: "failure", dataset: "failure",
    options: { build: { body: { commit: DIFFERENT_COMMIT } }, ageDays: 46, refresh: refreshed(15) } },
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
    if (scenario.message) assert.match(result.stderr, scenario.message);
    assert.equal(result.requests.some((url) => url.startsWith(REFRESH_RUNS)), scenario.options.ageDays >= 46,
      "must ask GitHub about the refresh only for an old dataset");
    if (scenario.options.graceMinutes > 0) assert.match(result.stdout, /a deploy is plausibly still in flight/u);
  });
}
