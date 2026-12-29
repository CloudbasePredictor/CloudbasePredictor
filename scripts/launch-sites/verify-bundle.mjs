// Checks the launches of the combined launch-site database, format 2, against their own manifest: sizes, hashes and
// counts of the files, unique ids, positions inside their tile, and the lists of names.

import crypto from "node:crypto";
import { readdir, readFile } from "node:fs/promises";
import path from "node:path";

// The apps refuse other paths.
const TILE_PATH = /^launches\/\d{1,3}\/\d{1,3}\.json$/u;
const NAMES_PATH = "launches/names.tsv";
const OTHER_NAMES_PATH = "launches/other-names.tsv";

/** Every file that `launches` of a manifest lists. */
export const bundledPaths = ({ tiles, names, otherNames }) => [names.path, otherNames.path, ...tiles.map(({ path: file }) => file)];

/** Returns the errors found in the folder `dir`, which holds manifest.json and the files of its launches only. */
export async function verifyBundle(dir, { minLaunches = 1 } = {}) {
  const errors = [];
  const manifest = JSON.parse(await readFile(path.join(dir, "manifest.json"), "utf8"));
  const { schemaVersion, generatedAt, sources = [], source = {}, launches = {} } = manifest;
  const { count, tiles = [], names = {}, otherNames = {} } = launches;
  if (schemaVersion !== 2) return [`schemaVersion must be 2, got ${JSON.stringify(schemaVersion)}`];
  if (names.path !== NAMES_PATH || otherNames.path !== OTHER_NAMES_PATH) return ["the manifest names other lists of names"];
  const strange = tiles.find((tile) => !TILE_PATH.test(tile.path));
  if (strange) return [`unexpected tile path ${JSON.stringify(strange.path)}`];
  // The Android app compares the dates as texts, so all must have the same form.
  if (Number.isNaN(Date.parse(generatedAt)) || new Date(generatedAt).toISOString() !== generatedAt) {
    errors.push(`generatedAt must have the form 2026-01-31T00:00:00.000Z, got ${JSON.stringify(generatedAt)}`);
  }
  if (!(count >= minLaunches)) errors.push(`${count} launches are below the minimum of ${minLaunches}`);
  const keys = new Set(sources.map(({ key }) => key));
  for (const { key, name, attributionShort } of sources) {
    if (!key || !name || !attributionShort) errors.push(`source ${key} has no name or attribution`);
  }

  const read = async (entry) => {
    const text = await readFile(path.join(dir, entry.path), "utf8").catch(() => undefined);
    if (text === undefined) errors.push(`${entry.path} is missing`);
    else if (Buffer.byteLength(text) !== entry.bytes) errors.push(`${entry.path}: size mismatch`);
    else if (crypto.createHash("sha256").update(text).digest("hex") !== entry.sha256) errors.push(`${entry.path}: sha256 mismatch`);
    else return text;
    return undefined;
  };

  const ids = new Set();
  let total = 0;
  for (const tile of tiles) {
    const text = await read(tile);
    if (text === undefined) continue;
    const sites = JSON.parse(text).launches;
    total += sites.length;
    if (sites.length !== tile.count) errors.push(`${tile.path}: ${sites.length} launches, the manifest says ${tile.count}`);
    for (const { id, name, lat, lon, members = [] } of sites) {
      if (ids.has(id)) errors.push(`${id} is there twice`);
      ids.add(id);
      if (!name) errors.push(`${id} has no name`);
      const isInside = lat >= tile.south && lon >= tile.west && (lat < tile.north || lat === 90) && (lon < tile.east || lon === 180);
      if (!isInside) errors.push(`${id} is outside its tile ${tile.path}`);
      if (!members.includes(id) || members.some((member) => !keys.has(member.split(":")[0]))) {
        errors.push(`${id} has records of unknown sources: ${members}`);
      }
    }
  }
  if (total !== count) errors.push(`${total} launches in the tiles, the manifest says ${count}`);

  const nameIndex = await read(names);
  if (nameIndex !== undefined) {
    if (!nameIndex.startsWith(`#launch-site-names\t1\n#source\t${source.name}\n#license\t${source.license}\n`)) {
      errors.push(`${NAMES_PATH} does not start with its format, source and licence`);
    }
    const rows = nameIndex.split("\n").filter((line) => line !== "" && !line.startsWith("#"));
    if (rows.length !== names.entryCount) errors.push(`${NAMES_PATH}: ${rows.length} names, the manifest says ${names.entryCount}`);
    const unknown = rows.find((row) => !ids.has(row.split("\t")[0]));
    if (unknown) errors.push(`${NAMES_PATH} names an unknown launch: ${unknown}`);
  }
  const others = await read(otherNames);
  if (others !== undefined && !others.startsWith("id\tname\n")) errors.push(`${OTHER_NAMES_PATH} does not start with its columns`);

  const listed = new Set(bundledPaths(launches));
  const found = await readdir(path.join(dir, "launches"), { recursive: true, withFileTypes: true });
  for (const entry of found.filter((file) => file.isFile())) {
    const file = path.relative(dir, path.join(entry.parentPath, entry.name)).split(path.sep).join("/");
    if (!listed.has(file)) errors.push(`${file} is not in the manifest`);
  }
  return errors;
}
