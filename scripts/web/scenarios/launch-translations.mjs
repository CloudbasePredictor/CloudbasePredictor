import { openWithFavorites } from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import { MOCK_LOCATION, config } from "../lib/config.mjs";
import { evaluate, reloadCurrentPage, waitForExpression } from "../lib/page.mjs";

const STORAGE_KEY = "cbp.kmp.launch-text-translations";
const TRANSLATED = "Cable of the cable car on the left.\nForbidden in winter.";
const ORIGINAL = "Câble du téléphérique à gauche.\nInterdit en hiver.";

/**
 * The card of a launch site switches its French texts to their machine translations and back, closed and open. The
 * choice holds after a reload, and damaged storage gives the originals. An app in another language gets the English
 * translation, which then says so, and a French one no button.
 */
export async function exerciseLaunchTranslations(client, appUrl) {
  const url = `${appUrl}#/map?${new URLSearchParams({ lat: MOCK_LOCATION.latitude, lon: MOCK_LOCATION.longitude })}`;
  const openIn = async (language, size) => {
    const userState = { schemaVersion: 1, strings: { app_language: language }, booleans: {}, floats: {} };
    await openWithFavorites(client, url, size, undefined, userState);
    return openCard(client, language);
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
  const reloaded = await openCard(client, "reload");
  check(
    "the choice of the translations survives a reload",
    reloaded.warning === TRANSLATED && reloaded.button === "Original",
    JSON.stringify(reloaded),
  );
  const back = await press(client, "Translation");
  check("the originals come back", back.warning === ORIGINAL && back.marks.length === 0, JSON.stringify(back));

  await evaluate(client, `localStorage.setItem(${JSON.stringify(STORAGE_KEY)}, "{damaged")`);
  await reloadCurrentPage(client);
  const damaged = await openCard(client, "damaged storage");
  check("damaged storage gives the originals", damaged.warning === ORIGINAL, JSON.stringify(damaged));

  const german = await openIn("GERMAN", { width: 320, height: 568 });
  check("the German card offers a translation", german.button === "Übersetzung", JSON.stringify(german));
  const germanTranslated = await press(client, "Original");
  check(
    "an English translation in the German app names both languages",
    germanTranslated.warning === TRANSLATED &&
      germanTranslated.marks.join() === "Französisch → Englisch · maschinelle Übersetzung",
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

async function openCard(client, label) {
  await waitForExpression(
    client,
    `document.querySelector(".cloudbase-launch-marker") !== null`,
    config.browser.mapMountTimeoutMillis,
    `launch-site marker, ${label}`,
  );
  await evaluate(client, `document.querySelector(".cloudbase-launch-marker").click()`);
  await waitForExpression(
    client,
    `document.querySelector(".cloudbase-launch-more")?.getClientRects().length > 0`,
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
  await waitForExpression(
    client,
    `document.querySelector(".cloudbase-launch-translation")?.textContent === ${JSON.stringify(next)}`,
    config.browser.interactionTimeoutMillis,
    `button ${next}`,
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
    const place = button?.getBoundingClientRect();
    return {
      warning: warning?.textContent ?? null,
      warningLanguage: warning?.lang ?? null,
      button: button?.textContent ?? null,
      hasFocus: button !== null && document.activeElement === button,
      isOneLine: place !== undefined && place.top === more.top && place.left >= more.right && place.right <= area.right,
      isInView: [more, place].every((rect) => rect !== undefined && [rect.top + 4, rect.bottom - 4].every((y) =>
        document.elementFromPoint(rect.left + 4, y)?.matches(".cloudbase-launch-more, .cloudbase-launch-translation"))),
      marks: [...card.querySelectorAll(".cloudbase-launch-origin")].map((mark) => mark.textContent),
      texts: [...card.querySelectorAll("p")].map((text) => text.textContent),
    };
  })()`);
}
