#!/usr/bin/env node

// Renders the launcher icon from scripts/store/launcher-icon.svg:
//
// - drawable/ic_launcher_foreground.xml (release and debug colours) and
//   drawable/ic_launcher_monochrome.xml: the layers of the adaptive icon;
// - mipmap-*/ic_launcher.webp (square) and ic_launcher_round.webp (circle):
//   the bitmaps for Android 7.1, which has no adaptive icons;
// - the 512x512 icon.png for Google Play and F-Droid.
//
// Run scripts/web/render-icons.mjs as well to update the web icons.
//
// Requirements: ImageMagick 7 (`magick`).
// Usage: node scripts/store/render-launcher-icon.mjs

import { mkdirSync, writeFileSync } from "node:fs";
import { dirname, join } from "node:path";
import {
  DEBUG_COLORS, describe, launcherIconArgs, magick, renderStoreIcons, repositoryRoot, vectorDrawable,
} from "./launcher-icon.mjs";

const LEGACY_SIZES = { mdpi: 48, hdpi: 72, xhdpi: 96, xxhdpi: 144, xxxhdpi: 192 };
const WEBP = ["-strip", "-quality", "92", "-define", "webp:method=6"];

function writeDrawable(path, xml) {
  mkdirSync(dirname(path), { recursive: true });
  writeFileSync(path, xml);
  console.log(`wrote ${path}`);
}

function renderLegacyIcons(resources, colors) {
  for (const [density, size] of Object.entries(LEGACY_SIZES)) {
    const icon = launcherIconArgs(size, colors);
    const square = join(resources, `mipmap-${density}/ic_launcher.webp`);
    magick([...icon, "-alpha", "off", ...WEBP, square]);
    console.log(`wrote ${square} (${describe(square)})`);

    const large = size * 8;
    const center = (large - 1) / 2;
    const mask = [
      "(", "-size", `${large}x${large}`, "xc:black", "-fill", "white",
      "-draw", `circle ${center},${center} ${center},-0.5`, "-filter", "Box", "-resize", `${size}x${size}`, ")",
    ];
    const round = join(resources, `mipmap-${density}/ic_launcher_round.webp`);
    magick([...icon, ...mask, "-alpha", "off", "-compose", "CopyOpacity", "-composite", ...WEBP, round]);
    console.log(`wrote ${round} (${describe(round)})`);
  }
}

const main = join(repositoryRoot, "app/src/main/res");
const debug = join(repositoryRoot, "app/src/debug/res");
writeDrawable(join(main, "drawable/ic_launcher_foreground.xml"), vectorDrawable("colour"));
writeDrawable(join(main, "drawable/ic_launcher_monochrome.xml"), vectorDrawable("monochrome"));
writeDrawable(join(debug, "drawable/ic_launcher_foreground.xml"), vectorDrawable("colour", DEBUG_COLORS));
renderLegacyIcons(main);
renderLegacyIcons(debug, DEBUG_COLORS);
for (const path of renderStoreIcons()) console.log(`wrote ${path} (${describe(path)})`);
