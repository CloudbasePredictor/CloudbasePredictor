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
