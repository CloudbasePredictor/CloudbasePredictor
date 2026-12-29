#!/usr/bin/env node

// Builds the launch-site snapshot of this project from a commit of the repository launch-sites, which holds the data
// and the script that turns it into the files of format 1 (manifest.json, tiles/ and names.tsv).
//
// The web deploy publishes the snapshot. The Android app ships it in compact form (--compact): its manifest stays the
// published one, so the app can tell from the sha256 values whether a bundled tile is still current.
// source.txt names the commit. Nothing is written unless the whole snapshot passes verify-snapshot.mjs.
//
// Usage: node scripts/launch-sites/build-snapshot.mjs --output <dir> [--ref <branch or commit>] [--compact]
//          [--published-url <url>] [--repository <url or path>]
//
// --published-url: address of the snapshot that is live. The build fails when it would replace that one with older
// data, or with other data of the same date: installed apps take newer data only when `generatedAt` grows.

import { execFileSync } from "node:child_process";
import { cp, mkdtemp, readFile, rm, writeFile } from "node:fs/promises";
import os from "node:os";
import path from "node:path";
import process from "node:process";
import { setTimeout as sleep } from "node:timers/promises";
import { isDeepStrictEqual, parseArgs } from "node:util";

import { compactTileJson } from "./compact.mjs";
import { verifySnapshot } from "./verify-snapshot.mjs";

const REPOSITORY = "https://github.com/CloudbasePredictor/launch-sites";
/** The data has about 11,500 sites; far fewer are a truncated set. */
const MIN_SITES = 8000;
const ATTEMPTS = 3;

async function retry(action) {
  for (let attempt = 1; ; attempt += 1) {
    try {
      return await action();
    } catch (error) {
      if (attempt === ATTEMPTS) throw error;
      await sleep(1000 * attempt);
    }
  }
}

/** Checks out `ref` into the new folder `dir` and returns its commit. */
async function checkOut(repository, ref, dir) {
  execFileSync("git", ["init", "--quiet", dir]);
  const git = (...args) => execFileSync("git", ["-C", dir, ...args], { encoding: "utf8" }).trim();
  await retry(() => git("fetch", "--quiet", "--depth", "1", "--", repository, ref));
  git("checkout", "--quiet", "FETCH_HEAD");
  return git("rev-parse", "HEAD");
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
      compact: { type: "boolean", default: false },
      "published-url": { type: "string" },
      repository: { type: "string", default: REPOSITORY },
    },
  });
  if (!values.output) throw new Error("Missing required --output <dir> argument");

  const workDir = await mkdtemp(path.join(os.tmpdir(), "launch-sites-"));
  try {
    const checkout = path.join(workDir, "repository");
    const built = path.join(workDir, "built");
    const commit = await checkOut(values.repository, values.ref, checkout);
    execFileSync(
      process.execPath,
      [path.join(checkout, "src/build.mjs"), path.join(checkout, "sources/paraglidingearth"), built],
      { stdio: "inherit" },
    );

    const { errors } = await verifySnapshot(built, { minSites: MIN_SITES });
    if (errors.length > 0) throw new Error(`The built launch sites are not usable:\n  - ${errors.join("\n  - ")}`);
    const manifest = JSON.parse(await readFile(path.join(built, "manifest.json"), "utf8"));
    if (values["published-url"]) await assertReplaces(manifest, values["published-url"]);

    if (values.compact) {
      for (const tile of manifest.tiles) {
        const file = path.join(built, tile.path);
        await writeFile(file, compactTileJson(await readFile(file, "utf8")));
      }
    }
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
