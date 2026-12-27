import { openWithFavorites } from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import { config } from "../lib/config.mjs";
import {
  clickAccessibleControl,
  clickControlWithMouse,
  findAccessibleControl,
  waitForAccessibility,
} from "../lib/page.mjs";

// The notices are files of their own, so opening the dialog needs the network and may fail.
export async function exerciseLicenseDialog(client, appUrl) {
  const timeout = config.browser.interactionTimeoutMillis;
  const showsNotices = (nodes) => nodes.some((node) => node.name.includes("Apache License"));
  await openWithFavorites(client, `${appUrl}#/about`, { width: 360, height: 740 });
  await client.send("Network.setBlockedURLs", { urls: ["*third_party_licenses_platform*"] });
  await clickAccessibleControl(client, "Open-source licenses", timeout);
  const failed = await waitForAccessibility(
    client, (nodes) => findAccessibleControl(nodes, "Retry") !== undefined, timeout, "failed license notices",
  );
  check("license notices that cannot be loaded show an error with Retry",
    failed.some((node) => node.name.startsWith("Could not refresh")) && !showsNotices(failed));
  await client.send("Network.setBlockedURLs", { urls: [] });
  await clickControlWithMouse(client, "Retry", timeout);
  const loaded = await waitForAccessibility(client, showsNotices, timeout, "license notices after Retry");
  check("the license dialog shows the notices", findAccessibleControl(loaded, "Retry") === undefined);
  await clickAccessibleControl(client, "Close", timeout);
  await waitForAccessibility(client, (nodes) => !showsNotices(nodes), timeout, "About after the licenses");
}
