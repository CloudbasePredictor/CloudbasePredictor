import { forecastUrl, isPlacesHeading, isPlacesListOpen, openWithFavorites } from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import { MOCK_LOCATION, config } from "../lib/config.mjs";
import {
  clickControlWithMouse,
  clickPoint,
  dragMouse,
  evaluate,
  findAccessibleControl,
  nodeBounds,
  waitForAccessibility,
  waitForExpression,
} from "../lib/page.mjs";
import { delay } from "../lib/util.mjs";
import { exerciseFavoritesOnMap } from "./favorites-on-map.mjs";
import { exerciseMapChipsFit } from "./map-chips.mjs";
import { exerciseMapSearch } from "./map-search.mjs";
import { exerciseNearMe } from "./near-me.mjs";
import { exerciseSortByDistanceFromDevice } from "./sort-by-distance.mjs";
import { exerciseZoomButtons } from "./zoom-buttons.mjs";

export async function exerciseFullMap(client, origin, appUrl, apiMocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  await client.send("Page.addScriptToEvaluateOnNewDocument", {
    source: `(() => {
      globalThis.__cloudbaseLocationRequests = 0;
      for (const name of ["watchPosition", "getCurrentPosition"]) {
        const original = Geolocation.prototype[name];
        Geolocation.prototype[name] = function (...args) {
          globalThis.__cloudbaseLocationRequests++;
          return original.apply(this, args);
        };
      }
    })();`,
  });
  const mapUrl = `${appUrl}#/map?${new URLSearchParams({ lat: MOCK_LOCATION.latitude, lon: MOCK_LOCATION.longitude, name: MOCK_LOCATION.name })}`;
  const openMap = async () => {
    await openWithFavorites(client, mapUrl, { width: 320, height: 568 });
    await waitForExpression(
      client,
      `document.querySelector(".cloudbase-map-root .maplibregl-marker") !== null`,
      config.browser.mapMountTimeoutMillis,
      "pins on the map tab",
    );
  };
  const elementCenter = (selector) => evaluate(client, `(() => {
    const element = document.querySelector(${JSON.stringify(selector)});
    if (element === null) return null;
    const bounds = element.getBoundingClientRect();
    const center = { x: bounds.x + bounds.width / 2, y: bounds.y + bounds.height / 2 };
    // Only what a tap at this point would really hit counts.
    const hit = document.elementFromPoint(center.x, center.y);
    return { ...center, isHit: hit !== null && element.contains(hit) };
  })()`);
  const statusExpression = `(document.querySelector(".cloudbase-map-root .cloudbase-map-status")?.innerText ?? "")`;

  apiMocks.mapProvider = "style-down";
  await openMap();
  await waitForExpression(client, `${statusExpression}.includes("reported an error")`, timeout, "map error");
  const retry = await elementCenter(".cloudbase-map-retry");
  check("a map that failed to load offers Retry", retry?.isHit === true, JSON.stringify(retry));
  // A short notice must not take the error and its Retry away.
  await evaluate(client, `(() => {
    document.querySelector(".cloudbase-map-add-point").click();
    document.querySelector("[data-testid=manual-favorite-name]").value = "Added while broken";
    document.querySelector("[data-testid=manual-favorite-coordinates]").value = "47.7, 11.6";
    document.querySelector(".cloudbase-map-manual-save").click();
  })()`);
  await waitForExpression(client, `${statusExpression}.includes("Added while broken")`, timeout, "added notice");
  await clickControlWithMouse(client, "OK", timeout);
  // The second favorite opens the list of favorites, as at a start on the map, after the storage notice.
  const added = await waitForAccessibility(
    client,
    (nodes) => isPlacesListOpen(nodes) && findAccessibleControl(nodes, "Added while broken") !== undefined,
    timeout,
    "favorites after adding",
  );
  // Above the sheet, which stands at the bottom of the window.
  const addedSheetTop = (await nodeBounds(client, added.find(isPlacesHeading).backendDOMNodeId)).y;
  await clickPoint(client, { x: 8, y: Math.max(20, addedSheetTop / 2) });
  await waitForAccessibility(client, (nodes) => !isPlacesListOpen(nodes), timeout, "favorites close after adding");
  await delay(500);
  const messageWithNotice = await evaluate(client, statusExpression);
  const retryWithNotice = await elementCenter(".cloudbase-map-retry");
  check(
    "a notice leaves the map error and Retry in place",
    messageWithNotice.includes("reported an error") && retryWithNotice?.isHit === true,
    JSON.stringify({ messageWithNotice, retryWithNotice }),
  );
  apiMocks.mapProvider = "ok";
  if (retry !== null) {
    await evaluate(client, `document.querySelector(".cloudbase-map-retry")?.click()`);
    await waitForExpression(client, `!${statusExpression}.includes("map")`, timeout, "map after Retry").catch(() => {});
  }
  const afterRetry = await evaluate(client, `({
    message: ${statusExpression},
    maps: document.querySelectorAll(".cloudbase-map-canvas canvas").length,
    labels: [...document.querySelectorAll(".cloudbase-favorite-marker .cloudbase-map-point-label")]
      .filter((label) => label.getBoundingClientRect().width > 0)
      .map((label) => label.textContent)
  })`);
  check("Retry loads the map", !afterRetry.message.includes("map") && afterRetry.maps === 1, JSON.stringify(afterRetry));
  check("map tab names the favorite pins", afterRetry.labels.includes(MOCK_LOCATION.name), afterRetry.labels.join(", "));

  const credits = await evaluate(client, `[".cloudbase-map-launch-attribution", ".cloudbase-map-attribution"].map((name) => {
    const { x, y, width, height } = document.querySelector(".cloudbase-map-root " + name).getBoundingClientRect();
    return { x, y, width, height };
  })`);
  check(
    "launch-site and map credits stand clear of each other at 320 px",
    credits.every(({ x, width }) => width > 0 && x >= 0 && x + width <= 320) &&
      (credits[0].y + credits[0].height <= credits[1].y || credits[1].y + credits[1].height <= credits[0].y ||
        credits[0].x + credits[0].width <= credits[1].x),
    JSON.stringify(credits),
  );

  const locationState = `({
    requests: globalThis.__cloudbaseLocationRequests,
    dots: document.querySelectorAll(".cloudbase-device-location").length
  })`;
  const beforePermission = await evaluate(client, locationState);
  check(
    "map does not ask for the location by itself",
    beforePermission.requests === 0 && beforePermission.dots === 0,
    JSON.stringify(beforePermission),
  );
  const close = await elementCenter(".cloudbase-map-selection-close");
  check("selection card has a close button", close?.isHit === true, JSON.stringify(close));
  if (close !== null) await clickPoint(client, close);
  await delay(300);
  const isCardShown = `document.querySelector(".cloudbase-map-selection-card")?.style.display === "flex"`;
  check("close button hides the selection card", !await evaluate(client, isCardShown));

  const nearMe = await exerciseNearMe(client, origin, openMap, elementCenter, apiMocks);
  const position = { latitude: MOCK_LOCATION.latitude + 0.002, longitude: MOCK_LOCATION.longitude, accuracy: 10 };
  await client.send("Browser.grantPermissions", { origin, permissions: ["geolocation"] });
  await client.send("Emulation.setGeolocationOverride", position);
  await openMap();
  await waitForExpression(
    client,
    `document.querySelector(".cloudbase-device-location") !== null`,
    timeout,
    "own position on the map",
  );
  const before = await elementCenter(".cloudbase-device-location");
  await client.send("Emulation.setGeolocationOverride", { ...position, latitude: position.latitude + 0.002 });
  await waitForExpression(
    client,
    `(() => {
      const bounds = document.querySelector(".cloudbase-device-location")?.getBoundingClientRect();
      return bounds !== undefined && bounds.y + bounds.height / 2 < ${before.y - 3};
    })()`,
    timeout,
    "own position moving north",
  );
  check("map follows the allowed position with a dot", true);
  await client.send("Emulation.clearGeolocationOverride");
  await client.send("Browser.resetPermissions");

  apiMocks.mapProvider = "tiles-down";
  await openMap();
  await waitForExpression(client, `document.querySelector(".cloudbase-map-retry") !== null`, timeout, "tile errors");
  await evaluate(client, `document.querySelector(".cloudbase-map-retry").dataset.first = "yes"`);
  // Beside the message and the selection card.
  const dragMap = () => dragMouse(client, { x: 40, y: 150 }, { x: 40, y: 290 });
  const failedBefore = apiMocks.failedTiles;
  await dragMap();
  await dragMap();
  await delay(500);
  const isSameRetry = await evaluate(client, `document.querySelector(".cloudbase-map-retry")?.dataset.first === "yes"`);
  check(
    "further tile errors keep the same Retry button",
    isSameRetry && apiMocks.failedTiles > failedBefore,
    `${apiMocks.failedTiles - failedBefore} more failed tiles`,
  );
  apiMocks.mapProvider = "ok";
  await dragMap();
  await dragMap();
  await waitForExpression(client, `${statusExpression} === ""`, timeout, "map recovery").catch(() => {});
  const messageAfterRecovery = await evaluate(client, statusExpression);
  check("the map error goes away once tiles load again", messageAfterRecovery === "", messageAfterRecovery);

  const tappedFavorites = await exerciseFavoritesOnMap(client, appUrl, apiMocks);
  await exerciseSortByDistanceFromDevice(client, origin, mapUrl, forecastUrl(appUrl, MOCK_LOCATION, "thermic"));
  await exerciseMapChipsFit(client, mapUrl);
  const zoom = await exerciseZoomButtons(client, mapUrl);
  await exerciseMapSearch(client, mapUrl, apiMocks);
  return { zoom, tappedFavorites, retry, messageWithNotice, afterRetry, credits, beforePermission, close, nearMe, isSameRetry };
}
