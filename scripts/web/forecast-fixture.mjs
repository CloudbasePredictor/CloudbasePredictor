import { readFileSync } from "node:fs";

/**
 * Returns a reader of the recorded Open-Meteo answer with its dates moved so that the first day is
 * today at the forecast location, as in a real answer: the app never shows a day that is over.
 */
export function forecastFixtureForToday(path) {
  const recorded = readFileSync(path, "utf8");
  const { daily, timezone } = JSON.parse(recorded);
  const [firstDate] = daily.time;
  const dayFormat = new Intl.DateTimeFormat("en-CA", {
    timeZone: timezone, year: "numeric", month: "2-digit", day: "2-digit",
  });
  return (now = new Date()) => {
    const shift = Date.parse(dayFormat.format(now)) - Date.parse(firstDate);
    return recorded.replace(/\b\d{4}-\d{2}-\d{2}(?=[T"])/gu, (date) =>
      new Date(Date.parse(date) + shift).toISOString().slice(0, 10));
  };
}

/**
 * The answer of [body], which holds one day, with that day repeated on [days] dates in a row.
 * The day with the index [warmDay], if any, is 10 °C warmer near the ground.
 */
export function repeatForecastDay(body, days, warmDay) {
  const forecast = JSON.parse(body);
  const [firstDate] = forecast.daily.time;
  const later = (value, day) =>
    typeof value === "string" && value.startsWith(firstDate)
      ? new Date(Date.parse(firstDate) + day * 86_400_000).toISOString().slice(0, 10) + value.slice(10)
      : value;
  for (const part of [forecast.hourly, forecast.daily]) {
    for (const [name, values] of Object.entries(part)) {
      part[name] = Array.from({ length: days }, (_, day) => values.map((value) => later(value, day))).flat();
    }
  }
  if (warmDay !== undefined) {
    const { time, temperature_2m: temperatures } = forecast.hourly;
    const warmDate = later(firstDate, warmDay);
    forecast.hourly.temperature_2m = temperatures.map((value, hour) => time[hour].startsWith(warmDate) ? value + 10 : value);
  }
  return JSON.stringify(forecast);
}

/** The answer of [body] with [celsius] as the high of every day. */
export function withDailyHigh(body, celsius) {
  const forecast = JSON.parse(body);
  forecast.daily.temperature_2m_max = forecast.daily.time.map(() => celsius);
  return JSON.stringify(forecast);
}

/**
 * The fixed points of the foehn sectors in the order the app asks for them: the south point, the north point and,
 * for Tyrol, Brenner, Patscherkofel, Landeck and Merano.
 */
export const FOEHN_SECTOR_POINTS = Object.freeze([
  [[46.0, 8.96], [47.48, 8.54]],
  [[46.5, 11.35], [47.26, 11.39], [47.0, 11.51], [47.21, 11.46], [47.14, 10.57], [46.67, 11.16]],
]);

/** Points other than the first that lie south of the ridge: Merano. */
const FOEHN_SOUTH_POINTS = Object.freeze([[46.67, 11.16]]);

/**
 * The answer to a foehn pressure request ([url] asks for the sea-level pressure, and for Tyrol the 2 m temperature,
 * of its points): the invented series of the app's simulated source, for today and the next 4 days in Central
 * Europe. Strong south foehn today, likely tomorrow, none on day 2, north foehn on day 3 and no values on the
 * afternoon of day 4. The first point and Merano take the south pressure, the others the north one; all points
 * stand at 500 m with one temperature, so no cold air lies in a valley.
 */
export function foehnPressureBody(url, now = new Date()) {
  const days = Number(url.searchParams.get("forecast_days") ?? 5);
  const dayFormat = new Intl.DateTimeFormat("en-CA", {
    timeZone: "Europe/Zurich", year: "numeric", month: "2-digit", day: "2-digit",
  });
  const today = Date.parse(dayFormat.format(now));
  const differences = [
    (hour) => (hour < 9 ? 1.0 : hour < 11 ? 2.6 : hour < 15 ? 5.4 : 9.4),
    (hour) => (hour < 6 ? 8.6 : hour < 11 ? 5.0 : hour < 16 ? 2.8 : 0.8),
    () => -0.4,
    (hour) => (hour >= 8 && hour <= 18 ? -6.5 : -2.5),
    (hour) => (hour < 12 ? 0.6 : null),
  ];
  const time = [];
  const values = [];
  for (let day = 0; day < days; day++) {
    const date = new Date(today + day * 86_400_000).toISOString().slice(0, 10);
    for (let hour = 0; hour < 24; hour++) {
      time.push(`${date}T${String(hour).padStart(2, "0")}:00`);
      values.push(differences[day]?.(hour) ?? null);
    }
  }
  const withTemperature = (url.searchParams.get("hourly") ?? "").split(",").includes("temperature_2m");
  const [latitudes, longitudes] = ["latitude", "longitude"]
    .map((name) => (url.searchParams.get(name) ?? "46.5,47.26").split(",").map(Number));
  const point = (sign) => ({
    elevation: 500,
    hourly: {
      time,
      pressure_msl: values.map((value) => (value === null ? null : 1013 + (sign * value) / 2)),
      ...(withTemperature ? { temperature_2m: values.map((value) => (value === null ? null : 5)) } : {}),
    },
  });
  const isSouth = (latitude, index) =>
    index === 0 ||
    FOEHN_SOUTH_POINTS.some(([lat, lon]) =>
      Math.abs(lat - latitude) < 1e-6 && Math.abs(lon - longitudes[index]) < 1e-6);
  return JSON.stringify(latitudes.map((latitude, index) => point(isSouth(latitude, index) ? 1 : -1)));
}

/** Whether [url] is the foehn pressure request rather than a forecast. */
export function isFoehnPressureRequest(url) {
  const hourly = url.searchParams.get("hourly");
  return url.pathname === "/v1/forecast" && (hourly === "pressure_msl" || hourly === "pressure_msl,temperature_2m");
}

/** The files of the terrain grid; the groups are the south and the west edge of the cell. */
export const TERRAIN_CELL_URL = /^https:\/\/cloudbasepredictor\.github\.io\/terrain-grid\/v1\/(-?\d+)\/(-?\d+)\.json$/u;

/** A file of the terrain grid for a cell that lies at 440 m throughout, in coarse steps of 0.1 degrees. */
export function terrainCellBody(south, west) {
  const [rows, columns] = [15, 15];
  return JSON.stringify({
    south: south - 0.2,
    west: west - 0.2,
    rowsPerDegree: 10,
    columnsPerDegree: 10,
    rows,
    columns,
    stepM: 10,
    // Each height is the change against its neighbour: 44 steps up, then none.
    heights: "{".padEnd(rows * columns, "O"),
  });
}
