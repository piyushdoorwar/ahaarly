#!/usr/bin/env bash
# RL-21: run every pre-tag check on the developer machine and stop at the first failure.
# Push the release tag only after this prints "Preflight passed".
#
# Usage: scripts/release_preflight.sh [NAME_OF_ENV_VAR_HOLDING_YOUR_ANTHROPIC_KEY]
#        (default ANTHROPIC_API_KEY; needed for the CL-05f live check in step 5)
# Needs: git, gh (logged in), python3, the JDK and Android SDK (see CLAUDE.md).
# Prints what it checked, never a secret value.
set -euo pipefail
cd "$(dirname "$0")/.."

key_var="${1:-ANTHROPIC_API_KEY}"
if [[ -z "${JAVA_HOME:-}" && -d "$HOME/.local/share/jdk/jdk-21.0.13.1+2" ]]; then
  export JAVA_HOME="$HOME/.local/share/jdk/jdk-21.0.13.1+2"
fi
[[ -n "${JAVA_HOME:-}" ]] && export PATH="$JAVA_HOME/bin:$PATH"

step() { printf '\n== %s\n' "$*"; }
fail() { printf '\nPreflight failed: %s\n' "$*" >&2; exit 1; }

# Check the key first so a long run never ends on a missing variable.
[[ -n "${!key_var:-}" ]] || fail "environment variable $key_var is empty (needed for the CL-05f live check)."

step "1/5 Working tree clean and equal to origin/main"
git fetch --quiet origin || fail "couldn't fetch origin; check the network and retry."
[[ -z "$(git status --porcelain)" ]] || fail "the working tree has changes; commit or stash them (RL-25)."
[[ "$(git rev-parse HEAD)" == "$(git rev-parse origin/main)" ]] \
  || fail "HEAD is not origin/main; push or pull first so the tag lands on what CI tests."
echo "HEAD $(git rev-parse --short HEAD) is origin/main."

step "2/5 Release secrets and certificate pins exist (names only)"
python3 scripts/release_secrets.py || fail "create the missing secrets (RL-07a)."
python3 scripts/check_cert_pin.py --require-variables \
  || fail "set both signing certificate pins as repository variables (RL-04)."

step "3/5 Terms reviewed for this release (TM-05)"
python3 scripts/check_terms_review.py || fail "review the Terms (TM-05)."

step "4/5 Tests, lint and guards"
python3 scripts/check_drive_acceptance.py
python3 scripts/test_drive_acceptance.py
python3 scripts/public_guard.py --history
python3 scripts/test_conversation_migration.py
python3 scripts/test_release_secrets.py
python3 scripts/test_cert_pin.py
python3 scripts/test_apply_admin_env.py
python3 scripts/test_terms_review.py
python3 scripts/test_live_claude_output.py
python3 scripts/test_label_insights_release.py
python3 scripts/check_label_insights_release.py
(cd .github/scripts && python3 -m unittest test_release_generator)
dotnet test backend/Ahaarly.Api.Tests/Ahaarly.Api.Tests.csproj
# ON-04: the release lint model reads the Terms asset; only a release build runs it.
./gradlew --no-daemon --console=plain --max-workers=1 :app:mergeSiteReleaseAssets :app:generateSiteReleaseLintVitalReportModel :app:mergePlayReleaseAssets :app:generatePlayReleaseLintVitalReportModel
./gradlew --no-daemon --console=plain --max-workers=1 testSiteDebugUnitTest testPlayDebugUnitTest lintSiteDebug lintPlayDebug
schema=app/schemas/com.piyushdoorwar.ahaarly.data.db.AhaarlyDatabase/11.json
if [[ ! -s "$schema" ]]; then
  ./gradlew --no-daemon --console=plain --max-workers=1 --no-build-cache --rerun-tasks :app:kspPlayDebugKotlin
fi
python3 scripts/test_sync_schema.py

step "5/5 CL-05f live Claude check on this commit"
scripts/live_claude_check.sh "$key_var"

printf '\nPreflight passed for %s. Tag it now, then watch the run until Verify passes (RL-22).\n' \
  "$(git rev-parse --short HEAD)"
