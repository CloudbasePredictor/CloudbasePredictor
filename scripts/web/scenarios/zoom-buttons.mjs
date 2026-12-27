import { openWithFavorites, waitForMap } from "../lib/app.mjs";
import { check, checkEventually } from "../lib/checks.mjs";
import { USER_STATE_STORAGE_KEY, config } from "../lib/config.mjs";
import {
  SHIFT_KEY,
  clickPoint,
  evaluate,
  pressKey,
  resizeWindow,
  settleLayout,
  waitForExpression,
} from "../lib/page.mjs";
import { delay } from "../lib/util.mjs";

// + and − at the bottom right: a mouse click and the + and − keys while the map has the focus step one whole level
// around the middle of the map; each button turns off at its limit and then does nothing, without losing the focus.
// At every size they stand whole and apart from the other buttons, the card and the credits.
export async function exerciseZoomButtons(client, mapUrl) {
  const timeout = config.browser.interactionTimeoutMillis;
  const camera = () => evaluate(client, `(() => {
    const strings = JSON.parse(localStorage.getItem(${JSON.stringify(USER_STATE_STORAGE_KEY)}) ?? "{}").strings ?? {};
    const read = (key) => Number(strings[key]);
    return { latitude: read("map_camera_latitude"), longitude: read("map_camera_longitude"), zoom: read("map_camera_zoom") };
  })()`);
  const buttonState = () => evaluate(client, `[".cloudbase-map-zoom-in", ".cloudbase-map-zoom-out"].map((name) => {
    const button = document.querySelector(name);
    return { name: button?.getAttribute("aria-label"), off: button?.getAttribute("aria-disabled") === "true" };
  })`);
  const waitForZoom = (zoom, label) => checkEventually(label, camera, (value) => Math.abs(value.zoom - zoom) < 0.01);
  const clickButton = async (name) => {
    const center = await evaluate(client, `(() => {
      const bounds = document.querySelector(${JSON.stringify(name)}).getBoundingClientRect();
      return { x: bounds.x + bounds.width / 2, y: bounds.y + bounds.height / 2 };
    })()`);
    await clickPoint(client, center);
  };

  await openWithFavorites(client, mapUrl, { width: 390, height: 844 });
  await waitForMap(client, "map for its zoom buttons");
  await waitForExpression(client, `document.querySelector(".cloudbase-map-root .maplibregl-marker") !== null`, timeout, "pins");
  await checkLayout(client, "390 px");
  const start = await camera();
  check("the map opens a place at zoom 10", Math.abs(start.zoom - 10) < 0.01, JSON.stringify(start));
  const names = await buttonState();
  check(
    "+ and − are named and on",
    names[0].name === "Zoom in" && names[1].name === "Zoom out" && !names[0].off && !names[1].off,
    JSON.stringify(names),
  );

  await clickButton(".cloudbase-map-zoom-in");
  await waitForZoom(11, "a click on + zooms in one level");
  await clickButton(".cloudbase-map-zoom-out");
  await waitForZoom(10, "a click on − zooms out one level");
  const afterClicks = await camera();
  check(
    "the zoom buttons keep the middle of the map",
    Math.abs(afterClicks.latitude - start.latitude) < 1e-6 && Math.abs(afterClicks.longitude - start.longitude) < 1e-6,
    JSON.stringify({ start, afterClicks }),
  );
  // Two quick clicks add up to two whole levels.
  await clickButton(".cloudbase-map-zoom-in");
  await clickButton(".cloudbase-map-zoom-in");
  await waitForZoom(12, "two quick clicks on + zoom in two levels");

  await evaluate(client, `document.querySelector(".maplibregl-canvas").focus()`);
  await pressKey(client, "=", 187);
  await waitForZoom(13, "the + key zooms the focused map in");
  await pressKey(client, "-", 189);
  await waitForZoom(12, "the − key zooms the focused map out");

  // With the keys, two levels at a time, each once the one before has ended, until a press moves nothing more.
  const pressUntilStopped = async (key, keyCode) => {
    for (let step = 0; step < 14; step++) {
      const before = (await camera()).zoom;
      await pressKey(client, key, keyCode, SHIFT_KEY);
      const deadline = performance.now() + 1_500;
      while ((await camera()).zoom === before && performance.now() < deadline) await delay(100);
      if ((await camera()).zoom === before) return before;
    }
    return (await camera()).zoom;
  };
  // MapLibre's own limits: 22 at the closest; at the farthest, where the 512 px world is as high as the map,
  // below 0 on a map lower than that, but never below MapLibre's least zoom of -2.
  const farthest = () => evaluate(
    client,
    `Math.max(-2, Math.log2(document.querySelector(".cloudbase-map-canvas").clientHeight / 512))`,
  );
  const closestReached = await pressUntilStopped("=", 187);
  check("the keys stop at MapLibre's closest level, 22", Math.abs(closestReached - 22) < 0.01, String(closestReached));
  await checkEventually("+ turns off at the closest level", buttonState, ([zoomIn, zoomOut]) => zoomIn.off && !zoomOut.off);
  await evaluate(client, `document.querySelector(".cloudbase-map-zoom-in").focus()`);
  await pressKey(client, "Enter", 13);
  await clickButton(".cloudbase-map-zoom-in");
  await delay(800);
  const atClosest = {
    zoom: (await camera()).zoom,
    focus: await evaluate(client, `document.activeElement?.className ?? ""`),
  };
  check(
    "an off + does nothing and keeps the focus",
    Math.abs(atClosest.zoom - 22) < 0.01 && atClosest.focus.includes("cloudbase-map-zoom-in"),
    JSON.stringify(atClosest),
  );

  const checkFarthest = async (label) => {
    await evaluate(client, `document.querySelector(".maplibregl-canvas").focus()`);
    const reached = await pressUntilStopped("-", 189);
    const expected = await farthest();
    check(`${label}: the keys stop where MapLibre stops zooming out`, Math.abs(reached - expected) < 0.02,
      JSON.stringify({ reached, expected }));
    await checkEventually(`${label}: − turns off there and + stays on`, buttonState,
      ([zoomIn, zoomOut]) => !zoomIn.off && zoomOut.off);
    await clickButton(".cloudbase-map-zoom-out");
    await delay(800);
    check(`${label}: an off − does nothing`, Math.abs((await camera()).zoom - reached) < 0.01, JSON.stringify(await camera()));
    return reached;
  };
  const atFarthest = await checkFarthest("390x844");
  await clickButton(".cloudbase-map-zoom-in");
  await waitForZoom(Math.floor(atFarthest + 0.01) + 1, "+ zooms in again from the farthest level");
  // A map taller than the world at zoom 2 stops zooming out above 2.
  await resizeWindow(client, { width: 1000, height: 2300, mobile: false });
  await waitForMap(client, "map at 1000x2300");
  const tallFarthest = await checkFarthest("1000x2300");

  const sizes = [];
  for (const size of [{ width: 320, height: 568 }, { width: 1440, height: 900 }, { width: 640, height: 320 }, { width: 740, height: 360 }]) {
    await resizeWindow(client, { ...size, mobile: size.width < 1000 });
    await waitForMap(client, `map at ${size.width}x${size.height}`);
    sizes.push(await checkLayout(client, `${size.width}x${size.height}`));
  }
  const withCard = [];
  for (const size of [{ width: 375, height: 500 }, { width: 375, height: 548 }]) {
    withCard.push(await checkCardOnTurnedMap(client, size));
  }
  return { start, afterClicks, atClosest, atFarthest, tallFarthest, sizes, withCard };
}

