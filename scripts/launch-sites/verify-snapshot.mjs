#!/usr/bin/env node

// Verifies the integrity of a launch-sites snapshot produced by
// build-snapshot.mjs: manifest shape, tile file hashes/sizes, dedup and
// bounding-box consistency, no text in a broken encoding (repair-encoding.mjs),
// and the name index (name-index.mjs): present, matching its manifest entry,
// carrying the manifest's attribution and equal to the index rebuilt from the tiles.

import { readdir, readFile } from "node:fs/promises";
import path from "node:path";
import crypto from "node:crypto";
import process from "node:process";
import { pathToFileURL } from "node:url";

import { compactTileJson } from "./export-android-snapshot.mjs";
import { buildNameIndex, NAME_INDEX_PATH, NAME_INDEX_VERSION, parseNameIndex } from "./name-index.mjs";
import { repairTexts } from "./repair-encoding.mjs";

const DEFAULT_MIN_SITES = 1;
const DEFAULT_MAX_TILE_BYTES = 5_000_000;
// About 40 bytes a site; 11,500 sites take 0.46 MB. The ceiling leaves room for growth, not for a format slip.
const DEFAULT_MAX_NAME_INDEX_BYTES = 1_500_000;

function isFiniteNumber(value) {
  return typeof value === "number" && Number.isFinite(value);
}

/**
 * Recomputes the same stable id used by build-snapshot.mjs, from an already
 * built (canonical) snapshot feature.
 */
function stableIdFor(feature) {
  const properties = feature.properties || {};
  if (properties.pge_site_id !== undefined && properties.pge_site_id !== null && properties.pge_site_id !== "") {
    return String(properties.pge_site_id);
  }
  if (feature.id !== undefined && feature.id !== null && feature.id !== "") {
    return String(feature.id);
  }
  const coordinates = feature.geometry?.coordinates;
  const lon = coordinates?.[0];
  const lat = coordinates?.[1];
  const lonKey = isFiniteNumber(lon) ? lon.toFixed(5) : String(lon);
  const latKey = isFiniteNumber(lat) ? lat.toFixed(5) : String(lat);
  const name = properties.name !== undefined && properties.name !== null ? String(properties.name) : "";
  return `${lonKey},${latKey}:${name}`;
}

async function listFilesRecursive(dir) {
  const results = [];
  async function walk(currentDir) {
    let entries;
    try {
      entries = await readdir(currentDir, { withFileTypes: true });
    } catch (error) {
      if (error.code === "ENOENT") return;
      throw error;
    }
    for (const entry of entries) {
      const fullPath = path.join(currentDir, entry.name);
      if (entry.isDirectory()) {
        await walk(fullPath);
      } else if (entry.isFile()) {
        results.push(fullPath);
      }
    }
  }
  await walk(dir);
  return results;
}

function isWithinTileBounds(lon, lat, tileMeta) {
  const latOk = lat >= tileMeta.south && (lat < tileMeta.north || (tileMeta.north === 90 && lat === 90));
  const lonOk = lon >= tileMeta.west && (lon < tileMeta.east || (tileMeta.east === 180 && lon === 180));
  return latOk && lonOk;
}

/**
 * Verifies a snapshot directory against its own manifest.
 * Returns `{ ok, errors }`; never throws for expected validation failures
 * (missing/corrupt files, mismatched counts, etc).
 *
 * `compactTiles: true` checks the copy the Android app ships (export-android-snapshot.mjs): its manifest is
 * the published one, so the tile sizes and sha256 values name the published tiles, not the compact files.
 * Each tile must then be exactly the compact form the export writes; the name index, rebuilt from the tiles
 * and checked against its manifest entry, ties the ids, names and coordinates to the published dataset.
 */
