#!/usr/bin/env bash
# Proves that an update keeps what a pilot has saved. For each earlier release it installs the
# published APK (signed again with the key of the candidate), fills it through its own screens,
# installs the candidate over it and checks the data:
# - two favorites are there by name and open their forecast;
# - the units, the theme and the weather model are as chosen;
# - the saved forecast shows with the network off, in every view;
# - the app shows no database message, does not crash and logs no linkage error.
# The favorites and settings also live in preferences and come back from there when the database is
# dropped; the saved forecast does not, so it is what shows a missing migration.
#
# Releases before 1.10.0 kept an encrypted database that the app deletes after the update
# (LegacyDatabaseCleanup). It promises the favorites and settings but not the saved forecast, so
# there the check expects the first two and that the old database is gone.
#
# Only real data is ever saved, so a local stand-in answers for Open-Meteo (open-meteo-stand-in.mjs).
# The candidate downloads one forecast from it too: that runs Ktor, OkHttp and the decoding in the
# minified build. The network of the emulator is off all the time and the stand-in is its HTTP
# proxy, so no request can reach the real service (stand-in-device.sh). Emulators only. Root reads the
# files of the app and never writes them. Every exit undoes the changes and checks that.
#
# Usage: update-check.sh CANDIDATE.apk RELEASES_DIR [output dir]
#   RELEASES_DIR   as earlier-releases.mjs writes it; default output: app/build/reports/release-smoke/update
set -euo pipefail
APK="${1:?usage: update-check.sh CANDIDATE.apk RELEASES_DIR [output dir]}"
RELEASES="${2:?usage: update-check.sh CANDIDATE.apk RELEASES_DIR [output dir]}/releases.tsv"
REPORTS="${3:-app/build/reports/release-smoke/update}"
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
OUT="$REPORTS"
PKG=com.cloudbasepredictor
TITLE="Update check"
mkdir -p "$OUT"
# shellcheck source=scripts/ci/app-walk.sh
. "$HERE/app-walk.sh"
# shellcheck source=scripts/ci/stand-in-device.sh
. "$HERE/stand-in-device.sh"

# What the steps look for: texts or content descriptions. They are the same in every release so far;
# when a screen changes, add its new label here with "|" and keep the old one for earlier releases.
MAP="Map layer"
SETTINGS="Settings"
BACK="Back"
FAVORITES="Favorites"
ADD_FAVORITE="Add manually"
NAME="Name"
COORDINATES="Coordinates"
SAVE="Save"
UNITS_BEFORE="Metric (km/h)|Metric (m/s)"
UNITS="Imperial (mph, ft)"
THEME_BEFORE="Auto (system)"
THEME="Dark"
MODEL_BEFORE="ICON Seamless"
MODEL="GFS Seamless"
VIEWS="Stuve Wind Cloud Thermic"
DATABASE_MESSAGES='Database Error|Clear Database'

FIRST=Alpha
FIRST_AT="45.0,-30.0"
SECOND=Bravo
SECOND_AT="46.0,-31.0"

SERVED=""
work=""
changed=""

require_emulator
[ -s "$RELEASES" ] || fail "no earlier release to update from ($RELEASES)"

# Without an active network nothing but the proxy on the loopback can be reached.
network() {
  local mode=disable wanted=on state now deadline=$((SECONDS + 90))
  [ "$1" = on ] || { mode=enable; wanted=off; }
  adb shell cmd connectivity airplane-mode "$mode"
  while :; do
    state="$(adb shell dumpsys connectivity)" || state=""
    case "$state" in
      *"Active default network: none"*) now=off ;;
      *"Active default network: "*) now=on ;;
      *) now=unknown ;;
    esac
    [ "$now" != "$wanted" ] || return 0
    [ "$SECONDS" -lt "$deadline" ] || return 1
    sleep 1
  done
}

# Undoes everything and then looks: a proxy or a CA left behind on a shared emulator fails the run.
# shellcheck disable=SC2317,SC2329 # called by the EXIT trap in app-walk.sh
undo_device() {
  local left=""
  if [ -n "$changed" ]; then
    left="$(undo_stand_in)"
    [ -n "$was_offline" ] || network on || left="$left network"
    [ -n "$was_root" ] || { adb unroot >/dev/null; adb wait-for-device; }
  fi
  [ -z "$work" ] || rm -rf /tmp/cloudbase-update-check
  if [ -n "$left" ]; then
    echo "::error title=$TITLE::not undone on the emulator:$left; reboot it before anything else uses it"
    return 1
  fi
}

