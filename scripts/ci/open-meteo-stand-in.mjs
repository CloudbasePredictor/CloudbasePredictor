#!/usr/bin/env node
// A local stand-in for Open-Meteo, for apps on an emulator (scripts/ci/update-check.sh). It is the
// HTTP proxy of the emulator: it answers the forecast requests to api.open-meteo.com from the
// recording that the app bundles, with the dates moved to today, and refuses every other host and
// path, so nothing goes out. The app must trust the CA that signed the certificate given here.
//
// The proxy listens on the loopback of the emulator, and each connection comes here through its own
// `adb shell`. That works where the emulator cannot reach this machine and with its network off,
// so `adb reverse` or 10.0.2.2 are not needed.
//
// Usage: open-meteo-stand-in.mjs CERT KEY RECORDING LOG [PORT]   (runs until it gets SIGTERM; adb as root)
// Prints "ready" once it listens. Writes one line per request to LOG: `served <latitude>,<longitude>
// <model> <user agent>` or `refused <host or url>`.
import { spawn } from 'node:child_process';
import fs from 'node:fs';
import http from 'node:http';
import { Duplex } from 'node:stream';
import tls from 'node:tls';
import { pathToFileURL } from 'node:url';

export const OPEN_METEO_HOST = 'api.open-meteo.com';
const DEVICE_DIR = '/data/local/tmp/open-meteo-stand-in';
const DAY_MILLIS = 86_400_000;
const HOURS = 24;

const isoDate = (millis) => new Date(millis).toISOString().slice(0, 10);
const repeat = (values, count) => Array.from({ length: count }, (_, index) => values[index % values.length]);

/**
 * The answer to a forecast request: the recorded days one after another, again from the first when
 * more are asked for; a variable that was not recorded is null. The first day is today. The place gets the time zone in which it is noon at
 * [nowMillis], so its day neither ends during a check nor differs from the UTC day of the device.
 */
export function forecastAnswer(recording, query, nowMillis) {
  const days = Number(query.get('forecast_days') ?? 7);
  if (!Number.isInteger(days) || days < 1 || days > 16) throw new RangeError('forecast_days');
  const offsetHours = 12 - new Date(nowMillis).getUTCHours();
  const block = (recorded, names, perDay) => {
    const count = days * perDay;
    const time = repeat(recorded.time, count)
      .map((value, index) => isoDate(nowMillis + Math.floor(index / perDay) * DAY_MILLIS) + value.slice(10));
    return { time, ...Object.fromEntries(names.map((name) => [name, repeat(recorded[name] ?? [null], count)])) };
  };
  const names = (key) => (query.get(key) ?? '').split(',').filter(Boolean);
  return {
    latitude: Number(query.get('latitude')),
    longitude: Number(query.get('longitude')),
    elevation: recording.elevation,
    utc_offset_seconds: offsetHours * 3600,
    // POSIX names count the other way: Etc/GMT-5 is five hours ahead of UTC.
    timezone: offsetHours === 0 ? 'Etc/GMT' : `Etc/GMT${offsetHours > 0 ? '-' : '+'}${Math.abs(offsetHours)}`,
    hourly: block(recording.hourly, names('hourly'), HOURS),
    ...(query.has('daily') ? { daily: block(recording.daily, names('daily'), 1) } : {}),
  };
}

