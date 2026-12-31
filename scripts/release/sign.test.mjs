// Tests sign.sh with stand-ins for the signing tools: its refusals, the versions it picks and that the
// keystore never outlives it. The release rehearsal in CI signs a real APK and bundle with it.

import { test } from "node:test";
import assert from "node:assert/strict";
import { spawnSync } from "node:child_process";
import { chmod, mkdir, mkdtemp, readFile, readdir, rm, writeFile } from "node:fs/promises";
import path from "node:path";
import os from "node:os";
import { fileURLToPath } from "node:url";

const SCRIPT = path.join(path.dirname(fileURLToPath(import.meta.url)), "sign.sh");
const SECRETS = {
  KEYSTORE_BASE64: Buffer.from("the keystore").toString("base64"),
  KEYSTORE_PASSWORD: "store-password",
  KEY_ALIAS: "alias",
};

// Logs its path and arguments and what the keystore holds, copies the input to the signed file, or fails.
const FAKE_TOOL = `#!/usr/bin/env bash
set -euo pipefail
echo "$0 $*" >> "$TOOL_LOG"
[ "$(basename "$0")" != "\${FAIL_TOOL:-}" ] || exit 1
[ -z "\${KEYSTORE_BASE64:-}" ] || echo "the keystore secret reached a tool" >> "$TOOL_LOG"
previous= input= output=
for argument in "$@"; do
  case "$previous" in
    --ks | -keystore) echo "keystore: $(cat "$argument") $(stat -c %a "$argument") $KEY_PASSWORD" >> "$TOOL_LOG" ;;
    --out | -signedjar) output=$argument ;;
  esac
  case "$argument" in *unsigned/*) input=$argument ;; esac
  previous=$argument
done
[ -z "$output" ] || cp "$input" "$output"
`;

async function runSign({ files = ["app.apk", "app.aab"], buildTools = ["36.0.0", "37.0.0", "38.0.0-rc1"], existing, env = {} } = {}) {
  const dir = await mkdtemp(path.join(os.tmpdir(), "sign-"));
  try {
    const directories = { bin: ["jarsigner"] };
    for (const version of buildTools) directories[`sdk/build-tools/${version}`] = ["apksigner", "zipalign"];
    for (const [directory, tools] of Object.entries(directories)) {
      await mkdir(path.join(dir, directory), { recursive: true });
      for (const tool of tools) {
        await writeFile(path.join(dir, directory, tool), FAKE_TOOL);
        await chmod(path.join(dir, directory, tool), 0o755);
      }
    }
    for (const directory of ["unsigned", "signed", "temp"]) await mkdir(path.join(dir, directory));
    for (const file of files) {
      if (!file.startsWith("missing")) await writeFile(path.join(dir, "unsigned", file), `content of ${file}`);
    }
    if (existing) await writeFile(path.join(dir, "signed", existing), "published");
    const log = path.join(dir, "log");
    await writeFile(log, "");
    const result = spawnSync(
      "bash",
      [SCRIPT, path.join(dir, "signed"), ...files.map((file) => path.join(dir, "unsigned", file))],
      {
        encoding: "utf8",
        env: {
          PATH: `${path.join(dir, "bin")}${path.delimiter}${process.env.PATH}`,
          ANDROID_HOME: path.join(dir, "sdk"),
          RUNNER_TEMP: path.join(dir, "temp"),
          TOOL_LOG: log,
          ...SECRETS,
          ...env,
        },
      },
    );
    return {
      exitCode: result.status,
      output: `${result.stdout}${result.stderr}`,
      log: await readFile(log, "utf8"),
      signed: (await readdir(path.join(dir, "signed"))).sort(),
      leftovers: await readdir(path.join(dir, "temp")),
    };
  } finally {
    await rm(dir, { recursive: true, force: true });
  }
}

test("signs under the same names with the newest stable tools and removes the keystore", async () => {
  const { exitCode, output, log, signed, leftovers } = await runSign();

  assert.equal(exitCode, 0, output);
  assert.deepEqual(signed, ["app.aab", "app.apk"]);
  assert.match(log, /build-tools\/37\.0\.0\/apksigner sign /u);
  assert.match(log, /build-tools\/37\.0\.0\/zipalign -c -P 16 4 .*signed\/app\.apk/u);
  // Both tools read the decoded, private keystore, and the key password falls back to the store's.
  assert.equal(log.match(/^keystore: the keystore 600 store-password$/gmu)?.length, 2, log);
  assert.doesNotMatch(log, /keystore secret reached/u);
  assert.doesNotMatch(log, /^\/.*store-password/mu);
  assert.deepEqual(leftovers, []);
});

test("a key password of its own is used", async () => {
  const { exitCode, output, log } = await runSign({ env: { KEY_PASSWORD: "key-password" } });

  assert.equal(exitCode, 0, output);
  assert.match(log, /^keystore: the keystore 600 key-password$/mu);
});

for (const name of Object.keys(SECRETS)) {
  test(`an empty ${name} is refused before anything is signed`, async () => {
    const { exitCode, output, log, signed } = await runSign({ env: { [name]: "" } });

    assert.equal(exitCode, 1);
    assert.match(output, new RegExp(`Missing signing secret::${name} is empty`, "u"));
    assert.equal(log, "");
    assert.deepEqual(signed, []);
  });
}

for (const tool of ["apksigner", "jarsigner", "zipalign"]) {
  test(`a failure of ${tool} fails the signing and still removes the keystore`, async () => {
    const { exitCode, leftovers } = await runSign({ env: { FAIL_TOOL: tool } });

    assert.equal(exitCode, 1);
    assert.deepEqual(leftovers, []);
  });
}

test("a file that is already signed is not replaced", async () => {
  const { exitCode, output, log } = await runSign({ existing: "app.aab" });

  assert.equal(exitCode, 1);
  assert.match(output, /already has app\.aab/u);
  assert.equal(log, "");
});

test("missing files and other file types are refused", async () => {
  assert.match((await runSign({ files: ["app.apk", "missing.aab"] })).output, /missing\.aab is missing or empty/u);
  const other = await runSign({ files: ["app.apk", "mapping.txt"] });
  assert.equal(other.exitCode, 2);
  assert.equal(other.log, "");
  assert.equal((await runSign({ files: [] })).exitCode, 2);
});
