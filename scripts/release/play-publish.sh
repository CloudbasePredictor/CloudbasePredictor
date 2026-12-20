#!/usr/bin/env bash
# Publishes an App Bundle to Google Play through the Android Publisher API v3, with an access token
# of the publishing service account (PLAY_TOKEN, from google-github-actions/auth through Workload
# Identity Federation): uploads the bundle to a new edit, makes it the PLAY_TRACK release (status
# completed, en-US notes) and commits the edit.
# Usage: play-publish.sh <aab> <notes file>
# Needs PLAY_TOKEN, PLAY_PACKAGE and PLAY_TRACK; PLAY_RELEASE_NAME names the release.
set -euo pipefail
aab=$1
notes=$2
: "${PLAY_TOKEN:?}" "${PLAY_PACKAGE:?}" "${PLAY_TRACK:?}"
api="https://androidpublisher.googleapis.com/androidpublisher/v3/applications/$PLAY_PACKAGE/edits"
upload="https://androidpublisher.googleapis.com/upload/androidpublisher/v3/applications/$PLAY_PACKAGE/edits"
work="$(mktemp -d "${RUNNER_TEMP:-/tmp}/cloudbase-play.XXXXXX")"
edit=
committed=false
cleanup() {
  # An edit that is not committed changes nothing; deleting it frees the app for the next edit.
  if [[ -n "$edit" && "$committed" == false ]]; then
    call DELETE "$api/$edit" > /dev/null || printf 'Could not delete edit %s; it expires by itself\n' "$edit" >&2
  fi
  rm -rf -- "$work"
}
trap cleanup EXIT

# call <method> <url> [curl arguments]: print the response body; on an HTTP error print it to
# stderr and fail. The token reaches curl through a file descriptor, not its arguments.
call() {
  local method=$1 url=$2 status
  shift 2
  status="$(curl --silent --show-error --max-time 900 --request "$method" \
    --header @<(printf 'Authorization: Bearer %s\n' "$PLAY_TOKEN") \
    --output "$work/response" --write-out '%{http_code}' "$@" "$url")" || {
    printf '%s %s failed\n' "$method" "${url%%\?*}" >&2
    return 1
  }
  if [[ "$status" != 2?? ]]; then
    printf '%s %s: HTTP %s\n' "$method" "${url%%\?*}" "$status" >&2
    cat "$work/response" >&2
    printf '\n' >&2
    return 1
  fi
  cat "$work/response"
}

edit="$(call POST "$api" --retry 3 --header 'Content-Type: application/json' --data '{}' | jq -er .id)"
printf 'Opened edit %s for %s\n' "$edit" "$PLAY_PACKAGE"

bundle="$(call POST "$upload/$edit/bundles?uploadType=media" \
  --header 'Content-Type: application/octet-stream' --data-binary "@$aab")"
code="$(jq -er .versionCode <<< "$bundle")"
# Play's digest of what it received must match the bundle we checked.
if [[ "$(jq -er .sha256 <<< "$bundle")" != "$(sha256sum "$aab" | cut -d' ' -f1)" ]]; then
  printf 'Google Play received a bundle with another SHA-256\n' >&2
  exit 1
fi
printf 'Uploaded %s as version code %s\n' "$(basename "$aab")" "$code"
jq -n --arg track "$PLAY_TRACK" --arg code "$code" --arg name "${PLAY_RELEASE_NAME:-$code}" \
  --rawfile notes "$notes" \
  '{track: $track, releases: [{name: $name, versionCodes: [$code], status: "completed",
    releaseNotes: [{language: "en-US", text: ($notes | rtrimstr("\n"))}]}]}' > "$work/track.json"
call PUT "$api/$edit/tracks/$PLAY_TRACK" --retry 3 \
  --header 'Content-Type: application/json' --data-binary "@$work/track.json" > /dev/null
call POST "$api/$edit:commit" --data "" > /dev/null
committed=true
printf 'Committed: version code %s is the completed release of the %s track\n' "$code" "$PLAY_TRACK"
