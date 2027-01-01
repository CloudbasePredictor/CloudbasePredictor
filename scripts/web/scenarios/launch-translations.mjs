import { openWithFavorites } from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import { MOCK_LOCATION, config } from "../lib/config.mjs";
import { evaluate, reloadCurrentPage, waitForExpression } from "../lib/page.mjs";

const STORAGE_KEY = "cbp.kmp.launch-text-translations";
const TRANSLATED = "Cable of the cable car on the left.\nForbidden in winter.";
const ORIGINAL = "Câble du téléphérique à gauche.\nInterdit en hiver.";

/** A launch with a current translation and translations of earlier versions. */
const DESCRIBED_SITE = "Lenggries Sud";
const DESCRIBED_WARNING = "Attention aux câbles près de la lisière.";
const EARLIER_LABEL = "Translation of an earlier version";
const EARLIER_ACCESS = "Walk up from the old car park.";
const EARLIER_WEATHER = "The valley breeze picks up in the afternoon.";

/**
 * The launch card switches French originals to English translations and back, closed and open. It distinguishes
 * human and machine translations. The choice holds after a reload, another tab can change it, and damaged storage
 * gives the originals. The German card names both languages. The French card has no translation button.
 */
export async function exerciseLaunchTranslations(client, appUrl) {
  const url = `${appUrl}#/map?${new URLSearchParams({ lat: MOCK_LOCATION.latitude, lon: MOCK_LOCATION.longitude })}`;
  const openIn = async (language, size) => {
    const userState = { schemaVersion: 1, strings: { app_language: language }, booleans: {}, floats: {} };
    await openWithFavorites(client, url, size, undefined, userState);
    const card = await openCard(client, language);
    return language === "FRENCH" ? card : waitForButton(client, language === "GERMAN" ? "Übersetzung" : "Translation");
  };

  const first = await openIn("ENGLISH", { width: 390, height: 700 });
  check(
    "a launch-site card starts with the originals and offers the translations",
    first.warning === ORIGINAL && first.warningLanguage === "fr" && first.button === "Translation" && first.marks.length === 0,
    JSON.stringify(first),
  );

  const translated = await press(client, "Original");
  check(
    "the closed launch-site card shows the translation with its mark and language",
    translated.warning === TRANSLATED && translated.warningLanguage === "en" &&
      translated.marks.join() === "French · machine translation",
    JSON.stringify(translated),
  );
  check("the button for the translations keeps the focus", translated.hasFocus);

  await evaluate(client, `document.querySelector(".cloudbase-launch-more").click()`);
  const opened = await readCard(client);
  check(
    "the open launch-site card marks each translation and leaves the other texts",
    opened.marks.join() === "FFVL · French · machine translation,ParaglidingEarth,FFVL · French · machine translation,ParaglidingEarth" &&
      opened.texts.includes("Northern launch on the ridge.") && opened.texts.includes("Ask the local club."),
    JSON.stringify(opened),
  );

  await reloadCurrentPage(client);
  await openCard(client, "reload");
  const reloaded = await waitForButton(client, "Original");
  check(
    "the choice of the translations survives a reload",
    reloaded.warning === TRANSLATED && reloaded.button === "Original",
    JSON.stringify(reloaded),
  );
  const choice = await evaluate(client, `localStorage.getItem(${JSON.stringify(STORAGE_KEY)})`);
  const back = await press(client, "Translation");
  check("the originals come back", back.warning === ORIGINAL && back.marks.length === 0, JSON.stringify(back));

  await evaluate(client, `(() => {
    const key = ${JSON.stringify(STORAGE_KEY)};
    localStorage.setItem(key, ${JSON.stringify(choice)});
    window.dispatchEvent(new StorageEvent("storage", { key }));
  })()`);
  const fromOtherTab = await waitForButton(client, "Original");
  check("the choice of another tab switches the card", fromOtherTab.warning === TRANSLATED, JSON.stringify(fromOtherTab));

  await evaluate(client, `localStorage.setItem(${JSON.stringify(STORAGE_KEY)}, "{damaged")`);
  await reloadCurrentPage(client);
  await openCard(client, "damaged storage");
  const damaged = await waitForButton(client, "Translation");
  check("damaged storage gives the originals", damaged.warning === ORIGINAL, JSON.stringify(damaged));

  const phone = await openIn("ENGLISH", { width: 360, height: 740 });
  const phoneTranslated = await press(client, "Original");
  check(
    "both buttons of a closed card stand whole between its texts and the credits on a phone",
    [phone, phoneTranslated].every((card) => card.isOneLine && card.isInView && card.isAboveCredits && card.isBelowTexts),
    JSON.stringify([phone, phoneTranslated]),
  );
  await openCard(client, "description", DESCRIBED_SITE);
  const described = await waitForButton(client, "Original");
  check(
    "the closed card shows a human translation with the translation label",
    described.summary === "Grassy slope facing south." && described.warning === DESCRIBED_WARNING &&
      described.marks.join() === "French · Translation" && described.earlier.length === 0,
    JSON.stringify(described),
  );
  await checkEarlierTranslations(client);

  const german = await openIn("GERMAN", { width: 320, height: 568 });
  check("the German card offers a translation", german.button === "Übersetzung", JSON.stringify(german));
  const germanTranslated = await press(client, "Original");
  check(
    "an English translation in the German app names both languages",
    germanTranslated.warning === TRANSLATED &&
      germanTranslated.marks.join() === "Französisch – Englisch · maschinelle Übersetzung",
    JSON.stringify(germanTranslated),
  );
  check(
    "both buttons are in view on one line of a small closed card",
    [german, germanTranslated].every((card) => card.isOneLine && card.isInView),
    JSON.stringify(germanTranslated),
  );

  const french = await openIn("FRENCH", { width: 390, height: 700 });
  check(
    "texts in the language of the app have no button for a translation",
    french.warning === ORIGINAL && french.button === null,
    JSON.stringify(french),
  );
}

