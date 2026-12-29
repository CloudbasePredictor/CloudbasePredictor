import assert from "node:assert/strict";
import { execFile, execFileSync } from "node:child_process";
import crypto from "node:crypto";
import { cp, mkdir, mkdtemp, readdir, readFile, rm, writeFile } from "node:fs/promises";
import os from "node:os";
import path from "node:path";
import { test } from "node:test";
import { fileURLToPath } from "node:url";

import { verifyBundle } from "./verify-bundle.mjs";

const SCRIPT = fileURLToPath(new URL("./build-bundle.mjs", import.meta.url));
const FIXTURE = fileURLToPath(new URL("./fixtures/combined", import.meta.url));
const TILE = "launches/68/95.json";
/** Stands in for the script of launch-sites: the repository already holds the files. */
const BUILD_SCRIPT = `
import { cp } from "node:fs/promises";
await cp(new URL("../built", import.meta.url), process.argv[2], { recursive: true });
`;

const listed = (text) => ({ bytes: Buffer.byteLength(text), sha256: crypto.createHash("sha256").update(text).digest("hex") });

/** The published files of a set with `count` launches in one tile. */
function publishedFiles(count = 8000) {
  const ids = Array.from({ length: count }, (_, index) => `pge:${index + 1}`);
  const tile = `{"launches":[${ids.map((id) => `{"id":"${id}","name":"A","lat":47,"lon":10,"members":["${id}"]}`).join(",\n")}]}\n`;
  const names = `#launch-site-names\t1\n#source\tS\n#license\tL\n${ids.map((id) => `${id}\t47\t10\t\tA\n`).join("")}`;
  const otherNames = "id\tname\npge:1\tB\n";
  const manifest = {
    schemaVersion: 2,
    generatedAt: "2026-12-01T00:00:00.000Z",
    source: { name: "S", license: "L" },
    sources: [{ key: "pge", name: "S", attributionShort: "© S" }],
    launches: {
      datasetId: "d", count, ids: "launches/ids.json", geojson: "launches.geojson", csv: "launches.csv",
      names: { path: "launches/names.tsv", entryCount: count, ...listed(names) },
      otherNames: { path: "launches/other-names.tsv", ...listed(otherNames) },
      tiles: [{ path: TILE, south: 46, west: 10, north: 48, east: 12, count, ...listed(tile) }],
    },
    landings: { tiles: [{ path: "landings/68/95.json" }] },
  };
  return {
    [TILE]: tile,
    "launches/names.tsv": names,
    "launches/other-names.tsv": otherNames,
    "launches/ids.json": "{}",
    "landings/68/95.json": "{}",
    "launches.csv": "id\n",
    "manifest.json": JSON.stringify(manifest, null, 2),
  };
}

async function tempDir(t) {
  const dir = await mkdtemp(path.join(os.tmpdir(), "build-bundle-test-"));
  t.after(() => rm(dir, { recursive: true, force: true }));
  return dir;
}

/** Runs the script with a local repository that builds `files`. */
async function run(t, files, ...args) {
  const dir = await tempDir(t);
  const repository = path.join(dir, "repository");
  const all = { "src/build-site.mjs": BUILD_SCRIPT };
  for (const [file, text] of Object.entries(files)) all[`built/v2/combined-by-sa/${file}`] = text;
  for (const [file, text] of Object.entries(all)) {
    await mkdir(path.dirname(path.join(repository, file)), { recursive: true });
    await writeFile(path.join(repository, file), text);
  }
  const git = (...command) => execFileSync("git", [
    "-C", repository, "-c", "user.name=Test", "-c", "user.email=test@example.org", "-c", "commit.gpgsign=false", ...command,
  ], { encoding: "utf8" }).trim();
  git("init", "--quiet", "--initial-branch=master");
  git("add", "--all");
  git("commit", "--quiet", "--message", "Data");
  const output = path.join(dir, "output");
  await mkdir(output);
  await writeFile(path.join(output, "old.txt"), "old");
  const result = await new Promise((resolve) => {
    execFile(process.execPath, [SCRIPT, "--repository", repository, "--output", output, ...args],
      (error, stdout, stderr) => resolve({ exitCode: error?.code ?? 0, stdout, stderr }));
  });
  const names = (await readdir(output, { recursive: true, withFileTypes: true }))
    .filter((entry) => entry.isFile())
    .map((entry) => path.relative(output, path.join(entry.parentPath, entry.name)))
    .sort();
  return { ...result, repository, names, commit: git("rev-parse", "HEAD"), read: (file) => readFile(path.join(output, file), "utf8") };
}

test("the bundle has the launches as published and nothing of the landing places", async (t) => {
  const files = publishedFiles();
  const { exitCode, stderr, names, read, repository, commit } = await run(t, files);
  assert.equal(exitCode, 0, stderr);
  const copied = [TILE, "launches/names.tsv", "launches/other-names.tsv"];
  assert.deepEqual(names, [...copied, "manifest.json", "source.txt"].sort());
  for (const file of copied) assert.equal(await read(file), files[file]);
  assert.equal(await read("source.txt"), `${repository}/tree/${commit}\n`);
  const { landings, launches: { ids, geojson, csv, ...launches }, ...rest } = JSON.parse(files["manifest.json"]);
  assert.deepEqual(JSON.parse(await read("manifest.json")), { ...rest, launches });
});

for (const { name, files, message } of [
  { name: "a truncated set", files: publishedFiles(7999), message: /below the minimum of 8000/u },
  { name: "a damaged tile", files: { ...publishedFiles(), [TILE]: "{" }, message: /size mismatch/u },
]) {
  test(`${name} fails and leaves the output alone`, async (t) => {
    const { exitCode, stderr, names } = await run(t, files);
    assert.equal(exitCode, 1);
    assert.match(stderr, message);
    assert.deepEqual(names, ["old.txt"]);
  });
}

test("the fixture of the browser gate is a valid set", async () => {
  assert.deepEqual(await verifyBundle(FIXTURE), []);
});

for (const { name, change, message } of [
  { name: "another format", change: (manifest) => { manifest.schemaVersion = 1; }, message: /schemaVersion/u },
  { name: "a path outside the set", change: ({ launches }) => { launches.tiles[0].path = "../secret.json"; }, message: /tile path/u },
  { name: "another date form", change: (manifest) => { manifest.generatedAt = "2026-12-01"; }, message: /generatedAt/u },
  { name: "a wrong hash", change: ({ launches }) => { launches.names.sha256 = "0"; }, message: /names\.tsv: sha256/u },
  { name: "a missing tile", change: ({ launches }) => { launches.tiles[0].path = "launches/1/1.json"; }, message: /1\.json is missing/u },
  { name: "a wrong count", change: ({ launches }) => { launches.count += 1; }, message: /the manifest says/u },
  { name: "an unknown source", change: (manifest) => { manifest.sources = []; }, message: /unknown sources/u },
  { name: "a tile that does not hold its launches", change: ({ launches }) => { launches.tiles[0].south = 47.99; }, message: /outside its tile/u },
]) {
  test(`the check finds ${name}`, async (t) => {
    const dir = await tempDir(t);
    await cp(FIXTURE, dir, { recursive: true });
    const file = path.join(dir, "manifest.json");
    const manifest = JSON.parse(await readFile(file, "utf8"));
    change(manifest);
    await writeFile(file, JSON.stringify(manifest));
    assert.match((await verifyBundle(dir)).join("\n"), message);
  });
}
