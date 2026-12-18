#!/usr/bin/env bash
# Checks an Android developer verification APK before it is uploaded to the Console: its package name,
# and that assets/adi-registration.properties holds exactly the snippet. The signature is checked by
# verify-signature.sh.
#
# Usage: verify-registration-apk.sh <file.apk> <package name> <snippet>
set -euo pipefail

[ "$#" -eq 3 ] || { echo "usage: verify-registration-apk.sh <file.apk> <package name> <snippet>" >&2; exit 2; }
apk="$1"
package="$2"
snippet="$3"
[ -f "$apk" ] || { echo "error: $apk does not exist" >&2; exit 1; }

sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
aapt2="$(command -v aapt2 || true)"
if [ -z "$aapt2" ] && [ -n "$sdk" ]; then
  aapt2="$(find "$sdk/build-tools" -mindepth 2 -maxdepth 2 -name aapt2 2>/dev/null | sort -V | tail -n 1)"
fi
[ -n "$aapt2" ] || { echo "error: aapt2 not on PATH and not under \$ANDROID_HOME/build-tools" >&2; exit 1; }

status=0

# Captured first: a reader that stops early would kill aapt2 with SIGPIPE under pipefail.
badging="$("$aapt2" dump badging "$apk")"
actual="$(sed -n "1s/^package: name='\([^']*\)'.*/\1/p" <<<"$badging")"
if [ "$actual" = "$package" ]; then
  echo "package  $actual"
else
  echo "error: package name is '${actual}', expected '${package}'" >&2
  status=1
fi

if cmp -s <(printf '%s' "$snippet") <(unzip -p "$apk" assets/adi-registration.properties); then
  echo "asset    assets/adi-registration.properties matches the snippet"
else
  echo "error: assets/adi-registration.properties is missing or differs from the snippet" >&2
  status=1
fi

exit "$status"
