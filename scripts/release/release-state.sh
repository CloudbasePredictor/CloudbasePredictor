#!/usr/bin/env bash
# Prints "absent" when the tag has no GitHub Release yet, or "published" when it has one with exactly
# the given files. Fails for anything in between, which needs a person: a draft that an interrupted
# run left, or a published release with other files. Files of a release are never added or replaced.
# Usage: release-state.sh <tag> <file name>...
# Needs GITHUB_REPOSITORY and GH_TOKEN with write access: GitHub shows drafts to no one else.
set -euo pipefail
[ "$#" -ge 2 ] || { echo "usage: release-state.sh <tag> <file name>..." >&2; exit 2; }
tag=$1
shift

releases="$(gh api --paginate --slurp "repos/$GITHUB_REPOSITORY/releases?per_page=100" |
  jq -e --arg tag "$tag" '[.[][] | select(.tag_name == $tag)]')"
if [ "$(jq length <<<"$releases")" -eq 0 ]; then
  echo absent
  exit
fi
if [ "$(jq 'any(.[]; .draft)' <<<"$releases")" = true ]; then
  echo "::error title=Draft release::$tag has a draft GitHub Release, left by an interrupted run. Delete the draft (not the tag) and re-run the failed job." >&2
  exit 1
fi
expected="$(printf '%s\n' "$@" | LC_ALL=C sort)"
actual="$(jq -r '.[].assets[] | select(.state == "uploaded") | .name' <<<"$releases" | LC_ALL=C sort)"
if [ "$actual" != "$expected" ]; then
  echo "::error title=Release with other files::The published GitHub Release $tag does not have exactly the files of this build. Nothing was changed." >&2
  diff <(printf '%s\n' "$expected") <(printf '%s\n' "$actual") >&2 || true
  exit 1
fi
echo published