/**
 * On a short upright phone with the map turned, so that north shows above the layers, + and − give way to the
 * card of a tapped point: the card shows whole, with its "Show forecast" button inside it.
 */
async function checkCardOnTurnedMap(client, size) {
  const label = `${size.width}x${size.height} turned map with a card`;
  await resizeWindow(client, { ...size, mobile: true });
  await waitForMap(client, `map at ${size.width}x${size.height}`);
  await evaluate(client, `document.querySelector(".maplibregl-canvas").focus()`);
  await pressKey(client, "ArrowLeft", 37, SHIFT_KEY);
  await waitForExpression(
    client,
    `getComputedStyle(document.querySelector(".cloudbase-map-north-reset")).display !== "none"`,
    config.browser.interactionTimeoutMillis,
    `${label}: north`,
  );
  const point = { x: size.width / 2 - 40, y: size.height / 2 };
  for (const type of ["mousePressed", "mouseReleased"]) {
    await client.send("Input.dispatchMouseEvent", { type, ...point, button: "left", clickCount: 1 });
  }
  await waitForExpression(
    client,
    `document.querySelector(".cloudbase-map-selection-card")?.style.display === "flex"`,
    config.browser.interactionTimeoutMillis,
    `${label}: card`,
  );
  const layout = await checkLayout(client, label);
  const card = await evaluate(client, `(() => {
    const card = document.querySelector(".cloudbase-map-selection-card");
    const box = (element) => {
      const { left, top, right, bottom } = element.getBoundingClientRect();
      return { left, top, right, bottom };
    };
    return {
      card: box(card),
      confirm: box(document.querySelector(".cloudbase-map-confirm")),
      scrollHeight: card.scrollHeight,
      clientHeight: card.clientHeight,
    };
  })()`);
  check(
    `${label}: the card shows whole, "Show forecast" inside it`,
    card.scrollHeight <= card.clientHeight + 1 && card.confirm.top >= card.card.top - 0.5 &&
      card.confirm.bottom <= card.card.bottom + 0.5 && card.confirm.bottom > card.confirm.top,
    JSON.stringify(card),
  );
  // Back to north and no card for what comes next.
  await evaluate(client, `document.querySelector(".cloudbase-map-north-reset").click()`);
  await evaluate(client, `document.querySelector(".cloudbase-map-selection-close")?.click()`);
  return { ...layout, card };
}

