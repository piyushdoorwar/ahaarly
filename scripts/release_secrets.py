#!/usr/bin/env python3
"""RL-21 step 2: every secret release.yml reads must exist before a tag is pushed.

Names only: the required names are parsed from the workflow, so the list cannot drift, and
the existing names come from `gh secret list`. No secret value is ever read or printed.

Usage: python3 scripts/release_secrets.py
"""
import json
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
WORKFLOW = ROOT / ".github/workflows/release.yml"
# Provided by GitHub Actions itself; never created by hand.
BUILT_IN = {"GITHUB_TOKEN"}
PLAY_SECRET = "AHAARLY_PLAY_SERVICE_ACCOUNT_JSON"
# RL-07a: read by release.yml but optional. When absent the deploy writes nothing and the API
# reports Play Integrity (spec 42 PI-05, PI-26) or Play Billing (spec 43 BL-05, BL-46) as not_configured.
OPTIONAL = {
    "AHAARLY_PLAY_INTEGRITY_SERVICE_ACCOUNT_JSON",
    "AHAARLY_PLAY_BILLING_SERVICE_ACCOUNT_JSON",
    "AHAARLY_PLAY_BILLING_SECRET",
}
PLAY_EVIDENCE = ROOT / "spec/drive-sync-acceptance.json"
_REFERENCE = re.compile(r"\bsecrets\.([A-Za-z_][A-Za-z0-9_]*)")


def required(workflow_text: str) -> set[str]:
    """Secret names a workflow reads, without the built-in ones."""
    return {name for name in _REFERENCE.findall(workflow_text) if name not in BUILT_IN}


def required_for_release(workflow_text: str) -> set[str]:
    """Secret names that must exist before a tag: everything the workflow reads but the optional ones."""
    return required(workflow_text) - OPTIONAL


def caller_secrets(workflow_text: str) -> set[str]:
    """Secrets a job passes to a reusable workflow. That calling job has no environment, so only
    repository-level secrets reach it; an environment-only secret arrives empty."""
    names: set[str] = set()
    blocks = re.split(r"^  (?=[A-Za-z_][\w-]*:\s*$)", workflow_text, flags=re.MULTILINE)
    for block in blocks:
        if re.search(r"^\s+uses:\s*\./", block, re.MULTILINE):
            names |= {name for name in _REFERENCE.findall(block) if name not in BUILT_IN}
    return names


def environments(workflow_text: str) -> set[str]:
    """Deployment environments whose secrets the workflow can also read."""
    return set(re.findall(r"^\s*environment:\s*([A-Za-z0-9_-]+)\s*$", workflow_text, re.MULTILINE))


def existing(environment: str | None = None) -> set[str]:
    command = ["gh", "secret", "list", "--json", "name"]
    if environment:
        command += ["--env", environment]
    result = subprocess.run(command, cwd=ROOT, capture_output=True, text=True)
    if result.returncode != 0:
        # An environment with no secrets configured is not an error for this check.
        if environment:
            return set()
        raise SystemExit(f"Couldn't list repository secrets: {result.stderr.strip()}")
    return {row["name"] for row in json.loads(result.stdout or "[]")}


def missing(needed: set[str], present: set[str]) -> list[str]:
    return sorted(needed - present)


def play_enabled(evidence) -> bool:
    # DS-24a: the release uploads to Play when the gate is enforced or the operator allows the internal
    # track first (the same rule as check_drive_acceptance.py --play-upload). Only explicit false with
    # no internal-track flag defers Play; malformed evidence fails closed at DS-24.
    return not (isinstance(evidence, dict) and evidence.get("enforced") is False
                and evidence.get("internal_track_before_acceptance") is not True)


def main() -> int:
    text = WORKFLOW.read_text()
    needed = required_for_release(text)
    try:
        evidence = json.loads(PLAY_EVIDENCE.read_text())
    except (OSError, ValueError):
        evidence = None
    enabled = play_enabled(evidence)
    if not enabled:
        needed.discard(PLAY_SECRET)
    present = existing()
    for environment in environments(text):
        present |= existing(environment)
    # PL-10 requires the credential specifically in the production environment.
    if enabled and PLAY_SECRET in needed and PLAY_SECRET not in existing("production"):
        present.discard(PLAY_SECRET)
    gaps = missing(needed, present)
    repository = existing()
    # An optional secret that is set must also be set at repository level, or it would reach the server empty.
    misplaced = sorted(name for name in caller_secrets(text) & (needed | (OPTIONAL & present)) if name not in repository)
    if misplaced and not gaps:
        print("Set these at repository level (a job that calls a reusable workflow cannot read environment",
              "secrets, so they would reach the server empty):", ", ".join(misplaced))
        return 1
    if gaps:
        print("Missing secrets that release.yml reads:", ", ".join(gaps))
        print("Create them first (README, Releases; scripts/create_*_keystore.sh).")
        return 1
    print(f"All {len(needed)} secrets release.yml reads are set.")
    unset_optional = sorted(OPTIONAL & required(text) - present)
    if unset_optional:
        print("Optional, not set (the API reports not_configured):", ", ".join(unset_optional))
    return 0


if __name__ == "__main__":
    sys.exit(main())
