import { openWithFavorites, recentLatitudes, waitForForecastReady } from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import { FAVORITES_STORAGE_KEY, MOCK_FAVORITE, MOCK_LOCATION, config } from "../lib/config.mjs";
import {
  accessibilitySnapshot,
  accessibleToggleValue,
  clickAccessibleControl,
  clickBackendNode,
  clickControlWithMouse,
  evaluate,
  findAccessibleControl,
  findAccessibleNode,
  reloadCurrentPage,
  waitForAccessibility,
  waitForAccessibleControl,
  waitForExpression,
} from "../lib/page.mjs";
import { delay } from "../lib/util.mjs";

// "Share all" in the favorites copies a link with the places after #, and the page of such a link asks before it adds them.
export async function exerciseSharedFavorites(client, appUrl, apiMocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  const size = { width: 390, height: 844 };
  await openWithFavorites(client, `${appUrl}#/map`, size);
  await clickAccessibleControl(client, "Favorites", timeout);
  // The browser refuses the clipboard: the page must not say that it has the link.
  const refusedText = "Could not copy the link.";
  await setClipboardRefused(client, true);
  await clickAccessibleControl(client, `Actions for ${MOCK_LOCATION.name}`, timeout);
  await clickAccessibleControl(client, "Copy link", timeout);
  const onePlaceRefused = await copyMessage(client, timeout);
  check("Copy link of one place says that the browser refused it", onePlaceRefused === refusedText, onePlaceRefused);
  await setClipboardRefused(client, false);
  await clickAccessibleControl(client, `Actions for ${MOCK_LOCATION.name}`, timeout);
  await clickAccessibleControl(client, "Copy link", timeout);
  const onePlaceCopied = await copyMessage(client, timeout, refusedText);
  check("Copy link of one place says that the link is copied", onePlaceCopied === "Link copied", onePlaceCopied);
  await waitForAccessibility(
    client, (nodes) => findAccessibleNode(nodes, "Link copied") === undefined, timeout, "message of one place gone",
  );
  await clickAccessibleControl(client, "Share all", timeout);
  await setClipboardRefused(client, true);
  await clickAccessibleControl(client, "Copy link", timeout);
  const allRefused = await copyMessage(client, timeout);
  check("Copy link of all favorites says that the browser refused it", allRefused === refusedText, allRefused);
  await setClipboardRefused(client, false);
  // Through the accessibility tree, as a screen reader clicks: the dialog must stay open.
  await evaluate(client, "globalThis.__cloudbaseCopiedText = null");
  await clickAccessibleControl(client, "Copy link", timeout);
  await waitForExpression(client, "globalThis.__cloudbaseCopiedText !== null", timeout, "favorites link clipboard write");
  const copiedLink = await evaluate(client, "globalThis.__cloudbaseCopiedText");
  const expectedLink = "https://cloudbasepredictor.github.io/CloudbasePredictor/favorites/" +
    `#1~${MOCK_FAVORITE.latitude},${MOCK_FAVORITE.longitude},Brauneck%2C+Bavaria%2C+Germany~n1`;
  check("Copy link writes the link of the favorites", copiedLink === expectedLink, copiedLink);
  const allCopied = await copyMessage(client, timeout, refusedText);
  check("Copy link of all favorites says that the link is copied", allCopied === "Link copied", allCopied);
  await clickAccessibleControl(client, "Show QR code", timeout);
  const qrCode = await waitForAccessibility(
    client,
    (nodes) => findAccessibleControl(nodes, "Hide QR code") !== undefined &&
      findAccessibleNode(nodes, "Scan it with the camera of another phone.") !== undefined,
    timeout,
    "QR code of the favorites link",
  ).then(() => true, () => false);
  check("Show QR code shows the QR code of the link in the same window", qrCode);
  await clickControlWithMouse(client, "Close", timeout);

  // The saved favorite and three new places, opened through the page that the link names.
  // The last field counts the places, so the new ones go before it and the count becomes 4.
  const linked = [
    { name: "Pilatus Kulm", latitude: 46.9792, longitude: 8.2555 },
    { name: "Rigi Kulm", latitude: 47.0549, longitude: 8.4862 },
    { name: "Stanserhorn", latitude: 46.9313, longitude: 8.3473 },
  ];
  const fragment = copiedLink.split("#")[1].replace(/~n1$/, "") +
    linked.map(({ name, latitude, longitude }) => `~${latitude},${longitude},${name.replace(/ /g, "+")}`).join("") +
    `~n${linked.length + 1}`;
  await client.send("Page.navigate", { url: `${appUrl}favorites/#${fragment}` });
  await waitForAccessibleControl(
    client, "Add selected (3)", config.browser.forecastReadyTimeoutMillis, "shared favorites dialog",
  );
  const nodes = await accessibilitySnapshot(client);
  const asked = {
    newPlaces: linked.every(({ name }) => findPlaceControl(nodes, name) !== undefined),
    ticked: linked.map(({ name }) => accessibleToggleValue(findAccessibleControl(nodes, `Add ${name}`))),
    alreadySaved: findAccessibleNode(nodes, "Already saved") !== undefined &&
      findPlaceControl(nodes, MOCK_LOCATION.name) !== undefined,
    hash: await evaluate(client, "location.hash"),
  };
  check("a link of favorites lists its new places", asked.newPlaces, JSON.stringify(asked));
  check("every new place of a link is ticked at first", asked.ticked.every((value) => value === true), JSON.stringify(asked));
  check("a link of favorites lists the place that is saved already", asked.alreadySaved, JSON.stringify(asked));
  check("a link of favorites leaves the address", asked.hash === "#/map", asked.hash);

  // One place taken off, another one opened once: its forecast, nothing saved, and Back to the same list.
  await clickAccessibleControl(client, "Add Rigi Kulm", timeout);
  await waitForAccessibleControl(client, "Add selected (2)", timeout, "a place taken off the link");
  apiMocks.location = null;
  const stanserhorn = linked[2];
  await clickBackendNode(client, (await waitForPlaceControl(client, stanserhorn.name, timeout)).backendDOMNodeId);
  const forecastNodes = await waitForForecastReady(
    client, config.browser.forecastReadyTimeoutMillis, "forecast of a place of a link",
  );
  const openedOnce = {
    hash: await evaluate(client, "location.hash"),
    stored: await evaluate(client, `JSON.parse(localStorage.getItem(${JSON.stringify(FAVORITES_STORAGE_KEY)})).places.length`),
    listShown: findAccessibleControl(forecastNodes, "Add selected (2)") !== undefined,
    savable: findAccessibleControl(forecastNodes, "Save favorite") !== undefined,
    recent: await recentLatitudes(client),
  };
  check(
    "a place of a link opens its forecast",
    openedOnce.hash.startsWith("#/forecast") && openedOnce.hash.includes(`${stanserhorn.latitude}`) && !openedOnce.listShown,
    JSON.stringify(openedOnce),
  );
  check("a place of a link opened once is recent", openedOnce.recent[0] === stanserhorn.latitude, JSON.stringify(openedOnce));
  check("a place of a link opened once is not saved", openedOnce.stored === 1 && openedOnce.savable, JSON.stringify(openedOnce));
  await evaluate(client, "history.back()");
  const backNodes = await waitForAccessibility(
    client,
    (snapshot) => findAccessibleControl(snapshot, "Add selected (2)") !== undefined,
    timeout,
    "shared favorites dialog after Back",
  ).catch(() => []);
  const back = {
    shown: findAccessibleControl(backNodes, "Add selected (2)") !== undefined,
    ticked: linked.map(({ name }) => accessibleToggleValue(findAccessibleControl(backNodes, `Add ${name}`))),
    hash: await evaluate(client, "location.hash"),
  };
  apiMocks.location = MOCK_LOCATION;
  check(
    "Back from the forecast brings the list back with its ticks",
    back.shown && JSON.stringify(back.ticked) === JSON.stringify([true, false, true]),
    JSON.stringify(back),
  );

  await clickAccessibleControl(client, "Add selected (2)", timeout);
  await waitForExpression(
    client,
    `JSON.parse(localStorage.getItem(${JSON.stringify(FAVORITES_STORAGE_KEY)})).places.length === 3`,
    timeout,
    "ticked shared favorites saved",
  );
  const names = await evaluate(
    client,
    `JSON.parse(localStorage.getItem(${JSON.stringify(FAVORITES_STORAGE_KEY)})).places.map((place) => place.name)`,
  );
  check(
    "Add selected adds the ticked places first, in the order of the link, and keeps the saved favorite",
    JSON.stringify(names) === JSON.stringify(["Pilatus Kulm", "Stanserhorn", MOCK_LOCATION.name]),
    JSON.stringify(names),
  );
  await reloadCurrentPage(client);
  await delay(1000);
  const askedAgain = findAccessibleControl(await accessibilitySnapshot(client), "Add selected") !== undefined;
  check("a reload does not ask about the link again", !askedAgain);

  // A messenger that cuts the link short: nothing of it is offered.
  await client.send("Page.navigate", { url: `${appUrl}favorites/#${fragment.slice(0, -12)}` });
  const incompleteText = "This link is incomplete, so nothing was added. Ask for the link again.";
  const cutShort = await waitForAccessibility(
    client,
    (cutNodes) => findAccessibleNode(cutNodes, incompleteText) !== undefined,
    config.browser.forecastReadyTimeoutMillis,
    "incomplete favorites link",
  ).then(async () => findAccessibleControl(await accessibilitySnapshot(client), "Add selected") === undefined, () => false);
  check("a link cut short says so and offers nothing to add", cutShort);
  await clickControlWithMouse(client, "Close", timeout);
  return { copiedLink, qrCode, asked, openedOnce, back, names, cutShort };
}

