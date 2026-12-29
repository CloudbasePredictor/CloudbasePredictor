import { test } from "node:test";
import assert from "node:assert/strict";
import { execFile, execFileSync } from "node:child_process";
import crypto from "node:crypto";
import { createServer } from "node:http";
import { mkdir, mkdtemp, readdir, readFile, rm, writeFile } from "node:fs/promises";
import os from "node:os";
import path from "node:path";
import { fileURLToPath } from "node:url";

import { compactTileJson } from "./compact.mjs";

const SCRIPT = fileURLToPath(new URL("./build-snapshot.mjs", import.meta.url));
const DATE = "2026-12-01T00:00:00.000Z";
const TILE = "tiles/68/93.json";
/** Stands in for the script of launch-sites: the source folder already holds the files. */
const BUILD_SCRIPT = `
import { cp } from "node:fs/promises";
await cp(process.argv[2], process.argv[3], { recursive: true });
`;

const listed = (text) => ({ bytes: Buffer.byteLength(text), sha256: crypto.createHash("sha256").update(text).digest("hex") });

/** The files of a snapshot with `count` sites in one tile. */
function snapshotFiles({ count = 8000, generatedAt = DATE } = {}) {
  const ids = Array.from({ length: count }, (_, index) => String(index + 1));
  const tile = JSON.stringify({
    features: ids.map((id) => ({ id, geometry: { coordinates: [7, 47] }, properties: { pge_site_id: id, name: "A", N: "0" } })),
  }, null, 2);
  const names = `#launch-site-names\t1\n#source\tS\n#license\tL\n${ids.map((id) => `${id}\t47\t7\t\tA\n`).join("")}`;
  const manifest = {
    schemaVersion: 1,
    datasetId: listed(tile).sha256.slice(0, 32),
    generatedAt,
    siteCount: count,
    source: { name: "S", license: "L" },
    tiles: [{ path: TILE, south: 46, west: 6, north: 48, east: 8, siteCount: count, ...listed(tile) }],
    nameIndex: { path: "names.tsv", entryCount: count, ...listed(names) },
  };
  return { [TILE]: tile, "names.tsv": names, "manifest.json": JSON.stringify(manifest) };
}

/** Runs the script with a local repository that has the given files, one commit each. */
async function setUp(t, ...versions) {
  const dir = await mkdtemp(path.join(os.tmpdir(), "build-snapshot-test-"));
  t.after(() => rm(dir, { recursive: true, force: true }));
  const repository = path.join(dir, "repository");
  const git = (...args) => execFileSync("git", [
    "-C", repository, "-c", "user.name=Test", "-c", "user.email=test@example.org", "-c", "commit.gpgsign=false", ...args,
  ], { encoding: "utf8" }).trim();
  execFileSync("git", ["init", "--quiet", "--initial-branch=master", repository]);
  const commits = [];
  for (const files of versions) {
    for (const [file, text] of Object.entries({ "src/build.mjs": BUILD_SCRIPT, ...prefixed(files) })) {
      await mkdir(path.dirname(path.join(repository, file)), { recursive: true });
      await writeFile(path.join(repository, file), text);
    }
    git("add", "--all");
    git("commit", "--quiet", "--message", "Data");
    commits.push(git("rev-parse", "HEAD"));
  }
  const output = path.join(dir, "output");
  await mkdir(output);
  await writeFile(path.join(output, "old.txt"), "old");
  const run = (...args) => new Promise((resolve) => {
    execFile(process.execPath, [SCRIPT, "--repository", repository, "--output", output, ...args],
      (error, stdout, stderr) => resolve({ exitCode: error?.code ?? 0, stdout, stderr }));
  });
  const read = (file) => readFile(path.join(output, file), "utf8");
  return { commits, git, repository, output, run, read };
}

function prefixed(files) {
  return Object.fromEntries(Object.entries(files).map(([file, text]) => [`sources/paraglidingearth/${file}`, text]));
}

/** Serves the manifest, and a source.txt that names `commit`, if any. */
async function serve(t, body, status = 200, commit) {
  const server = createServer((request, response) => {
    if (request.url !== "/source.txt") response.writeHead(status).end(body);
    else if (commit) response.end(`https://example.org/launch-sites/tree/${commit}\n`);
    else response.writeHead(404).end();
  });
  await new Promise((resolve) => server.listen(0, "127.0.0.1", resolve));
  t.after(() => server.close());
  return `http://127.0.0.1:${server.address().port}`;
}

test("the newest commit replaces the output and is named in source.txt", async (t) => {
  const files = snapshotFiles();
  const { commits, repository, output, run, read } = await setUp(t, files);
  const { exitCode, stderr } = await run();
  assert.equal(exitCode, 0, stderr);
  assert.deepEqual((await readdir(output)).sort(), ["manifest.json", "names.tsv", "source.txt", "tiles"]);
  for (const [file, text] of Object.entries(files)) assert.equal(await read(file), text);
  assert.equal(await read("source.txt"), `${repository}/tree/${commits[0]}\n`);
});

