import assert from "node:assert/strict";
import { resolve } from "node:path";
import { test } from "node:test";
import { parseSpeedArguments } from "./speed-check.mjs";

const SIDES = ["--base", "a", "--head", "b"];

test("the two versions are enough", () => {
  const { report, ...options } = parseSpeedArguments(SIDES, "default.json");
  assert.deepEqual(options, { base: resolve("a"), head: resolve("b"), pairs: 6, delayHeadMillis: 0 });
  assert.equal(report, resolve("default.json"));
});

test("the pairs, the report and the delay of the self-test can be chosen", () => {
  const options = parseSpeedArguments([...SIDES, "--pairs", "2", "--report", "/tmp/speed.json", "--delay-head", "300"]);
  assert.deepEqual([options.pairs, options.report, options.delayHeadMillis], [2, "/tmp/speed.json", 300]);
});

test("a mistake in the arguments is an error, not a measurement", () => {
  for (const argv of [[], ["--base", "a"], ["--head", "b"], [...SIDES, "--pairs", "0"], [...SIDES, "--pairs", "two"],
    [...SIDES, "--delay-head", "1.5"], [...SIDES, "--delay-head"], [...SIDES, "--dealy-head", "300"], [...SIDES, "more"]]) {
    assert.throws(() => parseSpeedArguments(argv), argv.join(" "));
  }
});
