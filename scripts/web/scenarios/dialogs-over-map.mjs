import {
  answerDeletion,
  asksToDelete,
  isCompleteForecastHash,
  isPlacesHeading,
  isPlacesListOpen,
  waitForForecastReady,
} from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import { FAVORITES_STORAGE_KEY, MOCK_LOCATION, config } from "../lib/config.mjs";
import {
  accessibilitySnapshot,
  clickControlWithMouse,
  clickPoint,
  evaluate,
  findAccessibleControl,
  findAccessibleNode,
  nodeBounds,
  pressKey,
  requiredBounds,
  waitForAccessibility,
  waitForBrowserPaint,
  waitForExpression,
} from "../lib/page.mjs";
import { capturePixels } from "../lib/pixels.mjs";
import { delay } from "../lib/util.mjs";

// The favorites dialog opens by itself over the map. The map is HTML above the canvas, so the
// accessibility tree and element.click() worked even while the map hid the dialog and took its taps.
// Therefore compare pixels and send real mouse input.
export async function exerciseDialogsOverMap(client, appUrl) {
  const timeout = config.browser.interactionTimeoutMillis;
  const places = [
    { id: "place:47.8000:11.7000", name: "Upper", latitude: 47.8, longitude: 11.7, isFavorite: true },
    { id: "place:47.9000:11.8000", name: "Middle", latitude: 47.9, longitude: 11.8, isFavorite: true },
    { ...MOCK_LOCATION, id: "place:47.6631:11.5217", isFavorite: true },
  ];
  await evaluate(client, `(() => {
    localStorage.clear();
    localStorage.setItem(
      ${JSON.stringify(FAVORITES_STORAGE_KEY)},
      ${JSON.stringify(JSON.stringify({ schemaVersion: 1, places }))}
    );
  })()`);
  // The favorites are the list of places: a heading, and the name of each favorite as the button of its forecast.
  const isDialogOpen = (nodes) => isPlacesListOpen(nodes) && findAccessibleControl(nodes, MOCK_LOCATION.name) !== undefined;
  const results = [];
  const storedFavorites = () => evaluate(client, `localStorage.getItem(${JSON.stringify(FAVORITES_STORAGE_KEY)})`);
  // Each viewport removes the place right above the mock location.
  for (const { star, removed, ...size } of [
    { star: "Favorites", removed: "Middle", width: 390, height: 844, mobile: true },
    { star: "Favorites", removed: "Upper", width: 1280, height: 800, mobile: false },
  ]) {
    const label = `${size.width}x${size.height}`;
    await client.send("Emulation.setDeviceMetricsOverride", { ...size, deviceScaleFactor: 1 });
    await client.send("Page.navigate", { url: "about:blank" });
    await waitForExpression(client, `location.href === "about:blank"`, timeout, "leave app");
    await client.send("Page.navigate", { url: appUrl });
    await waitForExpression(
      client,
      `document.querySelector(".cloudbase-map-canvas canvas") !== null`,
      config.browser.mapMountTimeoutMillis,
      `${label} start map`,
    );
    const nodes = await waitForAccessibility(client, isDialogOpen, timeout, `${label} favorites at start`);
    const kept = JSON.parse(await storedFavorites()).places.map(({ name }) => name);
    check(
      `${label} the favorites are the list of places, by name`,
      kept.every((name) => findAccessibleControl(nodes, name) !== undefined),
      kept.join(", "),
    );
    await delay(500);
    const close = await nodeBounds(client, findAccessibleControl(nodes, "Close").backendDOMNodeId);
    // Empty part of the card, left of Close.
    const cardArea = { x: close.x - 60, y: close.y + 8, width: 24, height: 24 };
    const withDialog = await capturePixels(client, cardArea);
    // A click on the card where it has no control is no click outside.
    await clickPoint(client, { x: cardArea.x + cardArea.width / 2, y: cardArea.y + cardArea.height / 2 });
    await delay(500);
    check(`${label} a click on the empty card keeps the favorites list`, isDialogOpen(await accessibilitySnapshot(client)));
    await clickPoint(client, { x: close.x + close.width / 2, y: close.y + close.height / 2 });
    await waitForAccessibility(client, (snapshot) => !isDialogOpen(snapshot), timeout, `${label} Close takes the click`);
    await delay(500);
    const withoutDialog = await capturePixels(client, cardArea);
    check(`${label} favorites dialog is drawn above the map`, withDialog !== withoutDialog);

    await clickControlWithMouse(client, star, timeout);
    const reopened = await waitForAccessibility(client, isDialogOpen, timeout, `${label} favorites from the star`);
    // Above the sheet, which stands at the bottom of the window.
    const sheetTop = (await nodeBounds(client, reopened.find(isPlacesHeading).backendDOMNodeId)).y;
    await clickPoint(client, { x: size.width / 2, y: Math.max(20, sheetTop / 2) });
    await waitForAccessibility(client, (snapshot) => !isDialogOpen(snapshot), timeout, `${label} click outside closes`);
    const selected = await evaluate(
      client,
      `document.querySelector(".cloudbase-map-selection-card")?.style.display === "flex"`,
    );
    check(`${label} click outside the dialog does not reach the map`, !selected);

    await clickControlWithMouse(client, star, timeout);
    await waitForAccessibility(client, isDialogOpen, timeout, `${label} favorites before Escape`);
    // The keys go to the page once it has the focus; the chip that opened the list is a button of the map.
    await delay(500);
    await clickPoint(client, { x: cardArea.x + cardArea.width / 2, y: cardArea.y + cardArea.height / 2 });
    await pressKey(client, "Escape", 27);
    await waitForAccessibility(client, (snapshot) => !isDialogOpen(snapshot), timeout, `${label} Escape closes the list`);

    // The "⋮" of a row deletes its favorite after the question; the list stays open.
    await clickControlWithMouse(client, star, timeout);
    await waitForAccessibility(client, isDialogOpen, timeout, `${label} favorites before a removal`);
    const beforeRemoval = await storedFavorites();
    await clickControlWithMouse(client, `Actions for ${removed}`, timeout);
    // The second tap of a double tap on Delete must not answer the question that the first one opens.
    await waitForBrowserPaint(client);
    const deleteAction = await requiredBounds(client, "Delete");
    const deleteCenter = { x: deleteAction.x + deleteAction.width / 2, y: deleteAction.y + deleteAction.height / 2 };
    await clickPoint(client, deleteCenter);
    await clickPoint(client, deleteCenter);
    await delay(1_000);
    check(`${label} a double tap on Delete removes nothing`, await storedFavorites() === beforeRemoval);
    if (!asksToDelete(await accessibilitySnapshot(client), removed)) {
      await waitForAccessibility(client, isDialogOpen, timeout, `${label} favorites after a double tap`);
      await clickControlWithMouse(client, `Actions for ${removed}`, timeout);
      await clickControlWithMouse(client, "Delete", timeout);
    }
    // A click on the text of the question is no answer.
    const asking = await waitForAccessibility(client, (nodes) => asksToDelete(nodes, removed), timeout, `${label} question`);
    await delay(300);
    const questionText = await nodeBounds(
      client,
      findAccessibleNode(asking, `Delete ${removed} from favorites?`).backendDOMNodeId,
    );
    await clickPoint(client, { x: questionText.x + questionText.width / 2, y: questionText.y + questionText.height / 2 });
    await delay(500);
    const afterText = await accessibilitySnapshot(client);
    check(
      `${label} a click on the text of the question keeps the question and the list`,
      asksToDelete(afterText, removed) && isPlacesListOpen(afterText) && await storedFavorites() === beforeRemoval,
    );
    await answerDeletion(client, removed, "Delete", timeout);
    const withoutRemoved = await waitForAccessibility(
      client,
      (snapshot) => findAccessibleControl(snapshot, `Actions for ${removed}`) === undefined,
      timeout,
      `${label} favorite removed`,
    );
    const stored = await storedFavorites();
    check(
      `${label} a confirmed removal takes only its favorite and leaves the list open`,
      isDialogOpen(withoutRemoved) && !stored.includes(removed) && stored.includes(MOCK_LOCATION.name),
      stored,
    );

    // All of the name opens the forecast, its right end as well as its middle.
    await delay(500);
    const next = findAccessibleControl(await accessibilitySnapshot(client), MOCK_LOCATION.name);
    const row = await nodeBounds(client, next.backendDOMNodeId);
    await clickPoint(client, { x: row.x + (size.mobile ? row.width - 10 : row.width / 2), y: row.y + row.height / 2 });
    await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, `${label} forecast from favorites`);
    const hash = await evaluate(client, "location.hash");
    check(`${label} favorite opens its forecast`, isCompleteForecastHash(hash, MOCK_LOCATION), hash);
    results.push({ viewport: label, visible: withDialog !== withoutDialog, hash });
  }
  return results;
}
