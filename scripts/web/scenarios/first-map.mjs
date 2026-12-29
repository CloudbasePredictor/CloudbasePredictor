import {
  closeStorageNotice,
  firstShownDay,
  isCompleteForecastHash,
  openSharedForecast,
  turnLaunchSitesOff,
  waitForForecastReady,
} from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import { FAVORITES_STORAGE_KEY, MOCK_LOCATION, USER_STATE_STORAGE_KEY, config } from "../lib/config.mjs";
import {
  accessibilitySnapshot,
  accessibleNodeMatchesState,
  clickAccessibleControl,
  describeAccessibleState,
  evaluate,
  exerciseTextInput,
  findAccessibleControl,
  findAccessibleTextInput,
  localStorageHas,
  pressKey,
  waitForAccessibility,
  waitForExpression,
} from "../lib/page.mjs";
import { transfers } from "../lib/run-state.mjs";
import { transferMatchesMapLibre, waitForTransferQuiet } from "../lib/static-server.mjs";

export async function exerciseFirstMap(client, appUrl, apiMocks) {
  const transfersBefore = transfers.length;
  await openSharedForecast(client, appUrl);
  await waitForTransferQuiet();
  const initialTransferCount = transfers.length;
  const initialTransfers = transfers.slice(transfersBefore, initialTransferCount);
  // Launch sites are on by default, like on Android. Turn them off before the first map visit: the
  // favorite below then stands apart from every launch site, and the map must not request launch-site
  // data while the feature is disabled.
  const defaultLaunchSitesControl = await turnLaunchSitesOff(client);
  check(
    "launch sites are shown by default",
    accessibleNodeMatchesState(defaultLaunchSitesControl, "checked"),
    describeAccessibleState(defaultLaunchSitesControl),
  );
  const disabledMapTransfersStart = transfers.length;

  await clickAccessibleControl(client, "Back", config.browser.interactionTimeoutMillis);
  await waitForExpression(
    client,
    `document.querySelector(".cloudbase-map-root") !== null &&
      document.querySelector(".cloudbase-map-canvas") !== null`,
    config.browser.mapMountTimeoutMillis,
    "MapLibre DOM adapter mount",
  );
  await waitForExpression(
    client,
    `document.querySelector(".cloudbase-map-canvas canvas") !== null`,
    config.browser.mapMountTimeoutMillis,
    "MapLibre canvas mount",
  );
  await waitForTransferQuiet();
  const mapState = await evaluate(client, `({
    rootLabel: document.querySelector(".cloudbase-map-root")?.getAttribute("aria-label") ?? "",
    geolocationLabel: document.querySelector(".cloudbase-map-geolocate")?.getAttribute("aria-label") ?? "",
    mapCanvasCount: document.querySelectorAll(".cloudbase-map-canvas canvas").length
  })`);
  check("map adapter has an accessible label", mapState.rootLabel.length > 0, mapState.rootLabel);
  check(
    "map geolocation control has an accessible label",
    mapState.geolocationLabel.length > 0,
    mapState.geolocationLabel,
  );
  check("MapLibre canvas mounts", mapState.mapCanvasCount > 0, String(mapState.mapCanvasCount));
  const disabledLaunchTransfers = transfers
    .slice(disabledMapTransfersStart)
    .filter((transfer) => transfer.path.startsWith("data/launch-sites"));
  check(
    "launch-site data is not requested on the map while disabled",
    disabledLaunchTransfers.length === 0,
    disabledLaunchTransfers.map((transfer) => transfer.path).join(", "),
  );

  // The map camera is written to the durable user-state document on load, so it can be restored
  // (default Berlin) on the next open/reload, matching Android's SharedPreferencesMapCameraStore.
  let cameraPersisted = false;
  try {
    await waitForExpression(
      client,
      `(localStorage.getItem(${JSON.stringify(USER_STATE_STORAGE_KEY)}) ?? "").includes("map_camera_latitude")`,
      config.browser.interactionTimeoutMillis,
      "map camera persistence",
    );
    cameraPersisted = true;
  } catch {
    cameraPersisted = false;
  }
  check("map camera is persisted to durable storage after opening the map", cameraPersisted);

  // The map offers its layers in a menu behind one of its buttons at the bottom right.
  const hasLayerMenu = findAccessibleControl(await accessibilitySnapshot(client), "Map layer") !== undefined;
  if (hasLayerMenu) await clickAccessibleControl(client, "Map layer", config.browser.interactionTimeoutMillis);
  const mapAccessibility = await accessibilitySnapshot(client);
  const geolocationControl = findAccessibleControl(mapAccessibility, "Near me");
  check(
    "map geolocation control is present in the accessibility tree",
    geolocationControl !== undefined,
  );
  for (const layerName of config.browser.requiredMapLayerNames) {
    check(
      `accessible map-layer control: ${layerName}`,
      findAccessibleControl(mapAccessibility, layerName) !== undefined,
    );
  }
  const initialLayerControl = findAccessibleControl(mapAccessibility, "Streets");
  check(
    "default map layer exposes pressed accessibility state",
    accessibleNodeMatchesState(initialLayerControl, "selected"),
    describeAccessibleState(initialLayerControl),
  );
  if (hasLayerMenu) await clickAccessibleControl(client, "Map layer", config.browser.interactionTimeoutMillis);
  // The manual-add form is the map's only text input: it accepts a name plus coordinates in decimal,
  // DMS, or N/E notation and saves the result as a favorite, exactly like Android's ManualFavoriteDialog.
  await clickAccessibleControl(client, "Add a location manually", config.browser.interactionTimeoutMillis);
  const manualFormAccessibility = await waitForAccessibility(
    client,
    (nodes) => findAccessibleTextInput(nodes, "Favorite name") !== undefined &&
      findAccessibleTextInput(nodes, "Coordinates") !== undefined,
    config.browser.interactionTimeoutMillis,
    "manual-favorite form",
  );
  const manualNameInput = findAccessibleTextInput(manualFormAccessibility, "Favorite name");
  const manualCoordinatesInput = findAccessibleTextInput(manualFormAccessibility, "Coordinates");
  check("accessible manual-favorite name input", manualNameInput !== undefined);
  check("accessible manual-favorite coordinates input", manualCoordinatesInput !== undefined);
  check(
    "manual-favorite inputs are focusable",
    manualNameInput?.backendDOMNodeId !== undefined && manualCoordinatesInput?.backendDOMNodeId !== undefined,
  );
  // The point understood shows under the field before it is saved.
  const understoodLine = () => evaluate(client, `(() => {
    const line = document.querySelector("[data-testid=manual-favorite-understood]");
    const save = document.querySelector(".cloudbase-map-manual-save");
    return { text: line.textContent, saveY: save.getBoundingClientRect().y };
  })()`);
  const lineBefore = await understoodLine();
  await exerciseTextInput(client, manualNameInput.backendDOMNodeId, MOCK_LOCATION.name);
  await exerciseTextInput(
    client,
    manualCoordinatesInput.backendDOMNodeId,
    `${MOCK_LOCATION.latitude}, ${MOCK_LOCATION.longitude}`,
  );
  const typedManualInput = await accessibilitySnapshot(client);
  const manualInputValues = {
    name: findAccessibleTextInput(typedManualInput, "Favorite name")?.value ?? "",
    coordinates: findAccessibleTextInput(typedManualInput, "Coordinates")?.value ?? "",
  };
  check(
    "manual-favorite form accepts keyboard input",
    manualInputValues.name === MOCK_LOCATION.name &&
      manualInputValues.coordinates === `${MOCK_LOCATION.latitude}, ${MOCK_LOCATION.longitude}`,
    JSON.stringify(manualInputValues),
  );
  const lineAfter = await understoodLine();
  check(
    "manual-favorite form shows the understood point and keeps Save in its place",
    lineBefore.text === "" &&
      lineAfter.text ===
        `${MOCK_LOCATION.latitude.toFixed(4)}° N, ${MOCK_LOCATION.longitude.toFixed(4)}° E` &&
      lineAfter.saveY === lineBefore.saveY,
    JSON.stringify({ lineBefore, lineAfter }),
  );

  // Enter saves as the button does, but not the Enter of an input method that only confirms its text.
  await evaluate(client, `document.querySelector("[data-testid=manual-favorite-coordinates]")
    .dispatchEvent(new KeyboardEvent("keydown", { key: "Enter", isComposing: true, bubbles: true }))`);
  check(
    "Enter of an input method leaves the manual-favorite form open",
    await evaluate(client, `document.querySelector("[data-testid=manual-favorite-form]").style.display === "flex"`),
  );
  await pressKey(client, "Enter", 13);
  const favoriteMarkerSelector =
    `.cloudbase-map-canvas [aria-label=${JSON.stringify(MOCK_LOCATION.name)}]`;
  await waitForExpression(
    client,
    `document.querySelector(${JSON.stringify(favoriteMarkerSelector)}) !== null &&
      document.querySelector(".cloudbase-map-manual-form")?.style.display === "none"`,
    config.browser.interactionTimeoutMillis,
    "favorite saved from the manual-add form",
  );
  check("manually added location is written to durable browser storage", await localStorageHas(client, FAVORITES_STORAGE_KEY));
  // The first save tells where favorites are stored.
  await closeStorageNotice(client, config.browser.interactionTimeoutMillis, "storage notice closed over the map");

  // Tapping the favorite marker selects it (Android snaps to a favorite within ~200 m of the tap).
  await evaluate(client, `document.querySelector(${JSON.stringify(favoriteMarkerSelector)}).click()`);
  await waitForExpression(
    client,
    `document.querySelector(".cloudbase-map-selection-card")?.style.display === "flex" &&
      document.querySelector(".cloudbase-map-confirm")?.disabled === false &&
      document.querySelector(".cloudbase-map-selection-label")?.textContent === ${JSON.stringify(MOCK_LOCATION.name)}`,
    config.browser.interactionTimeoutMillis,
    "deterministic map selection",
  );
  const selectionState = await evaluate(client, `({
    label: document.querySelector(".cloudbase-map-selection-label")?.textContent ?? "",
    confirmLabel: document.querySelector(".cloudbase-map-confirm")?.textContent ?? ""
  })`);
  check(
    "tapping a favorite marker selects that location",
    selectionState.label === MOCK_LOCATION.name,
    selectionState.label,
  );
  check(
    "map selection exposes Show forecast",
    selectionState.confirmLabel === "Show forecast",
    selectionState.confirmLabel,
  );

  await waitForTransferQuiet();
  const mapTransferEndCount = transfers.length;
  const mapTransfers = transfers.slice(initialTransferCount, mapTransferEndCount);
  const mapLazyAssetPattern = new RegExp(config.browser.mapLazyAssetPattern, "iu");
  const isMapLibreTransfer = (transfer) => transferMatchesMapLibre(
    transfer,
    mapLazyAssetPattern,
    config.browser.mapLazyAssetMarkers ?? [],
  );
  check(
    "MapLibre assets are absent from initial startup transfers",
    initialTransfers.every((transfer) => !isMapLibreTransfer(transfer)),
    initialTransfers.map((transfer) => transfer.path).join(", "),
  );
  check(
    "MapLibre chunk loads only after opening the map",
    mapTransfers.some(isMapLibreTransfer),
    mapTransfers.map((transfer) => transfer.path).join(", "),
  );

  await clickAccessibleControl(client, "Show forecast", config.browser.interactionTimeoutMillis);
  const confirmedForecastAccessibility = await waitForForecastReady(
    client,
    config.browser.forecastReadyTimeoutMillis,
    "forecast selected from the map",
  );
  const confirmedHash = await evaluate(client, "location.hash");
  check(
    "map selection navigates to a complete shareable forecast URL",
    isCompleteForecastHash(confirmedHash, MOCK_LOCATION),
    confirmedHash,
  );
  check(
    "confirmed forecast belongs to a favorite",
    findAccessibleControl(confirmedForecastAccessibility, "Edit favorite") !== undefined,
  );
  await evaluate(client, "globalThis.__cloudbaseCopiedText = null");
  await clickAccessibleControl(client, "Edit favorite", config.browser.interactionTimeoutMillis);
  await clickAccessibleControl(client, "Copy link", config.browser.interactionTimeoutMillis);
  // The address of today follows the calendar and names no hour that nobody chose; a link that is sent names
  // the day and the hour on the screen.
  const confirmedDay = firstShownDay(confirmedForecastAccessibility, apiMocks.today);
  const expectedShareUrl = `${appUrl}${confirmedHash}&hour=12`.replace("day=0", `date=${confirmedDay}`);
  await waitForExpression(
    client,
    `globalThis.__cloudbaseCopiedText === ${JSON.stringify(expectedShareUrl)}`,
    config.browser.interactionTimeoutMillis,
    "Copy link clipboard write",
  );
  const copiedShareUrl = await evaluate(client, "globalThis.__cloudbaseCopiedText");
  check("Copy link writes the complete shareable URL", copiedShareUrl === expectedShareUrl, copiedShareUrl);
  return { mapTransfers, manualInputValues, selectionState, confirmedHash, copiedShareUrl };
}
