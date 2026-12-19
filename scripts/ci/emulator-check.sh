#!/usr/bin/env bash
# Runs one emulator check of periodic.yml against the running emulator or device. Also usable
# locally with an emulator started (AGENTS.md).
# Usage: emulator-check.sh instrumented|instrumented-16kb|e2e|screenshots
# TESTS, when set, is passed to the instrumentation runner as its `class` filter
# (Class or Class#method, comma-separated) for the instrumented checks.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT"
# An ANR or crash dialog of another app (seen: the launcher) takes the window focus, and shell
# gestures in the tests land on it. With the setting on, the system kills a non-responding
# process instead of asking, so an ANR of the app under test still fails the run.
adb shell settings put global hide_error_dialogs 1
case "${1:?usage: emulator-check.sh instrumented|instrumented-16kb|e2e|screenshots}" in
  instrumented|instrumented-16kb)
    filter=()
    [ -z "${TESTS:-}" ] || filter=("-Pandroid.testInstrumentationRunnerArguments.class=$TESTS")
    ./gradlew --stacktrace :app:connectedInstrumentationTest "${filter[@]}"
    ;;
  e2e) ./gradlew :app:connectedE2eTest ;;
  screenshots)
    ./gradlew :app:connectedScreenshotTest
    mkdir -p app/screenshots
    adb pull /sdcard/Pictures/CloudbaseScreenshots/ app/screenshots/
    ;;
  *) printf 'emulator-check.sh: unknown check %s\n' "$1" >&2; exit 1 ;;
esac
