#!/usr/bin/env node

// Captures the web version for the README in both themes: the published site at 1200x750 with the forecast of the
// Brauneck beside the map. The recorded days of the "Simulated" data source stand in for Open-Meteo, and the page
// clock is the one of capture-screenshots.mjs. Writes build/store/raw/web-<theme>.png for render-graphics.mjs.
// Needs network access for the site and the map tiles.
//
// Usage: node scripts/store/capture-web.mjs [address of the web app]

import { mkdirSync, readFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

import { chromium } from "playwright";

const repositoryRoot = resolve(dirname(fileURLToPath(import.meta.url)), "../..");
const simulatedDirectory = join(repositoryRoot, "app/src/main/assets/simulated");
const rawDirectory = join(repositoryRoot, "build/store/raw");
const address = process.argv[2] ?? "https://cloudbasepredictor.github.io/CloudbasePredictor/";
const NOW = "2026-04-18T10:30:00+02:00";
const MODEL_RUN = Date.parse("2026-04-18T06:00:00Z") / 1000;
const SETTLE_MS = 18_000;

// The files start on 2026-07-01; the first day becomes the day of the page clock.
const recorded = (name) => JSON.parse(readFileSync(join(simulatedDirectory, name), "utf8")
  .replace(/2026-07-0([1-6])/g, (_, day) => `2026-04-${17 + Number(day)}`));
const { meta: _source, ...forecast } = recorded("brauneck_showcase.json");
const foehnPoints = recorded("showcase_foehn_points.json").points;

// One answer per point asked for. A point or a value without a recording has only empty values.
function foehnAnswer(query) {
  const [latitudes, longitudes] = ["latitude", "longitude"].map((name) => query.get(name).split(",").map(Number));
  return latitudes.map((latitude, index) => {
    const longitude = longitudes[index];
    const point = foehnPoints.find((candidate) =>
      Math.abs(candidate.latitude - latitude) < 0.02 && Math.abs(candidate.longitude - longitude) < 0.02);
    const { hourly, ...place } = (point ?? foehnPoints[0]).forecast;
    const values = query.get("hourly").split(",").map((name) =>
      [name, point?.forecast.hourly[name] ?? hourly.time.map(() => null)]);
    return { ...place, latitude, longitude, hourly: { time: hourly.time, ...Object.fromEntries(values) } };
  });
}

function answer(url) {
  if (url.pathname.endsWith("/meta.json")) {
    return {
      last_run_initialisation_time: MODEL_RUN,
      last_run_modification_time: MODEL_RUN + 7200,
      last_run_availability_time: MODEL_RUN + 7200,
      temporal_resolution_seconds: 3600,
      update_interval_seconds: 21600,
    };
  }
  return url.searchParams.get("latitude").includes(",") ? foehnAnswer(url.searchParams) : forecast;
}

mkdirSync(rawDirectory, { recursive: true });
const browser = await chromium.launch();
try {
  await Promise.all(["light", "dark"].map(async (theme) => {
    const context = await browser.newContext({
      viewport: { width: 1200, height: 750 },
      colorScheme: theme,
      locale: "en-GB",
      timezoneId: "Europe/Berlin",
      serviceWorkers: "block",
    });
    await context.route(/open-meteo\.com/, (route) => route.fulfill({
      json: answer(new URL(route.request().url())),
      headers: { "access-control-allow-origin": "*" },
    }));
    const page = await context.newPage();
    await page.clock.install({ time: new Date(NOW) });
    await page.goto(`${address}#/forecast?lat=47.6634&lon=11.5233&name=Brauneck`);
    // The charts are drawn on a canvas and the map loads its tiles: nothing in the page says that both are done.
    await page.waitForTimeout(SETTLE_MS);
    const path = join(rawDirectory, `web-${theme}.png`);
    await page.screenshot({ path });
    console.log(`wrote ${path}`);
  }));
} finally {
  await browser.close();
}
