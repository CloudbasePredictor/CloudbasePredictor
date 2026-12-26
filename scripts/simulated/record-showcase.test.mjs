import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import path from "node:path";
import test from "node:test";
import { fileURLToPath } from "node:url";
import {
  SHOWCASE_DAYS,
  SHOWN_FIRST_DATE,
  kotlinStringConstant,
  requestWeight,
  shownWindow,
  stitchDays,
  terrainSamplePoints,
  withOffsetOfDay,
} from "./record-showcase.mjs";

const repositoryRoot = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "../..");
const assets = path.join(repositoryRoot, "app/src/main/assets/simulated");

function day(date, value) {
  return {
    latitude: 47.66, longitude: 11.49, elevation: 1523, utc_offset_seconds: 3600, timezone: "Europe/Berlin",
    generationtime_ms: 1.2,
    hourly: {
      time: Array.from({ length: 24 }, (_, hour) => `${date}T${String(hour).padStart(2, "0")}:00`),
      temperature_2m: Array(24).fill(value),
    },
    daily: { time: [date], weather_code: [value] },
  };
}

test("Open-Meteo weighs a request by locations, tens of variables and fortnights", () => {
  assert.equal(requestWeight({ locations: 1, variables: 155, days: 1 }), 15.5);
  assert.equal(requestWeight({ locations: 5, variables: 63, days: 14 }), 31.5);
  assert.equal(requestWeight({ locations: 4, variables: 2, days: 1 }), 4);
});

test("a summer day asked in winter keeps its summer offset", () => {
  assert.equal(withOffsetOfDay(day("2025-07-01", 1), "2025-07-01").utc_offset_seconds, 7200);
  assert.equal(withOffsetOfDay(day("2025-07-01", 1), "2025-07-01").timezone_abbreviation, "GMT+2");
  assert.equal(withOffsetOfDay(day("2025-01-10", 1), "2025-01-10").utc_offset_seconds, 3600);
});

test("single days become consecutive days from the first shown date", () => {
  const stitched = stitchDays([day("2025-07-19", 1), day("2024-09-26", 2)]);

  assert.equal(stitched.generationtime_ms, undefined);
  assert.equal(stitched.hourly.time.length, 48);
  assert.equal(stitched.hourly.time[0], `${SHOWN_FIRST_DATE}T00:00`);
  assert.equal(stitched.hourly.time[47], "2026-07-02T23:00");
  assert.deepEqual(stitched.daily, { time: [SHOWN_FIRST_DATE, "2026-07-02"], weather_code: [1, 2] });
  assert.equal(stitched.hourly.temperature_2m[24], 2);
  assert.throws(() => stitchDays([day("2025-07-19", 1), { ...day("2024-09-26", 2), elevation: 900 }]));
});

test("the shown window of a longer answer starts on the first shown date", () => {
  const twoWeeks = stitchDays(Array.from({ length: 14 }, (_, index) => day("2025-07-14", index)));
  // The stitched answer starts on SHOWN_FIRST_DATE; its third day becomes the first shown one.
  const window = shownWindow(twoWeeks, "2026-07-03");

  assert.equal(window.daily.time.length, SHOWCASE_DAYS.length);
  assert.equal(window.daily.time[0], SHOWN_FIRST_DATE);
  assert.deepEqual(window.daily.weather_code, [2, 3, 4, 5, 6]);
  assert.equal(window.hourly.time.length, SHOWCASE_DAYS.length * 24);
});

test("the committed Brauneck days have every variable the app asks for", () => {
  const source = readFileSync(
    path.join(repositoryRoot, "shared/src/commonMain/kotlin/com/cloudbasepredictor/data/remote/OpenMeteoApi.kt"),
    "utf8",
  );
  const recorded = JSON.parse(readFileSync(path.join(assets, "brauneck_showcase.json"), "utf8"));

  for (const name of kotlinStringConstant(source, "HOURLY_VARIABLES").split(",")) {
    assert.equal(recorded.hourly[name]?.length, SHOWCASE_DAYS.length * 24, name);
  }
  for (const name of kotlinStringConstant(source, "DAILY_VARIABLES").split(",")) {
    assert.equal(recorded.daily[name]?.length, SHOWCASE_DAYS.length, name);
  }
});

test("the terrain of a place is asked for at the place and three rings of eight points", () => {
  const points = terrainSamplePoints(47.74, 11.505);
  assert.equal(points.length, 25);
  assert.deepEqual(points[0], { latitude: 47.74, longitude: 11.505 });
  assert.equal(points[1].longitude, 11.505);
  assert.ok(Math.abs(points[1].latitude - (47.74 + 2 / 111.195)) < 1e-9);
  const { places } = JSON.parse(readFileSync(path.join(assets, "showcase_places.json"), "utf8"));
  assert.ok(places.every((place) => place.terrainHeightsM.length === points.length));
});

test("every committed file names its source and licence", () => {
  for (const name of ["brauneck_showcase.json", "showcase_places.json", "showcase_foehn_points.json"]) {
    const { meta } = JSON.parse(readFileSync(path.join(assets, name), "utf8"));
    assert.match(meta.source, /Open-Meteo/, name);
    assert.match(meta.license, /CC BY 4\.0/, name);
    assert.equal(meta.days.length, SHOWCASE_DAYS.length, name);
  }
});
