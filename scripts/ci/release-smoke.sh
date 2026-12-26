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
# network path of real data (Ktor, OkHttp, content negotiation), which needs the live service.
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
DUMP=/sdcard/release-smoke.xml
mkdir -p "$OUT"
finished=""

# Keeps what explains a failure: the screen, the crash log, the whole log and the app's own log.
collect() {
  local pid
  adb exec-out screencap -p > "$OUT/last.png" 2>/dev/null || true
  adb logcat -d -b crash > "$OUT/crash.txt" 2>/dev/null || true
  adb logcat -d > "$OUT/logcat.txt" 2>/dev/null || true
  pid="$(adb shell pidof "$PKG" 2>/dev/null | tr -d '\r' || true)"
  [ -z "$pid" ] || adb logcat -d --pid="$pid" > "$OUT/app.txt" 2>/dev/null || true
  printf '%s' "$pid"
}

# An adb command that failed under `set -e` ends the run here, with the same output kept.
# shellcheck disable=SC2317,SC2329 # invoked by the EXIT trap
on_exit() {
  local status=$?
  [ -z "$finished" ] || return 0
  set +e
  echo "::error title=Release smoke::aborted (exit $status) before the walk finished"
  collect >/dev/null
  echo "Release smoke failed; output in $OUT"
}
trap on_exit EXIT

fail() {
  echo "::error title=Release smoke::$1"
  finish 1
}

finish() {
  local status="$1" pid
  finished=1
  set +e
  pid="$(collect)"
  if [ -z "$pid" ]; then
    echo "::error title=Release smoke::$PKG is not running any more"
    status=1
  fi
  if grep -q "Process: $PKG," "$OUT/crash.txt"; then
    echo "::error title=Release smoke::$PKG crashed; see crash.txt"
    sed -n '1,40p' "$OUT/crash.txt"
    status=1
  fi
  if [ -s "$OUT/app.txt" ] && grep -E 'NoClassDefFoundError|NoSuchMethodError|NoSuchFieldError|AbstractMethodError|ExceptionInInitializerError' "$OUT/app.txt"; then
    echo "::error title=Release smoke::the app logged a linkage error; see app.txt"
    status=1
  fi
  if [ "$status" = 0 ]; then echo "Release smoke passed"; else echo "Release smoke failed; output in $OUT"; fi
  exit "$status"
}

boot_deadline=$((SECONDS + 300))
until [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; do
  [ "$SECONDS" -lt "$boot_deadline" ] || fail "the device did not finish booting within 300 s"
  sleep 2
done
adb shell settings put global hide_error_dialogs 1
adb uninstall "$PKG" >/dev/null 2>&1 || true
adb install -r "$APK"
adb logcat -c
adb logcat -b crash -c

# Dumps the screen to $OUT/ui.xml. A failed dump ("could not get idle state" while the map redraws)
# leaves the file empty, so nothing is ever matched against the previous screen; callers retry.
dump() {
  : > "$OUT/ui.xml"
  adb shell rm -f "$DUMP"
  adb shell uiautomator dump "$DUMP" >/dev/null 2>&1 || return 1
  adb exec-out cat "$DUMP" > "$OUT/ui.xml" || { : > "$OUT/ui.xml"; return 1; }
  grep -q '<hierarchy' "$OUT/ui.xml" || { : > "$OUT/ui.xml"; return 1; }
}

# Prints the centre of the last node of the last dump whose attribute equals the value; `label` is the
# text or the content description, for buttons that show only their icon when space is short.
find_node() {
  python3 -I - "$OUT/ui.xml" "$1" "$2" <<'PY'
import re
import sys
import xml.etree.ElementTree as ET

path, attr, value = sys.argv[1:]
try:
    attrs = ["text", "content-desc"] if attr == "label" else [attr]
    nodes = [n for n in ET.parse(path).iter("node") if value in map(n.get, attrs)]
except ET.ParseError:
    sys.exit(1)
if not nodes:
    sys.exit(1)
x1, y1, x2, y2 = map(int, re.findall(r"\d+", nodes[-1].get("bounds", "")))
print((x1 + x2) // 2, (y1 + y2) // 2)
PY
}

# A slow emulator sometimes shows "System UI isn't responding" over the app; wait it out. A dialog
# about this app is left alone: hide_error_dialogs makes the system kill it, which fails the run.
dismiss_foreign_anr() {
  local xy
  grep -q 'android:id/aerr_wait' "$OUT/ui.xml" 2>/dev/null || return 1
  grep -q 'text="Cloudbase Predictor' "$OUT/ui.xml" && return 1
  xy="$(find_node resource-id android:id/aerr_wait)" || return 1
  # shellcheck disable=SC2086 # "x y"
  adb shell input tap $xy
  echo "Dismissed a system ANR dialog"
}

# tap|see <attribute> <value> [timeout seconds]
step() {
  local action="$1" attr="$2" value="$3" deadline=$((SECONDS + ${4:-30})) xy
  while :; do
    if dump && xy="$(find_node "$attr" "$value")"; then
      if [ "$action" = tap ]; then
        # shellcheck disable=SC2086 # "x y"
        adb shell input tap $xy
      fi
      echo "$action $attr=$value"
      return 0
    fi
    dismiss_foreign_anr || true
    [ "$SECONDS" -lt "$deadline" ] || fail "$attr=\"$value\" did not appear"
    sleep 1
  done
}

# The forecast view shows data: the day chips ("Today" first) are drawn only from a loaded
# forecast, while the mode buttons stay on screen in the error state too. The error state has a
# Retry button; it fails the run at once.
forecast_ready() {
  local mode="$1" deadline=$((SECONDS + 60))
  while :; do
    if dump; then
      find_node text Retry >/dev/null && fail "the $mode forecast shows its error state (Retry); see last.png"
      if find_node text Today >/dev/null; then
        echo "ready $mode"
        return 0
      fi
    fi
    dismiss_foreign_anr || true
    [ "$SECONDS" -lt "$deadline" ] || fail "the $mode forecast did not load (no day chips)"
    sleep 1
  done
}

# Taps a text field by its label and types into it. Keys sent while the keyboard is still coming
# up were seen to arrive twice ("SSmoke"), so it waits for the keyboard first.
type_into() {
  local label="$1" value="$2" deadline
  step tap text "$label"
  deadline=$((SECONDS + 15))
  until adb shell dumpsys input_method | grep -q 'mInputShown=true'; do
    [ "$SECONDS" -lt "$deadline" ] || break
    sleep 1
  done
  sleep 2
  adb shell input text "$value"
}

adb shell am start -W -n "$PKG/.MainActivity"

# Settings: the data source labels are not translated (SettingsScreen).
step tap content-desc Settings 60
step tap text Real
step tap text Simulated
step tap content-desc Back
adb exec-out screencap -p > "$OUT/map.png"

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
