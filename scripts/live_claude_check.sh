#!/usr/bin/env bash
# CL-05f: send the app's real request shapes to the real Claude API. Local only; never in CI.
# Usage: scripts/live_claude_check.sh [NAME_OF_ENV_VAR_HOLDING_YOUR_KEY]   (default ANTHROPIC_API_KEY)
# Paid local checks. AHAARLY_LIVE_HISTORY_EXPERIMENT=1 includes four additional synthetic history calls.
# Prints only approved diagnostics and numeric experiment metrics.
set -euo pipefail
cd "$(dirname "$0")/.."
var="${1:-ANTHROPIC_API_KEY}"
if [[ -z "${!var:-}" ]]; then
  echo "Environment variable $var is empty. Pass the name of the variable that holds your key." >&2
  exit 2
fi
if [[ -z "${JAVA_HOME:-}" && -d "$HOME/.local/share/jdk/jdk-21.0.13.1+2" ]]; then
  export JAVA_HOME="$HOME/.local/share/jdk/jdk-21.0.13.1+2"
fi
set +e
AHAARLY_LIVE_CLAUDE_KEY="${!var}" ./gradlew --no-daemon testSiteDebugUnitTest \
  --tests 'com.piyushdoorwar.ahaarly.claude.LiveClaudeContractTest' --rerun -i \
  | grep -E 'CL-05f|CL-09b|PASSED|FAILED|SKIPPED|rejected|BUILD|tests completed'
exit "${PIPESTATUS[0]}"
