import { existsSync } from "node:fs";
import { join } from "node:path";
import { waitForForecastReady } from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import { SHAREABLE_HASH, config, distDirectory } from "../lib/config.mjs";
import { INTERACTIVE_ROLES, evaluate, waitForExpression } from "../lib/page.mjs";
import { runtimeExceptions, transfers } from "../lib/run-state.mjs";
import { waitForTransferQuiet } from "../lib/static-server.mjs";
import { formatBytes, sum } from "../lib/util.mjs";

export async function exerciseFirstStart(client, appUrl, apiMocks) {
  const navigationStarted = performance.now();
  await client.send("Page.navigate", { url: `${appUrl}${SHAREABLE_HASH}` });
  await waitForExpression(
    client,
    `(() => {
      const viewport = document.querySelector("#cloudbase-app")?.firstElementChild;
      const bounds = viewport?.getBoundingClientRect();
      return document.readyState === "complete" &&
        viewport != null &&
        bounds != null &&
        bounds.width > 0 &&
        bounds.height > 0;
    })()`,
    config.browser.startupBudgetMillis,
    "Compose application startup",
  );
  const startupMillis = Math.round(performance.now() - navigationStarted);
  const forecastReadyAccessibility = await waitForForecastReady(
    client,
    config.browser.forecastReadyTimeoutMillis,
    "initial forecast",
  );
  const forecastReadyMillis = Math.round(performance.now() - navigationStarted);
  await waitForTransferQuiet();
  const initialTransferCount = transfers.length;
  const initialTransfers = transfers.slice(0, initialTransferCount);
  const initialTransferBytes = sum(initialTransfers.map((transfer) => transfer.bytes));
  const initialTransferGzipBytes = sum(initialTransfers.map((transfer) => transfer.gzipBytes));

  const documentState = await evaluate(client, `({
    title: document.title,
    language: document.documentElement.lang,
    viewport: document.querySelector('meta[name="viewport"]')?.content ?? "",
    manifest: document.querySelector('link[rel="manifest"]')?.getAttribute("href") ?? "",
    favicon: document.querySelector('link[rel="icon"]')?.getAttribute("href") ?? "",
    hash: location.hash,
    viewportWidth: document.querySelector("#cloudbase-app")?.firstElementChild?.getBoundingClientRect().width ?? 0,
    viewportHeight: document.querySelector("#cloudbase-app")?.firstElementChild?.getBoundingClientRect().height ?? 0
  })`);
  check("document title", documentState.title === "Cloudbase Predictor", documentState.title);
  check("document language", documentState.language === "en", documentState.language);
  check("responsive viewport metadata", documentState.viewport.includes("width=device-width"));
  check("web app manifest", documentState.manifest.length > 0, documentState.manifest);
  check(
    "favicon is linked and published",
    documentState.favicon.length > 0 && existsSync(join(distDirectory, documentState.favicon)),
    documentState.favicon,
  );
  check("shareable forecast URL survives startup", documentState.hash === SHAREABLE_HASH, documentState.hash);
  check(
    "Compose viewport is visible",
    documentState.viewportWidth > 0 && documentState.viewportHeight > 0,
    `${documentState.viewportWidth}x${documentState.viewportHeight}`,
  );
  check(
    "loaded forecast UI is ready (not a canvas-only loading or error state)",
    forecastReadyAccessibility !== null,
  );
  check(
    `forecast ready <= ${config.browser.forecastReadyTimeoutMillis} ms`,
    forecastReadyMillis <= config.browser.forecastReadyTimeoutMillis,
    `${forecastReadyMillis} ms`,
  );
  check(
    `startup <= ${config.browser.startupBudgetMillis} ms`,
    startupMillis <= config.browser.startupBudgetMillis,
    `${startupMillis} ms`,
  );
  check(
    `initial transfer <= ${formatBytes(config.bundle.maximumInitialTransferBytes)}`,
    initialTransferBytes <= config.bundle.maximumInitialTransferBytes,
    formatBytes(initialTransferBytes),
  );
  check(
    `initial gzip transfer <= ${formatBytes(config.bundle.maximumInitialTransferGzipBytes)}`,
    initialTransferGzipBytes <= config.bundle.maximumInitialTransferGzipBytes,
    formatBytes(initialTransferGzipBytes),
  );

  const initialExceptions = [...runtimeExceptions];
  check("startup has no uncaught browser exceptions", initialExceptions.length === 0, initialExceptions.join("; "));

  const accessibility = forecastReadyAccessibility;
  const interactiveNodes = accessibility.filter((node) => INTERACTIVE_ROLES.has(node.role));
  const unnamedInteractiveNodes = interactiveNodes.filter((node) => node.name.trim().length === 0);
  check(
    `at least ${config.browser.minimumNamedInteractiveNodes} named interactive controls`,
    interactiveNodes.length - unnamedInteractiveNodes.length >= config.browser.minimumNamedInteractiveNodes,
    String(interactiveNodes.length - unnamedInteractiveNodes.length),
  );
  check(
    `at most ${config.browser.maximumUnnamedInteractiveNodes} unnamed interactive controls`,
    unnamedInteractiveNodes.length <= config.browser.maximumUnnamedInteractiveNodes,
    unnamedInteractiveNodes.map((node) => node.role).join(", "),
  );
  for (const requiredName of config.browser.requiredNavigationNames) {
    check(
      `accessible navigation control: ${requiredName}`,
      interactiveNodes.some((node) => node.name.trim() === requiredName),
    );
  }
  check(
    "deterministic forecast fixture was requested",
    apiMocks.forecastRequests > 0,
    String(apiMocks.forecastRequests),
  );
  check(
    "the forecast download asks for the ICON D2 run past the redirect",
    apiMocks.modelRunPaths.length > 0 && apiMocks.modelRunPaths.every((path) => path === "dwd_icon_d2_native"),
    apiMocks.modelRunPaths.join(", "),
  );
  return {
    startupMillis, forecastReadyMillis, initialTransfers, initialTransferBytes, initialTransferGzipBytes,
    initialExceptions, interactiveNodes, unnamedInteractiveNodes,
  };
}
