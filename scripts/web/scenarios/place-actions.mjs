import { answerDeletion, forecastUrl, hasStorageNotice, openWithFavorites, waitForForecastReady } from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import { FAVORITES_STORAGE_KEY, MOCK_FAVORITE, MOCK_LOCATION, config } from "../lib/config.mjs";
import {
  accessibilitySnapshot,
  clickBackendNode,
  clickControlWithMouse,
  clickRestingControlWithMouse,
  evaluate,
  exerciseTextInput,
  findAccessibleControl,
  findAccessibleNode,
  findAccessibleTextInput,
  nodeBounds,
  pressKey,
  waitForAccessibility,
  waitForAccessibleControl,
  waitForBrowserPaint,
} from "../lib/page.mjs";
import { readPixels } from "../lib/pixels.mjs";
import { delay } from "../lib/util.mjs";

// The list of places manages the favorites: the "⋮" of a row, by mouse and by keyboard, opens, renames,
// copies the link of and deletes the place, and the header shares them all.
export async function exercisePlaceActions(client, appUrl) {
  const timeout = config.browser.interactionTimeoutMillis;
  const size = { width: 360, height: 740 };
  const second = { id: "place:47.8000:11.7000", name: "Second", latitude: 47.8, longitude: 11.7, isFavorite: true };
  const renamed = "Second hill";
  const storedNames = () => evaluate(
    client,
    `JSON.parse(localStorage.getItem(${JSON.stringify(FAVORITES_STORAGE_KEY)})).places.map((p) => p.name).sort()`,
  );
  const actionNames = (nodes) =>
    // The web copies a link where Android shares it.
    ["Open", "Rename", "Copy link", "Delete"].filter((name) => findAccessibleControl(nodes, name) !== undefined);

  await openWithFavorites(client, forecastUrl(appUrl, MOCK_LOCATION, "thermic"), size, [MOCK_FAVORITE, second]);
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "favorite with place actions");
  await clickControlWithMouse(client, `Places: ${MOCK_LOCATION.name}`, timeout);
  await waitForAccessibleControl(client, "Share all", timeout, "Share all of the list of places");

  // The mouse on the "⋮" of the second place.
  await clickRestingControlWithMouse(client, `Actions for ${second.name}`, timeout);
  const byMouse = actionNames(await waitForAccessibility(
    client, (snapshot) => findAccessibleControl(snapshot, "Rename") !== undefined, timeout, "actions by mouse",
  ));
  check("the row button opens open, rename, copy link and delete", byMouse.length === 4, byMouse.join(", "));
  await clickControlWithMouse(client, "Cancel", timeout);
  await waitForAccessibility(
    client, (snapshot) => findAccessibleControl(snapshot, "Rename") === undefined, timeout, "actions closed",
  );

  // A screen reader clicks the element of the button in the accessibility tree.
  const named = await waitForAccessibleControl(client, `Actions for ${second.name}`, timeout);
  await clickBackendNode(client, named.backendDOMNodeId);
  const byScreenReader = await waitForAccessibility(
    client, (snapshot) => findAccessibleControl(snapshot, "Rename") !== undefined, timeout, "actions by screen reader",
  ).then(() => true, () => false);
  check("an accessibility click on the row button opens its actions", byScreenReader);
  await clickControlWithMouse(client, "Cancel", timeout);
  await waitForAccessibility(
    client, (snapshot) => findAccessibleControl(snapshot, "Rename") === undefined, timeout, "actions closed again",
  );

  // The keyboard: Tab walks the list until the button shows the focus, and Enter opens its actions. The
  // canvas keeps the focus to itself, so the focus is told by the mark that the button draws.
  await client.send("Input.dispatchMouseEvent", { type: "mouseMoved", x: 1, y: 1 });
  const button = await waitForAccessibleControl(client, `Actions for ${second.name}`, timeout);
  const buttonBounds = await nodeBounds(client, button.backendDOMNodeId, "border");
  await waitForBrowserPaint(client);
  const unfocused = (await readPixels(client, buttonBounds)).pixels;
  const looksFocused = async () => {
    const { pixels } = await readPixels(client, buttonBounds);
    const changed = pixels.filter((pixel, index) => pixel.some((value, channel) =>
      Math.abs(value - unfocused[index][channel]) > 8)).length;
    return changed > pixels.length * 0.2;
  };
  let tabs = 0;
  let isFocused = false;
  for (; tabs < 12 && !isFocused; tabs++) {
    await pressKey(client, "Tab", 9);
    await delay(200);
    await waitForBrowserPaint(client);
    isFocused = await looksFocused();
  }
  if (isFocused) await pressKey(client, "Enter", 13);
  const byKeyboard = isFocused && await waitForAccessibility(
    client, (snapshot) => findAccessibleControl(snapshot, "Rename") !== undefined, timeout, "actions by keyboard",
  ).then(() => true, () => false);
  check("Tab reaches the row button and Enter opens its actions", byKeyboard, `${tabs} tabs`);

  // Rename keeps one favorite under the new name; the list stays open.
  await clickControlWithMouse(client, "Rename", timeout);
  const nodes = await waitForAccessibility(
    client, (snapshot) => findAccessibleTextInput(snapshot, "Favorite name") !== undefined, timeout, "rename dialog",
  );
  const input = findAccessibleTextInput(nodes, "Favorite name");
  const prefilled = input.value;
  await exerciseTextInput(client, input.backendDOMNodeId, renamed);
  await clickControlWithMouse(client, "Save", timeout);
  await waitForAccessibleControl(client, `Actions for ${renamed}`, timeout, "renamed row");
  // The first save of this browser tells where favorites are kept.
  await delay(500);
  if (hasStorageNotice(await accessibilitySnapshot(client))) {
    await clickControlWithMouse(client, "OK", timeout);
    await waitForAccessibility(client, (snapshot) => !hasStorageNotice(snapshot), timeout, "storage notice closes");
  }
  const afterRename = await storedNames();
  check("rename is prefilled with the saved name", prefilled === second.name, prefilled);
  check(
    "rename from the list keeps one favorite under the new name",
    afterRename.join("|") === [MOCK_LOCATION.name, renamed].sort().join("|"),
    afterRename.join(", "),
  );

  // Delete asks first, then the row goes.
  await clickControlWithMouse(client, `Actions for ${renamed}`, timeout);
  await clickControlWithMouse(client, "Delete", timeout);
  await answerDeletion(client, renamed, "Delete", timeout);
  await waitForAccessibility(
    client,
    (snapshot) => findAccessibleControl(snapshot, `Actions for ${renamed}`) === undefined,
    timeout,
    "deleted row",
  );
  const afterDelete = await storedNames();
  check("delete from the list removes only that favorite", afterDelete.join("|") === MOCK_LOCATION.name, afterDelete.join(", "));

  // Share all is the dialog of the map.
  await clickControlWithMouse(client, "Share all", timeout);
  const sharesAll = await waitForAccessibility(
    client, (snapshot) => findAccessibleNode(snapshot, "Share favorites") !== undefined, timeout, "share all dialog",
  ).then(() => true, () => false);
  check("Share all opens the dialog that shares the favorites", sharesAll);
  return { byMouse, byScreenReader, byKeyboard, afterRename, afterDelete, sharesAll };
}
