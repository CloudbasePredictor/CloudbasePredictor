#!/usr/bin/env node

// Builds the launch-site snapshot of this project from a commit of the repository launch-sites, which holds the data
// and the script that turns it into the files of format 1 (manifest.json, tiles/ and names.tsv).
//
// The web deploy publishes the snapshot for the installed Android versions up to 1.12, which read format 1. The current
// apps read format 2 from the site of launch-sites itself; build-bundle.mjs builds the copy in the APK.
// source.txt names the commit. Nothing is written unless the whole snapshot passes verify-snapshot.mjs.
//
// Usage: node scripts/launch-sites/build-snapshot.mjs --output <dir> [--ref <commit on master>] [--published-url <url>]
//          [--repository <url or path>]
//
// --published-url: address of the snapshot that is live. The build fails when it would replace that one with older
// data, or with other data of the same date: installed apps take newer data only when `generatedAt` grows. When the
// newest commit is unusable, it builds the commit that is live, with a warning.

import { execFileSync } from "node:child_process";
import { cp, mkdtemp, readFile, rm, writeFile } from "node:fs/promises";
import os from "node:os";
import path from "node:path";
import process from "node:process";
import { isDeepStrictEqual, parseArgs } from "node:util";

import { checkOut, REPOSITORY, retry } from "./checkout.mjs";
import { verifySnapshot } from "./verify-snapshot.mjs";

/** The data has about 11,500 sites; far fewer are a truncated set. */
const MIN_SITES = 8000;

/** Builds and checks the files of `ref` in the new folder `dir`. */
async function build({ repository, ref, publishedUrl }, dir) {
  const checkout = path.join(dir, "repository");
  const built = path.join(dir, "built");
  const commit = await checkOut(repository, ref, checkout);
  execFileSync(
    process.execPath,
    [path.join(checkout, "src/build.mjs"), path.join(checkout, "sources/paraglidingearth"), built],
    { stdio: "inherit" },
  );
  const { errors } = await verifySnapshot(built, { minSites: MIN_SITES });
  if (errors.length > 0) throw new Error(`The built launch sites are not usable:\n  - ${errors.join("\n  - ")}`);
  const manifest = JSON.parse(await readFile(path.join(built, "manifest.json"), "utf8"));
  if (publishedUrl) await assertReplaces(manifest, publishedUrl);
  return { built, commit, manifest };
}

/** The commit that the published launch sites were built from. */
async function publishedCommit(url) {
  const response = await retry(() => fetch(`${url}/source.txt`, { cache: "no-store", signal: AbortSignal.timeout(20_000) }));
  const commit = response.ok && /\/tree\/([0-9a-f]{40})\s*$/u.exec(await response.text())?.[1];
  if (!commit) throw new Error(`${url}/source.txt names no commit (HTTP ${response.status})`);
  return commit;
}

/** Builds `ref`. When the newest commit is unusable, builds the published one again: other changes must still deploy. */
async function buildUsable({ ref, ...options }, workDir) {
  try {
    return await build({ ref, ...options }, path.join(workDir, "wanted"));
  } catch (error) {
    if (ref !== "master" || !options.publishedUrl) throw error;
    console.log(`::warning title=Newest launch sites not used::${error.message.replaceAll("\n", " ")}`);
    const commit = await publishedCommit(options.publishedUrl);
    return build({ ref: commit, ...options }, path.join(workDir, "published"));
  }
}

/** Throws when `manifest` must not replace the one published at `url`. */
async function assertReplaces(manifest, url) {
  let published;
  try {
    published = await retry(async () => {
      const response = await fetch(`${url}/manifest.json`, { cache: "no-store", signal: AbortSignal.timeout(20_000) });
      if (!response.ok) throw new Error(`HTTP ${response.status}`);
      return response.json();
    });
  } catch (error) {
    // A broken site must not prevent the deploy that repairs it.
    console.log(`::warning title=Published launch sites not compared::${url}/manifest.json: ${error.message}`);
    return;
  }
  if (Date.parse(manifest.generatedAt) < Date.parse(published.generatedAt)) {
    throw new Error(`The launch sites of ${manifest.generatedAt} are older than the published ones of ${published.generatedAt}`);
  }
  if (manifest.generatedAt === published.generatedAt && !isDeepStrictEqual(manifest, published)) {
    throw new Error(`The launch sites differ from the published ones, but both have the date ${manifest.generatedAt}`);
  }
}

async function main() {
  const { values } = parseArgs({
    options: {
      output: { type: "string" },
      ref: { type: "string", default: "master" },
      "published-url": { type: "string" },
      repository: { type: "string", default: REPOSITORY },
    },
  });
  if (!values.output) throw new Error("Missing required --output <dir> argument");

  const workDir = await mkdtemp(path.join(os.tmpdir(), "launch-sites-"));
  try {
    const { repository, ref } = values;
    const { built, commit, manifest } = await buildUsable({ repository, ref, publishedUrl: values["published-url"] }, workDir);
    await writeFile(path.join(built, "source.txt"), `${values.repository}/tree/${commit}\n`);

    await rm(values.output, { recursive: true, force: true });
    await cp(built, values.output, { recursive: true });
    console.log(
      `${manifest.siteCount} launch sites of ${manifest.generatedAt} (dataset ${manifest.datasetId}) from commit ` +
        `${commit} written to ${values.output}`,
    );
  } finally {
    await rm(workDir, { recursive: true, force: true });
  }
}

main().catch((error) => {
  console.error(error.message);
  process.exitCode = 1;
});
