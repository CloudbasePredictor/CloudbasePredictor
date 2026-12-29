import { test } from "node:test";
import assert from "node:assert/strict";
import { appendFile, cp, mkdtemp, readFile, rm, writeFile } from "node:fs/promises";
import os from "node:os";
import path from "node:path";
import { fileURLToPath } from "node:url";

import { verifySnapshot } from "./verify-snapshot.mjs";

const SAMPLE = fileURLToPath(new URL("./fixtures/sample", import.meta.url));
const TILE = "tiles/68/93.json";

test("the sample of the browser gate is sound", async () => {
  assert.deepEqual(await verifySnapshot(SAMPLE), { ok: true, errors: [] });
});

async function editManifest(dir, change) {
  const file = path.join(dir, "manifest.json");
  const manifest = JSON.parse(await readFile(file, "utf8"));
  change(manifest);
  await writeFile(file, JSON.stringify(manifest));
}

for (const { name, damage, minSites, message } of [
  { name: "too few sites", damage: () => {}, minSites: 7, message: /siteCount 6 is below the minimum of 7/u },
  { name: "a changed tile", damage: (dir) => appendFile(path.join(dir, TILE), " "), message: /93\.json sha256 mismatch/u },
  { name: "a missing tile", damage: (dir) => rm(path.join(dir, TILE)), message: /missing or unreadable: tiles\/68\/93\.json/u },
  { name: "a tile that is not listed", damage: (dir) => editManifest(dir, (manifest) => manifest.tiles.shift()),
    message: /not referenced by the manifest/u },
  { name: "a changed name index", damage: (dir) => appendFile(path.join(dir, "names.tsv"), "1\t1\t1\t\tA\n"),
    message: /Name index sha256 mismatch/u },
  { name: "a missing name index", damage: (dir) => rm(path.join(dir, "names.tsv")), message: /Name index missing/u },
  { name: "a date in another form", damage: (dir) => editManifest(dir, (manifest) => { manifest.generatedAt = "2026-07-12"; }),
    message: /generatedAt must have the form/u },
  { name: "a tile path outside the snapshot", damage: (dir) => editManifest(dir, (manifest) => { manifest.tiles[0].path = "../a.json"; }),
    message: /not of the form tiles/u },
]) {
  test(`verifySnapshot refuses ${name}`, async (t) => {
    const dir = await mkdtemp(path.join(os.tmpdir(), "verify-snapshot-"));
    t.after(() => rm(dir, { recursive: true, force: true }));
    await cp(SAMPLE, dir, { recursive: true });
    await damage(dir);
    const { ok, errors } = await verifySnapshot(dir, { minSites });
    assert.equal(ok, false);
    assert.match(errors.join("\n"), message);
  });
}
