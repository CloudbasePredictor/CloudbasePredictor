#!/usr/bin/env bash
# Drives the release app from outside through UI Automator dumps (text and content descriptions);
# sourced by release-smoke.sh and update-check.sh, which set TITLE (for messages), OUT (output
# directory) and PKG first. Every step fails the run with a message when it finds nothing. A script
# that changes the device replaces undo_device, which runs once on every exit, after the logs are kept.
# shellcheck disable=SC2034 # used by the scripts that source this file
finished=""

undo_device() { :; }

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
  set +e
  if [ -z "$finished" ]; then
    echo "::error title=$TITLE::aborted (exit $status) before the walk finished"
    collect >/dev/null
    echo "$TITLE failed; output in $OUT"
  fi
  undo_device || exit 1
}
trap on_exit EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

fail() {
  echo "::error title=$TITLE::$1"
  finish 1
}

# Fails when the app is gone, crashed or logged a linkage error since the logs were last cleared.
app_is_healthy() {
  local status=0 pid
  pid="$(collect)"
  if [ -z "$pid" ]; then
    echo "::error title=$TITLE::$PKG is not running any more"
    status=1
  fi
  if grep -q "Process: $PKG," "$OUT/crash.txt"; then
    echo "::error title=$TITLE::$PKG crashed; see crash.txt"
    sed -n '1,40p' "$OUT/crash.txt"
    status=1
  fi
  if [ -s "$OUT/app.txt" ] && grep -E 'NoClassDefFoundError|NoSuchMethodError|NoSuchFieldError|AbstractMethodError|ExceptionInInitializerError' "$OUT/app.txt"; then
    echo "::error title=$TITLE::the app logged a linkage error; see app.txt"
    status=1
  fi
  return "$status"
}

finish() {
  local status="$1"
  finished=1
  set +e
  app_is_healthy || status=1
  if [ "$status" = 0 ]; then echo "$TITLE passed"; else echo "$TITLE failed; output in $OUT"; fi
  exit "$status"
}

# Waits for the boot and keeps error dialogs of other apps off the screen.
prepare_device() {
  local deadline=$((SECONDS + 300))
  until [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; do
    [ "$SECONDS" -lt "$deadline" ] || fail "the device did not finish booting within 300 s"
    sleep 2
  done
  adb shell settings put global hide_error_dialogs 1
}

start_app() {
  local launch status=0 total
  launch="$(adb shell am start -W -n "$PKG/.MainActivity")" || status=$?
  printf '%s\n' "$launch"
  [ "$status" -eq 0 ] || return "$status"
  [ -n "${GITHUB_STEP_SUMMARY:-}" ] || return 0
  total="$(awk '/^TotalTime:[[:space:]]+[0-9]+[[:space:]]*$/ { print $2 + 0; exit }' <<< "$launch")"
  if [ -n "$total" ]; then
    printf '\n- Android app start: %s ms\n' "$total" 2>/dev/null >> "$GITHUB_STEP_SUMMARY" || true
  fi
}

# Dumps the screen to $OUT/ui.xml. A failed dump ("could not get idle state" while the map redraws)
# leaves the file empty, so nothing is ever matched against the previous screen; callers retry.
dump() {
  adb shell 'rm -f /sdcard/app-walk.xml; uiautomator dump /sdcard/app-walk.xml >/dev/null 2>&1 && cat /sdcard/app-walk.xml 2>/dev/null' \
    > "$OUT/ui.xml" || { : > "$OUT/ui.xml"; return 1; }
  grep -q '<hierarchy' "$OUT/ui.xml" || { : > "$OUT/ui.xml"; return 1; }
}

# Prints the centre of the last node of the last dump whose attribute equals the value. The attribute
# `label` is the text or the content description, and its value may list alternatives: "Save|Done".
find_node() {
  python3 -I - "$OUT/ui.xml" "$1" "$2" <<'PY'
import re
import sys
import xml.etree.ElementTree as ET

path, attr, value = sys.argv[1:]
try:
    attrs, values = ([attr], [value]) if attr != "label" else (["text", "content-desc"], value.split("|"))
    nodes = [n for n in ET.parse(path).iter("node") if any(n.get(a) in values for a in attrs)]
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

# tap|see <attribute> <value> [timeout seconds] [message when it does not appear]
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
    [ "$SECONDS" -lt "$deadline" ] || fail "${5:-$attr=\"$value\" did not appear}"
    sleep 1
  done
}

# The forecast view shows data: the day chips ("Today" first) are drawn only from a loaded
# forecast, while the mode buttons stay on screen in the error state too. The error state has a
# Retry button; it fails the run, with the second argument as the message when there is one.
forecast_ready() {
  local mode="$1" message="${2:-the $1 forecast shows its error state (Retry); see last.png}"
  local deadline=$((SECONDS + 60)) failed=""
  while :; do
    if dump; then
      # Twice in a row: the map behind the opening forecast can show a Retry button of its own.
      if find_node text Retry >/dev/null; then
        [ -z "$failed" ] || fail "$message"
        failed=1
        continue
      fi
      failed=""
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
  step tap label "$1"
  adb shell "n=0; until dumpsys input_method 2>/dev/null | grep -q mInputShown=true || [ \$n -ge 15 ]; do n=\$((n + 1)); sleep 1; done; \
    sleep 2; input text '$2'"
}
