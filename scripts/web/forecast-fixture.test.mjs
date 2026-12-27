import assert from "node:assert/strict";
import test from "node:test";
import { fileURLToPath } from "node:url";
import {
  GATE_CUT_WAIT_MILLIS,
  foehnGateClockOffsetMillis,
  foehnPressureBody,
  forecastFixtureForToday,
  gateAnswerDate,
  isFoehnPressureRequest,
  pageClockOffsetMillis,
  setGateMockClock,
} from "./forecast-fixture.mjs";

const request = new URL(
  "https://api.open-meteo.com/v1/forecast?latitude=46.5,47.26&longitude=11.35,11.39&hourly=pressure_msl,relative_humidity_2m" +
    "&models=icon_seamless&forecast_days=5&timezone=Europe%2FZurich",
);

test("the foehn request is told from a forecast", () => {
  assert.equal(isFoehnPressureRequest(request), true);
  const forecast = new URL("https://api.open-meteo.com/v1/forecast?latitude=47.66&hourly=temperature_1000hPa");
  assert.equal(isFoehnPressureRequest(forecast), false);
});

test("the foehn answer has both points, hour by hour, from today in Central Europe", () => {
  const now = new Date("2026-07-10T23:30:00Z"); // Already 11 July in Zurich.
  const [south, north] = JSON.parse(foehnPressureBody(request, now));

  assert.equal(south.hourly.time.length, 5 * 24);
  assert.equal(south.hourly.time[0], "2026-07-11T00:00");
  assert.deepEqual(south.hourly.time, north.hourly.time);
  const difference = (index) =>
    Math.round((south.hourly.pressure_msl[index] - north.hourly.pressure_msl[index]) * 10) / 10;
  assert.equal(difference(22), 9.4); // Dangerous south foehn in the evening of today.
  assert.equal(difference(2 * 24 + 12), -0.4); // No foehn on day 2.
  assert.equal(south.hourly.pressure_msl[4 * 24 + 13], null); // Missing in the afternoon of day 4.
});

test("the old pressure-only request is not the foehn request any more", () => {
  const old = new URL(request);
  old.searchParams.set("hourly", "pressure_msl");
  assert.equal(isFoehnPressureRequest(old), false);
});

test("the south point has dry air on the day of north foehn", () => {
  const now = new Date("2026-07-10T23:30:00Z");
  const [south, north] = JSON.parse(foehnPressureBody(request, now));

  const hour = 3 * 24 + 12;
  assert.equal(Math.round((south.hourly.pressure_msl[hour] - north.hourly.pressure_msl[hour]) * 10) / 10, -7.5);
  assert.equal(south.hourly.relative_humidity_2m[hour], 35);
  assert.equal(north.hourly.relative_humidity_2m[hour], 70);
  assert.equal(south.hourly.relative_humidity_2m[12], 70); // Moist on a day of south foehn.
  assert.equal(south.hourly.relative_humidity_2m[4 * 24 + 13], null);
});

test("tyrol also asks for the 2 m temperature at Brenner, and the answer has no cold air in the valley", () => {
  const tyrol = new URL(request);
  tyrol.searchParams.set("latitude", "46.5,47.26,47.0");
  tyrol.searchParams.set("longitude", "11.35,11.39,11.51");
  tyrol.searchParams.set("hourly", "pressure_msl,relative_humidity_2m,temperature_2m");
  assert.equal(isFoehnPressureRequest(tyrol), true);

  const now = new Date("2026-07-10T23:30:00Z");
  const points = JSON.parse(foehnPressureBody(tyrol, now));
  assert.equal(points.length, 3);
  const [south, north, pass] = points.map((point) => point.hourly.temperature_2m);
  assert.deepEqual([south[12], north[12], pass[12]], [20, 15, 5]);
  assert.equal(pass[4 * 24 + 13], null);
  // Without the temperature in the request, the answer has none.
  assert.equal(JSON.parse(foehnPressureBody(request, now))[0].hourly.temperature_2m, undefined);
});

const HOUR_MILLIS = 3_600_000;
const zurichDate = new Intl.DateTimeFormat("en-CA", {
  timeZone: "Europe/Zurich", year: "numeric", month: "2-digit", day: "2-digit",
});

