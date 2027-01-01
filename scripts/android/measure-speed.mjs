#!/usr/bin/env node

// Compares the cold start of two release APKs on the running emulator, in turns. Both must have the same ABI; a turn
// installs its APK anew, so nothing of the other one is left. A slowdown is a warning (exit code 0); the code is 1 only
// when it could not measure. See "Speed" in docs/ci.md; the arguments are those of scripts/ci/speed-check.mjs.
//
// Emulators only: it uninstalls the app and turns the network off while it measures, so no request goes out.
// --delay-head stops the process of head for so long as soon as it exists, which needs adb root.

import { execFile } from "node:child_process";
import { existsSync } from "node:fs";
import { fileURLToPath, pathToFileURL } from "node:url";
import { promisify } from "node:util";
import { parseSpeedArguments, reportResults, runSpeedCheck, writeSamples } from "../ci/speed-check.mjs";
import { compareVersions, median } from "../ci/speed-comparison.mjs";

const TITLE = "Android speed";
const REPORT = fileURLToPath(new URL("../../app/build/reports/android-speed.json", import.meta.url));
const PACKAGE = "com.cloudbasepredictor";
const METRIC = "Cold start";
// The first starts after an installation create the files of the app.
const WARM_UP_STARTS = 2;
const STARTS = 5;
const ADB_TIMEOUT_MILLIS = 180_000;

const adb = async (...args) => (await promisify(execFile)("adb", args, { timeout: ADB_TIMEOUT_MILLIS })).stdout;
const shell = (command) => adb("shell", command);
const pause = (millis) => new Promise((done) => setTimeout(done, millis));

/** The TotalTime in the output of `am start -W`: from the start of the process to the first frame of the app. */
export function coldStartMillis(output) {
  const value = (name) => new RegExp(`^${name}:\\s*(\\S+)\\s*$`, "mu").exec(output)?.[1];
  const time = Number(value("TotalTime"));
  if (value("Status") !== "ok" || value("LaunchState") !== "COLD" || !(time > 0)) {
    throw new Error(`no cold start: ${output.trim()}`);
  }
  return time;
}

async function startOnce(delayMillis) {
  await shell(`am force-stop ${PACKAGE}`);
  await pause(1_000);
  const start = `am start -W -n ${PACKAGE}/.MainActivity`;
  const output = await shell(delayMillis === 0 ? start : `${start} & until pid=$(pidof ${PACKAGE}); do :; done; ` +
    `kill -STOP $pid; sleep ${delayMillis / 1_000}; kill -CONT $pid; wait`);
  const time = coldStartMillis(output);
  // What the app still loads after its first frame.
  await pause(1_000);
  if ((await shell(`pidof ${PACKAGE} || true`)).trim() === "") throw new Error("the app died after its start");
  return time;
}

/** One turn: the median of several starts of a new installation, compiled as a whole so that no start is interpreted. */
async function measureTurn(apk, delayMillis) {
  await adb("uninstall", PACKAGE).catch(() => {});
  // An installation over the other version would keep its files.
  if ((await shell(`pm path ${PACKAGE} || true`)).trim() !== "") throw new Error("the previous app is still installed");
  // An incremental installation would load parts of the APK from this machine during the starts.
  await adb("install", "--no-incremental", apk);
  const compiled = await shell(`cmd package compile -m speed -f ${PACKAGE}`);
  if (!compiled.includes("Success")) throw new Error(`the app was not compiled: ${compiled.trim()}`);
  const times = [];
  for (let start = 0; start < WARM_UP_STARTS + STARTS; start++) times.push(await startOnce(delayMillis));
  return times.slice(WARM_UP_STARTS);
}

async function main() {
  const options = parseSpeedArguments(process.argv.slice(2), REPORT);
  for (const side of ["base", "head"]) if (!existsSync(options[side])) throw new Error(`${side}: no APK ${options[side]}`);
  if ((await shell("getprop ro.boot.qemu")).trim() !== "1") throw new Error("this script runs on an emulator only");
  const turns = [];
  let comparison = {};
  try {
    await shell("cmd connectivity airplane-mode enable");
    if (options.delayHeadMillis > 0) {
      await adb("root");
      await adb("wait-for-device");
    }
    comparison = await compareVersions(options.pairs, async (side) => {
      const times = await measureTurn(options[side], side === "head" ? options.delayHeadMillis : 0)
        .catch((error) => { throw new Error(`${side}: ${error.message}`); });
      console.log(`${side}: ${times.join(", ")}`);
      turns.push({ side, times });
      return { [METRIC]: median(times) };
    });
  } finally {
    writeSamples(options, { turns, ...comparison });
    await adb("uninstall", PACKAGE).catch(() => {});
    // A lost emulator must not replace the error that tells of it.
    await shell("cmd connectivity airplane-mode disable").catch((error) => console.log(error.message));
  }
  reportResults(TITLE, options, comparison.results);
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) await runSpeedCheck(TITLE, main);
