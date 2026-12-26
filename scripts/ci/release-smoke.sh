#!/usr/bin/env bash
# Starts the minified release APK on the running emulator or device and walks the main screens:
# the map, Settings (switch to the bundled simulated forecast), a favorite added by coordinates,
# and every view of its forecast. Fails when the app dies, when the crash log names it, when its log
# shows a linkage error, or when a forecast view does not reach its loaded state: the release build
# strips logging and the forecast screen catches exceptions into its error state, so a serializer
# that R8 removed shows up only as a forecast that does not load. The instrumented suites test the
# debug build and cannot see any of this.
#
# Covers what the simulated forecast runs through (start-up, dependency graph, Room, navigation,
# kotlinx.serialization decoding of the bundled Open-Meteo response, chart rendering), not the
# network path of real data (Ktor, OkHttp, content negotiation), which update-check.sh covers.
#
# It drives the app from outside through UI Automator dumps (text and content descriptions), so the
# APK is exactly the one a release builds; the release build has no test hooks.
#
# Usage: release-smoke.sh <release.apk> [output dir]   (default output: app/build/reports/release-smoke)
# The output dir gets screenshots, the last UI dump and the logs of the app, also when it aborts.
set -euo pipefail
APK="${1:?usage: release-smoke.sh <release.apk> [output dir]}"
OUT="${2:-app/build/reports/release-smoke}"
PKG=com.cloudbasepredictor
TITLE="Release smoke"
mkdir -p "$OUT"
# shellcheck source=scripts/ci/app-walk.sh
. "$(dirname "${BASH_SOURCE[0]}")/app-walk.sh"

prepare_device
adb uninstall "$PKG" >/dev/null 2>&1 || true
adb install -r "$APK"
adb logcat -c
adb logcat -b crash -c

adb shell am start -W -n "$PKG/.MainActivity"

# Settings: the data source labels are not translated (SettingsScreen).
step tap content-desc Settings 60
step tap text Real
step tap text Simulated
step tap content-desc Back
adb exec-out screencap -p > "$OUT/map.png"

# On a phone the Favorites chip is a star whose name is only its content description, hence `label`.
# Favorites -> add by coordinates in the open Atlantic, away from any launch site.
step tap label Favorites
step tap text "Add manually"
type_into Name Smoke
type_into Coordinates "45.0,-30.0"
step tap text Save

# Picking the favorite opens its forecast; visit every view. The Favorites sheet is the list of
# places, where the name of the favorite opens its forecast.
step tap label Favorites
step tap text Smoke
step see content-desc Stuve 60
for mode in Stuve Wind Cloud Thermic; do
  step tap content-desc "$mode"
  forecast_ready "$mode"
  adb exec-out screencap -p > "$OUT/forecast-$mode.png"
done
finish 0
