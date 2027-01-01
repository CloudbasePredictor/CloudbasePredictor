import assert from "node:assert/strict";
import { test } from "node:test";
import { coldStartMillis } from "./measure-speed.mjs";

const output = ({ status = "ok", state = "COLD", time = "812" } = {}) => [
  "Starting: Intent { cmp=com.cloudbasepredictor/.MainActivity }", `Status: ${status}`, `LaunchState: ${state}`,
  "Activity: com.cloudbasepredictor/.MainActivity", `TotalTime: ${time}`, "WaitTime: 830", "Complete", "",
].join("\r\n");

test("the time of a cold start is its TotalTime", () => {
  assert.equal(coldStartMillis(output()), 812);
});

test("anything but a finished cold start is an error, not a time", () => {
  for (const answer of [output({ state: "WARM" }), output({ status: "timeout" }), output({ time: "0" }), "Error type 3", ""]) {
    assert.throws(() => coldStartMillis(answer), /no cold start/u);
  }
});
