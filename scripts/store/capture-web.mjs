#!/usr/bin/env node

// Captures the web version for the README and the landing page in both themes: the published site in a window of
// 1200x750 with the thermic forecast of Saint-André on 17 June 2025 beside the map. The recorded day of the picture
// set (recorded-days/) stands in for Open-Meteo, and the page clock is set to it.
// Writes build/store/raw/web-<theme>.png (1800x1125) for render-graphics.mjs.
// Needs network access for the site and the map tiles.
//
// Usage: node scripts/store/capture-web.mjs [address of the web app]

import { mkdirSync, readFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { gunzipSync } from "node:zlib";

import { chromium } from "playwright";
import { recordedAnswer } from "../ci/open-meteo-stand-in.mjs";

const repositoryRoot = resolve(dirname(fileURLToPath(import.meta.url)), "../..");
const recordingPath = join(repositoryRoot, "scripts/store/recorded-days/saint-andre-2025-06-17.json.gz");
const rawDirectory = join(repositoryRoot, "build/store/raw");
const address = process.argv[2] ?? "https://cloudbasepredictor.github.io/CloudbasePredictor/";
const NOW = "2025-06-17T10:30:00+02:00";
const SETTLE_MS = 18_000;
// The day tabs show as many days as the answer has.
const DAYS = "5";
// The minus button of the map: one step shows more launch sites around the place.
const ZOOM_OUT = { x: 1166, y: 612 };

const recordings = [JSON.parse(gunzipSync(readFileSync(recordingPath)))];

// What was not recorded, such as the time of the model run, is not found, as in the captures of the phone.
function answer(url) {
  url.searchParams.set("forecast_days", DAYS);
  const json = url.pathname === "/v1/forecast" ? recordedAnswer(recordings, url.searchParams) : null;
  return { status: json ? 200 : 404, json, headers: { "access-control-allow-origin": "*" } };
}

mkdirSync(rawDirectory, { recursive: true });
const browser = await chromium.launch();
try {
  await Promise.all(["light", "dark"].map(async (theme) => {
    const context = await browser.newContext({
      viewport: { width: 1200, height: 750 },
      deviceScaleFactor: 1.5,
      colorScheme: theme,
      locale: "en-GB",
      timezoneId: "Europe/Berlin",
      serviceWorkers: "block",
    });
    await context.route(/open-meteo\.com/, (route) => route.fulfill(answer(new URL(route.request().url()))));
    const page = await context.newPage();
    await page.clock.install({ time: new Date(NOW) });
    await page.goto(`${address}#/forecast?lat=43.975&lon=6.52&name=${encodeURIComponent("Saint-André")}`);
    // The charts are drawn on a canvas and the map loads its tiles: nothing in the page says that both are done.
    await page.waitForTimeout(SETTLE_MS);
    await page.mouse.click(ZOOM_OUT.x, ZOOM_OUT.y);
    await page.mouse.move(0, 0);
    await page.waitForTimeout(SETTLE_MS);
    const path = join(rawDirectory, `web-${theme}.png`);
    await page.screenshot({ path });
    console.log(`wrote ${path}`);
  }));
} finally {
  await browser.close();
}