async function setClipboardRefused(client, isRefused) {
  await evaluate(client, `(() => {
    globalThis.__cloudbaseClipboardWrite ??= navigator.clipboard.writeText;
    navigator.clipboard.writeText = ${isRefused}
      ? () => Promise.reject(new DOMException("Write permission denied.", "NotAllowedError"))
      : globalThis.__cloudbaseClipboardWrite;
  })()`);
}

// What the page says after "Copy link", once it is no longer the text of the copy before.
async function copyMessage(client, timeoutMillis, previous) {
  const shown = (nodes) => ["Link copied", "Could not copy the link."]
    .find((text) => text !== previous && findAccessibleNode(nodes, text) !== undefined);
  return waitForAccessibility(client, (nodes) => shown(nodes) !== undefined, timeoutMillis, "message about the copied link")
    .then(shown, () => "no message");
}

// The name of a place in the list of a link: a control that opens its forecast, named by the place and
// its coordinates.
function findPlaceControl(nodes, name) {
  return nodes.find((node) => node.role === "button" && node.name.trim().startsWith(name));
}

async function waitForPlaceControl(client, name, timeoutMillis) {
  const nodes = await waitForAccessibility(
    client,
    (snapshot) => findPlaceControl(snapshot, name) !== undefined,
    timeoutMillis,
    `${name} in the list of a link`,
  );
  return findPlaceControl(nodes, name);
}
