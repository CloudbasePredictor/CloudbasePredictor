#!/usr/bin/env node

// Writes the compact launch-site snapshot that the Android app ships in its APK.
//
// The app reads launch sites from the snapshot the web app publishes; the bundled copy covers a first
// launch without network. This tool downloads the published snapshot (verified against its manifest
// by restore-deployed-snapshot.mjs), drops the properties the app never reads, minifies every tile and
// writes the result to the app's assets. The manifest is kept as published, or as the next deploy publishes
// it when the restore had texts to repair: its sha256 values name the published tiles, so the app can tell
// whether a bundled tile is still current without downloading it.
// The name index is rebuilt from the published tiles (name-index.mjs), which gives the bytes the site
// publishes for them, so its manifest entry names the published index as well.
//
// Usage:
//   node scripts/launch-sites/export-android-snapshot.mjs \
//     --base-url https://cloudbasepredictor.github.io/CloudbasePredictor/data/launch-sites \
//     --output app/src/main/assets/launch-sites

import path from "node:path";
import process from "node:process";
import { pathToFileURL } from "node:url";

import { writeSnapshot } from "./build-snapshot.mjs";
import { restoreSnapshot } from "./restore-deployed-snapshot.mjs";
import { withNameIndex } from "./name-index.mjs";

// Properties the app does not read. The app reads the nested `landing` object, not these copies.
const UNUSED_PROPERTIES = new Set([
  "place",
  "ffvl_site_id",
  "landing_lat",
  "landing_lng",
  "takeoff_parking_lat",
  "takeoff_parking_lng",
  "landing_parking_lat",
  "landing_parking_lng",
]);

// Orientation ratings and activity flags where "0" means the same to the app as a missing value.
const ZERO_MEANS_ABSENT = new Set([
  "N", "NE", "E", "SE", "S", "SW", "W", "NW",
  "paragliding", "hanggliding", "thermals", "soaring", "winch", "xc", "flatland", "hike",
]);

function compactObject(object, isDropped) {
  const out = {};
  for (const [key, value] of Object.entries(object ?? {})) {
    if (value === null || value === undefined || value === "" || isDropped(key, value)) continue;
    out[key] = value;
  }
  return out;
}

/** Returns the compact, minified JSON of one published tile. */
export function compactTileJson(tileJson) {
  const { features = [] } = JSON.parse(tileJson);
  const compact = features.map((feature) => {
    const properties = compactObject(
      feature.properties,
      (key, value) => UNUSED_PROPERTIES.has(key) || (ZERO_MEANS_ABSENT.has(key) && value === "0"),
    );
    if (properties.landing && typeof properties.landing === "object") {
      const landing = compactObject(properties.landing, () => false);
      if (Object.keys(landing).length > 0) properties.landing = landing;
      else delete properties.landing;
    }
    const out = {};
    if (feature.id !== undefined) out.id = feature.id;
    out.geometry = { coordinates: feature.geometry?.coordinates ?? [] };
    out.properties = properties;
    return out;
  });
  return JSON.stringify({ features: compact });
}

function parseArgs(argv) {
  const args = { baseUrl: undefined, output: undefined };
  for (let i = 0; i < argv.length; i += 1) {
    const arg = argv[i];
    if (arg === "--base-url") {
      args.baseUrl = argv[(i += 1)];
    } else if (arg === "--output") {
      args.output = argv[(i += 1)];
    } else {
      throw new Error(`Unknown argument: ${arg}`);
    }
  }
  if (!args.baseUrl) throw new Error("Missing required --base-url <url> argument");
  if (!args.output) throw new Error("Missing required --output <dir> argument");
  return args;
}

async function main() {
  const args = parseArgs(process.argv.slice(2));
  const { manifest, tiles, nameIndex } = withNameIndex(await restoreSnapshot(args.baseUrl));
  const compactTiles = tiles.map((tile) => ({ path: tile.path, json: compactTileJson(tile.json) }));
  const outputDir = path.resolve(args.output);
  await writeSnapshot(outputDir, { manifest, tiles: compactTiles, nameIndex });
  const bytes = compactTiles.reduce((sum, tile) => sum + Buffer.byteLength(tile.json, "utf8"), 0);
  console.log(
    `Exported ${manifest.siteCount} sites in ${tiles.length} tiles (${bytes} bytes), ` +
      `${manifest.nameIndex.entryCount} names (${manifest.nameIndex.bytes} bytes), ` +
      `generated ${manifest.generatedAt}, datasetId=${manifest.datasetId}, to ${outputDir}`,
  );
}

const isMainModule = process.argv[1] !== undefined && import.meta.url === pathToFileURL(process.argv[1]).href;
if (isMainModule) {
  main().catch((error) => {
    console.error(error?.stack || error?.message || String(error));
    process.exitCode = 1;
  });
}
