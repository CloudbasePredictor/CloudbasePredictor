// Repair of texts that were UTF-8, were read as Windows-1252 or Latin-1 and were stored like that: "Ã–tztal" for
// "Ötztal". ParaglidingEarth holds such names and descriptions, some broken twice, some only in a part.
//
// A missed repair is harmless, a damaged name is not. So a sequence is put back only when its bytes are one valid
// UTF-8 character and it shows damage. A capital before a quote, a dash or a letter of Windows-1252 shows none:
// "IRMÃ”", "SØ–V", "KRÍŽ", see `isSureLatin`. A letter of another script needs two of that script
// next to each other in the text.
//
// The cases are in fixtures/encoding-repair-cases.json.

/** The characters of the bytes 0x80 to 0x9F in Windows-1252; "·" where it has none, `byteOf` never looks that up. */
const WINDOWS_1252 =
  "€·‚ƒ„…†‡ˆ‰Š‹Œ·Ž··‘’“”•–—˜™š›œ·žŸ";
/** The letters among them, which stand next to a capital in sound words: "KRÍŽ". */
const LETTERS = "ŠšŽžŒœŸƒ";
/** Signs that can follow a word, but not when a letter comes right after them. */
const ENDS_WORD = "‘“”™›©ª®°²³¹·º»¼½¾†‡§¶";
/** Signs that can follow a word whatever comes after them. */
const JOINS_WORDS = "’–—•…\u00a0«";
/** Accents typed as an apostrophe. */
const APOSTROPHES = "´¨";
/** The scripts beyond Latin that UTF-8 writes in two bytes. */
const SCRIPTS = ["Greek", "Cyrillic", "Hebrew", "Arabic"].map((name) => new RegExp(`^[\\p{Script=${name}}&&\\p{L}]$`, "v"));
/** Letters whose UTF-8 ends in 0xA0, a no-break space, which the source has replaced by a space: Π, Р, נ. */
const ENDS_IN_SPACE = "ÎÐ×";

const isLetter = (char) => /^\p{L}$/u.test(char);
const isUpper = (char) => /^\p{Uppercase}$/u.test(char);
const isLower = (char) => /^\p{Lowercase}$/u.test(char);

function byteOf(char) {
  const code = char.charCodeAt(0);
  if (code >= 0x80 && code <= 0xff) return code;
  const index = WINDOWS_1252.indexOf(char);
  return char !== "" && index >= 0 ? 0x80 + index : -1;
}

/** The broken character that starts at `start`, as `{ start, end, code, trail }`, or null. */
function sequenceAt(text, start) {
  const lead = byteOf(text.charAt(start));
  if (lead < 0xc2 || lead > 0xf4) return null;
  const length = lead < 0xe0 ? 2 : lead < 0xf0 ? 3 : 4;
  const trail = text.slice(start + 1, start + length);
  if (trail.length < length - 1) return null;
  let code = lead & (0x7f >> length);
  for (const char of trail) {
    const byte = byteOf(char);
    if (byte < 0x80 || byte > 0xbf) return null;
    code = code * 0x40 + (byte & 0x3f);
  }
  const isValid =
    code >= [0xa0, 0x800, 0x10000][length - 2] && code <= 0x10ffff && !(code >= 0xd800 && code <= 0xdfff);
  return isValid ? { start, end: start + length, code, trail } : null;
}

/** The same for a character that lost its no-break space to a space or to the trimmed end of the text. */
function sequenceWithSpaceAt(text, start) {
  const lead = text.charAt(start);
  const previous = text.charAt(start - 1);
  const next = text.charAt(start + 1);
  if (lead === "Ã" && (next === " " || next === "")) {
    // "à": no word is a lone "Ã", and none ends in one after a small letter. "IRMÃ DULCE" is Portuguese. Within a
    // text the space after the word has to be there as well.
    const after = text.charAt(start + 2);
    const isBroken = isLower(previous) ? after === " " || after === "" : next === " " && !isLetter(previous);
    return isBroken ? { start, end: start + 1 + next.length, code: 0xe0, trail: " ", isSure: true } : null;
  }
  if (lead === "" || !ENDS_IN_SPACE.includes(lead) || next !== " ") return null;
  const code = (byteOf(lead) & 0x1f) * 0x40 + 0x20;
  const following = sequenceAt(text, start + 2);
  const isPair = following !== null && scriptOf(following.code) === scriptOf(code);
  return isPair ? { start, end: start + 2, code, trail: " ", isSure: true } : null;
}

