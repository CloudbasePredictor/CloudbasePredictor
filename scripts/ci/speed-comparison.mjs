// Compares the speed of two versions, base and head, from times measured in turns. Nothing here knows what is
// measured: the caller gives a function that runs one version once and answers with its times in milliseconds.

/**
 * A metric is suspicious when the median slowdown passes both limits and enough of the pairs agree. These are the
 * only limits. In 20 comparisons of a web version with itself, 7 of 480 first rounds passed them, in either direction;
 * the second round makes a false warning rarer still.
 */
export const SLOWDOWN_LIMITS = Object.freeze({
  /** Of the base median: 0.05 is 5 %. */
  relative: 0.05,
  milliseconds: 25,
  /** The part of the pairs in which head was slower. */
  agreement: 0.8,
});

export function median(values) {
  const sorted = [...values].sort((first, second) => first - second);
  const middle = sorted.length >> 1;
  return sorted.length % 2 === 1 ? sorted[middle] : (sorted[middle - 1] + sorted[middle]) / 2;
}

/** Measures [pairs] pairs in the order A-B-B-A, so that a runner that gets slower or faster favors neither side. */
export async function measurePairs(pairs, measure) {
  const samples = [];
  for (let pair = 0; pair < pairs; pair++) {
    const sample = {};
    for (const side of pair % 2 === 0 ? ["base", "head"] : ["head", "base"]) sample[side] = await measure(side);
    samples.push(sample);
  }
  return samples;
}

/** Each metric of [samples] with its medians, the median difference within the pairs and whether it is suspicious. */
export function comparePairs(samples, limits = SLOWDOWN_LIMITS) {
  const metrics = new Set(samples.flatMap(({ base, head }) => [...Object.keys(base), ...Object.keys(head)]));
  return [...metrics].map((metric) => {
    const [base, head] = ["base", "head"].map((side) => samples.map((sample) => {
      const value = sample[side][metric];
      if (!(Number.isFinite(value) && value > 0)) throw new Error(`${side} has no time for "${metric}": ${value}`);
      return value;
    }));
    const differences = head.map((value, pair) => value - base[pair]);
    const baseMedian = median(base);
    const difference = median(differences);
    const slowerPairs = differences.filter((value) => value > 0).length;
    return {
      metric,
      baseMedian,
      headMedian: median(head),
      difference,
      relative: difference / baseMedian,
      slowerPairs,
      pairs: samples.length,
      isSuspicious: difference >= limits.milliseconds && difference >= limits.relative * baseMedian &&
        slowerPairs >= limits.agreement * samples.length,
    };
  });
}

/**
 * Compares the versions, and once more with as many new pairs when a metric is suspicious. Such a metric is "slower"
 * only when the second round alone finds it suspicious too, else "not confirmed"; it then shows the numbers of that round.
 */
export async function compareVersions(pairs, measure, limits = SLOWDOWN_LIMITS) {
  const rounds = [await measurePairs(pairs, measure)];
  let results = comparePairs(rounds[0], limits).map((result) => ({ ...result, verdict: "ok" }));
  if (results.some(({ isSuspicious }) => isSuspicious)) {
    rounds.push(await measurePairs(pairs, measure));
    const again = new Map(comparePairs(rounds[1], limits).map((result) => [result.metric, result]));
    results = results.map((result) => {
      if (!result.isSuspicious) return result;
      const second = again.get(result.metric);
      if (second === undefined) throw new Error(`The second round has no "${result.metric}"`);
      return { ...second, verdict: second.isSuspicious ? "slower" : "not confirmed" };
    });
  }
  return { results, rounds };
}

const milliseconds = (value) => `${Math.round(value)} ms`;
const signed = (value, format) => `${value < 0 ? "−" : "+"}${format(Math.abs(value))}`;
const change = ({ difference, relative }) =>
  `${signed(difference, milliseconds)} (${signed(relative * 100, (value) => value.toFixed(1))} %)`;

/** The table for the job summary, in Markdown. */
export function summarizeComparison(title, results) {
  return [
    `### ${title}`,
    "",
    "| Metric | Base median | Head median | Difference | Slower pairs | Verdict |",
    "|---|---:|---:|---:|---:|---|",
    ...results.map((result) => `| ${result.metric} | ${milliseconds(result.baseMedian)} | ` +
      `${milliseconds(result.headMedian)} | ${change(result)} | ${result.slowerPairs}/${result.pairs} | ` +
      `${result.verdict === "slower" ? "**slower**" : result.verdict} |`),
    "",
    "The difference is the median within the pairs. A metric with another verdict than ok was measured twice; " +
      "its numbers are those of the second round.",
    "",
  ].join("\n");
}

/** A warning of GitHub Actions for each confirmed slowdown. */
export function slowdownWarnings(title, results) {
  return results.filter(({ verdict }) => verdict === "slower").map((result) =>
    `::warning title=${title}::${result.metric}: ${milliseconds(result.baseMedian)} -> ` +
      `${milliseconds(result.headMedian)}, ${change(result)}, slower in ${result.slowerPairs} of ${result.pairs} pairs`);
}
