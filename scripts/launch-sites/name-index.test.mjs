import { test } from "node:test";
import assert from "node:assert/strict";
import { mkdtemp, readFile, writeFile } from "node:fs/promises";
import path from "node:path";
import os from "node:os";
import crypto from "node:crypto";
import { fileURLToPath } from "node:url";

import { buildSnapshot, writeSnapshot } from "./build-snapshot.mjs";
import { buildNameIndex, parseNameIndex, withNameIndex } from "./name-index.mjs";
import { verifySnapshot } from "./verify-snapshot.mjs";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const FIXTURE_PATH = path.join(__dirname, "fixtures", "sample.geojson");
const SOURCE = { name: "ParaglidingEarth", license: "CC BY-SA 3.0" };

async function builtFixture() {
  return buildSnapshot(JSON.parse(await readFile(FIXTURE_PATH, "utf8")));
}

async function writtenFixture() {
  const built = await builtFixture();
  const outputDir = path.join(await mkdtemp(path.join(os.tmpdir(), "launch-sites-names-")), "snapshot");
  await writeSnapshot(outputDir, built);
  return { built, outputDir };
}

function tile(features) {
  return JSON.stringify({ features });
}

function sha256(text) {
  return crypto.createHash("sha256").update(text, "utf8").digest("hex");
}

/** Rewrites names.tsv and its manifest entry together, so only the content check can catch the change. */
async function replaceNameIndex(outputDir, text) {
  await writeFile(path.join(outputDir, "names.tsv"), text, "utf8");
  const manifestPath = path.join(outputDir, "manifest.json");
  const manifest = JSON.parse(await readFile(manifestPath, "utf8"));
  manifest.nameIndex = {
    ...manifest.nameIndex,
    bytes: Buffer.byteLength(text, "utf8"),
    sha256: sha256(text),
    entryCount: parseNameIndex(text).rows.length,
  };
  await writeFile(manifestPath, `${JSON.stringify(manifest, null, 2)}\n`, "utf8");
}

test("the index starts with its format, the source and the licence, then one row per site", () => {
  const index = buildNameIndex(
    [
      tile([
        {
          id: "f-1",
          geometry: { coordinates: [11.5217, 47.6631] },
          properties: { pge_site_id: " 5001 ", name: "  Brauneck\tNord\nhang ", countryCode: "DE" },
        },
      ]),
    ],
    SOURCE,
  );

  assert.equal(
    index.text,
    "#launch-site-names\t1\n#source\tParaglidingEarth\n#license\tCC BY-SA 3.0\n" +
      "#columns\tid\tlatitude\tlongitude\tcountry\tname\n" +
      "5001\t47.6631\t11.5217\tde\tBrauneck Nord hang\n",
  );
  assert.deepEqual(index.entry, {
    path: "names.tsv",
    entryCount: 1,
    bytes: Buffer.byteLength(index.text, "utf8"),
    sha256: sha256(index.text),
  });
});

test("the index keeps the sites the apps show: an id, a name and valid coordinates, the first row of an id", () => {
  const index = buildNameIndex(
    [
      tile([
        { id: "feature-id", geometry: { coordinates: [7.75, 46.71] }, properties: { name: "Niederhorn" } },
        { id: "no-name", geometry: { coordinates: [7.0, 46.0] }, properties: { name: "  " } },
        { geometry: { coordinates: [7.0, 46.0] }, properties: { name: "No id" } },
        { id: "bad", geometry: { coordinates: [7.0, 95.0] }, properties: { name: "Bad latitude" } },
        { id: "x", geometry: { coordinates: [8.0, 46.0] }, properties: { pge_site_id: "7", name: "First" } },
      ]),
      tile([{ id: "y", geometry: { coordinates: [9.0, 47.0] }, properties: { pge_site_id: "7", name: "Second" } }]),
    ],
    SOURCE,
  );

  const parsed = parseNameIndex(index.text);
  assert.deepEqual(parsed.errors, []);
  assert.deepEqual(parsed.rows, [
    { id: "feature-id", latitude: 46.71, longitude: 7.75, country: "", name: "Niederhorn" },
    { id: "7", latitude: 46, longitude: 8, country: "", name: "First" },
  ]);
  assert.equal(parsed.source, "ParaglidingEarth");
  assert.equal(parsed.license, "CC BY-SA 3.0");
});

