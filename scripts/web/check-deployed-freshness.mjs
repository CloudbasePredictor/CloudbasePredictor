#!/usr/bin/env node

// Fails when the live site is not serving the default branch.
//
// Every other gate in this repository answers "is this build good?". None of them answer "did that
// build actually reach production?" -- and that gap is not theoretical: when the WebKit gate failed
// inside web-deploy.yml, the Deploy job was *skipped*, GitHub Pages kept serving the previous build,
// and the same commit still showed a green Web CI check. The site silently fell behind twice before
// anyone noticed.
//
// This check is deliberately outcome-based. It does not care why the site is stale -- a failed gate,
// a skipped deploy, a broken cron, a Pages outage -- it only compares the commit the site reports
// against the commit the default branch is on. Anything that stops a deploy shows up here.
//
// Requires the deployed build to expose build-info.json (emitted by :webApp generateWebBuildInfo).
//
// It also compares the launch sites of the site with those that build-snapshot.mjs builds from master of the
// repository launch-sites, as every deploy does; LAUNCH_SITES_MANIFEST is the path of that manifest. When there
// are newer ones, the output `dataset_update` makes web-freshness.yml start a deploy; a deploy that ran after they
// reached its master and did not bring them is a failure. Old data passes while launch-sites asks ParaglidingEarth
// every week: a source that gives nothing new has an alert of its own there.

import { execFileSync } from "node:child_process";
import { appendFileSync } from "node:fs";
import { readFile } from "node:fs/promises";
import { isDeepStrictEqual } from "node:util";

const siteUrl = (process.env.SITE_URL ?? "https://cloudbasepredictor.github.io/CloudbasePredictor")
  .replace(/\/+$/u, "");
const buildInfoUrl = `${siteUrl}/build-info.json`;
// A deploy takes a few minutes. Don't cry stale while one is plausibly still in flight.
const graceMinutes = Number(process.env.GRACE_MINUTES ?? 90);
const fetchTimeoutMillis = Number(process.env.FETCH_TIMEOUT_MILLIS ?? 20000);
const snapshotManifestUrl = `${siteUrl}/data/launch-sites/manifest.json`;
const sourceManifestPath = process.env.LAUNCH_SITES_MANIFEST;
// The data is imported weekly. Six weeks without new data are worth a look at the import.
const maxSnapshotAgeDays = Number(process.env.MAX_SNAPSHOT_AGE_DAYS ?? 45);
const maxImportAgeDays = 14;
const dayMillis = 24 * 60 * 60 * 1000;
const deployWorkflow = `${process.env.GITHUB_REPOSITORY ?? "CloudbasePredictor/CloudbasePredictor"}/actions/workflows/web-deploy.yml`;
const launchSitesRepository = "CloudbasePredictor/launch-sites";
const sourceFolder = "sources/paraglidingearth";

const expectedCommit = git("rev-parse", "HEAD");
const expectedShort = expectedCommit.slice(0, 8);
const headCommittedAt = Number(git("show", "-s", "--format=%ct", "HEAD")) * 1000;
const headAgeMinutes = (Date.now() - headCommittedAt) / 60000;

console.log(`Site:            ${siteUrl}`);
console.log(`Default branch:  ${expectedShort} (committed ${headAgeMinutes.toFixed(0)} min ago)`);

// Neither check may terminate the process before the other has reported its result.
const siteProblem = await findSiteProblem();
const snapshotProblem = await findSnapshotProblem();
reportResult("site_status", siteProblem);
reportResult("dataset_status", snapshotProblem);
process.exitCode = siteProblem || snapshotProblem ? 1 : 0;

