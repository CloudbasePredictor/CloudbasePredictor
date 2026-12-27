import { check } from "./checks.mjs";
import {
  DAY_CHIP,
  FAVORITES_STORAGE_KEY,
  FORECAST_CAPTION,
  MOCK_FAVORITE,
  MOCK_LOCATION,
  STATE_SUFFIXES,
  STORAGE_NOTICE,
  config,
} from "./config.mjs";
import {
  INTERACTIVE_ROLES,
  accessibilitySnapshot,
  clickPoint,
  dragMouse,
  elementBounds,
  evaluate,
  findAccessibleControl,
  findAccessibleNode,
  findBounds,
  requiredBounds,
  waitForAccessibility,
  waitForBrowserPaint,
  waitForExpression,
} from "./page.mjs";

export function forecastUrl(appUrl, location, view) {
  const route = new URLSearchParams({
    lat: location.latitude,
    lon: location.longitude,
    model: "icon_seamless",
    view,
    day: 0,
    hour: 12,
  });
  return `${appUrl}#/forecast?${route}`;
}

/** Opens [url] in a fresh page with the mock location as the only favorite. */
export async function openWithFavorites(client, url, size, places = [MOCK_FAVORITE]) {
  await evaluate(client, `(() => {
    localStorage.clear();
    localStorage.setItem(
      ${JSON.stringify(FAVORITES_STORAGE_KEY)},
      ${JSON.stringify(JSON.stringify({ schemaVersion: 1, places }))}
    );
  })()`);
  await client.send("Emulation.setDeviceMetricsOverride", { ...size, deviceScaleFactor: 1, mobile: true });
  await client.send("Page.navigate", { url: "about:blank" });
  await waitForExpression(
    client,
    `location.href === "about:blank"`,
    config.browser.interactionTimeoutMillis,
    "leave app",
  );
  await client.send("Page.navigate", { url });
}

export async function waitForForecastReady(client, timeoutMillis, label) {
  return waitForAccessibility(
    client,
    isForecastReadyAccessibility,
    timeoutMillis,
    `${label} loaded UI`,
  );
}

export function isForecastReadyAccessibility(nodes) {
  const hasModeControls = config.browser.forecastModes.every(
    (mode) => findAccessibleControl(nodes, mode.controlName) !== undefined,
  );
  // Help stands in the header, or in the model list where a single row needs its room.
  const hasModel = findAccessibleControl(nodes, "Forecast model:") !== undefined;
  const hasFavorite = ["Save favorite", "Edit favorite"].some(
    (name) => findAccessibleControl(nodes, name) !== undefined,
  );
  const hasCaption = nodes.some((node) => FORECAST_CAPTION.test(node.name.trim()));
  // A fresh forecast shows no age, so the caption is there before the data; a chart says when it has them.
  // Day chips would do too, but some arrangements show the chosen day only.
  const hasChart = config.browser.forecastModes.some(({ rendererName }) => findChart(nodes, rendererName) !== undefined);
  return hasModeControls && hasModel && hasFavorite && hasCaption && hasChart;
}

export function isCompleteForecastHash(hash, location) {
  const marker = hash.indexOf("?");
  if (marker < 0) return false;
  // Forecasts now encode to "#/forecast?…"; legacy share links used the bare "#/?…" form.
  const prefix = hash.slice(0, marker);
  if (prefix !== "#/forecast" && prefix !== "#/") return false;
  const parameters = new URLSearchParams(hash.substring(marker + 1));
  const latitude = Number(parameters.get("lat"));
  const longitude = Number(parameters.get("lon"));
  return Math.abs(latitude - location.latitude) < 0.000001 &&
    Math.abs(longitude - location.longitude) < 0.000001 &&
    parameters.get("name") === location.name &&
    ["model", "view", "hour"].every((name) => parameters.has(name)) &&
    (parameters.has("day") || parameters.has("date"));
}

// A chart is named by the weather of the shown day; the end of that text tells the four apart.
export function findChart(nodes, rendererName) {
  return nodes.find((node) => node.name.trim().endsWith(rendererName));
}

export async function chartBounds(client, rendererName) {
  const bounds = await findBounds(client, (nodes) => findChart(nodes, rendererName));
  if (bounds === null) throw new Error(`No ${rendererName} chart`);
  return bounds;
}

