#!/usr/bin/env bash
# Scans the git history and the working tree (tracked and new files) for secrets with gitleaks.
# Rules and allowlist: .gitleaks.toml. Both scans run; either finding fails.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT"
gitleaks="$(bash scripts/ci/pinned-tool.sh gitleaks)"
status=0
echo "== gitleaks: history"
"$gitleaks" git --no-banner --redact --exit-code 1 --config .gitleaks.toml . || status=1
echo "== gitleaks: working tree"
tree="$(mktemp -d)"
trap 'rm -rf -- "$tree"' EXIT
git ls-files -z --cached --others --exclude-standard | while IFS= read -r -d '' f; do
  if [ -f "$f" ]; then printf '%s\0' "$f"; fi
done | tar --null -T - -cf - | tar -xf - -C "$tree"
"$gitleaks" dir --no-banner --redact --exit-code 1 --config .gitleaks.toml "$tree" || status=1
exit "$status"
