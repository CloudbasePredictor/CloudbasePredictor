#!/usr/bin/env node

// Records the showcase data of the "Simulated" data source from the Open-Meteo historical forecast API
// (ICON Seamless) and writes them to app/src/main/assets/simulated/:
//
// - brauneck_showcase.json: five past days at Brauneck Süd with everything the charts can show,
//   stitched into five consecutive days, one request per day;
// - showcase_places.json: a varied week at a few more favourite places for the list of places, with only the
//   variables of its summary (the core variables of the charts, gusts and day light), one request for all places;
//   each entry holds the name and coordinates of the place, the answer of the API as `forecast` and the heights
//   around the place from the Open-Meteo elevation API as `terrainHeightsM`, at the points the app asks for
//   (shared/.../data/remote/TerrainSamplePoints.kt), one request per place;
// - showcase_foehn_points.json: the sea-level pressure and the relative humidity at the four fixed points of the
//   foehn rule for the same five days as Brauneck, stitched the same way, one request per day; each entry
//   holds the name and coordinates of the point and the answer of the API as `forecast`, in the order of FOEHN_POINTS.
//
// The answers keep the shape of the API, so the app reads them with its own decoder; only `generationtime_ms`
// is dropped and the dates are moved to SHOWN_FIRST_DATE and the days after it. The original dates are in
// app/src/main/assets/simulated/README.md. The data are CC BY 4.0, Open-Meteo.com (DWD ICON).
//
// The script was run once to make the committed files; there is no need to run it again. Open-Meteo counts a
// request as several calls when it asks for more than 10 variables or more than 14 days, per location; the
// script prints that weight per request and in total before it sends anything.
//
// Usage: node scripts/simulated/record-showcase.mjs [--dry-run] [--cache <dir>] [--out <dir>]
//   --dry-run  print the requests and their weight, send nothing
//   --cache    keep the raw answers in <dir> and read them from there on a later run instead of asking again

import { mkdir, readFile, writeFile } from "node:fs/promises";
import path from "node:path";
import process from "node:process";
import { fileURLToPath } from "node:url";

const repositoryRoot = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "../..");
const ENDPOINT = "https://historical-forecast-api.open-meteo.com/v1/forecast";
const ELEVATION_ENDPOINT = "https://api.open-meteo.com/v1/elevation";
const MODEL = "icon_seamless";
const USER_AGENT = "CloudbasePredictor/record-showcase (+https://github.com/CloudbasePredictor/CloudbasePredictor)";

/** The first shown date; the five days follow it. The app moves them to today again. */
export const SHOWN_FIRST_DATE = "2026-07-01";

export const BRAUNECK = { name: "Brauneck Süd", latitude: 47.66347, longitude: 11.52365 };

/** The past day behind each shown day, in the order the app shows them. */
export const SHOWCASE_DAYS = [
  { date: "2025-07-01", showcase: "strong thermals with cumulus" },
  { date: "2025-07-19", showcase: "cumulus towers and thunderstorm threat" },
  { date: "2024-09-26", showcase: "south foehn" },
  { date: "2025-06-22", showcase: "nearly blue thermals" },
  { date: "2026-04-18", showcase: "spring cumulus (the day of the test fixture, asked again in full)" },
];

/** More favourite places for the list of places. */
export const OVERVIEW_PLACES = [
  { name: "Blomberg", latitude: 47.74, longitude: 11.505 },
  { name: "Herzogstand", latitude: 47.608, longitude: 11.329 },
  { name: "Wallberg", latitude: 47.6611, longitude: 11.7907 },
  { name: "Nebelhorn", latitude: 47.421, longitude: 10.342 },
  { name: "Bassano", latitude: 45.804, longitude: 11.766 },
];

/**
 * The places are asked for two weeks, which weighs as much as one day; the list shows five of them from
 * OVERVIEW_SHOWN_FROM, a stretch with full and short days, rain, wind and weak days.
 */
export const OVERVIEW_RECORDED = { start: "2025-07-14", end: "2025-07-27" };
export const OVERVIEW_SHOWN_FROM = "2025-07-19";

/** The fixed points of the foehn rule, in the order of the file: south and north of each sector. */
export const FOEHN_POINTS = [
  { name: "Lugano", latitude: 46.0, longitude: 8.96 },
  { name: "Zurich-Kloten", latitude: 47.48, longitude: 8.54 },
  { name: "Bolzano", latitude: 46.5, longitude: 11.35 },
  { name: "Innsbruck", latitude: 47.26, longitude: 11.39 },
];
const FOEHN_HOURLY = ["pressure_msl", "relative_humidity_2m"];

