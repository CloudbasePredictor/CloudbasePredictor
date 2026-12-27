#!/usr/bin/env node
// Chooses the published releases that the update check starts from (scripts/ci/update-check.sh),
// downloads their APKs for one ABI and signs them again with the key of the candidate, so that the
// candidate installs over them. No version is named here; the rules move on with every release:
//   1. the newest release that is not newer than the candidate. Between two releases that is the
//      one with the candidate's own version, whose data the new code then has to read;
//   2. the newest release whose database schema is older than that of the first;
//   3. the release three before the first, or the next older one that is not chosen yet.
// The first one must have a usable APK, or the run fails: it is what most pilots update from. In 2 and
// 3 a release without a usable APK is named and the next older one takes its place.
//
// Usage: earlier-releases.mjs VERSION ABI KEYSTORE DIR   (GH_TOKEN optional; ANDROID_HOME, KEYSTORE_PASSWORD, KEY_ALIAS set)
// Writes the APKs and releases.tsv (version, schema, APK, rule) to DIR.
import { execFile } from 'node:child_process';
import { createHash } from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';
import { promisify } from 'node:util';

const REPOSITORY = process.env.GITHUB_REPOSITORY || 'CloudbasePredictor/CloudbasePredictor';
const SCHEMAS = 'app/schemas/com.cloudbasepredictor.data.local.AppDatabase';
const SEVERAL_BACK = 3;
const ATTEMPTS = 3;

const parse = (version) => version.match(/^v?(\d+)\.(\d+)\.(\d+)$/)?.slice(1).map(Number);
const compare = (a, b) => a[0] - b[0] || a[1] - b[1] || a[2] - b[2];

/** The APK of [release] for [abi], else the universal one. An asset named after another version is not it. */
export function apkOf(release, abi) {
  const version = release.tag_name.replace(/^v/, '');
  return [abi, 'universal']
    .map((kind) => release.assets.find((asset) => asset.name.endsWith(`_v${version}_${kind}.apk`)))
    .find(Boolean);
}

/**
 * The releases to update from: `{ release, version, schema, rule }`, newest first. [schemaOf] gives the
 * schema of a tag, [unusable] holds the tags whose APK turned out not to work, and [note] is told
 * about each release that was passed over for its APK. Throws when that is the newest one.
 */
export async function chooseReleases({ releases, candidate, abi, schemaOf, unusable = new Set(), note = () => {} }) {
  const limit = parse(candidate);
  if (!limit) throw new Error(`not a version: ${candidate}`);
  const published = releases
    .filter((release) => !release.draft && !release.prerelease && parse(release.tag_name))
    .filter((release) => compare(parse(release.tag_name), limit) <= 0)
    .sort((a, b) => compare(parse(b.tag_name), parse(a.tag_name)));
  const isUsable = (release) => !unusable.has(release.tag_name) && Boolean(apkOf(release, abi));
  if (!published.length) return [];
  if (!isUsable(published[0])) {
    throw new Error(`${published[0].tag_name}, the newest release to update from, has no usable APK for ${abi}`);
  }
  const usable = published.filter(isUsable);
  const chosen = new Map();
  const choose = async (release, rule) => {
    chosen.set(release, {
      release, rule, version: release.tag_name.replace(/^v/, ''), schema: await schemaOf(release.tag_name),
    });
  };
  const newest = usable[0];
  await choose(newest, 'newest release');
  const newestSchema = chosen.get(newest).schema;
  for (const release of usable.slice(1)) {
    if (await schemaOf(release.tag_name) < newestSchema) {
      await choose(release, 'newest release with an older database schema');
      break;
    }
  }
  const back = usable.slice(SEVERAL_BACK).find((release) => !chosen.has(release));
  if (back) await choose(back, 'several releases back');
  const result = [...chosen.values()].sort((a, b) => usable.indexOf(a.release) - usable.indexOf(b.release));
  const oldest = published.indexOf(result.at(-1).release);
  published.slice(0, oldest).filter((release) => !isUsable(release))
    .forEach((release) => note(`${release.tag_name} has no usable APK for ${abi}; an older release takes its place`));
  return result;
}

class UnusableApk extends Error {}

