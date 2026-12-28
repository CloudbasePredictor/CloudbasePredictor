#!/usr/bin/env node

// Renders the pictures of the store listings and the README from the captures in build/store/raw/
// (capture-pictures.sh, capture-web.mjs):
//
// - docs/store/images/phoneScreenshots/*.png: the picture set, 1080x1920, a caption and the app in a
//   phone frame, for Google Play and the README; the same files for F-Droid in fastlane/.
// - docs/store/images/featureGraphic.png: 1024x500, the brand colours, the icon and two captures.
// - docs/store/images/icon.png and the same icon for F-Droid: 512x512 32-bit PNG (RGBA, fully opaque),
//   from the launcher icon source scripts/store/launcher-icon.svg, drawn with ImageMagick.
// - docs/screenshots/web-*.png: the web version in a browser window, when its captures exist.
//
// The pictures are 24-bit PNGs without an alpha channel, rendered with Playwright Chromium.
//
// Usage: node scripts/store/render-graphics.mjs

import { copyFileSync, existsSync, mkdirSync, readFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { chromium } from "playwright";
import { describe, magick, renderStoreIcons } from "./launcher-icon.mjs";

const repositoryRoot = resolve(dirname(fileURLToPath(import.meta.url)), "../..");
const imagesDirectory = join(repositoryRoot, "docs/store/images");
const screenshotsDirectory = join(imagesDirectory, "phoneScreenshots");
const workDirectory = join(repositoryRoot, "build/store");
const fontPath = join(workDirectory, "fonts/Roboto-Regular.ttf");

const webDirectory = join(repositoryRoot, "docs/screenshots");
const fdroidDirectory = join(repositoryRoot, "fastlane/metadata/android/en-US/images/phoneScreenshots");

// File name: [capture, caption]
const PICTURES = {
  "01-map": ["map-light", "Find launch sites and places"],
  "02-favourites": ["favourites-light", "Compare your sites by day"],
  "03-thermic": ["thermic-light", "When and how high you climb"],
  "04-wind-foehn": ["foehn-wind-light", "See south foehn coming"],
  "05-foehn-sheet": ["foehn-sheet-light", "How likely is foehn?"],
  "06-sounding": ["stuve-light", "Every layer of the air"],
  "07-clouds": ["cloud-light", "Clouds, sun and rain"],
  "08-dark": ["wind-dark", "Dark theme"],
};
const PICTURE = { width: 1080, height: 1920 };
const WEB_ADDRESS = "cloudbasepredictor.github.io";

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

function dataUri(path, mime) {
  return `data:${mime};base64,${readFileSync(path).toString("base64")}`;
}

function screenshot(name) {
  const path = join(workDirectory, `raw/${name}.png`);
  if (!existsSync(path)) {
    throw new Error(`Missing ${path}: run scripts/store/capture-pictures.sh first`);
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
  position: absolute; width: 232px; border-radius: 26px; overflow: hidden;
  border: 7px solid #061624; background: #061624;
  box-shadow: 0 24px 50px rgba(0, 0, 0, 0.45);
}
.phone img { display: block; width: 100%; }
.phone.back { left: 548px; top: 72px; transform: rotate(-7deg); opacity: 0.92; }
.phone.front { left: 752px; top: 24px; transform: rotate(5deg); }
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
    back: screenshot("map-light"),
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

function pictureHtml(image, caption) {
  return `<!DOCTYPE html>
<html><head><meta charset="utf-8"><style>
@font-face { font-family: "Roboto"; src: url("${existsSync(fontPath) ? dataUri(fontPath, "font/ttf") : ""}"); font-weight: 100 900; }
body {
  margin: 0; height: ${PICTURE.height}px; overflow: hidden; text-align: center;
  font-family: "Roboto", "DejaVu Sans", sans-serif; color: ${COLORS.white};
  background:
    radial-gradient(circle at 80% 8%, rgba(87, 166, 246, 0.45), transparent 50%),
    linear-gradient(165deg, ${COLORS.deepBlue} 0%, ${COLORS.nightBlue} 100%);
}
h1 { margin: 0; padding: 62px 0 0; font-size: 72px; line-height: 84px; font-weight: 600; white-space: nowrap; }
img {
  display: block; width: 738px; height: 1640px; margin: 40px auto 0; border: 22px solid #0b0c18; border-radius: 76px;
  box-shadow: 0 30px 80px rgba(0, 0, 0, 0.5);
}
</style></head><body><h1>${caption}</h1><img src="${image}" alt=""></body></html>`;
}

async function renderPictures() {
  mkdirSync(screenshotsDirectory, { recursive: true });
  mkdirSync(fdroidDirectory, { recursive: true });
  const browser = await chromium.launch({ headless: true });
  try {
    const page = await browser.newPage({ viewport: PICTURE, deviceScaleFactor: 1 });
    for (const [fileName, [name, caption]] of Object.entries(PICTURES)) {
      await page.setContent(pictureHtml(screenshot(name), caption), { waitUntil: "load" });
      await page.evaluate(() => document.fonts.ready);
      const rawPath = join(workDirectory, `picture-${fileName}.png`);
      await page.screenshot({ path: rawPath });
      const outputPath = join(screenshotsDirectory, `${fileName}.png`);
      // The best lossless compression keeps the map picture below the repository's 1.5 MiB file limit.
      const compression = ["-define", "png:compression-level=9", "-define", "png:compression-filter=2"];
      magick([rawPath, "-alpha", "off", "-strip", ...compression, `PNG24:${outputPath}`]);
      copyFileSync(outputPath, join(fdroidDirectory, `${fileName}.png`));
      console.log(`wrote ${outputPath} (${describe(outputPath)})`);
    }
  } finally {
    await browser.close();
  }
}

function webHtml(figures) {
  return `<!DOCTYPE html>
<html><head><meta charset="utf-8"><style>
@font-face { font-family: "Roboto"; src: url("${existsSync(fontPath) ? dataUri(fontPath, "font/ttf") : ""}"); }
body { margin: 0; font: 12.5px/20px "Roboto", "DejaVu Sans", sans-serif; text-align: center; color: #a3a8d0; }
figure { margin: 0 0 20px; background: #0b0c18; overflow: hidden; }
img { display: block; width: 100%; }
.window { width: 600px; border-radius: 14px; }
.window figcaption { padding: 7px; }
.bar { display: flex; align-items: center; gap: 6px; padding: 8px 12px; }
.bar i { width: 9px; height: 9px; border-radius: 50%; background: #5d6080; }
.bar span { margin-left: 10px; padding: 1px 14px; border-radius: 99px; background: #232750; }
</style></head><body>${figures.join("\n")}</body></html>`;
}

async function renderWebPictures() {
  mkdirSync(webDirectory, { recursive: true });
  const figures = [];
  for (const theme of ["light", "dark"]) {
    const webPath = join(workDirectory, `raw/web-${theme}.png`);
    if (!existsSync(webPath)) continue;
    figures.push(`<figure class="window" id="web-${theme}"><div class="bar"><i></i><i></i><i></i><span>${WEB_ADDRESS}</span></div>` +
      `<img src="${dataUri(webPath, "image/png")}" alt=""><figcaption>Web version</figcaption></figure>`);
  }
  if (!figures.length) return;
  const browser = await chromium.launch({ headless: true });
  try {
    const page = await browser.newPage({ viewport: { width: 640, height: 800 }, deviceScaleFactor: 2 });
    await page.setContent(webHtml(figures), { waitUntil: "load" });
    await page.evaluate(() => document.fonts.ready);
    for (const figure of await page.locator("figure").all()) {
      const name = await figure.getAttribute("id");
      const rawPath = join(workDirectory, `framed-${name}.png`);
      await figure.screenshot({ path: rawPath, omitBackground: true });
      const outputPath = join(webDirectory, `${name}.png`);
      magick([rawPath, "-strip", "-dither", "None", "-colors", "256", `PNG8:${outputPath}`]);
      console.log(`wrote ${outputPath} (${describe(outputPath)})`);
    }
  } finally {
    await browser.close();
  }
}

async function main() {
  mkdirSync(imagesDirectory, { recursive: true });
  for (const path of renderStoreIcons()) console.log(`wrote ${path} (${describe(path)})`);
  const featurePath = join(imagesDirectory, "featureGraphic.png");
  await renderFeatureGraphic(join(imagesDirectory, "icon.png"), featurePath);
  console.log(`wrote ${featurePath} (${describe(featurePath)})`);
  await renderPictures();
  await renderWebPictures();
}

await main();