async function findSiteProblem() {
  let buildInfo;
  try {
    buildInfo = await fetchBuildInfo();
  } catch (error) {
    return [error.message];
  }
  if (buildInfo === null) {
    return [
      "The live site does not expose build-info.json.",
      "The deployed build predates the freshness instrumentation, or the deploy is not publishing it.",
      "Expected: " + buildInfoUrl,
      "",
      "If this is the first run after adding generateWebBuildInfo, push to the default branch and let",
      "the deploy publish once; this check goes green on the next run.",
    ];
  }

  const deployedCommit = typeof buildInfo.commit === "string" ? buildInfo.commit : "";
  const deployedShort = deployedCommit.slice(0, 8) || "unknown";
  console.log(`Deployed:        ${deployedShort} (version ${buildInfo.version ?? "?"})`);
  if (!/^[0-9a-f]{40}$/iu.test(deployedCommit)) {
    return [`${buildInfoUrl} has no readable commit.`];
  }

  if (deployedCommit === expectedCommit) {
    console.log(`\nPASS  The live site is serving the default branch (${expectedShort}).`);
    return null;
  }

  // The site is behind. Say by how much, and in which direction.
  const behind = countCommitsBetween(deployedCommit, expectedCommit);
  let drift;
  if (behind !== null) {
    drift = `The live site is ${behind} commit(s) behind the default branch.`;
  } else if (isShallowRepository()) {
    // On a shallow clone the deployed commit may simply be a normal ancestor beyond the fetch depth,
    // so don't accuse a force-push we cannot actually see.
    drift =
      `Cannot measure the drift: the deployed commit ${deployedShort} is not in this shallow clone's ` +
      "history. It may be an ordinary ancestor beyond the fetch depth, a force-push, or a build from elsewhere.";
  } else {
    drift = `The deployed commit ${deployedShort} is not in this branch's history (force-push, or a build from elsewhere).`;
  }

  if (headAgeMinutes < graceMinutes) {
    console.log(`\nPASS  ${drift}`);
    console.log(
      `      HEAD is only ${headAgeMinutes.toFixed(0)} min old and the grace window is ${graceMinutes} min — ` +
        "a deploy is plausibly still in flight.",
    );
    return null;
  }

  return [
    `The live site is stale: serving ${deployedShort}, but the default branch is at ${expectedShort}.`,
    drift,
    `HEAD has been on the default branch for ${headAgeMinutes.toFixed(0)} min, well past the ${graceMinutes} min grace window,`,
    "so the deploy did not merely lag — it did not happen, or it failed.",
    "",
    "Check the most recent 'Deploy Web to GitHub Pages' run. A failed release gate SKIPS the deploy",
    "job rather than turning the deploy red, which is exactly the silence this check exists to break.",
  ];
}

/**
 * Returns the lines of a failure message when the launch-site dataset on the live site is missing or unreadable,
 * when a deploy did not bring the newer one of launch-sites, when that one is older or differs under the same date, or when it is
 * old and launch-sites does not ask ParaglidingEarth; otherwise logs its age and returns null.
 */
