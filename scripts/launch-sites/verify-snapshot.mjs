// Verifies a launch-site snapshot of format 1 against its own manifest: shape, sizes, hashes and site counts of the
// tiles, unique ids, coordinates inside their tile, and the name index names.tsv.

import { readdir, readFile } from "node:fs/promises";
import path from "node:path";
import crypto from "node:crypto";

const NAME_INDEX_PATH = "names.tsv";
// The Android app refuses other paths.
const TILE_PATH_PATTERN = /^tiles\/\d{1,3}\/\d{1,3}\.json$/u;

const DEFAULT_MIN_SITES = 1;
const DEFAULT_MAX_TILE_BYTES = 5_000_000;
// About 40 bytes a site; 11,500 sites take 0.46 MB. The ceiling leaves room for growth, not for a format slip.
const DEFAULT_MAX_NAME_INDEX_BYTES = 1_500_000;

function isFiniteNumber(value) {
  return typeof value === "number" && Number.isFinite(value);
}

/** The id the apps give a site, or its position and name when it has none. */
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
 * Returns `{ ok, errors }`; never throws for expected validation failures
 * (missing/corrupt files, mismatched counts, etc).
 */
export async function verifySnapshot(dir, options = {}) {
  const minSites = options.minSites ?? DEFAULT_MIN_SITES;
  const maxTileBytes = options.maxTileBytes ?? DEFAULT_MAX_TILE_BYTES;
  const maxNameIndexBytes = options.maxNameIndexBytes ?? DEFAULT_MAX_NAME_INDEX_BYTES;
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
  // The Android app compares the dates as texts, so all must have the same form.
  if (Number.isNaN(Date.parse(manifest.generatedAt)) || new Date(manifest.generatedAt).toISOString() !== manifest.generatedAt) {
    errors.push(`generatedAt must have the form 2026-01-31T00:00:00.000Z, got ${JSON.stringify(manifest.generatedAt)}`);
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

  for (const tileMeta of tiles) {
    if (!TILE_PATH_PATTERN.test(tileMeta.path)) {
      errors.push(`Tile path is not of the form tiles/<lat>/<lon>.json: ${JSON.stringify(tileMeta.path)}`);
      continue;
    }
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
    if (actualBytes !== tileMeta.bytes) {
      errors.push(`Tile ${tileMeta.path} byte size mismatch: manifest says ${tileMeta.bytes}, actual ${actualBytes}`);
    }
    const actualSha256 = crypto.createHash("sha256").update(raw, "utf8").digest("hex");
    if (actualSha256 !== tileMeta.sha256) {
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

    const features = Array.isArray(tileData.features) ? tileData.features : [];
    summedSiteCount += features.length;
    if (features.length !== tileMeta.siteCount) {
      errors.push(`Tile ${tileMeta.path} siteCount mismatch: manifest says ${tileMeta.siteCount}, actual ${features.length}`);
    }

    for (const feature of features) {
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

  errors.push(...(await verifyNameIndex(dir, manifest, maxNameIndexBytes)));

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

/** Checks the name index against its manifest entry. Returns the errors found. */
async function verifyNameIndex(dir, manifest, maxNameIndexBytes) {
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
  const { name, license } = manifest.source ?? {};
  if (!raw.startsWith(`#launch-site-names\t1\n#source\t${name}\n#license\t${license}\n`)) {
    errors.push("Name index does not start with its format, source and licence");
  }
  const rowCount = raw.split("\n").filter((line) => line !== "" && !line.startsWith("#")).length;
  if (rowCount !== entry.entryCount) {
    errors.push(`Name index entryCount mismatch: manifest says ${entry.entryCount}, actual ${rowCount}`);
  }
  return errors;
}
