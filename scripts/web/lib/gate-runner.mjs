// How the browser gate chooses its scenarios, divides them into shards, runs them side by side, tries a failed one
// again and tells what happened. Nothing here knows the browser: check-browser-release.mjs gives runScenarios the way
// to run one.

/** How often a scenario runs before it counts as failed. */
export const MAXIMUM_ATTEMPTS = 2;
// What a scenario without `seconds` counts for in a shard: about the average.
const DEFAULT_SECONDS = 25;

const USAGE = "Usage: check-browser-release.mjs [CONFIG] [--only NAME[,NAME...]] [--list] [--jobs N] [--shard I/N]";

/** The options of the command line; anything it does not know is an error with the usage. */
export function parseGateArguments(argv) {
  const options = { configPath: undefined, only: [], list: false, jobs: undefined, shard: undefined };
  const rest = [...argv];
  const valueOf = (option) => {
    const value = rest.shift();
    if (value === undefined || value.startsWith("--")) throw new Error(`${option} needs a value.\n${USAGE}`);
    return value;
  };
  while (rest.length > 0) {
    const argument = rest.shift();
    if (argument === "--list") {
      options.list = true;
    } else if (argument === "--only") {
      const names = valueOf("--only").split(",").map((name) => name.trim()).filter(Boolean);
      if (names.length === 0) throw new Error(`--only needs a value.\n${USAGE}`);
      options.only.push(...names);
    } else if (argument === "--jobs") {
      options.jobs = parseJobs(valueOf("--jobs"), "--jobs");
    } else if (argument === "--shard") {
      options.shard = parseShard(valueOf("--shard"));
    } else if (!argument.startsWith("-") && options.configPath === undefined) {
      options.configPath = argument;
    } else {
      throw new Error(`Unknown argument: ${argument}\n${USAGE}`);
    }
  }
  return options;
}

/** The number of scenarios at a time that [value] of [source] asks for. */
export function parseJobs(value, source) {
  const jobs = Number(value);
  if (!Number.isInteger(jobs) || jobs < 1) throw new Error(`${source} must be a whole number of at least 1, not ${value}`);
  return jobs;
}

/** Shard "1/2" is the first of two. */
function parseShard(value) {
  const [, index, count] = (/^(\d+)\/(\d+)$/u.exec(value) ?? []).map(Number);
  if (!(index >= 1 && index <= count)) throw new Error(`--shard must be like 1/2, not ${value}.\n${USAGE}`);
  return { index, count };
}

/** The scenarios of [all] that [names] ask for, in the order of [all]; all of them without names. */
export function selectScenarios(all, names) {
  const known = new Set(all.map(({ name }) => name));
  const unknown = names.filter((name) => !known.has(name));
  if (unknown.length > 0) {
    throw new Error(`Unknown scenario: ${unknown.join(", ")}. The scenarios are:\n${[...known].join("\n")}`);
  }
  return names.length === 0 ? [...all] : all.filter(({ name }) => names.includes(name));
}

/**
 * The part of [scenarios] that shard [index] of [count] runs, in their order. The longest go first, each to the shard with
 * the least to do so far, so the shards take about equally long and every scenario is in exactly one of them.
 */
export function selectShard(scenarios, { index, count }) {
  const secondsOf = ({ seconds }) => seconds ?? DEFAULT_SECONDS;
  const shards = Array.from({ length: count }, () => ({ seconds: 0, scenarios: new Set() }));
  for (const scenario of [...scenarios].sort((first, second) => secondsOf(second) - secondsOf(first))) {
    const shard = shards.reduce((least, one) => (one.seconds < least.seconds ? one : least));
    shard.seconds += secondsOf(scenario);
    shard.scenarios.add(scenario);
  }
  return scenarios.filter((scenario) => shards[index - 1].scenarios.has(scenario));
}

/**
 * Runs [scenarios], at most [jobs] at a time: first each that measures time ("alone") by itself, then the others,
 * the longest first, so that none of the long ones is left for the end. [runAttempt] runs one and gives
 * { passed, ... }; what it throws is a failed attempt. A failed scenario runs once more after all the others.
 * [onAttempt] hears of each attempt as it ends. Once [signal] aborts, no attempt starts, and a scenario that never ran
 * is a failed one that tells the reason. The results are in the order of [scenarios].
 */
