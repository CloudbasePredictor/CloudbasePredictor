#!/usr/bin/env bash
# Captures the app for the picture set (docs/store/README.md): starts the stand-in for Open-Meteo with
# the recorded days on the emulator, runs capture-screenshots.mjs and undoes every change again. The
# app is uninstalled first and at the end, so its data on the emulator is lost.
#
# Usage: capture-pictures.sh APK   (a published release for the ABI of the emulator)
set -euo pipefail
APK="${1:?usage: capture-pictures.sh APK}"
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
LOG="$HERE/../../build/store/requests.log"
PKG=com.cloudbasepredictor
fail() { echo "capture-pictures.sh: $1" >&2; exit 1; }
# shellcheck source=scripts/ci/stand-in-device.sh
. "$HERE/../ci/stand-in-device.sh"

[ -s "$APK" ] || fail "no APK $APK"
require_emulator
mkdir -p "$(dirname "$LOG")"
: > "$LOG"
mkdir -m 700 /tmp/cloudbase-pictures \
  || fail "/tmp/cloudbase-pictures exists: another run is using it or was killed; delete it if none is running"
work=/tmp/cloudbase-pictures

undo() {
  local status=$? left
  set +e
  left="$(undo_stand_in)"
  adb unroot >/dev/null
  adb wait-for-device
  rm -rf /tmp/cloudbase-pictures
  [ -z "$left" ] || fail "not undone on the emulator:$left; reboot it before anything else uses it"
  exit "$status"
}
trap undo EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

root_adb
# Valid from the first recorded day, to which the device clock is set, until tomorrow.
trust_stand_in -not_before 20250601000000Z -not_after "$(date -u -d tomorrow +%Y%m%d%H%M%SZ)"
start_stand_in "$HERE/recorded-days" "$LOG"
node "$HERE/capture-screenshots.mjs" "$APK" "127.0.0.1:$STAND_IN_PORT"
