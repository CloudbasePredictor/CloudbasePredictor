import assert from "node:assert/strict";
import { test } from "node:test";
import {
  comparePairs,
  compareVersions,
  measurePairs,
  median,
  slowdownWarnings,
  summarizeComparison,
} from "./speed-comparison.mjs";

const LIMITS = { relative: 0.1, milliseconds: 50, agreement: 0.8 };
const pairsOf = (...times) => times.map(([base, head]) => ({ base: { start: base }, head: { start: head } }));
const isSuspicious = (...times) => comparePairs(pairsOf(...times), LIMITS)[0].isSuspicious;

/** Answers with the next time of its side; [base] and [head] hold those of all rounds. */
function timesOf(base, head) {
  const left = { base: [...base], head: [...head] };
  return async (side) => ({ start: left[side].shift() });
}

test("the median is the middle value, or the mean of the two middle ones", () => {
  assert.equal(median([9, 1, 5]), 5);
  assert.equal(median([9, 1, 5, 100]), 7);
});

test("the pairs run in the order A-B-B-A", async () => {
  const order = [];
  const samples = await measurePairs(4, async (side) => ({ start: order.push(side) }));
  assert.deepEqual(order, ["base", "head", "head", "base", "base", "head", "head", "base"]);
  assert.deepEqual(samples[1], { head: { start: 3 }, base: { start: 4 } });
});

test("a comparison gives the medians and the median difference within the pairs", () => {
  const [result] = comparePairs(pairsOf([1000, 1010], [2000, 2030], [1100, 1120]), LIMITS);
  assert.deepEqual(result, {
    metric: "start", baseMedian: 1100, headMedian: 1120, difference: 20, relative: 20 / 1100,
    slowerPairs: 3, pairs: 3, isSuspicious: false,
  });
});

test("only a slowdown past both limits in most pairs is suspicious", () => {
  assert.equal(isSuspicious([1000, 1100], [1000, 1100], [1000, 1100], [1000, 1100], [1000, 900]), true);
  // 8 %; then 40 ms; then one pair too few; then faster.
  assert.equal(isSuspicious([1000, 1080], [1000, 1080]), false);
  assert.equal(isSuspicious([100, 140], [100, 140]), false);
  assert.equal(isSuspicious([1000, 1300], [1000, 1300], [1000, 1300], [1000, 900], [1000, 900]), false);
  assert.equal(isSuspicious([1300, 1000], [1300, 1000]), false);
});

test("a single slow run does not make a slowdown", () => {
  assert.equal(isSuspicious([1000, 9000], [1000, 1000], [1000, 1001], [1000, 999]), false);
});

test("a metric that one side does not have is an error that names both", () => {
  assert.throws(() => comparePairs([{ base: {}, head: { start: 1 } }], LIMITS), /base has no time for "start"/u);
  assert.throws(() => comparePairs(pairsOf([1, Number.NaN]), LIMITS), /head has no time for "start"/u);
});

test("without a suspicion there is one round", async () => {
  const { results, rounds } = await compareVersions(2, timesOf([1000, 1000], [1000, 1010]), LIMITS);
  assert.equal(rounds.length, 1);
  assert.equal(results[0].verdict, "ok");
});

test("a second round with as many pairs confirms a slowdown", async () => {
  const measure = timesOf([1000, 1000, 1000, 1000], [1500, 1500, 1300, 1300]);
  const { results, rounds } = await compareVersions(2, measure, LIMITS);
  assert.deepEqual(rounds.map(({ length }) => length), [2, 2]);
  assert.equal(results[0].verdict, "slower");
  assert.equal(results[0].headMedian, 1300);
  assert.deepEqual(slowdownWarnings("Web speed", results), [
    "::warning title=Web speed::start: 1000 ms -> 1300 ms, +300 ms (+30.0 %), slower in 2 of 2 pairs",
  ]);
});

test("a slowdown that the second round does not show is no warning", async () => {
  const { results } = await compareVersions(2, timesOf([1000, 1000, 1000, 1000], [1500, 1500, 1000, 1000]), LIMITS);
  assert.equal(results[0].verdict, "not confirmed");
  assert.deepEqual(slowdownWarnings("Web speed", results), []);
});

test("a metric that only the second round finds slow is no warning", async () => {
  const measure = async (side) => (side === "base" ? { start: 1000, other: 1000 }
    : { start: 1500, other: ++measure.runs > 2 ? 1500 : 1000 });
  measure.runs = 0;
  const { results } = await compareVersions(2, measure, LIMITS);
  assert.deepEqual(results.map(({ metric, verdict }) => [metric, verdict]), [["start", "slower"], ["other", "ok"]]);
});

test("the summary has a row per metric", () => {
  const [result] = comparePairs(pairsOf([1000, 950]), LIMITS);
  assert.match(
    summarizeComparison("Web speed", [{ ...result, verdict: "ok" }]),
    /^### Web speed\n[\s\S]*\| start \| 1000 ms \| 950 ms \| −50 ms \(−5\.0 %\) \| 0\/1 \| ok \|\n/u,
  );
});
