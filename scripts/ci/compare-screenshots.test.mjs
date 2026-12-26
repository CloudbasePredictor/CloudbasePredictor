import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import test from 'node:test';
import { compareDirectories, decodePng, diffImages, encodePng } from './compare-screenshots.mjs';

function image(width, height, paint = () => [10, 20, 30, 255]) {
  const data = Buffer.alloc(width * height * 4);
  for (let y = 0; y < height; y++) {
    for (let x = 0; x < width; x++) data.set(paint(x, y), (y * width + x) * 4);
  }
  return { width, height, data };
}

const gradient = (x, y) => [x * 7 % 256, y * 13 % 256, (x * y) % 256, 255];

test('decodes what it encodes with every PNG filter', () => {
  const source = image(23, 17, gradient);
  for (const filter of [0, 1, 2, 3, 4]) {
    const decoded = decodePng(encodePng(source, filter));
    assert.equal(decoded.width, 23);
    assert.deepEqual(decoded.data, source.data, `filter ${filter}`);
  }
});

test('counts changed pixels and marks their box', () => {
  const before = image(10, 10);
  const after = image(10, 10, (x, y) => (x >= 2 && x < 4 && y === 5 ? [200, 0, 0, 255] : [10, 20, 30, 255]));
  const result = diffImages(before, after);
  assert.equal(result.changed, 2);
  assert.equal(result.share, 0.02);
  assert.deepEqual(result.box, { left: 2, top: 5, right: 3, bottom: 5 });
  assert.equal(diffImages(before, after, 200).changed, 0);
  assert.equal(diffImages(before, image(10, 11)).sizeChanged, true);
});

test('lists every image that is not identical, skips the named ones and writes a contact sheet', () => {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), 'compare-screenshots-'));
  const base = path.join(root, 'base');
  const current = path.join(root, 'current');
  const out = path.join(root, 'out');
  fs.mkdirSync(base); fs.mkdirSync(current);
  const write = (dir, name, img) => fs.writeFileSync(path.join(dir, name), encodePng(img));
  write(base, 'same__800x1280__en.png', image(40, 40, gradient));
  write(current, 'same__800x1280__en.png', image(40, 40, gradient));
  write(base, 'slight.png', image(100, 100));
  write(current, 'slight.png', image(100, 100, (x, y) => (x === 0 && y === 0 ? [0, 0, 0, 255] : [10, 20, 30, 255])));
  write(base, 'changed.png', image(10, 10));
  write(current, 'changed.png', image(10, 10, (x) => (x < 5 ? [0, 0, 0, 255] : [10, 20, 30, 255])));
  write(base, 'map__731x411.png', image(4, 4));
  write(current, 'map__731x411.png', image(4, 4, () => [0, 0, 0, 255]));
  fs.mkdirSync(path.join(base, 'shots')); fs.mkdirSync(path.join(current, 'shots'));
  write(base, 'shots/map_selected_point.png', image(4, 4));
  write(current, 'shots/map_selected_point.png', image(4, 4, () => [0, 0, 0, 255]));
  // Only a whole file name is skipped, never a part of one or a pattern.
  write(base, 'shots/map_selected_point_dark.png', image(4, 4));
  write(current, 'shots/map_selected_point_dark.png', image(4, 4, () => [0, 0, 0, 255]));
  write(base, 'removed.png', image(4, 4));
  write(current, 'added.png', image(4, 4));

  const report = compareDirectories(base, current, {
    outDir: out,
    skip: ['map__731x411.png', 'map_selected_point.png', '.*'],
  });
  const status = Object.fromEntries(report.entries.map((e) => [e.name, e.status]));
  assert.deepEqual(status, {
    'added.png': 'added',
    'changed.png': 'changed',
    'map__731x411.png': 'not compared',
    'removed.png': 'removed',
    'same__800x1280__en.png': 'same',
    'shots/map_selected_point.png': 'not compared',
    'shots/map_selected_point_dark.png': 'changed',
    'slight.png': 'slightly changed',
  });
  assert.ok(fs.existsSync(path.join(out, 'diff', 'changed.png')));
  assert.ok(fs.existsSync(path.join(out, 'diff', 'slight.png')));
  const html = fs.readFileSync(path.join(out, 'index.html'), 'utf8');
  assert.match(html, /<h2>800x1280<\/h2>/);
  assert.match(html, /<h2>731x411<\/h2>/);
  const summary = fs.readFileSync(path.join(out, 'summary.md'), 'utf8');
  assert.match(summary, /2 changed, 1 slightly changed .*, 1 added, 1 removed, 1 identical, 2 not compared/);
  assert.match(summary, /\| slight\.png \| slightly changed \|/);
});

test('passes without a baseline', () => {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), 'compare-screenshots-'));
  const current = path.join(root, 'current');
  fs.mkdirSync(current);
  fs.writeFileSync(path.join(current, 'a.png'), encodePng(image(2, 2)));
  const report = compareDirectories(path.join(root, 'missing'), current, { outDir: path.join(root, 'out') });
  assert.equal(report.hasBaseline, false);
  assert.match(fs.readFileSync(path.join(root, 'out', 'summary.md'), 'utf8'), /No baseline found/);
});
