#!/usr/bin/env node
// Report-only difference between two directories of PNG screenshots, with a contact sheet.
// Usage: node scripts/ci/compare-screenshots.mjs <baseline dir> <current dir> <out dir>
//          [--threshold 0.001] [--tolerance 0] [--skip <file name>]...
// Every image that is not byte-identical is listed: above the threshold (a share of the pixels) as
// changed, at or below it as slightly changed. Images whose file name, in any folder, is given with
// --skip (a real map, whose tiles arrive at different times) are shown but not compared. A missing baseline directory is
// reported and passes. The script never fails on a difference.
import fs from 'node:fs';
import path from 'node:path';
import zlib from 'node:zlib';
import { pathToFileURL } from 'node:url';

const SIGNATURE = Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]);
const CHANNELS = { 0: 1, 2: 3, 4: 2, 6: 4 };

/** Decodes an 8-bit, non-interlaced PNG (grey, grey+alpha, RGB, RGBA) into RGBA pixels. */
export function decodePng(buffer) {
  if (!buffer.subarray(0, 8).equals(SIGNATURE)) throw new Error('not a PNG');
  let offset = 8;
  let header;
  const data = [];
  while (offset < buffer.length) {
    const length = buffer.readUInt32BE(offset);
    const type = buffer.toString('latin1', offset + 4, offset + 8);
    const body = buffer.subarray(offset + 8, offset + 8 + length);
    if (type === 'IHDR') {
      header = {
        width: body.readUInt32BE(0), height: body.readUInt32BE(4), depth: body[8], colorType: body[9], interlace: body[12],
      };
    } else if (type === 'IDAT') {
      data.push(body);
    } else if (type === 'IEND') {
      break;
    }
    offset += 12 + length;
  }
  if (!header) throw new Error('no IHDR');
  const channels = CHANNELS[header.colorType];
  if (header.depth !== 8 || !channels || header.interlace !== 0) {
    throw new Error(`unsupported PNG: depth ${header.depth}, colour type ${header.colorType}, interlace ${header.interlace}`);
  }
  const { width, height } = header;
  const raw = zlib.inflateSync(Buffer.concat(data));
  const stride = width * channels;
  const lines = Buffer.alloc(stride * height);
  for (let y = 0; y < height; y++) {
    const filter = raw[y * (stride + 1)];
    const src = y * (stride + 1) + 1;
    const dst = y * stride;
    for (let x = 0; x < stride; x++) {
      const a = x >= channels ? lines[dst + x - channels] : 0;
      const b = y > 0 ? lines[dst - stride + x] : 0;
      const c = x >= channels && y > 0 ? lines[dst - stride + x - channels] : 0;
      let value = raw[src + x];
      if (filter === 1) value += a;
      else if (filter === 2) value += b;
      else if (filter === 3) value += (a + b) >> 1;
      else if (filter === 4) {
        const p = a + b - c;
        const pa = Math.abs(p - a); const pb = Math.abs(p - b); const pc = Math.abs(p - c);
        value += pa <= pb && pa <= pc ? a : pb <= pc ? b : c;
      } else if (filter !== 0) throw new Error(`bad filter ${filter}`);
      lines[dst + x] = value & 0xff;
    }
  }
  const rgba = Buffer.alloc(width * height * 4);
  for (let i = 0; i < width * height; i++) {
    const s = i * channels;
    const d = i * 4;
    if (channels >= 3) {
      rgba[d] = lines[s]; rgba[d + 1] = lines[s + 1]; rgba[d + 2] = lines[s + 2];
      rgba[d + 3] = channels === 4 ? lines[s + 3] : 255;
    } else {
      rgba[d] = rgba[d + 1] = rgba[d + 2] = lines[s];
      rgba[d + 3] = channels === 2 ? lines[s + 1] : 255;
    }
  }
  return { width, height, data: rgba };
}

function chunk(type, body) {
  const head = Buffer.alloc(8);
  head.writeUInt32BE(body.length, 0);
  head.write(type, 4, 'latin1');
  const crc = Buffer.alloc(4);
  crc.writeUInt32BE(zlib.crc32(Buffer.concat([head.subarray(4), body])) >>> 0);
  return Buffer.concat([head, body, crc]);
}

