#!/usr/bin/env bash
# Signs an unsigned app bundle with one key of a keystore, the JAR signature Google Play expects.
#
# Usage: sign-bundle.sh <keystore> <alias> <unsigned.aab> <signed.aab>
#
# The passwords come from the environment, never from the command line: SIGN_STORE_PASSWORD, and
# SIGN_KEY_PASSWORD when the key password differs (a PKCS12 keystore uses one password for both).
# An input that already carries a signature is refused, so a bundle never ends up with two signers.
set -euo pipefail

if [ "$#" -ne 4 ]; then
  echo "usage: sign-bundle.sh <keystore> <alias> <unsigned.aab> <signed.aab>" >&2
  exit 2
fi
keystore="$1"
alias="$2"
input="$3"
output="$4"

[ -s "$keystore" ] || { echo "error: keystore $keystore is missing or empty" >&2; exit 1; }
[ -f "$input" ] || { echo "error: $input does not exist" >&2; exit 1; }
[ -n "${SIGN_STORE_PASSWORD:-}" ] || { echo "error: SIGN_STORE_PASSWORD is empty" >&2; exit 1; }
if [ -z "${SIGN_KEY_PASSWORD:-}" ]; then
  SIGN_KEY_PASSWORD="$SIGN_STORE_PASSWORD"
fi
export SIGN_STORE_PASSWORD SIGN_KEY_PASSWORD

# Captured first, then matched: see verify-signature.sh on SIGPIPE with grep -q.
verdict="$(jarsigner -verify "$input" 2>&1 || true)"
case "$verdict" in
  *"jar is unsigned"*) ;;
  *)
    echo "error: $input is not an unsigned bundle; jarsigner reported:" >&2
    head -n 5 <<<"$verdict" >&2
    exit 1
    ;;
esac

if ! result="$(jarsigner -keystore "$keystore" -storepass:env SIGN_STORE_PASSWORD \
  -keypass:env SIGN_KEY_PASSWORD -signedjar "$output" "$input" "$alias" 2>&1)"; then
  echo "error: jarsigner could not sign $input with key ${alias}:" >&2
  printf '%s\n' "$result" >&2
  exit 1
fi
echo "signed  $(basename "$output")  with key ${alias}"
