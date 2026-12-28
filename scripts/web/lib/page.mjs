import { BrowserGoneError } from "./cdp-client.mjs";
import { STATE_SUFFIXES, config } from "./config.mjs";
import { settledReadings } from "./run-state.mjs";
import { delay } from "./util.mjs";

// The modifier bit of the DevTools protocol.
export const SHIFT_KEY = 8;
const TEXT_INPUT_ROLES = new Set(["textbox", "searchbox"]);
export const INTERACTIVE_ROLES = new Set([
  "button",
  "checkbox",
  "combobox",
  "link",
  "menuitemradio",
  "option",
  "radio",
  "searchbox",
  "slider",
  "switch",
  "tab",
  "textbox",
]);
// Compose replaces the DOM node of a control when it lays out again, so a node of the last snapshot
// can be gone, or not laid out yet, when its box is read.
const GONE_NODE = /Could not compute box model|No node with given id|Node with given id does not belong/u;

export async function evaluate(client, expression) {
  const result = await client.send("Runtime.evaluate", {
    expression,
    awaitPromise: true,
    returnByValue: true,
  });
  if (result.exceptionDetails) {
    throw new Error(result.exceptionDetails.text ?? `Evaluation failed: ${expression}`);
  }
  return result.result.value;
}

export async function waitForExpression(client, expression, timeoutMillis, label) {
  const deadline = performance.now() + timeoutMillis;
  let lastError;
  while (performance.now() < deadline) {
    try {
      if (await evaluate(client, `Boolean(${expression})`)) return;
    } catch (error) {
      if (error instanceof BrowserGoneError) throw error;
      lastError = error;
    }
    await delay(100);
  }
  const detail = lastError instanceof Error ? `: ${lastError.message}` : "";
  throw new Error(`${label} did not complete within ${timeoutMillis} ms${detail}`);
}

export async function waitForBrowserPaint(client) {
  await evaluate(
    client,
    "new Promise((resolve) => requestAnimationFrame(() => requestAnimationFrame(resolve)))",
  );
}

export async function localStorageHas(client, key) {
  return evaluate(client, `localStorage.getItem(${JSON.stringify(key)}) !== null`);
}

export async function reloadCurrentPage(client) {
  await evaluate(client, "window.__cloudbaseReleaseGateReloadMarker = true");
  await client.send("Page.reload", { ignoreCache: true });
  await waitForExpression(
    client,
    `document.readyState === "complete" &&
      window.__cloudbaseReleaseGateReloadMarker === undefined &&
      document.querySelector("#cloudbase-app")?.childElementCount > 0`,
    config.browser.forecastReadyTimeoutMillis,
    "application reload",
  );
}

/** Opens [url] with [source] run before the app. */
export async function openWithScript(client, url, source) {
  const { identifier } = await client.send("Page.addScriptToEvaluateOnNewDocument", { source });
  await client.send("Page.navigate", { url: "about:blank" });
  await client.send("Page.navigate", { url });
  await waitForExpression(
    client, `location.href !== "about:blank" && document.readyState !== "loading"`,
    config.browser.startupBudgetMillis, "page with a script",
  );
  await client.send("Page.removeScriptToEvaluateOnNewDocument", { identifier });
}

/** From now on the page keeps the links it opens in `__cloudbaseOpened` and does not follow them. */
export async function recordOpenedLinks(client) {
  await evaluate(client, `(() => {
    globalThis.__cloudbaseOpened = [];
    globalThis.open = (...args) => { globalThis.__cloudbaseOpened.push(args.slice(0, 2).map(String)); return null; };
  })()`);
}

export async function accessibilitySnapshot(client) {
  const result = await client.send("Accessibility.getFullAXTree");
  return result.nodes
    .filter((node) => !node.ignored)
    .map((node) => ({
      role: node.role?.value ?? "",
      name: node.name?.value ?? "",
      value: String(node.value?.value ?? ""),
      description: node.description?.value ?? "",
      properties: Object.fromEntries(
        (node.properties ?? []).map((property) => [property.name, property.value?.value]),
      ),
      backendDOMNodeId: node.backendDOMNodeId,
    }));
}

export async function waitForAccessibility(client, predicate, timeoutMillis, label) {
  const deadline = performance.now() + timeoutMillis;
  while (performance.now() < deadline) {
    const nodes = await accessibilitySnapshot(client);
    if (predicate(nodes)) return nodes;
    await delay(100);
  }
  throw new Error(`${label} did not complete within ${timeoutMillis} ms`);
}

