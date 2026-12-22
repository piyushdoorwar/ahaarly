#!/usr/bin/env bash
# Spec 46 (CM-01..CM-16): measure what each AI action costs. Paid, opt-in, local only; never in CI.
#
# Usage: scripts/cost_measurement.sh INPUT.json [KEY_VAR] [SESSION_VAR]
#   INPUT.json   copy of scripts/cost_measurement_input.example.json, filled in today (CM-09, CM-11);
#                keep your copy outside the repository.
#   KEY_VAR      name of the variable holding your Anthropic key (default ANTHROPIC_API_KEY).
#   SESSION_VAR  name of the variable holding a test account session (default AHAARLY_TEST_SESSION).
# Optional: AHAARLY_COST_MEAL_PHOTO and AHAARLY_COST_LABEL_PHOTO, absolute paths to your own JPEG or
# PNG photos outside the repository (CM-03); without them the photos are generated.
# A pass needs both credentials (CM-02). The run stops at USD 3 of computed cost (CM-08).
# Prints only numbers and fixed phrases. Results: app/build/cost-measurement/{runs.jsonl,report.json}.
set -euo pipefail
here="$(pwd)"
cd "$(dirname "$0")/.."
input="${1:-}"
[[ -n "$input" ]] || { echo "Usage: scripts/cost_measurement.sh INPUT.json [KEY_VAR] [SESSION_VAR]" >&2; exit 2; }
[[ "$input" == /* ]] || input="$here/$input"
[[ -f "$input" ]] || { echo "No such input file." >&2; exit 2; }
key_var="${2:-ANTHROPIC_API_KEY}"
session_var="${3:-AHAARLY_TEST_SESSION}"
key="${!key_var:-}"
session="${!session_var:-}"
if [[ -z "$key" && -z "$session" ]]; then
  echo "Set $key_var and $session_var; both are empty." >&2
  exit 2
fi
[[ -n "$key" ]] || echo "Note: $key_var is empty, so block sizes are missing and the result cannot pass."
[[ -n "$session" ]] || echo "Note: $session_var is empty, so charged credits are missing and the result cannot pass."
if [[ -z "${JAVA_HOME:-}" && -d "$HOME/.local/share/jdk/jdk-21.0.13.1+2" ]]; then
  export JAVA_HOME="$HOME/.local/share/jdk/jdk-21.0.13.1+2"
fi
out="$PWD/app/build/cost-measurement"
rm -rf "$out"   # a stale report must never be read as this run's
set +e
AHAARLY_COST_MEASUREMENT=1 AHAARLY_COST_KEY="$key" AHAARLY_COST_SESSION="$session" \
  AHAARLY_COST_INPUT="$input" AHAARLY_COST_OUT="$out" ./gradlew --no-daemon testSiteDebugUnitTest \
  --tests 'com.piyushdoorwar.ahaarly.cost.CostMeasurementTest' --rerun -i \
  | grep -E '^ *CM |PASSED|FAILED|SKIPPED|BUILD'
status="${PIPESTATUS[0]}"
set -e
# A skipped test still ends BUILD SUCCESSFUL: without a report there was no run.
if [[ ! -f "$out/report.json" ]]; then
  echo "No report was written; the measurement did not run." >&2
  exit 1
fi
echo "Report: $out/report.json"
exit "$status"
