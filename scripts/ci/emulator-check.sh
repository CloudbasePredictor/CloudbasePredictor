#!/usr/bin/env bash
# Runs one emulator check of periodic.yml against the running emulator or device. Also usable
# locally with an emulator started (AGENTS.md).
# Usage: emulator-check.sh instrumented|instrumented-16kb|live-backend|screenshots|design-screenshots
# TESTS, when set, is passed to the instrumentation runner as its `class` filter
# (Class or Class#method, comma-separated) and replaces the check's own test selection.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT"
# An ANR or crash dialog of another app (seen: the launcher) takes the window focus, and shell
# gestures in the tests land on it. With the setting on, the system kills a non-responding
# process instead of asking, so an ANR of the app under test still fails the run.
adb shell settings put global hide_error_dialogs 1
filter=()
[ -z "${TESTS:-}" ] || filter=("-Pandroid.testInstrumentationRunnerArguments.class=$TESTS")
case "${1:?usage: emulator-check.sh instrumented|instrumented-16kb|live-backend|screenshots|design-screenshots}" in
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
  *) printf 'emulator-check.sh: unknown check %s\n' "$1" >&2; exit 1 ;;
esac
