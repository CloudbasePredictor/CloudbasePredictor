import { openSharedForecast } from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import { config } from "../lib/config.mjs";
import {
  accessibilitySnapshot,
  clickAccessibleControl,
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
  return languageState;
}
