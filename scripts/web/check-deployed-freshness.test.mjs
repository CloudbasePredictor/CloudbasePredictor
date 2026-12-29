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
const IMPORT_RUNS = "/repos/CloudbasePredictor/launch-sites/actions/workflows/import.yml/runs?status=completed&per_page=20&event=schedule";
const IMPORT_COMMIT = "/repos/CloudbasePredictor/launch-sites/commits?sha=master&path=sources/paraglidingearth/import.json";
const SOURCE_SETTINGS = "/repos/CloudbasePredictor/launch-sites/contents/sources/paraglidingearth/source.json";
const DEPLOY_RUNS = "/repos/owner/repo/actions/workflows/web-deploy.yml/runs?";
const SOURCE_MANIFEST = "/launch-sites/manifest.json";

const daysAgo = (days) => new Date(Date.now() - days * DAY_MILLIS);
/** GitHub's answer when the newest finished runs of a workflow started that many days ago. */
function ran(...runs) {
  return { body: { workflow_runs: runs.map(([days, conclusion]) => ({ run_started_at: daysAgo(days).toISOString(), conclusion })) } };
}
/** The manifest of launch-sites; every publication there renews its Last-Modified. */
function source(ageDays) {
  return { body: { generatedAt: daysAgo(ageDays).toISOString() }, headers: { "Last-Modified": new Date().toUTCString() } };
}
const importedDaysAgo = (days) => ({ body: [{ commit: { committer: { date: daysAgo(days).toISOString() } } }] });