export async function verifySnapshot(dir, options = {}) {
  const minSites = options.minSites ?? DEFAULT_MIN_SITES;
  const maxTileBytes = options.maxTileBytes ?? DEFAULT_MAX_TILE_BYTES;
  const maxNameIndexBytes = options.maxNameIndexBytes ?? DEFAULT_MAX_NAME_INDEX_BYTES;
  const compactTiles = options.compactTiles ?? false;
  const errors = [];

  let manifest;
  try {
    const manifestRaw = await readFile(path.join(dir, "manifest.json"), "utf8");
    manifest = JSON.parse(manifestRaw);
  } catch (error) {
    return { ok: false, errors: [`Failed to read manifest.json: ${error.message}`] };
  }

  if (manifest.schemaVersion !== 1) {
    errors.push(`schemaVersion must be 1, got ${JSON.stringify(manifest.schemaVersion)}`);
  }
  if (typeof manifest.datasetId !== "string" || manifest.datasetId.length === 0) {
    errors.push("datasetId must be a non-empty string");
  }
  if (!manifest.source || typeof manifest.source.name !== "string" || manifest.source.name.length === 0) {
    errors.push("source.name is required");
  }
  if (!manifest.source || typeof manifest.source.license !== "string" || manifest.source.license.length === 0) {
    errors.push("source.license is required");
  }
  if (!isFiniteNumber(manifest.siteCount) || manifest.siteCount < minSites) {
    errors.push(`siteCount ${manifest.siteCount} is below the minimum of ${minSites}`);
  }

  const tiles = Array.isArray(manifest.tiles) ? manifest.tiles : [];
  const manifestTilePaths = new Set();
  const seenStableIds = new Map(); // stableId -> tile path where first seen
  let summedSiteCount = 0;
  const tileJsons = [];

  for (const tileMeta of tiles) {
    manifestTilePaths.add(tileMeta.path);
    const tileFilePath = path.join(dir, ...tileMeta.path.split("/"));

    let raw;
    try {
      raw = await readFile(tileFilePath, "utf8");
    } catch (error) {
      errors.push(`Tile file missing or unreadable: ${tileMeta.path} (${error.message})`);
      continue;
    }

    const actualBytes = Buffer.byteLength(raw, "utf8");
    if (!compactTiles && actualBytes !== tileMeta.bytes) {
      errors.push(`Tile ${tileMeta.path} byte size mismatch: manifest says ${tileMeta.bytes}, actual ${actualBytes}`);
    }
    const actualSha256 = crypto.createHash("sha256").update(raw, "utf8").digest("hex");
    if (!compactTiles && actualSha256 !== tileMeta.sha256) {
      errors.push(`Tile ${tileMeta.path} sha256 mismatch: manifest says ${tileMeta.sha256}, actual ${actualSha256}`);
    }
    if (actualBytes > maxTileBytes) {
      errors.push(`Tile ${tileMeta.path} exceeds maxTileBytes: ${actualBytes} > ${maxTileBytes}`);
    }

    let tileData;
    try {
      tileData = JSON.parse(raw);
    } catch (error) {
      errors.push(`Tile ${tileMeta.path} is not valid JSON: ${error.message}`);
      continue;
    }
    if (compactTiles && compactTileJson(raw) !== raw) {
      errors.push(`Tile ${tileMeta.path} is not in the compact form export-android-snapshot.mjs writes`);
    }
    tileJsons.push(raw);

    const features = Array.isArray(tileData.features) ? tileData.features : [];
    summedSiteCount += features.length;
    if (features.length !== tileMeta.siteCount) {
      errors.push(`Tile ${tileMeta.path} siteCount mismatch: manifest says ${tileMeta.siteCount}, actual ${features.length}`);
    }

    for (const feature of features) {
      if (JSON.stringify(repairTexts(feature)) !== JSON.stringify(feature)) {
        errors.push(`Tile ${tileMeta.path} holds text in a broken encoding: site ${stableIdFor(feature ?? {})}`);
      }

      const coordinates = feature?.geometry?.coordinates;
      const lon = coordinates?.[0];
      const lat = coordinates?.[1];
      const validCoordinates =
        isFiniteNumber(lon) && isFiniteNumber(lat) && lon >= -180 && lon <= 180 && lat >= -90 && lat <= 90;

      if (!validCoordinates) {
        errors.push(`Tile ${tileMeta.path} contains a feature with invalid coordinates: ${JSON.stringify(coordinates)}`);
      } else if (!isWithinTileBounds(lon, lat, tileMeta)) {
        errors.push(`Tile ${tileMeta.path} contains a feature outside its bounding box: [${lon}, ${lat}]`);
      }

      const stableId = stableIdFor(feature ?? {});
      if (seenStableIds.has(stableId)) {
        errors.push(`Duplicate stable id "${stableId}" found in ${seenStableIds.get(stableId)} and ${tileMeta.path}`);
      } else {
        seenStableIds.set(stableId, tileMeta.path);
      }
    }
  }

  if (summedSiteCount !== manifest.siteCount) {
    errors.push(`Sum of tile siteCounts (${summedSiteCount}) does not match manifest.siteCount (${manifest.siteCount})`);
  }

  errors.push(...(await verifyNameIndex(dir, manifest, tileJsons, maxNameIndexBytes)));

  const tilesDir = path.join(dir, "tiles");
  const onDiskTileFiles = await listFilesRecursive(tilesDir);
  for (const filePath of onDiskTileFiles) {
    const relativePath = path.relative(dir, filePath).split(path.sep).join("/");
    if (!manifestTilePaths.has(relativePath)) {
      errors.push(`Tile file on disk is not referenced by the manifest: ${relativePath}`);
    }
  }

  return { ok: errors.length === 0, errors };
}

/**
 * Checks the name index against its manifest entry and against the index rebuilt from the tiles that were
 * read. Returns the errors found.
 */
