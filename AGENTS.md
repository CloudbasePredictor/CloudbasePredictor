Use only English for documentation and commands in the code.

Private overlay:
- An operator may keep private rules, task plans and notes in `private/`, a separate repository ignored here. If `./private/AGENTS.md` exists, read it after this file and follow it as well.
- Change and sync `private/` as the shared [private-sync](https://github.com/Dmitry-Borodin/dev-flow/blob/master/skills/private-sync/SKILL.md) skill says.

For every file that defines `@Composable` UI, add at least one `@Preview` function at the end of that same file with realistic example input.

Keep preview sample data for UI models in a dedicated preview data layer (for example `ui/preview/PreviewData.kt` or feature-level `PreviewData.kt`) and reuse it from previews instead of hardcoding values inline.

A pull request that changes the UI or rendered output shows before and after screenshots of the affected views side by side, following dev-flow `pr-media.md` (images committed to a `pr-assets/<branch>` branch and linked by commit SHA); capture them on an emulator from release builds of the base and of the head.

Manual test commands (agent and user):

Regular verification groups:

Unit tests (JVM, no device needed):
- `./gradlew :app:testDebugUnitTest --rerun`

Instrumentation tests (require running emulator/device):
- `./gradlew :app:connectedInstrumentationTest --rerun`

Compile-check instrumentation tests without running:
- `./gradlew :app:compileDebugAndroidTestKotlin`

Where a UI test belongs (details in `docs/ci.md`, "Screen tests on the host"):
- `app/src/sharedTest`: a new test of a single screen or view, also with its view model and an in-memory database. It runs with the unit tests and again in the instrumented suite.
- `app/src/androidTest`: only what needs a device: the real map, permissions, system bars, the keyboard, system gestures, database files (damage, row size), the whole app.

Recommended regular order:
- unit tests
- `compileDebugAndroidTestKotlin` when Android or shared test sources changed or need a compile-only check
- instrumentation tests

CI checks for a branch (details in `docs/ci.md`):
- Every push to a pull request runs `CI`: unit tests, lint, androidTest compilation, release rehearsal, F-Droid scanner, web tests and gates. Emulator suites do not run there.
- Extended checks run every four hours on `master` when it has a new commit and on demand on any pushed branch via `periodic.yml`. Check ids: `instrumented`, `instrumented-16kb`, `screenshots`, `design-screenshots`, `release-smoke`, `fdroid`, `codeql-kotlin`; `live-backend`, `web-speed` and `android-speed` only when named.
- While developing and before marking a PR ready, dispatch the ids the change can break, e.g. app code or androidTest changes: `instrumented`; rendered output: `screenshots`, `design-screenshots`; dependencies, build or R8 rules: `fdroid`, `instrumented-16kb`, `release-smoke`; a release pull request: `release-smoke`, `instrumented` and `fdroid` on its head commit, and `web-speed` and `android-speed` against the previous release (RELEASE.md):
  `gh workflow run periodic.yml --ref <branch> -f checks="instrumented screenshots"`
- Target classes or methods: `-f checks=<lane> -f tests="<Class>[#method],..."`, naming only the lanes that hold those classes.
- Everything except the checks that must be named: `gh workflow run periodic.yml --ref <branch>`.
- Dispatch only while `gh run list --status queued` is empty (shared runner pool). Results: `gh run list --workflow periodic.yml --branch <branch>`, `gh run view <id> --log-failed`, `gh run download <id>`; link the run in the PR.

Manual / non-regular groups:

Live backend tests (real Open-Meteo API; require running emulator/device AND real network):
- `./gradlew :app:connectedLiveBackendTest`
- Do not run as part of regular verification. Use when explicitly requested or when real backend coverage is required. Open-Meteo provides its API for free; keep live backend test runs to targeted manual checks.
- CI never runs live backend tests on its own (not on pull requests, the periodic schedule or `ci-probe/**` pushes). The one exception to live requests: `open-meteo-check.yml` sends one forecast request a day (`docs/ci.md`). To run the tests on GitHub:
  `gh workflow run periodic.yml --ref <branch> -f checks=live-backend`

Screenshot capture (require running emulator/device, uses simulated data):
- Capture all screens:
  `./gradlew :app:connectedScreenshotTest`
- The large-window set of the real app shell (phone on its side, foldable, tablet) is `com.cloudbasepredictor.screenshot.LargeScreenScreenshotCaptureTest`; the `screenshots` CI check also writes a contact sheet with the differences to the last `master` run (`docs/ci.md`).
- Capture a single screen (e.g. Stüve):
  `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.cloudbasepredictor.screenshot.ScreenshotCaptureTest#captureStuveForecast`
- Pull screenshots from device to local folder:
  `adb pull /sdcard/Pictures/CloudbaseScreenshots/ app/screenshots/`
- Screenshots are saved to `app/screenshots/` which is gitignored.
- After pulling, the agent can view screenshots via the `view_image` tool to iterate on UI changes.
- Do not run as part of regular verification. Use for visual/UI checks when explicitly requested or when screenshots are needed to validate rendering.