/**
 * + and − stand whole on the map, apart from each other and from the other map buttons, the chips, the card and
 * the credits: in the column of the location button, or beside it on a short map, − level with it.
 */
async function checkLayout(client, label) {
  await settleLayout(client);
  const layout = await evaluate(client, `(() => {
    const visible = (element) => element !== null && element.getClientRects().length > 0 &&
      getComputedStyle(element).visibility !== "hidden";
    const box = (element) => {
      const { left, top, right, bottom } = element.getBoundingClientRect();
      return { left, top, right, bottom };
    };
    const root = box(document.querySelector(".cloudbase-map-root"));
    const zoom = [".cloudbase-map-zoom-in", ".cloudbase-map-zoom-out"].map((name) => document.querySelector(name));
    const others = [
      ".cloudbase-map-add-point", ".cloudbase-map-north-reset", ".cloudbase-map-layer-menu-button",
      ".cloudbase-map-geolocate", ".cloudbase-map-settings", ".cloudbase-map-close", ".cloudbase-map-chip",
      ".cloudbase-map-selection-card", ".cloudbase-map-attribution", ".cloudbase-map-launch-attribution",
    ].flatMap((name) => [...document.querySelectorAll(".cloudbase-map-root " + name)])
      .filter(visible)
      .map((element) => ({ name: element.className, ...box(element) }));
    const hits = zoom.filter(visible).map((button) => {
      const { left, top, right, bottom } = box(button);
      const hit = document.elementFromPoint((left + right) / 2, (top + bottom) / 2);
      return hit !== null && button.contains(hit);
    });
    return {
      root,
      zoom: zoom.filter(visible).map(box),
      others,
      hits,
      location: box(document.querySelector(".cloudbase-map-geolocate")),
      hasCard: visible(document.querySelector(".cloudbase-map-selection-card")),
    };
  })()`);
  const overlaps = (a, b) => a.left < b.right && b.left < a.right && a.top < b.bottom && b.top < a.bottom;
  const [zoomIn, zoomOut] = layout.zoom;
  const isShown = layout.zoom.length === 2;
  const clashes = isShown
    ? layout.zoom.flatMap((button) => layout.others.filter((other) => overlaps(button, other)).map(({ name }) => name))
    : [];
  const inside = layout.zoom.every(({ left, top, right, bottom }) =>
    left >= layout.root.left && right <= layout.root.right && top >= layout.root.top && bottom <= layout.root.bottom);
  const inColumn = isShown && Math.abs(zoomIn.left - layout.location.left) < 1 && zoomOut.bottom <= layout.location.top;
  const beside = isShown && Math.abs(zoomOut.bottom - layout.location.bottom) < 1 && zoomOut.right <= layout.location.left;
  check(
    `${label}: + and − stand whole and free beside the other map controls`,
    // A narrow short map leaves them out only for the card.
    (isShown || layout.hasCard) && inside && clashes.length === 0 && layout.hits.every(Boolean) &&
      (!isShown || (zoomIn.bottom <= zoomOut.top && (inColumn || beside))),
    JSON.stringify({ zoom: layout.zoom, location: layout.location, clashes, hits: layout.hits }),
  );
  return { label, zoom: layout.zoom, inColumn, beside };
}