test("--ref takes an older commit", async (t) => {
  const old = snapshotFiles();
  const { commits, run, read } = await setUp(t, old, snapshotFiles({ generatedAt: "2026-12-08T00:00:00.000Z" }));
  assert.equal((await run("--ref", commits[0])).exitCode, 0);
  assert.equal(await read("manifest.json"), old["manifest.json"]);
});

test("--compact changes the tiles only", async (t) => {
  const files = snapshotFiles();
  const { run, read } = await setUp(t, files);
  assert.equal((await run("--compact")).exitCode, 0);
  assert.equal(await read(TILE), compactTileJson(files[TILE]));
  assert.equal(await read("manifest.json"), files["manifest.json"]);
  assert.equal(await read("names.tsv"), files["names.tsv"]);
});

for (const { name, files, message } of [
  { name: "a truncated set", files: snapshotFiles({ count: 7999 }), message: /below the minimum of 8000/u },
  { name: "a damaged set", files: { ...snapshotFiles(), [TILE]: "{" }, message: /sha256 mismatch/u },
]) {
  test(`${name} fails and leaves the output alone`, async (t) => {
    const { output, run } = await setUp(t, files);
    const { exitCode, stderr } = await run();
    assert.equal(exitCode, 1);
    assert.match(stderr, message);
    assert.deepEqual(await readdir(output), ["old.txt"]);
  });
}

test("an unknown commit fails", async (t) => {
  const { output, run } = await setUp(t, snapshotFiles());
  assert.equal((await run("--ref", "missing")).exitCode, 1);
  assert.deepEqual(await readdir(output), ["old.txt"]);
});

test("a commit that is not on master fails", async (t) => {
  const { git, output, run } = await setUp(t, snapshotFiles());
  git("checkout", "--quiet", "-b", "proposal");
  git("commit", "--quiet", "--allow-empty", "--message", "Proposal");
  const { exitCode, stderr } = await run("--ref", git("rev-parse", "HEAD"));
  assert.equal(exitCode, 1, stderr);
  assert.deepEqual(await readdir(output), ["old.txt"]);
});

const DAMAGED = { ...snapshotFiles({ generatedAt: "2026-12-08T00:00:00.000Z" }), [TILE]: "{" };

test("the live commit is built again when the newest one is unusable", async (t) => {
  const live = snapshotFiles();
  const { commits, run, read } = await setUp(t, live, DAMAGED);
  const url = await serve(t, live["manifest.json"], 200, commits[0]);
  const { exitCode, stdout, stderr } = await run("--published-url", url);
  assert.equal(exitCode, 0, stderr);
  assert.match(stdout, /::warning title=Newest launch sites not used::.*sha256 mismatch/u);
  assert.equal(await read("manifest.json"), live["manifest.json"]);
  assert.ok((await read("source.txt")).endsWith(`/tree/${commits[0]}\n`));
});

test("an unusable newest commit fails when the site names no commit, and so does one named by hand", async (t) => {
  const live = snapshotFiles();
  const { commits, output, run } = await setUp(t, live, DAMAGED);
  const first = await run("--published-url", await serve(t, live["manifest.json"]));
  assert.equal(first.exitCode, 1);
  assert.match(first.stderr, /source\.txt names no commit/u);
  const named = await run("--ref", commits[1], "--published-url", await serve(t, live["manifest.json"], 200, commits[0]));
  assert.equal(named.exitCode, 1);
  assert.match(named.stderr, /sha256 mismatch/u);
  assert.deepEqual(await readdir(output), ["old.txt"]);
});

const manifestWith = (change) => JSON.stringify({ ...JSON.parse(snapshotFiles()["manifest.json"]), ...change });
for (const { name, published, status, message } of [
  { name: "the same data", published: manifestWith({}) },
  { name: "older data", published: manifestWith({ generatedAt: "2026-11-30T00:00:00.000Z", datasetId: "other" }) },
  { name: "a missing manifest", published: "", status: 404 },
  { name: "newer data", published: manifestWith({ generatedAt: "2026-12-01T00:00:01.000Z" }), message: /are older than the published/u },
  { name: "other data of the same date", published: manifestWith({ datasetId: "other" }), message: /both have the date/u },
]) {
  test(`${name} on the site ${message ? "stops" : "does not stop"} the build`, async (t) => {
    const { run } = await setUp(t, snapshotFiles());
    const { exitCode, stdout, stderr } = await run("--published-url", await serve(t, published, status));
    assert.equal(exitCode, message ? 1 : 0, stderr);
    if (message) assert.match(stdout, message);
    if (status === 404) assert.match(stdout, /::warning/u);
  });
}
