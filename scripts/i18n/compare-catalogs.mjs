#!/usr/bin/env node
// Lists the English texts that only one of the two catalogs has: the Android resources
// (app/src/main/res/values/*.xml) and the English catalogs of the web app (webApp i18n, `val english... =`).
// The catalogs stay apart, so the texts are matched by their English wording, with placeholders,
// case, apostrophes and spacing made alike. It only reports: a text of one platform only is often
// right (a screen that the other platform does not have). Pass --fail to exit with 1 when there are any.
//
//   node scripts/i18n/compare-catalogs.mjs [--json] [--fail]

import { readdirSync, readFileSync } from "node:fs";
import { join, relative } from "node:path";
import { fileURLToPath } from "node:url";

const root = fileURLToPath(new URL("../..", import.meta.url));
export const ANDROID_VALUES_DIR = join(root, "app/src/main/res/values");
export const WEB_I18N_DIR = join(root, "webApp/src/commonMain/kotlin/com/cloudbasepredictor/web/i18n");

const XML_ENTITIES = { amp: "&", lt: "<", gt: ">", quot: '"', apos: "'" };

/** Removes every match of the pattern, again until none is left, so removals cannot join into a new match. */
function removeUntilStable(text, pattern) {
  let previous;
  do {
    previous = text;
    text = text.replace(pattern, "");
  } while (text !== previous);
  return text;
}

/** Unescapes the text of an Android string resource. */
export function androidText(raw) {
  let text = raw.replace(/<!\[CDATA\[([\s\S]*?)\]\]>/g, "$1");
  text = removeUntilStable(text, /<[^>]+>/g); // xliff:g and styling tags
  text = text.replace(/&(amp|lt|gt|quot|apos);/g, (_, name) => XML_ENTITIES[name]);
  text = text.replace(/&#(x?[0-9a-fA-F]+);/g, (_, code) =>
    String.fromCodePoint(code.startsWith("x") ? parseInt(code.slice(1), 16) : parseInt(code, 10)),
  );
  text = text.trim();
  if (text.startsWith('"') && text.endsWith('"') && text.length >= 2) text = text.slice(1, -1);
  return text.replace(/\\(u[0-9a-fA-F]{4}|.)/g, (_, escaped) => {
    if (escaped.startsWith("u") && escaped.length === 5) return String.fromCharCode(parseInt(escaped.slice(1), 16));
    return { n: "\n", t: "\t" }[escaped] ?? escaped;
  });
}

/** The translatable texts of an Android resource file, `{ key, text }`, plural forms and array items included. */
export function parseAndroidResources(xml) {
  const texts = [];
  const body = removeUntilStable(xml, /<!--[\s\S]*?-->/g);
  const translatable = (attributes) => !/translatable\s*=\s*"false"/.test(attributes);
  for (const match of body.matchAll(/<string\s+([^>]*?)name="([^"]+)"([^>]*)>([\s\S]*?)<\/string>/g)) {
    if (translatable(match[1] + match[3])) texts.push({ key: match[2], text: androidText(match[4]) });
  }
  for (const match of body.matchAll(/<(plurals|string-array)\s+([^>]*?)name="([^"]+)"([^>]*)>([\s\S]*?)<\/\1>/g)) {
    if (!translatable(match[2] + match[4])) continue;
    for (const item of match[5].matchAll(/<item(?:\s+quantity="([^"]+)")?\s*>([\s\S]*?)<\/item>/g)) {
      texts.push({ key: `${match[3]}${item[1] ? `[${item[1]}]` : "[]"}`, text: androidText(item[2]) });
    }
  }
  return texts;
}

/** Unescapes a Kotlin string literal without its quotes. */
function kotlinText(raw) {
  return raw.replace(/\\(u[0-9a-fA-F]{4}|.)/g, (_, escaped) => {
    if (escaped.startsWith("u") && escaped.length === 5) return String.fromCharCode(parseInt(escaped.slice(1), 16));
    return { n: "\n", t: "\t", r: "\r" }[escaped] ?? escaped;
  });
}

/**
 * The texts of the English catalogs in a Kotlin source, `{ key, text }`: every string literal in a
 * top-level `val english... = Type(` up to its closing `)`. Literals joined by `+` are one text, and
 * the `|`-separated lists of the forecast catalog are split into their texts.
 */
