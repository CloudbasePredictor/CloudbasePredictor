import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import test from 'node:test';
import { failedTests, summarize } from './failed-tests.mjs';

// The unit test runner puts the message in an attribute, the device runner only in the text.
const UNIT = `<?xml version="1.0" encoding="UTF-8"?>
<testsuite name="com.example.CacheTest" tests="3" failures="1" errors="0">
  <testcase name="passes" classname="com.example.CacheTest" time="0.1"/>
  <testcase name="keeps a &lt;row&gt; &gt; 1" classname="com.example.CacheTest" time="0.1">
    <failure message="expected:&lt;1&gt; but was:&lt;2&gt;&#10;second line" type="java.lang.AssertionError">java.lang.AssertionError: x
	at com.example.CacheTest</failure>
  </testcase>
  <testcase name="also passes" classname="com.example.CacheTest" time="0.1"></testcase>
  <system-out><![CDATA[<testcase name="printed" classname="x"><failure message="not a test"/>]]></system-out>
</testsuite>`;
const DEVICE = `<testsuite name="com.example.MapTest"><testcase name="opens" classname="com.example.MapTest" time="1">
<failure>
androidx.test.espresso.NoMatchingViewException: No view with \`Save\`
at com.example.MapTest.opens(MapTest.kt:12)
</failure></testcase><testcase name="ends" classname="com.example.MapTest"><error/></testcase></testsuite>`;

test('names the failed tests with the first line of the message', () => {
  assert.deepEqual(failedTests(UNIT), [
    { name: 'com.example.CacheTest.keeps a <row> > 1', message: 'expected:<1> but was:<2>' },
  ]);
  assert.deepEqual(failedTests(DEVICE), [
    {
      name: 'com.example.MapTest.opens',
      message: 'androidx.test.espresso.NoMatchingViewException: No view with `Save`',
    },
    { name: 'com.example.MapTest.ends', message: 'no message' },
  ]);
});

test('reads a failure text of many megabytes', () => {
  const long = 'x'.repeat(12_000_000);
  for (const body of [`first line\n${long}`, `<![CDATA[first line\n${long}]]>\n${long}`]) {
    assert.deepEqual(failedTests(`<testcase name="big"><failure>${body}</failure></testcase>`), [
      { name: 'big', message: 'first line' },
    ]);
  }
});

test('reads the result files of every directory and lists a repeated failure once', () => {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), 'failed-tests-'));
  fs.mkdirSync(path.join(root, 'a/debug'), { recursive: true });
  fs.mkdirSync(path.join(root, 'b'));
  fs.writeFileSync(path.join(root, 'a/debug/TEST-cache.xml'), UNIT);
  fs.writeFileSync(path.join(root, 'b/TEST-cache.xml'), UNIT);
  fs.writeFileSync(path.join(root, 'b/TEST-map.xml'), DEVICE);
  fs.writeFileSync(path.join(root, 'b/other.xml'), DEVICE.replaceAll('MapTest', 'Other'));
  const summary = summarize([path.join(root, 'a'), path.join(root, 'b'), path.join(root, 'missing')]);
  assert.equal(summary.match(/^- /gm).length, 3);
  assert.match(summary, /^- `com\.example\.CacheTest\.keeps a <row> > 1`: `expected:<1> but was:<2>`$/m);
  assert.match(summary, /`` androidx.*No view with `Save` ``$/m);
  assert.doesNotMatch(summary, /Other|printed/);
});

test('says so when no test failed', () => {
  assert.match(summarize([path.join(os.tmpdir(), 'failed-tests-missing')]), /None in 0 result files/);
});
