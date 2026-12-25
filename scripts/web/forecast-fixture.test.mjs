import assert from "node:assert/strict";
import test from "node:test";
import { foehnPressureBody, isFoehnPressureRequest } from "./forecast-fixture.mjs";

const request = new URL(
  "https://api.open-meteo.com/v1/forecast?latitude=46.5,47.26&longitude=11.35,11.39&hourly=pressure_msl" +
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
  assert.equal(difference(22), 9.4); // Strong south foehn in the evening of today.
  assert.equal(difference(2 * 24 + 12), -0.4); // No foehn on day 2.
  assert.equal(south.hourly.pressure_msl[4 * 24 + 13], null); // Missing in the afternoon of day 4.
});

test("the Tyrol answer has the six points with temperatures, Merano with the south pressure", () => {
  const tyrol = new URL(
    "https://api.open-meteo.com/v1/forecast?latitude=46.5,47.26,47,47.21,47.14,46.67" +
      "&longitude=11.35,11.39,11.51,11.46,10.57,11.16&hourly=pressure_msl,temperature_2m" +
      "&models=icon_seamless&forecast_days=5&timezone=Europe%2FZurich",
  );
  assert.equal(isFoehnPressureRequest(tyrol), true);
  const now = new Date("2026-07-10T23:30:00Z");
  const points = JSON.parse(foehnPressureBody(tyrol, now));

  assert.equal(points.length, 6);
  assert.ok(points.every((point) => point.hourly.temperature_2m.length === 5 * 24 && point.elevation === 500));
  const at = (index, hour) => points[index].hourly.pressure_msl[hour];
  assert.equal(at(0, 22), at(5, 22)); // Bolzano and Merano, south of the ridge.
  assert.equal(at(1, 22), at(4, 22)); // Innsbruck and Landeck, north of it.
  assert.equal(Math.round((at(4, 3 * 24 + 12) - at(5, 3 * 24 + 12)) * 10) / 10, 6.5); // North foehn on day 3.
});
