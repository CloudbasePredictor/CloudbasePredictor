#!/usr/bin/env node

// Renders the Google Play hi-res icon and feature graphic, and the framed
// pictures of the README.
//
// - docs/store/images/icon.png: 512x512 32-bit PNG (RGBA, fully opaque), from
//   the adaptive launcher icon layers (white background shape + xxxhdpi
//   foreground), composed with ImageMagick.
// - docs/store/images/featureGraphic.png: 1024x500, an HTML template with the
//   brand colours, the icon and crops of the phone screenshots, rendered with
//   Playwright Chromium.
// - docs/store/images/phoneScreenshots/*.png: 1080x1920, a caption and the
//   screenshot in a phone frame, for Google Play.
// - docs/screenshots/*.png: the forecast views in a phone frame, and the web
//   version in a browser window when build/store/raw/web-<theme>.png exists.
//
// The feature graphic is a 24-bit PNG without an alpha channel.
// Run scripts/store/capture-screenshots.mjs first: the pictures use its
// captures in build/store/raw/, and the Roboto font it pulls from the device when present.
//
// Usage: node scripts/store/render-graphics.mjs

import { existsSync, mkdirSync, readFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { chromium } from "playwright";
import { describe, launcherIconArgs, magick } from "./launcher-icon.mjs";

const repositoryRoot = resolve(dirname(fileURLToPath(import.meta.url)), "../..");
const imagesDirectory = join(repositoryRoot, "docs/store/images");
const screenshotsDirectory = join(imagesDirectory, "phoneScreenshots");
const workDirectory = join(repositoryRoot, "build/store");
const fontPath = join(workDirectory, "fonts/Roboto-Regular.ttf");

const framedDirectory = join(repositoryRoot, "docs/screenshots");
const fdroidDirectory = join(repositoryRoot, "fastlane/metadata/android/en-US/images/phoneScreenshots");

const FRAMED_PHONES = {
  "01-thermic-light": "Thermic forecast",
  "02-wind-light": "Wind forecast",
  "03-stuve-light": "Stüve diagram",
  "04-cloud-light": "Cloud forecast",
  "05-thermic-dark": "Thermic forecast",
  "06-wind-dark": "Wind forecast",
  "07-stuve-dark": "Stüve diagram",
  "08-cloud-dark": "Cloud forecast",
};
const PLAY_SCREENSHOTS = {
  "01-map-launch-sites": ["map-launch-sites", "Launch sites on the map"],
  "02-launch-site-card": ["launch-site-card", "Launch site details"],
  "03-thermic-forecast": ["thermic-light", "Thermic forecast"],
  "04-stuve-sounding": ["stuve-light", "Stüve diagram"],
  "05-wind-forecast": ["wind-light", "Wind by altitude"],
  "06-cloud-forecast": ["cloud-light", "Clouds, sun and rain"],
  "07-favourites": ["favourites", "Favorite places"],
  "08-stuve-sounding-dark": ["stuve-dark", "Dark theme"],
};
const PLAY_SCREEN = { width: 1080, height: 1920 };
const WEB_ADDRESS = "cloudbasepredictor.github.io";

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

function renderIcon(outputPath) {
  magick([
    ...launcherIconArgs(ICON_SIZE),
    // Play asks for a 32-bit PNG: keep an (opaque) alpha channel.
    "-alpha", "set", "-strip", `PNG32:${outputPath}`,
  ]);
}

function dataUri(path, mime) {
  return `data:${mime};base64,${readFileSync(path).toString("base64")}`;
}

function screenshot(name) {
  const path = join(workDirectory, `raw/${name}.png`);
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
    front: screenshot("thermic-light"),
    back: screenshot("map-launch-sites"),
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

function playScreenshotHtml(image, caption) {
  return `<!DOCTYPE html>
<html><head><meta charset="utf-8"><style>
@font-face { font-family: "Roboto"; src: url("${existsSync(fontPath) ? dataUri(fontPath, "font/ttf") : ""}"); font-weight: 100 900; }
body {
  margin: 0; height: ${PLAY_SCREEN.height}px; overflow: hidden; text-align: center;
  font-family: "Roboto", "DejaVu Sans", sans-serif; color: ${COLORS.white};
  background:
    radial-gradient(circle at 80% 8%, rgba(87, 166, 246, 0.45), transparent 50%),
    linear-gradient(165deg, ${COLORS.deepBlue} 0%, ${COLORS.nightBlue} 100%);
}
h1 { margin: 0; padding: 62px 40px 0; font-size: 72px; line-height: 84px; font-weight: 600; }
img {
  display: block; width: 880px; height: 1564px; margin: 54px auto 0; border: 22px solid #0b0c18; border-radius: 76px;
  box-shadow: 0 30px 80px rgba(0, 0, 0, 0.5);
}
</style></head><body><h1>${caption}</h1><img src="${image}" alt=""></body></html>`;
}

async function renderPlayScreenshots() {
  mkdirSync(screenshotsDirectory, { recursive: true });
  const browser = await chromium.launch({ headless: true });
  try {
    const page = await browser.newPage({ viewport: PLAY_SCREEN, deviceScaleFactor: 1 });
    for (const [fileName, [name, caption]] of Object.entries(PLAY_SCREENSHOTS)) {
      await page.setContent(playScreenshotHtml(screenshot(name), caption), { waitUntil: "load" });
      await page.evaluate(() => document.fonts.ready);
      const rawPath = join(workDirectory, `play-${fileName}.png`);
      await page.screenshot({ path: rawPath });
      const outputPath = join(screenshotsDirectory, `${fileName}.png`);
      // The best lossless compression keeps the map picture below the repository's 1 MiB file limit.
      const compression = ["-define", "png:compression-level=9", "-define", "png:compression-filter=2"];
      magick([rawPath, "-alpha", "off", "-strip", ...compression, `PNG24:${outputPath}`]);
      console.log(`wrote ${outputPath} (${describe(outputPath)})`);
    }
  } finally {
    await browser.close();
  }
}

function framedHtml(figures) {
  return `<!DOCTYPE html>
<html><head><meta charset="utf-8"><style>
@font-face { font-family: "Roboto"; src: url("${existsSync(fontPath) ? dataUri(fontPath, "font/ttf") : ""}"); }
body { margin: 0; font: 12.5px/20px "Roboto", "DejaVu Sans", sans-serif; text-align: center; color: #a3a8d0; }
figure { margin: 0 0 20px; background: #0b0c18; overflow: hidden; }
img { display: block; width: 100%; }
.phone { box-sizing: border-box; width: 200px; padding: 6px; border-radius: 20px; }
.phone img { height: 334px; border-radius: 14px; }
.phone figcaption { padding: 7px 4px 3px; }
.window { width: 600px; border-radius: 14px; }
.window figcaption { padding: 7px; }
.bar { display: flex; align-items: center; gap: 6px; padding: 8px 12px; }
.bar i { width: 9px; height: 9px; border-radius: 50%; background: #5d6080; }
.bar span { margin-left: 10px; padding: 1px 14px; border-radius: 99px; background: #232750; }
</style></head><body>${figures.join("\n")}</body></html>`;
}

async function renderFramedScreenshots() {
  mkdirSync(framedDirectory, { recursive: true });
  const figures = Object.entries(FRAMED_PHONES).map(([name, caption]) =>
    `<figure class="phone" id="${name.slice(3)}"><img src="${dataUri(join(fdroidDirectory, `${name}.png`), "image/png")}" alt=""><figcaption>${caption}</figcaption></figure>`);
  figures.push(`<figure class="phone" id="stuve-point-dark"><img src="${screenshot("stuve-point-dark")}" alt=""><figcaption>Stüve diagram, tap for details</figcaption></figure>`);
  for (const theme of ["light", "dark"]) {
    const webPath = join(workDirectory, `raw/web-${theme}.png`);
    if (!existsSync(webPath)) continue;
    figures.push(`<figure class="window" id="web-${theme}"><div class="bar"><i></i><i></i><i></i><span>${WEB_ADDRESS}</span></div>` +
      `<img src="${dataUri(webPath, "image/png")}" alt=""><figcaption>Web version</figcaption></figure>`);
  }
  const browser = await chromium.launch({ headless: true });
  try {
    const page = await browser.newPage({ viewport: { width: 640, height: 800 }, deviceScaleFactor: 2 });
    await page.setContent(framedHtml(figures), { waitUntil: "load" });
    await page.evaluate(() => document.fonts.ready);
    for (const figure of await page.locator("figure").all()) {
      const name = await figure.getAttribute("id");
      const rawPath = join(workDirectory, `framed-${name}.png`);
      await figure.screenshot({ path: rawPath, omitBackground: true });
      const outputPath = join(framedDirectory, `${name}.png`);
      magick([rawPath, "-strip", "-dither", "None", "-colors", "256", `PNG8:${outputPath}`]);
      console.log(`wrote ${outputPath} (${describe(outputPath)})`);
    }
  } finally {
    await browser.close();
  }
}

async function main() {
  mkdirSync(imagesDirectory, { recursive: true });
  const iconPath = join(imagesDirectory, "icon.png");
  renderIcon(iconPath);
  console.log(`wrote ${iconPath} (${describe(iconPath)})`);
  const featurePath = join(imagesDirectory, "featureGraphic.png");
  await renderFeatureGraphic(iconPath, featurePath);
  console.log(`wrote ${featurePath} (${describe(featurePath)})`);
  await renderPlayScreenshots();
  await renderFramedScreenshots();
}

await main();