/** The proxy server; hand it connections with `emit('connection', stream)` or let it listen. */
export function createStandIn({ cert, key, recording, log, now = Date.now }) {
  const secureContext = tls.createSecureContext({ cert, key });
  const site = http.createServer((request, response) => {
    const url = new URL(request.url, `https://${OPEN_METEO_HOST}`);
    const isForecast = request.method === 'GET' && url.pathname === '/v1/forecast'
      && /^-?[\d.]+$/.test(url.searchParams.get('latitude') ?? '');
    let answer;
    try {
      answer = isForecast ? forecastAnswer(recording, url.searchParams, now()) : null;
    } catch (error) {
      if (!(error instanceof RangeError)) throw error;
    }
    if (!answer) {
      log(`refused ${request.method} ${url}`);
      response.writeHead(404, { 'content-type': 'application/json', connection: 'close' });
      response.end('{"error":true,"reason":"not served by the stand-in"}');
      return;
    }
    const { searchParams } = url;
    log(`served ${searchParams.get('latitude')},${searchParams.get('longitude')} `
      + `${searchParams.get('models') ?? 'best_match'} ${request.headers['user-agent'] ?? '-'}`);
    response.writeHead(200, { 'content-type': 'application/json; charset=utf-8', connection: 'close' });
    response.end(JSON.stringify(answer));
  });
  const proxy = http.createServer((request, response) => {
    log(`refused ${request.method} ${request.url}`);
    response.writeHead(403, { connection: 'close' }).end();
  });
  proxy.on('connect', (request, stream) => {
    stream.on('error', () => stream.destroy());
    if (request.url !== `${OPEN_METEO_HOST}:443`) {
      log(`refused ${request.url}`);
      stream.end('HTTP/1.1 403 Forbidden\r\n\r\n');
      return;
    }
    stream.write('HTTP/1.1 200 Connection established\r\n\r\n');
    const secure = new tls.TLSSocket(stream, { isServer: true, secureContext });
    secure.on('error', (error) => {
      log(`failed TLS ${error.code ?? error.message}`);
      stream.destroy();
    });
    site.emit('connection', secure);
  });
  return proxy;
}

/** Listens on the loopback of the device and gives each connection to [server]. Returns the stop function. */
async function listenOnDevice(server, port) {
  const adbShell = (script) => spawn('adb', ['shell', '-T', script], { stdio: ['pipe', 'pipe', 'inherit'] });
  // One run of this script per connection, with the socket as its input and output.
  const accept = 'mkfifo $$.up $$.down; echo $$ > queue; cat $$.down & cat > $$.up; wait';
  const listener = adbShell(`mkdir -p ${DEVICE_DIR} && cd ${DEVICE_DIR} && mkfifo queue && echo '${accept}' > accept.sh \
    && { nc -s 127.0.0.1 -p ${port} -L sh accept.sh & echo $! > pid; } && echo ready && exec cat 0<>queue`);
  await new Promise((resolve, reject) => {
    let pending = '';
    listener.once('exit', (status) => reject(new Error(`the listener on the device ended (${status})`)));
    listener.stdout.on('data', (chunk) => {
      const lines = (pending + chunk).split('\n');
      pending = lines.pop();
      for (const line of lines) {
        if (line === 'ready') {
          resolve();
        } else if (/^\d+$/.test(line)) {
          const pipe = adbShell(`cd ${DEVICE_DIR} && { cat ${line}.up & exec cat > ${line}.down; }`);
          const stream = Duplex.from({ readable: pipe.stdout, writable: pipe.stdin });
          stream.on('error', () => pipe.kill());
          server.emit('connection', stream);
        }
      }
    });
  });
  return () => listener.kill();
}

if (process.argv[1] && import.meta.url === pathToFileURL(fs.realpathSync(process.argv[1])).href) {
  const [cert, key, recording, logFile, port = '18080'] = process.argv.slice(2);
  if (!logFile) {
    console.error('usage: open-meteo-stand-in.mjs CERT KEY RECORDING LOG [PORT]');
    process.exit(2);
  }
  const server = createStandIn({
    cert: fs.readFileSync(cert),
    key: fs.readFileSync(key),
    recording: JSON.parse(fs.readFileSync(recording, 'utf8')),
    log: (line) => fs.appendFileSync(logFile, `${line}\n`),
  });
  const stop = await listenOnDevice(server, Number(port));
  process.on('SIGTERM', () => { stop(); process.exit(0); });
  console.log('ready');
}