const SHOWN_DAYS = SHOWCASE_DAYS.length;

function levelVariables(variables, levelsHpa) {
  return variables.flatMap((variable) => levelsHpa.map((level) => `${variable}_${level}hPa`));
}

/**
 * Everything the charts can show. The recording also asked for the relative humidity and the cloud cover of the
 * levels, which the app no longer reads; they were taken out of the committed files afterwards.
 */
export const BRAUNECK_HOURLY = [
  "temperature_2m", "dew_point_2m", "cloud_cover_low", "cloud_cover_mid", "cloud_cover_high",
  "precipitation", "precipitation_probability", "wind_speed_10m", "wind_direction_10m", "wind_gusts_10m",
  "cape", "lifted_index", "convective_inhibition", "boundary_layer_height", "freezing_level_height",
  "surface_pressure", "shortwave_radiation", "sunshine_duration", "is_day",
  ...levelVariables(
    ["temperature", "dew_point", "wind_speed", "wind_direction", "geopotential_height"],
    [1000, 975, 950, 925, 900, 875, 850, 800, 750, 700, 650, 600, 550, 500, 450, 400, 350, 300, 250],
  ),
];
export const BRAUNECK_DAILY = ["temperature_2m_max", "temperature_2m_min", "weather_code"];

/**
 * The list of places sums up the thermic chart, the rain and the 10 m wind and gusts: the variables the charts
 * cannot do without, the gusts and the day light.
 */
const OVERVIEW_HOURLY = [
  "temperature_2m", "dew_point_2m", "wind_speed_10m", "wind_direction_10m", "surface_pressure",
  "cloud_cover_low", "cloud_cover_mid", "cloud_cover_high", "precipitation", "shortwave_radiation",
  ...levelVariables(
    ["temperature", "dew_point", "wind_speed", "wind_direction", "geopotential_height"],
    [1000, 925, 850, 700, 600, 500, 400, 300],
  ),
  "wind_gusts_10m", "is_day",
];

/** The weight Open-Meteo gives a request: per location, per 10 variables and per 14 days. */
export function requestWeight({ locations, variables, days }) {
  return locations * Math.max(1, variables / 10) * Math.max(1, days / 14);
}

function daysBetween(start, end) {
  return Math.round((Date.parse(`${end}T00:00:00Z`) - Date.parse(`${start}T00:00:00Z`)) / 86_400_000) + 1;
}

export function addDays(date, days) {
  return new Date(Date.parse(`${date}T00:00:00Z`) + days * 86_400_000).toISOString().slice(0, 10);
}

/**
 * [answer] with the UTC offset of its own [date]. With `timezone=auto` the archive gives the local times of the day
 * itself, summer time included, but the offset of the moment it is asked, so a summer day asked in winter would
 * have the winter offset.
 */
export function withOffsetOfDay(answer, date) {
  const name = new Intl.DateTimeFormat("en-US", { timeZone: answer.timezone, timeZoneName: "longOffset" })
    .formatToParts(new Date(`${date}T12:00:00Z`))
    .find((part) => part.type === "timeZoneName").value;
  const match = name.match(/GMT(?:([+-])(\d{2}):(\d{2}))?/);
  const seconds = match[1] ? (match[1] === "-" ? -1 : 1) * (Number(match[2]) * 3600 + Number(match[3]) * 60) : 0;
  const hours = seconds / 3600;
  return {
    ...answer,
    utc_offset_seconds: seconds,
    timezone_abbreviation: hours === 0 ? "GMT" : `GMT${hours > 0 ? "+" : ""}${hours}`,
  };
}

function query(parameters, endpoint = ENDPOINT) {
  return `${endpoint}?${new URLSearchParams(parameters).toString().replaceAll("%2C", ",")}`;
}

const RING_DISTANCES_KM = [2, 5, 10];
const DIRECTIONS = 8;
const KM_PER_DEGREE = 111.195;

/** The place and rings of points around it whose heights the app asks for, as in TerrainSamplePoints.kt. */
export function terrainSamplePoints(latitude, longitude) {
  const points = [{ latitude, longitude }];
  for (const distanceKm of RING_DISTANCES_KM) {
    for (let direction = 0; direction < DIRECTIONS; direction++) {
      const bearing = (2 * Math.PI * direction) / DIRECTIONS;
      const longitudeKmPerDegree = KM_PER_DEGREE * Math.cos((latitude * Math.PI) / 180);
      points.push({
        latitude: Math.min(90, Math.max(-90, latitude + (distanceKm * Math.cos(bearing)) / KM_PER_DEGREE)),
        longitude: longitude + (distanceKm * Math.sin(bearing)) / longitudeKmPerDegree,
      });
    }
  }
  return points;
}

