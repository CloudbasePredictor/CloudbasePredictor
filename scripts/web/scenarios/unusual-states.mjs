import {
  dateAfter,
  dayLabel,
  findChart,
  firstShownDay,
  forecastUrl,
  openWithFavorites,
  waitForForecastReady,
} from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import { openMockedPage } from "../lib/chrome.mjs";
import { FAVORITES_STORAGE_KEY, MOCK_FAVORITE, MOCK_LOCATION, config } from "../lib/config.mjs";
import {
  accessibilitySnapshot,
  clickAccessibleControl,
  clickControlWithMouse,
  evaluate,
  openWithScript,
  reloadCurrentPage,
  waitForAccessibility,
  waitForAccessibleControl,
  waitForExpression,
} from "../lib/page.mjs";
import { delay } from "../lib/util.mjs";

// Links to a certain day, storage that fails in some way, and Safari's limit for the address bar.
export async function exerciseUnusualStates(debuggerUrl, appUrl) {
  const { client, mocks, errors } = await openMockedPage(debuggerUrl);
  const timeout = config.browser.interactionTimeoutMillis;
  const ready = config.browser.forecastReadyTimeoutMillis;
  const url = forecastUrl(appUrl, MOCK_LOCATION, "thermic");
  const { rendererName } = config.browser.forecastModes.find(({ routeValue }) => routeValue === "thermic");
  const hasText = (nodes, text) => nodes.some((node) => node.name.includes(text));
  mocks.repeatsDay = true;
  const links = {};
  let otherTab;
  try {
    // A page of this origin, to prepare its storage from.
    await client.send("Page.navigate", { url: `${appUrl}build-info.json` });
    await waitForExpression(client, `location.origin === ${JSON.stringify(new URL(appUrl).origin)}`, timeout, "origin");
    // A saved forecast counts the days it asked for. One from the checks before, which got a single
    // recorded day, would still be current and leave the links below without their days.
    await client.send("Storage.clearDataForOrigin", { origin: new URL(appUrl).origin, storageTypes: "indexeddb" });
    // Each link is made from the date before the page opens, and [shown] also knows the first day on the page.
    for (const { link, shown, message } of [
      { link: (today) => `date=${dateAfter(today, 2)}`, shown: (today) => dateAfter(today, 2) },
      { link: () => "day=2", shown: (_, first) => dateAfter(first, 2) },
      {
        link: (today) => `date=${dateAfter(today, -3)}`, shown: (_, first) => first,
        message: (today) => `${dayLabel(dateAfter(today, -3))} is over.`,
      },
      {
        link: (today) => `date=${dateAfter(today, 20)}`, shown: (_, first) => dateAfter(first, 6),
        message: (today) => `The forecast does not reach ${dayLabel(dateAfter(today, 20))} yet.`,
      },
    ]) {
      const today = mocks.today;
      const day = link(today);
      await openWithFavorites(client, url.replace("day=0", day), { width: 390, height: 844 });
      let address;
      const nodes = await waitForAccessibility(
        client,
        (nodes) => {
          const first = firstShownDay(nodes, mocks.today);
          if (first === undefined || first < today) return false;
          const date = shown(today, first);
          address = date === first ? "day=0" : `date=${date}`;
          return findChart(nodes, rendererName)?.name.startsWith(date === first ? "Today in " : `${dayLabel(date)} in `) &&
            (!message || hasText(nodes, message(today)));
        },
        ready,
        `link with ${day}`,
      );
      await waitForExpression(client, `location.hash.includes(${JSON.stringify(address)})`, timeout, `address of ${day}`);
      links[day] = findChart(nodes, rendererName).name;
      const isTold = hasText(nodes, "Showing");
      check(`a link with ${day} shows the right day`, isTold === (message !== undefined), JSON.stringify(links[day]));
    }

    await client.send("Storage.clearDataForOrigin", { origin: new URL(appUrl).origin, storageTypes: "indexeddb" });
    const openWithoutAnswers = async () => {
      await openWithScript(client, url, "IDBFactory.prototype.open = () => ({});");
      await waitForForecastReady(client, ready, "forecast with a database that does not answer");
    };
    await openWithoutAnswers();
    let requests = mocks.forecastRequests;
    const runRequests = mocks.modelRunRequests;
    await clickControlWithMouse(client, "Refresh", timeout);
    for (let waited = 0; mocks.modelRunRequests === runRequests && waited < timeout; waited += 100) await delay(100);
    await delay(1_000);
    check(
      "Refresh without a newer model run asks for the runs only",
      mocks.modelRunRequests > runRequests && mocks.forecastRequests === requests,
    );
    // Runs that are available just now can be newer than the forecast.
    mocks.modelRunClockOffsetMillis = 30 * 60_000;
    await openWithoutAnswers();
    requests = mocks.forecastRequests;
    await clickControlWithMouse(client, "Refresh", timeout);
    for (let waited = 0; mocks.forecastRequests === requests && waited < timeout; waited += 100) await delay(100);
    mocks.modelRunClockOffsetMillis = 0;
    check("a database that does not answer stops neither the forecast nor Refresh", mocks.forecastRequests > requests);

    // The hour slider can reach this limit; the address catches up once it is over.
    await openWithScript(client, url, `(() => {
      const replaceState = history.replaceState;
      globalThis.__cloudbaseHistoryLimit = true;
      globalThis.__cloudbaseRefused = 0;
      history.replaceState = function (...args) {
        if (globalThis.__cloudbaseHistoryLimit) {
          globalThis.__cloudbaseRefused++;
          throw new DOMException("more than 100 times per 10 seconds", "SecurityError");
        }
        return replaceState.apply(this, args);
      };
    })();`);
    await waitForForecastReady(client, ready, "forecast with a history limit");
    for (const mode of ["Wind", "Cloud"]) {
      await clickAccessibleControl(client, mode, timeout);
      await waitForAccessibility(client, (nodes) => hasText(nodes, `${mode} selected`), timeout, `${mode} at the limit`);
    }
    const refused = await evaluate(client, "globalThis.__cloudbaseRefused");
    await evaluate(client, "globalThis.__cloudbaseHistoryLimit = false");
    await waitForExpression(client, `location.hash.includes("view=cloud")`, timeout, "address after the limit");
    check("the app works on at the history limit and the address catches up", refused >= 2, String(refused));

    // A page that is left while the browser still refuses keeps its last view.
    await evaluate(client, "globalThis.__cloudbaseHistoryLimit = true");
    await clickAccessibleControl(client, "Wind", timeout);
    await waitForAccessibility(client, (nodes) => hasText(nodes, "Wind selected"), timeout, "Wind before the map");
    await clickAccessibleControl(client, "Open map", timeout);
    await waitForExpression(client, `!location.hash.includes("/forecast")`, timeout, "map at the limit");
    await evaluate(client, "globalThis.__cloudbaseHistoryLimit = false; history.back();");
    await waitForAccessibility(client, (nodes) => hasText(nodes, "Wind selected"), timeout, "Wind after Back");
    await waitForExpression(client, `location.hash.includes("view=wind")`, timeout, "address of Wind after Back");
    check("Back returns to the last view of a page left at the history limit", true);

    const good = { ...MOCK_FAVORITE, id: "place:good", name: "Good hill", latitude: 46.5 };
    await openWithFavorites(client, `${appUrl}#/forecast`, { width: 390, height: 844 }, [good, { id: "bad", latitude: "north" }]);
    await waitForAccessibility(client, (nodes) => hasText(nodes, "Favorites missing"), timeout, "notice of a bad favorite");
    await clickControlWithMouse(client, "OK", timeout);
    await reloadCurrentPage(client);
    await waitForAccessibleControl(client, "Favorite locations", timeout, "page after the notice");
    await delay(1_000);
    check("a favorite that cannot be read is told once", !hasText(await accessibilitySnapshot(client), "Favorites missing"));
    await clickControlWithMouse(client, "Favorite locations", timeout);
    await waitForAccessibleControl(client, "Good hill", timeout, "good favorite beside a bad one");
    check("a favorite that cannot be read does not hide the others", true);
    await clickControlWithMouse(client, "Close", timeout);

    // Each tab saves one; both must be in the storage and in the open list of the first tab.
    otherTab = (await openMockedPage(debuggerUrl)).client;
    await otherTab.send("Page.navigate", { url: `${url}&name=${encodeURIComponent(MOCK_LOCATION.name)}` });
    await waitForForecastReady(otherTab, ready, "second tab");
    await saveShownPlace(otherTab, timeout);
    await client.send("Page.bringToFront");
    // The list opens by itself here, as at every start with two favorites. The button lies behind it.
    await waitForAccessibleControl(client, MOCK_LOCATION.name, timeout, "favorite of the other tab");
    const stored = await evaluate(client, `JSON.parse(localStorage.getItem(${JSON.stringify(FAVORITES_STORAGE_KEY)})).places.map((p) => p.name)`);
    check("two tabs keep each other's favorites", stored.join() === `${MOCK_LOCATION.name},Good hill`, stored.join());

    check("unusual states have no uncaught errors", errors.length === 0, errors.join("; "));
    check("unusual states have no mock failures", mocks.failures.length === 0, mocks.failures.join("; "));
    return { links, refused, stored };
  } finally {
    otherTab?.close();
    client.close();
  }
}

async function saveShownPlace(client, timeoutMillis) {
  await clickControlWithMouse(client, "Save favorite", timeoutMillis);
  await waitForAccessibleControl(client, "Cancel", timeoutMillis, "favorite editor");
  await clickControlWithMouse(client, "Save", timeoutMillis);
}
