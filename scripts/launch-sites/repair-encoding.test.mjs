import { test } from "node:test";
import assert from "node:assert/strict";
import { mkdtemp, readFile, rm } from "node:fs/promises";
import os from "node:os";
import path from "node:path";
import { fileURLToPath } from "node:url";

import { buildSnapshot, repairSnapshot, writeSnapshot } from "./build-snapshot.mjs";
import { compactTileJson } from "./export-android-snapshot.mjs";
import { withNameIndex } from "./name-index.mjs";
import { repairText, repairTexts } from "./repair-encoding.mjs";
import { verifySnapshot } from "./verify-snapshot.mjs";

const CASES_PATH = path.join(path.dirname(fileURLToPath(import.meta.url)), "fixtures", "encoding-repair-cases.json");
const cases = JSON.parse(await readFile(CASES_PATH, "utf8"));

function siteCollection(name) {
  const properties = { pge_site_id: "13815", name, landing: { landing_description: `${name}, 45Â° left` } };
  return { features: [{ id: "13815", geometry: { coordinates: [11.02, 47.02] }, properties }] };
}

for (const { why, texts } of cases.broken) {
  test(`a broken text is repaired: ${why}`, () => {
    for (const { broken, repaired } of texts) assert.equal(repairText(broken), repaired);
  });
}

test("a sound text stays as it is, also what a repair gave", () => {
  const repaired = cases.broken.flatMap(({ texts }) => texts.map((text) => text.repaired));
  for (const text of [...cases.sound, ...repaired]) assert.equal(repairText(text), text);
});

test("only texts change in a nested value", () => {
  const value = { name: "Ã–tz", count: 2, none: null, landing: { list: ["Ã–tz", "Ötz"] } };
  assert.deepEqual(repairTexts(value), { name: "Ötz", count: 2, none: null, landing: { list: ["Ötz", "Ötz"] } });
});

test("a new snapshot holds the repaired names and descriptions", () => {
  const built = buildSnapshot(siteCollection("Gamskogl Ã–tztal"));

  assert.match(built.nameIndex.text, /\tGamskogl Ötztal\n/u);
  assert.equal(built.tiles[0].features[0].properties.landing.landing_description, "Gamskogl Ötztal, 45° left");
});

test("a published snapshot with broken texts becomes the one a new build gives", async (t) => {
  const sound = buildSnapshot(siteCollection("Gamskogl Ötztal"));
  const [tile] = sound.tiles;
  const manifest = {
    ...sound.manifest,
    datasetId: "old",
    tiles: [{ ...sound.manifest.tiles[0], bytes: 1, sha256: "0".repeat(64) }],
  };
  const broken = { manifest, tiles: [{ path: tile.path, json: tile.json.replaceAll("Ö", "Ã–") }] };

  const repaired = withNameIndex(repairSnapshot(broken));

  assert.deepEqual(repaired.manifest, sound.manifest);
  assert.equal(repaired.tiles[0].json, tile.json);
  assert.equal(repairSnapshot(repaired), repaired);

  const base = await mkdtemp(path.join(os.tmpdir(), "repair-encoding-"));
  t.after(() => rm(base, { recursive: true, force: true }));
  const dir = path.join(base, "launch-sites");
  await writeSnapshot(dir, withNameIndex({ manifest, tiles: broken.tiles.map((it) => ({ ...it, json: compactTileJson(it.json) })) }));
  assert.deepEqual((await verifySnapshot(dir, { compactTiles: true })).errors, [
    `Tile ${tile.path} holds text in a broken encoding: site 13815`,
  ]);
});
