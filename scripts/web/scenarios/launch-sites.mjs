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
import { waitForTransferQuiet } from "../lib/static-server.mjs";

export async function exerciseLaunchSites(client, appUrl, apiMocks) {
  // Installed versions of the Android app read format 1 from the distribution, the web app does not.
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

  await openSharedForecast(client, appUrl);
  await waitForTransferQuiet();
  // Launch sites are on by default, but their data loads only with the map: nothing of it is
  // requested while the forecast route starts up.
  check(
    "launch-site data is not requested during forecast startup",
    apiMocks.launchSiteRequests.length === 0,
    apiMocks.launchSiteRequests.join(", "),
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
  const requestsBefore = apiMocks.launchSiteRequests.length;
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
    attributionText: document.querySelector(".cloudbase-map-launch-attribution")?.textContent ?? "",
    attributionLinks: [...document.querySelectorAll(".cloudbase-map-launch-attribution a")].map((link) => link.href)
  })`);
  check(
    "launch-site markers render after enabling the feature",
    launchMarkerState.markerCount > 0,
    String(launchMarkerState.markerCount),
  );
  check(
    "launch-site attribution names and links every source and the licence of the set",
    launchMarkerState.attributionVisible &&
      launchMarkerState.attributionText === "Data: ParaglidingEarth, FFVL, HPGT · CC BY-SA 4.0" &&
      launchMarkerState.attributionLinks.length === 4 &&
      launchMarkerState.attributionLinks.every((url) => url.startsWith("https://")),
    `${launchMarkerState.attributionText} ${launchMarkerState.attributionLinks.join(" ")}`,
  );

  await waitForTransferQuiet();
  const launchRequests = apiMocks.launchSiteRequests.slice(requestsBefore);
  const count = (matches) => launchRequests.filter(matches).length;
  check(
    "launch-site manifest is fetched once",
    count((path) => path === "manifest.json") === 1,
    launchRequests.join(", "),
  );
  check(
    "launch-site manifest signature is fetched once",
    count((path) => path === "manifest.json.sig") === 1,
    launchRequests.join(", "),
  );
  check(
    "the map fetches launch tiles and all English translation files once before a card opens",
    count((path) => path.startsWith("launches/")) > 0 &&
      count((path) => path.startsWith("landings")) === 0 &&
      count((path) => path === "translations/en/index.json") === 1 &&
      count((path) => /^translations\/en\/(ffvl|pge)\//u.test(path)) === 2 &&
      new Set(launchRequests).size === launchRequests.length,
    launchRequests.join(", "),
  );

  // Clicking a launch marker opens a detailed selection card with attribution and Show forecast.
  await openCard(client);
  const launchCard = await evaluate(client, `({
    label: document.querySelector(".cloudbase-map-selection-label")?.textContent ?? "",
    detail: document.querySelector(".cloudbase-map-selection-detail")?.textContent ?? "",
    source: document.querySelector(".cloudbase-map-selection-source")?.textContent ?? "",
    status: document.querySelector(".cloudbase-launch-status")?.textContent ?? "",
    rose: document.querySelector(".cloudbase-launch-rose")?.getAttribute("aria-label") ?? "",
    sourceLinks: [...document.querySelectorAll(".cloudbase-map-selection-source a")].map((link) => link.href),
    confirmLabel: document.querySelector(".cloudbase-map-confirm")?.textContent ?? "",
    confirmEnabled: document.querySelector(".cloudbase-map-confirm")?.disabled === false
  })`);
  check("launch-site selection card shows the site name", launchCard.label.length > 0, launchCard.label);
  check(
    "launch-site selection card shows launch details",
    /\d+ m/u.test(launchCard.detail),
    launchCard.detail.slice(0, 300),
  );
  check(
    "launch-site selection card credits its source with a link and the licence",
    /^© .+, (CC BY|Licence Ouverte)/u.test(launchCard.source) &&
      launchCard.sourceLinks.length > 0 &&
      launchCard.sourceLinks.every((url) => url.startsWith("https://")),
    `${launchCard.source} ${launchCard.sourceLinks.join(" ")}`,
  );
  check(
    "the credit ends with a link to correct this launch",
    launchCard.source.endsWith(" · Suggest\u00a0a\u00a0change") &&
      /^https:\/\/openlaunches\.org\/contribute\/#map=14\/-?[\d.]+\/-?[\d.]+&place=[a-z]+:[\w.-]+$/u
        .test(launchCard.sourceLinks.at(-1)),
    `${launchCard.source} ${launchCard.sourceLinks.at(-1)}`,
  );
  check(
    "launch-site selection exposes an enabled Show forecast control",
    launchCard.confirmLabel === "Show forecast" && launchCard.confirmEnabled,
    `${launchCard.confirmLabel} (enabled=${launchCard.confirmEnabled})`,
  );

  check(
    "launch-site selection card shows altitude, activities and wind",
    launchCard.detail.includes("1520 m · paragliding") && launchCard.detail.includes("Wind: best N; possible NW"),
    launchCard.detail.slice(0, 300),
  );
  check("launch-site selection card shows the status", launchCard.status === "Restricted", launchCard.status);
  check(
    "launch-site selection card reads out the wind rose",
    launchCard.rose.includes("Good: N") && launchCard.rose.includes("Unsuitable: S, SW"),
    launchCard.rose,
  );
  check(
    "launch-site selection card credits both sources",
    launchCard.source.includes("© ParaglidingEarth, CC BY-SA 3.0") &&
      launchCard.source.includes("© FFVL, 2026-12-28, Licence Ouverte 2.0"),
    launchCard.source,
  );
  // In a wide window a tapped launch opens its forecast at once.
  apiMocks.location = null;
  await exerciseOpenCard(client, appUrl);
}

async function openCard(client) {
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
}

/** All texts of a launch: under "More", by topic and source, scrolling above the credits and the button. */
async function exerciseOpenCard(client, appUrl) {
  const toggle = (label, isOpen) => evaluate(client, `document.querySelector(".cloudbase-launch-more").click()`).then(() =>
    waitForExpression(
      client,
      `(() => {
        const more = document.querySelector(".cloudbase-launch-more");
        return more.textContent === ${JSON.stringify(label)} && more.getAttribute("aria-expanded") === "${isOpen}"
          && document.activeElement === more;
      })()`,
      config.browser.interactionTimeoutMillis,
      `launch-site card ${isOpen ? "opened" : "closed"}`,
    ));

  for (const size of [{ width: 1280, height: 800 }, { width: 390, height: 700 }, { width: 320, height: 420 }]) {
    await client.send("Emulation.setDeviceMetricsOverride", { ...size, deviceScaleFactor: 1, mobile: false });
    // Without a place in its address the app starts on the map, where it was left.
    await client.send("Page.navigate", { url: "about:blank" });
    await client.send("Page.navigate", { url: appUrl });
    await waitForExpression(
      client,
      `document.querySelector(".cloudbase-launch-marker") !== null`,
      config.browser.mapMountTimeoutMillis,
      `launch-site markers at ${size.width}x${size.height}`,
    );
    await openCard(client);
    await toggle("Less", true);
    const opened = await evaluate(client, `(() => {
      const card = document.querySelector(".cloudbase-map-selection-card");
      const text = card.querySelector(".cloudbase-map-selection-text");
      const area = card.getBoundingClientRect();
      const isInCard = (selector) => {
        const rect = card.querySelector(selector).getBoundingClientRect();
        return rect.top >= area.top - 1 && rect.bottom <= area.bottom + 1 && rect.height > 0;
      };
      const result = {
        headings: [...card.querySelectorAll("h4")].map((heading) => heading.textContent),
        plainText: text.textContent.includes("<b>Not bold.</b>") && text.querySelector("b") === null,
        french: card.querySelector('p[lang="fr"]') !== null && text.textContent.includes("FFVL · French"),
        scrolls: text.scrollHeight > text.clientHeight,
        button: (${size.width} > 1000 || isInCard(".cloudbase-map-confirm"))
          && isInCard(".cloudbase-map-selection-close"),
        inWindow: area.top >= 0 && area.bottom <= innerHeight && area.left >= 0 && area.right <= innerWidth,
      };
      text.scrollTop = text.scrollHeight;
      result.credits = isInCard(".cloudbase-map-selection-source");
      return result;
    })()`);
    const name = `${size.width}x${size.height}`;
    check(
      `the open launch-site card shows its texts by topic and source at ${name}`,
      opened.headings.join() === "⚠ Warnings,Description,Comments" && opened.french,
      JSON.stringify(opened),
    );
    check(`markup in a launch-site text stays text at ${name}`, opened.plainText);
    check(
      `the texts of a launch site scroll with the buttons and credits in reach at ${name}`,
      opened.scrolls && opened.button && opened.credits && opened.inWindow,
      JSON.stringify(opened),
    );
    await toggle("More", false);
    const longName = await evaluate(client, `(() => {
      const card = document.querySelector(".cloudbase-map-selection-card");
      const label = card.querySelector(".cloudbase-map-selection-label");
      const shortHeight = label.clientHeight;
      label.textContent = "Startplatz ".repeat(28);
      const area = card.getBoundingClientRect();
      const more = card.querySelector(".cloudbase-launch-more");
      more.scrollIntoView({ block: "center" });
      const button = more.getBoundingClientRect();
      const hit = document.elementFromPoint(button.left + 10, button.top + button.height / 2);
      return { lines: label.clientHeight / shortHeight, inWindow: area.top >= 0 && area.bottom <= innerHeight, reached: hit === more };
    })()`);
    check(
      `a very long launch name takes at most three lines at ${name}`,
      longName.lines <= 3.1 && longName.inWindow && longName.reached,
      JSON.stringify(longName),
    );
  }
}
