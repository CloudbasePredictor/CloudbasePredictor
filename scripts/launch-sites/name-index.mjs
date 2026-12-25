// Name index of the launch-site snapshot: one line per named site with its id and coordinates, so the apps can
// find a launch site by name worldwide without loading every tile.
//
// The index is derived from the tiles only, so the builder, the restore of a deployed snapshot and the Android
// export all write the same bytes for the same tiles, and the verifier can rebuild it to check it.
//
// Format (UTF-8, LF line ends, tab-separated):
//   #launch-site-names<TAB>1
//   #source<TAB>ParaglidingEarth
//   #license<TAB>CC BY-SA 3.0
//   #columns<TAB>id<TAB>latitude<TAB>longitude<TAB>country<TAB>name
//   <id><TAB><latitude><TAB><longitude><TAB><country code or empty><TAB><name>
//
// The source and licence lines repeat the manifest's `source`, so the file keeps its attribution when it is
// read or copied on its own. Rows follow the tile order of the manifest; a site id that appears twice keeps its
// first row, as the apps keep the first site of an id.

import crypto from "node:crypto";

export const NAME_INDEX_PATH = "names.tsv";
export const NAME_INDEX_FORMAT = "launch-site-names";
export const NAME_INDEX_VERSION = 1;
const COLUMNS = ["id", "latitude", "longitude", "country", "name"];

function isFiniteNumber(value) {
  return typeof value === "number" && Number.isFinite(value);
}

/** Trims and collapses whitespace, so no field can hold a tab or a line break; empty becomes null. */
function cleanText(value) {
  if (value === undefined || value === null) return null;
  const cleaned = String(value).replace(/\s+/gu, " ").trim();
  return cleaned.length > 0 ? cleaned : null;
}

/**
 * The row of one snapshot feature, or null when the apps would not show it as a launch site: the same rules as
 * the Kotlin conversion (`ParaglidingEarthFeature.toDomainModel`), an id from `pge_site_id` or the feature id,
 * a name and valid coordinates.
 */
function rowFor(feature) {
  const properties = feature?.properties ?? {};
  const id = cleanText(properties.pge_site_id) ?? cleanText(feature?.id);
  const name = cleanText(properties.name);
  const [lon, lat] = feature?.geometry?.coordinates ?? [];
  const validCoordinates =
    isFiniteNumber(lon) && isFiniteNumber(lat) && lon >= -180 && lon <= 180 && lat >= -90 && lat <= 90;
  if (id === null || name === null || !validCoordinates) return null;
  const country = cleanText(properties.countryCode)?.toLowerCase() ?? "";
  return { id, line: `${id}\t${lat}\t${lon}\t${country}\t${name}` };
}

/**
 * Builds the name index from tile files in manifest order.
 *
 * @param tileJsons the JSON text of every tile, in the order of `manifest.tiles`
 * @param source the manifest's `{ name, license }`
 * @returns `{ path, text, entry }`, where `entry` is the manifest's `nameIndex` value
 */
export function buildNameIndex(tileJsons, source) {
  const seenIds = new Set();
  const rows = [];
  for (const json of tileJsons) {
    const features = JSON.parse(json)?.features;
    for (const feature of Array.isArray(features) ? features : []) {
      const row = rowFor(feature);
      if (row === null || seenIds.has(row.id)) continue;
      seenIds.add(row.id);
      rows.push(row.line);
    }
  }
  const header = [
    `#${NAME_INDEX_FORMAT}\t${NAME_INDEX_VERSION}`,
    `#source\t${cleanText(source?.name) ?? ""}`,
    `#license\t${cleanText(source?.license) ?? ""}`,
    `#columns\t${COLUMNS.join("\t")}`,
  ];
  const text = `${[...header, ...rows].join("\n")}\n`;
  const entry = {
    path: NAME_INDEX_PATH,
    entryCount: rows.length,
    bytes: Buffer.byteLength(text, "utf8"),
    sha256: crypto.createHash("sha256").update(text, "utf8").digest("hex"),
  };
  return { path: NAME_INDEX_PATH, text, entry };
}

/**
 * Adds the name index to a snapshot of the shape `writeSnapshot` takes (`{ manifest, tiles }`, tiles with
 * `json`), deriving it from the tiles. A `nameIndex` the manifest already lists is replaced, so a snapshot
 * published by an older builder gets the index of the current format.
 */
export function withNameIndex(snapshot) {
  const index = buildNameIndex(
    snapshot.tiles.map((tile) => tile.json),
    snapshot.manifest.source,
  );
  return {
    ...snapshot,
    manifest: { ...snapshot.manifest, nameIndex: index.entry },
    nameIndex: { path: index.path, text: index.text },
  };
}

/**
 * Parses a name index. Returns `{ version, source, license, rows, errors }`; never throws for a malformed file.
 * Rows are `{ id, latitude, longitude, country, name }`.
 */
export function parseNameIndex(text) {
  const errors = [];
  const lines = text.endsWith("\n") ? text.slice(0, -1).split("\n") : text.split("\n");
  if (!text.endsWith("\n")) errors.push("the file must end with a line break");
  const meta = new Map();
  const rows = [];
  lines.forEach((line, index) => {
    if (line.startsWith("#")) {
      const [key, ...values] = line.slice(1).split("\t");
      meta.set(key, values);
      return;
    }
    const fields = line.split("\t");
    if (fields.length !== COLUMNS.length) {
      errors.push(`line ${index + 1} has ${fields.length} fields instead of ${COLUMNS.length}`);
      return;
    }
    const [id, latitude, longitude, country, name] = fields;
    rows.push({ id, latitude: Number(latitude), longitude: Number(longitude), country, name });
  });
  if (!lines[0]?.startsWith(`#${NAME_INDEX_FORMAT}\t`)) {
    errors.push(`the first line must be #${NAME_INDEX_FORMAT}<TAB><version>`);
  }
  const version = Number(meta.get(NAME_INDEX_FORMAT)?.[0]);
  return {
    version,
    source: meta.get("source")?.join("\t") ?? null,
    license: meta.get("license")?.join("\t") ?? null,
    rows,
    errors,
  };
}
