import { existsSync, readFileSync } from "node:fs";
import { join } from "node:path";
import { openSharedForecast, turnLaunchSitesOff } from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import { config, distDirectory } from "../lib/config.mjs";
import {
  accessibleControlHasExpectedState,
  clickAccessibleControl,
  evaluate,
  waitForAccessibility,
  waitForExpression,
} from "../lib/page.mjs";
import { transfers } from "../lib/run-state.mjs";
import { waitForTransferQuiet } from "../lib/static-server.mjs";

export async function exerciseLaunchSites(client, appUrl) {
  // The build-time snapshot must be published in the same distribution and be structurally valid.
  const launchManifestFile = join(distDirectory, "data", "launch-sites", "manifest.json");
  const launchSnapshotPresent = existsSync(launchManifestFile);
  check("launch-site snapshot is published in the distribution", launchSnapshotPresent);
  if (launchSnapshotPresent) {
    const launchManifest = JSON.parse(readFileSync(launchManifestFile, "utf8"));
    check(
      "launch-site manifest declares a positive site count",
      Number(launchManifest.siteCount) > 0,
      String(launchManifest.siteCount),
    );
    check(
      "launch-site manifest declares ParaglidingEarth attribution and license",
      launchManifest.source?.name === "ParaglidingEarth" &&
        String(launchManifest.source?.license ?? "").length > 0,
      `${launchManifest.source?.name} / ${launchManifest.source?.license}`,
    );
  }

  const transfersBefore = transfers.length;
  await openSharedForecast(client, appUrl);
  await waitForTransferQuiet();
  const initialTransfers = transfers.slice(transfersBefore);
  // Launch sites are on by default, but their data loads only with the map: nothing under
  // data/launch-sites is requested while the forecast route starts up.
  check(
    "launch-site data is not requested during forecast startup",
    initialTransfers.every((transfer) => !transfer.path.startsWith("data/launch-sites")),
    initialTransfers.filter((transfer) => transfer.path.startsWith("data/launch-sites")).map((transfer) => transfer.path).join(", "),
  );

  // Turn "Show paragliding launch sites" off and on again; open the map (route is centered on the
  // deterministic location) and confirm the tiles for the viewport are loaded.
  await turnLaunchSitesOff(client);
  const launchSites = config.browser.persistenceSelections.find((selection) => selection.id === "launch-sites");
  await clickAccessibleControl(client, launchSites.controlName, config.browser.interactionTimeoutMillis);
  await waitForAccessibility(
    client,
    (nodes) => accessibleControlHasExpectedState(nodes, launchSites),
    config.browser.interactionTimeoutMillis,
    "launch sites turned on again",
  );
  const launchTransfersStart = transfers.length;
  await clickAccessibleControl(client, "Back", config.browser.interactionTimeoutMillis);
  await waitForExpression(
    client,
    `document.querySelector(".cloudbase-map-canvas canvas") !== null`,
    config.browser.mapMountTimeoutMillis,
    "map re-mount with launch sites enabled",
  );
  // The map must be VISIBLY composited, not merely mounted: MapLibre's lazy-loaded CSS once
  // overrode the host's position and collapsed it to zero height, so the fully drawn canvas was
  // clipped to a grey rectangle on every platform while all DOM-presence checks stayed green.
  const mapCanvasGeometry = await evaluate(client, `(() => {
    const host = document.querySelector(".cloudbase-map-canvas");
    const canvas = document.querySelector(".cloudbase-map-canvas canvas");
    const rect = canvas ? canvas.getBoundingClientRect() : null;
    return {
      hostHeight: host ? host.clientHeight : 0,
      hostPosition: host ? getComputedStyle(host).position : "",
      canvasWidth: rect ? Math.round(rect.width) : 0,
      canvasHeight: rect ? Math.round(rect.height) : 0
    };
  })()`);
  check(
    "map canvas is visibly composited",
    mapCanvasGeometry.hostPosition === "absolute" &&
      mapCanvasGeometry.hostHeight >= 200 &&
      mapCanvasGeometry.canvasWidth >= 200 &&
      mapCanvasGeometry.canvasHeight >= 200,
    `host=${mapCanvasGeometry.hostHeight}px/${mapCanvasGeometry.hostPosition} ` +
      `canvas=${mapCanvasGeometry.canvasWidth}x${mapCanvasGeometry.canvasHeight}`,
  );
  await waitForExpression(
    client,
    `document.querySelectorAll(".cloudbase-launch-marker").length > 0`,
    config.browser.mapMountTimeoutMillis,
    "launch-site markers",
  );
  const launchMarkerState = await evaluate(client, `({
    markerCount: document.querySelectorAll(".cloudbase-launch-marker").length,
    attributionVisible: document.querySelector(".cloudbase-map-launch-attribution")?.style.display === "block",
    attributionText: document.querySelector(".cloudbase-map-launch-attribution")?.textContent ?? ""
  })`);
  check(
    "launch-site markers render after enabling the feature",
    launchMarkerState.markerCount > 0,
    String(launchMarkerState.markerCount),
  );
  check(
    "launch-site attribution is visible with ParaglidingEarth and CC BY-SA 3.0",
    launchMarkerState.attributionVisible &&
      launchMarkerState.attributionText.includes("ParaglidingEarth") &&
      launchMarkerState.attributionText.includes("CC BY-SA 3.0"),
    launchMarkerState.attributionText,
  );

  await waitForTransferQuiet();
  const launchDataTransfers = transfers
    .slice(launchTransfersStart)
    .filter((transfer) => transfer.path.startsWith("data/launch-sites"));
  check(
    "launch-site manifest is fetched from the same-origin snapshot",
    launchDataTransfers.some((transfer) => transfer.path === "data/launch-sites/manifest.json"),
    launchDataTransfers.map((transfer) => transfer.path).join(", "),
  );
  check(
    "launch-site tiles are fetched from the same-origin snapshot",
    launchDataTransfers.some((transfer) => transfer.path.startsWith("data/launch-sites/tiles/")),
    launchDataTransfers.map((transfer) => transfer.path).join(", "),
  );

  // Clicking a launch marker opens a detailed selection card with attribution and Show forecast.
  await evaluate(
    client,
    `document.querySelector(".cloudbase-launch-marker").dispatchEvent(new MouseEvent("click", { bubbles: true }))`,
  );
  await waitForExpression(
    client,
    `document.querySelector(".cloudbase-map-selection-detail")?.style.display === "block"`,
    config.browser.interactionTimeoutMillis,
    "launch-site selection card",
  );
  const launchCard = await evaluate(client, `({
    label: document.querySelector(".cloudbase-map-selection-label")?.textContent ?? "",
    detail: document.querySelector(".cloudbase-map-selection-detail")?.textContent ?? "",
    source: document.querySelector(".cloudbase-map-selection-source")?.textContent ?? "",
    confirmLabel: document.querySelector(".cloudbase-map-confirm")?.textContent ?? "",
    confirmEnabled: document.querySelector(".cloudbase-map-confirm")?.disabled === false
  })`);
  check("launch-site selection card shows the site name", launchCard.label.length > 0, launchCard.label);
  check(
    "launch-site selection card shows launch details",
    /Altitude|Wind|Activities/u.test(launchCard.detail),
    launchCard.detail.replace(/\n/gu, " | "),
  );
  check(
    "launch-site selection card shows ParaglidingEarth attribution",
    launchCard.source.includes("ParaglidingEarth") && launchCard.source.includes("CC BY-SA 3.0"),
    launchCard.source,
  );
  check(
    "launch-site selection exposes an enabled Show forecast control",
    launchCard.confirmLabel === "Show forecast" && launchCard.confirmEnabled,
    `${launchCard.confirmLabel} (enabled=${launchCard.confirmEnabled})`,
  );
}
