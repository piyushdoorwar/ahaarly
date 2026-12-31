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

# RL-21a: the run has its own memory limit, so if it ever needs more, it fails by itself and leaves the
# desktop and other programs alone. The key stays in the environment and is never on a command line.
memory_limit=6G
if [[ -z "${AHAARLY_PREFLIGHT_SCOPE:-}" ]] && systemd-run --user --scope --quiet true 2>/dev/null; then
  export AHAARLY_PREFLIGHT_SCOPE=1
  exec systemd-run --user --scope --quiet -p MemoryMax="$memory_limit" -p MemorySwapMax=1G scripts/release_preflight.sh "$@"
fi
# One JVM of 2.5 GB for Gradle and Kotlin together, instead of up to 4 GB for each.
export GRADLE_OPTS="${GRADLE_OPTS:-} -Dorg.gradle.jvmargs='-Xmx2560m -Dfile.encoding=UTF-8' -Dorg.gradle.project.kotlin.compiler.execution.strategy=in-process"
export MSBUILDDISABLENODEREUSE=1

step() { printf '\n== %s\n' "$*"; }
fail() { printf '\nPreflight failed: %s\n' "$*" >&2; exit 1; }

# Check the key first so a long run never ends on a missing variable.
[[ -n "${!key_var:-}" ]] || fail "environment variable $key_var is empty (needed for the CL-05f live check)."

# An idle Gradle daemon keeps gigabytes for hours. A busy one belongs to a running build and is left alone.
while read -r pid state _; do
  if [[ "$state" == IDLE ]]; then kill "$pid" 2>/dev/null && echo "Stopped idle Gradle daemon $pid."; fi
done < <(./gradlew --status 2>/dev/null || true)
if [[ -r /proc/meminfo ]]; then
  free_mb=$(awk '/^MemAvailable:/ {print int($2 / 1024)}' /proc/meminfo)
  (( free_mb >= 5120 )) || fail "only ${free_mb} MB of memory is free and the checks need about 5 GB; close an emulator, another build or a large app and retry."
fi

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
# One at a time, so each gives its memory back before the next (RL-21a).
for task in testSiteDebugUnitTest testPlayDebugUnitTest lintSiteDebug lintPlayDebug; do
  ./gradlew --no-daemon --console=plain --max-workers=1 "$task"
done
schema=app/schemas/com.piyushdoorwar.ahaarly.data.db.AhaarlyDatabase/11.json
if [[ ! -s "$schema" ]]; then
  ./gradlew --no-daemon --console=plain --max-workers=1 --no-build-cache --rerun-tasks :app:kspPlayDebugKotlin
fi
python3 scripts/test_sync_schema.py

step "5/5 CL-05f live Claude check on this commit"
scripts/live_claude_check.sh "$key_var"

printf '\nPreflight passed for %s. Tag it now, then watch the run until Verify passes (RL-22).\n' \
  "$(git rev-parse --short HEAD)"