export function parseWebCatalog(source) {
  const texts = [];
  const blockStart = /^(?:internal |private )?val (english\w*)\s*(?::\s*[\w.<>]+\s*)?=\s*\w+\($/gm;
  for (const start of source.matchAll(blockStart)) {
    const from = start.index + start[0].length;
    const end = source.indexOf("\n)", from);
    const block = source.slice(from, end === -1 ? undefined : end);
    let field = start[1];
    let pending = null;
    const flush = () => {
      if (pending === null) return;
      const parts = pending.text.includes("|") ? pending.text.split("|") : [pending.text];
      parts.forEach((text, index) =>
        texts.push({ key: parts.length > 1 ? `${start[1]}.${pending.field}[${index}]` : `${start[1]}.${pending.field}`, text }),
      );
      pending = null;
    };
    const token = /(\w+)\s*=(?!=)|"((?:[^"\\]|\\.)*)"|(\+)|(\/\/[^\n]*)|([,)\]])/g;
    let joinNext = false;
    for (const match of block.matchAll(token)) {
      if (match[4] !== undefined) continue; // comment
      if (match[1] !== undefined) {
        flush();
        field = match[1];
      } else if (match[2] !== undefined) {
        const text = kotlinText(match[2]);
        if (pending !== null && joinNext) pending.text += text;
        else {
          flush();
          pending = { field, text };
        }
        joinNext = false;
      } else if (match[3] !== undefined) {
        joinNext = true;
      } else {
        flush();
        joinNext = false;
      }
    }
    flush();
  }
  return texts;
}

/** The form in which two texts count as the same: placeholders, case, apostrophes and spacing made alike. */
export function normalizedText(text) {
  return text
    .replace(/%(\d+\$)?[-#+ 0,(]*\d*(\.\d+)?[sdfx]/g, "{}")
    .replace(/\{\w*\}/g, "{}")
    .replace(/[‘’]/g, "'")
    .replace(/[“”]/g, '"')
    .replace(/…/g, "...")
    .replace(/\s+/g, " ")
    .trim()
    .toLowerCase();
}

/** The texts of each side that the other side does not have, by their normalized wording. */
export function compareCatalogs(androidTexts, webTexts) {
  const meaningful = ({ text }) => /\p{L}/u.test(text);
  const androidByText = new Map();
  const webByText = new Map();
  for (const entry of androidTexts.filter(meaningful)) androidByText.set(normalizedText(entry.text), entry);
  for (const entry of webTexts.filter(meaningful)) webByText.set(normalizedText(entry.text), entry);
  const onlyIn = (own, other) => [...own].filter(([text]) => !other.has(text)).map(([, entry]) => entry);
  return {
    androidCount: androidByText.size,
    webCount: webByText.size,
    shared: [...androidByText.keys()].filter((text) => webByText.has(text)).length,
    androidOnly: onlyIn(androidByText, webByText),
    webOnly: onlyIn(webByText, androidByText),
  };
}

export function readCatalogs(androidDir = ANDROID_VALUES_DIR, webDir = WEB_I18N_DIR) {
  const xmlFiles = readdirSync(androidDir).filter((name) => name.endsWith(".xml"));
  const ktFiles = readdirSync(webDir).filter((name) => name.endsWith(".kt"));
  return {
    android: xmlFiles.flatMap((name) => parseAndroidResources(readFileSync(join(androidDir, name), "utf8"))),
    web: ktFiles.flatMap((name) => parseWebCatalog(readFileSync(join(webDir, name), "utf8"))),
  };
}

export function formatReport(result) {
  const lines = [
    `Texts: Android ${result.androidCount}, web ${result.webCount}, on both ${result.shared}.`,
    "",
    `Android only (${relative(root, ANDROID_VALUES_DIR)}): ${result.androidOnly.length}`,
    ...result.androidOnly.map(({ key, text }) => `  ${key}: ${JSON.stringify(text)}`),
    "",
    `Web only (${relative(root, WEB_I18N_DIR)}): ${result.webOnly.length}`,
    ...result.webOnly.map(({ key, text }) => `  ${key}: ${JSON.stringify(text)}`),
  ];
  return lines.join("\n");
}

if (process.argv[1] && fileURLToPath(import.meta.url) === process.argv[1]) {
  const args = new Set(process.argv.slice(2));
  const { android, web } = readCatalogs();
  if (android.length === 0 || web.length === 0) {
    console.error(`No texts found: Android ${android.length}, web ${web.length}. Did a catalog move?`);
    process.exit(2);
  }
  const result = compareCatalogs(android, web);
  console.log(args.has("--json") ? JSON.stringify(result, null, 2) : formatReport(result));
  if (args.has("--fail") && (result.androidOnly.length > 0 || result.webOnly.length > 0)) process.exit(1);
}
