#!/usr/bin/env node

// Renders the Google Play hi-res icon and feature graphic.
//
// - docs/store/images/icon.png: 512x512 32-bit PNG (RGBA, fully opaque), from
//   the adaptive launcher icon layers (white background shape + xxxhdpi
//   foreground), composed with ImageMagick.
// - docs/store/images/featureGraphic.png: 1024x500, an HTML template with the
//   brand colours, the icon and crops of the phone screenshots, rendered with
//   Playwright Chromium.
//
// The feature graphic is a 24-bit PNG without an alpha channel.
// Run scripts/store/capture-screenshots.mjs first: the feature graphic uses
// its screenshots, and the Roboto font it pulls from the device when present.
//
// Usage: node scripts/store/render-graphics.mjs

import { execFileSync } from "node:child_process";
import { existsSync, mkdirSync, readFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { chromium } from "playwright";

const repositoryRoot = resolve(dirname(fileURLToPath(import.meta.url)), "../..");
const resources = join(repositoryRoot, "app/src/main/res");
const imagesDirectory = join(repositoryRoot, "docs/store/images");
const screenshotsDirectory = join(imagesDirectory, "phoneScreenshots");
const workDirectory = join(repositoryRoot, "build/store");
const fontPath = join(workDirectory, "fonts/Roboto-Regular.ttf");

const ICON_SIZE = 512;
const FEATURE = { width: 1024, height: 500 };

// Brand colours from app/src/main/java/com/cloudbasepredictor/ui/theme/Color.kt.
const COLORS = {
  skyBlue: "#57A6F6",
  deepBlue: "#0F4C81",
  sunAmber: "#F2B14C",
  nightBlue: "#0A2236",
  iceBlue: "#9FC9F3",
  white: "#FBFDFF",
};

function magick(args) {
  return execFileSync("magick", args, { encoding: "utf8" });
}

function launcherBackgroundColor() {
  const xml = readFileSync(join(resources, "drawable/ic_launcher_background.xml"), "utf8");
  const argb = xml.match(/android:color="#([0-9A-Fa-f]{8}|[0-9A-Fa-f]{6})"/)?.[1];
  if (!argb) throw new Error("Cannot read the launcher background colour");
  return `#${argb.length === 8 ? argb.slice(2) : argb}`;
}

function renderIcon(outputPath) {
  const foreground = join(resources, "mipmap-xxxhdpi/ic_launcher_foreground.webp");
  // The adaptive icon is a 108dp square: the background shape fills it and the
  // foreground bitmap is drawn with gravity=fill, so both scale to 512px.
  magick([
    "-size", `${ICON_SIZE}x${ICON_SIZE}`, `xc:${launcherBackgroundColor()}`,
    "(", foreground, "-filter", "Lanczos", "-resize", `${ICON_SIZE}x${ICON_SIZE}!`, ")",
    "-compose", "over", "-composite",
    // Play asks for a 32-bit PNG: keep an (opaque) alpha channel.
    "-alpha", "set", "-strip", `PNG32:${outputPath}`,
  ]);
}

function dataUri(path, mime) {
  return `data:${mime};base64,${readFileSync(path).toString("base64")}`;
}

function screenshot(name) {
  const path = join(screenshotsDirectory, `${name}.png`);
  if (!existsSync(path)) {
    throw new Error(`Missing ${path}: run scripts/store/capture-screenshots.mjs first`);
  }
  return dataUri(path, "image/png");
}

function featureGraphicHtml({ icon, front, back, fontUri }) {
  const fontFace = fontUri
    ? `@font-face { font-family: "Roboto"; src: url("${fontUri}"); font-weight: 100 900; }`
    : "";
  return `<!DOCTYPE html>
<html><head><meta charset="utf-8"><style>
${fontFace}
html, body { margin: 0; width: ${FEATURE.width}px; height: ${FEATURE.height}px; overflow: hidden; }
body {
  position: relative;
  font-family: "Roboto", "Nimbus Sans", "DejaVu Sans", sans-serif;
  color: ${COLORS.white};
  background:
    radial-gradient(circle at 78% 18%, rgba(87, 166, 246, 0.35), transparent 45%),
    linear-gradient(160deg, ${COLORS.deepBlue} 0%, ${COLORS.nightBlue} 100%);
}
.thermals { position: absolute; left: 0; bottom: 0; opacity: 0.55; }
.brand { position: absolute; left: 56px; top: 104px; width: 470px; }
.icon {
  width: 112px; height: 112px; border-radius: 26px; display: block;
  box-shadow: 0 10px 28px rgba(0, 0, 0, 0.35);
}
h1 { margin: 30px 0 0; font-size: 50px; font-weight: 700; letter-spacing: -0.5px; line-height: 1.05; }
.tagline { margin: 16px 0 0; font-size: 24px; font-weight: 400; color: ${COLORS.iceBlue}; line-height: 1.3; }
.tagline b { color: ${COLORS.sunAmber}; font-weight: 500; }
.phone {
  position: absolute; width: 300px; border-radius: 30px; overflow: hidden;
  border: 7px solid #061624; background: #061624;
  box-shadow: 0 24px 50px rgba(0, 0, 0, 0.45);
}
.phone img { display: block; width: 100%; }
.phone.back { left: 556px; top: 96px; transform: rotate(-7deg); opacity: 0.92; }
.phone.front { left: 718px; top: 48px; transform: rotate(5deg); }
</style></head>
<body>
<svg class="thermals" width="560" height="200" viewBox="0 0 560 200" fill="none"
     stroke="${COLORS.sunAmber}" stroke-width="5" stroke-linecap="round">
  <path d="M-20 170 q40 -40 80 0 t80 0 t80 0 t80 0 t80 0 t80 0 t80 0" opacity="0.5"/>
  <path d="M20 196 q30 -30 60 0 t60 0 t60 0 t60 0 t60 0 t60 0 t60 0 t60 0" opacity="0.3"/>
</svg>
<div class="phone back"><img src="${back}" alt=""></div>
<div class="phone front"><img src="${front}" alt=""></div>
<div class="brand">
  <img class="icon" src="${icon}" alt="">
  <h1>Cloudbase Predictor</h1>
  <p class="tagline"><b>Thermals, cloud base, wind and soundings</b><br>for paragliding and soaring pilots</p>
</div>
</body></html>`;
}

async function renderFeatureGraphic(iconPath, outputPath) {
  mkdirSync(workDirectory, { recursive: true });
  const html = featureGraphicHtml({
    icon: dataUri(iconPath, "image/png"),
    front: screenshot("03-thermic-forecast"),
    back: screenshot("01-map-launch-sites"),
    fontUri: existsSync(fontPath) ? dataUri(fontPath, "font/ttf") : null,
  });
  const browser = await chromium.launch({ headless: true });
  try {
    const page = await browser.newPage({ viewport: FEATURE, deviceScaleFactor: 1 });
    await page.setContent(html, { waitUntil: "load" });
    await page.evaluate(() => document.fonts.ready);
    const rawPath = join(workDirectory, "featureGraphic-raw.png");
    await page.screenshot({ path: rawPath, omitBackground: false });
    magick([rawPath, "-background", COLORS.nightBlue, "-alpha", "remove", "-alpha", "off", "-strip", `PNG24:${outputPath}`]);
  } finally {
    await browser.close();
  }
}

function describe(path) {
  return magick(["identify", "-format", "%wx%h %[channels]", path]).trim();
}

async function main() {
  mkdirSync(imagesDirectory, { recursive: true });
  const iconPath = join(imagesDirectory, "icon.png");
  renderIcon(iconPath);
  console.log(`wrote ${iconPath} (${describe(iconPath)})`);
  const featurePath = join(imagesDirectory, "featureGraphic.png");
  await renderFeatureGraphic(iconPath, featurePath);
  console.log(`wrote ${featurePath} (${describe(featurePath)})`);
}

await main();