function buildRequests(hourly, daily) {
  const requests = SHOWCASE_DAYS.map((day, index) => ({
    file: `brauneck-${day.date}.json`,
    url: query({
      latitude: BRAUNECK.latitude, longitude: BRAUNECK.longitude, hourly: hourly.join(","), daily: daily.join(","),
      models: MODEL, timezone: "auto", start_date: day.date, end_date: day.date,
    }),
    weight: requestWeight({ locations: 1, variables: hourly.length + daily.length, days: 1 }),
    index,
  }));
  requests.push({
    file: `places-${OVERVIEW_RECORDED.start}-${OVERVIEW_RECORDED.end}.json`,
    url: query({
      latitude: OVERVIEW_PLACES.map((place) => place.latitude).join(","),
      longitude: OVERVIEW_PLACES.map((place) => place.longitude).join(","),
      hourly: OVERVIEW_HOURLY.join(","), daily: daily.join(","), models: MODEL, timezone: "auto",
      start_date: OVERVIEW_RECORDED.start, end_date: OVERVIEW_RECORDED.end,
    }),
    weight: requestWeight({
      locations: OVERVIEW_PLACES.length,
      variables: OVERVIEW_HOURLY.length + daily.length,
      days: daysBetween(OVERVIEW_RECORDED.start, OVERVIEW_RECORDED.end),
    }),
  });
  OVERVIEW_PLACES.forEach((place) => {
    const points = terrainSamplePoints(place.latitude, place.longitude);
    requests.push({
      file: `terrain-${place.name}.json`,
      url: query({
        latitude: points.map((point) => point.latitude.toFixed(5)).join(","),
        longitude: points.map((point) => point.longitude.toFixed(5)).join(","),
      }, ELEVATION_ENDPOINT),
      weight: 1,
    });
  });
  SHOWCASE_DAYS.forEach((day) => requests.push({
    file: `foehn-${day.date}.json`,
    url: query({
      latitude: FOEHN_POINTS.map((point) => point.latitude).join(","),
      longitude: FOEHN_POINTS.map((point) => point.longitude).join(","),
      hourly: FOEHN_HOURLY.join(","), models: MODEL, timezone: "auto", start_date: day.date, end_date: day.date,
    }),
    weight: requestWeight({ locations: FOEHN_POINTS.length, variables: FOEHN_HOURLY.length, days: 1 }),
  }));
  return requests;
}

async function answer(request, cacheDirectory) {
  const cached = cacheDirectory && path.join(cacheDirectory, request.file);
  if (cached) {
    try {
      return { body: JSON.parse(await readFile(cached, "utf8")), fromCache: true };
    } catch (error) {
      if (error.code !== "ENOENT") throw error;
    }
  }
  const response = await fetch(request.url, { headers: { "User-Agent": USER_AGENT } });
  const text = await response.text();
  if (!response.ok) throw new Error(`${response.status} for ${request.url}: ${text.slice(0, 300)}`);
  if (cached) await writeFile(cached, text);
  return { body: JSON.parse(text), fromCache: false };
}

/** The values of [block] from index [from], [count] of them, for every key but `time`. */
function sliceBlock(block, from, count) {
  return Object.fromEntries(Object.entries(block).map(([key, values]) => [key, values.slice(from, from + count)]));
}

/** [answers] of single days, in order, as one answer of consecutive days from SHOWN_FIRST_DATE. */
export function stitchDays(answers) {
  const [first] = answers;
  for (const other of answers) {
    for (const key of ["latitude", "longitude", "elevation", "utc_offset_seconds", "timezone"]) {
      if (other[key] !== first[key]) throw new Error(`The days differ in ${key}: ${first[key]} and ${other[key]}`);
    }
    if (other.hourly.time.length !== 24) throw new Error(`A day has ${other.hourly.time.length} hours`);
  }
  const stitched = { ...first };
  delete stitched.generationtime_ms;
  for (const block of ["hourly", "daily"]) {
    if (!first[block]) continue;
    stitched[block] = Object.fromEntries(Object.keys(first[block]).map((key) => [
      key,
      answers.flatMap((day, dayIndex) => day[block][key].map((value) => (
        key === "time" ? addDays(SHOWN_FIRST_DATE, dayIndex) + value.slice(10) : value
      ))),
    ]));
  }
  return stitched;
}

