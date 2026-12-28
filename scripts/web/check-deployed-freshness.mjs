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
// It also watches the age of the launch-site dataset the site serves. A deploy reuses the published
// dataset when ParaglidingEarth is unavailable (restore-deployed-snapshot.mjs), which keeps deploys
// working but would otherwise let the dataset age forever without anyone noticing. While ParaglidingEarth
// itself does not answer, an old dataset is the best there is and passes.

import { execFileSync } from "node:child_process";
import { appendFileSync } from "node:fs";

import { isSourceAnswering } from "../launch-sites/build-snapshot.mjs";
import { snapshotAgeDays } from "../launch-sites/restore-deployed-snapshot.mjs";

const siteUrl = (process.env.SITE_URL ?? "https://cloudbasepredictor.github.io/CloudbasePredictor")
  .replace(/\/+$/u, "");
const buildInfoUrl = `${siteUrl}/build-info.json`;
// A deploy takes a few minutes. Don't cry stale while one is plausibly still in flight.
const graceMinutes = Number(process.env.GRACE_MINUTES ?? 90);
const fetchTimeoutMillis = Number(process.env.FETCH_TIMEOUT_MILLIS ?? 20000);
const snapshotManifestUrl = `${siteUrl}/data/launch-sites/manifest.json`;
// The dataset is refreshed weekly. Six missed refreshes in a row is an outage worth a look.
const maxSnapshotAgeDays = Number(process.env.MAX_SNAPSHOT_AGE_DAYS ?? 45);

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
 * Returns the lines of a failure message when the launch-site dataset on the live site is missing,
 * unreadable, or older than the limit although ParaglidingEarth answers; otherwise logs its age and
 * returns null.
 */
async function findSnapshotProblem() {
  let response;
  try {
    response = await fetch(snapshotManifestUrl, {
      cache: "no-store",
      headers: { "Cache-Control": "no-cache" },
      signal: AbortSignal.timeout(fetchTimeoutMillis),
    });
  } catch (error) {
    return [`Could not reach ${snapshotManifestUrl}`, String(error)];
  }
  if (!response.ok) {
    return [
      `The live site does not serve a launch-site dataset (HTTP ${response.status}).`,
      "Expected: " + snapshotManifestUrl,
    ];
  }
  const manifest = await response.json().catch(() => null);
  const ageDays = snapshotAgeDays(manifest);
  if (ageDays === null) {
    return [`${snapshotManifestUrl} has no readable generatedAt date.`];
  }
  console.log(`Launch sites:    ${manifest.siteCount} sites, dataset generated ${ageDays} day(s) ago`);
  if (ageDays <= maxSnapshotAgeDays) {
    console.log("\nPASS  The live launch-site dataset is within the age limit.");
    return null;
  }
  if (!(await isSourceAnswering())) {
    console.log(
      `\nPASS  The dataset is over the limit of ${maxSnapshotAgeDays} days, but ParaglidingEarth does not answer: ` +
        "the site keeps its last good copy.",
    );
    return null;
  }
  return [
    `The launch-site dataset on the live site is ${ageDays} days old (limit ${maxSnapshotAgeDays}).`,
    `It was generated ${manifest.generatedAt}; the weekly refresh has not produced a newer one since.`,
    "ParaglidingEarth answers now. Deploys reuse the published dataset, so nothing else turns red.",
    "",
    "Check the latest 'Refresh launch-site snapshot' and 'Deploy Web to GitHub Pages' runs:",
    "a deploy may not have run since ParaglidingEarth came back, its answer may have changed, or the",
    "scheduled refresh workflow may be disabled.",
  ];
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

function reportResult(output, problem) {
  if (process.env.GITHUB_OUTPUT) {
    appendFileSync(process.env.GITHUB_OUTPUT, `${output}=${problem ? "failure" : "success"}\n`);
  }
  if (problem) {
    console.error(`\nFAIL  ${problem[0]}`);
    for (const line of problem.slice(1)) console.error(line ? `      ${line}` : "");
  }
}