async function findSnapshotProblem() {
  let live;
  let source;
  try {
    [live, source] = await Promise.all([fetchManifest(snapshotManifestUrl), readSourceManifest()]);
  } catch (error) {
    return [error.message];
  }
  const ageDays = Math.floor((Date.now() - live.generatedAt) / dayMillis);
  console.log(`Launch sites:    ${live.manifest.siteCount} sites, dataset generated ${ageDays} day(s) ago`);

  try {
    if (source.generatedAt > live.generatedAt) {
      writeOutput("dataset_update", "true");
      const [lastDeploy, importedAt] = await Promise.all([fetchLastRun(deployWorkflow), fetchImportDate()]);
      // GitHub Pages can answer with the old manifest for ten minutes after a deploy.
      const isSettled = Date.now() - lastDeploy > graceMinutes * 60_000;
      if (lastDeploy > importedAt && isSettled) {
        return [
          `launch-sites has data of ${isoDate(source.generatedAt)}, but the live site still serves that of ${isoDate(live.generatedAt)}.`,
          `The deploy of ${isoDate(lastDeploy)} ran after it reached master there (${isoDate(importedAt)}) and did not bring it.`,
          "",
          "Check the most recent 'Deploy Web to GitHub Pages' runs.",
        ];
      }
      console.log("\nPASS  launch-sites has newer data. The next deploy brings it.");
      return null;
    }
    if (source.generatedAt < live.generatedAt) {
      return [
        `launch-sites went back to data of ${isoDate(source.generatedAt)}, but the live site serves that of ${isoDate(live.generatedAt)}.`,
        "Every deploy refuses older data and keeps the live one: installed apps take newer data only when generatedAt grows.",
        "Raise generatedAt in launch-sites above the date of the live data.",
      ];
    }
    if (source.generatedAt === live.generatedAt && !isDeepStrictEqual(source.manifest, live.manifest)) {
      return [
        `launch-sites and the live site have different data of the same date ${isoDate(live.generatedAt)}.`,
        "Every deploy refuses it: installed apps take newer data only when generatedAt grows. Raise it in launch-sites.",
      ];
    }
    if (ageDays <= maxSnapshotAgeDays) {
      console.log("\nPASS  launch-sites has no newer data, and the live dataset is within the age limit.");
      return null;
    }
    const [schedule, lastImport] = await Promise.all([
      fetchSchedule(),
      // A scheduled run asks every source that is not paused; one by hand asks another one perhaps.
      fetchLastRun(`${launchSitesRepository}/actions/workflows/import.yml`, "&event=schedule"),
    ]);
    if (schedule !== "paused" && Date.now() - lastImport <= maxImportAgeDays * dayMillis) {
      console.log(
        `\nPASS  The dataset is over the limit of ${maxSnapshotAgeDays} days, but launch-sites still asks ParaglidingEarth ` +
          `(last scheduled run ${isoDate(lastImport)}).`,
      );
      return null;
    }
    return [
      `The launch-site dataset on the live site is ${ageDays} days old (limit ${maxSnapshotAgeDays}).`,
      schedule === "paused"
        ? `launch-sites does not ask ParaglidingEarth: its schedule in ${sourceFolder}/source.json is "paused".`
        : `launch-sites had no scheduled import in the last ${maxImportAgeDays} days (last run: ${lastImport ? isoDate(lastImport) : "none"}).`,
      "",
      `Check the 'Import' workflow of ${launchSitesRepository}.`,
    ];
  } catch (error) {
    return [`Cannot tell whether the launch-site dataset (${ageDays} days old) is kept current: ${error.message}`];
  }
}

/** Reads the manifest of the live site and its date. */
async function fetchManifest(url) {
  const response = await fetch(url, {
    cache: "no-store",
    headers: { "Cache-Control": "no-cache" },
    signal: AbortSignal.timeout(fetchTimeoutMillis),
  }).catch((error) => {
    throw new Error(`Could not reach ${url}: ${error}`);
  });
  if (!response.ok) throw new Error(`${url} returned HTTP ${response.status}`);
  return withDate(await response.json().catch(() => null), url);
}

/** Reads the manifest built from launch-sites and its date. */
async function readSourceManifest() {
  const text = await readFile(sourceManifestPath ?? "", "utf8").catch(() => {
    throw new Error(
      "The launch sites were not built from launch-sites. See the output of build-snapshot.mjs; " +
        "LAUNCH_SITES_MANIFEST must be the path of the built manifest.",
    );
  });
  return withDate(JSON.parse(text), sourceManifestPath);
}

function withDate(manifest, origin) {
  const generatedAt = Date.parse(manifest?.generatedAt);
  if (Number.isNaN(generatedAt)) throw new Error(`${origin} has no readable generatedAt date.`);
  return { generatedAt, manifest };
}

/**
 * Returns when the newest finished run of a workflow (`<owner>/<repo>/actions/workflows/<file>`) started, or 0 without
 * one. Its result does not matter: a failed run has an alert of its own. Throws when GitHub gives no readable answer.
 */