/** Opens the forecast on [view] in a fresh page and returns the bounds of its chart. */
export async function openChart(client, appUrl, view, size, model = "icon_seamless") {
  const { rendererName } = config.browser.forecastModes.find(({ routeValue }) => routeValue === view);
  await openWithFavorites(client, forecastUrl(appUrl, MOCK_LOCATION, view).replace("icon_seamless", model), size);
  await waitForAccessibility(
    client,
    (snapshot) => isForecastReadyAccessibility(snapshot) && findChart(snapshot, rendererName) !== undefined,
    config.browser.forecastReadyTimeoutMillis,
    `${view} chart for touch`,
  );
  await waitForBrowserPaint(client);
  return chartBounds(client, rendererName);
}

/** Drags the handle right below the chart with the bounds [chart]. */
export async function openMapPanel(client, chart) {
  const handle = { x: chart.x + chart.width / 2, y: chart.y + chart.height + 12 };
  await dragMouse(client, handle, { x: handle.x, y: handle.y - 300 });
  await waitForExpression(
    client,
    `document.querySelector(".cloudbase-forecast-map canvas") !== null`,
    config.browser.mapMountTimeoutMillis,
    "map panel under the chart",
  );
}

export function dateAfter(date, days) {
  return new Date(Date.parse(date) + days * 86_400_000).toISOString().slice(0, 10);
}

/** [date] as the app writes it, such as "23 Dec". */
export function dayLabel(date) {
  return new Date(`${date}T00:00Z`)
    .toLocaleDateString("en-GB", { day: "numeric", month: "short", timeZone: "UTC" }).replace("Sept", "Sep");
}

/**
 * The date of the first day on the page. A page from before midnight still starts on the day before
 * [today]; for any other day the result is undefined.
 */
export function firstShownDay(nodes, today) {
  const first = nodes.find(({ role, name }) => role === "button" && DAY_CHIP.test(name))?.name;
  return [today, dateAfter(today, -1)].find((date) => first?.endsWith(dayLabel(date)) && first.startsWith("Today"));
}

/** The heading of the list of places, on the forecast screen and as the favorites over the map. */
export function isPlacesHeading(node) {
  return node.role === "heading" && node.name.trim() === "Places";
}

export function isPlacesListOpen(nodes) {
  return nodes.some(isPlacesHeading);
}

export function hasStorageNotice(nodes) {
  return findAccessibleNode(nodes, STORAGE_NOTICE) !== undefined;
}

export function asksToDelete(nodes, name) {
  return findAccessibleNode(nodes, `Delete ${name} from favorites?`) !== undefined;
}

// The dialog below the question can have buttons with the same names; those of the question come last.
function questionButton(nodes, name) {
  return nodes.findLast((node) => node.role === "button" && node.name.trim() === name);
}

export async function answerDeletion(client, place, answer, timeout) {
  await waitForAccessibility(client, (snapshot) => asksToDelete(snapshot, place), timeout, `question about ${place}`);
  await waitForBrowserPaint(client);
  const bounds = await requiredBounds(client, answer, questionButton);
  await clickPoint(client, { x: bounds.x + bounds.width / 2, y: bounds.y + bounds.height / 2 });
  await waitForAccessibility(client, (snapshot) => !asksToDelete(snapshot, place), timeout, `${answer} for ${place}`);
}

export function hasMap(client) {
  return evaluate(client, `document.querySelector(".cloudbase-map-root") !== null`);
}

export function waitForMap(client, label) {
  return waitForExpression(
    client,
    `document.querySelector(".cloudbase-map-canvas canvas") !== null`,
    config.browser.mapMountTimeoutMillis,
    label,
  );
}

export function mapBounds(client) {
  return evaluate(client, `(() => {
    const { x, y, width, height } = document.querySelector(".cloudbase-map-root").getBoundingClientRect();
    return { x, y, width, height };
  })()`);
}

/** Drags from beside the middle, where the pins are. */
export async function dragMap(client, map, distance, down = distance) {
  const { x, y, width, height } = await elementBounds(client, map);
  const from = { x: x + width / 2, y: y + height * 0.65 };
  await dragMouse(client, from, { x: from.x + distance, y: from.y + down });
}

