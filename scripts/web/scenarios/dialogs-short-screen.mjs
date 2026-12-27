import { waitForForecastReady } from "../lib/app.mjs";
import { check, checkEventually } from "../lib/checks.mjs";
import { FAVORITES_STORAGE_KEY, MOCK_LOCATION, config } from "../lib/config.mjs";
import {
  accessibilitySnapshot,
  clickControlWithMouse,
  clickPoint,
  evaluate,
  findAccessibleControl,
  findBounds,
  nodeBounds,
  waitForAccessibility,
  waitForAccessibleControl,
  waitForExpression,
} from "../lib/page.mjs";
import { delay } from "../lib/util.mjs";

// A phone in landscape is too short for a whole dialog. The content must give way, not the buttons:
// they have to keep their size inside the screen and take a real click.
export async function exerciseDialogsOnShortScreen(client, appUrl) {
  const timeout = config.browser.interactionTimeoutMillis;
  const size = { width: 740, height: 360 };
  const places = [
    { ...MOCK_LOCATION, id: "place:47.6631:11.5217", isFavorite: true },
    ...Array.from({ length: 11 }, (_, index) => ({
      id: `place:47.${7000 + index}:11.6000`,
      name: `Launch ${index + 1}`,
      latitude: 47.7 + index / 10_000,
      longitude: 11.6,
      isFavorite: true,
    })),
  ];
  await evaluate(client, `(() => {
    localStorage.clear();
    localStorage.setItem(
      ${JSON.stringify(FAVORITES_STORAGE_KEY)},
      ${JSON.stringify(JSON.stringify({ schemaVersion: 1, places }))}
    );
  })()`);
  await client.send("Emulation.setDeviceMetricsOverride", { ...size, deviceScaleFactor: 1, mobile: true });
  await client.send("Page.navigate", { url: "about:blank" });
  await waitForExpression(client, `location.href === "about:blank"`, timeout, "leave app");
  const route = new URLSearchParams({
    lat: MOCK_LOCATION.latitude,
    lon: MOCK_LOCATION.longitude,
    name: MOCK_LOCATION.name,
    model: "icon_seamless",
    view: "thermic",
    day: 0,
    hour: 12,
  });
  await client.send("Page.navigate", { url: `${appUrl}#/forecast?${route}` });
  await waitForForecastReady(client, config.browser.forecastReadyTimeoutMillis, "forecast on a short screen");

  const label = `${size.width}x${size.height}`;
  const results = [];
  for (const { opener, dialog, buttons } of [
    { opener: "Edit favorite", dialog: "favorite editor", buttons: ["Cancel", "Delete", "Save"] },
    { opener: "Forecast model: ICON Seamless", dialog: "model list", buttons: ["Close"] },
    { opener: "Favorites", dialog: "favorites list", buttons: ["Close"] },
  ]) {
    const isOpen = (nodes) => findAccessibleControl(nodes, buttons[0]) !== undefined;
    await clickControlWithMouse(client, opener, timeout);
    await waitForAccessibility(client, isOpen, timeout, `${label} ${dialog}`);
    await delay(500);
    const nodes = await accessibilitySnapshot(client);
    const bounds = [];
    for (const name of buttons) {
      bounds.push({ name, ...await nodeBounds(client, findAccessibleControl(nodes, name).backendDOMNodeId) });
    }
    const reachable = bounds.every(({ x, y, width, height }) =>
      width >= 40 && height >= 36 && x >= 0 && y >= 0 && x + width <= size.width && y + height <= size.height);
    check(`${label} ${dialog} keeps its buttons on screen`, reachable, JSON.stringify(bounds));
    results.push({ dialog, bounds });
    if (reachable) {
      await clickControlWithMouse(client, buttons[0], timeout);
    } else {
      // The scrim beside the card.
      await clickPoint(client, { x: 20, y: size.height / 2 });
    }
    await waitForAccessibility(client, (snapshot) => !isOpen(snapshot), timeout, `${label} ${dialog} closes`);
  }

  // The first favorite must show at once, and the last must scroll into reach. Without a place on screen the
  // list of places stands by name.
  await clickControlWithMouse(client, "Favorites", timeout);
  const byName = places.map(({ name }) => name).sort((a, b) => (a.toLowerCase() < b.toLowerCase() ? -1 : 1));
  const first = await waitForAccessibleControl(client, byName[0], timeout, `${label} favorites`);
  await delay(500);
  const firstBounds = await nodeBounds(client, first.backendDOMNodeId);
  const isReachable = ({ y, height }) => height >= 36 && y >= 0 && y + height <= size.height;
  check(`${label} favorites list shows the first favorite`, isReachable(firstBounds), JSON.stringify(firstBounds));
  await client.send("Input.dispatchMouseEvent", {
    type: "mouseWheel",
    x: firstBounds.x + firstBounds.width / 2,
    y: firstBounds.y,
    deltaX: 0,
    deltaY: 5_000,
  });
  // The list scrolls and lays out the row in its own time, later on a busy machine.
  let lastBounds = null;
  await checkEventually(
    `${label} favorites list scrolls its rows into reach`,
    async () => (lastBounds = await findBounds(
      client,
      (snapshot) => findAccessibleControl(snapshot, byName.at(-1)),
      { absentMillis: 0 },
    )),
    (bounds) => bounds !== null && isReachable(bounds),
  );
  results.push({ dialog: "favorites row", bounds: [firstBounds, lastBounds] });
  return results;
}
