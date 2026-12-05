#!/usr/bin/env bash
# Compares the permissions of release APKs with config/android-release-permissions.txt. Libraries
# can add permissions through manifest merging, which no source diff shows; a change here must be
# reviewed and the snapshot updated in the same pull request.
# Usage: check-permissions.sh <apk...>
#   To update the snapshot: check-permissions.sh --update <apk>
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
snapshot="$ROOT/config/android-release-permissions.txt"
update=false
if [ "${1:-}" = --update ]; then
  update=true
  shift
fi
[ "$#" -gt 0 ] || { printf 'usage: check-permissions.sh [--update] <apk...>\n' >&2; exit 2; }
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
[ -n "$sdk" ] || { printf 'check-permissions: ANDROID_HOME is not set\n' >&2; exit 1; }
aapt2="$(find "$sdk/build-tools" -mindepth 2 -maxdepth 2 -name aapt2 | sort -V | tail -n 1)"
[ -n "$aapt2" ] || { printf 'check-permissions: no aapt2 under %s/build-tools\n' "$sdk" >&2; exit 1; }

permissions() {
  "$aapt2" dump permissions "$1" | sed -n "s/^uses-permission[^:]*: name='\([^']*\)'.*/\1/p" | LC_ALL=C sort -u
}

if "$update"; then
  permissions "$1" > "$snapshot"
  printf 'Updated %s\n' "${snapshot#"$ROOT"/}"
  exit 0
fi
status=0
for apk in "$@"; do
  if ! diff -u --label "${snapshot#"$ROOT"/}" --label "$apk" "$snapshot" <(permissions "$apk"); then
    printf '::error file=%s::release permissions differ from %s; review the change, then run scripts/android/check-permissions.sh --update <apk>\n' \
      "$apk" "${snapshot#"$ROOT"/}"
    status=1
  fi
done
exit "$status"
