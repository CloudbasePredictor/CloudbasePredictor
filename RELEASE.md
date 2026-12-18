# Release Guide

How to prepare and publish a new release of Cloudbase Predictor.

## Version Numbering

The project uses semantic versioning: `MAJOR.MINOR.PATCH`.

- **MAJOR** — breaking changes or major redesigns
- **MINOR** — new features, backward-compatible
- **PATCH** — bug fixes only

Version is defined in two places:

- `cloudbaseVersionName` in `gradle.properties` — the human-readable version
  string. This is the single source of truth: `:app` reads it for `versionName`
  and `:webApp` bakes it into the web About screen.
- `versionCode` in `app/build.gradle.kts` — a monotonically increasing integer
  (required by Google Play).

```properties
# gradle.properties
cloudbaseVersionName=1.9.1
```

```kotlin
// app/build.gradle.kts
versionCode = 18  // Monotonically increasing integer (required by Google Play)
```

**Both** must be updated for every release. `versionCode` must always increase.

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
release**), which only `v*` tags can deploy to. Only the release jobs that name this environment can
read them; do not add them as repository secrets.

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

For Google Play publishing (optional):

| Secret / Variable | Description |
|-------------------|-------------|
| `GOOGLE_PLAY_SERVICE_ACCOUNT_JSON` | Google Play API service account JSON (a secret of the `release` environment) |
| `GOOGLE_PLAY_ENABLED` (repository variable) | Set to `true` to enable publishing |

Recommended (optional) repository variable:

| Variable | Description |
|----------|-------------|
| `RELEASE_CERT_SHA256` | SHA-256 digest of the release signing certificate. When set, the release workflow refuses to publish artifacts signed by any other certificate. Read it with `keytool -list -v -keystore release.keystore -alias cloudbase` (the `SHA256:` line; colons are accepted). |

### Google Play upload key

Google Play gets the app bundle signed with a separate upload key. Play App Signing holds the
release key and signs the app that users install, so APKs from GitHub Releases and Google Play share
one certificate. The upload key lives in its own `play` environment, apart from the
release key. The release key itself is enrolled in Play App Signing with PEPK on a trusted machine.

1. On a trusted machine, generate the upload key and export its certificate. `keytool` asks for a
   new password; PKCS12 uses it for the keystore and the key:

   ```bash
   keytool -genkeypair -v \
     -keystore upload.keystore \
     -storetype PKCS12 \
     -alias upload \
     -keyalg RSA -keysize 2048 -validity 10000 \
     -dname "CN=Cloudbase Predictor upload, O=CloudbasePredictor"
   keytool -export -rfc -keystore upload.keystore -alias upload -file upload_certificate.pem
   ```

   Keep `upload.keystore` and its password as safe as the release keystore. **Never commit them.**

2. Create the `play` environment (**Settings → Environments → New environment**), or open it if a
   Release run already created it without rules, allow only `v*` tags to deploy to it (**Deployment branches and tags → Selected branches and tags**, tag rule
   `v*`), and add its secrets and variable:

   | Name | Kind | Value |
   |------|------|-------|
   | `PLAY_UPLOAD_KEYSTORE_BASE64` | secret | `base64 -w0 upload.keystore` |
   | `PLAY_UPLOAD_KEYSTORE_PASSWORD` | secret | the keystore password |
   | `PLAY_UPLOAD_KEY_ALIAS` | secret | `upload` |
   | `PLAY_UPLOAD_KEY_PASSWORD` | secret, optional | the key password, when it differs from the keystore password |
   | `PLAY_UPLOAD_CERT_SHA256` | variable | SHA-256 digest of the upload certificate; the release workflow refuses a bundle signed by any other certificate |

   ```bash
   gh secret set PLAY_UPLOAD_KEYSTORE_BASE64 --env play < <(base64 -w0 upload.keystore)
   gh secret set PLAY_UPLOAD_KEYSTORE_PASSWORD --env play   # prompts for the value
   gh secret set PLAY_UPLOAD_KEY_ALIAS --env play --body upload
   gh variable set PLAY_UPLOAD_CERT_SHA256 --env play \
     --body "$(keytool -printcert -file upload_certificate.pem | sed -n 's/^[[:space:]]*SHA256: //p')"
   ```

3. Register the upload certificate in Play Console (**Test and release → App integrity → Play app
   signing**): attach `upload_certificate.pem` as the upload key certificate while enrolling the
   release key with PEPK. If the app is already enrolled, use **Request upload key reset** there
   and attach `upload_certificate.pem`.

4. Upload the first bundle by hand: after the next tag, download the `play-aab` artifact of its
   Release run (`gh run download <run-id> --name play-aab`) and upload it as a new release of the
   closed testing track. At least 12 testers must stay opted in to closed testing for 14
   consecutive days before the app can apply for production. Enable automated publishing
   (`GOOGLE_PLAY_ENABLED`) only after this first upload.

Until step 2 is done, the `Sign Google Play bundle` job of each Release run fails with
`Missing upload key` and the run opens its failure issue. The GitHub Release, with its APKs and an
AAB signed by the release key, is still published. After adding the key, use **Re-run failed jobs**
on that run.

Planned: Google Play publishing will authenticate with Workload Identity Federation instead of a
service account JSON key. Its provider resource name and service account email will be variables
of the same `play` environment.

### Google Play Service Account

