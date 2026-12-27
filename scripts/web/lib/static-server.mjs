import { createServer } from "node:http";
import { existsSync, readFileSync, renameSync, statSync, writeFileSync } from "node:fs";
import { extname, join, relative, resolve } from "node:path";
import { gzipSync } from "node:zlib";
import { config, distDirectory } from "./config.mjs";
import { transfers } from "./run-state.mjs";
import { delay, isInside, toPosix } from "./util.mjs";

const COMPRESSIBLE_EXTENSIONS = new Set([
  ".css",
  ".html",
  ".js",
  ".json",
  ".map",
  ".mjs",
  ".svg",
  ".wasm",
]);
const CONTENT_TYPES = new Map([
  [".css", "text/css; charset=utf-8"],
  [".html", "text/html; charset=utf-8"],
  [".ico", "image/x-icon"],
  [".js", "text/javascript; charset=utf-8"],
  [".json", "application/json; charset=utf-8"],
  [".map", "application/json; charset=utf-8"],
  [".mjs", "text/javascript; charset=utf-8"],
  [".png", "image/png"],
  [".svg", "image/svg+xml"],
  [".wasm", "application/wasm"],
  [".webmanifest", "application/manifest+json; charset=utf-8"],
]);

/** Where the app finds the launch sites. */
export const LAUNCH_SITES_PATH = "data/launch-sites";

/**
 * Serves the distribution, with the snapshot of [launchSitesDirectory], if any, in place of its own launch sites.
 * Compressing it takes a second, so the servers of a run share the results through [gzipDirectory].
 */
export async function startStaticServer({ gzipDirectory, launchSitesDirectory }) {
  const basePath = normalizeBasePath(config.basePath);
  const compressed = (path, raw) => {
    const cached = join(gzipDirectory, `${path.replaceAll("/", "__")}.gz`);
    if (existsSync(cached)) return readFileSync(cached);
    const body = gzipSync(raw, { level: 9 });
    // Another server may read it already: the name appears with the whole file.
    writeFileSync(`${cached}.${process.pid}`, body);
    renameSync(`${cached}.${process.pid}`, cached);
    return body;
  };
  const staticServer = createServer((request, response) => {
    try {
      const url = new URL(request.url ?? "/", "http://127.0.0.1");
      if (!url.pathname.startsWith(basePath)) {
        response.writeHead(404).end("Not found");
        return;
      }
      // Like GitHub Pages, a folder answers with its index.html.
      const relativePath = decodeURIComponent(url.pathname.slice(basePath.length)).replace(/(^|\/)$/u, "$1index.html");
      const isReplaced = launchSitesDirectory !== undefined && relativePath.startsWith(`${LAUNCH_SITES_PATH}/`);
      const directory = isReplaced ? launchSitesDirectory : distDirectory;
      const file = resolve(directory, isReplaced ? relativePath.slice(LAUNCH_SITES_PATH.length + 1) : relativePath);
      if (!isInside(directory, file) || !existsSync(file) || !statSync(file).isFile()) {
        response.writeHead(404).end("Not found");
        return;
      }

      const raw = readFileSync(file);
      const supportsGzip = request.headers["accept-encoding"]?.includes("gzip") === true;
      const shouldCompress = supportsGzip && COMPRESSIBLE_EXTENSIONS.has(extname(file));
      const path = toPosix(join(isReplaced ? LAUNCH_SITES_PATH : "", relative(directory, file)));
      // The other launch sites have the same paths.
      const body = !shouldCompress ? raw
        : path.startsWith(LAUNCH_SITES_PATH) ? gzipSync(raw, { level: 9 }) : compressed(path, raw);
      transfers.push({
        path,
        bytes: raw.length,
        gzipBytes: shouldCompress ? body.length : raw.length,
      });
      response.writeHead(200, {
        "Cache-Control": "no-store",
        "Content-Type": contentType(file),
        "Content-Length": body.length,
        ...(shouldCompress ? { "Content-Encoding": "gzip", "Vary": "Accept-Encoding" } : {}),
      });
      response.end(body);
    } catch (error) {
      response.writeHead(500).end("Internal server error");
      console.error(error);
    }
  });
  await new Promise((resolveListen, reject) => {
    staticServer.once("error", reject);
    staticServer.listen(0, "127.0.0.1", resolveListen);
  });
  return { server: staticServer, port: staticServer.address().port };
}

function contentType(file) {
  return CONTENT_TYPES.get(extname(file)) ?? "application/octet-stream";
}

export function normalizeBasePath(path) {
  return `/${String(path).trim().replace(/^\/+|\/+$/gu, "")}/`;
}

export function transferMatchesMapLibre(transfer, pathPattern, contentMarkers) {
  if (pathPattern.test(transfer.path)) return true;
  if (extname(transfer.path) !== ".js") return false;
  const file = resolve(distDirectory, transfer.path);
  if (!isInside(distDirectory, file) || !existsSync(file)) return false;
  const contents = readFileSync(file, "utf8");
  return contentMarkers.some((marker) => contents.includes(marker));
}

export async function waitForTransferQuiet(quietMillis = 500, timeoutMillis = 5000) {
  const deadline = performance.now() + timeoutMillis;
  let previousCount = transfers.length;
  let quietSince = performance.now();
  while (performance.now() < deadline) {
    await delay(100);
    if (transfers.length !== previousCount) {
      previousCount = transfers.length;
      quietSince = performance.now();
    }
    if (performance.now() - quietSince >= quietMillis) return;
  }
  throw new Error(`Static asset transfers did not become quiet within ${timeoutMillis} ms`);
}
