#!/usr/bin/env bash
# Runs F-Droid's `fdroid scanner` over the committed source (git archive HEAD): it reports
# non-free dependencies and bundled binaries that would block an F-Droid build.
# fdroidserver and its dependencies are installed from the hash-pinned PyPI files in
# scripts/ci/fdroid/ into a fresh virtual environment. Needs CPython 3.12 or 3.13.
# Usage: fdroid-scan.sh [work-dir]   (default: a new temporary directory)
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
app=com.cloudbasepredictor
work="${1:-$(mktemp -d)}"
mkdir -p "$work"
python="${PYTHON:-python3}"
"$python" -m venv "$work/venv"
venv="$work/venv/bin"
"$venv/python" -m pip install --quiet --require-hashes --only-binary=:all: --no-deps \
  -r "$ROOT/scripts/ci/fdroid/build-requirements.txt"
# Source-only releases are built with the pinned backend above, without reusing cached builds.
"$venv/python" -m pip install --quiet --require-hashes --no-build-isolation --no-deps --no-cache-dir \
  --only-binary=:all: --no-binary=args,clint,fdroidserver,sdkmanager \
  -r "$ROOT/scripts/ci/fdroid/requirements.txt"
"$venv/python" -m pip check

scan="$work/scan"
mkdir -p "$scan/metadata" "$scan/build/$app"
# The scanner deletes Gradle wrapper files, so it gets a disposable copy of the committed tree.
git -C "$ROOT" archive HEAD | tar -x -C "$scan/build/$app"
printf '{}\n' > "$scan/metadata/$app.yml"
cd "$scan"
export XDG_CACHE_HOME="$scan/cache"
# Refresh separately, so a failed signature download fails the scan. It is one file from GitLab Pages,
# fetched without a timeout or retry of its own.
for wait in 10 30 0; do
  if timeout 60 "$venv/fdroid" scanner --refresh; then break; fi
  if [ "$wait" = 0 ]; then
    echo "fdroid-scan.sh: F-Droid's scanner signatures could not be downloaded; the source was not scanned" >&2
    exit 1
  fi
  sleep "$wait"
done
status=0
"$venv/fdroid" scanner "$app" 2>&1 | tee "$work/scan.log" || status=$?
# fdroidserver 2.4.6 exits 0 after a source scan, also when it found problems or logged a scan exception.
if grep -Eq '^[0-9]+ problems found$|WARNING: (Could not scan app |VCS error while scanning app )' "$work/scan.log"; then
  status=1
fi
exit "$status"
