// Composes the Android adaptive launcher icon into a square bitmap with
// ImageMagick: the background colour from
// app/src/main/res/drawable/ic_launcher_background.xml and the xxxhdpi
// foreground bitmap, both scaled over the full 108dp canvas.
//
// Used by scripts/store/render-graphics.mjs (Google Play icon) and
// scripts/web/render-icons.mjs (web favicon and install icons).

import { execFileSync } from "node:child_process";
import { readFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const repositoryRoot = resolve(dirname(fileURLToPath(import.meta.url)), "../..");
const resources = join(repositoryRoot, "app/src/main/res");

export function magick(args) {
  return execFileSync("magick", args, { encoding: "utf8" });
}

function launcherBackgroundColor() {
  const xml = readFileSync(join(resources, "drawable/ic_launcher_background.xml"), "utf8");
  const argb = xml.match(/android:color="#([0-9A-Fa-f]{8}|[0-9A-Fa-f]{6})"/)?.[1];
  if (!argb) throw new Error("Cannot read the launcher background colour");
  return `#${argb.length === 8 ? argb.slice(2) : argb}`;
}

// Returns ImageMagick arguments that leave the composed size x size icon as
// the current image; append the output options and path.
export function launcherIconArgs(size) {
  const foreground = join(resources, "mipmap-xxxhdpi/ic_launcher_foreground.webp");
  // The adaptive icon is a 108dp square: the background shape fills it and the
  // foreground bitmap is drawn with gravity=fill, so both scale to the canvas.
  return [
    "-size", `${size}x${size}`, `xc:${launcherBackgroundColor()}`,
    "(", foreground, "-filter", "Lanczos", "-resize", `${size}x${size}!`, ")",
    "-compose", "over", "-composite",
  ];
}

export function describe(path) {
  return magick(["identify", "-format", "%wx%h %[channels] ", path]).trim();
}