/** Like the app: a foehn answer is asked for again at the next three-hourly run or at midnight in Central Europe. */
function foehnCheckAtMillis(fetchedAtMillis) {
  const nextRun = (Math.floor(fetchedAtMillis / (3 * HOUR_MILLIS)) + 1) * 3 * HOUR_MILLIS;
  let midnight = Math.ceil((fetchedAtMillis + 1) / HOUR_MILLIS) * HOUR_MILLIS;
  while (zurichDate.format(midnight) === zurichDate.format(midnight - 1)) midnight += HOUR_MILLIS;
  return Math.min(nextRun, midnight);
}

/**
 * Whether the hidden-tab check sees the foehn asked for again when it moves a page clock at [pageMillis] by 4 hours:
 * the check looks for a few minutes at most before it moves the clock, and the wait for the next check must not be in
 * its last, uncut step by then.
 */
function isFoehnRenewalSeen(pageMillis) {
  return foehnCheckAtMillis(pageMillis) - pageMillis > 5 * 60_000 + GATE_CUT_WAIT_MILLIS &&
    pageMillis + 4 * HOUR_MILLIS >= foehnCheckAtMillis(pageMillis);
}

test("the wall clock alone puts the check near a model run at some times of the day", () => {
  // CI on 26 December 2026 failed between 17:53 and 17:57 UTC, with the 18:00 run due in a few minutes.
  for (const time of ["17:55", "17:59", "22:58"]) {
    assert.equal(isFoehnRenewalSeen(Date.parse(`2026-12-26T${time}:00Z`)), false, time);
  }
  assert.equal(isFoehnRenewalSeen(Date.parse("2026-12-26T18:05:00Z")), true);
});

test("the hidden-tab clock sees the foehn renewal at any minute of the day, in winter and in summer", () => {
  for (const day of ["2026-12-26T00:00:00Z", "2026-07-10T00:00:00Z", "2026-03-29T00:00:00Z"]) {
    for (let minute = 0; minute < 24 * 60; minute++) {
      const wallMillis = Date.parse(day) + minute * 60_000;
      const pageMillis = wallMillis + foehnGateClockOffsetMillis(wallMillis);
      assert.equal(isFoehnRenewalSeen(pageMillis), true, new Date(wallMillis).toISOString());
    }
  }
});

test("after 21 UTC the hidden-tab clock is the next day, and the answers dated by it start on that day", () => {
  const wallMillis = Date.parse("2026-12-26T21:30:00Z");
  // The mocks as the hidden-tab step sets them.
  const mocks = { modelRunClockOffsetMillis: 0, pageClockOffsetMillis: 0 };
  setGateMockClock(mocks, foehnGateClockOffsetMillis(wallMillis));
  const page = gateAnswerDate(mocks, wallMillis);
  assert.equal(page.toISOString(), "2026-12-27T00:30:00.000Z");
  assert.equal(new Date(wallMillis + mocks.modelRunClockOffsetMillis).toISOString(), page.toISOString());
  const forecastBody = forecastFixtureForToday(
    fileURLToPath(new URL("../../app/src/fixtures/simulated/brauneck_icon_seamless_20260418.json", import.meta.url)),
  );
  // By the wall clock the answers would still start on the 26th, a day that is over at the page.
  assert.equal(JSON.parse(forecastBody(new Date(wallMillis))).daily.time[0], "2026-12-26");
  assert.equal(JSON.parse(forecastBody(page)).daily.time[0], "2026-12-27");
  const [south] = JSON.parse(foehnPressureBody(request, page));
  assert.equal(south.hourly.time[0], "2026-12-27T00:00");
});

test("the pages of the gate start at ten in the morning, whenever it runs", () => {
  const berlin = new Intl.DateTimeFormat("sv-SE", { timeZone: "Europe/Berlin", dateStyle: "short", timeStyle: "medium" });
  for (const [wall, page] of [
    ["2026-12-26T09:00:00Z", "2026-12-26 10:00:00"],
    ["2026-12-26T22:59:59Z", "2026-12-26 10:00:00"],
    ["2026-12-26T23:00:00Z", "2026-12-27 10:00:00"],
    ["2026-07-09T22:15:30Z", "2026-07-10 10:00:00"],
  ]) {
    const wallMillis = Date.parse(wall);
    assert.equal(berlin.format(wallMillis + pageClockOffsetMillis(wallMillis)), page, wall);
  }
});

test("a scenario can start its pages at another time of the same day", () => {
  const wallMillis = Date.parse("2026-12-26T22:59:59Z");
  const page = new Date(wallMillis + pageClockOffsetMillis(wallMillis, "00:30"));
  assert.equal(page.toISOString(), "2026-12-25T23:30:00.000Z");
});
