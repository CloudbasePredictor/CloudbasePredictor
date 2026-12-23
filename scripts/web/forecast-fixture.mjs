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