/** The days from [fromDate] of a multi-day [answer], SHOWN_DAYS of them, moved to SHOWN_FIRST_DATE. */
export function shownWindow(answer, fromDate) {
  const shift = (time) => addDays(SHOWN_FIRST_DATE, daysBetween(fromDate, time.slice(0, 10)) - 1) + time.slice(10);
  const window = { ...answer };
  delete window.generationtime_ms;
  const hourlyFrom = answer.hourly.time.findIndex((time) => time.startsWith(fromDate));
  const dailyFrom = answer.daily.time.indexOf(fromDate);
  if (hourlyFrom < 0 || dailyFrom < 0) throw new Error(`${fromDate} is not in the answer`);
  window.hourly = sliceBlock(answer.hourly, hourlyFrom, SHOWN_DAYS * 24);
  window.hourly.time = window.hourly.time.map(shift);
  window.daily = sliceBlock(answer.daily, dailyFrom, SHOWN_DAYS);
  window.daily.time = window.daily.time.map(shift);
  return window;
}

const TERRAIN_SOURCE = "Open-Meteo elevation API, https://api.open-meteo.com/v1/elevation (Copernicus DEM GLO-90)";

/** Where the data of a written file come from and under which licence; the app does not read it. */
export function meta(days, extra = {}) {
  return {
    source: `Open-Meteo historical forecast API, ${ENDPOINT}, model ${MODEL} (DWD ICON)`,
    ...extra,
    license: "CC BY 4.0, https://creativecommons.org/licenses/by/4.0/",
    attribution: "Weather data by Open-Meteo.com",
    recordedBy: "scripts/simulated/record-showcase.mjs",
    days,
  };
}

function parseArguments(argv) {
  const options = { dryRun: false, cache: null, out: path.join(repositoryRoot, "app/src/main/assets/simulated") };
  for (let index = 0; index < argv.length; index += 1) {
    const argument = argv[index];
    if (argument === "--dry-run") options.dryRun = true;
    else if (argument === "--cache") options.cache = path.resolve(argv[++index]);
    else if (argument === "--out") options.out = path.resolve(argv[++index]);
    else throw new Error(`Unknown argument: ${argument}`);
  }
  return options;
}

async function main() {
  const options = parseArguments(process.argv.slice(2));
  const requests = buildRequests(BRAUNECK_HOURLY, BRAUNECK_DAILY);
  const total = requests.reduce((sum, request) => sum + request.weight, 0);
  for (const request of requests) console.log(`${request.weight.toFixed(1).padStart(5)}  ${request.url}`);
  console.log(`${requests.length} requests, ${total.toFixed(1)} weighted calls`);
  if (options.dryRun) return;

  if (options.cache) await mkdir(options.cache, { recursive: true });
  const answers = [];
  let sentWeight = 0;
  for (const request of requests) {
    const { body, fromCache } = await answer(request, options.cache);
    if (!fromCache) sentWeight += request.weight;
    answers.push(body);
  }
  console.log(`sent ${sentWeight.toFixed(1)} weighted calls, the rest came from the cache`);

  const brauneck = stitchDays(answers.slice(0, SHOWN_DAYS).map((day, index) => (
    withOffsetOfDay(day, SHOWCASE_DAYS[index].date)
  )));
  const places = answers[SHOWN_DAYS].map((answer, index) => ({
    ...OVERVIEW_PLACES[index],
    forecast: shownWindow(withOffsetOfDay(answer, OVERVIEW_SHOWN_FROM), OVERVIEW_SHOWN_FROM),
    terrainHeightsM: answers[SHOWN_DAYS + 1 + index].elevation,
  }));
  const foehnDays = answers.slice(SHOWN_DAYS + 1 + OVERVIEW_PLACES.length);
  const foehn = FOEHN_POINTS.map((point, pointIndex) => ({
    ...point,
    forecast: stitchDays(foehnDays.map((day, index) => withOffsetOfDay(day[pointIndex], SHOWCASE_DAYS[index].date))),
  }));

  const days = SHOWCASE_DAYS.map((day, index) => ({ shown: addDays(SHOWN_FIRST_DATE, index), recorded: day.date }));
  const placeDays = Array.from({ length: SHOWN_DAYS }, (_, index) => ({
    shown: addDays(SHOWN_FIRST_DATE, index), recorded: addDays(OVERVIEW_SHOWN_FROM, index),
  }));

  await mkdir(options.out, { recursive: true });
  const write = (name, value) => writeFile(path.join(options.out, name), `${JSON.stringify(value)}\n`);
  await write("brauneck_showcase.json", { meta: meta(days), ...brauneck });
  await write("showcase_places.json", { meta: meta(placeDays, { terrain: TERRAIN_SOURCE }), places });
  await write("showcase_foehn_points.json", { meta: meta(days), points: foehn });
  console.log(`wrote brauneck_showcase.json, showcase_places.json and showcase_foehn_points.json to ${options.out}`);
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  await main();
}
