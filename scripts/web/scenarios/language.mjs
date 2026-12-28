import { findChart, openSharedForecast } from "../lib/app.mjs";
import { check, checkEventually } from "../lib/checks.mjs";
import { SHAREABLE_HASH, config } from "../lib/config.mjs";
import {
  accessibilitySnapshot,
  clickAccessibleControl,
  clickControlWithMouse,
  evaluate,
  findAccessibleControl,
  reloadCurrentPage,
  waitForAccessibility,
} from "../lib/page.mjs";

export async function exerciseLanguage(client, appUrl) {
  await openSharedForecast(client, appUrl);
  // Choosing a language translates the interface at once and survives a reload. The fresh profile
  // starts in English, so the German names are absent until the choice is made.
  await clickAccessibleControl(client, "Open map", config.browser.interactionTimeoutMillis);
  await clickAccessibleControl(client, "Settings", config.browser.interactionTimeoutMillis);
  const germanNavigation = ["Zurück", "Info"];
  const hasGermanNavigation = (nodes) =>
    germanNavigation.every((name) => findAccessibleControl(nodes, name)?.name.trim() === name);
  const languageState = {
    germanBeforeSelection: hasGermanNavigation(await accessibilitySnapshot(client)),
    germanAfterSelection: false,
    germanAfterReload: false,
  };
  check("interface starts in English", !languageState.germanBeforeSelection);
  await clickAccessibleControl(client, "Language option: Deutsch", config.browser.interactionTimeoutMillis);
  languageState.germanAfterSelection = hasGermanNavigation(await waitForAccessibility(
    client,
    (nodes) => hasGermanNavigation(nodes) &&
      findAccessibleControl(nodes, "Sprache option: Deutsch ausgewählt") !== undefined,
    config.browser.interactionTimeoutMillis,
    "German interface",
  ));
  check("choosing Deutsch translates the navigation", languageState.germanAfterSelection);
  await reloadCurrentPage(client);
  languageState.germanAfterReload = hasGermanNavigation(await waitForAccessibility(
    client,
    hasGermanNavigation,
    config.browser.forecastReadyTimeoutMillis,
    "German interface after reload",
  ));
  check("interface language survives reload", languageState.germanAfterReload);

  // The help writes the model run by the clock of the app: German has no AM and PM, even in an American browser.
  await evaluate(client, `location.hash = ${JSON.stringify(SHAREABLE_HASH)}`);
  await waitForAccessibility(
    client,
    (nodes) => findChart(nodes, "Das Thermikprofil ist für den gewählten Höhenbereich bereit.") !== undefined,
    config.browser.forecastReadyTimeoutMillis,
    "German forecast",
  );
  await clickControlWithMouse(client, "Vorhersagehilfe öffnen", config.browser.interactionTimeoutMillis);
  await checkEventually(
    "the German help writes the model run by the 24-hour clock",
    async () => (await accessibilitySnapshot(client)).map(({ name }) => name.trim())
      .find((name) => name.startsWith("Modelllauf - ")),
    (row) => /^Modelllauf - \d{2}\.\d{2}\.\d{4} \d{2}:\d{2} \(ICON D2\)$/u.test(row ?? ""),
  );
  return languageState;
}
