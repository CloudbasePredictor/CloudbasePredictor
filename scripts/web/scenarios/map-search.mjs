import { openWithFavorites, waitForMap } from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import { MOCK_LOCATION, config } from "../lib/config.mjs";
import { clickPoint, evaluate, pressKey, sendTouch, waitForExpression } from "../lib/page.mjs";
import { delay } from "../lib/util.mjs";

// The search of the map, a field at its top: two letters search, a town comes from the geocoder and a favorite
// from the device, the arrows walk the results and Enter shows the place with its card. Escape closes the
// results, then empties the field. Without a network or with a failing geocoder the favorites stay with a note,
// and a text that matches nothing says so.
export async function exerciseMapSearch(client, mapUrl, apiMocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  const field = `document.querySelector(".cloudbase-map-search-input")`;
  const panel = `document.querySelector(".cloudbase-map-search-panel")`;
  const searchState = () => evaluate(client, `(() => {
    const panel = ${panel};
    return {
      text: ${field}.value,
      expanded: ${field}.getAttribute("aria-expanded"),
      active: ${field}.getAttribute("aria-activedescendant"),
      focused: document.activeElement === ${field},
      open: panel.style.display !== "none",
      rows: [...panel.querySelectorAll("[role=option]")].map((row) => ({
        title: row.querySelector(".cloudbase-map-search-row-title").textContent,
        detail: row.querySelector(".cloudbase-map-search-row-detail").textContent,
        selected: row.getAttribute("aria-selected"),
      })),
      notice: panel.querySelector(".cloudbase-map-search-notice").style.display === "none" ? "" :
        panel.querySelector(".cloudbase-map-search-notice").textContent,
      message: panel.querySelector(".cloudbase-map-search-message").style.display === "none" ? "" :
        panel.querySelector(".cloudbase-map-search-message").textContent,
      card: document.querySelector(".cloudbase-map-selection-card")?.style.display === "flex",
      label: document.querySelector(".cloudbase-map-selection-label")?.textContent ?? "",
    };
  })()`);
  const waitSearch = (predicate, label) => waitForExpression(client, `(() => {
    const panel = ${panel};
    const rows = [...panel.querySelectorAll("[role=option]")].map((row) => row.textContent);
    const message = panel.querySelector(".cloudbase-map-search-message");
    const notice = panel.querySelector(".cloudbase-map-search-notice");
    return (${predicate})({
      open: panel.style.display !== "none", rows,
      message: message.style.display === "none" ? "" : message.textContent,
      notice: notice.style.display === "none" ? "" : notice.textContent,
      text: ${field}.value,
    });
  })()`, timeout, label);
  const center = (selector) => evaluate(client, `(() => {
    const bounds = document.querySelector(${JSON.stringify(selector)}).getBoundingClientRect();
    return { x: bounds.x + bounds.width / 2, y: bounds.y + bounds.height / 2 };
  })()`);
  const tap = async (point) => {
    await sendTouch(client, "touchStart", [point]);
    await sendTouch(client, "touchEnd", []);
  };
  // The search is closed, and the chips take clicks again.
  const isClosed = `(() => {
    const chips = document.querySelector(".cloudbase-map-chips");
    return ${panel}.style.display === "none" && ${field}.getAttribute("aria-expanded") === "false" &&
      !chips.hasAttribute("inert") && getComputedStyle(chips).display !== "none";
  })()`;
  const type = async (text) => {
    await evaluate(client, `${field}.select()`);
    if (text === "") {
      await pressKey(client, "Backspace", 8);
    } else {
      await client.send("Input.insertText", { text });
    }
  };

  // A place of the search opens its forecast in the pane of a wide window, wherever it is.
  const forecastLocation = apiMocks.location;
  apiMocks.location = null;
  for (const width of [390, 1440]) {
    apiMocks.geocoding = "ok";
    await openWithFavorites(client, mapUrl, { width, height: width === 390 ? 844 : 900 });
    await waitForMap(client, `map for the search at ${width} px`);
    const field_ = await evaluate(client, `(() => {
      const input = ${field};
      return input === null ? null : {
        role: input.getAttribute("role"), label: input.getAttribute("aria-label"),
        controls: input.getAttribute("aria-controls"), placeholder: input.placeholder,
      };
    })()`);
    check(
      `${width} px: the search field is a labelled combobox over the map`,
      field_?.role === "combobox" && field_.label === "Search places" && field_.controls !== null,
      JSON.stringify(field_),
    );
    // The focus alone, such as by Tab, does not open the results; a click does.
    await evaluate(client, `${field}.focus()`);
    await delay(300);
    const focusedOnly = await searchState();
    check(`${width} px: the focus alone does not open the search`, focusedOnly.focused && !focusedOnly.open,
      JSON.stringify(focusedOnly));
    await clickPoint(client, await center(".cloudbase-map-search-input"));
    await waitSearch(`({ open, message }) => open && message.startsWith("Favorites, launch sites and towns")`, "hint");
    check(`${width} px: an empty field says what the search looks through`, true);

    await type("Br");
    await waitSearch(`({ rows }) => rows.some((row) => row.startsWith("Braunsried"))`, "town of two letters");
    const results = await searchState();
    check(
      `${width} px: two letters find the favorite and a town of the geocoder`,
      results.rows.some(({ title }) => title === MOCK_LOCATION.name) &&
        results.rows.some(({ title, detail }) => title === "Braunsried" && detail.includes("Bavaria, Germany")),
      JSON.stringify(results.rows),
    );
    check(`${width} px: the geocoder is asked with the typed text`, apiMocks.geocodingQueries.includes("Br"),
      apiMocks.geocodingQueries.join(","));

    // An Enter that confirms the text of an input method, such as for Chinese, is that method's: it picks nothing.
    await pressKey(client, "ArrowDown", 40);
    const beforeComposing = await searchState();
    await client.send("Input.dispatchKeyEvent", {
      type: "rawKeyDown", key: "Enter", code: "Enter", windowsVirtualKeyCode: 229, nativeVirtualKeyCode: 229,
    });
    await client.send("Input.dispatchKeyEvent", { type: "keyUp", key: "Enter", code: "Enter", windowsVirtualKeyCode: 229 });
    const composing = await searchState();
    check(
      `${width} px: an Enter while an input method composes picks no row`,
      composing.open && composing.expanded === "true" && composing.label === beforeComposing.label,
      JSON.stringify({ beforeComposing, composing }),
    );
    await pressKey(client, "ArrowUp", 38);

    // The back arrow closes the search, with the mouse and with a finger, and the chips are back.
    await clickPoint(client, await center(".cloudbase-map-search-back"));
    await waitForExpression(client, isClosed, timeout, "search closed by the back arrow").catch(() => {});
    check(`${width} px: a click on the back arrow closes the search and gives the chips back`,
      await evaluate(client, isClosed), JSON.stringify(await searchState()));
    await clickPoint(client, await center(".cloudbase-map-search-input"));
    await waitSearch(`({ open }) => open`, "search opened by a click");
    await tap(await center(".cloudbase-map-search-back"));
    await waitForExpression(client, isClosed, timeout, "search closed by a tap on the back arrow").catch(() => {});
    check(`${width} px: a tap on the back arrow closes the search and gives the chips back`,
      await evaluate(client, isClosed), JSON.stringify(await searchState()));
    const refocused = await searchState();
    check(`${width} px: the search stays closed after its back arrow, with its text`,
      !refocused.open && refocused.text === "Br", JSON.stringify(refocused));

    // Another tab in front takes the focus of the page, but not the search.
    await clickPoint(client, await center(".cloudbase-map-search-input"));
    await waitSearch(`({ open }) => open`, "search opened before another tab");
    const { targetId } = await client.send("Target.createTarget", { url: "about:blank" });
    await waitForExpression(client, `document.visibilityState === "hidden"`, timeout, "another tab in front");
    await delay(300);
    const behind = await searchState();
    await client.send("Target.closeTarget", { targetId });
    await client.send("Page.bringToFront");
    await waitForExpression(client, `document.hasFocus()`, timeout, "focus back from another tab");
    await delay(300);
    const returned = await searchState();
    check(`${width} px: a switch to another tab and back keeps the search open`,
      behind.open && returned.open && returned.focused, JSON.stringify({ behind, returned }));

    // The focus moving out of the bar by Tab or Shift+Tab closes the search, also when the results scroll, which
    // makes a box a stop of Tab by itself.
    const inBar = `document.querySelector(".cloudbase-map-search").contains(document.activeElement)`;
    for (const { keys, modifiers, scrolls } of [
      { keys: "Tab", modifiers: 0, scrolls: false },
      { keys: "Tab", modifiers: 0, scrolls: true },
      { keys: "Shift+Tab", modifiers: 8, scrolls: true },
    ]) {
      const label = `${keys} out of the search bar${scrolls ? " with results that scroll" : ""}`;
      await clickPoint(client, await center(".cloudbase-map-search-input"));
      await waitSearch(`({ open, rows }) => open && rows.length > 1`, `search opened before ${label}`);
      if (scrolls) {
        await evaluate(client, `Object.assign(${panel}.style, { bottom: "auto", height: "80px" })`);
        await waitForExpression(client, `${panel}.scrollHeight > ${panel}.clientHeight`, timeout, "results that scroll");
      }
      for (let step = 0; step < 4 && await evaluate(client, inBar); step++) await pressKey(client, "Tab", 9, modifiers);
      await waitForExpression(client, isClosed, timeout, `search closed by ${label}`).catch(() => {});
      const tabbed = await searchState();
      check(`${width} px: ${label} closes the search`,
        !(await evaluate(client, inBar)) && !tabbed.open, JSON.stringify(tabbed));
      await evaluate(client, `Object.assign(${panel}.style, { bottom: "", height: "" })`);
    }
    if (width >= 1000) {
      // Beside the panel the map takes no clicks while it is open: a press there closes the search.
      await clickPoint(client, await center(".cloudbase-map-search-input"));
      await waitSearch(`({ open }) => open`, "search opened before a press beside it");
      const beforePress = await searchState();
      const beside = await evaluate(client, `(() => {
        const bounds = ${panel}.getBoundingClientRect();
        return { x: bounds.right + (innerWidth - bounds.right) / 2, y: bounds.top + bounds.height / 2 };
      })()`);
      await clickPoint(client, beside);
      await waitForExpression(client, isClosed, timeout, "search closed by a press beside it").catch(() => {});
      await delay(500);
      const pressed = await searchState();
      // The press only closes the search: it picks no place on the map.
      check(`${width} px: a press on the map beside the results closes the search and picks nothing`,
        !pressed.open && pressed.label === beforePress.label && pressed.card === beforePress.card,
        JSON.stringify({ beside, pressed }));
    }

    // The mouse empties the field with its clear button and opens a row.
    await clickPoint(client, await center(".cloudbase-map-search-input"));
    await waitSearch(`({ open }) => open`, "search opened again");
    await clickPoint(client, await center(".cloudbase-map-search-clear"));
    await waitSearch(`({ text, open }) => text === "" && open`, "field emptied by its clear button");
    check(`${width} px: the clear button empties the field and keeps the search open`, true);
    // The arrow chooses the favorite before the towns answer; when they come, the favorite stays chosen.
    await type("Br");
    await waitSearch(`({ rows }) => rows.length > 0`, "favorite before the towns");
    await pressKey(client, "ArrowDown", 40);
    const early = (await searchState()).rows.find(({ selected }) => selected === "true")?.title ?? null;
    await waitSearch(`({ rows }) => rows.some((row) => row.startsWith("Braunsried"))`, "town after the clear button");
    const late = (await searchState()).rows.find(({ selected }) => selected === "true")?.title ?? null;
    check(`${width} px: the row the arrow chose stays chosen when the towns arrive`, early !== null && late === early,
      JSON.stringify({ early, late }));
    await pressKey(client, "ArrowUp", 38);

    await pressKey(client, "ArrowDown", 40);
    await pressKey(client, "ArrowDown", 40);
    const walked = await searchState();
    const town = walked.rows.findIndex(({ title }) => title === "Braunsried");
    check(
      `${width} px: the arrow keys walk the results`,
      walked.active !== null && walked.rows.filter(({ selected }) => selected === "true").length === 1 &&
        walked.focused,
      JSON.stringify(walked),
    );
    // Back to the town, wherever it stands in the list.
    for (let step = walked.rows.findIndex(({ selected }) => selected === "true"); step !== town;) {
      await pressKey(client, step < town ? "ArrowDown" : "ArrowUp", step < town ? 40 : 38);
      step += step < town ? 1 : -1;
    }
    await pressKey(client, "Enter", 13);
    await waitForExpression(
      client,
      `document.querySelector(".cloudbase-map-selection-label")?.textContent?.startsWith("Braunsried") === true`,
      timeout,
      "card of the town",
    );
    const picked = await searchState();
    // Beside the forecast the pane opens the forecast of the place instead of its card.
    check(
      `${width} px: Enter selects the place and closes the results`,
      picked.label.startsWith("Braunsried") && (picked.card || width > 390) && !picked.open &&
        picked.expanded === "false" && picked.text === "Br",
      JSON.stringify(picked),
    );

    // The field keeps the focus after a pick; a click opens the results again.
    await evaluate(client, `${field}.click()`);
    await waitSearch(`({ open }) => open`, "search again");
    await pressKey(client, "Escape", 27);
    await waitSearch(`({ open }) => !open`, "results closed");
    const closed = await searchState();
    check(`${width} px: Escape closes the results and keeps the text`, closed.text === "Br", JSON.stringify(closed));
    await pressKey(client, "Escape", 27);
    await waitSearch(`({ text }) => text === ""`, "field emptied");
    check(`${width} px: a second Escape empties the field`, true);

    await type("Br");
    // The map still flies to the town of Enter, so the distances of the rows change under the mouse.
    await waitSearch(`({ rows }) => rows.some((row) => row.startsWith("Braunsried"))`, "town for the mouse");
    const favoriteRow = `[...${panel}.querySelectorAll("[role=option]")]
      .find((row) => row.textContent.startsWith("Brauneck"))`;
    await evaluate(client, `${favoriteRow}.scrollIntoView({ block: "nearest" })`);
    await clickPoint(client, await evaluate(client, `(() => {
      const bounds = ${favoriteRow}.getBoundingClientRect();
      return { x: bounds.x + bounds.width / 2, y: bounds.y + bounds.height / 2 };
    })()`));
    await waitForExpression(client, isClosed, timeout, "search closed by a click on a row").catch(() => {});
    const clicked = await searchState();
    check(
      `${width} px: a click on a row shows the place and closes the search`,
      !clicked.open && clicked.label.startsWith("Brauneck"),
      JSON.stringify(clicked),
    );
    await evaluate(client, `${field}.click()`);
    await waitSearch(`({ open }) => open`, "search again after the mouse");

    await type("xq");
    await waitSearch(`({ message }) => message.startsWith("Nothing found")`, "nothing found");
    check(`${width} px: a text that matches nothing says so`, true);

    apiMocks.geocoding = "offline";
    await type("Bra");
    await waitSearch(
      `({ notice, rows }) => notice.startsWith("No connection") && rows.some((row) => row.startsWith(${JSON.stringify(MOCK_LOCATION.name)}))`,
      "offline notice",
    );
    check(`${width} px: without a network the favorites stay and the search says that towns need it`, true);

    apiMocks.geocoding = "error";
    await type("Brau");
    await waitSearch(`({ notice }) => notice.startsWith("Towns could not be searched")`, "geocoder error");
    check(`${width} px: a failing geocoder keeps the favorites and says that towns failed`, true);
    apiMocks.geocoding = "ok";
    await pressKey(client, "Escape", 27);
    await pressKey(client, "Escape", 27);
  }
  apiMocks.location = forecastLocation;
}