test("a built snapshot lists the index in its manifest and writes it next to the tiles", async () => {
  const { built, outputDir } = await writtenFixture();

  const text = await readFile(path.join(outputDir, "names.tsv"), "utf8");
  const manifest = JSON.parse(await readFile(path.join(outputDir, "manifest.json"), "utf8"));
  assert.deepEqual(manifest.nameIndex, {
    path: "names.tsv",
    entryCount: built.manifest.siteCount,
    bytes: Buffer.byteLength(text, "utf8"),
    sha256: sha256(text),
  });
  assert.deepEqual(manifest.source, SOURCE);
  assert.ok(text.includes("\n5001\t47.6631\t11.5217\tde\tBrauneck Nordhang\n"), text);
  assert.equal(text, (await builtFixture()).nameIndex.text, "the same input gives the same index");
});

test("withNameIndex adds the index to a snapshot published before it existed and replaces a stale one", async () => {
  const built = await builtFixture();
  const { nameIndex: _ignored, ...withoutIndex } = built.manifest;
  const old = { manifest: withoutIndex, tiles: built.tiles.map(({ path: tilePath, json }) => ({ path: tilePath, json })) };

  const added = withNameIndex(old);
  assert.deepEqual(added.manifest.nameIndex, built.manifest.nameIndex);
  assert.equal(added.nameIndex.text, built.nameIndex.text);

  const stale = withNameIndex({ ...old, manifest: { ...withoutIndex, nameIndex: { path: "names.tsv", bytes: 1 } } });
  assert.deepEqual(stale.manifest.nameIndex, built.manifest.nameIndex);
});

test("verifySnapshot fails without a name index in the manifest or on disk", async () => {
  const { outputDir } = await writtenFixture();
  const manifestPath = path.join(outputDir, "manifest.json");
  const manifest = JSON.parse(await readFile(manifestPath, "utf8"));
  delete manifest.nameIndex;
  await writeFile(manifestPath, `${JSON.stringify(manifest, null, 2)}\n`, "utf8");

  const result = await verifySnapshot(outputDir);
  assert.equal(result.ok, false);
  assert.ok(result.errors.some((message) => /nameIndex is required/u.test(message)), JSON.stringify(result.errors));
});

test("verifySnapshot fails when names.tsv does not match its manifest entry", async () => {
  const { outputDir } = await writtenFixture();
  const indexPath = path.join(outputDir, "names.tsv");
  await writeFile(indexPath, `${await readFile(indexPath, "utf8")}9\t1\t1\t\tExtra\n`, "utf8");

  const result = await verifySnapshot(outputDir);
  assert.equal(result.ok, false);
  assert.ok(result.errors.some((message) => /Name index sha256 mismatch/u.test(message)), JSON.stringify(result.errors));
  assert.ok(result.errors.some((message) => /byte size mismatch/u.test(message)), JSON.stringify(result.errors));
});

test("verifySnapshot fails when the index lost its attribution, even with a matching manifest entry", async () => {
  const { outputDir } = await writtenFixture();
  const text = await readFile(path.join(outputDir, "names.tsv"), "utf8");
  await replaceNameIndex(outputDir, text.replace("#license\tCC BY-SA 3.0\n", "#license\t\n"));

  const result = await verifySnapshot(outputDir);
  assert.equal(result.ok, false);
  assert.ok(result.errors.some((message) => /attribution/u.test(message)), JSON.stringify(result.errors));
});

test("verifySnapshot fails when the index does not match the tiles, even with a matching manifest entry", async () => {
  const { outputDir } = await writtenFixture();
  const text = await readFile(path.join(outputDir, "names.tsv"), "utf8");
  await replaceNameIndex(outputDir, text.replace("Beatenberg", "Beatenberg West"));

  const result = await verifySnapshot(outputDir);
  assert.equal(result.ok, false);
  assert.deepEqual(result.errors, ["Name index differs from the index built from the tiles"]);
});

test("verifySnapshot fails on a malformed row and on an index above the size ceiling", async () => {
  const { outputDir } = await writtenFixture();
  const text = await readFile(path.join(outputDir, "names.tsv"), "utf8");
  await replaceNameIndex(outputDir, `${text}broken row\n`);

  const result = await verifySnapshot(outputDir, { maxNameIndexBytes: 100 });
  assert.equal(result.ok, false);
  assert.ok(result.errors.some((message) => /line \d+ has 1 fields/u.test(message)), JSON.stringify(result.errors));
  assert.ok(result.errors.some((message) => /exceeds maxNameIndexBytes/u.test(message)), JSON.stringify(result.errors));
});