1. Go to [Google Play Console](https://play.google.com/console) → Setup → API access
2. Create or link a Google Cloud project
3. Create a service account with **Editor** role
4. Download the JSON key
5. Add the full JSON as the `GOOGLE_PLAY_SERVICE_ACCOUNT_JSON` secret of the `release` environment

## Release Process

### 1. Update version

Set the new version string in `gradle.properties`:

```properties
cloudbaseVersionName=<newVersion>   # new version, for example "1.4.0"
```

Increment the base version code in `app/build.gradle.kts`:

```kotlin
versionCode = <nextBaseCode>        // increment
```

Refresh the launch-site snapshot bundled in the APK, which the app uses until it
can download the published one:

```bash
node scripts/launch-sites/export-android-snapshot.mjs \
  --base-url https://cloudbasepredictor.github.io/CloudbasePredictor/data/launch-sites \
  --output app/src/main/assets/launch-sites
```

### 2. Add the store changelog

Create `fastlane/metadata/android/en-US/changelogs/<versionCode * 10>.txt`
(for example `180.txt` for `versionCode = 18`) with the user-visible changes,
at most 500 characters. F-Droid and Google Play both read this file.

### 3. Update F-Droid metadata

Edit `metadata/com.cloudbasepredictor.yml`:

```yaml
CurrentVersion: <newVersion>
CurrentVersionCode: <highestAbiVersionCode>  # highest F-Droid ABI APK code
```

Add new build entries under `Builds:` for each F-Droid ABI APK:
`armeabi-v7a`, `arm64-v8a`, `x86`, and `x86_64`. Do not include the universal
APK in F-Droid metadata; it is only published with the GitHub release. Use
F-Droid's `$$VERSION$$` placeholder in `output` paths instead of hardcoding
`versionName`.

If a fdroiddata merge-request checkout is being maintained separately, mirror
the same build entries, current version fields, and anti-feature text in that
checkout's `metadata/com.cloudbasepredictor.yml`.

### 4. Check the release

Every pull request already runs a release rehearsal in CI (`Android / Release
Rehearsal` in the `CI` workflow): it builds the minified APK and app bundle,
signs them with a throwaway key, verifies the signatures, and checks 16 KB page
alignment and the release permissions; it also signs the unsigned Google Play
bundle with a second throwaway key, as the `play` environment would, so an R8 or packaging problem shows up
before a tag exists. The version files are checked by `Repository`. See
[docs/ci.md](docs/ci.md). Locally, the quickest confirmation is:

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
node scripts/launch-sites/build-snapshot.mjs \
  --input scripts/launch-sites/fixtures/sample.geojson \
  --output webApp/src/wasmJsMain/resources/data/launch-sites
node scripts/launch-sites/verify-snapshot.mjs \
  webApp/src/wasmJsMain/resources/data/launch-sites \
  --min-sites 1
BINARYEN_CORES=1 ./gradlew :webApp:wasmJsBrowserDistribution
node scripts/web/check-bundle.mjs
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
# after `Required checks` is green:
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
2. Runs the Android gates of every pull request (`android-verify.yml`) and the
   F-Droid scanner on the tagged commit
3. In the `release` environment, without any build cache, builds signed ABI
   APKs and AAB, and verifies that all of them are signed by one certificate
   (the expected one, when `RELEASE_CERT_SHA256` is set); then builds the same
   bundle unsigned for Google Play
4. Creates a GitHub Release with the APKs, the AAB and the R8 mapping file attached
5. In the `play` environment, signs the Google Play bundle with the upload key
   and checks it against `PLAY_UPLOAD_CERT_SHA256`; the result is the
   `play-aab` artifact of the run
6. Optionally publishes that bundle to the Google Play internal track

The workflow also runs the shared web release gates on the tagged commit. They
report on that commit but do not hold back the Android artifacts: a tag
publishes the APKs and the app bundle, while the web site deploys from the
default branch.

#### If the release run fails

A failing run opens an issue titled `Release v<version> failed` with a link to
the run. Fix the cause and use **Re-run failed jobs** on that run; the tag does
not need to be moved or recreated. The issue closes when the GitHub Release has
been published. The R8 mapping file attached to each release
(`CloudbasePredictor_v<version>_mapping.txt`) is what turns a stack trace from
that build back into readable names.

### 7. Promote on Google Play

After verifying the internal build:

1. Go to Google Play Console → Release → Testing → Internal testing
2. Promote the release to Production (or Open testing first)

## F-Droid

F-Droid builds the app from source using the metadata in `metadata/com.cloudbasepredictor.yml`.

To submit the app to F-Droid:

1. Fork [fdroiddata](https://gitlab.com/fdroid/fdroiddata)
2. Copy `metadata/com.cloudbasepredictor.yml` to the fork
3. Submit a merge request
4. F-Droid will verify the build is reproducible

After initial acceptance, new versions are picked up automatically via `AutoUpdateMode: Version`.

## Local Signed Build

To build a signed release locally:

```bash
export KEYSTORE_PATH=/path/to/release.keystore
export KEYSTORE_PASSWORD=<password>
export KEY_ALIAS=cloudbase
# KEY_PASSWORD is needed only when the key password differs from KEYSTORE_PASSWORD.

./gradlew :app:assembleRelease
./gradlew :app:bundleRelease
```

The signed universal and ABI APKs will be at `app/build/outputs/apk/release/`.
The signed AAB will be at `app/build/outputs/bundle/release/CloudbasePredictor_v<versionName>.aab`.
