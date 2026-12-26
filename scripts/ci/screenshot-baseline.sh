#!/usr/bin/env bash
# Downloads the screenshots artifact NAME of the newest successful periodic.yml run on master that
# still has it into DIR, and prints which run and commit it came from. The current run
# (GITHUB_RUN_ID) is never its own baseline, so a nightly run compares with an earlier one. Most
# scheduled runs are skipped because their commit already passed and have no artifacts, so it walks
# back until one has.
# Usage: screenshot-baseline.sh NAME DIR   (GH_TOKEN and GH_REPO set; needs actions: read)
set -euo pipefail
name="${1:?usage: screenshot-baseline.sh NAME DIR}"
dir="${2:?usage: screenshot-baseline.sh NAME DIR}"
current="${GITHUB_RUN_ID:-}"
runs="$(gh run list --workflow periodic.yml --branch master --status success --limit 50 \
  --json databaseId,headSha --jq '.[] | "\(.databaseId) \(.headSha)"')"
while read -r id sha; do
  if [ -z "$id" ] || [ "$id" = "$current" ]; then continue; fi
  found="$(gh api "repos/$GH_REPO/actions/runs/$id/artifacts" \
    --jq "[.artifacts[] | select(.name == \"$name\" and (.expired | not))] | length")"
  if [ "$found" != 0 ]; then
    gh run download "$id" --name "$name" --dir "$dir"
    echo "Baseline: \`$name\` of run https://github.com/$GH_REPO/actions/runs/$id on master at $sha."
    exit 0
  fi
done <<< "$runs"
echo "No earlier successful periodic run on master has a \`$name\` artifact; nothing to compare with."
