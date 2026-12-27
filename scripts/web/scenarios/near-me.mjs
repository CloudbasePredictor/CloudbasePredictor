import { openSmallMap } from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import { MOCK_LOCATION, config } from "../lib/config.mjs";
import {
  clickAccessibleControl,
  clickPoint,
  elementCenter,
  evaluate,
  pressKey,
  waitForExpression,
} from "../lib/page.mjs";
import { delay } from "../lib/util.mjs";

// Near me, the location button at the bottom right, with the location of the browser in each of its states: a
// refusal says where to allow it, the question of the browser shows while it is open, a fix that does not come
// is waited for until the card says so, and a fix that comes then shows "My location" at the device, whose
// "Show forecast" opens the forecast there. Escape, as Back, closes the card.
export async function exerciseNearMe(client, origin, appUrl, apiMocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  // NEAR_ME_TIMEOUT of the shared code: how long Near me waits for a fix.
  const nearMeTimeoutMillis = 15_000;
  const card = `document.querySelector(".cloudbase-map-selection-card")`;
  const cardState = `(() => {
    const card = ${card};
    const confirm = card.querySelector(".cloudbase-map-confirm");
    return {
      status: card.dataset.nearMe ?? null,
      shown: card.style.display === "flex",
      label: card.querySelector(".cloudbase-map-selection-label").textContent,
      detail: card.querySelector(".cloudbase-map-selection-detail").textContent,
      action: confirm.style.display === "none" ? null : confirm.textContent,
      history: globalThis.__cloudbaseNearMeHistory ?? [],
    };
  })()`;
  const tapNearMe = async () => {
    await clickPoint(client, await elementCenter(client, ".cloudbase-map-geolocate"));
  };
  const waitForStatus = (status, label, waitMillis = timeout) =>
    waitForExpression(client, `${card}?.dataset.nearMe === ${JSON.stringify(status)}`, waitMillis, label);
  // Every state the card passes through, also those that last only a moment.
  const recordStates = () => evaluate(client, `(() => {
    globalThis.__cloudbaseNearMeHistory = [];
    const card = ${card};
    new MutationObserver(() => {
      const status = card.dataset.nearMe;
      if (status !== undefined && globalThis.__cloudbaseNearMeHistory.at(-1) !== status) {
        globalThis.__cloudbaseNearMeHistory.push(status);
      }
    }).observe(card, { attributes: true, attributeFilter: ["data-near-me"] });
  })()`);
  const setPermission = (setting) => client.send("Browser.setPermission", {
    origin, permission: { name: "geolocation" }, setting,
  });

  await setPermission("denied");
  await openSmallMap(client, appUrl);
  await tapNearMe();
  await waitForStatus("DENIED", "Near me refused");
  const denied = await evaluate(client, cardState);
  check(
    "Near me without the permission says to allow it in the site settings and offers to try again",
    denied.shown && denied.label === "My location" && denied.detail.includes("site settings") &&
      denied.action === "Try again",
    JSON.stringify(denied),
  );

  // A browser without a window for its question refuses at once; the page here sees one that stays open.
  const { identifier: prompt } = await client.send("Page.addScriptToEvaluateOnNewDocument", {
    source: `(() => {
      const status = new EventTarget();
      status.state = "prompt";
      globalThis.__cloudbasePermission = status;
      navigator.permissions.query = () => Promise.resolve(status);
      Geolocation.prototype.watchPosition = () => 1;
    })();`,
  });
  await openSmallMap(client, appUrl);
  await recordStates();
  await tapNearMe();
  await waitForStatus("ASKING", "Near me asks");
  const asking = await evaluate(client, cardState);
  check(
    "Near me shows that the browser asks for the location while it does, without a button",
    asking.shown && asking.label === "My location" && asking.detail.includes("question of your browser") &&
      asking.action === null,
    JSON.stringify(asking),
  );
  // The browser keeps saying that it asks, and no fix comes: the question too ends with a way to try again.
  await waitForStatus("TIMED_OUT", "Near me gives up on a question without an answer", nearMeTimeoutMillis + timeout);
  const unanswered = await evaluate(client, cardState);
  check(
    "a question of the browser that never ends times out and offers to try again",
    unanswered.history.join() === "ASKING,TIMED_OUT" && unanswered.action === "Try again",
    JSON.stringify(unanswered),
  );
  // The answer of the user, at last: no.
  await evaluate(client, `(() => {
    globalThis.__cloudbasePermission.state = "denied";
    globalThis.__cloudbasePermission.dispatchEvent(new Event("change"));
  })()`);
  await waitForStatus("DENIED", "Near me refused in the question");
  await client.send("Page.removeScriptToEvaluateOnNewDocument", { identifier: prompt });

  // A browser that keeps saying that it asks after the user allowed: the position it gave proves the grant, so a
  // second tap, on a device that does not move, shows My location again rather than the question.
  const { identifier: stillPrompt } = await client.send("Page.addScriptToEvaluateOnNewDocument", {
    source: `(() => {
      const status = new EventTarget();
      status.state = "prompt";
      navigator.permissions.query = () => Promise.resolve(status);
      Geolocation.prototype.watchPosition = (success) => {
        setTimeout(() => success({
          coords: { latitude: ${MOCK_LOCATION.latitude}, longitude: ${MOCK_LOCATION.longitude}, accuracy: 10 },
          timestamp: Date.now(),
        }), 300);
        return 1;
      };
    })();`,
  });
  await openSmallMap(client, appUrl);
  await tapNearMe();
  await waitForStatus("FOUND", "Near me with a browser that still says it asks");
  await pressKey(client, "Escape", 27);
  await waitForExpression(client, `${card}.style.display === "none"`, timeout, "card closed before the second tap");
  await recordStates();
  await tapNearMe();
  await waitForStatus("FOUND", "a second Near me with a browser that still says it asks");
  const again = await evaluate(client, cardState);
  check(
    "a second Near me shows My location without the question when the browser still says that it asks",
    again.shown && !again.history.includes("ASKING"),
    JSON.stringify(again),
  );
  await client.send("Page.removeScriptToEvaluateOnNewDocument", { identifier: stillPrompt });

  await client.send("Browser.grantPermissions", { origin, permissions: ["geolocation"] });
  // Without coordinates the browser reports that the position is unavailable.
  await client.send("Emulation.setGeolocationOverride", {});
  await openSmallMap(client, appUrl);
  await recordStates();
  await tapNearMe();
  await waitForStatus("WAITING", "Near me waits for a fix");
  const waiting = await evaluate(client, cardState);
  check(
    "Near me waits for a fix with a message and without a button",
    waiting.detail.includes("Finding your location") && waiting.action === null,
    JSON.stringify(waiting),
  );
  await waitForStatus("TIMED_OUT", "Near me gives up waiting", nearMeTimeoutMillis + timeout);
  const timedOut = await evaluate(client, cardState);
  check(
    "Near me says that no fix came and offers to try again",
    timedOut.detail.includes("No location yet") && timedOut.action === "Try again",
    JSON.stringify(timedOut),
  );

  const position = { latitude: MOCK_LOCATION.latitude + 0.01, longitude: MOCK_LOCATION.longitude + 0.01, accuracy: 10 };
  await client.send("Emulation.setGeolocationOverride", position);
  await waitForStatus("FOUND", "a fix that comes late");
  await waitForExpression(client, `document.querySelector(".cloudbase-device-location") !== null`, timeout, "dot");
  // The map flies there.
  await delay(2_000);
  const found = await evaluate(client, `(() => {
    const map = document.querySelector(".cloudbase-map-canvas").getBoundingClientRect();
    const dot = document.querySelector(".cloudbase-device-location").getBoundingClientRect();
    return {
      card: ${cardState},
      dx: Math.abs(dot.x + dot.width / 2 - (map.x + map.width / 2)),
      dy: Math.abs(dot.y + dot.height / 2 - (map.y + map.height / 2)),
    };
  })()`);
  const coordinates = `${position.latitude.toFixed(4)}, ${position.longitude.toFixed(4)}`;
  check(
    "a fix that comes late shows My location with its coordinates in the middle of the map",
    found.card.label === "My location" && found.card.detail === coordinates && found.card.action === "Show forecast" &&
      found.dx < 40 && found.dy < 40,
    JSON.stringify(found),
  );

  // Escape closes the topmost layer only: what opens over the card goes first, the card stays.
  const escapeKeepsTheCard = async (name, open, isOpen) => {
    await open();
    await waitForExpression(client, isOpen, timeout, `${name} open over the card`);
    await pressKey(client, "Escape", 27);
    await waitForExpression(client, `!(${isOpen})`, timeout, `${name} closed by Escape`).catch(() => {});
    const state = await evaluate(client, `({ open: ${isOpen}, card: ${cardState} })`);
    check(
      `Escape with the ${name} over the My location card closes only the ${name}`,
      !state.open && state.card.shown && state.card.status === "FOUND",
      JSON.stringify(state),
    );
  };
  await escapeKeepsTheCard(
    "layer menu",
    async () => clickPoint(client, await elementCenter(client, ".cloudbase-map-layer-menu-button")),
    `document.querySelector(".cloudbase-map-layer-menu").style.display === "flex"`,
  );
  await escapeKeepsTheCard(
    "add form",
    async () => clickPoint(client, await elementCenter(client, ".cloudbase-map-add-point")),
    `document.querySelector("[data-testid=manual-favorite-form]").style.display === "flex"`,
  );
  await escapeKeepsTheCard(
    "Recent sheet",
    async () => {
      await clickAccessibleControl(client, "Recent", timeout);
      // The keys go to the sheet once the page of Compose has the focus; the chip that opened it is a button of the map.
      await delay(500);
      await evaluate(client, `[...document.querySelectorAll("*")].map((element) => element.shadowRoot?.querySelector("canvas"))
        .find(Boolean)?.focus()`);
    },
    `document.querySelector(".cloudbase-map-root").hasAttribute("inert")`,
  );

  // Escape, as Back, closes the card once nothing is over it; the button keeps the focus after the tap.
  await tapNearMe();
  await waitForStatus("FOUND", "Near me again");
  await pressKey(client, "Escape", 27);
  await waitForExpression(client, `${card}.style.display === "none"`, timeout, "card closed by Escape").catch(() => {});
  const closed = await evaluate(client, cardState);
  check("Escape closes the My location card", !closed.shown, JSON.stringify(closed));

  await tapNearMe();
  await waitForStatus("FOUND", "Near me for the forecast");
  // The forecast of the device is not the place that the mocks expect.
  apiMocks.location = null;
  const requestsBefore = apiMocks.forecastRequestParams.length;
  await clickPoint(client, await elementCenter(client, ".cloudbase-map-confirm"));
  await waitForExpression(client, `location.hash.startsWith("#/forecast")`, timeout, "forecast of my location");
  const hash = await evaluate(client, "location.hash");
  // Its request comes before the mocks expect their place again.
  const askedForMyLocation = () => apiMocks.forecastRequestParams.slice(requestsBefore)
    .some((request) => Math.abs(Number(request.latitude) - position.latitude) < 1e-3);
  for (let waited = 0; !askedForMyLocation() && waited < timeout; waited += 100) await delay(100);
  apiMocks.location = MOCK_LOCATION;
  const route = new URLSearchParams(hash.slice(hash.indexOf("?") + 1));
  check(
    "Show forecast of My location opens the forecast at the device",
    Math.abs(Number(route.get("lat")) - position.latitude) < 1e-3 &&
      Math.abs(Number(route.get("lon")) - position.longitude) < 1e-3,
    hash,
  );
  await client.send("Emulation.clearGeolocationOverride");
  await client.send("Browser.resetPermissions");
  return { denied, asking, unanswered, waiting, timedOut, found, closed, hash };
}
