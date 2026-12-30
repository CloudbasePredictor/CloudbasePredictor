#!/usr/bin/env node

// Builds the launch sites that ship in the APK: the launches of the combined database (format 2, set combined-by-sa)
// as a commit of the repository launch-sites builds them. The files are the published ones byte for byte, so the app
// tells from the sha256 values of a newer manifest which of them are still current. The manifest leaves out what the
// app does not read, the landing places and the downloads.
// source.txt names the commit. Nothing is written unless everything passes verify-bundle.mjs.
//
// Usage: node scripts/launch-sites/build-bundle.mjs --output <dir> [--ref <commit on master>]
//          [--repository <url or path>]

import { execFileSync } from "node:child_process";
import { cp, mkdir, mkdtemp, readFile, rm, writeFile } from "node:fs/promises";
import os from "node:os";
import path from "node:path";
import process from "node:process";
import { parseArgs } from "node:util";

import { checkOut, REPOSITORY } from "./checkout.mjs";
import { bundledPaths, verifyBundle } from "./verify-bundle.mjs";

const SET = "v2/combined-by-sa";
/** The database has about 12,000 launches; far fewer are a truncated set. */
const MIN_LAUNCHES = 8000;

/** The manifest of the bundle: one line, without the parts that the app does not read. */
export function bundledManifest({ landings, launches: { ids, geojson, csv, ...launches }, ...manifest }) {
  return `${JSON.stringify({ ...manifest, launches })}\n`;
}

async function main() {
  const { values } = parseArgs({
    options: {
      output: { type: "string" },
      ref: { type: "string", default: "master" },
      repository: { type: "string", default: REPOSITORY },
    },
  });
  if (!values.output) throw new Error("Missing required --output <dir> argument");

  const workDir = await mkdtemp(path.join(os.tmpdir(), "launch-sites-"));
  try {
    const checkout = path.join(workDir, "repository");
    const site = path.join(workDir, "site");
    const bundle = path.join(workDir, "bundle");
    const commit = await checkOut(values.repository, values.ref, checkout);
    execFileSync(process.execPath, [path.join(checkout, "src/build-site.mjs"), site], { stdio: "inherit" });

    const manifest = JSON.parse(await readFile(path.join(site, SET, "manifest.json"), "utf8"));
    for (const file of bundledPaths(manifest.launches)) {
      const target = path.join(bundle, file);
      // The paths come from the manifest; one that leaves the folder is refused here and by the apps.
      if (!target.startsWith(`${bundle}${path.sep}`)) throw new Error(`Unexpected path ${file}`);
      await mkdir(path.dirname(target), { recursive: true });
      await cp(path.join(site, SET, file), target);
    }
    await writeFile(path.join(bundle, "manifest.json"), bundledManifest(manifest));
    await writeFile(path.join(bundle, "source.txt"), `${values.repository}/tree/${commit}\n`);
    const errors = await verifyBundle(bundle, { minLaunches: MIN_LAUNCHES });
    if (errors.length > 0) throw new Error(`The built launch sites are not usable:\n  - ${errors.join("\n  - ")}`);

    await rm(values.output, { recursive: true, force: true });
    await cp(bundle, values.output, { recursive: true });
    const { count, datasetId } = manifest.launches;
    console.log(`${count} launches of ${manifest.generatedAt} (dataset ${datasetId}) from commit ${commit} written to ${values.output}`);
  } finally {
    await rm(workDir, { recursive: true, force: true });
  }
}

if (import.meta.main ?? process.argv[1] === new URL(import.meta.url).pathname) {
  main().catch((error) => {
    console.error(error.message);
    process.exitCode = 1;
  });
}
