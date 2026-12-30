// A checkout of the repository launch-sites, for the scripts that build its data.

import { execFileSync } from "node:child_process";
import { setTimeout as sleep } from "node:timers/promises";

export const REPOSITORY = "https://github.com/CloudbasePredictor/launch-sites";
const ATTEMPTS = 3;

export async function retry(action) {
  for (let attempt = 1; ; attempt += 1) {
    try {
      return await action();
    } catch (error) {
      if (attempt === ATTEMPTS) throw error;
      await sleep(1000 * attempt);
    }
  }
}

/** Checks out `ref`, which must be on master, into the new folder `dir` and returns its commit. */
export async function checkOut(repository, ref, dir) {
  await retry(() => execFileSync("git", [
    "clone", "--quiet", "--no-checkout", "--single-branch", "--branch", "master", "--", repository, dir,
  ]));
  const git = (...args) => execFileSync("git", ["-C", dir, ...args], { encoding: "utf8" }).trim();
  const commit = git("rev-parse", "--verify", "--end-of-options", `${ref}^{commit}`);
  // GitHub also serves commits of pull requests that were never merged.
  try {
    git("merge-base", "--is-ancestor", commit, "origin/master");
  } catch {
    throw new Error(`${commit} is not on the master branch of ${repository}`);
  }
  git("checkout", "--quiet", "--detach", commit);
  return commit;
}
