#!/usr/bin/env bash
# Fails when an exported database schema that a release has is changed or missing: a phone with that
# release already has the old one, so a change needs a new version and a migration. Needs the version
# tags and the history of HEAD. The unit test job checks that the exported files match the code
# (android-verify.yml), and DatabaseMigrationTest runs the migrations.
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/../.."
SCHEMAS=app/schemas/com.cloudbasepredictor.data.local.AppDatabase
# The newest release holds the schemas of all before it, which this check has kept.
tag="$(git tag --merged HEAD --list 'v[0-9]*' --sort=-version:refname | sed -n 1p)"
[ -n "$tag" ] || { echo "::error::no release tag in the history; fetch the tags and the full history"; exit 1; }
changed="$(git diff --name-only --no-renames --diff-filter=a "$tag" -- "$SCHEMAS")"
[ -z "$changed" ] || {
  while IFS= read -r file; do
    printf '::error file=%s::the schema of %s is not the one of %s any more; raise the database version and add a migration instead\n' \
      "$file" "$(basename "$file" .json)" "$tag"
  done <<< "$changed"
  exit 1
}
echo "The database schemas of $tag are unchanged"
