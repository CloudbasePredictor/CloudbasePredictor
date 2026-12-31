// Tests release-state.sh with a stand-in for gh that prints a canned list of releases.

import { test } from "node:test";
import assert from "node:assert/strict";
import { spawnSync } from "node:child_process";
import { mkdtemp, rm, symlink, writeFile } from "node:fs/promises";
import path from "node:path";
import os from "node:os";
import { fileURLToPath } from "node:url";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const SCRIPT = path.join(__dirname, "release-state.sh");
const FAKE_TOOL = path.join(__dirname, "fixtures", "fake-signing-tool.sh");
const FILES = ["app_x86.apk", "app_x86_64.apk", "app.aab", "app_mapping.txt"];

function release({ tag = "v1.2.0", draft = false, files = FILES, state = "uploaded" } = {}) {
  return { tag_name: tag, draft, assets: files.map((name) => ({ name, state })) };
}

/** Runs release-state.sh for v1.2.0 and FILES; `pages` are the pages of releases that GitHub returns. */
async function runState(pages, { ghExit = 0 } = {}) {
  const dir = await mkdtemp(path.join(os.tmpdir(), "release-state-"));
  try {
    await symlink(FAKE_TOOL, path.join(dir, "gh"));
    await writeFile(path.join(dir, "gh.out"), JSON.stringify(pages));
    const result = spawnSync("bash", [SCRIPT, "v1.2.0", ...FILES], {
      encoding: "utf8",
      env: {
        PATH: `${dir}${path.delimiter}${process.env.PATH}`,
        GITHUB_REPOSITORY: "owner/repository",
        FAKE_GH_OUTPUT: path.join(dir, "gh.out"),
        FAKE_GH_EXIT: String(ghExit),
      },
    });
    return { exitCode: result.status, state: result.stdout.trim(), errors: result.stderr };
  } finally {
    await rm(dir, { recursive: true, force: true });
  }
}

test("a tag without a release is absent, whatever other tags have", async () => {
  assert.deepEqual(await runState([[]]), { exitCode: 0, state: "absent", errors: "" });
  const others = [[release({ tag: "v1.1.0" })], [release({ tag: "v1.2.0-rc1", draft: true })]];
  assert.equal((await runState(others)).state, "absent");
});

test("a published release with all files is found on any page, in any order of its files", async () => {
  const pages = [[release({ tag: "v1.3.0" })], [release({ files: [...FILES].reverse() })]];
  assert.deepEqual(await runState(pages), { exitCode: 0, state: "published", errors: "" });
});

test("a draft is refused and says what to do", async () => {
  const { exitCode, state, errors } = await runState([[release({ draft: true })]]);
  assert.equal(exitCode, 1);
  assert.equal(state, "");
  assert.match(errors, /Delete the draft \(not the tag\) and re-run the failed job/u);
});

test("a published release with missing, extra or half-uploaded files is refused", async () => {
  for (const changed of [{ files: FILES.slice(1) }, { files: [...FILES, "other.apk"] }, { state: "starter" }]) {
    const { exitCode, state, errors } = await runState([[release(changed)]]);
    assert.equal(exitCode, 1);
    assert.equal(state, "");
    assert.match(errors, /does not have exactly the files of this build/u);
  }
});

test("a failed request is not taken for a missing release", async () => {
  const { exitCode, state } = await runState([[]], { ghExit: 1 });
  assert.notEqual(exitCode, 0);
  assert.equal(state, "");
});