async function verifyNameIndex(dir, manifest, tileJsons, maxNameIndexBytes) {
  const entry = manifest.nameIndex;
  if (!entry || typeof entry !== "object") return ["nameIndex is required in the manifest"];
  if (entry.path !== NAME_INDEX_PATH) {
    return [`nameIndex.path must be ${NAME_INDEX_PATH}, got ${JSON.stringify(entry.path)}`];
  }
  let raw;
  try {
    raw = await readFile(path.join(dir, NAME_INDEX_PATH), "utf8");
  } catch (error) {
    return [`Name index missing or unreadable: ${NAME_INDEX_PATH} (${error.message})`];
  }
  const errors = [];
  const actualBytes = Buffer.byteLength(raw, "utf8");
  if (actualBytes !== entry.bytes) {
    errors.push(`Name index byte size mismatch: manifest says ${entry.bytes}, actual ${actualBytes}`);
  }
  if (actualBytes > maxNameIndexBytes) {
    errors.push(`Name index exceeds maxNameIndexBytes: ${actualBytes} > ${maxNameIndexBytes}`);
  }
  const actualSha256 = crypto.createHash("sha256").update(raw, "utf8").digest("hex");
  if (actualSha256 !== entry.sha256) {
    errors.push(`Name index sha256 mismatch: manifest says ${entry.sha256}, actual ${actualSha256}`);
  }
  const parsed = parseNameIndex(raw);
  errors.push(...parsed.errors.slice(0, 20).map((error) => `Name index: ${error}`));
  if (parsed.version !== NAME_INDEX_VERSION) {
    errors.push(`Name index version must be ${NAME_INDEX_VERSION}, got ${parsed.version}`);
  }
  if (parsed.source !== manifest.source?.name || parsed.license !== manifest.source?.license) {
    errors.push(
      `Name index attribution (${parsed.source}, ${parsed.license}) does not match the manifest source ` +
        `(${manifest.source?.name}, ${manifest.source?.license})`,
    );
  }
  if (parsed.rows.length !== entry.entryCount) {
    errors.push(`Name index entryCount mismatch: manifest says ${entry.entryCount}, actual ${parsed.rows.length}`);
  }
  const ids = new Set();
  for (const row of parsed.rows) {
    if (ids.has(row.id)) errors.push(`Name index lists site id "${row.id}" twice`);
    ids.add(row.id);
  }
  // Only a complete set of readable tiles gives the index to compare with; the tile errors cover the rest.
  if (tileJsons.length === (manifest.tiles ?? []).length) {
    const rebuilt = buildNameIndex(tileJsons, manifest.source);
    if (rebuilt.text !== raw) {
      errors.push("Name index differs from the index built from the tiles");
    }
  }
  return errors;
}

function parseArgs(argv) {
  if (argv.length === 0 || argv[0].startsWith("--")) {
    throw new Error(
      "Usage: verify-snapshot.mjs <snapshot-dir> [--min-sites <n>] [--max-tile-bytes <n>] [--compact-tiles]",
    );
  }
  const dir = argv[0];
  let minSites = DEFAULT_MIN_SITES;
  let maxTileBytes = DEFAULT_MAX_TILE_BYTES;
  let compactTiles = false;
  for (let i = 1; i < argv.length; i += 1) {
    const arg = argv[i];
    if (arg === "--min-sites") {
      minSites = Number(argv[(i += 1)]);
    } else if (arg === "--max-tile-bytes") {
      maxTileBytes = Number(argv[(i += 1)]);
    } else if (arg === "--compact-tiles") {
      compactTiles = true;
    } else {
      throw new Error(`Unknown argument: ${arg}`);
    }
  }
  return { dir, minSites, maxTileBytes, compactTiles };
}

async function main() {
  const { dir, minSites, maxTileBytes, compactTiles } = parseArgs(process.argv.slice(2));
  const resolvedDir = path.resolve(dir);
  const result = await verifySnapshot(resolvedDir, { minSites, maxTileBytes, compactTiles });

  if (!result.ok) {
    console.error(`Snapshot verification FAILED for ${resolvedDir}:`);
    for (const error of result.errors) {
      console.error(`  - ${error}`);
    }
    process.exit(1);
    return;
  }

  const manifest = JSON.parse(await readFile(path.join(resolvedDir, "manifest.json"), "utf8"));
  const largestTile = manifest.tiles.reduce((max, tile) => (max === null || tile.bytes > max.bytes ? tile : max), null);

  console.log(`Snapshot verification OK for ${resolvedDir}`);
  console.log(`  siteCount:   ${manifest.siteCount}`);
  console.log(`  tileCount:   ${manifest.tiles.length}`);
  console.log(`  largestTile: ${largestTile ? `${largestTile.path} (${largestTile.bytes} bytes)` : "n/a"}`);
  console.log(`  nameIndex:   ${manifest.nameIndex.entryCount} names (${manifest.nameIndex.bytes} bytes)`);
  console.log(`  datasetId:   ${manifest.datasetId}`);
}

const isMainModule = process.argv[1] !== undefined && import.meta.url === pathToFileURL(process.argv[1]).href;
if (isMainModule) {
  main().catch((error) => {
    console.error(error?.stack || error?.message || String(error));
    process.exitCode = 1;
  });
}