export async function waitForAccessibleControl(client, name, timeoutMillis, label = name) {
  const nodes = await waitForAccessibility(
    client,
    (snapshot) => findAccessibleControl(snapshot, name) !== undefined,
    timeoutMillis,
    label,
  );
  return findAccessibleControl(nodes, name);
}

export async function accessibilityContainsName(client, name) {
  const nodes = await accessibilitySnapshot(client);
  return nodes.some((node) => node.name.trim() === name);
}

export function findAccessibleControl(nodes, name) {
  const controls = nodes.filter((node) => INTERACTIVE_ROLES.has(node.role));
  // A name with its state, such as "Forecast selected" in the rail, before others that only begin alike.
  return controls.find((node) => node.name.trim() === name) ??
    controls.find((node) => STATE_SUFFIXES.some((state) => node.name.trim() === `${name} ${state}`)) ??
    controls.find((node) => node.name.trim().startsWith(`${name} `));
}

export function findAccessibleNode(nodes, name) {
  return nodes.find((node) => node.name.trim() === name);
}

export function findAccessibleTextInput(nodes, name) {
  return nodes.find((node) => TEXT_INPUT_ROLES.has(node.role) && node.name.trim() === name);
}

export function accessibleControlHasExpectedState(nodes, selection) {
  return accessibleNodeMatchesState(
    findAccessibleControl(nodes, selection.controlName),
    selection.expectedState,
  );
}

export function accessibleNodeMatchesState(node, expectedState) {
  if (!node) return false;
  const value = accessibleToggleValue(node);
  if (expectedState === "selected" || expectedState === "checked") return value === true;
  if (expectedState === "unselected" || expectedState === "unchecked") return value === false;
  throw new Error(`Unsupported accessible state in release-gate config: ${expectedState}`);
}

export function accessibleToggleValue(node) {
  for (const property of ["checked", "selected", "pressed"]) {
    const value = node?.properties?.[property];
    if (value === true || value === "true") return true;
    if (value === false || value === "false") return false;
  }
  const accessibleText = `${node?.name ?? ""} ${node?.description ?? ""}`.toLowerCase();
  if (/\b(?:not selected|not checked|unchecked)\b/u.test(accessibleText)) return false;
  if (/\b(?:selected|checked)\b/u.test(accessibleText)) return true;
  return undefined;
}

export function describeAccessibleState(node) {
  if (!node) return "control not found";
  const exposed = ["checked", "selected", "pressed"]
    .filter((property) => node.properties?.[property] !== undefined)
    .map((property) => `${property}=${node.properties[property]}`);
  if (exposed.length > 0) return exposed.join(", ");
  const fallback = accessibleToggleValue(node);
  return fallback === undefined ? "selection state not exposed" : `accessible-name state=${fallback}`;
}

export async function nodeBounds(client, backendDOMNodeId, box = "content") {
  const { model } = await client.send("DOM.getBoxModel", { backendNodeId: backendDOMNodeId });
  const quad = model[box] ?? model.border;
  const xs = quad.filter((_, index) => index % 2 === 0);
  const ys = quad.filter((_, index) => index % 2 === 1);
  const x = Math.min(...xs);
  const y = Math.min(...ys);
  return { x, y, width: Math.max(...xs) - x, height: Math.max(...ys) - y };
}

/**
 * The bounds of the node that [find] picks from [nodes] or a fresh snapshot. A node that is not there
 * is looked for again for [absentMillis], then the result is null. A node that Compose replaces before
 * its box is read is looked up again, by its exact role and name, for [timeoutMillis]; a node that does
 * not come back, or a box that still cannot be read, then ends the scenario. With [mayRename] it is whatever [find]
 * picks then: the name of a chart tells its place and day, so it changes with each forecast that arrives.
 */
