# Release Guide

How to prepare and publish a new release of Cloudbase Predictor.

## Version Numbering

The project uses semantic versioning: `MAJOR.MINOR.PATCH`.

- **MAJOR** — breaking changes or major redesigns
- **MINOR** — new features, backward-compatible
- **PATCH** — bug fixes only

Version is defined in three places:

- `cloudbaseVersionName` in `gradle.properties` — the human-readable version
  string, which `:webApp` bakes into the web About screen.
- `versionName` in `app/build.gradle.kts` — the same version as a plain string.
  F-Droid reads this line as text to find new releases and skips a release where
  it is an expression.
- `versionCode` in `app/build.gradle.kts` — a monotonically increasing integer
  (required by Google Play).

```properties
# gradle.properties
cloudbaseVersionName=1.9.1
```

```kotlin
// app/build.gradle.kts
versionName = "1.9.1"
versionCode = 18  // Monotonically increasing integer (required by Google Play)
```

**All three** must be updated for every release. `versionCode` must always increase.

`node scripts/release/verify-version.mjs` checks that the version name, the
version code, the store changelog and the F-Droid metadata describe the same
release. CI runs it for every pull request, and the release workflow runs it
again against the pushed tag before anything is built.

Release APKs are split per ABI. The `versionCode` in `app/build.gradle.kts`
is the base release code. The universal APK uses `versionCode * 10`, and
generated ABI APKs use `versionCode * 10 + ABI offset`. The universal APK code
is intentionally lower than the ABI APK codes so stores prefer ABI-specific APKs
when a device is compatible. ABI splits are enabled for APK builds and disabled
for app bundle builds.

## Prerequisites

### Signing Keystore

A release keystore is required for signed builds. Generate one (once):

```bash
keytool -genkeypair -v \
  -keystore release.keystore \
  -storetype PKCS12 \
  -alias cloudbase \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -storepass <PASSWORD> \
  -dname "CN=Cloudbase Predictor, O=CloudbasePredictor"
```

This creates a PKCS12 keystore. PKCS12 uses the same password for the keystore and the key entry, so `KEYSTORE_PASSWORD` is all the build needs; `KEY_PASSWORD` defaults to it.

Store the keystore securely. **Never commit it to the repository.**

### GitHub Secrets

