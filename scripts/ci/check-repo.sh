#!/usr/bin/env bash
# Repository rules for tracked and new files: no signing keys, local configuration or build
# outputs, and no file larger than 1 MiB. Reports every violation.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT"
mapfile -d '' files < <(git ls-files -z --cached --others --exclude-standard)
status=0
fail() { printf '::error file=%s::%s\n' "$1" "$2"; status=1; }
for f in "${files[@]}"; do
  [ -f "$f" ] || continue
  case "${f##*/}" in
    *.jks|*.keystore|*.p12|*.pfx|*.pem|*.key|id_rsa*|id_ecdsa*|id_ed25519*|.env|.env.*|\
    local.properties|keystore.properties|signing.properties|google-services.json)
      fail "$f" "signing keys and local configuration must not be in the repository" ;;
    *.apk|*.aab|*.apks)
      fail "$f" "build outputs must not be in the repository" ;;
  esac
  if [ "$(stat -c %s "$f")" -gt 1048576 ]; then
    fail "$f" "file is larger than 1 MiB"
  fi
done
exit "$status"
