# Web release gates

The production Kotlin/Wasm site is built into
`webApp/build/dist/wasmJs/productionExecutable` and published at
`/CloudbasePredictor/`. CI and the Pages deployment both apply the same release
gates from `config/web-release-gates.json`.

Run the checks after creating a production distribution:

```bash
BINARYEN_CORES=4 ./gradlew :webApp:wasmJsBrowserDistribution
node scripts/web/check-bundle.mjs
CHROME_BIN=/path/to/chrome node scripts/web/check-browser-release.mjs
npm ci
npx playwright install webkit
npm run check:web:webkit-input
```

`BINARYEN_CORES` is the number of `wasm-opt` threads, the same as in CI; without it
`wasm-opt` takes every core. It does not change the emitted artifact. On macOS use 1:
a thread has a stack of only 512 KB there, which a large module can overflow
(WebAssembly/binaryen#9158).

`check-browser-release.mjs` needs Node.js 24. Without arguments it is the full gate: all
scenarios of `scripts/web/scenarios/index.mjs`, in about 3 minutes on four
free cores. CI runs it in two shards on two runners. To work on one scenario:

```bash
node scripts/web/check-browser-release.mjs --list
node scripts/web/check-browser-release.mjs --only near-me
node scripts/web/check-browser-release.mjs --only panes,map-moves --jobs 1
```

- Each scenario runs in a process of its own with its own server, Chromium, page, storage
  and network mocks, so it depends on no other one and sets up the state it needs.
- As many run side by side as there are processors, at most 4; `--jobs N` or
  `WEB_GATE_JOBS=N` changes that. A scenario that measures time (`alone`) runs by itself.
- `--shard 1/2` runs the first of two parts, balanced by the `seconds` in `index.mjs`; together
  the parts are the full gate. For more shards in CI, extend `matrix.shard` of `web-verify.yml`.
- A failed check does not end its scenario, and a wait that runs out ends only its own.
  Every failure is listed at the end, with a picture of the page in
  `webApp/build/reports/release-gates/screenshots/`.
- A failed scenario runs once more after the others. When it then passes, the gate passes
  and names it as `FLAKY` with its first failure, in the output, in `browser.json` and in
  the job summary on GitHub. Treat it as a defect of the check or of the app.
- After 12 minutes the gate stops, reports the scenarios that did not run as failed and
  ends with code 1, before the job limit cuts off its report. It also stops its scenarios
  and their browsers on Ctrl+C and SIGTERM.
- The app reads the launch sites from the site of launch-sites, which the mocks answer from
  `scripts/launch-sites/fixtures/combined`; one of them is 120 m from the test favorite.
- The clock of every page starts at 10:00 today at the forecast location, or at the
  `startTime` of its scenario, and goes on from there (`lib/page-clock.mjs`); the mocks date their answers by it.

To add a scenario, write its function in `scripts/web/scenarios/` and add it to `index.mjs`
with the `seconds` it takes on a GitHub runner.

To check the gate itself on a busy machine, `WEB_GATE_CPU_THROTTLE=<rate>` (for
example `4`) makes Chromium slow the page down by that factor
(`Emulation.setCPUThrottlingRate`) in the scenarios marked `throttled`, most of which
resize the window. It is off by default and no workflow
sets it; to try it in CI, set it on the `Run browser release gates` step of
`web-verify.yml` in a commit of a branch of its own and start `CI` there with
`gh workflow run ci.yml --ref <branch>`.

`check-bundle.mjs` records the uncompressed and gzip-compressed distribution
size, prevents MapLibre from being linked into a script loaded directly by
`index.html`, and requires the privacy policy page. `check-browser-release.mjs` serves the production files with
gzip, starts headless Chromium at a mobile viewport, and uses the Chrome
DevTools Protocol (CDP) to measure startup and exercise the release build.
The job summary shows web startup and forecast-ready times when available.

Chromium uses a disposable profile with `--password-store=basic` so startup does
not depend on a desktop keyring. On a headless Linux host, opening the cookie
store otherwise stalled for about 25 seconds before the first localhost HTTP
request. The existing startup and forecast-ready budgets cover this regression;
they include the entire navigation and are not relaxed for environment delays.

The browser gate verifies:

- time until the Compose viewport is visible;
- a fully loaded forecast state with model, attribution, help, and favorite
  controls, rather than accepting a loading spinner, error, or unrelated
  canvas as success;
- the initial raw and compressed transfer before opening the map;
- a complete shareable forecast route and an accessible `Copy link` control
  in the dialog of the place that writes the exact current forecast URL to an instrumented clipboard;
- `Share all` in the list of favorites: `Copy link` writes the link of the
  favorites (`FavoritesShareLink`) to the clipboard and `Show QR code` shows its QR
  code in the same window; the page of such a link asks before it adds the places:
  it lists the new ones, all ticked, under the ones saved already, and takes the places
  out of the address; one place taken off and another one opened by its name shows that
  forecast without saving it, and Back brings the list with the same ticks; `Add selected`
  then adds only the ticked places, first in the list and in the order of the link, and a
  reload does not ask again; a link cut short says so and offers nothing to add;
- `Copy link` of one favorite and of all of them says `Link copied` only when the browser took
  the link, and tells when it refused;
- all four Thermic, Stüve, Wind, and Cloud controls, including their selected
  accessibility state and route state, plus each expected renderer's accessible
  drawing region, nonblank screenshot pixels across the chart, and a visual fingerprint distinct
  from the other three renderers;
- the Cloud chart starting with the sunshine row and its sun symbol at the top
  of the chart, with no controls over it;
- the DOM-hosted MapLibre adapter, its visibly sized real canvas,
  accessibility-tree layer and geolocation controls, and its lazy chunk after
  startup (by stable name when available, otherwise by a MapLibre content
  marker after minification);
- keyboard entry into the accessible manual-add form, saving the typed location
  with Enter as a favorite, selecting it by tapping its map marker, and
  `Show forecast` navigation;
- the help of all four views, each with its own title, opened with a real mouse
  click;
- one mouse-wheel notch zooming the altitude range of Thermic by one step, and
  leaving it alone on Cloud, which scrolls instead;
- the list of places that the place name opens: it leads to the favorites from a
  place that is not saved, while a forecast loads and after a failed one, and a click
  on another place there opens its forecast, which Back of the browser leaves again;
- the distance from the device: once the map has found it, the Favorites sheet of
  the map says how far each favorite is "from you" and offers "Nearest to me",
  which it does not before; the choice sorts the favorites by that distance under
  "By distance from you", and so does the list of places of the forecast that
  opens next on the same page, below the place of the forecast;
- the chips of the map on a 390 px phone: the search bar ends before the settings
  button, and under it Favorites, Recent and Launch sites fit whole, without a
  scrolling row;
- the search of the map at 390 and 1440 px, with a mock geocoder: the field is a
  labelled combobox that the focus alone does not open but a click does, its empty
  state says what it looks through, two letters find the favorite and a town, an
  Enter while an input method composes picks nothing, the back arrow closes the
  search by mouse and by touch and gives the chips back, a switch to another tab and
  back keeps it open, Tab and Shift+Tab out of the bar close it, also when the results
  scroll, and so does a press on the map beside the results, which picks no place; the
  clear button empties the field, the row the arrow chose stays chosen when the towns arrive, the arrow
  keys walk the results and Enter or a click on a row shows the place with its
  card; Escape closes the results, then empties the field; a text that matches
  nothing says so, and without a network or with a failing geocoder the favorites
  stay with a note about the towns;
- the recent places: the place of a link and one opened from the list of places are recorded,
  while a move of the map, going back and a reload leave them alone;
- the actions of the list of places: the "⋮" of a row opens open, rename, copy link and
  delete by mouse, by an accessibility click and by Enter once Tab has reached the
  button; renaming keeps one favorite under the new name, deleting asks first and
  removes only that favorite, and "Share all" opens the dialog that shares the
  favorites;
- the favorite editor: prefilled with the current name, renaming without losing
  or duplicating the favorite, the new name in the URL and after a reload,
  deleting only after a question, whose Cancel keeps the favorite and the typed
  name, and saving again;
- the map panel under the chart: the chart shrinks and ends above the open map,
  the crosshair is visible in screenshot pixels, favorites are labeled, a screen
  reader hears every point by its name, the attribution is shown, and an ignored
  short move is explained;
- the Favorites sheet that opens by itself over the start map, at 390x844 and
  1280x800: it is the list of places with every favorite by name, it changes the
  pixels above the map, `Close` and the name of a favorite take real mouse
  clicks, a click on the empty card keeps it, a click outside closes it without
  reaching the map, Escape closes it, the "⋮" of a row deletes only its favorite
  after the question and keeps the list open (a double tap on Delete and a click
  on the text of the question remove nothing), and the name opens the forecast;
- the Favorites sheet clicked through the accessibility tree, as a screen reader
  does: `Load forecast` loads the forecast of its favorite while the list stays
  open; `Close` closes it;
- the terrain heights: two places in one cell of the terrain grid share the request
  for its file, a place does not ask again after a reload, and flat land takes no
  request;
- a terrain file that does not load: the thermic chart has its mark and the message comes once,
  neither over a loading forecast, a click on the mark opens the help that names the missing terrain, a hidden tab does not ask
  again, and with the file the chart changes and mark and message go;
- a phone in landscape, 740x360, with twelve favorites: the favorite editor, the
  model list and the favorites list keep their buttons at full size on screen,
  they take real mouse clicks, and the favorites list shows the first favorite
  at once and scrolls to the last one;
- the landscape layout of phones, from 640x320 to 932x430: the chart gets the
  height, every control is whole and on screen, the controls move above the chart
  at 480 px of height, the rail gives way to the map button of the header below
  600 px of width, an open dialog and the loaded forecast survive turning the
  phone, the forecast is alone at first, the map that the rail opens beside it
  leaves a readable chart, the source of the forecast and every control in sight and is
  back after turning the phone twice, also the narrowest map keeps its controls apart and
  offers every layer, and Settings, About and the map with its manual form work
  beside the rail;
- the forecast and the map together, on the right at 1280x800 and below at 800x1280:
  dragging the border far into the map moves neither the map nor the forecast and
  asks for no data, an arrow key moves the border, resizing the window keeps the same
  map and the loaded forecast, each arrangement keeps its own border also after a
  reload, the forecast is the page: the rail names only Forecast as selected, and both
  panes have a close button (unlike on Android, where only the map has one), Map in the
  rail leaves the map beside it as it is, the closed map comes back from the rail,
  closing the forecast leaves the map and the browser's Back brings the forecast back,
  the only pane has no close button, beside a forecast without a place the map is the
  page and only that forecast closes, a
  border that goes away during its drag leaves the map and its place as they were, and
  a map opened by its address is still alone after the settings, a move of the map right
  after a load waits for its turn under a timer at the bottom left that takes no touches
  and tells the screen reader the seconds, and its forecast then loads by itself and once,
  a tap on the pin of the shown place during that wait takes it back and the map returns,
  a move loads also when the map pane, or on a phone the map panel, is closed during its
  wait and the panel opens again at that place, as well as when the window turns from one
  to the other, one step back leads
  from a map that was moved several times to the place before, and a map beside the
  forecast from 480 to 598 px wide, in English and Russian, and one of 260 px keep their
  controls apart and offer every layer in the menu of the layer button among the map
  buttons at the bottom right, which stays on the map;
- a place opened on a map that stands alone, at 1280x800, 800x1280 and 740x360 and with reduced
  motion: by a launch-site flag, an empty point, the list of favorites, the search, a link and
  "Forecast" in the rail after a move of the map, the forecast that takes its room from the map
  stays that of the place and the map stops there; a move of the user that interrupts the
  flight to the place loads the forecast where the map stops;
- the lowest and the narrowest map pane, 200 px high under the forecast and 214 px wide beside
  it, at the default font size of the browser and at 1.3 times that: no other control touches the close
  button of the map, also on a turned map and with the card of a launch site, the map
  buttons are whole on the map, the card's own close button is free, and a click on the close
  button closes it; there and in phone windows on their side every layer of the menu is whole on
  the map and can be chosen;
- an address of a forecast, edited or by Back, at 390x844 and 1280x800: it closes the Favorites,
  Recent and Launch sites sheets and the share dialog of the map, which stay closed on the
  next map; at 1280x800 also from one forecast to another;
- desktop and cramped windows, 1920x1080, 841x701 (the narrowest with the panes side
  by side) and 1001x479 (the lowest that is not short): the four rail items within
  80 px, the chart and then a map of at least 280 px apart, the forecast's controls
  whole inside its pane, a chart that gets the height and draws in every view, the
  rail highlighting the forecast alone with both panes closable, and at 1920x1080 the
  settings in two columns and About, each in a band of at most 1080 px in the middle,
  nothing cut; one picture of each window goes to `wide/` in the reports;
- the place name at 390x844 and beside the map at 1440x900: a name too long for its
  room shrinks and is drawn whole, it does not end in an ellipsis, and the ▾ after it
  tells that it opens the list of places;
- the forecast of a phone in portrait, 360x740 and 320x568: one star, a chart that
  gets the height, every control whole and on screen, help in the place row, the
  way to the map, whose Favorites chip, layer, location and add buttons, settings and
  card are whole on screen at 320x568, the settings, About and back with real mouse clicks, and the favorites in reach
  without a place, while the forecast loads and after it failed;
- a click on an empty place of the map at 360x740: the pin at that point, and one forecast
  request for exactly the coordinates that the card names; near the 180th meridian a favorite
  on each side of it, and a click behind it whose western longitude the card, the forecast and
  a reload keep;
- the map panel under the chart follows a finger, sent as real touch events in small steps, and opens again when
  the drag is interrupted;
- real touch events at 360x740: two fingers on Thermic change the stored altitude range both
  ways, a tap on Stüve leaves the values of that level below the axis, and a swipe moves the
  days without choosing one;
- a forecast of 14 days: every day in the accessibility tree, the chip of a late
  day in sight when a link opens it at 360x740, the name of the chart telling that
  day, at 1024x768 an ordinary mouse wheel over the days reaching the last one, and
  clicks on days changing the name of the chart and, where the days differ, its pixels;
- foehn near the Alps (`browser.foehn`, the invented pressure of `forecast-fixture.mjs`): the
  strip above the time axis of Thermic and Wind on a day with strong foehn, the marks of the
  days, the sheet with the pressure curve opened by a click on the strip and closed by Escape,
  no strip on a day without foehn, one request with the fixed points of the sector and no
  strip, mark or request at a place outside the region; the next request when a model run is due,
  not while the tab is hidden but once it is shown again;
- choosing another model on the forecast: one request for that model, its forecast in the
  chart, and its name on the button and in the address, also after a reload;
- the hour of Stüve: the arrow keys on the slider change the hour in the address, in the text
  and in the diagram, and a link with that hour draws the same diagram; the place opens again at that
  hour, another place at 12:00, and the hour of a link wins without being remembered;
- units and theme on the forecast itself: imperial units change the altitude axis and metric
  units bring it back, and the dark theme makes a light forecast dark from the header to the days, also after a reload;
- the project website, source code, privacy policy and feedback links of About opening their pages in a
  new tab, with the Russian chat for the Russian interface, and the privacy policy being
  part of the site;
- the license dialog of About: a blocked file of notices shows an error with Retry, and Retry
  shows the notices once the file is reachable;
- the place name as a heading around a button;
- going back in the browser: it closes the editor of the other place, and skips
  Settings and About once their own Back button has left them, while that button on
  settings opened by a link adds no entry and stays in the app;
- at 360x740: the CCL and 0 °C labels of Wind and the barbs and speeds of Stüve
  apart from each other, in pixels, and a point 150 m from a favorite keeping its
  name and star, with a save updating that favorite, while a place with a name of
  its own is saved beside it and its editor leads to the other favorites;
- the full map at 320x568: Retry after a failed map, also beside a short notice and
  after further tile errors, the error leaving once tiles load again, both credits
  clear of each other, named favorite pins, the close button of the selection card,
  no location request before it is allowed, and a dot following the position once it is;
- Near me, the location button, with the location of the browser refused (the "My location"
  card says to allow it in the site settings and offers Try again), asked for (the card shows
  the question while it is open, and offers Try again after the timeout when the question never
  ends), allowed without a fix (a wait that says after the timeout that no fix came) and a fix
  that comes then (the card with the coordinates, the map at the device, Escape closing first the
  layer menu, the add form or the Recent sheet over the card and only then the card, and "Show
  forecast" opening the forecast there);
- a favorite on the map opening as itself, from the flag it shares with a launch
  site and from its pin beside another favorite;
- the map without GPU compositing, in a second Chromium: the days start right below
  the map panel, and in the dark theme of an upright tablet the forecast above the map
  is drawn;
- saving a favorite, displaying it in Favorites, and retaining both the UI and
  durable storage after a page reload;
- the notice after the first saved favorite that says where favorites are stored:
  shown once, also after a reload, and replaced by "Changes not saved" after a failed save; its buttons on
  screen on phones, a phone in landscape and a desktop, by mouse and keyboard; the
  Android app opening in a new tab, and not offered on Apple devices;
- a favicon linked from `index.html` and published in the distribution;
- changing units, theme, map layer, startup behavior, forecast model, and
  launch sites, then observing their selected accessibility states again after
  a page reload;
- launch sites shown by default: no launch-site requests on the map once they
  are turned off, and same-origin snapshot tiles and markers once they are
  turned on again;
- the card of a launch site switching its French texts to their machine translations, with a mark on
  the closed and on the open card, and back; the choice kept after a reload, damaged storage giving the
  originals, the English translation in the German app and no button in the French one;
- the Launch sites and Recent chips of the map: the Launch sites sheet lists the
  nearest sites with an add star, their flags on the map carry the numbers of the
  rows, a row closes the sheet and shows the site with its card, and closing that
  card opens the sheet again; the forecast opened from that card makes the site
  the newest row of Recent, and Clear empties it; Escape closes either sheet
  right after a mouse click on its chip;
- with the forecast cache cleared and the network down, the forecast route
  showing the load error with Retry, and Retry loading the forecast once the
  network is back; without a tap it and the foehn load once when the browser has its network again,
  and the next return asks for nothing;
- a forecast saved three hours earlier, opened with the network down: it is
  shown with its age and as outdated, a refresh in vain says so, and a refresh
  succeeds once the network is back;
- choosing Deutsch translating the interface at once and after a reload;
- named navigation controls, unnamed interactive controls, and manual-add
  keyboard input in Chromium's accessibility tree;
- the page around the app: a loading screen while the module is on its way, also after an
  error of another script, a panel with `Reload` after a failed download of either module
  or an error of the app while starting, a message for a browser that cannot run the app,
  without downloading it, and no change to the page by an error after the start;
- links that name a day by `date=` or by the older `day=`: the right day, and a message with
  today for a day that is over and with the last day for one the forecast does not reach;
- a forecast and a working `Refresh` while IndexedDB does not answer: without a newer model
  run it reads the runs only, with one it downloads the forecast;
- the app and its address bar after the browser refused history calls, as Safari does
  after 100 of them in 10 seconds, also for a page that is left meanwhile and for moves of
  the map, which still share one entry;
- a double click on the map beside a forecast zooms in and does not choose its point, and
  a drag right after a tap there, with the mouse or a finger, wins over the tap;
- favorites beside one that cannot be read, with a message about it once, favorites saved
  and recent places opened in two tabs, and the message that a favorite was not stored;
- the days half an hour after midnight at the forecast location, while the browser is still
  on the day before: they start with the local today;
- "Today" in Favorites of a browser that is a day ahead of the place opens the forecast on
  that day;
- in every scenario, on its own page: uncaught exceptions, errors logged to the console,
  requests that the mocks do not expect, and any request to ParaglidingEarth. Of the two
  scenarios with a further page, `broken-favorites` checks the exceptions and requests of
  its second tab too; `startup-page` causes errors on its page and checks how it answers.

Forecast requests are fulfilled through CDP so the release gate does not depend
on Open-Meteo availability or mutable live data. Forecast responses use the
repository's recorded Brauneck test day (`app/src/fixtures/simulated/`) with its dates moved to today,
repeated for each day that the request asks for. This keeps the test focused on
production Kotlin/Wasm networking, presentation, navigation, and persistence
code while remaining deterministic. The production application does not contain
or use these mocks.

The maps are mocked the same way, and a request to any other host fails the gate: an
outage of a map provider cannot stop a deploy.

The CDP interceptor validates request method, endpoint, coordinates, selected
model, forecast horizon, and pressure-level variables before serving a fixture.
It therefore fails if the production client silently calls the wrong Open-Meteo
contract instead of merely returning a fixture for any request on the host.

The accessible name of each chart is the summary of the shown day; its last
sentence differs per view and identifies the renderer. The gate crops that
surface from a real Chromium screenshot, verifies that the crop has a visible
size, color variation, and drawn edges, then compares a coarse visual
fingerprint with every other mode. Together with that sentence, this fails for a
blank surface, a stale renderer, or a route that displays the wrong chart
without relying on brittle golden-image matching.

Compose Multiplatform 1.11 currently exposes some selectable canvas controls as
accessibility buttons without a native checked property. Those controls include
an explicit `selected` or `not selected` accessible state in their name, and the
gate accepts that state only when Chrome does not expose `checked`, `selected`,
or `pressed` directly.

The browser shows HTML elements (the maps, native inputs) above the canvas on
which Compose draws. A dialog hidden by a map is still in the accessibility
tree, and `element.click()` still activates it. Checks of anything that shares
the screen with a map therefore use screenshot pixels and `clickControlWithMouse`,
which presses whatever is on top at the control's place.

All release gates write machine-readable reports under
`webApp/build/reports/release-gates/`. CI uploads the reports even when a gate
fails, each job as an artifact of its own (`<reports-artifact>-bundle`, `-tests`,
`-browser-1`, `-browser-2`, `-webkit`).

## Assert transitions, not states

A browser gate must never wait on one condition and then assert a different one.
The app renders through Kotlin and Compose, so a DOM side effect — a hidden form,
a native input's value — lands *before* the Kotlin state it stands for. Waiting on
the DOM proxy and then reading the Kotlin result races that pipeline.

This is not hypothetical. An earlier revision of the WebKit gate tapped a search
result, waited for the map selection card to become visible, then read its label.
A deep link had *already* opened that card, so the wait returned immediately and
the read raced the state update. The check passed or failed depending on how
loaded the runner was, and because the flake landed in the deploy workflow it
skipped the Pages deploy without turning any commit red. On the surviving
manual-add path the same window is measurably open: the form hides 1–48 ms before
the favorite reaches `localStorage`.

So, in every gate:

- prove the value is **absent** before the action, so the assertion cannot be
  vacuously satisfied by pre-existing state (a deep link, a previous run, a
  restored session);
- perform the action;
- poll **the same value you assert** until it appears, rather than polling a
  proxy and then reading.

`checkEventually` in `lib/checks.mjs` and in `check-webkit-input.mjs` is that pattern. It still fails a
genuine regression — with the stale value in the report — but it no longer fails
a slow machine.

The same holds for the layout. After a window resize, a dragged border or a new pane
the app lays out again in its own time, so `check-browser-release.mjs` waits for the
page to report the new window size and then for readings that three times in a row,
a quarter of a second apart, agree (`resizeWindow`, `settledReading`), for at most
8 seconds, and never less than the 700 ms it used to sleep; the check that follows
still decides. The reading is the DOM layout (window size and element boxes, the
accessibility nodes of Compose included), not the pixels on the canvas. Compose also
replaces the DOM node of a control when it lays out again, so a bounds read looks the
control up again, by its exact role and name, when its node is gone (`findBounds`); a
control that is not there at all counts as missing after 2 seconds. The gate prints
how many such waits it made, their total and longest time, and how many still saw the
layout move.

The focused WebKit input gate runs the same production distribution with
Playwright's `iPhone 15` Mobile Safari device profile. It opens a forecast link with the
recorded forecast and taps through the four views: each chart is absent before the tap,
then alone on the page, not blank below the buttons that lie over it, and different from
the chart before. There are no golden images. The gate then opens the map's
manual-add form, touch-focuses its native name and coordinate fields, enters
text through WebKit keyboard events, saves, and requires the typed location to
be parsed and written to durable favorite storage. The storage notice that follows
must not offer the Android app there.
It also fails on uncaught page errors or a WebKit page crash and writes
`webkit-input.json` beside the Chromium report. On Linux, install browser and
system dependencies with `npx playwright install --with-deps webkit`, or run the gate in
the image that CI uses, `mcr.microsoft.com/playwright:v<version>-noble`. Pull requests,
deploys and releases run this gate on Linux so they never wait for the macOS runner
pool. There it runs in that image, with the Playwright version of `package-lock.json`, so
a slow Ubuntu mirror cannot use up the job limit. `webkit-macos.yml` runs it once a day on
macOS, the closest automated approximation of shipping Safari (see [ci.md](ci.md)). Both
are WebKit engine and Mobile Safari device emulation,
not a physical-iPhone or App Store Safari test.

The budgets intentionally leave limited headroom over the Compose/Skiko
baseline. A budget increase must include the old and new JSON reports in the
pull-request rationale. Optimize or lazy-load regressions before raising a
budget. The browser measurement is a deterministic CI comparison on localhost;
it is not a claim about real-user network latency.

The gate does not replace separate live backend tests (real Open-Meteo API), golden-image visual
regression review, geolocation permission tests, or live map-tile/provider
monitoring. It proves that the production MapLibre module is deferred and can
mount a real map canvas, but intentionally does not compare map pixels or
require a third-party tile response.

The `launchSiteData` limits in `config/web-release-gates.json` leave about half as much
again over the live dataset of 2026-12 (17 MB, largest tile 515 kB).

For an explicit developer-side check of the pixels composited on screen, run:

```bash
npm run check:web:visual
npm run check:web:visual -- --url https://cloudbasepredictor.github.io/CloudbasePredictor/
```

This non-CI check automatically starts Xvfb when no display is available, uses
headful Chromium with Mesa software WebGL, and captures the X root with
ImageMagick. It checks both a 1280x900 desktop viewport and a 390x844 touch
viewport. For each profile it requires visible MapLibre geometry and nonblank
pixels in a crop taken from the composited X screen, rather than from the WebGL
backbuffer or Playwright's page screenshot. Full-screen captures, map crops,
pixel metrics, browser errors, and request failures are written under
`webApp/build/reports/visual-check/`.

The command requires `xvfb-run`, ImageMagick's `import` and `convert`, a working
Playwright Chromium installation, and software OpenGL such as Mesa llvmpipe.

## Did the build actually ship?

Every gate above answers *is this build good?*. None answer *did that build reach
production?* — and that gap is how a broken deploy stays invisible. When a release
gate fails inside `web-deploy.yml`, the Deploy job is **skipped**, not failed:
GitHub Pages keeps serving the previous build while the same commit still shows a
green `CI` check. The site has silently fallen behind this way before.

`:webApp` therefore emits `build-info.json` (schema version, app version, and the
built commit) into the distribution, and `check-deployed-freshness.mjs` compares
the commit the live site reports against the default branch:

```bash
node scripts/web/check-deployed-freshness.mjs
SITE_URL=http://127.0.0.1:8080 GRACE_MINUTES=90 node scripts/web/check-deployed-freshness.mjs
```

`web-freshness.yml` runs it every six hours. The check is deliberately
outcome-based: it does not care *why* the site is stale — a failed gate, a skipped
deploy, a broken cron, a Pages outage — so it also catches failure modes nobody
predicted. It allows a grace window (default 90 minutes) so an in-flight deploy is
not reported as a stale site.

## Where the launch sites come from

Both apps read format 2 of [launch-sites](https://github.com/open-paragliding/launch-sites),
the launches of ParaglidingEarth, FFVL and HPGT flysteder in one set, straight from
`https://open-paragliding.github.io/launch-sites/v2/combined-by-sa/`, with
`https://openlaunches.org/v2/combined-by-sa/` as a fallback. Both apps verify the manifest's
Ed25519 signature and the SHA-256 of every tile, name file and translation document they read.
A browser without Ed25519 can use the GitHub Pages manifest when the app is served from
`https://cloudbasepredictor.github.io`: both sites belong to this project.
When neither address has a file matching the manifest, a hash mismatch lets the next
viewport or search load recheck the manifest five minutes after the last manifest request.
The apps try GitHub Pages first again after ten minutes on the fallback address.
The Android app ships the same launches and their English translations for use without network (see
[Launch sites in the APK](../README.md#launch-sites-in-the-apk)). New data there needs no deploy here.
The landing places of the set are neither loaded nor shipped.
After the map has loaded launch tiles, it loads the translations for the user's language when
published, and English. It requests all files listed for the sources of the launch set. Android
keeps verified files on disk and reuses matching bundled files. The browser keeps them for the session.
When no current translation is available in the user's language or English, the opened card can show
a labeled translation of an earlier version below the current original, except for rules and warnings.

The gates serve the same mock snapshot from both addresses and accept its dummy signature
through a WebCrypto override on gate pages. SHA-256 checks run on the mock files.

The site of this repository goes on publishing format 1, which only versions of the Android app
up to 1.12.1 read. The rest of this section is about that copy.

The data and the script that builds its files are in the public repository
[launch-sites](https://github.com/open-paragliding/launch-sites), which also asks the
source, ParaglidingEarth, for new data. Nothing here does. Every deploy runs

```bash
node scripts/launch-sites/build-snapshot.mjs \
  --published-url https://cloudbasepredictor.github.io/CloudbasePredictor/data/launch-sites \
  --output webApp/src/wasmJsMain/resources/data/launch-sites
```

It checks out the newest commit of launch-sites, builds its format 1 and publishes that
under `data/launch-sites/`, with the commit in `source.txt`. It refuses a commit when
`verify-snapshot.mjs` finds fewer than 8,000 sites, a wrong size, hash or number of sites,
an id twice or a site outside its tile, and when the site already serves newer data, or
other data of the same date. So that a change here never waits for launch-sites, the deploy
then warns and builds the commit named in the `source.txt` of the site. It fails only when
that is not possible either. A deploy with a commit of your choice, which must be on master:

```bash
gh workflow run web-deploy.yml --ref master -f launch-sites-ref=<commit>
```

New data reaches this copy with the next deploy; nothing starts one for it. A deploy refuses
older data and other data of the same date, so launch-sites must raise `generatedAt` with every
change, also with the revert of a bad import.

Installed versions of the Android app read the published `data/launch-sites/` manifest and
tiles at runtime, so the path and the
manifest format (`schemaVersion` 1, tile `sha256`) are a contract with installed apps.
They use a stored name index only when `generatedAt` is newer than that of their own copy,
so it must grow with every change of the data.

The snapshot also holds `names.tsv`, the name index that their search reads offline:
one tab-separated row per named site (id, latitude, longitude, country code,
name), listed in the manifest as `nameIndex` with its size, SHA-256 and row count.
Its header lines repeat the manifest `source` (ParaglidingEarth, CC BY-SA 3.0),
so the file keeps its attribution on its own.

## Failures open an issue

A failed gate skips the publish job instead of failing it, and a failed
scheduled run is visible only on the Actions tab. The deploy, the freshness check and the release workflow therefore report through
`.github/actions/ci-alert`: the first failing run opens one issue labelled
`ci-alert`, later failures refresh its text without adding comments, and the
next successful run closes it. Cancelled runs leave issues unchanged.

The issue of the freshness check is `Deployed web site is behind the default branch`: the live
commit differs beyond the grace window, or build metadata is unavailable or unreadable.

When only the publish job failed, "Re-run failed jobs" is enough: each attempt uploads
the verified files under its own artifact name.

## Scheduled workflows and repository inactivity

GitHub disables every workflow that has a `schedule` trigger after 60 days
without repository activity, and a disabled workflow does not run for pushes
either. Both the deploy and the freshness check were switched off this way,
which would have left the next merge undeployed and unreported.

- `web-deploy.yml` has no `schedule` trigger, so GitHub never disables it.
- On every push to the default branch the deploy enables `web-freshness.yml`, `periodic.yml`,
  `webkit-macos.yml`, `open-meteo-check.yml` and `codeql.yml` again. Repository activity
  is exactly what ends the inactivity, so this is when they should resume.
- Do not add a keep-alive that fakes activity: it defeats a GitHub limit and is
  not needed. In a quiet repository only the scheduled checks pause.

To switch a workflow back on by hand:

```bash
gh workflow enable web-freshness.yml
gh workflow enable periodic.yml
gh workflow enable webkit-macos.yml
gh workflow enable open-meteo-check.yml
gh workflow enable codeql.yml
gh workflow run web-deploy.yml --ref master   # deploy now
```

## One definition of the gates

`ci.yml` (job `Web`), `webkit-macos.yml`, `web-deploy.yml`, and `release.yml` all call
`web-verify.yml` (`workflow_call`) rather than keeping their own copy of the
steps. They used to keep copies, and the copies drifted: `release.yml` never grew
the launch-site snapshot step, so the next tag would have failed its browser gate
on a missing dataset — a breakage nobody could see, because `release.yml` only
runs on tags.

The callers differ only in inputs:

| Workflow | Launch sites | Publishes |
| --- | --- | --- |
| `ci.yml`, `webkit-macos.yml` | committed sample | nothing |
| `web-deploy.yml` | newest commit of launch-sites, or `launch-sites-ref` | GitHub Pages |
| `release.yml` | committed sample | nothing (APK/AAB only; the result does not block them) |

Note that `env` does **not** propagate from a calling workflow into a reusable
one, so `BINARYEN_CORES` is set inside `web-verify.yml`.