/** Encodes RGBA pixels as a PNG; [filter] is the PNG filter type used on every line (for tests). */
export function encodePng({ width, height, data }, filter = 0) {
  const stride = width * 4;
  const raw = Buffer.alloc((stride + 1) * height);
  for (let y = 0; y < height; y++) {
    raw[y * (stride + 1)] = filter;
    for (let x = 0; x < stride; x++) {
      const v = data[y * stride + x];
      const a = x >= 4 ? data[y * stride + x - 4] : 0;
      const b = y > 0 ? data[(y - 1) * stride + x] : 0;
      const c = x >= 4 && y > 0 ? data[(y - 1) * stride + x - 4] : 0;
      let predicted = 0;
      if (filter === 1) predicted = a;
      else if (filter === 2) predicted = b;
      else if (filter === 3) predicted = (a + b) >> 1;
      else if (filter === 4) {
        const p = a + b - c;
        const pa = Math.abs(p - a); const pb = Math.abs(p - b); const pc = Math.abs(p - c);
        predicted = pa <= pb && pa <= pc ? a : pb <= pc ? b : c;
      }
      raw[y * (stride + 1) + 1 + x] = (v - predicted) & 0xff;
    }
  }
  const ihdr = Buffer.alloc(13);
  ihdr.writeUInt32BE(width, 0); ihdr.writeUInt32BE(height, 4);
  ihdr[8] = 8; ihdr[9] = 6;
  return Buffer.concat([SIGNATURE, chunk('IHDR', ihdr), chunk('IDAT', zlib.deflateSync(raw)), chunk('IEND', Buffer.alloc(0))]);
}

/** Pixels that differ by more than [tolerance] in any channel; the difference image marks them red. */
export function diffImages(before, after, tolerance = 0) {
  if (before.width !== after.width || before.height !== after.height) {
    return { sizeChanged: true, changed: before.width * before.height, share: 1, box: null, image: null };
  }
  const { width, height } = after;
  const image = Buffer.alloc(width * height * 4);
  let changed = 0;
  let box = null;
  for (let i = 0; i < width * height; i++) {
    const d = i * 4;
    let delta = 0;
    for (let c = 0; c < 4; c++) delta = Math.max(delta, Math.abs(before.data[d + c] - after.data[d + c]));
    if (delta > tolerance) {
      changed++;
      image[d] = 255; image[d + 1] = 0; image[d + 2] = 0; image[d + 3] = 255;
      const x = i % width; const y = Math.floor(i / width);
      box = box ? { left: Math.min(box.left, x), top: Math.min(box.top, y), right: Math.max(box.right, x), bottom: Math.max(box.bottom, y) }
        : { left: x, top: y, right: x, bottom: y };
    } else {
      // A faded copy of the new image, so the red marks have a context.
      image[d] = 255 - ((255 - after.data[d]) >> 2);
      image[d + 1] = 255 - ((255 - after.data[d + 1]) >> 2);
      image[d + 2] = 255 - ((255 - after.data[d + 2]) >> 2);
      image[d + 3] = 255;
    }
  }
  return { sizeChanged: false, changed, share: changed / (width * height), box, image: { width, height, data: image } };
}

function listPngs(dir) {
  if (!dir || !fs.existsSync(dir)) return null;
  const out = [];
  const walk = (sub) => {
    for (const entry of fs.readdirSync(path.join(dir, sub), { withFileTypes: true })) {
      const rel = path.join(sub, entry.name);
      if (entry.isDirectory()) walk(rel);
      else if (entry.name.endsWith('.png')) out.push(rel);
    }
  };
  walk('');
  return out.sort();
}

/**
 * Compares [baselineDir] with [currentDir]; returns the entries and, with [outDir], writes the report.
 * [skip] lists file names, without their folders, that are shown but not compared.
 */
export function compareDirectories(
  baselineDir,
  currentDir,
  { threshold = 0.001, tolerance = 0, outDir = null, skip = [] } = {},
) {
  const baseline = listPngs(baselineDir);
  const current = listPngs(currentDir) ?? [];
  const entries = [];
  const skipped = new Set(skip);
  const names = new Set([...(baseline ?? []), ...current]);
  for (const name of [...names].sort()) {
    const inBase = baseline?.includes(name);
    const inCurrent = current.includes(name);
    if (!baseline) { entries.push({ name, status: 'current' }); continue; }
    if (skipped.has(path.basename(name)) && inCurrent) { entries.push({ name, status: 'not compared' }); continue; }
    if (!inBase) { entries.push({ name, status: 'added' }); continue; }
    if (!inCurrent) { entries.push({ name, status: 'removed' }); continue; }
    const a = fs.readFileSync(path.join(baselineDir, name));
    const b = fs.readFileSync(path.join(currentDir, name));
    if (a.equals(b)) { entries.push({ name, status: 'same', share: 0 }); continue; }
    const result = diffImages(decodePng(a), decodePng(b), tolerance);
    const status = result.sizeChanged || result.share > threshold ? 'changed' : result.changed > 0 ? 'slightly changed' : 'same';
    const entry = { name, status, share: result.share, changed: result.changed, box: result.box, sizeChanged: result.sizeChanged };
    if (outDir && isChanged(status) && result.image) {
      const diffPath = path.join(outDir, 'diff', name);
      fs.mkdirSync(path.dirname(diffPath), { recursive: true });
      fs.writeFileSync(diffPath, encodePng(result.image));
    }
    entries.push(entry);
  }
  const report = { hasBaseline: Boolean(baseline), threshold, tolerance, entries };
  if (outDir) writeReport(report, baselineDir, currentDir, outDir);
  return report;
}

const isChanged = (status) => status === 'changed' || status === 'slightly changed';
const LISTED = ['changed', 'slightly changed', 'added', 'removed'];