async function download(url, headers = {}) {
  for (let attempt = 1; ; attempt++) {
    try {
      const response = await fetch(url, { headers, signal: AbortSignal.timeout(120_000) });
      if (response.ok) return Buffer.from(await response.arrayBuffer());
      const error = new Error(`HTTP ${response.status} for ${url}`);
      error.status = response.status;
      throw error;
    } catch (error) {
      if (attempt === ATTEMPTS || (error.status >= 400 && error.status < 500 && error.status !== 429)) throw error;
      await new Promise((resolve) => { setTimeout(resolve, attempt * 2000); });
    }
  }
}

async function api(route) {
  const token = process.env.GH_TOKEN;
  return JSON.parse(await download(`https://api.github.com/repos/${REPOSITORY}/${route}`, {
    accept: 'application/vnd.github+json', ...(token ? { authorization: `Bearer ${token}` } : {}),
  }));
}

function apksigner() {
  const root = path.join(process.env.ANDROID_HOME ?? '', 'build-tools');
  const versions = fs.readdirSync(root).filter(parse).sort((a, b) => compare(parse(b), parse(a)));
  if (!versions.length) throw new Error(`no build-tools in ${root}`);
  return path.join(root, versions[0], 'apksigner');
}

async function fetchSigned({ release, version }, abi, keystore, directory) {
  const asset = apkOf(release, abi);
  const target = path.join(directory, `v${version}.apk`);
  const original = path.join(directory, `v${version}-published.apk`);
  let bytes;
  try {
    bytes = await download(asset.browser_download_url);
  } catch (error) {
    if (error.status === 404 || error.status === 410) throw new UnusableApk(error.message);
    throw error;
  }
  const digest = `sha256:${createHash('sha256').update(bytes).digest('hex')}`;
  if (asset.digest && asset.digest !== digest) throw new Error(`${asset.name} is ${digest}, not ${asset.digest}`);
  fs.writeFileSync(original, bytes);
  try {
    await promisify(execFile)(apksigner(), [
      'sign', '--ks', keystore, '--ks-pass', 'env:KEYSTORE_PASSWORD', '--ks-key-alias', process.env.KEY_ALIAS,
      '--v4-signing-enabled', 'false', '--out', target, original,
    ]);
  } catch (error) {
    throw new UnusableApk(`apksigner refused ${asset.name}: ${error.stderr || error.message}`);
  }
  return target;
}

async function main([candidate, abi, keystore, directory]) {
  fs.mkdirSync(directory, { recursive: true });
  const releases = await api('releases?per_page=100');
  const schemas = new Map();
  const schemaOf = async (tag) => {
    if (!schemas.has(tag)) {
      const files = await api(`contents/${SCHEMAS}?ref=${tag}`);
      schemas.set(tag, Math.max(...files.map(({ name }) => Number(name.match(/^(\d+)\.json$/)?.[1] ?? 0))));
    }
    return schemas.get(tag);
  };
  const unusable = new Set();
  for (;;) {
    const notes = [];
    const chosen = await chooseReleases({
      releases, candidate, abi, schemaOf, unusable, note: (text) => notes.push(text),
    });
    const results = await Promise.allSettled(
      chosen.map((entry) => fetchSigned(entry, abi, keystore, directory)),
    );
    const failed = results.find(({ reason }) => reason && !(reason instanceof UnusableApk));
    if (failed) throw failed.reason;
    results.forEach(({ reason }, index) => {
      if (!reason) return;
      console.log(`::warning title=Update check::${chosen[index].release.tag_name}: ${reason.message}`);
      unusable.add(chosen[index].release.tag_name);
    });
    if (results.some(({ reason }) => reason)) continue;
    notes.forEach((text) => console.log(`::notice title=Update check::${text}`));
    if (!chosen.length) throw new Error(`there is no published release up to ${candidate}`);
    chosen.forEach(({ version, schema, rule }) => console.log(`Update from v${version} (schema ${schema}): ${rule}`));
    fs.writeFileSync(path.join(directory, 'releases.tsv'), chosen
      .map(({ version, schema, rule }, index) => `${[version, schema, results[index].value, rule].join('\t')}\n`)
      .join(''));
    return;
  }
}

if (process.argv[1] && import.meta.url === pathToFileURL(fs.realpathSync(process.argv[1])).href) {
  if (process.argv.length !== 6) {
    console.error(`usage: ${path.basename(fileURLToPath(import.meta.url))} VERSION ABI KEYSTORE DIR`);
    process.exit(2);
  }
  await main(process.argv.slice(2)).catch((error) => {
    console.error(`::error title=Update check::cannot prepare the earlier releases: ${error.message}`);
    process.exit(1);
  });
}
