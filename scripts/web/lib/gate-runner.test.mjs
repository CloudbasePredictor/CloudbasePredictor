import assert from "node:assert/strict";
import { readFileSync, readdirSync } from "node:fs";
import { test } from "node:test";
import { SCENARIOS } from "../scenarios/index.mjs";
import {
  describeResults,
  outcomeOf,
  parseGateArguments,
  parseJobs,
  runScenarios,
  selectScenarios,
  selectShard,
  summarizeForJob,
} from "./gate-runner.mjs";

const PASSED = Object.freeze({ passed: true, failures: [] });
const failedWith = (...failures) => ({ passed: false, failures });

test("without arguments the gate runs everything", () => {
  assert.deepEqual(parseGateArguments([]), { configPath: undefined, only: [], list: false, jobs: undefined, shard: undefined });
});

test("the arguments name a configuration, scenarios and the number at a time", () => {
  assert.deepEqual(
    parseGateArguments(["other.json", "--only", "touch, foehn", "--only", "panes", "--jobs", "2", "--list", "--shard", "2/3"]),
    { configPath: "other.json", only: ["touch", "foehn", "panes"], list: true, jobs: 2, shard: { index: 2, count: 3 } },
  );
});

test("a mistake in the arguments is an error, not a full run", () => {
  for (const argv of [["--onyl", "touch"], ["--only"], ["--only", "--list"], ["--only", ","], ["--jobs", "0"], ["a", "b"],
    ["--shard", "0/2"], ["--shard", "3/2"], ["--shard", "1"], ["--shard", "1/0"]]) {
    assert.throws(() => parseGateArguments(argv), argv.join(" "));
  }
  assert.throws(() => parseJobs("two", "WEB_GATE_JOBS"), /WEB_GATE_JOBS/);
});

test("scenarios are chosen by name, and an unknown name lists the known ones", () => {
  const all = [{ name: "a" }, { name: "b" }, { name: "c" }];
  assert.deepEqual(selectScenarios(all, []), all);
  assert.deepEqual(selectScenarios(all, ["c", "a"]), [{ name: "a" }, { name: "c" }]);
  assert.throws(() => selectScenarios(all, ["a", "d"]), /Unknown scenario: d\.[\s\S]*a\nb\nc/);
});

test("the shards of the gate run every scenario exactly once and take about equally long", () => {
  const longest = Math.max(...SCENARIOS.map(({ seconds }) => seconds));
  for (const count of [1, 2, 3]) {
    const shards = Array.from({ length: count }, (_, at) => selectShard(SCENARIOS, { index: at + 1, count }));
    assert.deepEqual(shards.flat().map(({ name }) => name).sort(), SCENARIOS.map(({ name }) => name).sort());
    const totals = shards.map((shard) => shard.reduce((sum, { seconds }) => sum + seconds, 0));
    assert.ok(Math.max(...totals) - Math.min(...totals) <= longest / 4, totals.join(", "));
  }
});

test("a shard keeps the order, and a scenario of unknown length counts as an average one", () => {
  const all = [{ name: "new" }, { name: "short", seconds: 5 }, { name: "long", seconds: 60 }, { name: "middle", seconds: 30 }];
  const names = (index) => selectShard(all, { index, count: 2 }).map(({ name }) => name);
  assert.deepEqual([names(1), names(2)], [["long"], ["new", "short", "middle"]]);
});

test("the scenarios of the gate have names of their own", () => {
  const names = SCENARIOS.map(({ name }) => name);
  assert.equal(new Set(names).size, names.length);
  for (const { name, seconds, run } of SCENARIOS) {
    assert.match(name, /^[a-z0-9]+(?:-[a-z0-9]+)*$/);
    assert.ok(seconds > 0 && typeof run === "function", name);
  }
});

test("every file of scenarios/ is a scenario of index.mjs", () => {
  const directory = new URL("../scenarios/", import.meta.url);
  const files = readdirSync(directory).filter((file) => file !== "index.mjs").sort();
  const index = readFileSync(new URL("index.mjs", directory), "utf8");
  const imports = [...index.matchAll(/^import \{([^}]+)\} from "\.\/([^"]+)";$/gmu)];
  assert.deepEqual(imports.map(([, , file]) => file).sort(), files);
  // An import that no scenario calls would run nothing.
  for (const name of imports.flatMap(([, names]) => names.split(",").map((one) => one.trim()))) {
    assert.ok(index.includes(`${name}(`), name);
  }
});