export async function findBounds(client, find, {
  box = "content",
  nodes,
  absentMillis = 2_000,
  timeoutMillis = config.browser.interactionTimeoutMillis,
  mayRename = false,
} = {}) {
  const start = performance.now();
  let snapshot = nodes ?? await accessibilitySnapshot(client);
  let pick = find;
  let goneError;
  let goneName;
  for (;;) {
    const node = pick(snapshot);
    if (node?.backendDOMNodeId !== undefined) {
      try {
        return await nodeBounds(client, node.backendDOMNodeId, box);
      } catch (error) {
        if (!GONE_NODE.test(error?.message ?? "")) throw error;
        goneError = error;
        const { role, name } = node;
        goneName = `${role} "${name}"`;
        // First what [find] picks: a dialog can have buttons named like those of the dialog below it.
        if (!mayRename) {
          pick = (candidates) => [find(candidates), ...candidates]
            .find((candidate) => candidate?.role === role && candidate.name === name);
        }
      }
    }
    const waited = performance.now() - start;
    if (goneError === undefined) {
      if (waited > absentMillis) return null;
    } else if (waited > timeoutMillis) {
      throw new Error(`${goneName} was replaced and not found again within ${timeoutMillis} ms: ${goneError.message}`);
    }
    await delay(100);
    snapshot = await accessibilitySnapshot(client);
  }
}

/** The bounds of what [find] picks by [name], with a node that Compose replaces looked up again; it must be there. */
export async function requiredBounds(client, name, find = findAccessibleControl, box = "content") {
  const bounds = await findBounds(client, (nodes) => find(nodes, name), { box });
  if (bounds === null) throw new Error(`${name} is not on the page`);
  return bounds;
}

/** The middle of the element and whether a tap there would really hit it; null when there is none. */
export function elementCenter(client, selector) {
  return evaluate(client, `(() => {
    const element = document.querySelector(${JSON.stringify(selector)});
    if (element === null) return null;
    const bounds = element.getBoundingClientRect();
    const center = { x: bounds.x + bounds.width / 2, y: bounds.y + bounds.height / 2 };
    // Only what a tap at this point would really hit counts.
    const hit = document.elementFromPoint(center.x, center.y);
    return { ...center, isHit: hit !== null && element.contains(hit) };
  })()`);
}

export function elementBounds(client, selector) {
  return evaluate(client, `(() => {
    const { x, y, width, height } = document.querySelector(${JSON.stringify(selector)}).getBoundingClientRect();
    return { x, y, width, height };
  })()`);
}

/**
 * The controls of [names] that are not whole inside the area. The bounds of a node end where it is cut
 * off, so a control at least 30 px both ways is whole only when it ends strictly inside the area.
 */
export async function cutControls(client, names, { x = 0, y = 0, width, height }) {
  const nodes = await accessibilitySnapshot(client);
  const cut = [];
  for (const name of names) {
    const bounds = await findBounds(client, (snapshot) => findAccessibleControl(snapshot, name), { box: "border", nodes });
    const isWhole = bounds !== null && bounds.width >= 30 && bounds.height >= 30 && bounds.x >= x && bounds.y >= y &&
      bounds.x + bounds.width <= x + width && bounds.y + bounds.height <= y + height;
    if (!isWhole) cut.push(`${name} ${JSON.stringify(bounds)}`);
  }
  return cut;
}

/**
 * The value of [read] once the app has stopped changing it: after a resize, a drag or a new pane the
 * app lays out again in its own time, later on a busy machine. A reading counts once three in a row,
 * a quarter of a second apart, agree; after 8 seconds the last one counts, and the check that uses it
 * decides.
 */
export async function settledReading(client, read, timeoutMillis = 8_000) {
  const start = performance.now();
  const deadline = start + timeoutMillis;
  let previous = JSON.stringify(await read());
  let agreeing = 1;
  while (performance.now() < deadline && agreeing < 3) {
    await delay(250);
    await waitForBrowserPaint(client);
    const current = JSON.stringify(await read());
    agreeing = current === previous ? agreeing + 1 : 1;
    previous = current;
  }
  const waited = Math.round(performance.now() - start);
  settledReadings.count++;
  settledReadings.totalMillis += waited;
  settledReadings.longestMillis = Math.max(settledReadings.longestMillis, waited);
  if (agreeing < 3) settledReadings.unsettled++;
  return previous === undefined ? undefined : JSON.parse(previous);
}

/**
 * Waits until the page has stopped laying out: the window size and the place of every element of the
 * app, also in shadow roots, stay the same. The insides of the map are left out: tiles and markers
 * move by themselves.
 */
export function settleLayout(client) {
  return settledReading(client, () => evaluate(client, `(() => {
    const places = [innerWidth, innerHeight];
    const visit = (root) => {
      for (const element of root.querySelectorAll("*")) {
        if (element.parentElement?.closest(".maplibregl-map, .cloudbase-map-canvas")) continue;
        const { x, y, width, height } = element.getBoundingClientRect();
        places.push(x, y, width, height);
        if (element.shadowRoot) visit(element.shadowRoot);
      }
    };
    visit(document.body);
    return places.map(Math.round).join();
  })()`));
}

