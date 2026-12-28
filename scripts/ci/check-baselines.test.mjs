import assert from 'node:assert/strict';
import { execFileSync, spawnSync } from 'node:child_process';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import test from 'node:test';
import { fileURLToPath } from 'node:url';
import { accepts, added, entries } from './check-baselines.mjs';

const SCRIPT = fileURLToPath(new URL('./check-baselines.mjs', import.meta.url));
const APP = 'app/detekt-baseline.xml';

const detekt = (...ids) => `<?xml version="1.0" ?>
<SmellBaseline>
  <ManuallySuppressedIssues></ManuallySuppressedIssues>
  <CurrentIssues>
${ids.map((id) => `    <ID>${id}</ID>`).join('\n')}
  </CurrentIssues>
</SmellBaseline>
`;
const LINT = `<?xml version="1.0" encoding="UTF-8"?>
<issues format="6" by="lint 9.5.3" type="baseline" client="gradle" variant="all">

    <issue
        id="UseKtx"
        message="Use the KTX function &quot;x&quot;"
        errorLine1="        a.edit()">
        <location
            file="src/main/java/A.kt"
            line="5"/>
    </issue>

</issues>
`;

test('reads the entries of detekt and lint baselines and of nothing else', () => {
  assert.deepEqual(entries(detekt('LongMethod:A.kt:fun a', 'ReturnCount:B.kt:fun b')), [
    'LongMethod:A.kt:fun a', 'ReturnCount:B.kt:fun b',
  ]);
  assert.deepEqual(entries(detekt()), []);
  assert.deepEqual(entries(LINT), ['UseKtx: Use the KTX function &quot;x&quot; (src/main/java/A.kt)']);
  assert.equal(entries('<resources><string name="issue">x</string></resources>'), null);
  assert.equal(entries(LINT.replace(' type="baseline"', '')), null);
  assert.equal(entries(detekt('a').replace('</SmellBaseline>', '')), null);
  assert.equal(entries(LINT.replace('</issues>', '')), null);
});

test('names every entry the base does not have, whatever left', () => {
  assert.deepEqual(added(['x', 'y'], ['x', 'z']), ['z']);
  assert.deepEqual(added(['x', 'y'], ['y']), []);
  assert.deepEqual(added(['x', 'x'], ['x', 'x', 'x']), ['x']);
});

test('accepts only the named file, the exact number and a reason', () => {
  const line = (text) => accepts(`Subject\n\n${text}\n\nNext commit\n`, 'app', 2);
  assert.equal(line('Baseline-growth: app 2 easier to read'), true);
  assert.equal(line('Baseline-growth: app 1 easier to read'), false);
  assert.equal(line('Baseline-growth: app 3 easier to read'), false);
  assert.equal(line('Baseline-growth: app 2'), false);
  assert.equal(line('Baseline-growth: app easier to read'), false);
  assert.equal(line('Baseline-growth: engine 2 easier to read'), false);
  assert.equal(line('See "Baseline-growth: app 2 easier to read"'), false);
});

test('checks the merge commit of a pull request against its first parent', (t) => {
  const directory = fs.mkdtempSync(path.join(os.tmpdir(), 'check-baselines-'));
  t.after(() => fs.rmSync(directory, { recursive: true, force: true }));
  const repo = path.join(directory, 'repo');
  const env = {
    ...process.env,
    GIT_CONFIG_GLOBAL: '/dev/null',
    GIT_CONFIG_NOSYSTEM: '1',
    GIT_AUTHOR_NAME: 'test',
    GIT_AUTHOR_EMAIL: 'test@example.com',
    GIT_COMMITTER_NAME: 'test',
    GIT_COMMITTER_EMAIL: 'test@example.com',
  };
  const git = (...args) => execFileSync('git', ['-C', repo, ...args], { env, stdio: 'pipe' });
  const commit = (message, files = {}) => {
    for (const [file, content] of Object.entries(files)) {
      fs.mkdirSync(path.dirname(path.join(repo, file)), { recursive: true });
      fs.writeFileSync(path.join(repo, file), content);
    }
    git('add', '-A');
    git('commit', '--allow-empty', '-m', message);
  };
  const merge = () => {
    git('checkout', '-q', '--detach', 'master');
    git('merge', '--no-ff', '-m', 'Merge', 'change');
  };
  const change = (message, files) => {
    git('checkout', '-q', 'change');
    commit(message, files);
    merge();
  };
  const check = (cwd = repo) => spawnSync(process.execPath, [SCRIPT, 'HEAD^1'], { cwd, env, encoding: 'utf8' });

  execFileSync('git', ['init', '-q', '-b', 'master', repo], { env });
  commit('Start', { [APP]: detekt('a', 'b') });
  git('checkout', '-q', '-b', 'change');
  commit('Change code', { 'code.kt': 'x' });
  // The base branch goes on and accepts a finding of its own: nothing the pull request has to explain.
  git('checkout', '-q', 'master');
  commit(`Accept\n\nBaseline-growth: ${APP} 1 a reason`, { [APP]: detekt('a', 'b', 'c') });
  merge();
  assert.equal(check().status, 0, check().stderr);

  git('checkout', '-q', 'change');
  git('merge', '-m', 'Take the base branch', 'master');
  commit('Swap one quietly', { [APP]: detekt('a', 'b', 'd') });
  merge();
  const swapped = check();
  assert.equal(swapped.status, 1, swapped.stderr);
  assert.match(swapped.stdout, /app\/detekt-baseline\.xml: 3 -> 3, 1 new\n {2}new: d\n::error file=app\/detekt-baseline\.xml::1 new/);

  change(`Say so\n\nBaseline-growth: ${APP} 1 a reason`);
  assert.equal(check().status, 0);

  change('One more', { [APP]: detekt('a', 'b', 'd', 'e') });
  assert.equal(check().status, 1);

  // A move: the old file is named, the entries count as new in the other one.
  git('checkout', '-q', 'change');
  git('rm', '-q', APP);
  change('Move', { 'engine/detekt-baseline.xml': detekt('a') });
  const moved = check();
  assert.equal(moved.status, 1);
  assert.match(moved.stdout, /^app\/detekt-baseline\.xml: deleted\nengine\/detekt-baseline\.xml: 0 -> 1, 1 new\n/);

  change('Break', { 'engine/detekt-baseline.xml': '<SmellBaseline>' });
  const broken = check();
  assert.equal(broken.status, 1);
  assert.match(broken.stdout, /::error file=engine\/detekt-baseline\.xml::not a readable/);

  git('checkout', '-q', 'change');
  git('rm', '-q', 'engine/detekt-baseline.xml');
  change('Drop the last one');
  const none = check();
  assert.equal(none.status, 2);
  assert.match(none.stderr, /found no baseline/);

  const shallow = path.join(directory, 'shallow');
  execFileSync('git', ['clone', '-q', '--depth', '2', `file://${repo}`, shallow], { env, stdio: 'pipe' });
  const cut = check(shallow);
  assert.equal(cut.status, 2);
  assert.match(cut.stderr, /shallow/);
});