# Waits until the stand-in has served that place, or "place model", to that version of the app.
wait_served() {
  local at="$1" version="$2" deadline=$((SECONDS + 45))
  until grep -qE "^served ${at//./\\.} (.* )?CloudbasePredictor/${version//./\\.} " "$SERVED"; do
    [ "$SECONDS" -lt "$deadline" ] || fail "v$version did not get the forecast of $at from the stand-in; see stand-in.log"
    sleep 1
  done
  echo "served $at to v$version"
}

# Copies the database out and says what it holds, for the messages; empty for an encrypted one.
describe_database() {
  local name=cloudbase.db part
  for part in "$name" "$name-wal"; do
    adb exec-out "cat /data/data/$PKG/databases/$part 2>/dev/null" > "$work/$part"
  done
  python3 -I - "$work/$name" <<'PY'
import sqlite3
import sys

try:
    db = sqlite3.connect(sys.argv[1])
    version = db.execute("PRAGMA user_version").fetchone()[0]
    forecasts, places = (db.execute(f"SELECT COUNT(*) FROM {t}").fetchone()[0] for t in ("forecast_cache", "saved_places"))
    print(f"schema {version}, {forecasts} saved forecast(s), {places} place(s)")
except sqlite3.Error as error:
    print(f"unreadable ({error})")
PY
}

has_file() { [ "$(adb shell "[ -e /data/data/$PKG/$1 ] && echo yes" | tr -d '\r')" = yes ]; }

start_app() { adb shell am start -W -n "$PKG/.MainActivity" >/dev/null; }

no_database_message() {
  ! grep -qE "text=\"($DATABASE_MESSAGES)\"" "$OUT/ui.xml" || fail "after the update from v$1 the app shows a database message; see last.png"
}

# Presses Back once and waits until the list of places is gone: a second Back would leave the app.
close_favorites() {
  local deadline=$((SECONDS + 30))
  adb shell input keyevent KEYCODE_BACK
  until dump && ! find_node label "$ADD_FAVORITE" >/dev/null; do
    [ "$SECONDS" -lt "$deadline" ] || fail "the list of places did not close"
    sleep 1
  done
}

# From the map. The app opens the list of places by itself some time after its start, so both of
# these look again after every action until they are where they should be.
open_settings() {
  local deadline=$((SECONDS + 90)) xy
  until dump && find_node label "$THEME_BEFORE|$THEME" >/dev/null; do
    [ "$SECONDS" -lt "$deadline" ] || fail "Settings did not open (\"$SETTINGS\")"
    if find_node label "$ADD_FAVORITE" >/dev/null; then
      close_favorites
    elif xy="$(find_node label "$SETTINGS")"; then
      # shellcheck disable=SC2086 # "x y"
      adb shell input tap $xy
    else
      dismiss_foreign_anr || true
    fi
    sleep 1
  done
  echo "opened Settings"
}

# The forecast has a button with the same label that edits the favorite, so only the map's counts.
open_favorites() {
  local deadline=$((SECONDS + 90)) xy
  until dump && find_node label "$ADD_FAVORITE" >/dev/null; do
    [ "$SECONDS" -lt "$deadline" ] || fail "the list of places did not open (\"$MAP\", \"$FAVORITES\", \"$ADD_FAVORITE\")"
    if find_node label "$MAP" >/dev/null && xy="$(find_node label "$FAVORITES")"; then
      # shellcheck disable=SC2086 # "x y"
      adb shell input tap $xy
    else
      dismiss_foreign_anr || true
    fi
    sleep 1
  done
  echo "opened the list of places"
}

# Waits until both forecasts are stored, which is after the app shows them, and sets DATABASE.
wait_saved() {
  local version="$1" schema="$2" deadline=$((SECONDS + 30))
  while :; do
    DATABASE="$(describe_database)"
    case "$DATABASE" in "schema $schema, "[2-9]*) break ;; esac
    [ "$SECONDS" -lt "$deadline" ] || fail "v$version had not saved both forecasts before the update: $DATABASE"
    sleep 1
  done
}

add_favorite() {
  open_favorites
  step tap label "$ADD_FAVORITE"
  type_into "$NAME" "$1"
  type_into "$COORDINATES" "$2"
  step tap label "$SAVE"
}

choose() {
  step tap label "$1"
  step tap label "$2"
  step see label "$2"
}

fill() {
  local version="$1"
  start_app
  open_settings
  choose "$THEME_BEFORE" "$THEME"
  choose "$UNITS_BEFORE" "$UNITS"
  step tap label "$BACK"
  add_favorite "$FIRST" "$FIRST_AT"
  add_favorite "$SECOND" "$SECOND_AT"
  open_favorites
  step tap label "$FIRST"
  wait_served "$FIRST_AT" "$version"
  forecast_ready "first"
  choose "$MODEL_BEFORE" "$MODEL"
  wait_served "$FIRST_AT gfs_seamless" "$version"
  forecast_ready "$MODEL"
  adb exec-out screencap -p > "$OUT/before.png"
}