/** Waits until the control, for example in a sheet that slides in, has stopped moving. */
export async function waitForStillControl(client, name, timeoutMillis) {
  const deadline = performance.now() + timeoutMillis;
  let previous;
  while (performance.now() < deadline) {
    const remaining = () => Math.max(0, deadline - performance.now());
    await waitForAccessibleControl(client, name, remaining());
    const bounds = await findBounds(client, (snapshot) => findAccessibleControl(snapshot, name), {
      absentMillis: Math.min(2_000, remaining()),
      timeoutMillis: remaining(),
    });
    // A control that is gone is not still.
    const place = bounds === null ? undefined : JSON.stringify(bounds);
    if (place !== undefined && place === previous) return;
    previous = place;
    await delay(100);
  }
  throw new Error(`${name} did not stop moving within ${timeoutMillis} ms`);
}

/** A panel that opens is animated: its map can be used once it keeps its size. */
export async function waitForSteadyBox(client, selector) {
  const deadline = performance.now() + config.browser.interactionTimeoutMillis;
  let last;
  let since = performance.now();
  while (performance.now() - since < 300 && performance.now() < deadline) {
    const box = JSON.stringify(await elementBounds(client, selector));
    if (box !== last) since = performance.now();
    last = box;
    await delay(50);
  }
}

/** Gives the page a new window size and waits until it has seen it and laid out again. */
export async function resizeWindow(client, { width, height, mobile }) {
  // Never shorter than the 700 ms the checks slept before.
  const earliest = performance.now() + 700;
  await client.send("Emulation.setDeviceMetricsOverride", { width, height, deviceScaleFactor: 1, mobile });
  await waitForExpression(
    client,
    `innerWidth === ${width} && innerHeight === ${height}`,
    config.browser.interactionTimeoutMillis,
    `window of ${width}x${height}`,
  );
  await settleLayout(client);
  await delay(Math.max(0, earliest - performance.now()));
}

export async function clickAccessibleControl(client, name, timeoutMillis) {
  const node = await waitForAccessibleControl(client, name, timeoutMillis, `${name} control`);
  if (!node?.backendDOMNodeId) {
    throw new Error(`${name} is accessible but has no DOM node for interaction`);
  }
  await clickBackendNode(client, node.backendDOMNodeId);
}

export async function clickBackendNode(client, backendDOMNodeId) {
  const resolved = await client.send("DOM.resolveNode", { backendNodeId: backendDOMNodeId });
  const objectId = resolved.object?.objectId;
  if (objectId) {
    try {
      const result = await client.send("Runtime.callFunctionOn", {
        objectId,
        functionDeclaration: `function () {
          if (this.disabled) throw new Error("Control is disabled");
          this.click();
        }`,
      });
      if (!result.exceptionDetails) return;
    } finally {
      await client.send("Runtime.releaseObject", { objectId });
    }
  }

  try {
    await client.send("DOM.scrollIntoViewIfNeeded", { backendNodeId: backendDOMNodeId });
    const { model } = await client.send("DOM.getBoxModel", { backendNodeId: backendDOMNodeId });
    const quad = model.content ?? model.border;
    const xs = quad.filter((_, index) => index % 2 === 0);
    const ys = quad.filter((_, index) => index % 2 === 1);
    const x = (Math.min(...xs) + Math.max(...xs)) / 2;
    const y = (Math.min(...ys) + Math.max(...ys)) / 2;
    await client.send("Input.dispatchMouseEvent", { type: "mouseMoved", x, y });
    await client.send("Input.dispatchMouseEvent", {
      type: "mousePressed",
      x,
      y,
      button: "left",
      clickCount: 1,
    });
    await client.send("Input.dispatchMouseEvent", {
      type: "mouseReleased",
      x,
      y,
      button: "left",
      clickCount: 1,
    });
  } catch (pointerError) {
    throw new Error(`Could not activate accessible DOM node: ${pointerError}`);
  }
}

/**
 * The bounds of the control once it has a size: one that slides in from outside the page is known before, as an empty
 * box in the corner of the page, where a click would hit something else.
 */
