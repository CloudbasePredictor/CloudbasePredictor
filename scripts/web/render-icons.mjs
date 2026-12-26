#!/usr/bin/env node

// Renders the web app's favicon and install icons from the launcher icon source
// scripts/store/launcher-icon.svg, the same way as the Google Play icon
// (scripts/store/launcher-icon.mjs), into webApp/src/wasmJsMain/resources:
//
// - favicon.ico: 16 and 32 px frames, linked from index.html;
// - apple-touch-icon.png: 180x180, linked from index.html;
// - icon-192.png and icon-512.png: the web app manifest icons.
//
// All PNGs are opaque 24-bit images without metadata.
//
// Requirements: ImageMagick 7 (`magick`).
// Usage: node scripts/web/render-icons.mjs

import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { describe, launcherIconArgs, magick } from "../store/launcher-icon.mjs";

const repositoryRoot = resolve(dirname(fileURLToPath(import.meta.url)), "../..");
const outputDirectory = join(repositoryRoot, "webApp/src/wasmJsMain/resources");

const PNG_ICONS = [
  { name: "apple-touch-icon.png", size: 180 },
  { name: "icon-192.png", size: 192 },
  { name: "icon-512.png", size: 512 },
];
const FAVICON_SIZES = [32, 16];

function renderPng(outputPath, size) {
  magick([...launcherIconArgs(size), "-alpha", "off", "-strip", `PNG24:${outputPath}`]);
}

function renderFavicon(outputPath) {
  magick([
    ...launcherIconArgs(Math.max(...FAVICON_SIZES)),
    "-alpha", "off", "-strip",
    "-define", `icon:auto-resize=${FAVICON_SIZES.join(",")}`,
    `ICO:${outputPath}`,
  ]);
}

for (const { name, size } of PNG_ICONS) {
  const path = join(outputDirectory, name);
  renderPng(path, size);
  console.log(`wrote ${path} (${describe(path)})`);
}
const faviconPath = join(outputDirectory, "favicon.ico");
renderFavicon(faviconPath);
console.log(`wrote ${faviconPath} (${describe(faviconPath)})`);
