import { dateAfter, dayLabel, findChart, firstShownDay, forecastUrl, openWithFavorites } from "../lib/app.mjs";
import { check } from "../lib/checks.mjs";
import { MOCK_LOCATION, config } from "../lib/config.mjs";
import { waitForAccessibility, waitForExpression } from "../lib/page.mjs";
import { runtimeExceptions } from "../lib/run-state.mjs";

// Links to a certain day, also one that is over and one that the forecast does not reach.
export async function exerciseDayLinks(client, appUrl, apiMocks) {
  const timeout = config.browser.interactionTimeoutMillis;
  const url = forecastUrl(appUrl, MOCK_LOCATION, "thermic");
  const { rendererName } = config.browser.forecastModes.find(({ routeValue }) => routeValue === "thermic");
  const hasText = (nodes, text) => nodes.some((node) => node.name.includes(text));
  apiMocks.repeatsDay = true;
  const links = {};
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
    const today = apiMocks.today;
    const day = link(today);
    await openWithFavorites(client, url.replace("day=0", day), { width: 390, height: 844 });
    let address;
    const nodes = await waitForAccessibility(
      client,
      (nodes) => {
        const first = firstShownDay(nodes, apiMocks.today);
        if (first === undefined || first < today) return false;
        const date = shown(today, first);
        address = date === first ? "day=0" : `date=${date}`;
        return findChart(nodes, rendererName)?.name.startsWith(date === first ? "Today in " : `${dayLabel(date)} in `) &&
          (!message || hasText(nodes, message(today)));
      },
      config.browser.forecastReadyTimeoutMillis,
      `link with ${day}`,
    );
    await waitForExpression(client, `location.hash.includes(${JSON.stringify(address)})`, timeout, `address of ${day}`);
    links[day] = findChart(nodes, rendererName).name;
    const isTold = hasText(nodes, "Showing");
    check(`a link with ${day} shows the right day`, isTold === (message !== undefined), JSON.stringify(links[day]));
  }

  check("unusual states have no uncaught errors", runtimeExceptions.length === 0, runtimeExceptions.join("; "));
  check("unusual states have no mock failures", apiMocks.failures.length === 0, apiMocks.failures.join("; "));
  return links;
}
