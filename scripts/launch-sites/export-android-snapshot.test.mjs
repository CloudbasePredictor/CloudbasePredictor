import { test } from "node:test";
import assert from "node:assert/strict";

import { mkdtemp, readFile, writeFile } from "node:fs/promises";
import os from "node:os";
import path from "node:path";
import { fileURLToPath } from "node:url";

import { buildSnapshot, writeSnapshot } from "./build-snapshot.mjs";
import { compactTileJson } from "./export-android-snapshot.mjs";
import { withNameIndex } from "./name-index.mjs";
import { verifySnapshot } from "./verify-snapshot.mjs";

const FIXTURE_PATH = path.join(path.dirname(fileURLToPath(import.meta.url)), "fixtures", "sample.geojson");

test("compactTileJson keeps what the app reads and drops the rest", () => {
  const published = JSON.stringify(
    {
      features: [
        {
          id: "11216",
          geometry: { coordinates: [-68.2221, -54.8026] },
          properties: {
            name: "Playa Larga",
            place: "paragliding takeoff",
            takeoff_altitude: "0",
            landing_lat: "-54.8051",
            takeoff_parking_lat: "",
            N: "0",
            S: "2",
            paragliding: "1",
            winch: "0",
            comments: "",
            landing: { landing_name: "Beach", landing_lat: "-54.8051", landing_lng: "" },
          },
        },
      ],
    },
    null,
    2,
  );

  assert.deepEqual(JSON.parse(compactTileJson(published)), {
    features: [
      {
        id: "11216",
        geometry: { coordinates: [-68.2221, -54.8026] },
        properties: {
          name: "Playa Larga",
          takeoff_altitude: "0",
          S: "2",
          paragliding: "1",
          landing: { landing_name: "Beach", landing_lat: "-54.8051" },
        },
      },
    ],
  });
});

test("the name index of the compact tiles equals the one of the published tiles", async () => {
  const fixture = JSON.parse(await readFile(FIXTURE_PATH, "utf8"));
  const built = buildSnapshot(fixture);
  const compact = withNameIndex({
    manifest: built.manifest,
    tiles: built.tiles.map((tile) => ({ path: tile.path, json: compactTileJson(tile.json) })),
  });

  assert.equal(compact.nameIndex.text, built.nameIndex.text);
  assert.deepEqual(compact.manifest.nameIndex, built.manifest.nameIndex);
});

test("verifySnapshot with compactTiles accepts the Android copy and refuses a tile edited by hand", async () => {
  const fixture = JSON.parse(await readFile(FIXTURE_PATH, "utf8"));
  const built = buildSnapshot(fixture);
  const dir = path.join(await mkdtemp(path.join(os.tmpdir(), "android-snapshot-")), "launch-sites");
  await writeSnapshot(dir, withNameIndex({
    manifest: built.manifest,
    tiles: built.tiles.map((tile) => ({ path: tile.path, json: compactTileJson(tile.json) })),
  }));

  assert.equal((await verifySnapshot(dir, { compactTiles: true })).ok, true);
  assert.equal((await verifySnapshot(dir)).ok, false, "the manifest names the published tiles");

  const tilePath = path.join(dir, ...built.tiles[0].path.split("/"));
  const tile = JSON.parse(await readFile(tilePath, "utf8"));
  tile.features[0].properties.name += " (edited)";
  await writeFile(tilePath, JSON.stringify(tile), "utf8");
  const edited = await verifySnapshot(dir, { compactTiles: true });

  assert.equal(edited.ok, false);
  assert.ok(edited.errors.includes("Name index differs from the index built from the tiles"), edited.errors.join("\n"));
});