/** What the rail highlights, by the state in the names of its items, and which pane has a close button. */
export async function railPage(client) {
  const nodes = await accessibilitySnapshot(client);
  const isSelected = (name) => findAccessibleControl(nodes, `${name} selected`)?.name.trim() === `${name} selected`;
  const closesMap = await evaluate(
    client,
    `(() => { const close = document.querySelector(".cloudbase-map-close");
      return close !== null && getComputedStyle(close).display !== "none"; })()`,
  );
  return {
    forecast: isSelected("Forecast"),
    map: isSelected("Map"),
    closesForecast: findAccessibleControl(nodes, "Close forecast") !== undefined,
    closesMap,
  };
}

// The map has a Favorites chip of its own, so of the controls of a name the rail item is the one nearest the
// start of the window.
export async function railItemBounds(client, nodes, name) {
  const named = nodes.filter((node) => INTERACTIVE_ROLES.has(node.role) &&
    [name, ...STATE_SUFFIXES.map((state) => `${name} ${state}`)].includes(node.name.trim()));
  const bounds = [];
  for (const node of named) {
    const found = await findBounds(client, (snapshot) => snapshot.find((candidate) => candidate === node) ??
      snapshot.find((candidate) => candidate.role === node.role && candidate.name === node.name), { box: "border", nodes });
    if (found !== null) bounds.push(found);
  }
  return bounds.sort((first, second) => first.x - second.x)[0] ?? null;
}

/** Every layer of a narrow map can be chosen from the menu, and none of its controls covers another one. */
export async function exerciseMapLayers(client) {
  const state = await evaluate(client, `(async () => {
    const root = document.querySelector(".cloudbase-map-root").getBoundingClientRect();
    const controls = [...document.querySelectorAll(
      ".cloudbase-map-root :is(button, select), .cloudbase-map-credits"
    )].map((element) => {
      const box = element.getBoundingClientRect();
      // A chip scrolled past the end of its row is clipped by the row; only what shows counts.
      const row = element.closest(".cloudbase-map-chips")?.getBoundingClientRect();
      const left = row ? Math.max(box.left, row.left) : box.left;
      const right = row ? Math.min(box.right, row.right) : box.right;
      return { name: element.className, element, left, top: box.top, right, bottom: box.bottom };
    }).filter(({ left, right }) => right > left);
    const outside = controls.filter(({ left, top, right, bottom }) =>
      left < root.left || right > root.right || top < root.top || bottom > root.bottom);
    const covered = controls.flatMap((a, index) => controls.slice(index + 1)
      .filter((b) => !a.element.contains(b.element) && !b.element.contains(a.element) &&
        a.left < b.right && a.right > b.left && a.top < b.bottom && a.bottom > b.top)
      .map((b) => a.name + " / " + b.name));
    const menuButton = document.querySelector(".cloudbase-map-layer-menu-button");
    const options = [...document.querySelectorAll(".cloudbase-map-layer-option")];
    const names = options.map((option) => option.textContent).reverse();
    const layers = [];
    const menuOutside = [];
    for (let index = options.length - 1; index >= 0; index--) {
      const chosen = options[index].textContent;
      menuButton.click();
      const menu = document.querySelector(".cloudbase-map-layer-menu").getBoundingClientRect();
      if (menu.left < root.left || menu.right > root.right || menu.top < root.top || menu.bottom > root.bottom) {
        menuOutside.push(JSON.stringify(menu));
      }
      options[index].click();
      // The map switches its layer in its own time, later on a busy machine: up to 3 seconds.
      const active = () => document.querySelector(".cloudbase-map-layer-option.active")?.textContent;
      for (let waited = 0; waited < 3000 && active() !== chosen; waited += 50) {
        await new Promise((done) => setTimeout(done, 50));
      }
      layers.push(active());
    }
    const isMenuClosed = getComputedStyle(document.querySelector(".cloudbase-map-layer-menu")).display === "none";
    return {
      isMenuClosed, menuOutside, width: root.width, outside: outside.map(({ name }) => name), covered, layers, names,
    };
  })()`);
  check(
    `a map ${state.width} px wide (${state.names.at(-1)}) keeps its controls apart and offers every layer`,
    state.outside.length === 0 && state.covered.length === 0 && state.menuOutside.length === 0 && state.isMenuClosed &&
      state.layers.length === 4 && state.layers.join() === state.names.join(),
    JSON.stringify(state),
  );
  return state;
}
