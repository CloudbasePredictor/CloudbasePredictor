import { pageClockOffsetMillis } from "../forecast-fixture.mjs";
import { evaluate } from "./page.mjs";

// Every page starts at ten in the morning at the forecast location, whenever the gate runs: no check meets midnight,
// the end of the day or a model run that comes due by itself. The clock goes on from there.
let offsetMillis = pageClockOffsetMillis(Date.now());

/** Starts the pages of this process at [time] ("HH:MM") instead; call it before the first of them opens. */
export function startPageClockAt(time) {
  offsetMillis = pageClockOffsetMillis(Date.now(), time);
}

/** The time of the pages now. */
export function pageNow() {
  return Date.now() + offsetMillis;
}

/** Sets the clock of the pages that [client] opens from now on; the app reads the time through `Date.now` alone. */
export async function installPageClock(client) {
  await client.send("Page.addScriptToEvaluateOnNewDocument", {
    source: `{
      const now = Date.now.bind(Date);
      window.gatePageClockMillis = ${offsetMillis};
      Date.now = () => now() + window.gatePageClockMillis;
    }`,
  });
}

/** Moves the clock of the open page [millis] on; the next page starts without that. */
export async function advancePageClock(client, millis) {
  await evaluate(client, `void (window.gatePageClockMillis += ${millis})`);
}
