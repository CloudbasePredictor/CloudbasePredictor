import { isAbsolute, relative, sep } from "node:path";

export function sum(values) {
  return values.reduce((total, value) => total + value, 0);
}

export function formatBytes(bytes) {
  if (bytes < 1000) return `${bytes} B`;
  if (bytes < 1_000_000) return `${(bytes / 1000).toFixed(1)} kB`;
  return `${(bytes / 1_000_000).toFixed(2)} MB`;
}

export function formatRatio(value) {
  return `${(value * 100).toFixed(1)}%`;
}

export function toPosix(path) {
  return path.split(sep).join("/");
}

export function isInside(parent, child) {
  const path = relative(parent, child);
  return path !== ".." && !path.startsWith(`..${sep}`) && !isAbsolute(path);
}

export function delay(milliseconds) {
  return new Promise((resolveDelay) => setTimeout(resolveDelay, milliseconds));
}
