import assert from "node:assert/strict";
import test from "node:test";
import { foehnPressureBody, isFoehnPressureRequest } from "./forecast-fixture.mjs";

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
