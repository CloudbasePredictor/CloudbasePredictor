#!/usr/bin/env node

// The browser release gate: runs every scenario of scenarios/index.mjs against the production distribution, each in
// a browser of its own. See docs/web-release-gates.md. Without arguments it is the full gate.
//   --only NAME[,NAME...]  these scenarios alone
//   --list                 the names of the scenarios
//   --jobs N               so many at a time (also WEB_GATE_JOBS)
//   --shard I/N            the I-th of N parts that take about equally long; together they are the full gate

import { parseGateArguments } from "./lib/gate-runner.mjs";

let options;
try {
  options = parseGateArguments(process.argv.slice(2));
} catch (error) {
  console.error(error.message);
  process.exit(2);
}
// Loaded only now: the modules below read the configuration that the arguments name.
const { runGate } = await import("./lib/gate.mjs");
process.exitCode = await runGate(options);
