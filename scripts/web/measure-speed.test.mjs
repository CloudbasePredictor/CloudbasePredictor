import assert from "node:assert/strict";
import { spawnSync } from "node:child_process";
import { mkdtempSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { test } from "node:test";
import { fileURLToPath } from "node:url";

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
