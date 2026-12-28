// Fails when a detekt or lint baseline has an entry that the base branch does not have, unless a
// commit message of the branch accepts exactly that many (docs/ci.md, "Static analysis baselines"):
//
//   Baseline-growth: <baseline file> <number of new entries> <reason>
//
// usage: check-baselines.mjs BASE
//
// Compares the committed files of HEAD with the commit where it left BASE.
import { execFileSync } from 'node:child_process';
import fs from 'node:fs';
import { pathToFileURL } from 'node:url';

const attribute = (tag, name) => tag.match(new RegExp(`\\s${name}="([^"]*)"`))?.[1] ?? '';

/** The entries of a baseline, each as one line of text; null when the text is not a whole baseline. */
export function entries(xml) {
  let found;
  if (/<SmellBaseline\b[\s\S]*<\/SmellBaseline>/.test(xml)) {
    found = [...xml.matchAll(/<ID>([\s\S]*?)<\/ID>/g)].map(([, id]) => id);
  } else if (/<issues\b[^>]*\stype="baseline"[\s\S]*<\/issues>/.test(xml)) {
    found = [...xml.matchAll(/<issue\s[\s\S]*?<\/issue>/g)].map(([issue]) => (
      `${attribute(issue, 'id')}: ${attribute(issue, 'message')} (${attribute(issue, 'file')})`));
  } else {
    return null;
  }
  return found.map((entry) => entry.replace(/\s+/g, ' ').trim());
}

/** The entries of `after` that `before` does not have; an equal entry counts as often as it occurs. */
export function added(before, after) {
  const left = [...before];
  return after.filter((entry) => {
    const index = left.indexOf(entry);
    if (index >= 0) left.splice(index, 1);
    return index < 0;
  });
}

/** Whether the commit messages accept `count` new entries of `file`, with a reason. */
export function accepts(messages, file, count) {
  return [...messages.matchAll(/^Baseline-growth:[ \t]+(\S+)[ \t]+(\d+)[ \t]+\S/gm)]
    .some(([, name, number]) => name === file && Number(number) === count);
}

function git(...args) {
  return execFileSync('git', args, { encoding: 'utf8', maxBuffer: 256 * 1024 * 1024 });
}

/** The baselines of a commit by file name; null for a file that has the name of one and is none. */
function baselines(commit) {
  const result = {};
  for (const file of git('ls-tree', '-r', '-z', '--name-only', commit).split('\0')) {
    if (!file.endsWith('.xml')) continue;
    const found = entries(git('show', `${commit}:${file}`));
    if (found || file.endsWith('-baseline.xml')) result[file] = found;
  }
  return result;
}

function main(ref) {
  // Without the history neither the base commit nor the messages of the branch are complete.
  if (git('rev-parse', '--is-shallow-repository').trim() === 'true') {
    throw new Error('the clone is shallow; fetch the whole history (git fetch --unshallow)');
  }
  const base = git('merge-base', ref, 'HEAD').trim();
  const messages = git('log', '--format=%B', `${base}..HEAD`);
  const old = baselines(base);
  const current = baselines('HEAD');
  if (!Object.keys(current).length) throw new Error('found no baseline');

  let failed = false;
  const fail = (file, text) => {
    failed = true;
    console.log(`::error file=${file}::${text}`);
  };
  for (const file of Object.keys(old)) {
    if (!(file in current)) console.log(`${file}: deleted`);
  }
  for (const [file, found] of Object.entries(current)) {
    if (!found) {
      fail(file, 'not a readable detekt or lint baseline');
      continue;
    }
    const before = old[file] ?? [];
    const fresh = added(before, found);
    console.log(`${file}: ${before.length} -> ${found.length}, ${fresh.length} new`);
    for (const entry of fresh) console.log(`  new: ${entry}`);
    if (fresh.length && !accepts(messages, file, fresh.length)) {
      fail(file, `${fresh.length} new entries. Fix the findings, or accept them with the line `
        + `"Baseline-growth: ${file} ${fresh.length} <reason>" in a commit message (docs/ci.md)`);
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