async function checkEarlierTranslations(client) {
  await evaluate(client, `document.querySelector(".cloudbase-launch-more").click()`);
  const opened = await readCard(client);
  check(
    "the open card shows earlier translations beneath their new originals and keeps the warning",
    opened.texts.includes(DESCRIBED_WARNING) && opened.texts.includes("Grassy slope facing south.") &&
      JSON.stringify(opened.earlier) === JSON.stringify([
        ["Accès à pied par le sentier balisé.", EARLIER_LABEL, EARLIER_ACCESS, "en"],
        ["La brise de vallée se lève vers midi.", `${EARLIER_LABEL} · machine translation`, EARLIER_WEATHER, "en"],
      ]),
    JSON.stringify(opened),
  );
  const original = await press(client, "Translation");
  check(
    "switching to originals removes both earlier translations",
    original.earlier.length === 0 && !original.texts.includes(EARLIER_ACCESS) &&
      !original.texts.includes(EARLIER_WEATHER) && original.texts.includes(DESCRIBED_WARNING),
    JSON.stringify(original),
  );
}

async function openCard(client, label, site = "Brauneck Nordhang") {
  const marker = JSON.stringify(`.cloudbase-launch-marker[title="${site}"]`);
  await waitForExpression(
    client,
    `document.querySelector(${marker}) !== null`,
    config.browser.mapMountTimeoutMillis,
    `launch-site marker, ${label}`,
  );
  await evaluate(client, `document.querySelector(${marker}).click()`);
  await waitForExpression(
    client,
    `document.querySelector(".cloudbase-launch-more")?.getClientRects().length > 0 &&
      document.querySelector(".cloudbase-map-selection-label").textContent === ${JSON.stringify(site)}`,
    config.browser.interactionTimeoutMillis,
    `launch-site card, ${label}`,
  );
  return readCard(client);
}

/** Presses the button for the translations, which then has the label [next]. */
async function press(client, next) {
  await evaluate(client, `(() => {
    const button = document.querySelector(".cloudbase-launch-translation");
    button.focus();
    button.click();
  })()`);
  return waitForButton(client, next);
}

async function waitForButton(client, label) {
  await waitForExpression(
    client,
    `document.querySelector(".cloudbase-launch-translation")?.textContent === ${JSON.stringify(label)}`,
    config.browser.interactionTimeoutMillis,
    `button ${label}`,
  );
  return readCard(client);
}

async function readCard(client) {
  return evaluate(client, `(() => {
    const card = document.querySelector(".cloudbase-map-selection-card");
    const area = card.getBoundingClientRect();
    const warning = card.querySelector(".cloudbase-launch-warning .cloudbase-launch-clamp");
    const button = card.querySelector(".cloudbase-launch-translation");
    const more = card.querySelector(".cloudbase-launch-more").getBoundingClientRect();
    const summary = card.querySelector(".cloudbase-launch-small.cloudbase-launch-clamp");
    const credits = card.querySelector(".cloudbase-map-selection-source").getBoundingClientRect();
    const place = button?.getBoundingClientRect();
    return {
      warning: warning?.textContent ?? null,
      warningLanguage: warning?.lang ?? null,
      summary: summary?.textContent ?? null,
      button: button?.textContent ?? null,
      hasFocus: button !== null && document.activeElement === button,
      isOneLine: place !== undefined && place.top === more.top && place.left >= more.right && place.right <= area.right,
      isInView: [more, place].every((rect) => rect !== undefined && [rect.top + 4, rect.bottom - 4].every((y) =>
        document.elementFromPoint(rect.left + 4, y)?.matches(".cloudbase-launch-more, .cloudbase-launch-translation"))),
      isAboveCredits: [more, place].every((rect) => rect !== undefined && rect.bottom <= credits.top),
      isBelowTexts: summary !== null && summary.getBoundingClientRect().bottom <= more.top,
      marks: [...card.querySelectorAll(".cloudbase-launch-origin")].map((mark) => mark.textContent),
      texts: [...card.querySelectorAll("p")].map((text) => text.textContent),
      earlier: [...card.querySelectorAll(".cloudbase-launch-outdated")].map((block) => [
        block.previousElementSibling?.textContent,
        block.firstElementChild?.textContent,
        block.lastElementChild?.textContent,
        block.lastElementChild?.lang,
      ]),
    };
  })()`);
}
