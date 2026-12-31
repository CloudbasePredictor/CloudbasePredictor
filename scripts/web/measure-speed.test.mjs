import assert from "node:assert/strict";
import { spawnSync } from "node:child_process";
import { mkdtempSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join, resolve } from "node:path";
import { test } from "node:test";
import { fileURLToPath } from "node:url";
import { parseSpeedArguments } from "./measure-speed.mjs";

const SIDES = ["--base", "a", "--head", "b"];

test("the two distributions are enough", () => {
  const { report, ...options } = parseSpeedArguments(SIDES);
  assert.deepEqual(options, { base: resolve("a"), head: resolve("b"), pairs: 6, delayHeadMillis: 0 });
  assert.match(report, /webApp\/build\/reports\/web-speed\.json$/u);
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

test("a directory without a distribution fails and names the side", () => {
  const directory = mkdtempSync(join(tmpdir(), "measure-speed-test-"));
  try {
    const { status, stdout } = spawnSync(process.execPath, [
      fileURLToPath(new URL("measure-speed.mjs", import.meta.url)),
      "--base", directory, "--head", directory, "--report", join(directory, "report.json"),
    ], { encoding: "utf8" });
    assert.equal(status, 1);
    assert.match(stdout, /::error title=Web speed::base: no index\.html/u);
  } finally {
    rmSync(directory, { recursive: true, force: true });
  }
});