export async function runScenarios(scenarios, { jobs, runAttempt, onAttempt = () => {}, signal }) {
  const attempts = new Map(scenarios.map(({ name }) => [name, []]));
  const run = async (scenario) => {
    const done = attempts.get(scenario.name);
    const number = done.length + 1;
    let attempt;
    try {
      attempt = await runAttempt(scenario, number);
    } catch (error) {
      attempt = { passed: false, failures: [error instanceof Error ? error.message : String(error)] };
    }
    done.push(attempt);
    onAttempt(scenario, attempt, number);
  };
  const runAll = async (group) => {
    const queue = [
      ...group.filter(({ alone }) => alone),
      ...group.filter(({ alone }) => !alone).sort((first, second) => (second.seconds ?? 0) - (first.seconds ?? 0)),
    ];
    while (queue[0]?.alone && !signal?.aborted) await run(queue.shift());
    const work = async () => {
      while (queue.length > 0 && !signal?.aborted) await run(queue.shift());
    };
    await Promise.all(Array.from({ length: Math.min(jobs, queue.length) }, work));
  };
  const isPassed = ({ name }) => attempts.get(name).at(-1)?.passed === true;
  for (let number = 1; number <= MAXIMUM_ATTEMPTS; number++) await runAll(scenarios.filter((one) => !isPassed(one)));
  for (const done of attempts.values()) {
    if (done.length === 0) done.push({ passed: false, notRun: true, failures: [`not run: ${signal.reason.message}`] });
  }
  return scenarios.map(({ name }) => ({ name, outcome: outcomeOf(attempts.get(name)), attempts: attempts.get(name) }));
}

/** "passed" at the first attempt, "flaky" at a later one, or "failed". */
export function outcomeOf(attempts) {
  if (attempts.at(-1)?.passed !== true) return "failed";
  return attempts.length === 1 ? "passed" : "flaky";
}

/** The end of the output: every failed scenario and every flaky one, by name and with all that failed. */
export function describeResults(results) {
  const lines = [];
  for (const { name, outcome, attempts } of results) {
    if (outcome === "flaky") {
      lines.push(`FLAKY scenario ${name}: failed at first, passed when it ran again`);
      lines.push(...failuresOf(attempts[0]).map((failure) => `  - ${failure}`));
    }
  }
  for (const { name, outcome, attempts } of results) {
    if (outcome !== "failed") continue;
    if (attempts[0]?.notRun) {
      lines.push(`FAILED scenario ${name}: ${attempts[0].failures[0]}`);
      continue;
    }
    lines.push(`FAILED scenario ${name}: failed ${attempts.length === 1 ? "once" : `${attempts.length} times`}`);
    attempts.forEach((attempt, index) => {
      lines.push(...failuresOf(attempt).map((failure) => `  - attempt ${index + 1}: ${failure}`));
    });
  }
  const count = (wanted) => results.filter(({ outcome }) => outcome === wanted).length;
  lines.push(`${results.length} scenarios: ${count("passed")} passed, ${count("flaky")} flaky, ${count("failed")} failed`);
  return lines.join("\n");
}

/** The same for the summary of a GitHub job, in Markdown; empty when every scenario passed at once. */
export function summarizeForJob(results) {
  const notable = results.filter(({ outcome }) => outcome !== "passed");
  const timing = results.find(({ name }) => name === "first-start")?.attempts.at(-1)?.details;
  const measurements = [];
  if (Number.isFinite(timing?.startupMillis)) measurements.push(`- Web startup: ${timing.startupMillis} ms`);
  if (Number.isFinite(timing?.forecastReadyMillis)) {
    measurements.push(`- Web forecast ready: ${timing.forecastReadyMillis} ms`);
  }
  if (notable.length === 0 && measurements.length === 0) return "";
  const lines = ["### Browser release gate", ""];
  if (measurements.length > 0) lines.push(...measurements, "");
  for (const { name, outcome, attempts } of notable) {
    const title = outcome === "flaky" ? "flaky: failed at first, passed when it ran again" : "failed";
    lines.push(`- \`${name}\` ${title}`);
    const failures = new Set(attempts.filter(({ passed }) => !passed).flatMap(failuresOf));
    lines.push(...[...failures].map((failure) => `  - ${escapeMarkdown(shorten(failure))}`));
  }
  if (notable.length > 0) {
    lines.push("", "Run one alone with `node scripts/web/check-browser-release.mjs --only <name>`.");
  }
  return `${lines.join("\n")}\n`;
}

function failuresOf(attempt) {
  return attempt.failures?.length > 0 ? attempt.failures : ["failed without a message"];
}

function shorten(text) {
  const line = text.replace(/\s+/gu, " ");
  return line.length > 300 ? `${line.slice(0, 300)}…` : line;
}

function escapeMarkdown(text) {
  return text.replace(/[\\`*_<>[\]|]/gu, "\\$&");
}