async function fetchLastRun(workflow, filter = "") {
  const url = `${workflow}/runs?status=completed&per_page=20${filter}`;
  const runs = (await fetchFromGitHub(url))?.workflow_runs;
  if (!Array.isArray(runs)) throw new Error(`${url} returned no list of runs`);
  const dates = runs
    .filter(({ conclusion }) => conclusion !== "cancelled" && conclusion !== "skipped")
    .map((run) => Date.parse(run.run_started_at));
  if (dates.some(Number.isNaN)) throw new Error(`${url} returned a run without a date`);
  return Math.max(0, ...dates);
}

/** When the newest data of ParaglidingEarth reached master of launch-sites; its import can wait in a pull request. */
async function fetchImportDate() {
  const url = `${launchSitesRepository}/commits?sha=master&path=${sourceFolder}/import.json&per_page=1`;
  const date = Date.parse((await fetchFromGitHub(url))?.[0]?.commit?.committer?.date);
  if (Number.isNaN(date)) throw new Error(`${url} returned no commit with a date`);
  return date;
}

/** How often launch-sites asks ParaglidingEarth: "weekly" or "paused". */
async function fetchSchedule() {
  const url = `${launchSitesRepository}/contents/${sourceFolder}/source.json`;
  const schedule = (await fetchFromGitHub(url, "application/vnd.github.raw+json"))?.fetch?.schedule;
  if (typeof schedule !== "string") throw new Error(`${url} names no schedule`);
  return schedule;
}

/** Reads the JSON answer of GitHub to a path below /repos/. */
async function fetchFromGitHub(url, accept = "application/vnd.github+json") {
  const token = process.env.GH_TOKEN;
  const response = await fetch(`${process.env.GITHUB_API_URL ?? "https://api.github.com"}/repos/${url}`, {
    headers: { Accept: accept, ...(token ? { Authorization: `Bearer ${token}` } : {}) },
    signal: AbortSignal.timeout(fetchTimeoutMillis),
  });
  if (!response.ok) throw new Error(`${url} returned HTTP ${response.status}`);
  return response.json();
}

function isoDate(millis) {
  return new Date(millis).toISOString();
}

async function fetchBuildInfo() {
  const response = await fetch(buildInfoUrl, {
    cache: "no-store",
    headers: { "Cache-Control": "no-cache" },
    signal: AbortSignal.timeout(fetchTimeoutMillis),
  }).catch((error) => {
    throw new Error(`Could not reach ${buildInfoUrl}: ${error}`);
  });
  if (response.status === 404) return null;
  if (!response.ok) throw new Error(`${buildInfoUrl} returned HTTP ${response.status}`);
  return response.json().catch(() => {
    throw new Error(`${buildInfoUrl} is not valid JSON — the deploy published something unexpected.`);
  });
}

/** Number of commits on the default branch that the deployed build is missing, or null if unknown. */
function countCommitsBetween(fromCommit, toCommit) {
  if (!/^[0-9a-f]{7,40}$/iu.test(fromCommit)) return null;
  try {
    return Number(git("rev-list", "--count", `${fromCommit}..${toCommit}`));
  } catch {
    return null;
  }
}

/** True when running in a shallow clone, where a missing commit may just be beyond the fetch depth. */
function isShallowRepository() {
  try {
    return git("rev-parse", "--is-shallow-repository") === "true";
  } catch {
    return false;
  }
}

function git(...args) {
  return execFileSync("git", args, { encoding: "utf8" }).trim();
}

function writeOutput(name, value) {
  if (process.env.GITHUB_OUTPUT) appendFileSync(process.env.GITHUB_OUTPUT, `${name}=${value}\n`);
}

function reportResult(output, problem) {
  writeOutput(output, problem ? "failure" : "success");
  if (problem) {
    console.error(`\nFAIL  ${problem[0]}`);
    for (const line of problem.slice(1)) console.error(line ? `      ${line}` : "");
  }
}
