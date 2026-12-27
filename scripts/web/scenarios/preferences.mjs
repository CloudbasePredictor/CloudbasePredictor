import { openSharedForecast, turnLaunchSitesOff } from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import { USER_STATE_STORAGE_KEY, config } from "../lib/config.mjs";
import {
  accessibilitySnapshot,
  accessibleControlHasExpectedState,
  accessibleNodeMatchesState,
  clickAccessibleControl,
  describeAccessibleState,
  findAccessibleControl,
  localStorageHas,
  reloadCurrentPage,
  waitForAccessibility,
} from "../lib/page.mjs";

export async function exercisePreferences(client, appUrl) {
  // Every choice below changes something: the launch sites, which are shown by default, are turned on again.
  await openSharedForecast(client, appUrl);
  await turnLaunchSitesOff(client);
  await waitForAccessibility(
    client,
    (nodes) => nodes.some((node) => node.name.trim() === "Settings") &&
      config.browser.persistenceSelections.every(
        (selection) => findAccessibleControl(nodes, selection.controlName) !== undefined,
      ),
    config.browser.interactionTimeoutMillis,
    "Settings controls",
  );
  const preferenceResultsBeforeReload = await selectAndVerifyPreferences(client);
  const preferenceStorageBeforeReload = await localStorageHas(client, USER_STATE_STORAGE_KEY);
  check("preferences are written to durable browser storage", preferenceStorageBeforeReload);

  await reloadCurrentPage(client);
  await waitForAccessibility(
    client,
    (nodes) => nodes.some((node) => node.name.trim() === "Settings") &&
      config.browser.persistenceSelections.every(
        (selection) => accessibleControlHasExpectedState(nodes, selection),
      ),
    config.browser.interactionTimeoutMillis,
    "persisted Settings controls",
  );
  const preferenceResultsAfterReload = await readPreferenceStates(client);
  const preferenceStorageAfterReload = await localStorageHas(client, USER_STATE_STORAGE_KEY);
  for (const result of preferenceResultsAfterReload) {
    check(`${result.id} preference survives reload`, result.matches, result.state);
  }
  check("preference storage remains present after reload", preferenceStorageAfterReload);
  return {
    beforeReload: preferenceResultsBeforeReload,
    afterReload: preferenceResultsAfterReload,
    storageBeforeReload: preferenceStorageBeforeReload,
    storageAfterReload: preferenceStorageAfterReload,
  };
}

async function selectAndVerifyPreferences(client) {
  const results = [];
  for (const selection of config.browser.persistenceSelections) {
    let nodes = await accessibilitySnapshot(client);
    const before = findAccessibleControl(nodes, selection.controlName);
    const alreadyMatched = accessibleNodeMatchesState(before, selection.expectedState);
    if (!alreadyMatched) {
      await clickAccessibleControl(client, selection.controlName, config.browser.interactionTimeoutMillis);
      nodes = await waitForAccessibility(
        client,
        (snapshot) => accessibleControlHasExpectedState(snapshot, selection),
        config.browser.interactionTimeoutMillis,
        `${selection.id} preference selection`,
      );
    }
    const control = findAccessibleControl(nodes, selection.controlName);
    const result = {
      id: selection.id,
      controlName: selection.controlName,
      expectedState: selection.expectedState,
      changed: !alreadyMatched,
      matches: accessibleNodeMatchesState(control, selection.expectedState),
      state: describeAccessibleState(control),
    };
    check(
      `${selection.id} preference changes from the fresh-profile default`,
      result.changed,
      result.state,
    );
    check(`${selection.id} preference can be selected`, result.matches, result.state);
    results.push(result);
  }
  return results;
}

async function readPreferenceStates(client) {
  const nodes = await accessibilitySnapshot(client);
  return config.browser.persistenceSelections.map((selection) => {
    const control = findAccessibleControl(nodes, selection.controlName);
    return {
      id: selection.id,
      controlName: selection.controlName,
      expectedState: selection.expectedState,
      matches: accessibleNodeMatchesState(control, selection.expectedState),
      state: describeAccessibleState(control),
    };
  });
}
