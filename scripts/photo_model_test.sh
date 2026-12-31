#!/usr/bin/env bash
# MR-11 (spec 06): send the same photo messages to the fast and the deep model and score the answers.
# Paid, opt-in, local only; never in CI. Photos already go to the fast model (MR-10); this checks that choice.
# The operator decides on the result: ModelRouting.kt has one constant for meals and one for labels.
#
# Usage: scripts/photo_model_test.sh [--fast-only] [--meals-only] [--once | --runs N] [--reply] [--cap USD] KEY_VAR PHOTO_FOLDER [SESSION_VAR]
#        scripts/photo_model_test.sh --dry-run [--fast-only] [--meals-only] [--once | --runs N] [--reply] [--cap USD] PHOTO_FOLDER
#   KEY_VAR       NAME of the variable holding your Anthropic key, never the key itself.
#   PHOTO_FOLDER  a folder outside this repository with manifest.json and the photos.
#   SESSION_VAR   optional NAME of the variable holding a test account session. With it the requests go
#                 through the hosted service, which spends that account's credits, and the key is not used.
#   --dry-run     checks the folder and prints the photo count and an estimated cost. No key, no request.
#   --fast-only   ask only the fast model: far cheaper, scored against the listed values, never a pass.
#   --meals-only  leave out the pack and label photos.
#   --once        one answer a photo from each model instead of two; never a pass.
#   --runs N      answers a photo from each model, 1 or 2 (default 2, or 1 with --reply).
#   --reply       you answer what Claude asks: a photo without a card shows its path, Claude's words and
#                 any choices here. Type a reply or a choice number; Enter alone sends "I ate all of it.";
#                 up to 3 replies a photo. A card needs nothing from you. "stop" or Ctrl-C ends the
#                 run with a report; a second Ctrl-C quits at once. Needs a terminal; never a pass.
#   --cap USD     stop before a request that could take the computed cost over this (default 4).
#
# Prints only ids, scores, token counts, cost and time, and writes the same to
# PHOTO_FOLDER/results/DATE-TIME/{answers.jsonl,report.json}. With --reply, the cards, questions
# and replies also go to cards.jsonl there, for checking after the run, and nowhere else. Results: PASS, FAIL, EARLY SIGNAL (the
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
dry="" runs="" cap=4 fast="" meals="" reply=""
while [[ "${1:-}" == --* ]]; do
  case "$1" in
    --dry-run) dry=1; shift ;;
    --once) runs=1; shift ;;
    --runs) runs="${2:-}"; [[ "$runs" =~ ^[12]$ ]] || { echo "--runs needs 1 or 2." >&2; exit 2; }; shift 2 ;;
    --reply) reply=1; shift ;;
    --fast-only) fast=1; shift ;;
    --meals-only) meals=1; shift ;;
    --cap) cap="${2:-}"; [[ "$cap" =~ ^[0-9]+(\.[0-9]+)?$ ]] || { echo "--cap needs an amount in USD." >&2; exit 2; }; shift 2 ;;
    *) usage ;;
  esac
done
[[ -n "$runs" ]] || runs=$([[ -n "$reply" ]] && echo 1 || echo 2)
if [[ -n "$reply" && -z "$dry" ]] && ! { : </dev/tty; } 2>/dev/null; then
  echo "--reply needs a terminal to type in." >&2; exit 2
fi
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
run_test() {
  AHAARLY_PHOTO_TEST="$mode" AHAARLY_PHOTO_KEY="$key" AHAARLY_PHOTO_SESSION="$session" AHAARLY_PHOTO_FOLDER="$folder" \
    AHAARLY_PHOTO_OUT="$out" AHAARLY_PHOTO_RUNS="$runs" AHAARLY_PHOTO_CAP="$cap" AHAARLY_PHOTO_FAST_ONLY="$fast" AHAARLY_PHOTO_MEALS_ONLY="$meals" \
    AHAARLY_PHOTO_REPLY="$reply" AHAARLY_PHOTO_TALK="$talk" ./gradlew --no-daemon testSiteDebugUnitTest \
    --tests 'com.piyushdoorwar.ahaarly.cost.PhotoModelTest' --rerun -i \
    | grep -E '^ *MR |PASSED|FAILED|SKIPPED|BUILD'
  return "${PIPESTATUS[0]}"
}
talk=""
if [[ -z "$reply" || -n "$dry" ]]; then
  set +e
  run_test
  status=$?
  set -e
else
  # Gradle does not pass the terminal on, and it keeps what the test prints. So Claude's words and the
  # replies go through two named pipes, which hold nothing on disk, in a folder only this user can open.
  talk="$(mktemp -d "${TMPDIR:-/tmp}/ahaarly-photo.XXXXXXXX")"
  chmod 700 "$talk"
  mkfifo -m 600 "$talk/screen" "$talk/keys"
  # Open both ways, so neither side waits for the other to open its end.
  exec 3<>"$talk/screen" 4<>"$talk/keys"
  jobs=() asked=0
  clean_up() {
    trap - EXIT INT TERM HUP
    [[ ${#jobs[@]} -eq 0 ]] || kill "${jobs[@]}" 2>/dev/null || true
    rm -rf "$talk"
  }
  stop_run() {
    asked=$((asked + 1))
    if [[ $asked -gt 1 ]]; then pkill -TERM -P "${jobs[0]}" 2>/dev/null || true; exit 130; fi
    echo "Stopping after the current request. Ctrl-C again quits at once." >&2
    : >"$talk/stop"
    echo stop >&4
  }
  trap clean_up EXIT
  trap stop_run INT
  trap 'exit 143' TERM HUP
  run_test 3>&- 4>&- </dev/null &
  jobs+=($!)
  cat <&3 >/dev/tty 4>&- &
  jobs+=($!)
  # Ctrl-D counts as stop.
  { while IFS= read -r line; do printf '%s\n' "$line"; done </dev/tty; echo stop; } >&4 3>&- &
  jobs+=($!)
  set +e
  while :; do
    wait "${jobs[0]}"
    status=$?
    # A trapped Ctrl-C ends the wait early; the test is still writing its report.
    kill -0 "${jobs[0]}" 2>/dev/null || break
  done
  set -e
  trap '' INT
  clean_up
fi
[[ "$status" -eq 0 ]] || exit "$status"
[[ -z "$dry" ]] || exit 0
# A skipped test still ends BUILD SUCCESSFUL: without a report there was no run.
[[ -f "$out/report.json" ]] || { echo "No report was written; the test did not run." >&2; exit 1; }
echo "Report: $out/report.json"
! grep -qE '"verdict": "(FAIL|INCOMPLETE)"' "$out/report.json"
