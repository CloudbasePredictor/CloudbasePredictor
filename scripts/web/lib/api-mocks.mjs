import { Buffer } from "node:buffer";
import { existsSync, readFileSync } from "node:fs";
import { join, relative } from "node:path";
import {
  FOEHN_SECTOR_POINTS,
  TERRAIN_CELL_URL,
  foehnPressureBody,
  forecastFixtureForToday,
  gateAnswerDate,
  isFoehnPressureRequest,
  repeatForecastDay,
  terrainCellBody,
  withDailyHigh,
} from "../forecast-fixture.mjs";
import { BrowserGoneError } from "./cdp-client.mjs";
import { MOCK_LOCATION, forecastFixturePath, launchSitesFixtureDirectory, repositoryRoot } from "./config.mjs";
import { pageNow } from "./page-clock.mjs";

const MAP_STYLE_HOST = "tiles.openfreemap.org";
const GEOCODING_HOST = "geocoding-api.open-meteo.com";
const OTHER_MAP_HOSTS = ["tile.opentopomap.org", "gibs.earthdata.nasa.gov", "server.arcgisonline.com"];
const LAUNCH_SITES_URLS = [
  "https://cloudbasepredictor.github.io/launch-sites/v2/",
  "https://openlaunches.org/v2/",
];
const MOCK_LAUNCH_SITES_SIGNATURE = Buffer.alloc(64);

// Only gate pages accept the dummy signature. Digests and all other verification still use WebCrypto.
export function installMockLaunchSiteVerification(client) {
  return client.send("Page.addScriptToEvaluateOnNewDocument", {
    source: `(() => {
      const subtle = globalThis.crypto?.subtle;
      if (!subtle) return;
      const verify = subtle.verify.bind(subtle);
      subtle.verify = (algorithm, key, signature, data) => {
        if (algorithm === "Ed25519" && signature.byteLength === 64 &&
            new Uint8Array(signature).every(byte => byte === 0)) {
          return Promise.resolve(true);
        }
        return verify(algorithm, key, signature, data);
      };
    })();`,
  });
}
// Nothing outside the distribution answers for real, so an outage elsewhere cannot fail this gate.
export const EXTERNAL_REQUESTS = [{ urlPattern: "https://*", requestStage: "Request" }];
// One transparent pixel.
const MAP_TILE =
  "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==";
// Open-Meteo's metadata file of one model, for example /data/dwd_icon_d2/static/meta.json.
const MODEL_RUN_PATH = /^\/data\/([a-z0-9_]+)\/static\/meta\.json$/u;

export function installDeterministicApiMocks(client) {
  if (!existsSync(forecastFixturePath)) {
    throw new Error(`Forecast fixture does not exist: ${relative(repositoryRoot, forecastFixturePath)}`);
  }
  const forecastBody = forecastFixtureForToday(forecastFixturePath);
  const state = {
    forecastRequests: 0,
    forecastRequestParams: [],
    // Requests for the metadata file of a model, which names its latest run, and their paths.
    modelRunRequests: 0,
    modelRunPaths: [],
    // The answered run is this much later than by the page clock, or earlier for a page whose clock is set back.
    modelRunClockOffsetMillis: 0,
    // The forecast and the foehn answers are dated this much later than the page clock, for a page whose clock is set
    // further ahead.
    pageClockOffsetMillis: 0,
    // The cell of each requested file of the terrain grid, such as "47/11".
    terrainRequests: [],
    // While true the files of the terrain grid cannot be loaded.
    terrainDown: false,
    // The files of the launch sites asked for, such as "manifest.json".
    launchSiteRequests: [],
    // The points of each foehn pressure request: [[latitude, longitude], ...].
    foehnRequests: [],
    failures: [],
    offline: false,
    offlineRequests: 0,
    // null while the forecast may be for any place, as after a tap on a launch site of the live dataset.
    location: MOCK_LOCATION,
    model: "icon_seamless",
    // The number of days that a request must ask for.
    forecastDays: 7,
    // The index of a day that is much warmer than the others.
    warmDay: undefined,
    // The daily high in the answers for a model, to tell its forecast from the recorded one.
    dailyHighs: {},
    // Today at the forecast location.
    get today() { return JSON.parse(forecastBody(gateAnswerDate(this, pageNow()))).daily.time[0]; },
    // While this promise is pending the forecast gets no answer.
    forecastGate: undefined,
    // "ok", "style-down" or "tiles-down".
    mapProvider: "ok",
    failedTiles: 0,
    // The town search of the map: "ok", "offline" or "error", and the names asked for.
    geocoding: "ok",
    geocodingQueries: [],
  };

  client.on("Fetch.requestPaused", (params) => {
    void fulfillDeterministicApiRequest(client, params, forecastBody, state)
      .catch(async (error) => {
        // The scenario tells that itself.
        if (error instanceof BrowserGoneError) return;
        const message = error instanceof Error ? error.message : String(error);
        // The page navigated away while the request was paused: nobody waits for the answer.
        if (message.includes("Invalid InterceptionId")) return;
        state.failures.push(message);
        try {
          await client.send("Fetch.failRequest", {
            requestId: params.requestId,
            errorReason: "Failed",
          });
        } catch {
          // The request may already have been completed while reporting the mock failure.
        }
      });
  });
  return state;
}