check_from() {
  local version="$1" schema="$2" apk="$3" encrypted="" before after view lost served
  OUT="$REPORTS/from-v$version"
  mkdir -p "$OUT"
  # The stand-in opens the file for each line, so every release gets a log of its own.
  SERVED="$OUT/stand-in.log"
  : > "$SERVED"
  ln -sf "$(realpath "$SERVED")" "$work/requests.log"
  echo "== v$version (schema $schema)"
  adb uninstall "$PKG" >/dev/null 2>&1 || true
  adb install --no-incremental "$apk" >/dev/null
  set_proxy "127.0.0.1:$STAND_IN_PORT"
  fill "$version"
  # Leaving the app first lets it write its preferences, as before any update from a store.
  adb shell input keyevent KEYCODE_HOME
  sleep 2
  if has_file databases/cloudbase_predictor.db; then
    encrypted=1
    before="encrypted database"
  else
    wait_saved "$version" "$schema"
    before="$DATABASE"
  fi
  echo "before: $before"

  # The update, and the first start with the network off.
  set_proxy :0
  adb logcat -c
  adb logcat -b crash -c
  adb install -r --no-incremental "$APK" >/dev/null
  served="$(grep -c '^served ' "$SERVED" || true)"
  start_app
  open_settings
  no_database_message "$version"
  step see label "$THEME" 30 "the update from v$version lost the theme: Settings does not show \"$THEME\""
  step see label "$UNITS" 30 "the update from v$version lost the units: Settings does not show \"$UNITS\""
  step tap label "$BACK"
  open_favorites
  step see label "$SECOND" 30 "the update from v$version lost the favorite $SECOND"
  step see label "$FIRST" 30 "the update from v$version lost the favorite $FIRST"
  no_database_message "$version"

  if [ -n "$encrypted" ]; then
    ! has_file databases/cloudbase_predictor.db || fail "the encrypted database of v$version is still there after the update"
    after="$(describe_database)"
    set_proxy "127.0.0.1:$STAND_IN_PORT"
    lost="after the update from v$version the favorite $FIRST does not load its forecast"
  else
    after="$(describe_database)"
    lost="the update from v$version lost the saved forecast of $FIRST: $before before, $after after"
  fi
  echo "after: $after"
  step tap label "$FIRST"
  step see label "${VIEWS%% *}" 60
  for view in $VIEWS; do
    step tap label "$view"
    forecast_ready "$view" "$lost"
    adb exec-out screencap -p > "$OUT/after-$view.png"
  done
  step see label "$MODEL" 30 "the update from v$version lost the weather model: the forecast does not show \"$MODEL\""

  [ -n "$encrypted" ] || [ "$(grep -c '^served ' "$SERVED" || true)" = "$served" ] \
    || fail "the app got a forecast from the stand-in while it should be offline; see stand-in.log"

  # A new forecast over the network path, through the stand-in.
  set_proxy "127.0.0.1:$STAND_IN_PORT"
  adb shell input keyevent KEYCODE_BACK
  open_favorites
  step tap label "$SECOND"
  wait_served "$SECOND_AT" "$CANDIDATE"
  step see label "$SECOND"
  forecast_ready "downloaded"
  no_database_message "$version"
  app_is_healthy || finish 1
  echo "Update from v$version keeps the data"
}

prepare_device
was_root=""
[ "$(adb shell id -u | tr -d '\r')" != 0 ] || was_root=1
was_offline=""
[ "$(adb shell settings get global airplane_mode_on | tr -d '\r')" != 1 ] || was_offline=1
mkdir -m 700 /tmp/cloudbase-update-check \
  || fail "/tmp/cloudbase-update-check exists: another run is using it or was killed; delete it if none is running"
work=/tmp/cloudbase-update-check
changed=1
root_adb
network off || fail "the network of the emulator did not go off"
trust_stand_in -days 2
start_stand_in "$HERE/../../app/src/main/assets/simulated/brauneck_showcase.json" "$work/requests.log"
CANDIDATE="$(sed -n 's/^ *versionName = "\(.*\)"$/\1/p' "$HERE/../../app/build.gradle.kts")"
checked=0
while IFS=$'\t' read -r version schema apk _ <&3; do
  started=$SECONDS
  check_from "$version" "$schema" "$apk"
  checked=$((checked + 1))
  echo "v$version took $((SECONDS - started)) s"
done 3< "$RELEASES"
[ "$checked" -gt 0 ] || fail "no earlier release was checked"
echo "Checked the update from $checked earlier releases"
finish 0
