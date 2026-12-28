import { forecastUrl, openWithFavorites, waitForForecastReady } from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import { MOCK_LOCATION, PHONE_SIZE, config } from "../lib/config.mjs";
import {
  INTERACTIVE_ROLES,
  accessibilitySnapshot,
  accessibleControlHasExpectedState,
  clickAccessibleControl,
  clickBackendNode,
  clickControlWithMouse,
  evaluate,
  findAccessibleControl,
  pressKey,
  waitForAccessibility,
  waitForExpression,
} from "../lib/page.mjs";
import { delay } from "../lib/util.mjs";

// The Recent and Launch sites chips of the map open their sheets over the map. The launch sites are the
// nearest around the map center, numbered like their flags; a row shows the site with its card, and
// closing that card goes back to the sheet. Recent lists the site whose forecast was then opened from
// its card, and Clear empties it.
export async function exercisePlacesSheets(client, appUrl, apiMocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  // A British browser: English with a 24-hour clock.
  await client.send("Emulation.setLocaleOverride", { locale: "en-GB" });
  // Best Effort as the model of new places, chosen in the settings: the forecast of a site below must ask for it.
  await openWithFavorites(client, forecastUrl(appUrl, MOCK_LOCATION, "thermic"), PHONE_SIZE);
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast before the settings");
  await evaluate(client, `location.hash = location.hash.replace(/^#[^?]*/u, "#/settings")`);
  const model = config.browser.persistenceSelections.find((selection) => selection.id === "forecast-model");
  await clickAccessibleControl(client, model.controlName, timeout);
  await waitForAccessibility(
    client, (nodes) => accessibleControlHasExpectedState(nodes, model), timeout, "model of new places",
  );
  await clickAccessibleControl(client, "Back", timeout);
  await waitForExpression(
    client,
    `document.querySelectorAll(".cloudbase-launch-marker").length > 0`,
    config.browser.mapMountTimeoutMillis,
    "launch-site markers before their sheet",
  );
  // The chips carry the same names as the sheets: the subtitle and the empty text tell the sheets apart.
  const sheetOpen = (title) => (nodes) => nodes.some((node) => (title === "Launch sites" ?
    ["Near the map center", "Near you"] :
    ["Clear", "The places whose forecast you open appear here."]).includes(node.name.trim()));
  // An open sheet makes the map behind it inert.
  const waitSheetClosed = (label) => waitForExpression(
    client,
    `document.querySelector(".cloudbase-map-root")?.hasAttribute("inert") === false`,
    timeout,
    label,
  );
  // The map turns inert and the nodes of a sheet come and go at different times: a sheet counts as shown
  // only with both, and as gone only without either, so the nodes of a sheet just closed do not count.
  const waitSheetShown = async (title, label) => {
    await waitForExpression(
      client,
      `document.querySelector(".cloudbase-map-root")?.hasAttribute("inert") === true`,
      timeout,
      label,
    );
    await waitForAccessibility(client, sheetOpen(title), timeout, label);
  };
  const waitSheetGone = async (title, label) => {
    await waitSheetClosed(label);
    await waitForAccessibility(client, (nodes) => !sheetOpen(title)(nodes), timeout, label);
  };
  await clickAccessibleControl(client, "Launch sites", timeout);
  await waitForAccessibility(
    client,
    (nodes) => sheetOpen("Launch sites")(nodes) && nodes.some((node) => /^Add .+ to favorites$/u.test(node.name.trim())),
    timeout,
    "Launch sites sheet with rows",
  );
  // The sheet lays out its rows again as it comes in: a node read before that is no longer the row.
  await delay(500);
  const sitesNodes = await accessibilitySnapshot(client);
  const firstStar = sitesNodes.find((node) => /^Add .+ to favorites$/u.test(node.name.trim()));
  const firstSite = firstStar.name.trim().replace(/^Add /u, "").replace(/ to favorites$/u, "");
  const numbers = await evaluate(
    client,
    `[...document.querySelectorAll(".cloudbase-map-flag-number")].map((badge) => badge.textContent)`,
  );
  check("launch-site flags show the numbers of the sheet", numbers.includes("1"), numbers.join(","));
  const row = sitesNodes.find(
    (node) => INTERACTIVE_ROLES.has(node.role) && node.name.trim().startsWith(firstSite) && !node.name.includes("favorite"),
  );
  check("a launch site that is no favorite yet is a row of the sheet", row?.backendDOMNodeId !== undefined, firstSite);
  await clickBackendNode(client, row.backendDOMNodeId);
  await waitForExpression(
    client,
    `document.querySelector(".cloudbase-map-selection-label")?.textContent === ${JSON.stringify(firstSite)} &&
      document.querySelector(".cloudbase-map-selection-card")?.style.display === "flex"`,
    timeout,
    "card of the launch site of the sheet",
  );
  await waitSheetClosed("a row closes the sheet");
  check("a row of the sheet closes it", true);
  await evaluate(client, `document.querySelector(".cloudbase-map-selection-close").click()`);
  await waitForAccessibility(client, sheetOpen("Launch sites"), timeout, "Launch sites sheet back after the card");
  check("closing the card of a row opens the sheet again", true);
  await delay(500);

  // The forecast of a site, opened from the card of its row, makes it the newest recent place. The sites are the
  // small fixture or the live ones: a site beside the favorite would go by the name of the favorite.
  const siteRowOf = (nodes) => {
    const site = nodes.map((node) => /^Add (.+) to favorites$/u.exec(node.name.trim())?.[1])
      .find((name) => name !== undefined && !name.startsWith(MOCK_LOCATION.name.split(",")[0]));
    return site === undefined ? undefined : nodes.find((node) => INTERACTIVE_ROLES.has(node.role) &&
      node.name.trim().startsWith(site) && !node.name.includes("favorite"));
  };
  const siteRow = siteRowOf(
    await waitForAccessibility(client, (nodes) => siteRowOf(nodes) !== undefined, timeout, "row of a site"),
  );
  await clickBackendNode(client, siteRow.backendDOMNodeId);
  await waitSheetClosed("a row closes the sheet again");
  await waitForExpression(
    client,
    `document.querySelector(".cloudbase-map-selection-card")?.style.display === "flex"`,
    timeout,
    "card of the site of the sheet",
  );
  const recentName = await evaluate(client, `document.querySelector(".cloudbase-map-selection-label")?.textContent ?? ""`);
  // The request names Best Effort by leaving the model out.
  const { model: earlierModel, location } = apiMocks;
  apiMocks.model = null;
  apiMocks.location = null;
  await evaluate(client, `document.querySelector(".cloudbase-map-confirm").click()`);
  await waitForExpression(client, `location.hash.startsWith("#/forecast")`, timeout, "forecast of the launch site");
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast of the launch site");
  apiMocks.model = earlierModel;
  apiMocks.location = location;
  await clickAccessibleControl(client, "Open map", timeout);
  await waitForExpression(client, `location.hash.startsWith("#/map")`, timeout, "map again");

  await clickAccessibleControl(client, "Recent", timeout);
  const recentNodes = await waitForAccessibility(
    client,
    (nodes) => sheetOpen("Recent")(nodes) && findAccessibleControl(nodes, "Clear") !== undefined,
    timeout,
    "Recent sheet with places",
  );
  const newestName = recentNodes.find((node) => INTERACTIVE_ROLES.has(node.role) && node.name.includes(" · "))?.name.trim();
  check(
    "Recent lists the place whose forecast was opened first",
    newestName?.startsWith(`${recentName} `) === true,
    `${recentName}: ${newestName}`,
  );
  check(
    "a British browser shows the time in Recent by the 24-hour clock",
    /\b\d{2}:\d{2}\b/u.test(newestName ?? "") && !/[AP]M/iu.test(newestName.slice(recentName.length)),
    newestName,
  );
  await clickAccessibleControl(client, "Clear", timeout);
  await waitForAccessibility(
    client,
    (nodes) => nodes.some((node) => node.name.trim() === "The places whose forecast you open appear here."),
    timeout,
    "Recent after Clear",
  );
  check("Clear empties the recent places", true);
  await clickAccessibleControl(client, "Close", timeout);
  await waitSheetGone("Recent", "Recent sheet closes");

  // Escape right after a click on a chip, while the page has not been clicked anywhere else: the chip is an
  // element of the page, so it would keep the keys from the sheet.
  for (const chip of ["Recent", "Launch sites"]) {
    await clickControlWithMouse(client, chip, timeout);
    await waitSheetShown(chip, `${chip} sheet opened by a mouse click on its chip`);
    await pressKey(client, "Escape", 27);
    const closed = await waitSheetGone(chip, `${chip} sheet after Escape`).then(() => true, () => false);
    check(`Escape closes the ${chip} sheet right after a click on its chip`, closed);
    if (!closed) {
      await clickAccessibleControl(client, "Close", timeout);
      await waitSheetGone(chip, `${chip} sheet after Close`);
    }
  }
}
