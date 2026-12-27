#!/usr/bin/env node
// Prints the failed tests of Gradle's JUnit result files (TEST-*.xml) as Markdown for the job
// summary: the name of each test and the first line of its message. A test that failed in several
// runs (retries, targets) is listed once per message. It only reports; the test step decides the job.
// Usage: failed-tests.mjs DIR... >> "$GITHUB_STEP_SUMMARY"   (missing directories are skipped)
import fs from 'node:fs';
import path from 'node:path';
import { pathToFileURL } from 'node:url';

const MAX_TESTS = 50;
const MAX_MESSAGE = 300;
const ENTITIES = { lt: '<', gt: '>', quot: '"', apos: "'", amp: '&' };

const decode = (text) => text.replace(/&(?:#x([\da-f]+)|#(\d+)|(\w+));/gi, (whole, hex, decimal, name) => {
  if (name) return ENTITIES[name] ?? whole;
  const code = hex ? parseInt(hex, 16) : Number(decimal);
  return code <= 0x10ffff ? String.fromCodePoint(code) : whole;
});

function attributes(tag) {
  const result = {};
  for (const [, name, double, single] of tag.matchAll(/([\w:.-]+)\s*=\s*(?:"([^"]*)"|'([^']*)')/g)) {
    result[name] = decode(double ?? single);
  }
  return result;
}

const text = (body) => body
  .split(/(<!\[CDATA\[[\s\S]*?\]\]>)/)
  .map((part) => (part.startsWith('<![CDATA[') ? part.slice(9, -3) : decode(part)))
  .join('');

const firstLine = (value) => value.split(/\r?\n/).map((line) => line.trim()).find(Boolean) ?? '';

/** The failed tests of one result file: `{ name, message }`. */
export function failedTests(xml) {
  const attrs = String.raw`(?:[^"'<>]|"[^"]*"|'[^']*')*?`;
  const element = new RegExp(
    String.raw`<!\[CDATA\[[\s\S]*?\]\]>|<testcase\b(?<test>${attrs})/?>`
      + String.raw`|<(?<kind>failure|error)\b(?<fail>${attrs})(?:/>|>(?<body>[^<]*(?:<!\[CDATA\[[\s\S]*?\]\]>[^<]*)*)</\k<kind>>)`,
    'g',
  );
  const failed = [];
  let current = null;
  for (const { groups } of xml.matchAll(element)) {
    if (groups.test !== undefined) {
      const { classname, name } = attributes(groups.test);
      current = [classname, name].filter(Boolean).join('.');
    } else if (groups.kind) {
      const message = firstLine(attributes(groups.fail).message ?? '') || firstLine(text(groups.body ?? ''));
      failed.push({ name: current ?? 'unknown test', message: message || 'no message' });
    }
  }
  return failed;
}

function resultFiles(directory) {
  if (!fs.existsSync(directory)) return [];
  return fs.readdirSync(directory, { recursive: true })
    .filter((file) => /^TEST-.*\.xml$/.test(path.basename(file)))
    .sort()
    .map((file) => path.join(directory, file));
}

/** Inline code that a backtick or a line break in the value cannot end. */
const code = (value) => {
  const flat = value.replace(/\s+/g, ' ');
  const fence = '`'.repeat(Math.max(0, ...(flat.match(/`+/g) ?? []).map((run) => run.length)) + 1);
  return fence.length > 1 ? `${fence} ${flat} ${fence}` : `\`${flat}\``;
};

export function summarize(directories) {
  const files = directories.flatMap(resultFiles);
  const lines = files.flatMap((file) => failedTests(fs.readFileSync(file, 'utf8')))
    .map(({ name, message }) => {
      const short = message.length > MAX_MESSAGE ? `${message.slice(0, MAX_MESSAGE)}...` : message;
      return `- ${code(name)}: ${code(short)}`;
    });
  const unique = [...new Set(lines)];
  if (!unique.length) {
    return `### Failed tests\n\nNone in ${files.length} result files; the step failed before or outside a test.\n`;
  }
  const more = unique.length > MAX_TESTS ? [`- and ${unique.length - MAX_TESTS} more; see the reports`] : [];
  return ['### Failed tests', '', ...unique.slice(0, MAX_TESTS), ...more, ''].join('\n');
}

if (process.argv[1] && import.meta.url === pathToFileURL(fs.realpathSync(process.argv[1])).href) {
  if (process.argv.length < 3) {
    console.error('usage: failed-tests.mjs DIR...');
    process.exit(2);
  }
  console.log(summarize(process.argv.slice(2)));
}