function groupOf(name) {
  const match = /__(\d+x\d+)(?:__|\.png$)/.exec(name);
  return match ? match[1] : 'phone portrait';
}

function writeReport(report, baselineDir, currentDir, outDir) {
  fs.mkdirSync(outDir, { recursive: true });
  for (const entry of report.entries) {
    for (const [dir, sub] of [[currentDir, 'current'], [baselineDir, 'baseline']]) {
      const from = dir && path.join(dir, entry.name);
      if (from && fs.existsSync(from) && (sub === 'current' || isChanged(entry.status) || entry.status === 'removed')) {
        const to = path.join(outDir, sub, entry.name);
        fs.mkdirSync(path.dirname(to), { recursive: true });
        fs.copyFileSync(from, to);
      }
    }
  }
  const count = (s) => report.entries.filter((e) => e.status === s).length;
  const lines = [
    '## Screenshot differences',
    '',
    report.hasBaseline
      ? `${count('changed')} changed, ${count('slightly changed')} slightly changed (${(report.threshold * 100).toFixed(2)} % of the pixels or less), ${count('added')} added, ${count('removed')} removed, ${count('same')} identical, ${count('not compared')} not compared.`
      : 'No baseline found; the contact sheet shows the current images only.',
    '',
  ];
  const listed = report.entries.filter((e) => LISTED.includes(e.status))
    .sort((a, b) => LISTED.indexOf(a.status) - LISTED.indexOf(b.status));
  if (listed.length) {
    lines.push('| Image | Status | Changed pixels |', '|---|---|---|');
    for (const e of listed) lines.push(`| ${e.name} | ${e.status} | ${e.share === undefined ? '' : `${(e.share * 100).toFixed(3)} %`} |`);
  }
  fs.writeFileSync(path.join(outDir, 'summary.md'), `${lines.join('\n')}\n`);
  fs.writeFileSync(path.join(outDir, 'summary.json'), JSON.stringify(report, null, 2));

  const esc = (s) => s.replace(/[&<>"]/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]));
  const img = (sub, name) => `<a href="${esc(`${sub}/${name}`)}"><img loading="lazy" src="${esc(`${sub}/${name}`)}"></a>`;
  const groups = new Map();
  for (const e of report.entries) {
    const g = groupOf(e.name);
    if (!groups.has(g)) groups.set(g, []);
    groups.get(g).push(e);
  }
  const sections = [...groups.entries()].map(([group, entries]) => {
    const cards = entries.map((e) => {
      const body = isChanged(e.status) && !e.sizeChanged
        ? `${img('baseline', e.name)}${img('current', e.name)}${img('diff', e.name)}`
        : isChanged(e.status) ? `${img('baseline', e.name)}${img('current', e.name)}`
          : e.status === 'removed' ? img('baseline', e.name) : img('current', e.name);
      const share = e.share ? ` ${(e.share * 100).toFixed(3)} %` : '';
      return `<figure class="${e.status.replace(' ', '-')}">${body}<figcaption>${esc(e.name)} <b>${e.status}</b>${share}</figcaption></figure>`;
    }).join('\n');
    return `<h2>${esc(group)}</h2>\n<div class="grid">${cards}</div>`;
  }).join('\n');
  fs.writeFileSync(path.join(outDir, 'index.html'), `<!DOCTYPE html>
<html lang="en"><head><meta charset="utf-8"><title>Screenshots</title>
<style>body{font:14px sans-serif;margin:16px}.grid{display:flex;flex-wrap:wrap;gap:12px}
figure{margin:0;border:1px solid #ccc;padding:4px}figure.changed,figure.added,figure.removed{border:3px solid #d33}figure.slightly-changed{border:3px solid #e90}
figure.not-compared{opacity:.6}
img{height:240px;margin-right:4px}figcaption{max-width:720px;word-break:break-all}</style></head>
<body><h1>Screenshots</h1><pre>${esc(lines.slice(2).join('\n'))}</pre>
${sections}
</body></html>
`);
}

function main(argv) {
  const positional = [];
  const options = { skip: [] };
  for (let i = 0; i < argv.length; i++) {
    if (argv[i] === '--threshold') options.threshold = Number(argv[++i]);
    else if (argv[i] === '--tolerance') options.tolerance = Number(argv[++i]);
    else if (argv[i] === '--skip') options.skip.push(argv[++i]);
    else positional.push(argv[i]);
  }
  if (positional.length !== 3) {
    console.error('usage: compare-screenshots.mjs <baseline dir> <current dir> <out dir> [--threshold 0.001] [--tolerance 0] [--skip <file name>]...');
    process.exit(2);
  }
  const [baselineDir, currentDir, outDir] = positional;
  const report = compareDirectories(baselineDir, currentDir, { ...options, outDir });
  process.stdout.write(fs.readFileSync(path.join(outDir, 'summary.md'), 'utf8'));
  return report;
}

if (import.meta.url === pathToFileURL(process.argv[1] ?? '').href) main(process.argv.slice(2));
