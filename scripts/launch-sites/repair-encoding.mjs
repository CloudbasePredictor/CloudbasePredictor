// Repair of texts that were UTF-8, were read as Windows-1252 or Latin-1 and were stored like that: "Ã–tztal" for
// "Ötztal". ParaglidingEarth holds such names and descriptions, some broken twice, some only in a part.
//
// A sequence of characters is put back only when its bytes are one valid UTF-8 character and the sequence is no
// normal writing. "Ã©" never is; a capital before a quote or a dash can be ("IRMÃ”", "SØ–V", "CAFÉ»"), so such a
// sequence needs a sign that it is broken, see `isUnnatural`.
//
// The cases are in fixtures/encoding-repair-cases.json.

/** The characters of the bytes 0x80 to 0x9F in Windows-1252; "·" where it has none, `byteOf` never looks that up. */
const WINDOWS_1252 =
  "€·‚ƒ„…†‡ˆ‰Š‹Œ·Ž··‘’“”•–—˜™š›œ·žŸ";
/** What can stand right after a word: closing quotes, dashes, signs. */
const FOLLOWS_WORD = "…‘’“”•–—™›\u00a0©ª«®°²³·º»";
/** Of those, what no letter follows. */
const ENDS_WORD = "‘“”™›©ª®°²³·º»";
/** Letters whose UTF-8 ends in 0xA0, a no-break space, which the source has replaced by a space: Π, Р, נ. */
const ENDS_IN_SPACE = "ÎÐ×";

const isLetter = (char) => /^\p{L}$/u.test(char);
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
    return isBroken ? { start, end: start + 1 + next.length, code: 0xe0, isSure: true } : null;
  }
  if (lead !== "" && ENDS_IN_SPACE.includes(lead) && next === " " && sequenceAt(text, start + 2)?.code >= 0x300) {
    return { start, end: start + 2, code: (byteOf(lead) & 0x1f) * 0x40 + 0x20, isSure: true };
  }
  return null;
}

/** Whether `code` is a Latin letter or a sign, not a letter of another script, a phonetic letter or a mark. */
const isLatinCode = (code) => code < 0x250 || (code >= 0x2b0 && code < 0x300);

/** Whether nobody writes the characters of `sequence` like that, so that they are a broken character. */
function isUnnatural(text, { start, end, code, trail }) {
  const isLatin = isLatinCode(code);
  const canFollow = isLatin ? FOLLOWS_WORD : `${FOLLOWS_WORD}¡¿`;
  if ([...trail].some((char) => !canFollow.includes(char))) return true;
  const lead = text.charAt(start);
  const previous = text.charAt(start - 1);
  const next = text.charAt(end);
  if (!isLatin) return trail.length === 1 && !isLetter(previous) && isLower(next) && ENDS_WORD.includes(trail);
  if (isLower(previous)) return true;
  if (!isLetter(previous) && ("ÂÃ".includes(lead) || isLower(next))) return true;
  return isLetter(next) && ENDS_WORD.includes(trail);
}

/** The sequences of `text` in runs without anything between them, and whether they are all it has beyond ASCII. */
function findRuns(text) {
  const runs = [];
  let isWhole = true;
  for (let i = 0; i < text.length; ) {
    const sequence = sequenceAt(text, i) ?? sequenceWithSpaceAt(text, i);
    if (sequence) {
      sequence.isSure ??= isUnnatural(text, sequence);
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
  const isSureRun = (run) => run.some((sequence) => sequence.isSure);
  // Every character of the text decodes and one is broken for sure: then all are, except a lone letter of another
  // script, which is "Ø–" in "SØ–V".
  const areAllBroken = isWhole && runs.some(isSureRun);
  let repaired = "";
  let position = 0;
  for (const run of runs) {
    if (!isSureRun(run) && !(areAllBroken && (run.length > 1 || isLatinCode(run[0].code)))) continue;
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
