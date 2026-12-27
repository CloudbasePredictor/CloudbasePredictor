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
 * where the rule takes the cold-air step, the pass point.
 */
export const FOEHN_SECTOR_POINTS = Object.freeze([
  [[46.0, 8.96], [47.48, 8.54]],
  [[46.5, 11.35], [47.26, 11.39], [47.0, 11.51]],
]);

/**
 * The answer to a foehn pressure request ([url] asks for the sea-level pressure, the 2 m relative humidity and in
 * Tyrol the 2 m temperature of the points of a sector): the invented series of the app's simulated source, for today
 * and the next 4 days in Central Europe. Dangerous south foehn today, likely tomorrow, none on day 2, north foehn with
 * dry air at the south point on day 3 and no values on the afternoon of day 4. The air north of the ridge is mixed
 * through to the pass: about 10 K cooler there, 1 km higher, so no day has cold air in the valley.
 */
export function foehnPressureBody(url, now = new Date()) {
  const days = Number(url.searchParams.get("forecast_days") ?? 5);
  const dayFormat = new Intl.DateTimeFormat("en-CA", {
    timeZone: "Europe/Zurich", year: "numeric", month: "2-digit", day: "2-digit",
  });
  const today = Date.parse(dayFormat.format(now));
  const differences = [
    (hour) => (hour < 9 ? 1.0 : hour < 11 ? 3.0 : hour < 15 ? 7.0 : 9.4),
    (hour) => (hour < 6 ? 8.6 : hour < 11 ? 6.5 : hour < 16 ? 2.8 : 0.8),
    () => -0.4,
    (hour) => (hour >= 8 && hour <= 18 ? -7.5 : -2.5),
    (hour) => (hour < 12 ? 0.6 : null),
  ];
  const time = [];
  const values = [];
  const dry = [];
  for (let day = 0; day < days; day++) {
    const date = new Date(today + day * 86_400_000).toISOString().slice(0, 10);
    for (let hour = 0; hour < 24; hour++) {
      time.push(`${date}T${String(hour).padStart(2, "0")}:00`);
      const value = differences[day]?.(hour) ?? null;
      values.push(value);
      dry.push(value !== null && value < 0 && hour >= 8 && hour <= 18);
    }
  }
  const latitudes = (url.searchParams.get("latitude") ?? "46.5,47.26").split(",").map(Number);
  const withTemperature = url.searchParams.get("hourly")?.split(",").includes("temperature_2m") === true;
  // The points in order: south, north, then the pass.
  const temperatures = [20, 15, 5];
  const point = (index) => {
    const south = index === 0;
    const hourly = {
      time,
      pressure_msl: values.map((value) => (value === null ? null : 1013 + ((south ? 1 : -1) * value) / 2)),
      relative_humidity_2m: values.map((value, hour) => (value === null ? null : south && dry[hour] ? 35 : 70)),
    };
    if (withTemperature) {
      hourly.temperature_2m = values.map((value) => (value === null ? null : temperatures[index] ?? 15));
    }
    return { hourly };
  };
  return JSON.stringify(latitudes.map((_, index) => point(index)));
}

/** How far the clock of the gate's pages is from [wallMillis]: they start at [time] on that day at the forecast location. */
export function pageClockOffsetMillis(wallMillis, time = "10:00", timeZone = "Europe/Berlin") {
  const [startHour, startMinute] = time.split(":").map(Number);
  const parts = new Intl.DateTimeFormat("en-GB", {
    timeZone, hour: "numeric", minute: "numeric", second: "numeric", hourCycle: "h23",
  }).formatToParts(new Date(wallMillis));
  const [hour, minute, second] = ["hour", "minute", "second"].map((type) => Number(parts.find((part) => part.type === type).value));
  return ((startHour - hour) * 3_600 + (startMinute - minute) * 60 - second) * 1_000;
}

/**
 * The hidden-tab check of the browser gate cuts page waits of at least this to a second. The app waits for a wall-clock
 * time in steps of a minute, so with the cut it follows a page clock that the check moves; shorter waits run in real
 * time.
 */
export const GATE_CUT_WAIT_MILLIS = 60_000;

const MODEL_RUN_INTERVAL_MILLIS = 3 * 3_600_000;

/**
 * How far the hidden-tab check moves the page clock ahead of [wallMillis] before it opens the page: to half an hour
 * after the next three-hourly model run in UTC. The next run or the end of the day in Central Europe is then at least
 * half an hour away, so the last step of the wait does not run in real time while the check looks, whatever the time
 * of day, and four hours later the next run is due.
 */
export function foehnGateClockOffsetMillis(wallMillis) {
  const nextRun = (Math.floor(wallMillis / MODEL_RUN_INTERVAL_MILLIS) + 1) * MODEL_RUN_INTERVAL_MILLIS;
  return nextRun + 30 * 60_000 - wallMillis;
}

/**
 * Moves the clocks of the gate's API [mocks] [offsetMillis] ahead of the page clock of the gate, as for a page whose
 * clock is set further ahead: the model run they answer and the date of their forecast and foehn answers.
 */
export function setGateMockClock(mocks, offsetMillis) {
  mocks.modelRunClockOffsetMillis = offsetMillis;
  mocks.pageClockOffsetMillis = offsetMillis;
}

/** The time by which the gate's API [mocks] date their forecast and foehn answers at the page time [wallMillis]. */
export function gateAnswerDate(mocks, wallMillis) {
  return new Date(wallMillis + mocks.pageClockOffsetMillis);
}

/** Whether [url] is the foehn pressure request rather than a forecast. */
export function isFoehnPressureRequest(url) {
  const hourly = url.searchParams.get("hourly");
  return url.pathname === "/v1/forecast" &&
    (hourly === "pressure_msl,relative_humidity_2m" || hourly === "pressure_msl,relative_humidity_2m,temperature_2m");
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
