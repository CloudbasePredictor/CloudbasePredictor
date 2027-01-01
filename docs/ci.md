# CI

How the GitHub Actions workflows check this repository, how to run the same checks locally, and
which repository settings they rely on.

## Pull requests: `CI` (`.github/workflows/ci.yml`)

Runs for every pull request, for pushes to `master` and `release/**`, and on demand. A new push to a
pull request cancels its unfinished run.

| Job | What it checks |
|---|---|
| `Repository` | forbidden files, the 1.5 MiB file limit and no JVM toolchain request in the Gradle build (`scripts/ci/check-repo.sh`); the database schemas of releases (`scripts/ci/check-schemas.sh`); secrets in the whole history and the tree (`scripts/ci/check-secrets.sh`, gitleaks); workflows and shell scripts (`scripts/ci/lint-workflows.sh`: actionlint, zizmor, shellcheck); release version consistency; a report of the texts that only the Android or only the web catalog has (`scripts/i18n/compare-catalogs.mjs`, listed in the job summary, never failing for a difference) |
| `Android` | `android-verify.yml`: detekt, Android Lint (`lintDebug`, `lintRelease`), unit tests (the screen tests of `app/src/sharedTest` among them), engine tests (JVM, Android host, Wasm), androidTest compilation, and a release rehearsal: the minified APK and app bundle signed with a throwaway key by the script of the release (`scripts/release/sign.sh`), signature check, R8 mapping, 16 KB page alignment (`scripts/android/check-16kb.sh`) and the release permission snapshot (`scripts/android/check-permissions.sh`) |
| `Web` | `web-verify.yml`, side by side: `tests` (the tests of the repository scripts (`npm test`), shared tests (JVM, Android host, browser Wasm), web tests, static analysis) and `build` (the production bundle); after `build`, on its artifact, the browser release gate in two shards and the mobile WebKit input gate (Linux, in the official Playwright image of the locked version) |
| `F-Droid scanner` | `fdroid-scan.yml`: F-Droid's `fdroid scanner` over the committed source (`scripts/ci/fdroid-scan.sh`), which refuses non-free dependencies, bundled binaries and archives. It downloads fdroidserver from PyPI and the current signatures from GitLab Pages (three attempts); when a download fails the job fails without a scan, so re-run it. F-Droid's build is not part of it: see `fdroid` below |
| `Dependency review` | pull requests only: fails when the change adds a dependency with a known vulnerability of moderate or higher severity |
| `Required checks` | passes only when every job above passed (`Dependency review` may be skipped outside pull requests); the only status check the `master` ruleset requires |

To add a gate, add its job to `ci.yml` and to the `needs` of `Required checks`. The ruleset needs no
change.

The common tests of `engine` and `shared` run on every target: the JVM, the Android host
(`withHostTest {}`, against the code of `androidMain`) and Wasm. Three tests of `shared` hold what the
browser does, where a failed fetch is an `Error`; Android reports every `Error` as a defect
(`FatalErrors.android.kt`), so `shared/build.gradle.kts` leaves them out on the Android host.

`CodeQL` (`codeql.yml`) analyses the workflows and the JavaScript tooling for every pull request and
weekly. Its results go to the Security tab; it is not part of `Required checks`.

## Static analysis baselines

A `detekt-baseline.xml` of a module and `app/lint-baseline.xml` hold the findings that somebody accepted.
In a pull request the `Repository` job (`scripts/ci/check-baselines.mjs`) fails when a baseline has an entry
that the base branch does not have, also when another entry left. Fix the finding; to accept it, write a line
of its own in the message of any commit of the branch (an empty commit will do), with the file, the number of
its new entries and the reason:

```text
Baseline-growth: app/detekt-baseline.xml 2 the parser reads better in one function
```

- The number must be the one the job reports for the whole branch, so a line does not cover later entries.
- A function that was renamed, code that moved to another module and a baseline that moved count as new.
- Pushes to `master` are not checked: the pull request was.

After a fix or a change of the rules, generate the baselines again. Deleting them first leaves nothing of the
old ones behind. The check reads committed files only:

