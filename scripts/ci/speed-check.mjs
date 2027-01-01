// What the speed checks of the web app (scripts/web/measure-speed.mjs) and of the Android app
// (scripts/android/measure-speed.mjs) share around speed-comparison.mjs: their arguments and how they report.
//   --base PATH, --head PATH  the built versions
//   --pairs N                 pairs of turns per round, at least 1 (default 6)
//   --report FILE             the raw samples
//   --delay-head MS           test only: slows head down, to see that the check finds it

import { appendFileSync, mkdirSync, writeFileSync } from "node:fs";
import { dirname, resolve } from "node:path";
import { parseArgs } from "node:util";
import { SLOWDOWN_LIMITS, slowdownWarnings, summarizeComparison } from "./speed-comparison.mjs";

export function parseSpeedArguments(argv, defaultReport) {
  const { values } = parseArgs({
    args: argv,
    options: {
      base: { type: "string" },
      head: { type: "string" },
      pairs: { type: "string", default: "6" },
      report: { type: "string", default: defaultReport },
      "delay-head": { type: "string", default: "0" },
    },
  });
  const wholeNumber = (name, least) => {
    if (!/^\d+$/u.test(values[name]) || Number(values[name]) < least) {
      throw new Error(`--${name} must be a whole number of at least ${least}, not "${values[name]}"`);
    }
    return Number(values[name]);
  };
  for (const side of ["base", "head"]) if (!values[side]) throw new Error(`--${side} needs a path`);
  return {
    base: resolve(values.base),
    head: resolve(values.head),
    pairs: wholeNumber("pairs", 1),
    report: resolve(values.report),
    delayHeadMillis: wholeNumber("delay-head", 0),
  };
}

export function writeSamples({ report, pairs, delayHeadMillis }, samples) {
  mkdirSync(dirname(report), { recursive: true });
  writeFileSync(report, `${JSON.stringify({ schemaVersion: 1, limits: SLOWDOWN_LIMITS, pairs, delayHeadMillis, ...samples }, null, 2)}\n`);
}

/** Prints the table and the warnings, and adds the table to the job summary. */
export function reportResults(title, { delayHeadMillis }, results) {
  const delayed = delayHeadMillis > 0 ? `, head delayed by ${delayHeadMillis} ms as a test` : "";
  const summary = summarizeComparison(`${title}${delayed}`, results);
  console.log(`\n${summary}`);
  if (process.env.GITHUB_STEP_SUMMARY) appendFileSync(process.env.GITHUB_STEP_SUMMARY, summary);
  for (const warning of slowdownWarnings(title, results)) console.log(warning);
}

/** Runs [main]; the check fails only when it throws, which means that it could not measure. */
export async function runSpeedCheck(title, main) {
  try {
    await main();
  } catch (error) {
    console.log(`::error title=${title}::${error.message.replaceAll("\n", " ")}`);
    process.exitCode = 1;
  }
}