test("a scenario that measures time runs by itself, the others side by side with the longest first", async () => {
  const running = new Set();
  const started = [];
  let most = 0;
  const results = await runScenarios([
    { name: "short", seconds: 1 },
    { name: "long", seconds: 9 },
    { name: "timed", seconds: 1, alone: true },
    { name: "middle", seconds: 5 },
  ], {
    jobs: 2,
    runAttempt: async ({ name }) => {
      started.push(name);
      running.add(name);
      most = Math.max(most, running.size);
      if (name === "timed") assert.equal(running.size, 1);
      await new Promise((resolve) => setTimeout(resolve, 5));
      if (name === "timed") assert.equal(running.size, 1);
      running.delete(name);
      return PASSED;
    },
  });
  assert.deepEqual(started, ["timed", "long", "middle", "short"]);
  assert.equal(most, 2);
  assert.deepEqual(results.map(({ name }) => name), ["short", "long", "timed", "middle"]);
});

test("a failed scenario does not stop the others and runs once more after them", async () => {
  const started = [];
  const heard = [];
  const results = await runScenarios([{ name: "broken" }, { name: "flaky" }, { name: "good" }], {
    jobs: 1,
    runAttempt: async ({ name }, number) => {
      started.push(`${name} ${number}`);
      if (name === "broken") throw new Error("no browser");
      return name === "flaky" && number === 1 ? failedWith("late") : PASSED;
    },
    onAttempt: ({ name }, { passed }, number) => heard.push(`${name} ${number} ${passed}`),
  });
  assert.deepEqual(started, ["broken 1", "flaky 1", "good 1", "broken 2", "flaky 2"]);
  assert.deepEqual(heard, ["broken 1 false", "flaky 1 false", "good 1 true", "broken 2 false", "flaky 2 true"]);
  assert.deepEqual(results.map(({ outcome }) => outcome), ["failed", "flaky", "passed"]);
  assert.deepEqual(results[0].attempts.map(({ failures }) => failures), [["no browser"], ["no browser"]]);
});

test("once the gate stops, what did not run has failed and nothing runs again", async () => {
  const stop = new AbortController();
  const started = [];
  const results = await runScenarios([{ name: "done" }, { name: "cut" }, { name: "late" }], {
    jobs: 1,
    signal: stop.signal,
    runAttempt: async ({ name }) => {
      started.push(name);
      if (name === "done") return PASSED;
      stop.abort(new Error("limit"));
      return failedWith("stopped: limit");
    },
  });
  assert.deepEqual(started, ["done", "cut"]);
  assert.deepEqual(results.map(({ outcome }) => outcome), ["passed", "failed", "failed"]);
  assert.equal(describeResults(results), [
    "FAILED scenario cut: failed once",
    "  - attempt 1: stopped: limit",
    "FAILED scenario late: not run: limit",
    "3 scenarios: 1 passed, 0 flaky, 2 failed",
  ].join("\n"));
  assert.match(summarizeForJob(results), /- `late` failed\n {2}- not run: limit/);
});

test("only a pass at the first attempt counts as passed", () => {
  assert.equal(outcomeOf([PASSED]), "passed");
  assert.equal(outcomeOf([failedWith("a"), PASSED]), "flaky");
  assert.equal(outcomeOf([failedWith("a"), failedWith("a")]), "failed");
  assert.equal(outcomeOf([]), "failed");
});

const RESULTS = [
  { name: "good", outcome: "passed", attempts: [PASSED] },
  { name: "shaky", outcome: "flaky", attempts: [failedWith("late | <map>"), PASSED] },
  { name: "broken", outcome: "failed", attempts: [failedWith("first", "second"), failedWith()] },
];

test("the end of the output names every failure and every flaky scenario", () => {
  assert.equal(describeResults(RESULTS), [
    "FLAKY scenario shaky: failed at first, passed when it ran again",
    "  - late | <map>",
    "FAILED scenario broken: failed 2 times",
    "  - attempt 1: first",
    "  - attempt 1: second",
    "  - attempt 2: failed without a message",
    "3 scenarios: 1 passed, 1 flaky, 1 failed",
  ].join("\n"));
});

test("the job summary reports failures and retries, and is empty for a passing run without timings", () => {
  const summary = summarizeForJob(RESULTS);
  assert.match(summary, /- `shaky` flaky: failed at first, passed when it ran again\n {2}- late \\\| \\<map\\>/);
  assert.match(summary, /- `broken` failed\n {2}- first\n {2}- second\n {2}- failed without a message/);
  assert.doesNotMatch(summary, /good/);
  assert.equal(summarizeForJob(RESULTS.slice(0, 1)), "");
});

test("the job summary reports the available web timings even on a passing run", () => {
  const firstStart = (details) => ({
    name: "first-start", outcome: "passed", attempts: [{ ...PASSED, details }],
  });
  const summary = summarizeForJob([firstStart({ startupMillis: 0, forecastReadyMillis: 820 })]);
  assert.match(summary, /Web startup: 0 ms/);
  assert.match(summary, /Web forecast ready: 820 ms/);
  assert.doesNotMatch(summarizeForJob([firstStart({ startupMillis: 120 })]), /Web forecast ready/);
  assert.equal(summarizeForJob([firstStart(undefined)]), "");
});