/** Runs the real CLI against a local site and reads the statuses consumed by the workflow. */
async function runCheck(t, {
  build, dataset, ageDays = 1, graceMinutes = 0, imports = ran([3, "success"]), deploys = ran([1, "success"]), newer,
  imported = importedDaysAgo(0.5), schedule = "weekly",
} = {}) {
  const dir = await mkdtemp(path.join(os.tmpdir(), "web-freshness-"));
  t.after(() => rm(dir, { recursive: true, force: true }));
  const outputPath = path.join(dir, "outputs");
  const requests = [];
  const manifest = { body: { generatedAt: daysAgo(ageDays).toISOString(), siteCount: 12345 } };
  const routes = new Map([
    ["/build-info.json", build ?? { body: { commit: HEAD, version: "1.0.0" } }],
    ["/data/launch-sites/manifest.json", dataset ?? manifest],
    [SOURCE_MANIFEST, newer ?? manifest],
  ]);
  const server = createServer((request, response) => {
    requests.push(request.url);
    const route = request.url.startsWith(IMPORT_RUNS) ? imports
      : request.url.startsWith(IMPORT_COMMIT) ? imported
      : request.url === SOURCE_SETTINGS ? { body: { fetch: { schedule } } }
      : request.url.startsWith(DEPLOY_RUNS) ? deploys : routes.get(request.url);
    if (route?.disconnect) {
      request.socket.destroy();
      return;
    }
    response.writeHead(route?.status ?? 200, { "Content-Type": "application/json", ...route?.headers });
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
        LAUNCH_SITES_MANIFEST_URL: `http://127.0.0.1:${server.address().port}${SOURCE_MANIFEST}`,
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
  { name: "newer data starts a deploy", site: "success", dataset: "success", update: true,
    options: { ageDays: 8, newer: source(1) } },
  { name: "newer data starts a deploy when the last one is too recent to judge", site: "success", dataset: "success",
    update: true, options: { ageDays: 8, newer: source(1), deploys: ran([0.01, "success"]), graceMinutes: 90 } },
  { name: "a deploy that did not bring newer data fails", site: "success", dataset: "failure", update: true,
    options: { ageDays: 8, newer: source(1), deploys: ran([0.2, "failure"]) }, message: /did not bring it/u },
  { name: "a cancelled deploy says nothing about newer data", site: "success", dataset: "success", update: true,
    options: { ageDays: 8, newer: source(1), deploys: ran([0.2, "cancelled"], [1, "success"]) } },
  { name: "newer data starts a deploy also when GitHub refuses the list of runs", site: "success", dataset: "failure",
    update: true, options: { ageDays: 8, newer: source(1), deploys: { status: 403 } }, message: /Cannot tell .* HTTP 403/u },
  { name: "a deploy before the merge of a waiting import is no failure", site: "success", dataset: "success", update: true,
    options: { ageDays: 8, newer: source(5), deploys: ran([1, "success"]) } },
  { name: "an unreadable import date fails", site: "success", dataset: "failure", update: true,
    options: { ageDays: 8, newer: source(1), imported: { body: [] } }, message: /no commit with a date/u },
  { name: "other data of the same date fails", site: "success", dataset: "failure",
    options: { dataset: { body: { generatedAt: "2026-12-01T00:00:00.000Z", datasetId: "a" } },
      newer: { body: { generatedAt: "2026-12-01T00:00:00.000Z", datasetId: "b" } } }, message: /different data of the same date/u },
  { name: "older data in launch-sites fails", site: "success", dataset: "failure",
    options: { ageDays: 1, newer: source(8), graceMinutes: 90 }, message: /Raise generatedAt in launch-sites/u },
  { name: "older data in launch-sites passes right after a deploy", site: "success", dataset: "success",
    options: { ageDays: 1, newer: source(8), deploys: ran([0.01, "success"]), graceMinutes: 90 } },
  { name: "an old dataset fails while ParaglidingEarth is paused", site: "success", dataset: "failure",
    options: { ageDays: 46, schedule: "paused" }, message: /does not ask ParaglidingEarth/u },
  { name: "unreadable data of launch-sites fails only the dataset check", site: "success", dataset: "failure",
    options: { newer: { status: 404 } }, message: /launch-sites\/manifest\.json returned HTTP 404/u },
  { name: "an old dataset passes while launch-sites imports", site: "success", dataset: "success",
    options: { ageDays: 46, imports: ran([13, "failure"]) } },
  { name: "an old dataset fails when the last import is too long ago", site: "success", dataset: "failure",
    options: { ageDays: 46, imports: ran([1, "skipped"], [15, "success"]) }, message: /no scheduled import in the last 14 days/u },
  { name: "an old dataset fails when there was no import", site: "success", dataset: "failure",
    options: { ageDays: 46, imports: ran() }, message: /last run: none/u },
  { name: "an old dataset fails when GitHub refuses the request", site: "success", dataset: "failure",
    options: { ageDays: 46, imports: { status: 403 } }, message: /Cannot tell .* HTTP 403/u },
  { name: "an old dataset fails when GitHub's answer has no runs", site: "success", dataset: "failure",
    options: { ageDays: 46, imports: { body: {} } }, message: /Cannot tell .* no list of runs/u },
  { name: "an old dataset fails when the run has no date", site: "success", dataset: "failure",
    options: { ageDays: 46, imports: { body: { workflow_runs: [{}] } } }, message: /Cannot tell .* without a date/u },
  { name: "metadata fetch failure still evaluates the dataset", site: "failure", dataset: "success",
    options: { build: { disconnect: true } } },
  { name: "metadata fetch failure still reports a stale dataset", site: "failure", dataset: "failure",
    options: { build: { disconnect: true }, ageDays: 46, imports: ran([15, "success"]) } },
  { name: "both checks fail", site: "failure", dataset: "failure",
    options: { build: { body: { commit: DIFFERENT_COMMIT } }, ageDays: 46, imports: ran([15, "success"]) } },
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
    assert.deepEqual(result.outputs, {
      ...(scenario.update ? { dataset_update: "true" } : {}), site_status: scenario.site, dataset_status: scenario.dataset,
    });
    assert.ok(result.requests.includes("/build-info.json"), "must evaluate the deployed commit");
    assert.ok(result.requests.includes("/data/launch-sites/manifest.json"), "must evaluate the dataset");
    if (scenario.message) assert.match(result.stderr, scenario.message);
    assert.equal(result.requests.some((url) => url.startsWith(IMPORT_RUNS)), scenario.options.ageDays >= 46,
      "must ask GitHub about the import only for an old dataset");
    if (scenario.options.build && scenario.options.graceMinutes > 0) assert.match(result.stdout, /a deploy is plausibly still in flight/u);
  });
}
