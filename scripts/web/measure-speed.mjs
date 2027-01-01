#!/usr/bin/env node

// Compares the speed of two production web distributions: base and head run in turns in browsers of their own, with the
// mocks of the browser gate. A slowdown is a warning (exit code 0); the code is 1 only when it could not measure.
// See "Speed" in docs/ci.md.
// The arguments are those of scripts/ci/speed-check.mjs; --base and --head are the directories of the distributions, and
// --delay-head blocks the page of head for so long in every step.

import { fork } from "node:child_process";
import { existsSync, mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { fileURLToPath, pathToFileURL } from "node:url";
import { parseSpeedArguments, reportResults, runSpeedCheck, writeSamples } from "../ci/speed-check.mjs";
import { compareVersions } from "../ci/speed-comparison.mjs";

const TITLE = "Web speed";
const CPU_SPEEDS = [{ name: "normal CPU", throttle: 1 }, { name: "CPU slowed 4x", throttle: 4 }];
const WORKER = fileURLToPath(new URL("lib/speed-worker.mjs", import.meta.url));
const REPOSITORY = fileURLToPath(new URL("../..", import.meta.url));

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
    writeSamples(options, { comparisons });
  }
  const results = comparisons.flatMap((comparison) =>
    comparison.results.map((result) => ({ ...result, metric: `${result.metric}, ${comparison.cpu}` })));
  reportResults(TITLE, options, results);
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
  await runSpeedCheck(TITLE, () =>
    main(parseSpeedArguments(process.argv.slice(2), join(REPOSITORY, "webApp/build/reports/web-speed.json"))));
}