/** Whether `code` is a Latin letter or a sign, not a letter of another script, a phonetic letter or a mark. */
const isLatinCode = (code) => code < 0x250 || (code >= 0x2b0 && code < 0x300);

/** The index in `SCRIPTS` of the letter `code`, or -1. */
const scriptOf = (code) => SCRIPTS.findIndex((script) => script.test(String.fromCodePoint(code)));

/** Whether nobody writes the characters of `sequence`, a Latin letter or a sign, like that. */
function isSureLatin(text, { start, end, trail }) {
  const previous = text.charAt(start - 1);
  const next = text.charAt(end);
  if (isLower(previous)) return true;
  // No word begins with "Ã" or with "Â" and one of these characters.
  if (!isLetter(previous) && "ÂÃ".includes(text.charAt(start))) return true;
  if (ENDS_WORD.includes(trail)) return isLetter(next);
  if (JOINS_WORDS.includes(trail)) return !isLetter(previous) && isLower(next);
  // Two capitals before a small letter: "ÄŒi" for "Či".
  if (LETTERS.includes(trail)) return isUpper(trail) && isLower(next);
  if (APOSTROPHES.includes(trail)) return isLower(next);
  return true;
}

/** Whether `sequence` is a broken character for sure, by itself; `sequenceWithSpaceAt` has decided its own. */
function isSure(text, sequence) {
  if (sequence.isSure !== undefined) return sequence.isSure;
  if (sequence.trail.length === 1) return isLatinCode(sequence.code) && isSureLatin(text, sequence);
  const natural = `${LETTERS}${ENDS_WORD}${JOINS_WORDS}${APOSTROPHES}¡¿`;
  return [...sequence.trail].some((char) => !natural.includes(char) || "¼½¾".includes(char));
}

/** The scripts beyond Latin of which the runs have two letters next to each other, not both like "ÚŽÚŽ". */
function scriptsIn(runs) {
  const found = new Set();
  for (const run of runs) {
    run.forEach((sequence, index) => {
      const pair = [run[index - 1], sequence];
      const [script, other] = pair.map((it) => (it ? scriptOf(it.code) : -1));
      if (script >= 0 && script === other && pair.some(({ trail }) => !LETTERS.includes(trail))) found.add(script);
    });
  }
  return found;
}

/** The sequences of `text` in runs without anything between them, and whether they are all it has beyond ASCII. */
function findRuns(text) {
  const runs = [];
  let isWhole = true;
  for (let i = 0; i < text.length; ) {
    const sequence = sequenceAt(text, i) ?? sequenceWithSpaceAt(text, i);
    if (sequence) {
      sequence.isSure = isSure(text, sequence);
      if (runs.at(-1)?.at(-1).end === i) runs.at(-1).push(sequence);
      else runs.push([sequence]);
    } else if (text.charCodeAt(i) >= 0x80) {
      isWhole = false;
    }
    i = sequence?.end ?? i + 1;
  }
  return { runs, isWhole };
}

function repairOnce(text) {
  const { runs, isWhole } = findRuns(text);
  const scripts = scriptsIn(runs);
  const isSureRun = (run) => run.some(({ isSure, code }) => isSure || scripts.has(scriptOf(code)));
  // Every character of the text decodes and one is broken for sure: then all are, but not "Ø–" in "SØ–V", which
  // would be of another script.
  const areAllBroken = isWhole && runs.some(isSureRun);
  let repaired = "";
  let position = 0;
  for (const run of runs) {
    if (!isSureRun(run) && !(areAllBroken && run.every(({ code }) => isLatinCode(code)))) continue;
    repaired += text.slice(position, run[0].start) + String.fromCodePoint(...run.map((sequence) => sequence.code));
    position = run.at(-1).end;
  }
  return repaired + text.slice(position);
}

/** `text` with every broken character put back, also when it was broken more than once. */
export function repairText(text) {
  let current = text;
  for (;;) {
    const repaired = repairOnce(current);
    if (repaired === current) return current;
    current = repaired;
  }
}

/** `value` with every text in it repaired, in nested objects as well. */
export function repairTexts(value) {
  if (typeof value === "string") return repairText(value);
  if (Array.isArray(value)) return value.map(repairTexts);
  if (value === null || typeof value !== "object") return value;
  return Object.fromEntries(Object.entries(value).map(([key, item]) => [key, repairTexts(item)]));
}
