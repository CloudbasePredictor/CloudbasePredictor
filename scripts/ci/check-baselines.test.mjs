import assert from 'node:assert/strict';
import { execFileSync, spawnSync } from 'node:child_process';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import test from 'node:test';
import { fileURLToPath } from 'node:url';
import { compare, entries } from './check-baselines.mjs';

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
});

test('compares each baseline on its own and names the new entries', () => {
  const results = compare({ app: ['a', 'b'], engine: ['c', 'c'] }, { app: ['a'], engine: ['c', 'c', 'c'] }, '');
  assert.deepEqual(results, [
    { file: 'app', before: 2, after: 1, added: [], allowed: false },
    { file: 'engine', before: 2, after: 3, added: ['c'], allowed: false },
  ]);
});

test('takes a moved baseline as the old one and every entry of a new one as growth', () => {
  const [moved] = compare({ old: ['a', 'b'] }, { moved: ['a', 'b'] }, '');
  assert.deepEqual([moved.before, moved.after, moved.added], [2, 2, []]);
  const [, fresh] = compare({ app: ['a'] }, { app: ['a'], fresh: ['a'] }, '');
  assert.deepEqual([fresh.before, fresh.after, fresh.added], [0, 1, ['a']]);
});

test('accepts growth only for the named file and with a reason', () => {
  const allowed = (message) => compare({ app: [] }, { app: ['a'] }, message)[0].allowed;
  assert.equal(allowed('Subject\n\nBaseline-growth: app easier to read in one function\n'), true);
  assert.equal(allowed('Subject\n\nBaseline-growth: app\n\nNext commit\n'), false);
  assert.equal(allowed('Subject\n\nBaseline-growth: engine a reason\n'), false);
  assert.equal(allowed('See "Baseline-growth: app a reason"\n'), false);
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
  const check = (cwd = repo) => spawnSync(process.execPath, [SCRIPT, 'HEAD^1'], { cwd, env, encoding: 'utf8' });

  execFileSync('git', ['init', '-q', '-b', 'master', repo], { env });
  commit('Start', { [APP]: detekt('a', 'b') });
  git('checkout', '-q', '-b', 'change');
  commit('Change code', { 'code.kt': 'x' });
  // The base branch goes on and accepts a finding of its own: nothing the pull request has to explain.
  git('checkout', '-q', 'master');
  commit(`Accept\n\nBaseline-growth: ${APP} a reason`, { [APP]: detekt('a', 'b', 'c') });
  merge();
  assert.equal(check().status, 0, check().stderr);

  git('checkout', '-q', 'change');
  git('merge', '-m', 'Take the base branch', 'master');
  commit('Accept quietly', { [APP]: detekt('a', 'b', 'c', 'd') });
  merge();
  const grown = check();
  assert.equal(grown.status, 1, grown.stderr);
  assert.match(grown.stdout, /app\/detekt-baseline\.xml: 3 -> 4\n {2}new: d\n::error file=app\/detekt-baseline\.xml::1 more/);

  git('checkout', '-q', 'change');
  commit(`Say so\n\nBaseline-growth: ${APP} a reason`);
  merge();
  const accepted = check();
  assert.equal(accepted.status, 0, accepted.stderr);
  assert.match(accepted.stdout, /::notice file=app\/detekt-baseline\.xml::1 more/);

  const shallow = path.join(directory, 'shallow');
  execFileSync('git', ['clone', '-q', '--depth', '2', `file://${repo}`, shallow], { env, stdio: 'pipe' });
  const cut = check(shallow);
  assert.equal(cut.status, 2);
  assert.match(cut.stderr, /shallow/);
});
