import { mapUrlOf, openWithFavorites } from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import { PHONE_SIZE, config } from "../lib/config.mjs";
import {
  accessibilitySnapshot,
  clickAccessibleControl,
  clickControlWithMouse,
  evaluate,
  findAccessibleControl,
  recordOpenedLinks,
  waitForAccessibleControl,
  waitForExpression,
} from "../lib/page.mjs";

export async function exerciseAboutScreen(client, appUrl) {
  await openWithFavorites(client, mapUrlOf(appUrl), PHONE_SIZE);
  await clickAccessibleControl(client, "Settings", config.browser.mapMountTimeoutMillis);
  await clickAccessibleControl(client, "About", config.browser.interactionTimeoutMillis);
  const aboutSourceControl = await waitForAccessibleControl(
    client,
    "Source code on GitHub",
    config.browser.interactionTimeoutMillis,
    "About screen",
  );
  const aboutForecastAttribution = findAccessibleControl(
    await accessibilitySnapshot(client),
    "Open-Meteo",
  );
  check("About screen exposes the source-code link", aboutSourceControl !== undefined);
  check("About screen exposes data-source attribution", aboutForecastAttribution !== undefined);
}

// The links of About open their pages in a new tab; the chat depends on the language.
export async function exerciseAboutLinks(client, appUrl) {
  const timeout = config.browser.interactionTimeoutMillis;
  const size = { width: 360, height: 740 };
  const results = [];
  const expectLink = async (name, url) => {
    await recordOpenedLinks(client);
    await clickControlWithMouse(client, name, timeout);
    await waitForExpression(client, "globalThis.__cloudbaseOpened.length > 0", timeout, `${name} link`);
    const opened = JSON.stringify(await evaluate(client, "globalThis.__cloudbaseOpened"));
    check(`${name} opens its page in a new tab`, opened === JSON.stringify([[url, "_blank"]]), opened);
    results.push({ name, opened });
  };

  await openWithFavorites(client, `${appUrl}#/about`, size);
  await expectLink("Project website", "https://cloudbasepredictor.github.io/landing/?lang=en");
  await expectLink("Source code on GitHub", "https://github.com/CloudbasePredictor/CloudbasePredictor");
  await expectLink("Privacy policy", "https://cloudbasepredictor.github.io/CloudbasePredictor/privacy/");
  const privacy = await fetch(`${appUrl}privacy/`);
  check("the linked privacy policy is part of the site",
    privacy.ok && (await privacy.text()).includes("<h1>Privacy policy</h1>"), String(privacy.status));
  await expectLink("Feedback and discussion", "https://t.me/cloudbasepredictor_en");
  // High enough for the data sources, which a phone shows only after scrolling.
  await openWithFavorites(client, `${appUrl}#/about`, { width: 360, height: 2400 });
  await expectLink("Open Launches Database", "https://openlaunches.org/contribute/");

  await openWithFavorites(client, `${appUrl}#/settings`, size);
  await clickAccessibleControl(client, "Language option: Русский", timeout);
  await clickAccessibleControl(client, "О программе", timeout);
  await expectLink("Сайт проекта", "https://cloudbasepredictor.github.io/landing/?lang=ru");
  await expectLink("Отзывы и обсуждение", "https://t.me/cloudbasepredictor_ru");
  return results;
}
