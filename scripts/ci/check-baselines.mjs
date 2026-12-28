// Fails when a detekt or lint baseline has more entries than on the base branch, unless a commit
// of the branch says so (docs/ci.md, "Static analysis baselines"):
//
//   Baseline-growth: <baseline file> <reason>
//
// usage: check-baselines.mjs BASE
//
// Compares the committed files of HEAD with the commit where it left BASE. A baseline without an
// older version is compared with the removed ones, so a moved file is no growth and a new one is.
import { execFileSync } from 'node:child_process';
import fs from 'node:fs';
import { pathToFileURL } from 'node:url';

const attribute = (tag, name) => tag.match(new RegExp(`\\s${name}="([^"]*)"`))?.[1] ?? '';

/** The entries of a baseline, each as one line of text; null when the file is no baseline. */
export function entries(xml) {
  if (/<SmellBaseline\b/.test(xml)) {
    return [...xml.matchAll(/<ID>([\s\S]*?)<\/ID>/g)].map(([, id]) => id.replace(/\s+/g, ' ').trim());
  }
  if (/<issues\b[^>]*\stype="baseline"/.test(xml)) {
    return [...xml.matchAll(/<issue\s[\s\S]*?<\/issue>/g)].map(([issue]) => (
      `${attribute(issue, 'id')}: ${attribute(issue, 'message')} (${attribute(issue, 'file')})`.replace(/\s+/g, ' ')));
  }
  return null;
}

/** The entries of `after` that `before` does not have; an entry counts as often as it occurs. */
function added(before, after) {
  const left = new Map();
  for (const entry of before) left.set(entry, (left.get(entry) ?? 0) + 1);
  return after.filter((entry) => {
    const count = left.get(entry) ?? 0;
    left.set(entry, count - 1);
    return count <= 0;
  });
}

/**
 * The baselines of HEAD, each `{ file, before, after, added, allowed }`. `base` and `head` map file
 * names to entries; `messages` is the text of the commit messages of the branch.
 */
export function compare(base, head, messages) {
  const removed = Object.keys(base).filter((file) => !(file in head)).flatMap((file) => base[file]);
  const reasons = new Set([...messages.matchAll(/^Baseline-growth:[ \t]+(\S+)[ \t]+\S/gm)].map(([, file]) => file));
  return Object.keys(head).sort().map((file) => {
    const fresh = added(base[file] ?? removed, head[file]);
    const after = head[file].length;
    return {
      file,
      before: file in base ? base[file].length : after - fresh.length,
      after,
      added: fresh,
      allowed: reasons.has(file),
    };
  });
}

function git(...args) {
  return execFileSync('git', args, { encoding: 'utf8', maxBuffer: 256 * 1024 * 1024 });
}

function baselines(commit) {
  const result = {};
  for (const file of git('ls-tree', '-r', '-z', '--name-only', commit).split('\0')) {
    if (!file.endsWith('.xml')) continue;
    const found = entries(git('show', `${commit}:${file}`));
    if (found) result[file] = found;
  }
  return result;
}

function main(ref) {
  // Without the history neither the base commit nor the messages of the branch are complete.
  if (git('rev-parse', '--is-shallow-repository').trim() === 'true') {
    throw new Error('the clone is shallow; fetch the whole history (git fetch --unshallow)');
  }
  const base = git('merge-base', ref, 'HEAD').trim();
  const results = compare(baselines(base), baselines('HEAD'), git('log', '--format=%B', `${base}..HEAD`));
  let failed = false;
  for (const { file, before, after, added: fresh, allowed } of results) {
    console.log(`${file}: ${before} -> ${after}`);
    for (const entry of fresh) console.log(`  new: ${entry}`);
    if (after <= before) continue;
    if (allowed) {
      console.log(`::notice file=${file}::${after - before} more entries, accepted by a commit message`);
    } else {
      failed = true;
      console.log(`::error file=${file}::${after - before} more entries than on the base branch. Fix the finding, or `
        + `accept it with the line "Baseline-growth: ${file} <reason>" in a commit message (docs/ci.md)`);
    }
  }
  return failed ? 1 : 0;
}

if (process.argv[1] && import.meta.url === pathToFileURL(fs.realpathSync(process.argv[1])).href) {
  if (process.argv.length !== 3) {
    console.error('usage: check-baselines.mjs BASE');
    process.exit(2);
  }
  try {
    process.exitCode = main(process.argv[2]);
  } catch (error) {
    console.error(`check-baselines.mjs: ${error.message}`);
    process.exitCode = 2;
  }
}
