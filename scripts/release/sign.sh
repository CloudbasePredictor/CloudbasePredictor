#!/usr/bin/env bash
# Signs unsigned release APKs and App Bundles with one key, as the Gradle build does with a signing
# configuration.
# Usage: sign.sh <output directory> <file.apk|file.aab>...
#   The signed copies keep their names. A file that the output directory already has is refused.
# Needs KEYSTORE_BASE64, KEYSTORE_PASSWORD and KEY_ALIAS. KEY_PASSWORD is optional: a PKCS12 keystore
# uses one password for the store and the key.
# The keystore is on disk only while this script runs, also when it fails.
set -euo pipefail
[ "$#" -ge 2 ] || { echo "usage: sign.sh <output directory> <file.apk|file.aab>..." >&2; exit 2; }
out=$1
shift

for name in KEYSTORE_BASE64 KEYSTORE_PASSWORD KEY_ALIAS; do
  [ -n "${!name:-}" ] || { printf '::error title=Missing signing secret::%s is empty.\n' "$name" >&2; exit 1; }
done
export KEYSTORE_PASSWORD KEY_PASSWORD="${KEY_PASSWORD:-$KEYSTORE_PASSWORD}"

for file in "$@"; do
  case "$file" in
    *.apk | *.aab) ;;
    *) echo "error: $file is neither an .apk nor an .aab" >&2; exit 2 ;;
  esac
  [ -s "$file" ] || { echo "error: $file is missing or empty" >&2; exit 1; }
  [ ! -e "$out/$(basename "$file")" ] || { echo "error: $out already has $(basename "$file")" >&2; exit 1; }
done

# The newest stable Build Tools; a preview such as 37.0.0-rc2 only when there is no other.
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
[ -n "$sdk" ] || { echo "error: ANDROID_HOME is not set" >&2; exit 1; }
all="$(find "$sdk/build-tools" -mindepth 2 -maxdepth 2 -name apksigner | sort -V)"
apksigner="$(grep -v -- '-rc[^/]*/apksigner$' <<<"$all" | tail -n 1 || true)"
[ -n "$apksigner" ] || apksigner="$(tail -n 1 <<<"$all")"
[ -n "$apksigner" ] || { echo "error: no apksigner under $sdk/build-tools" >&2; exit 1; }
zipalign="$(dirname "$apksigner")/zipalign"

mkdir -p "$out"
work="$(mktemp -d "${RUNNER_TEMP:-/tmp}/cloudbase-sign.XXXXXX")"
trap 'rm -rf -- "$work"' EXIT
(umask 077 && base64 -d <<<"$KEYSTORE_BASE64" > "$work/keystore")
unset KEYSTORE_BASE64

for file in "$@"; do
  signed="$out/$(basename "$file")"
  case "$file" in
    *.apk)
      # Scheme v2 alone, as the Android Gradle Plugin signs for this minSdk.
      "$apksigner" sign --ks "$work/keystore" --ks-key-alias "$KEY_ALIAS" \
        --ks-pass env:KEYSTORE_PASSWORD --key-pass env:KEY_PASSWORD \
        --v1-signing-enabled false --v2-signing-enabled true \
        --v3-signing-enabled false --v4-signing-enabled false \
        --alignment-preserved true --out "$signed" "$file" < /dev/null
      "$zipalign" -c -P 16 4 "$signed" || { echo "error: $signed is not aligned to 16 KB pages" >&2; exit 1; }
      ;;
    *.aab)
      jarsigner -keystore "$work/keystore" -storepass:env KEYSTORE_PASSWORD -keypass:env KEY_PASSWORD \
        -digestalg SHA-256 -sigalg SHA256withRSA -signedjar "$signed" "$file" "$KEY_ALIAS" < /dev/null
      ;;
  esac
done
