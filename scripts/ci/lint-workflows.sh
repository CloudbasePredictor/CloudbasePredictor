#!/usr/bin/env bash
# Lints the GitHub Actions workflows and the shell scripts. Runs every linter and reports all
# findings before failing.
# - actionlint: workflow syntax, expressions, and the shell in `run:` steps (through shellcheck).
# - zizmor: workflow security (.github/zizmor.yml). Online when GH_TOKEN is set (CI), so that the
#   audits which ask GitHub about action refs also run; offline otherwise.
# - zizmor auditor pass, restricted to secrets-outside-env: a secret may be read only by a job
#   that names an environment (the signing secrets live in the `release` environment).
#   Ignore comments do not apply to this pass.
# - no job of a called workflow has an `if` or `continue-on-error`: the caller counts a skipped job, or a
#   failed one that may fail, as passed.
# - shellcheck over every tracked or new *.sh file.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT"
command -v shellcheck >/dev/null || { printf 'lint-workflows.sh: shellcheck is required\n' >&2; exit 1; }
actionlint="$(bash scripts/ci/pinned-tool.sh actionlint)"
zizmor="$(bash scripts/ci/pinned-tool.sh zizmor)"
status=0

echo "== actionlint"
"$actionlint" -color || status=1

echo "== zizmor"
online=(--offline)
[ -z "${GH_TOKEN:-}" ] || online=()
"$zizmor" "${online[@]}" --no-progress .github || status=1

echo "== zizmor secrets-outside-env"
findings="$("$zizmor" --offline --no-progress --no-config --no-ignores --persona auditor \
  --format json --no-exit-codes .github)" || status=1
jq -e -r '[.[] | select(.ident == "secrets-outside-env") | .locations[]
    | select(.symbolic.kind == "Primary")
    | "::error file=\(.symbolic.key.Local.given_path // .symbolic.key.Local.verbatim_path // "?"),line=\(.concrete.location.start_point.row + 1)::secret used outside an environment"]
  | if length == 0 then empty else .[] end' <<<"$findings" && status=1

echo "== jobs of called workflows"
mapfile -t called < <(grep -l '^  workflow_call:' .github/workflows/*.yml)
if grep -nHE '^    (if|continue-on-error):' "${called[@]}"; then
  printf '::error::a job of a called workflow has an if or continue-on-error; skipped or failed it would count as passed\n'
  status=1
fi

echo "== shellcheck"
mapfile -d '' scripts < <(git ls-files -z --cached --others --exclude-standard -- '*.sh')
shellcheck -x "${scripts[@]}" || status=1
exit "$status"