The signing secrets are secrets of the `release` environment (**Settings → Environments →
release**). Only `v*` tags can deploy to it, and only after its required reviewer approves
([Approve the release](#7-approve-the-release)). One job, `publish-release`, names this environment and can
read them; do not add them as repository secrets, and do not name the environment in a second job, which
would ask for a second approval.

| Secret | Description |
|--------|-------------|
| `KEYSTORE_BASE64` | Base64-encoded keystore: `base64 -w0 release.keystore` |
| `KEYSTORE_PASSWORD` | Keystore password |
| `KEY_ALIAS` | Key alias (e.g. `cloudbase`) |
| `KEY_PASSWORD` | Optional. Key password, when it differs from `KEYSTORE_PASSWORD`; not needed for the PKCS12 keystore above |

```bash
gh secret set KEYSTORE_BASE64 --env release < <(base64 -w0 release.keystore)
gh secret set KEYSTORE_PASSWORD --env release   # prompts for the value
gh secret set KEY_ALIAS --env release --body cloudbase
```

Recommended (optional) repository variable:

| Variable | Description |
|----------|-------------|
| `RELEASE_CERT_SHA256` | SHA-256 digest of the release signing certificate. When set, the release workflow refuses to publish artifacts signed by any other certificate. Read it with `keytool -list -v -keystore release.keystore -alias cloudbase` (the `SHA256:` line; colons are accepted). |

### Google Play signing

The release key also serves as the Play upload key. Enrol Play App Signing by uploading it with PEPK.

### Google Play publishing

The `publish-release` job of the Release workflow uploads the AAB of the GitHub Release to a
Google Play track of `com.cloudbasepredictor` and commits it as a completed release.

- **Authentication:** Workload Identity Federation, without a service account key. In the
  `release` environment, `google-github-actions/auth` exchanges the job's GitHub OIDC token at the
  provider `projects/6946756009/locations/global/workloadIdentityPools/github/providers/github`
  for a 30-minute `androidpublisher` access token of
  `cloudbase-publisher@heyvasily-studio.iam.gserviceaccount.com`, which accepts only this
  repository's `release` environment.
- **Upload:** `scripts/release/play-publish.sh` uploads the bundle, whose SHA-256 the job checks
  against the digest it recorded after signing, requires Play's digest of the received bundle to
  match, sets the track release with the `en-US` notes and commits the edit. An uncommitted edit
  is deleted after a failure.
- **Release notes:** the store changelog of the version (step 2); the job summary shows it.
- **Track:** the `release` environment variable `GOOGLE_PLAY_TRACK`, `alpha` (closed testing,
  the default) or `production`. Set it to `production` once Play grants production access.
- **Gate:** the job uploads only when the `release` environment variable `GOOGLE_PLAY_ENABLED`
  is `true`; otherwise it shows a notice and passes. Until Google approved the first release
  the app is a draft and the API creates only draft releases, so upload the first AAB of a Release
  run by hand to closed testing and set the variable after that release is approved.
- **Re-run:** the upload comes after the GitHub Release, so a Play failure leaves the release in place.
  Re-run the job only while the version is not on the track: once the edit was committed, the
  version code is used and the upload fails.

## Release Process

### 1. Update version

Set the new version string in `gradle.properties`:

```properties
cloudbaseVersionName=<newVersion>   # new version, for example "1.4.0"
```

Set the same version and increment the base version code in `app/build.gradle.kts`:

```kotlin
versionName = "<newVersion>"
versionCode = <nextBaseCode>        // increment
```

The launch sites in the APK need no update: the release build downloads the newest ones and fails without
them ([Launch sites in the APK](README.md#launch-sites-in-the-apk)). When both addresses are down, re-run the
failed job later.

### 2. Add the store changelog

Create `fastlane/metadata/android/en-US/changelogs/<versionCode * 10>.txt`
(for example `180.txt` for `versionCode = 18`) with the user-visible changes,
at most 500 characters. Google Play reads this file, named after the app bundle
and universal APK code.

F-Droid shows a changelog only when its name is the exact `versionCode` of an
APK it ships, and it ships the ABI APKs. Copy the file unchanged to each ABI
code, `<versionCode * 10 + 1>.txt` to `<versionCode * 10 + 4>.txt` (for
example `181.txt` to `184.txt`):

```bash
cd fastlane/metadata/android/en-US/changelogs
for offset in 1 2 3 4; do cp 180.txt "$((180 + offset)).txt"; done
```

`verify-version.mjs` fails when one of the copies is missing or differs.

### 3. Update F-Droid metadata

Edit `metadata/com.cloudbasepredictor.yml`:

```yaml
CurrentVersion: <newVersion>
CurrentVersionCode: <highestAbiVersionCode>  # highest F-Droid ABI APK code
```

Add new build entries under `Builds:` for each F-Droid ABI APK:
`armeabi-v7a`, `arm64-v8a`, `x86`, and `x86_64`. Do not include the universal
APK in F-Droid metadata; it is only published with the GitHub release. Copy
the build fields of the previous entries, which match F-Droid's own recipe in
fdroiddata:

- keep the `prebuild` line: F-Droid's scanner rejects the Kotlin/Wasm tool
  repositories in `settings.gradle.kts` (Node.js, Yarn, Binaryen), which the
  Android build does not need, and the line removes them first;
- add no `output` line: F-Droid takes the one APK that
  `build/outputs/apk/release/` holds, and fails when there are more.

If a fdroiddata merge-request checkout is being maintained separately, mirror
the same build entries, current version fields, and anti-feature text in that
checkout's `metadata/com.cloudbasepredictor.yml`.

### 4. Check the release

Every pull request already runs a release rehearsal in CI (`Android / Release
Rehearsal` in the `CI` workflow): it builds the minified APK and app bundle,
signs them with a throwaway key, verifies the signatures, and checks 16 KB page
alignment and the release permissions, so an R8 or packaging problem shows up
before a tag exists. The version files are checked by `Repository`. See
[docs/ci.md](docs/ci.md).

The rehearsal never starts the APK, so a class or member that R8 removed only
shows when the app runs. Once the release pull request is open (step 5), and
before merging it, run the `release-smoke` periodic check on its branch and
wait for it to pass; it starts the minified APK on an emulator, opens the map
and loads every forecast view with the bundled simulated forecast. Then it
installs the APK over earlier published releases with saved data and checks that
the favorites, the settings and the saved forecast are still there; it chooses
the releases itself and names them in its log. It backs up those releases and the
new APK with Android's backup manager and checks that a fresh install gets the
favorites, theme, units, map layer and "Start with favorites" back. The
new APK's own cloud and device-transfer backups must also restore the weather
model and both display switches for launch sites and foehn in the Alps. Unit
tests cover backup and restore of the common and Stüve chart heights. The check
also downloads a forecast from a local stand-in for Open-Meteo, which runs the
network path (Ktor, OkHttp) but does not prove today's format of the service,
so look at a real forecast before the release.

In the same run, the `instrumented` check must pass too: it holds the layout
tests of large screens (tablets, foldables, phones on their side), which no
pull request check runs. And the `fdroid` check must pass: it runs F-Droid's scanner
and F-Droid's own `fdroid build` of the head commit with the newest recipe
entry (`scripts/ci/fdroid-build.sh`), so a release that F-Droid cannot build
is caught before the tag. F-Droid builds from the tag, so a failure found
after tagging can only be fixed in the next release.

The run must be on the head commit you merge: a push after it, even a
changelog fix, needs a new run. Link the run in the pull request:

```bash
gh workflow run periodic.yml --ref release-v<newVersion> -f checks="release-smoke instrumented fdroid"
# headSha must be the head of the pull request, and conclusion success:
gh run list --workflow periodic.yml --branch release-v<newVersion> \
  --json headSha,conclusion,displayTitle,url
git rev-parse HEAD
```

Compare the speed with the previous release as well, in a run of its own ([docs/ci.md](docs/ci.md#speed)):

```bash
gh workflow run periodic.yml --ref release-v<newVersion> -f checks="web-speed android-speed" -f base=v<previousVersion>
```

A slowdown does not block the release. Put the result and the link of the run into the pull request, so that
whoever approves the release sees it.

Locally, with an emulator running: `bash scripts/ci/emulator-check.sh release-smoke`.

The quickest local confirmation of the version files is:

```bash
node scripts/release/verify-version.mjs --remote-tags
```

The full set of gates, if you want to run them yourself:

```bash
# Android release gates
./gradlew :app:testDebugUnitTest
./gradlew :engine:allTests
./gradlew :app:compileDebugAndroidTestKotlin
./gradlew :app:detekt :engine:detekt :shared:detekt
./gradlew :app:lintDebug :app:lintRelease

# Shared and web release gates
CHROME_BIN=/path/to/chrome ./gradlew :shared:allTests
CHROME_BIN=/path/to/chrome ./gradlew :webApp:wasmJsBrowserTest
./gradlew :shared:detekt :webApp:detekt
npm test
rm -rf webApp/src/wasmJsMain/resources/data/launch-sites
mkdir -p webApp/src/wasmJsMain/resources/data/launch-sites
cp -r scripts/launch-sites/fixtures/sample/. webApp/src/wasmJsMain/resources/data/launch-sites
BINARYEN_CORES=4 ./gradlew :webApp:wasmJsBrowserDistribution
node scripts/web/check-bundle.mjs
# The full gate, 3 to 6 minutes; add --only <name> to repeat one scenario (docs/web-release-gates.md)
CHROME_BIN=/path/to/chrome node scripts/web/check-browser-release.mjs
npm ci --ignore-scripts
npx playwright install webkit
npm run check:web:webkit-input

# Release artifact
./gradlew :app:assembleRelease  # verify release build works
```

Do not create the release tag until CI is green on the release commit.

### 5. Merge and tag

`master` accepts changes only through pull requests, merged by squash. Open a
release pull request, wait for `Required checks`, merge it, then tag the squash
commit it created on `master`:

```bash
git switch -c release-v<newVersion>
git add -A
git commit -m "Release v<newVersion>"
git push -u origin release-v<newVersion>
gh pr create --fill
# after `Required checks` and the `release-smoke instrumented fdroid` run on this head (step 4) are green:
gh pr merge --squash --delete-branch
git switch master
git pull --ff-only
git log -1 --oneline   # must be the "Release v<newVersion>" squash commit
git tag v<newVersion>
git push origin v<newVersion>
```

### 6. Automated pipeline

Pushing the tag triggers the **Release** workflow (`.github/workflows/release.yml`):

1. Checks that the tag matches `cloudbaseVersionName` and that the version code,
   changelog and F-Droid metadata agree with it
2. Runs the Android gates (`android-verify.yml`) and the F-Droid scanner
   (`fdroid-scan.yml`) of every pull request on the tagged commit
3. Builds the unsigned APKs and AAB without secrets and without any build cache, and records their digests
4. Waits for the approval of the `release` environment ([step 7](#7-approve-the-release)); one approval
   covers the rest, which is one job
5. Checks the digests, signs the APKs and the AAB (`scripts/release/sign.sh`), and verifies that all of them
   are signed by one certificate (the expected one, when `RELEASE_CERT_SHA256` is set)
6. Creates a GitHub Release with the APKs, the AAB and the R8 mapping file attached
7. Publishes the AAB to the Google Play track (see [Google Play publishing](#google-play-publishing))

The workflow also runs the shared web release gates on the tagged commit. They
report on that commit but do not hold back the Android artifacts: a tag
publishes the APKs and the app bundle, while the web site deploys from the
default branch.

#### If the release run fails

A failing run opens an issue titled `Release v<version> failed` with a link to
the run. Fix the cause and use **Re-run failed jobs** on that run, not **Re-run all jobs**; the tag
does not need to be moved or recreated. A re-run of `publish-release` asks for the approval again.
The issue closes when the run has succeeded. The R8 mapping file attached to each release
(`CloudbasePredictor_v<version>_mapping.txt`) is what turns a stack trace from
that build back into readable names.

What a re-run of `publish-release` does depends on the GitHub Release of the tag:

- **None:** it signs the same unsigned files and publishes.
- **Published:** it changes nothing there and only uploads its AAB to Google Play, after checking the AAB
  against the digest recorded when it was signed.
- **A draft**, left when the job was interrupted while uploading: it refuses. Delete the draft, not the tag,
  and re-run.
- **Published with other files:** it refuses. Release files are never added or replaced.

A run can be re-run for 30 days after it started. After that, release the next version.

### 7. Approve the release

The run waits at **Sign and publish**. The approval lets this one job use the signing key, publish the GitHub
Release and upload to Google Play. Open the run on the
[Release workflow page](https://github.com/CloudbasePredictor/CloudbasePredictor/actions/workflows/release.yml):

1. Take the commit from the header of the run, which GitHub writes. The job summary also names the commit,
   the version and the file digests, but the run itself writes it, so it proves nothing.
2. Open `https://github.com/CloudbasePredictor/CloudbasePredictor/compare/master...<commit>`. It must show no
   commits and no changes: the tag then holds only code that is merged to `master`.
3. Choose **Review deployments**, select `release`, then **Approve and deploy**.

Reject a run that differs; nothing is signed or published. Also reject it when a newer version is already released:
the old one would become the latest release again. Reject a waiting run before you tag its replacement. The rejected
run opens the failure issue: close it by hand. GitHub ends a run that waits longer than 30 days.

### 8. Promote on Google Play

While `GOOGLE_PLAY_TRACK` is `alpha`, promote the release in Google Play Console when it should reach more users.

## F-Droid

F-Droid builds the app from source using the metadata in `metadata/com.cloudbasepredictor.yml`.

To submit the app to F-Droid:

1. Fork [fdroiddata](https://gitlab.com/fdroid/fdroiddata)
2. Copy `metadata/com.cloudbasepredictor.yml` to the fork
3. Submit a merge request
4. F-Droid builds the app from source and signs it with its own key

After initial acceptance, new versions are picked up automatically via `AutoUpdateMode: Version`.

## Local Signed Build

To build a signed release locally:

```bash
export KEYSTORE_PATH=/path/to/release.keystore
export KEYSTORE_PASSWORD=<password>
export KEY_ALIAS=cloudbase
# KEY_PASSWORD is needed only when the key password differs from KEYSTORE_PASSWORD.

./gradlew -PrequireLaunchSites=true :app:assembleRelease
./gradlew -PrequireLaunchSites=true :app:bundleRelease
```

The signed universal and ABI APKs will be at `app/build/outputs/apk/release/`.
The signed AAB will be at `app/build/outputs/bundle/release/CloudbasePredictor_v<versionName>.aab`.
