#!/usr/bin/env node

// Compares the speed of two production web distributions: base and head run in turns in browsers of their own, with the
// mocks of the browser gate. A slowdown is a warning (exit code 0); the code is 1 only when it could not measure.
// See "Web speed" in docs/ci.md.
//   --base DIR, --head DIR  the distributions
//   --pairs N               pairs of runs per CPU speed and round, at least 1 (default 6)
//   --report FILE           the raw samples (default webApp/build/reports/web-speed.json)
//   --delay-head MS         test only: blocks the page of head so long in every step, to see that it is found

import { fork } from "node:child_process";
import { appendFileSync, existsSync, mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath, pathToFileURL } from "node:url";
import { parseArgs } from "node:util";
import { SLOWDOWN_LIMITS, compareVersions, slowdownWarnings, summarizeComparison } from "../ci/speed-comparison.mjs";

const TITLE = "Web speed";
const CPU_SPEEDS = [{ name: "normal CPU", throttle: 1 }, { name: "CPU slowed 4x", throttle: 4 }];
const WORKER = fileURLToPath(new URL("lib/speed-worker.mjs", import.meta.url));
const REPOSITORY = fileURLToPath(new URL("../..", import.meta.url));

export function parseSpeedArguments(argv) {
  const { values } = parseArgs({
    args: argv,
    options: {
      base: { type: "string" },
      head: { type: "string" },
      pairs: { type: "string", default: "6" },
      report: { type: "string", default: join(REPOSITORY, "webApp/build/reports/web-speed.json") },
      "delay-head": { type: "string", default: "0" },
    },
  });
  const wholeNumber = (name, least) => {
    if (!/^\d+$/u.test(values[name]) || Number(values[name]) < least) {
      throw new Error(`--${name} must be a whole number of at least ${least}, not "${values[name]}"`);
    }
    return Number(values[name]);
  };
  for (const side of ["base", "head"]) if (!values[side]) throw new Error(`--${side} needs the directory of a distribution`);
  return {
    base: resolve(values.base),
    head: resolve(values.head),
    pairs: wholeNumber("pairs", 1),
    report: resolve(values.report),
    delayHeadMillis: wholeNumber("delay-head", 0),
  };
}

async function main(options) {
  const temporary = mkdtempSync(join(tmpdir(), "web-speed-"));
  const comparisons = [];
  try {
    const config = JSON.parse(readFileSync(join(REPOSITORY, "config/web-release-gates.json"), "utf8"));
    for (const side of ["base", "head"]) {
      if (!existsSync(join(options[side], "index.html"))) throw new Error(`${side}: no index.html in ${options[side]}`);
      mkdirSync(join(temporary, side));
      writeFileSync(join(temporary, `${side}.json`), JSON.stringify({ ...config, distDirectory: options[side] }));
    }
    const measure = async (side, throttle) => {
      const run = () => runOnce(join(temporary, `${side}.json`), {
        cpuThrottle: throttle,
        delayMillis: side === "head" ? options.delayHeadMillis : 0,
        gzipDirectory: join(temporary, side),
      });
      // One browser that fails among dozens says nothing; the same failure again does.
      const times = await run().catch((error) => {
        console.log(`${side}: ${error.message}; trying again`);
        return run();
      }).catch((error) => { throw new Error(`${side}: ${error.message}`); });
      console.log(`${side}, CPU ${throttle}x: ${Object.entries(times).map(([name, time]) => `${name} ${Math.round(time)}`).join(", ")}`);
      return times;
    };
    // Not counted: the first run of each side fills the caches, such as the compressed files of the server.
    for (const side of ["base", "head"]) await measure(side, 1);
    for (const { name, throttle } of CPU_SPEEDS) {
      const { results, rounds } = await compareVersions(options.pairs, (side) => measure(side, throttle));
      comparisons.push({ cpu: name, throttle, results, rounds });
    }
  } finally {
    rmSync(temporary, { recursive: true, force: true });
    mkdirSync(dirname(options.report), { recursive: true });
    writeFileSync(options.report, `${JSON.stringify({
      schemaVersion: 1, limits: SLOWDOWN_LIMITS, pairs: options.pairs, delayHeadMillis: options.delayHeadMillis, comparisons,
    }, null, 2)}\n`);
  }
  const results = comparisons.flatMap((comparison) =>
    comparison.results.map((result) => ({ ...result, metric: `${result.metric}, ${comparison.cpu}` })));
  const delayed = options.delayHeadMillis > 0 ? `, head delayed by ${options.delayHeadMillis} ms as a test` : "";
  const summary = summarizeComparison(`${TITLE}${delayed}`, results);
  console.log(`\n${summary}`);
  if (process.env.GITHUB_STEP_SUMMARY) appendFileSync(process.env.GITHUB_STEP_SUMMARY, summary);
  for (const warning of slowdownWarnings(TITLE, results)) console.log(warning);
}

/** One run in a process of its own, because the modules of the gate hold one distribution and one page. */
function runOnce(configPath, message) {
  return new Promise((resolveRun, reject) => {
    const worker = fork(WORKER, [configPath]);
    let result;
    worker.once("message", (answer) => { result = answer; });
    worker.once("close", (code) => {
      if (result?.times) resolveRun(result.times);
      else reject(new Error(result?.error ?? `the run ended without a result (exit ${code})`));
    });
    worker.send(message);
  });
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  try {
    await main(parseSpeedArguments(process.argv.slice(2)));
  } catch (error) {
    console.log(`::error title=${TITLE}::${error.message.replaceAll("\n", " ")}`);
    process.exitCode = 1;
  }
}