async function shownBounds(client, name, timeoutMillis) {
  const deadline = performance.now() + timeoutMillis;
  do {
    const bounds = await findBounds(client, (nodes) => findAccessibleControl(nodes, name), { timeoutMillis });
    if (bounds?.width > 0 && bounds.height > 0) return bounds;
    await delay(50);
  } while (performance.now() < deadline);
  throw new Error(`${name} control did not show within ${timeoutMillis} ms`);
}

/** Clicks what is on top at the control's place, unlike clickAccessibleControl, which calls click(). */
export async function clickControlWithMouse(client, name, timeoutMillis) {
  await waitForAccessibleControl(client, name, timeoutMillis, `${name} control`);
  await waitForBrowserPaint(client);
  const bounds = await shownBounds(client, name, timeoutMillis);
  await clickPoint(client, { x: bounds.x + bounds.width / 2, y: bounds.y + bounds.height / 2 });
}

/** The same in a list or a chart that has just opened: a click while it still moves in can miss it or close the list. */
export async function clickRestingControlWithMouse(client, name, timeoutMillis) {
  await waitForAccessibleControl(client, name, timeoutMillis, `${name} control`);
  await shownBounds(client, name, timeoutMillis);
  const bounds = await settledReading(client, () => requiredBounds(client, name));
  await clickPoint(client, { x: bounds.x + bounds.width / 2, y: bounds.y + bounds.height / 2 });
}

export async function clickPoint(client, { x, y }) {
  await client.send("Input.dispatchMouseEvent", { type: "mouseMoved", x, y });
  for (const type of ["mousePressed", "mouseReleased"]) {
    await client.send("Input.dispatchMouseEvent", { type, x, y, button: "left", clickCount: 1 });
  }
}

export async function dragMouse(client, from, to) {
  const steps = 6;
  await client.send("Input.dispatchMouseEvent", { type: "mouseMoved", ...from });
  await client.send("Input.dispatchMouseEvent", { type: "mousePressed", ...from, button: "left", clickCount: 1 });
  for (let step = 1; step <= steps; step++) {
    await client.send("Input.dispatchMouseEvent", {
      type: "mouseMoved",
      x: from.x + ((to.x - from.x) * step) / steps,
      y: from.y + ((to.y - from.y) * step) / steps,
      button: "left",
      buttons: 1,
    });
    await waitForBrowserPaint(client);
  }
  // Rest before the release so the map does not glide on.
  await delay(300);
  await client.send("Input.dispatchMouseEvent", { type: "mouseReleased", ...to, button: "left", clickCount: 1 });
}

export function sendTouch(client, type, points) {
  return client.send("Input.dispatchTouchEvent", { type, touchPoints: points.map((point, id) => ({ ...point, id })) });
}

/** Moves one finger per point of [from] to the same point of [to], in steps that the page draws. */
export async function moveTouch(client, from, to) {
  const steps = 8;
  await sendTouch(client, "touchStart", from);
  for (let step = 1; step <= steps; step++) {
    await waitForBrowserPaint(client);
    await sendTouch(client, "touchMove", from.map(({ x, y }, index) => ({
      x: x + ((to[index].x - x) * step) / steps,
      y: y + ((to[index].y - y) * step) / steps,
    })));
  }
  await sendTouch(client, "touchEnd", []);
}

export async function pressKey(client, key, windowsVirtualKeyCode, modifiers = 0) {
  for (const type of ["rawKeyDown", "keyUp"]) {
    await client.send("Input.dispatchKeyEvent", { type, key, code: key, windowsVirtualKeyCode, modifiers });
  }
}

export async function exerciseTextInput(client, backendDOMNodeId, text) {
  await client.send("DOM.focus", { backendNodeId: backendDOMNodeId });
  await client.send("Input.dispatchKeyEvent", {
    type: "keyDown",
    key: "a",
    code: "KeyA",
    modifiers: 2,
    commands: ["selectAll"],
  });
  await client.send("Input.dispatchKeyEvent", {
    type: "keyUp",
    key: "a",
    code: "KeyA",
    modifiers: 2,
  });
  await client.send("Input.dispatchKeyEvent", { type: "keyDown", key: "Backspace", code: "Backspace", windowsVirtualKeyCode: 8 });
  await client.send("Input.dispatchKeyEvent", { type: "keyUp", key: "Backspace", code: "Backspace" });
  await client.send("Input.insertText", { text });
  await delay(200);
}
