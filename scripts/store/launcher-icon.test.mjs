import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { test } from "node:test";
import { DEBUG_COLORS, repositoryRoot, vectorDrawable } from "./launcher-icon.mjs";

const drawables = [
  ["main", "ic_launcher_foreground", vectorDrawable("colour")],
  ["main", "ic_launcher_monochrome", vectorDrawable("monochrome")],
  ["debug", "ic_launcher_foreground", vectorDrawable("colour", DEBUG_COLORS)],
];

for (const [sourceSet, name, expected] of drawables) {
  test(`${sourceSet} ${name} matches launcher-icon.svg`, () => {
    const path = join(repositoryRoot, `app/src/${sourceSet}/res/drawable/${name}.xml`);
    assert.equal(readFileSync(path, "utf8"), expected, "run node scripts/store/render-launcher-icon.mjs");
  });
}
