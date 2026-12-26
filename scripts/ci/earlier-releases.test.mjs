import assert from 'node:assert/strict';
import test from 'node:test';
import { apkOf, chooseReleases } from './earlier-releases.mjs';

const release = (version, { named = version, kinds = ['x86_64', 'universal'], ...rest } = {}) => ({
  tag_name: `v${version}`, draft: false, prerelease: false,
  assets: kinds.map((kind) => ({ name: `App_v${named}_${kind}.apk` })), ...rest,
});
const SCHEMAS = {
  '2.0.0': 5, '1.10.3': 3, '1.10.2': 3, '1.10.1': 3, '1.10.0': 3, '1.9.2': 3, '1.8.1': 2, '1.8.0': 2, '1.7.0': 1,
};
const all = Object.keys(SCHEMAS).reverse().map((version) => release(version));
const choose = async (candidate, releases = all, options = {}) => (await chooseReleases({
  releases, candidate, abi: 'x86_64', schemaOf: async (tag) => SCHEMAS[tag.slice(1)], ...options,
})).map(({ version }) => version);

test('takes the newest release, the newest with an older schema and one several back', async () => {
  assert.deepEqual(await choose('1.11.0'), ['1.10.3', '1.10.0', '1.8.1']);
  assert.deepEqual(await choose('2.0.1'), ['2.0.0', '1.10.3', '1.10.1']);
});

test('starts from the release with the version of the candidate, never from a newer one', async () => {
  assert.deepEqual(await choose('1.10.3'), ['1.10.3', '1.10.0', '1.8.1']);
  assert.deepEqual(await choose('1.10.2'), ['1.10.2', '1.9.2', '1.8.1']);
});

test('names an older release without a usable APK and takes the next one', async () => {
  const notes = [];
  const releases = all.map((entry) => {
    if (entry.tag_name === 'v1.10.0') return release('1.10.0', { kinds: ['arm64-v8a'] });
    if (entry.tag_name === 'v1.8.1') return release('1.8.1', { named: '1.8.0' });
    return entry;
  });
  assert.deepEqual(
    await choose('1.10.3', releases, { unusable: new Set(['v1.9.2']), note: (text) => notes.push(text) }),
    ['1.10.3', '1.8.0', '1.7.0'],
  );
  assert.deepEqual(notes.map((text) => text.split(' ')[0]), ['v1.10.0', 'v1.9.2', 'v1.8.1']);
});

test('fails when the newest release has no usable APK', async () => {
  const older = all.filter(({ tag_name: tag }) => tag !== 'v1.10.3' && tag !== 'v2.0.0');
  const message = /^Error: v1\.10\.3, the newest release to update from, has no usable APK for x86_64$/;
  for (const options of [{ kinds: ['arm64-v8a'] }, { kinds: [] }, { named: '1.10.2' }]) {
    await assert.rejects(choose('1.11.0', [...older, release('1.10.3', options)]), message);
  }
  await assert.rejects(choose('1.10.3', all, { unusable: new Set(['v1.10.3']) }), message);
});

test('ignores drafts and prereleases and returns nothing without a release', async () => {
  assert.deepEqual(await choose('1.0.0'), []);
  assert.deepEqual(await choose('9.0.0', [release('3.0.0', { draft: true }), release('2.0.0', { prerelease: true })]), []);
});

test('prefers the APK of the ABI and falls back to the universal one', () => {
  assert.equal(apkOf(release('1.0.0'), 'x86_64').name, 'App_v1.0.0_x86_64.apk');
  assert.equal(apkOf(release('1.0.0'), 'x86').name, 'App_v1.0.0_universal.apk');
});
