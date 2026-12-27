import {
  answerDeletion,
  asksToDelete,
  hasStorageNotice,
  saveFirstFavorite,
  waitForForecastReady,
} from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import { FAVORITES_STORAGE_KEY, MOCK_LOCATION, RENAMED_FAVORITE, config } from "../lib/config.mjs";
import {
  accessibilityContainsName,
  accessibilitySnapshot,
  clickControlWithMouse,
  evaluate,
  exerciseTextInput,
  findAccessibleControl,
  findAccessibleTextInput,
  reloadCurrentPage,
  waitForAccessibility,
  waitForAccessibleControl,
  waitForExpression,
} from "../lib/page.mjs";
import { delay } from "../lib/util.mjs";

// Renames the saved favorite, deletes it, and saves it again under its first name.
export async function exerciseFavoriteEditor(client, appUrl) {
  const timeout = config.browser.interactionTimeoutMillis;
  const readNames = () => evaluate(
    client,
    `JSON.parse(localStorage.getItem(${JSON.stringify(FAVORITES_STORAGE_KEY)}) ?? '{"places":[]}').places
      .map((place) => place.name)`,
  );
  const saveAs = async (openName, name) => {
    await clickControlWithMouse(client, openName, timeout);
    const nodes = await waitForAccessibility(
      client,
      (snapshot) => findAccessibleTextInput(snapshot, "Favorite name") !== undefined,
      timeout,
      `${openName} dialog`,
    );
    const input = findAccessibleTextInput(nodes, "Favorite name");
    await exerciseTextInput(client, input.backendDOMNodeId, name);
    await clickControlWithMouse(client, "Save", timeout);
    await waitForExpression(
      client,
      `(localStorage.getItem(${JSON.stringify(FAVORITES_STORAGE_KEY)}) ?? "").includes(${JSON.stringify(name)}) &&
        new URLSearchParams(location.hash.split("?")[1] ?? "").get("name") === ${JSON.stringify(name)}`,
      timeout,
      `favorite saved as ${name}`,
    );
    await delay(500);
    check(`saving as ${name} shows no second storage notice`, !hasStorageNotice(await accessibilitySnapshot(client)));
    return input.value;
  };

  // The first save of a browser shows the storage notice; those below must not show it again.
  await saveFirstFavorite(client, appUrl);
  const namesBefore = await readNames();
  const prefilled = await saveAs("Edit favorite", RENAMED_FAVORITE);
  const namesAfter = await readNames();
  check("favorite editor is prefilled with the current name", prefilled === MOCK_LOCATION.name, prefilled);
  check(
    "renaming a favorite neither loses nor duplicates it",
    namesBefore.length === 1 && namesBefore[0] === MOCK_LOCATION.name &&
      namesAfter.length === 1 && namesAfter[0] === RENAMED_FAVORITE,
    `${JSON.stringify(namesBefore)} -> ${JSON.stringify(namesAfter)}`,
  );
  await reloadCurrentPage(client);
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "renamed favorite after reload");
  check(
    "forecast shows the new favorite name after reload",
    await accessibilityContainsName(client, RENAMED_FAVORITE),
  );

  // The question names the saved place, and Cancel gives the typed name back.
  const typedName = "Typed but not saved";
  await clickControlWithMouse(client, "Edit favorite", timeout);
  const nameField = await waitForAccessibility(
    client,
    (snapshot) => findAccessibleTextInput(snapshot, "Favorite name") !== undefined,
    timeout,
    "favorite editor before deletion",
  );
  await exerciseTextInput(client, findAccessibleTextInput(nameField, "Favorite name").backendDOMNodeId, typedName);
  await clickControlWithMouse(client, "Delete", timeout);
  await answerDeletion(client, RENAMED_FAVORITE, "Cancel", timeout);
  const afterCancel = await waitForAccessibility(
    client,
    (snapshot) => findAccessibleTextInput(snapshot, "Favorite name") !== undefined,
    timeout,
    "favorite editor after Cancel",
  );
  const keptName = findAccessibleTextInput(afterCancel, "Favorite name").value;
  check(
    "Cancel keeps the favorite and the typed name in its editor",
    keptName === typedName && (await readNames())[0] === RENAMED_FAVORITE,
    keptName,
  );
  await clickControlWithMouse(client, "Delete", timeout);
  await answerDeletion(client, RENAMED_FAVORITE, "Delete", timeout);
  const afterDeletion = await waitForAccessibility(
    client,
    (snapshot) => findAccessibleControl(snapshot, "Save favorite") !== undefined &&
      findAccessibleTextInput(snapshot, "Favorite name") === undefined,
    timeout,
    "favorite control after deletion",
  );
  check(
    "a confirmed deletion closes the question and the editor",
    !asksToDelete(afterDeletion, RENAMED_FAVORITE) && (await readNames()).length === 0,
  );
  await saveAs("Save favorite", MOCK_LOCATION.name);
  await waitForAccessibleControl(client, "Edit favorite", timeout, "favorite control after saving");
  return { prefilled, namesBefore, namesAfter };
}