```bash
rm app/detekt-baseline.xml app/lint-baseline.xml engine/detekt-baseline.xml \
  shared/detekt-baseline.xml webApp/detekt-baseline.xml
./gradlew :app:detektBaseline :engine:detektBaseline :shared:detektBaseline :webApp:detektBaseline
./gradlew :app:updateLintBaseline
git commit -am "Generate the baselines again"
node scripts/ci/check-baselines.mjs origin/master
```

## Periodic checks (`.github/workflows/periodic.yml`)

Runs on `master` every four hours and is skipped when the head commit already passed a scheduled
run, or failed one in the last 24 hours, so it checks only new commits and retries a red one once a
day. A failed
scheduled run opens the issue `Periodic checks are failing`; the next passing run closes it.

| Check id | What it runs |
|---|---|
| `instrumented` | the instrumented suite (`:app:connectedInstrumentationTest`) on an API 34 emulator. `LargeScreenLayoutTest` renders the real app shell in the windows of phones on their side, foldables, tablets and a split screen (`testutil/LargeWindow.kt`) with `DeviceConfigurationOverride.WindowSize`, the device turned to the window's orientation, and checks the layout the window asks for: the rail, the panes, the controls inside their pane, the chart height, the place name and the system bars |
| `instrumented-16kb` | the same suite on an API 36 emulator with 16 KB memory pages |
| `live-backend` | manual only: live backend tests (real Open-Meteo API), `:app:connectedLiveBackendTest` |
| `screenshots` | `:app:connectedScreenshotTest`: the phone screens and, in `LargeScreenScreenshotCaptureTest`, the real app shell in a phone on its side, a foldable and a tablet both ways (the panes in every view, each pane alone, Settings and About), named `<screen>__<window>.png`; the images are uploaded as the `screenshots` artifact. A report compares them with the newest `master` run that has the same artifact (`scripts/ci/screenshot-baseline.sh`, `scripts/ci/compare-screenshots.mjs`): the job summary lists every image that is not byte-identical, and the `screenshots-report` artifact holds a contact sheet (`index.html`) grouped by window with before, after and the difference. The one image with the real map, `map_selected_point.png`, is shown but not compared, since its tiles arrive at different times. The report never fails the job |
| `design-screenshots` | `:app:connectedDesignSystemScreenshotTest`, the broad design-system set; uploaded as the `design-screenshots` artifact, with the same report as `design-screenshots-report` |
| `release-smoke` | the minified release APK, built as the release rehearsal builds it and signed with a throwaway key, installed on an API 34 emulator and walked through by `scripts/ci/release-smoke.sh`: map, Settings (simulated data), a favorite added by coordinates and every forecast view. Fails when the app dies, logs a linkage error, or a forecast view does not load (the release build strips logging and the forecast screen catches a missing serializer into its error state), which is how an R8 break shows. Then the update check (below) installs it over earlier releases and restores backups into it. Screenshots, logs and the R8 mapping are uploaded as `release-smoke-reports`. Required before a release tag (`RELEASE.md`, step 4); ignores `tests` |
| `fdroid` | the F-Droid scanner of every pull request (`fdroid-scan.yml`) again, with the signatures of the day, and F-Droid's `fdroid build` of this commit (`scripts/ci/fdroid-build.sh`, see below). Required before a release tag (`RELEASE.md`, step 4) |
| `codeql-kotlin` | CodeQL `java-kotlin` analysis of a debug build |
| `web-speed` | manual only: compares the speed of two versions of the web app, see [Speed](#speed) |
| `android-speed` | manual only: compares the cold start of two versions of the Android app, see [Speed](#speed) |

The release smoke job summary shows the Android start time from `am start -W` when available.

The update check of `release-smoke` (`scripts/ci/update-check.sh`) proves that an update keeps saved data:

- `scripts/ci/earlier-releases.mjs` picks the newest release up to the candidate's version, the newest one
  with an older database schema and one several releases back, downloads their published APKs and signs
  them with the key of the run. It fails when the newest one has no usable APK; for the other two the next
  older release takes the place of one without.
- Each one is filled through its own screens: two favorites, theme, units, map layer, "Start with favorites"
  off, weather model and a downloaded forecast. After the update the favorites and settings must be there,
  and the saved forecast must show with the network off in every view. Releases before 1.10.0 had an
  encrypted database, which the app deletes: from those the favorites and settings must survive, not the
  saved forecast.
- It also makes real backups with the system's backup manager and its local test transport
  (`scripts/ci/backup-device.sh`): one of each earlier release before its update and, of the candidate, one as to
  the cloud and one as to a new phone. After each, the app is uninstalled, the candidate is installed, the
  system restores by itself, and the first start without network must show the favorites, theme, units, map
  layer and "Start with favorites". The candidate's own backups must also restore the weather model and
  the choices to hide launch sites and foehn in the Alps. Unit tests cover the two chart heights because
  the scripted UI walk cannot reliably set or read a pinch zoom. The saved forecast stays outside the backup.
  A backup to a cloud without client-side encryption must be refused. Not covered: Google's own transport and the
  rules for Android 11 and older (`res/xml/backup_rules.xml`), since the emulator runs Android 14; a unit
  test checks that those hold only the right file. The backup settings of the emulator are put back at the end.
- `update-check.sh` is for a disposable emulator: it removes the app and empties the local backup transport.
- Only real data is saved, so `scripts/ci/open-meteo-stand-in.mjs` answers for Open-Meteo with the bundled
  recording, moved to today. It is the HTTP proxy of an emulator without network and refuses every other
  host. A CA made for the run is added to the emulator's trust store and removed at the end; if the check
  reports that something was not undone, reboot the emulator. `scripts/ci/stand-in-device.sh` holds this
  part; the store pictures use it too (`docs/store/README.md`).
- When a screen changes, add its new label to the table at the top of `update-check.sh` and keep the old one.

Changes of the database are checked in every pull request, so that no phone loses its saved data in silence:

- `DatabaseMigrationTest` (`app/src/sharedTest`) makes a database of every earlier version from the exported
  schemas in `app/schemas`, with a row in each table, and opens it as the app does. A version without a
  migration fails it. The versions come from the database itself.
- `scripts/ci/check-schemas.sh` fails when a schema that the newest release has was changed or deleted: raise
  the version and add a migration instead.
- The `Unit Tests` job fails when the build exports a schema that is not committed.

When tests fail, the job summary lists them with the first line of their message
(`scripts/ci/failed-tests.mjs`, from the result XML).

Emulator checks do not run for pull requests. To check a change on a branch, start selected
checks and, optionally, a test filter for the emulator checks (the runner's `class` argument:
`Class`, `Class#method`, comma-separated), which replaces each check's own test selection:

```bash
gh workflow run periodic.yml --ref <branch> -f checks="instrumented" \
  -f tests="com.cloudbasepredictor.ui.screens.map.MapGesturesTest"
gh workflow run periodic.yml --ref <branch> -f checks="screenshots" \
  -f tests="com.cloudbasepredictor.screenshot.ScreenshotCaptureTest#captureStuveForecast"
gh workflow run periodic.yml --ref <branch>            # every check except the manual ones
gh workflow run periodic.yml --ref <branch> -f checks="live-backend"   # real Open-Meteo API, manual only
```

The main user journey on Android, from Settings through adding a favorite to every forecast view
and removing the favorite, is `com.cloudbasepredictor.MainUserJourneyInstrumentedTest`; it runs the
real app with the bundled simulated forecast, so it needs no network. Run it alone with
`-f checks="instrumented" -f tests="com.cloudbasepredictor.MainUserJourneyInstrumentedTest"`. The
web journeys run in the browser release gate of every pull request (see `docs/web-release-gates.md`).

Live backend tests (real Open-Meteo API) load a service that Open-Meteo provides for free, and its
slow or incomplete answers can fail them without any code change. Run them only for a targeted manual
check: they never run on the schedule, in the default selection or on a `ci-probe` push, only when
`live-backend` is named in `checks`. The only live forecast request CI sends on its own is the daily one of
[Open-Meteo answers](#open-meteo-answers-githubworkflowsopen-meteo-checkyml).

The run is listed as `Periodic checks: <checks> (<tests>)`. Find and follow it with
`gh run list --workflow periodic.yml --branch <branch>` and `gh run watch <id> --interval 120`;
`gh run view <id> --log-failed` shows the failing steps and `gh run download <id>` fetches the
screenshots and test reports. The workflow must exist on the default
branch before it can be started this way; before that, push the branch to `ci-probe/<name>`, which
runs every check except the manual ones (`git push origin HEAD:ci-probe/<name>`).

### Speed

`web-speed` and `android-speed` tell whether a version is slower than another one. Each builds both and runs them in
turns (A-B-B-A) on one runner.

- `web-speed` (`scripts/web/measure-speed.mjs`) uses the mocks of the browser gate and a fresh browser for each run:
  the start to a usable map, opening a forecast and switching to each chart view, at normal CPU speed and slowed
  4 times. The view times include the animation of the switch, so a small change of the drawing alone hardly shows.
- `android-speed` (`scripts/android/measure-speed.mjs`) measures the cold start of the minified release APK on an API 34
  emulator without network: `TotalTime` of `am start -W`, up to the first frame and not to the loaded map. Each turn
  installs the APK anew, compiles it as a whole (`cmd package compile -m speed`), starts it twice unmeasured and takes
  the median of five starts after a force-stop. The effect of the baseline profile is therefore not measured.

```bash
gh workflow run periodic.yml --ref <branch> -f checks=web-speed                       # against the merge base with master
gh workflow run periodic.yml --ref <branch> -f checks=android-speed -f base=v1.12.1   # against a branch, tag or commit
gh workflow run periodic.yml --ref <branch> -f checks=web-speed -f speed-delay=500    # test: must warn
```

On `master` the base is the latest release. The job summary has the table, the artifact `<check>-samples` every
single time. A warning means that the metric was slower by at least the limits in `scripts/ci/speed-comparison.mjs`
in most pairs, and again in a second round of new pairs. "Not confirmed" means that the second round did not show it:
ignore it. A slowdown never fails the job; a failed job could not measure, for example because the base lacks a
control that the script uses. Repeat a surprising warning before looking for its cause.

`speed-delay` tests the comparison and the warning without a change of the app: the page is blocked at the end of every
step, the process of the Android app is stopped for that time at its start.

Locally, with `CHROME_BIN` set or an emulator running (the app on it is uninstalled):

```bash
node scripts/web/measure-speed.mjs --base <distribution> --head <distribution> --pairs 2
node scripts/android/measure-speed.mjs --base <apk> --head <apk> --pairs 2
```

## WebKit on macOS (`.github/workflows/webkit-macos.yml`)

Runs the whole `web-verify.yml` once a day on `master`, with the mobile WebKit input gate on macOS;
everywhere else that gate runs on Linux. On a branch: `gh workflow run webkit-macos.yml --ref <branch>`.

GitHub often has no free macOS runner. It then gives up after 15 minutes and ends the run as failed
("The job was not acquired by Runner of type hosted"), which says nothing about the app; that is why
this check has a workflow of its own. A failed check opens the issue `WebKit on macOS is failing` and
the next passing run closes it; a missing runner does neither.

## Open-Meteo answers (`.github/workflows/open-meteo-check.yml`)

Asks Open-Meteo once a day for one forecast and checks that the answer still fits the app. The request and
the parsing are the app's own code, run on the JVM (`OpenMeteoCheck.kt` in the shared JVM tests); no unit
test task sends anything. The models of `ForecastModel` and the pressure requests of the foehn sectors take
turns by the UTC date, so a change to one model alone is noticed on its day, a change to all of them the
next day.

- The answer does not fit (the request is refused, the app cannot read the answer, a value is missing or
  always null, other units, too few hours or days): the run fails and opens the issue `Open-Meteo answer does
  not fit the app: <model>`, which only a passing check of the same model closes. The app would fall back to
  another model here; the check does not.
- Open-Meteo cannot be reached or answers 429 or 5xx: two more attempts, after 2 and 10 minutes, then the run
  passes with a warning and leaves the issues alone.
- The app does not ask a model for values it never delivers: `MISSING_VALUES` in `ForecastVariables.kt`.

A run on another branch than `master` changes no issue. One request by name, on GitHub or locally:

```bash
gh workflow run open-meteo-check.yml -f request=icon_seamless
./gradlew :shared:openMeteoCheck --args=foehn-lugano-zurich
```

## Published launch-site data (`.github/workflows/launch-sites-check.yml`)

Runs daily and on demand. The check reads each published address independently through the shared app
code. It verifies the manifest signature and the hashes of up to three launch tiles, the name index, the
translation index of each published language and one English file. It checks that those documents contain usable entries;
only the lists of translations may be empty.
Pull requests and normal test runs make no live requests for this check.

If either address fails, the check waits 11 minutes for publication caches to expire and retries
each failing address once. Incompatible data then fails the run and opens the issue `Published launch-site data does not fit the apps`.
A passing check at both addresses closes the issue. Connection failures and temporary server errors leave
the issue alone. Only runs on the default branch can change the issue.

```bash
gh workflow run launch-sites-check.yml
./gradlew :shared:launchSitesCheck
```

## Release (`.github/workflows/release.yml`)

A `v*` tag runs `android-verify.yml` and `web-verify.yml` again on the tagged commit, checks the
version files and runs the F-Droid scanner (`fdroid-scan.yml`). Only then does the `build-release` job
build the unsigned artifacts, without secrets and without any Gradle cache; it fails when it
cannot download a signed launch-site manifest and matching data for the APK from either address.
Other builds can go on without this data
([Launch sites in the APK](../README.md#launch-sites-in-the-apk)). `publish-release`, the only job of the
`release` environment, waits for its approval, then signs them and publishes them on GitHub and Google Play;
it runs no build code. See `RELEASE.md`.

## Screen tests on the host

The tests in `app/src/sharedTest` run twice: with the unit tests on the JVM (Robolectric, in every pull
request) and with the instrumented suite on the emulator. `app/src/test/resources/robolectric.properties`
sets the Android version and the screen, a small phone.

A new test of a single screen or view goes there, with `@RunWith(AndroidJUnit4::class)`. `app/src/androidTest`
is for what needs a device: the real map, permissions, system bars, the keyboard, system gestures, database
files (damage, the size limit of a row) and the whole app. Room works on the host, in memory and with the
files of `DatabaseMigrationTest`. A class that needs both is split. On the host:

- There is no native map: wrap the content in `LocalInspectionMode provides true`, which leaves the map out.
- The test is the main thread: a `waitUntil` that only reads a view model never lets a load finish. Call
  `waitForIdle()` in its condition, or look at the screen there (`ForecastRouteInstrumentedTest`).
- Nothing is drawn until the test takes an image (`captureToImage()`).
- `requestedOrientation` does nothing; `turnHost` (`testutil`) turns the host and the device alike.
- A text longer than the small screen needs `performScrollTo()` before `assertIsDisplayed()`.

Run them alone with `./gradlew :app:testDebugUnitTest --tests '*ScreenLayoutTest'`.

## Dependency downloads

Maven Central answers bursts of CI requests with HTTP 429. In GitHub Actions (`GITHUB_ACTIONS=true`)
`settings.gradle.kts` and `buildSrc/settings.gradle.kts` put Google's Maven Central mirror
(`maven-central.storage-download.googleapis.com`) before Maven Central, which stays next for anything
the mirror lacks; local builds keep the original order. `gradle.properties` makes Gradle retry a
transient repository error (HTTP 408, 429, 5xx, timeouts) up to four attempts in all, after 5, 10 and
20 s, in every build, the release build included. Builds and tests themselves are never retried.

`buildSrc` applies the `kotlin-dsl` plugin, which is published only to the Gradle Plugin Portal.
`buildSrc/settings.gradle.kts` resolves its groups (`org.gradle.kotlin`, `org.gradle.kotlin.kotlin-dsl`)
from the Plugin Portal alone, so Maven Central and the mirror are never asked for them: an error there
(such as HTTP 429) on a lookup that can only return 404 would otherwise fail the plugin's resolution,
and Gradle rechecks such misses once its 24-hour cache of them expires, even with a restored Gradle cache.

## Gradle cache

The jobs `unit-tests` and `release-rehearsal` of `android-verify.yml` and `tests` of
`web-verify.yml` each restore a Gradle user home of their own (`~/.gradle/caches` and
`~/.gradle/wrapper`, `actions/cache`) under the key `gradle-<job>-<hash>` (`gradle-verify-web-<hash>`
for `tests`), where the hash covers the build files (`*.gradle*`, `gradle-wrapper.properties`, the
version catalog). `setup-gradle` runs with
its cache off. Only successful jobs on `master` save an entry, once per key: a failed run would pin an
incomplete one until the build files change. A pull request restores the entry of its base and saves
nothing, and one that changes a build file starts empty, as there is no fallback key. The other Gradle
jobs only restore: `static-analysis` the entry of `release-rehearsal`, which resolves lint as well (it
adds a few MB of its own), `android-speed` that one too, the emulator checks and `codeql-kotlin` of `periodic.yml` the entry of
`unit-tests`, `release-smoke` that of `release-rehearsal`, and `build` of `web-verify.yml`, `web-speed` and
`open-meteo-check.yml` and `launch-sites-check.yml` that of `tests`, which adds the Binaryen archive for
`build` before it saves. An entry of its own for `build` would take another GB.
The release build restores nothing. A push to `master` runs `web-verify.yml` twice
(`ci.yml` and `web-deploy.yml`); after a build file change the second one to finish cannot save the
same key and logs a warning that can be ignored.

With one key for all jobs, the first job to finish saved what it had used and the others downloaded
the rest in every run. Every push to `master` deletes, in `web-deploy.yml`, all but the newest entry
of each job, so that the entries of old build files do not fill the 10 GB that GitHub keeps for the
repository.

## Local commands

```bash
bash scripts/ci/check-repo.sh
bash scripts/ci/check-secrets.sh
bash scripts/ci/check-schemas.sh         # needs the version tags
bash scripts/ci/lint-workflows.sh        # needs shellcheck; zizmor runs offline without GH_TOKEN
node scripts/release/verify-version.mjs --remote-tags
npm test
node scripts/i18n/compare-catalogs.mjs   # --fail exits with 1 when a text is on one platform only

# After a release build (ANDROID_HOME set):
bash scripts/android/check-16kb.sh app/build/outputs/apk/release/*.apk app/build/outputs/bundle/release/*.aab
bash scripts/android/check-permissions.sh app/build/outputs/apk/release/*.apk

# With an emulator running:
TESTS=com.cloudbasepredictor.ui.screens.map.MapGesturesTest bash scripts/ci/emulator-check.sh instrumented
bash scripts/ci/emulator-check.sh release-smoke   # needs python3; output in app/build/reports/release-smoke/

# Needs CPython 3.12 or 3.13 (PYTHON=python3.13 to choose one):
bash scripts/ci/fdroid-scan.sh

# Needs Docker; builds the committed HEAD (FDROID_ABI=x86_64 to choose another ABI):
bash scripts/ci/fdroid-build.sh
```

`fdroid-build.sh` repeats the `fdroid build` job of fdroiddata's CI: F-Droid's buildserver image,
pulled again on every run and upgraded like F-Droid upgrades it (the log names its digest), whose
only JDK is OpenJDK 21 and whose Gradle settings turn toolchain auto-provisioning off; fdroidserver
from git; and the newest entry of `metadata/com.cloudbasepredictor.yml` for one ABI, pointed at HEAD
and at the version HEAD declares. It runs the recipe's `prebuild`, F-Droid's source scanner and the
Gradle build, and passes when the unsigned APK is there. The container gets only a bare copy of HEAD,
the recipe and the script, never the checkout. A JVM toolchain request (`jvmToolchain(17)`) fails
it, as it failed F-Droid's build of 1.10.2; `check-repo.sh` rejects one, outside comments and
strings, in every pull request. `FDROID_GRADLE_CACHE=<docker volume>` keeps the Gradle caches
between local runs.

When a release legitimately changes the merged permissions, review the change and update the
snapshot from a release APK:

```bash
bash scripts/android/check-permissions.sh --update app/build/outputs/apk/release/<apk>
```

## Secrets and false positives

gitleaks uses its default rules plus the allowlist in `.gitleaks.toml`. Add an allowlist entry only
for a value that is certainly not a secret, as a regex with a description. A real secret that was
committed must be revoked; removing it from the history is not enough.

Signing secrets exist only in the `release` environment. `lint-workflows.sh` fails
when a job reads a secret without naming an environment.

## Tool and dependency updates

- Actions are referenced by tag, except those of the `publish-release` job, pinned by commit SHA. Dependabot
  (`.github/dependabot.yml`) opens weekly grouped pull requests for actions, Gradle and npm
  dependencies, at least seven days after each release.
  Updates of the release and deploy actions are grouped apart: pull-request CI does not run them,
  so check them with a manual `web-deploy.yml` run or the next tag.
- The build patches the shaders in MapLibre Android's `libmaplibre.so` so map symbols render on
  SwiftShader GLES (`buildSrc/.../maplibre/MapLibreShaderPatch.kt`). It fails on any other MapLibre
  Android version than the one it matches. It works around two separate defects: the uniform block
  order (fixed upstream by maplibre-native#4625) and the `u_is_text ? text : icon` selects that give
  SDF icons wrong colours (not fixed upstream). On a bump, drop only the part whose fix the release
  contains, and the whole patch once both are fixed.
- Dependabot cannot update `kotlin-js-store/wasm/yarn.lock`. After a Kotlin, Compose or
  `webApp/npm/package.json` bump, run `./gradlew kotlinWasmUpgradeYarnLock` and push the result to
  the Dependabot branch.
- actionlint, zizmor, gitleaks and bundletool are pinned by version and SHA-256 in
  `scripts/ci/pinned-tool.sh`. To bump one, change the version and the checksum together, taking the
  checksum from the release's checksum file or, where there is none, from the `digest` of the asset
  in the GitHub release API (the URL is in the comment next to each tool).
- fdroidserver is pinned with hashes in `scripts/ci/fdroid/`. Update both files together and check
  that `scripts/ci/fdroid-scan.sh` installs them cleanly. `scripts/ci/fdroid-build.sh` instead
  follows fdroiddata's CI: it verifies fdroidserver from a pinned commit and then takes its
  `master`, like fdroiddata's `.gitlab-ci.yml`; move the pin when fdroiddata moves its own.

## Repository settings the workflows expect

- A `master` ruleset requiring a pull request and the status check `Required checks`; squash
  merges only.
- A `release` environment that only `v*` tags can deploy to, with a required reviewer, holding `KEYSTORE_BASE64`,
  `KEYSTORE_PASSWORD`, `KEY_ALIAS` (and optionally `KEY_PASSWORD`), and the variable
  `GOOGLE_PLAY_ENABLED` (Google Play publishing gate) and `GOOGLE_PLAY_TRACK` (`alpha` or `production`); no signing secrets at repository level.
- Repository variable: `RELEASE_CERT_SHA256` (release certificate pin).
- A tag ruleset that protects `v*` tags from being moved or deleted.
- Default workflow token permissions: read-only.
- Actions allowlist: actions by GitHub and by Marketplace verified creators, plus
  `reactivecircus/android-emulator-runner`, `browser-actions/setup-chrome`.
- Secret scanning with push protection, Dependabot alerts and security updates, and private
  vulnerability reporting are on.
- GitHub disables a workflow with a `schedule` trigger after 60 days without repository activity.
  `web-deploy.yml` enables `web-freshness.yml`, `periodic.yml`,
  `webkit-macos.yml`, `open-meteo-check.yml`, `launch-sites-check.yml` and `codeql.yml` again on every push
  to the default branch.