// Like Open-Meteo: the DWD paths redirect to their native grid, and the file names the latest run.
// The run came 90 minutes after it started, half an hour before the page clock, shifted by
// modelRunClockOffsetMillis, so the next one is due three hours later.
async function fulfillModelRunRequest(client, params, url, state) {
  const method = params.request.method;
  const [, metaPath] = url.pathname.match(MODEL_RUN_PATH);
  const corsHeaders = [
    { name: "Access-Control-Allow-Headers", value: "*" },
    { name: "Access-Control-Allow-Methods", value: "GET, OPTIONS" },
    { name: "Access-Control-Allow-Origin", value: "*" },
  ];
  const answer = (responseCode, responsePhrase, headers, body = "") => client.send("Fetch.fulfillRequest", {
    requestId: params.requestId,
    responseCode,
    responsePhrase,
    responseHeaders: [...corsHeaders, ...headers],
    body: Buffer.from(body, "utf8").toString("base64"),
  });
  if (method === "OPTIONS") {
    await answer(200, "OK", []);
    return;
  }
  if (metaPath.startsWith("dwd_") && !metaPath.endsWith("_native")) {
    const target = new URL(url);
    target.pathname = `/data/${metaPath}_native/static/meta.json`;
    await answer(307, "Temporary Redirect", [{ name: "Location", value: target.href }]);
    return;
  }
  state.modelRunRequests++;
  state.modelRunPaths.push(metaPath);
  const nowSeconds = Math.floor((pageNow() + state.modelRunClockOffsetMillis) / 1_000);
  const availableAt = nowSeconds - 30 * 60;
  const metadata = {
    last_run_initialisation_time: availableAt - 90 * 60,
    last_run_availability_time: availableAt,
    last_run_modification_time: availableAt,
    update_interval_seconds: 3 * 3_600,
    temporal_resolution_seconds: 3_600,
  };
  await answer(200, "OK", [{ name: "Content-Type", value: "application/json; charset=utf-8" }], JSON.stringify(metadata));
}

