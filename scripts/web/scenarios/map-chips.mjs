import { openWithFavorites, waitForMap } from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import { evaluate, settleLayout } from "../lib/page.mjs";

// On a phone the search bar ends before the settings button and the chips fit whole in the row under them:
// Favorites may show its star alone, the row does not scroll, and each chip ends by the edge of that button.
export async function exerciseMapChipsFit(client, mapUrl) {
  await openWithFavorites(client, mapUrl, { width: 390, height: 844 });
  await waitForMap(client, "map for its chips");
  await settleLayout(client);
  const state = await evaluate(client, `(() => {
    const row = document.querySelector(".cloudbase-map-chips");
    const box = row.getBoundingClientRect();
    const settings = document.querySelector(".cloudbase-map-settings").getBoundingClientRect();
    const search = document.querySelector(".cloudbase-map-search").getBoundingClientRect();
    const chips = [...row.querySelectorAll(".cloudbase-map-chip")]
      .filter((chip) => getComputedStyle(chip).display !== "none")
      .map((chip) => {
        const bounds = chip.getBoundingClientRect();
        return { name: chip.getAttribute("aria-label"), left: bounds.left, right: bounds.right };
      });
    return {
      fit: row.dataset.fit, rowRight: box.right, rowTop: box.top, settingsLeft: settings.left, chips,
      settingsRight: settings.right, searchRight: search.right, searchBottom: search.bottom,
      scrolls: row.scrollWidth > row.clientWidth,
    };
  })()`);
  check(
    "390 px: the search bar ends before the settings button",
    state.searchRight <= state.settingsLeft,
    JSON.stringify(state),
  );
  check(
    "390 px: the map chips fit whole under the search bar",
    state.fit !== "scroll" && !state.scrolls && state.chips.length === 3 && state.rowTop >= state.searchBottom - 1 &&
      state.chips.every(({ right }) => right <= Math.min(state.rowRight, state.settingsRight + 1)),
    JSON.stringify(state),
  );
}
