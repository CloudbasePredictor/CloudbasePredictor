import { fork } from "node:child_process";
import { appendFileSync, existsSync, mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { availableParallelism, tmpdir } from "node:os";
import { dirname, join, relative } from "node:path";
import { fileURLToPath } from "node:url";
import { buildSnapshot, writeSnapshot } from "../../launch-sites/build-snapshot.mjs";
import { SCENARIOS } from "../scenarios/index.mjs";
import { removeTemporary } from "./chrome.mjs";
import {
  config,
  configPath,
  cpuThrottleRate,
  distDirectory,
  launchSitesFixturePath,
  reportPath,
  repositoryRoot,
  screenshotDirectory,
} from "./config.mjs";
import { describeResults, parseJobs, runScenarios, selectScenarios, selectShard, summarizeForJob } from "./gate-runner.mjs";
import { LAUNCH_SITES_PATH } from "./static-server.mjs";
import { formatBytes, toPosix } from "./util.mjs";

// As on a runner of GitHub. More pages at a time than processors only make each one slower.
const DEFAULT_MAXIMUM_JOBS = 4;
// Well within the 20 of its job on GitHub: a job that is cut off has no report.
const LIMIT_MINUTES = 12;
const EXIT_CODES = Object.freeze({ SIGHUP: 129, SIGINT: 130, SIGTERM: 143 });
const WORKER = fileURLToPath(new URL("scenario-worker.mjs", import.meta.url));

/** Runs the scenarios that [options] ask for and gives the exit code: 0 when each passed, also at the second attempt. */
export async function runGate(options) {
  let scenarios;
  let jobs;
  try {
    scenarios = selectScenarios(SCENARIOS, options.only);
    if (options.shard) scenarios = selectShard(scenarios, options.shard);
    if (scenarios.length === 0) throw new Error("This shard has no scenario: there are more shards than scenarios.");
    jobs = options.jobs ?? (process.env.WEB_GATE_JOBS
      ? parseJobs(process.env.WEB_GATE_JOBS, "WEB_GATE_JOBS")
      : Math.min(availableParallelism(), DEFAULT_MAXIMUM_JOBS));
  } catch (error) {
    console.error(error.message);
    return 2;
  }
  if (options.list) {
    console.log(scenarios.map(({ name }) => name).join("\n"));
    return 0;
  }
  if (!existsSync(join(distDirectory, "index.html"))) {
    console.error(`Production index does not exist: ${relative(repositoryRoot, distDirectory)}`);
    return 1;
  }

  // Pictures of an earlier run would pass for those of this one.
  rmSync(screenshotDirectory, { recursive: true, force: true });
  const sharedDirectory = mkdtempSync(join(tmpdir(), "cloudbase-web-gate-shared-"));
  const stop = new AbortController();
  const limit = setTimeout(
    () => stop.abort(new Error(`the gate reached its limit of ${LIMIT_MINUTES} minutes`)), LIMIT_MINUTES * 60_000,
  );
  let stoppedBy;
  const onSignal = (signal) => {
    stoppedBy ??= signal;
    stop.abort(new Error(`the gate was stopped by ${signal}`));
  };
  for (const signal of Object.keys(EXIT_CODES)) process.on(signal, onSignal);
  const started = performance.now();
  let results;
  try {
    // The same launch sites for a pull request as for a deployment, whose own ones change from day to day.
    await writeSnapshot(
      join(sharedDirectory, LAUNCH_SITES_PATH),
      buildSnapshot(JSON.parse(readFileSync(launchSitesFixturePath, "utf8"))),
    );
    results = await runScenarios(scenarios, {
      jobs,
      runAttempt: (scenario, number) => runInWorker(scenario, number, { sharedDirectory, signal: stop.signal }),
      onAttempt: printAttempt,
      signal: stop.signal,
    });
  } finally {
    clearTimeout(limit);
    removeTemporary(sharedDirectory);
  }
  const millis = Math.round(performance.now() - started);
  const passed = results.every(({ outcome }) => outcome !== "failed");
  mkdirSync(dirname(reportPath), { recursive: true });
  writeFileSync(reportPath, `${JSON.stringify({
    schemaVersion: 2,
    config: toPosix(relative(repositoryRoot, configPath)),
    shard: options.shard,
    jobs,
    millis,
    passed,
    failures: failuresWith(results, "failed"),
    flaky: failuresWith(results, "flaky"),
    scenarios: results,
  }, null, 2)}\n`);

  printMeasurements(results);
  console.log(`Report: ${toPosix(relative(repositoryRoot, reportPath))}`);
  const description = describeResults(results);
  if (passed) console.log(description);
  else console.error(description);
  const summary = summarizeForJob(results);
  if (summary && process.env.GITHUB_STEP_SUMMARY) appendFileSync(process.env.GITHUB_STEP_SUMMARY, summary);
  const part = options.shard ? `, shard ${options.shard.index}/${options.shard.count}` : "";
  console.log(`Browser release gate${part} ${passed ? "passed" : "failed"} in ${(millis / 1_000).toFixed(1)} s, ${jobs} at a time.`);
  for (const signal of Object.keys(EXIT_CODES)) process.off(signal, onSignal);
  if (stoppedBy) return EXIT_CODES[stoppedBy];
  return passed ? 0 : 1;
}

/**
 * One attempt in a process and a browser of its own, whose output comes with the result. The process leads a process
 * group with its browser in it, and has a directory for temporary files; both go with it, however it ended. It ends at once when [signal] aborts.
 */
function runInWorker(scenario, number, { sharedDirectory, signal }) {
  return new Promise((resolve) => {
    const started = performance.now();
    // A short name: Chromium keeps a socket below it, whose whole path must fit in about 100 characters.
    const directory = mkdtempSync(join(tmpdir(), "g-"));
    const child = fork(WORKER, [configPath, "--only", scenario.name], {
      detached: true,
      env: { ...process.env, TMPDIR: directory },
      stdio: ["ignore", "pipe", "pipe", "ipc"],
    });
    const killGroup = () => killProcessGroup(child.pid);
    signal.addEventListener("abort", killGroup);
    let output = "";
    let result;
    for (const stream of [child.stdout, child.stderr]) {
      stream.setEncoding("utf8");
      stream.on("data", (chunk) => { output += chunk; });
    }
    child.on("message", (message) => { result = message; });
    child.on("exit", () => {
      signal.removeEventListener("abort", killGroup);
      killGroup();
    });
    child.on("close", (code, endedBy) => {
      removeTemporary(directory);
      const failures = [signal.aborted ? `stopped: ${signal.reason.message}`
        : `The process of the scenario ended without a result (${endedBy ?? `exit ${code}`})`];
      resolve({
        ...(result ?? { passed: false, failures }),
        millis: Math.round(performance.now() - started),
        output,
      });
    });
    child.send({ attempt: number, sharedDirectory });
  });
}

function killProcessGroup(leader) {
  try {
    process.kill(-leader, "SIGKILL");
  } catch (error) {
    // Nothing of it is left.
    if (error.code !== "ESRCH") throw error;
  }
}

function printAttempt({ name }, attempt, number) {
  const again = number > 1 ? `, attempt ${number}` : "";
  console.log(`\n== ${name}${again}: ${attempt.passed ? "passed" : "failed"} in ${((attempt.millis ?? 0) / 1_000).toFixed(1)} s`);
  process.stdout.write(attempt.output ?? "");
  // The report has every check by itself.
  delete attempt.output;
}

function failuresWith(results, wanted) {
  return results.filter(({ outcome }) => outcome === wanted)
    .flatMap(({ name, attempts }) => attempts.flatMap(({ failures }) => failures).map((failure) => `${name}: ${failure}`));
}

function printMeasurements(results) {
  console.log("");
  const last = results.map(({ attempts }) => attempts.at(-1));
  const start = last.find((attempt) => attempt.details?.startupMillis !== undefined)?.details;
  if (start) {
    console.log(`Startup: ${start.startupMillis} ms`);
    console.log(`Forecast ready: ${start.forecastReadyMillis} ms`);
    console.log(
      `Initial transfer: ${formatBytes(start.initialTransferBytes)} raw, ${formatBytes(start.initialTransferGzipBytes)} gzip` +
        ` (at most ${formatBytes(config.bundle.maximumInitialTransferGzipBytes)})`,
    );
  }
  if (cpuThrottleRate > 1) console.log(`CPU throttled ${cpuThrottleRate}x in the window resize checks`);
  const settled = last.map(({ settledReadings }) => settledReadings).filter(Boolean);
  const total = (key) => settled.reduce((sum, reading) => sum + reading[key], 0);
  console.log(
    `Settled readings: ${total("count")}, ${total("totalMillis")} ms in all, ` +
      `longest ${Math.max(0, ...settled.map(({ longestMillis }) => longestMillis))} ms, ` +
      `${total("unsettled")} still moving after 8 s`,
  );
}