async function fulfillDeterministicApiRequest(client, params, forecastBody, state) {
  const url = new URL(params.request.url);
  if (url.pathname.endsWith(".wasm")) {
    await state.answerModule(params.requestId, url.pathname);
    return;
  }
  const method = params.request.method;
  const isPreflight = method === "OPTIONS";
  const launchSitesBase = LAUNCH_SITES_URLS.find(base => url.href.startsWith(base));
  let body;
  if (url.hostname === "api.open-meteo.com" && MODEL_RUN_PATH.test(url.pathname)) {
    await fulfillModelRunRequest(client, params, url, state);
    return;
  }
  if (url.hostname === "api.open-meteo.com" && isFoehnPressureRequest(url)) {
    if (method !== "OPTIONS") recordFoehnRequest(url, state);
    if (state.offline) {
      await client.send("Fetch.failRequest", { requestId: params.requestId, errorReason: "InternetDisconnected" });
      return;
    }
    body = isPreflight ? "{}" : foehnPressureBody(url, gateAnswerDate(state, pageNow()));
  } else if (url.hostname === "api.open-meteo.com") {
    validateForecastMockRequest(url, method, state);
    if (!isPreflight) await state.forecastGate;
    if (state.offline) {
      if (!isPreflight) state.offlineRequests++;
      await client.send("Fetch.failRequest", { requestId: params.requestId, errorReason: "InternetDisconnected" });
      return;
    }
    // The recorded day again for each day that the request asks for.
    body = isPreflight ? "{}" : repeatForecastDay(
      forecastBody(gateAnswerDate(state, pageNow())), Number(url.searchParams.get("forecast_days")), state.warmDay,
    );
    const dailyHigh = state.dailyHighs[url.searchParams.get("models")];
    if (!isPreflight && dailyHigh !== undefined) body = withDailyHigh(body, dailyHigh);
  } else if (url.hostname === GEOCODING_HOST) {
    if (!isPreflight) state.geocodingQueries.push(url.searchParams.get("name"));
    if (state.geocoding === "offline") {
      await client.send("Fetch.failRequest", { requestId: params.requestId, errorReason: "InternetDisconnected" });
      return;
    }
    if (state.geocoding === "error" && !isPreflight) {
      await client.send("Fetch.fulfillRequest", {
        requestId: params.requestId,
        responseCode: 500,
        responseHeaders: [{ name: "Access-Control-Allow-Origin", value: "*" }],
        body: Buffer.from("{}").toString("base64"),
      });
      return;
    }
    body = isPreflight ? "{}" : geocodingBody(url.searchParams.get("name"));
  } else if (TERRAIN_CELL_URL.test(url.href)) {
    const [, south, west] = url.href.match(TERRAIN_CELL_URL);
    if (!isPreflight) state.terrainRequests.push(`${south}/${west}`);
    if (state.offline || state.terrainDown) {
      await client.send("Fetch.failRequest", { requestId: params.requestId, errorReason: "InternetDisconnected" });
      return;
    }
    body = isPreflight ? "{}" : terrainCellBody(Number(south), Number(west));
  } else if (launchSitesBase) {
    const path = url.pathname.slice(new URL(launchSitesBase).pathname.length).replace(/^combined-by-sa\//u, "");
    if (!isPreflight) state.launchSiteRequests.push(path);
    if (state.offline) {
      await client.send("Fetch.failRequest", { requestId: params.requestId, errorReason: "InternetDisconnected" });
      return;
    }
    body = isPreflight ? "{}" : path === "manifest.json.sig"
      ? MOCK_LAUNCH_SITES_SIGNATURE
      : readFileSync(path.startsWith("translations/en/")
        ? join(launchSitesFixtureDirectory, "..", path)
        : join(launchSitesFixtureDirectory, path));
  } else if (url.hostname === MAP_STYLE_HOST) {
    const isTile = url.pathname.startsWith("/styles/tile/");
    if (state.mapProvider === "style-down" || (isTile && state.mapProvider === "tiles-down")) {
      if (isTile) state.failedTiles++;
      await client.send("Fetch.failRequest", { requestId: params.requestId, errorReason: "InternetDisconnected" });
      return;
    }
    body = isTile ? MAP_TILE : JSON.stringify({
      version: 8,
      sources: {
        tiles: { type: "raster", tiles: [`https://${MAP_STYLE_HOST}/styles/tile/{z}/{x}/{y}.png`], tileSize: 256 },
      },
      layers: [
        { id: "background", type: "background", paint: { "background-color": "#dfeccd" } },
        { id: "tiles", type: "raster", source: "tiles" },
      ],
    });
  } else if (OTHER_MAP_HOSTS.some((host) => url.hostname.endsWith(host))) {
    body = MAP_TILE;
  } else {
    throw new Error(`Unexpected request to ${url.origin}${url.pathname}`);
  }

  await client.send("Fetch.fulfillRequest", {
    requestId: params.requestId,
    responseCode: 200,
    responsePhrase: "OK",
    responseHeaders: [
      { name: "Access-Control-Allow-Headers", value: "*" },
      { name: "Access-Control-Allow-Methods", value: "GET, OPTIONS" },
      { name: "Access-Control-Allow-Origin", value: "*" },
      { name: "Cache-Control", value: "no-store" },
      { name: "Content-Type", value: responseContentType(body) },
      { name: "Timing-Allow-Origin", value: "*" },
    ],
    body: Buffer.from(body, body === MAP_TILE ? "base64" : "utf8").toString("base64"),
  });
}

function responseContentType(body) {
  if (body === MAP_TILE) return "image/png";
  if (body === MOCK_LAUNCH_SITES_SIGNATURE) return "application/octet-stream";
  return "application/json; charset=utf-8";
}

/** Towns of the mock geocoder: one town whose name starts with the typed text, none for anything else. */
function geocodingBody(name) {
  const town = { name: "Braunsried", latitude: 48.27, longitude: 10.62, admin1: "Bavaria", country: "Germany" };
  return JSON.stringify(town.name.toLowerCase().startsWith((name ?? "").toLowerCase()) ? { results: [town] } : {});
}

/** The foehn request names only the fixed points of one sector, never the place of the user. */
function recordFoehnRequest(url, state) {
  const [latitudes, longitudes] = ["latitude", "longitude"]
    .map((name) => (url.searchParams.get(name) ?? "").split(",").map(Number));
  const points = latitudes.map((latitude, index) => [latitude, longitudes[index]]);
  state.foehnRequests.push(points);
  const isSector = FOEHN_SECTOR_POINTS.some((sector) =>
    points.length === sector.length && sector.every((point, index) =>
      Math.abs(point[0] - points[index][0]) < 1e-6 && Math.abs(point[1] - points[index][1]) < 1e-6));
  if (!isSector) state.failures.push(`Unexpected foehn points: ${JSON.stringify(points)}`);
  const expected = { models: "icon_seamless", forecast_days: "5", timezone: "Europe/Zurich" };
  for (const [name, value] of Object.entries(expected)) {
    if (url.searchParams.get(name) !== value) {
      state.failures.push(`Unexpected foehn ${name}: ${url.searchParams.get(name)}`);
    }
  }
}

function validateForecastMockRequest(url, method, state) {
  if (method !== "GET" && method !== "OPTIONS") {
    state.failures.push(`Unexpected forecast method: ${method}`);
    return;
  }
  if (url.pathname !== "/v1/forecast") {
    state.failures.push(`Unexpected forecast endpoint: ${url.pathname}`);
  }
  if (method === "OPTIONS") return;

  const request = {
    latitude: url.searchParams.get("latitude"),
    longitude: url.searchParams.get("longitude"),
    model: url.searchParams.get("models"),
    forecastDays: url.searchParams.get("forecast_days"),
    timezone: url.searchParams.get("timezone"),
    hasHourlyChartData: url.searchParams.get("hourly")?.includes("temperature_1000hPa") === true,
  };
  state.forecastRequests++;
  state.forecastRequestParams.push(request);
  if (state.location !== null && Math.abs(Number(request.latitude) - state.location.latitude) >= 0.000001) {
    state.failures.push(`Unexpected forecast latitude: ${request.latitude}`);
  }
  if (state.location !== null && Math.abs(Number(request.longitude) - state.location.longitude) >= 0.000001) {
    state.failures.push(`Unexpected forecast longitude: ${request.longitude}`);
  }
  if (request.model !== state.model) {
    state.failures.push(`Unexpected forecast model: ${request.model}`);
  }
  if (request.forecastDays !== String(state.forecastDays)) {
    state.failures.push(`Unexpected forecast horizon: ${request.forecastDays}`);
  }
  if (request.timezone !== "auto") {
    state.failures.push(`Unexpected forecast timezone: ${request.timezone}`);
  }
  if (!request.hasHourlyChartData) {
    state.failures.push("Forecast request does not include pressure-level chart data");
  }
}
