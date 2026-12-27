import assert from 'node:assert/strict';
import fs from 'node:fs';
import net from 'node:net';
import test from 'node:test';
import { createStandIn, forecastAnswer, recordedAnswer } from './open-meteo-stand-in.mjs';

const recording = JSON.parse(fs.readFileSync(
  new URL('../../app/src/main/assets/simulated/brauneck_showcase.json', import.meta.url), 'utf8',
));
const query = (text) => new URLSearchParams(text);

test('moves the recorded days to today and repeats them for a longer forecast', () => {
  const now = Date.parse('2027-02-27T22:30:00Z');
  const answer = forecastAnswer(recording, query(
    'latitude=45.0&longitude=-30.0&hourly=temperature_2m,not_recorded&daily=temperature_2m_max&forecast_days=7'), now);
  assert.equal(answer.hourly.time.length, 7 * 24);
  assert.equal(answer.hourly.time[0], '2027-02-27T00:00');
  assert.equal(answer.hourly.time.at(-1), '2027-03-05T23:00');
  assert.deepEqual(answer.daily.time.slice(0, 3), ['2027-02-27', '2027-02-28', '2027-03-01']);
  assert.equal(answer.daily.temperature_2m_max[6], recording.daily.temperature_2m_max[1]);
  assert.deepEqual(answer.hourly.temperature_2m.slice(5 * 24, 6 * 24), recording.hourly.temperature_2m.slice(0, 24));
  assert.deepEqual(new Set(answer.hourly.not_recorded), new Set([null]));
  // It is noon at the place, so the day does not end during a check.
  assert.equal(answer.utc_offset_seconds, -10 * 3600);
  assert.equal(answer.timezone, 'Etc/GMT+10');
});

test('answers with the recording of the asked place, its dates and values unchanged', () => {
  const place = (latitude, longitude) => ({
    latitude, longitude, hourly: { time: Array.from({ length: 48 }, (_, hour) => `hour ${hour}`), pressure_msl: Array(48).fill(1013) },
  });
  const pair = [place(45.99, 8.95), place(47.47, 8.54)];
  const recordings = [place(43.96, 6.52), pair];
  const answer = recordedAnswer(recordings, query('latitude=43.975&longitude=6.52&hourly=pressure_msl,not_recorded&forecast_days=1'));
  assert.deepEqual(answer.hourly.time, recordings[0].hourly.time.slice(0, 24));
  assert.deepEqual(answer.hourly.pressure_msl, Array(24).fill(1013));
  assert.deepEqual(answer.hourly.not_recorded, Array(24).fill(null));
  assert.equal(recordedAnswer(recordings, query('latitude=46.0,47.48&longitude=8.96,8.54&hourly=pressure_msl&forecast_days=2')).length, 2);
  assert.equal(recordedAnswer(recordings, query('latitude=43.975&longitude=6.52&hourly=pressure_msl&forecast_days=3')), null);
  assert.equal(recordedAnswer(recordings, query('latitude=10&longitude=6.52&hourly=pressure_msl&forecast_days=1')), null);
});

test('refuses every other host', async (t) => {
  const lines = [];
  const server = createStandIn({ answerTo: () => null, log: (line) => lines.push(line) });
  await new Promise((resolve) => { server.listen(0, '127.0.0.1', resolve); });
  t.after(() => server.close());
  const ask = (request) => new Promise((resolve, reject) => {
    const socket = net.connect(server.address().port, '127.0.0.1', () => socket.write(request));
    let answer = '';
    socket.on('data', (chunk) => { answer += chunk; }).on('end', () => resolve(answer)).on('error', reject);
  });
  assert.match(await ask('CONNECT geocoding-api.open-meteo.com:443 HTTP/1.1\r\n\r\n'), /^HTTP\/1\.1 403/);
  assert.match(await ask('GET http://example.com/ HTTP/1.1\r\nHost: example.com\r\n\r\n'), /^HTTP\/1\.1 403/);
  assert.deepEqual(lines, ['refused geocoding-api.open-meteo.com:443', 'refused GET http://example.com/']);
});
