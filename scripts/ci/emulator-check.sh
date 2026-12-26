#!/usr/bin/env bash
# Runs one emulator check of periodic.yml against the running emulator or device. Also usable
# locally with an emulator started (AGENTS.md).
# Usage: emulator-check.sh instrumented|instrumented-16kb|live-backend|screenshots|design-screenshots|release-smoke
# TESTS, when set, is passed to the instrumentation runner as its `class` filter
# (Class or Class#method, comma-separated) and replaces the check's own test selection;
# release-smoke runs no instrumentation and ignores it.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT"
# An ANR or crash dialog of another app (seen: the launcher) takes the window focus, and shell
# gestures in the tests land on it. With the setting on, the system kills a non-responding
# process instead of asking, so an ANR of the app under test still fails the run.
adb shell settings put global hide_error_dialogs 1
filter=()
[ -z "${TESTS:-}" ] || filter=("-Pandroid.testInstrumentationRunnerArguments.class=$TESTS")
case "${1:?usage: emulator-check.sh instrumented|instrumented-16kb|live-backend|screenshots|design-screenshots|release-smoke}" in
  instrumented|instrumented-16kb)
    ./gradlew --stacktrace :app:connectedInstrumentationTest "${filter[@]}"
    ;;
  live-backend) ./gradlew :app:connectedLiveBackendTest "${filter[@]}" ;;
  screenshots)
    ./gradlew :app:connectedScreenshotTest "${filter[@]}"
    mkdir -p app/screenshots
    adb pull /sdcard/Pictures/CloudbaseScreenshots/ app/screenshots/
    ;;
  design-screenshots)
    ./gradlew :app:connectedDesignSystemScreenshotTest "${filter[@]}"
    mkdir -p app/screenshots
    adb pull /sdcard/Pictures/CloudbaseDesignSystemScreenshots/ app/screenshots/
    ;;
  release-smoke)
    # The minified release APK as the release rehearsal builds it (android-verify.yml), for the
    # emulator's ABI and signed with a key made for this run, then started and walked through.
    # The key lives in the build directory, so a local run leaves nothing outside it.
    keystore="$ROOT/app/build/release-smoke/smoke.keystore"
    mkdir -p "$(dirname "$keystore")"
    [ -s "$keystore" ] || keytool -genkeypair -keystore "$keystore" -storetype PKCS12 -alias smoke \
      -keyalg RSA -keysize 2048 -validity 365 -storepass smoke-only -dname "CN=Release smoke"
    abi="$(adb shell getprop ro.product.cpu.abi | tr -d '\r')"
    version="$(sed -n 's/^ *versionName = "\(.*\)"$/\1/p' app/build.gradle.kts)"
    export KEYSTORE_PASSWORD=smoke-only KEY_ALIAS=smoke
    # The earlier releases for the update check are fetched and signed while Gradle builds.
    earlier="$ROOT/app/build/release-smoke/earlier"
    node scripts/ci/earlier-releases.mjs "$version" "$abi" "$keystore" "$earlier" &
    fetch=$!
    KEYSTORE_PATH="$keystore" ./gradlew :app:assembleRelease "-PABI_FILTERS=$abi"
    # Named after the version being built, so an APK of an earlier version left in the output
    # directory is never picked up.
    apk="app/build/outputs/apk/release/CloudbasePredictor_v${version}_${abi}.apk"
    if [ -z "$version" ] || [ ! -s "$apk" ]; then
      printf 'emulator-check.sh: no release APK %s\n' "$apk" >&2
      exit 1
    fi
    bash scripts/ci/release-smoke.sh "$apk"
    wait "$fetch"
    bash scripts/ci/update-check.sh "$apk" "$earlier"
    ;;
  *) printf 'emulator-check.sh: unknown check %s\n' "$1" >&2; exit 1 ;;
esac
