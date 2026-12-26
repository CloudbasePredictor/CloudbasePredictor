// Reads the launcher icon source, scripts/store/launcher-icon.svg, and turns it
// into Android vector drawables and, with ImageMagick, into bitmaps: the
// background colour from app/src/main/res/drawable/ic_launcher_background.xml
// with the drawing over the full 108dp canvas of the adaptive icon.
//
// Used by scripts/store/render-launcher-icon.mjs (app and store icons),
// scripts/store/render-graphics.mjs (store icon) and
// scripts/web/render-icons.mjs (web favicon and install icons).

import { execFileSync } from "node:child_process";
import { readFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

export const repositoryRoot = resolve(dirname(fileURLToPath(import.meta.url)), "../..");
const source = readFileSync(join(repositoryRoot, "scripts/store/launcher-icon.svg"), "utf8");

const VIEWPORT = 432;
const CANVAS_DP = 108;
// Bitmaps are drawn this many times larger and averaged down, for smooth edges.
const OVERSAMPLING = 8;

const STORE_ICONS = [
  "docs/store/images/icon.png",
  "fastlane/metadata/android/en-US/images/icon.png",
];
const STORE_ICON_SIZE = 512;

// The debug build has the same drawing in green.
export const DEBUG_COLORS = {
  "#E9EEF6": "#E9F7F0",
  "#9FB3CA": "#9ACEB5",
  "#2D7BEE": "#1AFF9A",
  "#1E50A0": "#13AD69",
  "#80B0FF": "#72FFC6",
  "#4D5464": "#4B6559",
  "#121727": "#102920",
};

export function magick(args) {
  return execFileSync("magick", args, { encoding: "utf8" });
}

function attributes(tag) {
  return Object.fromEntries([...tag.matchAll(/([\w-]+)="([^"]*)"/g)].map(([, name, value]) => [name, value]));
}

function readPaths(groupId, colors = {}) {
  const [, groupTag, body] = source.match(new RegExp(`<g (id="${groupId}"[^>]*)>(.*?)</g>`, "s"));
  const recolor = (color) => {
    if (color && Object.keys(colors).length > 0 && !colors[color]) throw new Error(`No replacement for ${color}`);
    return colors[color] ?? color;
  };
  const paths = [...body.matchAll(/<path ([^>]*)\/>/g)].map(([, tag]) => {
    const { id, d, fill, stroke, "stroke-width": strokeWidth } = attributes(tag);
    return { id, d, fill: recolor(fill), stroke: recolor(stroke), strokeWidth };
  });
  return { transform: attributes(groupTag).transform, paths };
}

// Returns a vector drawable with the paths of one group of the source.
export function vectorDrawable(groupId, colors) {
  const { transform, paths } = readPaths(groupId, colors);
  const indent = transform ? "        " : "    ";
  const lines = [
    "<!-- Generated from scripts/store/launcher-icon.svg by scripts/store/render-launcher-icon.mjs. -->",
    '<vector xmlns:android="http://schemas.android.com/apk/res/android"',
    `    android:width="${CANVAS_DP}dp"`,
    `    android:height="${CANVAS_DP}dp"`,
    `    android:viewportWidth="${VIEWPORT}"`,
    `    android:viewportHeight="${VIEWPORT}">`,
  ];
  if (transform) {
    const [, x, y, scale] = transform.match(/^translate\(([\d.]+) ([\d.]+)\) scale\(([\d.]+)\)$/);
    lines.push(
      "    <group",
      `        android:scaleX="${scale}"`,
      `        android:scaleY="${scale}"`,
      `        android:translateX="${x}"`,
      `        android:translateY="${y}">`,
    );
  }
  for (const { id, d, fill, stroke, strokeWidth } of paths) {
    const values = { name: id, pathData: d };
    if (fill) values.fillColor = fill;
    if (stroke) {
      Object.assign(values, { strokeColor: stroke, strokeWidth, strokeLineCap: "round", strokeLineJoin: "round" });
    }
    const written = Object.entries(values).map(([name, value]) => `${indent}    android:${name}="${value}"`);
    lines.push(`${indent}<path`, `${written.join("\n")} />`);
  }
  if (transform) lines.push("    </group>");
  lines.push("</vector>", "");
  return lines.join("\n");
}

function launcherBackgroundColor() {
  const xml = readFileSync(join(repositoryRoot, "app/src/main/res/drawable/ic_launcher_background.xml"), "utf8");
  const argb = xml.match(/android:color="#([0-9A-Fa-f]{8}|[0-9A-Fa-f]{6})"/)?.[1];
  if (!argb) throw new Error("Cannot read the launcher background colour");
  return `#${argb.length === 8 ? argb.slice(2) : argb}`;
}

// Returns ImageMagick arguments that leave the composed size x size icon as
// the current image; append the output options and path.
export function launcherIconArgs(size, colors) {
  const canvas = size * OVERSAMPLING;
  // Drawn as ImageMagick path primitives: its built-in SVG reader loses the strokes.
  const drawing = [
    `scale ${canvas / VIEWPORT},${canvas / VIEWPORT}`, "stroke-linecap round", "stroke-linejoin round",
    ...readPaths("colour", colors).paths.flatMap(({ d, fill, stroke, strokeWidth }) => [
      `fill '${fill ?? "none"}'`, `stroke '${stroke ?? "none"}'`, `stroke-width ${strokeWidth ?? 0}`, `path '${d}'`,
    ]),
  ];
  return [
    "-size", `${canvas}x${canvas}`, `xc:${launcherBackgroundColor()}`,
    "-draw", drawing.join("\n"), "-filter", "Box", "-resize", `${size}x${size}`, "-depth", "8",
  ];
}

// Writes the Google Play and F-Droid icon; returns the written paths.
export function renderStoreIcons() {
  return STORE_ICONS.map((name) => {
    const path = join(repositoryRoot, name);
    // Play asks for a 32-bit PNG: keep an (opaque) alpha channel.
    magick([...launcherIconArgs(STORE_ICON_SIZE), "-alpha", "set", "-strip", `PNG32:${path}`]);
    return path;
  });
}

export function describe(path) {
  return magick(["identify", "-format", "%wx%h %[channels] ", path]).trim();
}
