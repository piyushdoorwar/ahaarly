#!/usr/bin/env bash
# MR-11 (spec 06): send the same photo messages to the fast and the deep model and score the answers.
# Paid, opt-in, local only; never in CI. Photos already go to the fast model (MR-10); this checks that choice.
# The operator decides on the result: ModelRouting.kt has one constant for meals and one for labels.
#
# Usage: scripts/photo_model_test.sh [--fast-only] [--once] [--cap USD] KEY_VAR PHOTO_FOLDER [SESSION_VAR]
#        scripts/photo_model_test.sh --dry-run [--fast-only] [--once] [--cap USD] PHOTO_FOLDER
#   KEY_VAR       NAME of the variable holding your Anthropic key, never the key itself.
#   PHOTO_FOLDER  a folder outside this repository with manifest.json and the photos.
#   SESSION_VAR   optional NAME of the variable holding a test account session. With it the requests go
#                 through the hosted service, which spends that account's credits, and the key is not used.
#   --dry-run     checks the folder and prints the photo count and an estimated cost. No key, no request.
#   --fast-only   ask only the fast model: far cheaper, scored against the listed values, never a pass.
#   --once        one answer a photo from each model instead of two; never a pass.
#   --cap USD     stop before a request that could take the computed cost over this (default 4).
#
# Prints only ids, scores, token counts, cost and time, and writes the same to
# PHOTO_FOLDER/results/DATE-TIME/{answers.jsonl,report.json}. Results: PASS, FAIL, EARLY SIGNAL (the
# photos are not a weighed or printed set, so it is never a pass) or INCOMPLETE. Exit 0 for PASS and
# EARLY SIGNAL, 1 for the others.
#
# manifest.json: { "version": 1, "note": "free text", "photos": [ PHOTO, ... ] }. An unknown field is an error.
# PHOTO fields. Only the photo and "message" are sent; id and source are printed, so use neutral words.
#   id         a-z, 0-9, - and _, at most 32
#   file       path inside PHOTO_FOLDER (JPEG, PNG or WebP)
#   kind       "meal" or "label". A label without "printed" is a pack front: scored on calories and
#              "known", reported as its own group, and in no pass
#   source     a short id of where the photo came from; scores are reported for each source
#   truth      "weighed", "printed", "database" or "estimate"
#   truthFrom  free text: where the value came from. Fix it before the run
#   counts     true when it counts towards a pass: only a weighed or printed meal, or a label with "printed"
#   foods      the main foods, each a list of names it may be given: [["roti","chapati"],["dal","lentils"]]
#   others     optional, same form: also in the photo; neither expected nor counted as invented
#   kcal       true or expected calories of everything eaten
#   kcalLow, kcalHigh  optional range around an estimate
#   known      optional other totals of everything eaten: {"protein_g":2.4,"carbs_g":36.7,"fat_g":9.9}
#   printed    only for a label photo that shows the panel:
#              {"per":100,"eaten":40,"values":{"kcal":420,"protein_g":9,"sodium":310}}
#              values as printed per that many g or ml, in the app's nutrient keys and units; "eaten" is
#              the amount named in "message"
#   message    optional text sent with the photo, such as "I ate 40 g of this". It must not tell the calories
#   indian, mixed  optional true: an Indian plate; a plate with several foods
# A name matches when its words appear in the proposed food's brand and name (case, accents and a plural
# s do not matter).
set -euo pipefail
here="$(pwd)"
cd "$(dirname "$0")/.."
usage() { sed -n '6,7p' "scripts/photo_model_test.sh" | sed 's/^# //' >&2; exit 2; }
dry="" runs=2 cap=4 fast=""
while [[ "${1:-}" == --* ]]; do
  case "$1" in
    --dry-run) dry=1; shift ;;
    --once) runs=1; shift ;;
    --fast-only) fast=1; shift ;;
    --cap) cap="${2:-}"; [[ "$cap" =~ ^[0-9]+(\.[0-9]+)?$ ]] || { echo "--cap needs an amount in USD." >&2; exit 2; }; shift 2 ;;
    *) usage ;;
  esac
done
key="" session=""
if [[ -n "$dry" ]]; then
  [[ $# -eq 1 ]] || usage
  folder="$1"
else
  [[ $# -eq 2 || $# -eq 3 ]] || usage
  for name in "$1" "${3:-NONE}"; do
    # Never repeat it: someone may paste the key itself.
    [[ "$name" =~ ^[A-Za-z_][A-Za-z0-9_]*$ ]] || { echo "Give the NAME of the variable, not its value." >&2; exit 2; }
  done
  folder="$2"
  if [[ $# -eq 3 ]]; then session="${!3:-}"; else key="${!1:-}"; fi
  [[ -n "$key$session" ]] || { echo "The variable that you named is empty." >&2; exit 2; }
fi
[[ "$folder" == /* ]] || folder="$here/$folder"
[[ -d "$folder" ]] || { echo "No such photo folder." >&2; exit 2; }
folder="$(cd "$folder" && pwd -P)"
[[ "$folder/" != "$(pwd -P)/"* ]] || { echo "Keep the photos outside this repository." >&2; exit 2; }
if [[ -z "${JAVA_HOME:-}" && -d "$HOME/.local/share/jdk/jdk-21.0.13.1+2" ]]; then
  export JAVA_HOME="$HOME/.local/share/jdk/jdk-21.0.13.1+2"
fi
mode=dry out=""
if [[ -z "$dry" ]]; then
  mode=run
  out="$folder/results/$(date +%Y%m%d-%H%M%S)"
fi
set +e
AHAARLY_PHOTO_TEST="$mode" AHAARLY_PHOTO_KEY="$key" AHAARLY_PHOTO_SESSION="$session" AHAARLY_PHOTO_FOLDER="$folder" \
  AHAARLY_PHOTO_OUT="$out" AHAARLY_PHOTO_RUNS="$runs" AHAARLY_PHOTO_CAP="$cap" AHAARLY_PHOTO_FAST_ONLY="$fast" ./gradlew --no-daemon testSiteDebugUnitTest \
  --tests 'com.piyushdoorwar.ahaarly.cost.PhotoModelTest' --rerun -i \
  | grep -E '^ *MR |PASSED|FAILED|SKIPPED|BUILD'
status="${PIPESTATUS[0]}"
set -e
[[ "$status" -eq 0 ]] || exit "$status"
[[ -z "$dry" ]] || exit 0
# A skipped test still ends BUILD SUCCESSFUL: without a report there was no run.
[[ -f "$out/report.json" ]] || { echo "No report was written; the test did not run." >&2; exit 1; }
echo "Report: $out/report.json"
! grep -qE '"verdict": "(FAIL|INCOMPLETE)"' "$out/report.json"
