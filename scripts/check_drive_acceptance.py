"""DS-24 / RL-21: refuse release until real device acceptance is recorded for the current sync code."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import subprocess
from datetime import date

ROOT = Path(__file__).resolve().parents[1]
EVIDENCE = ROOT / "spec/drive-sync-acceptance.json"
BASE = "app/src/main/java/com/piyushdoorwar/ahaarly/"
PATHS = [
    BASE + "data/drive", BASE + "data/backup", BASE + "data/db",
    BASE + "data/images", BASE + "data/prefs", BASE + "data/health",
    BASE + "ui/settings/BackupScreen.kt", BASE + "ui/settings/BackupViewModel.kt",
    BASE + "AhaarlyApp.kt", BASE + "MainActivity.kt", "app/src/main/assets",
    "app/schemas", "app/src/main/AndroidManifest.xml", "app/build.gradle.kts",
    "gradle/libs.versions.toml",
]
CHECKS = (
    "initial_snapshot_and_incremental_photo", "offline_reconnect",
    "latest_restore_deleted_entry_no_hc_duplicates", "older_restore_point",
    "interrupted_upload_no_gap", "legacy_upgrade_and_retention",
    "account_switch_and_delete_all",
)

def fingerprint(root=ROOT):
    files = subprocess.check_output(["git", "ls-files", "-z", "--", *PATHS], cwd=root).split(b"\0")
    digest = hashlib.sha256()
    for raw in sorted(set(files) - {b""}):
        digest.update(raw + b"\0")
        digest.update(hashlib.sha256((root / raw.decode()).read_bytes()).digest())
    return digest.hexdigest()

def problems(evidence, expected):
    errors = []
    if evidence.get("source_sha256") != expected:
        errors.append("acceptance fingerprint is missing or differs from the current sync code")
    try:
        tested = date.fromisoformat(evidence.get("tested_on") or "")
        if tested > date.today():
            errors.append("test date is in the future")
    except (ValueError, TypeError):
        errors.append("valid tested_on date required")
    for field in ("device", "android_version"):
        if not isinstance(evidence.get(field), str) or not evidence[field].strip():
            errors.append(field + " required (no identifiers or account details)")
    checks = evidence.get("checks")
    if not isinstance(checks, dict):
        checks = {}
    for name in CHECKS:
        if checks.get(name) != "passed":
            errors.append(name + " not passed")
    return errors

def play_upload_allowed(evidence):
    """DS-24a (relaxed 2026-12-17): the signed AAB goes to Play's internal track when the gate is
    enforced, or while unenforced with the operator's explicit internal_track_before_acceptance.
    Anything else, including missing or invalid evidence, skips the Play upload."""
    if not isinstance(evidence, dict):
        return False
    return evidence.get("enforced") is True or evidence.get("internal_track_before_acceptance") is True


def enforced(evidence):
    """DS-24a: only an explicit false defers the gate; missing or invalid evidence blocks."""
    return not (isinstance(evidence, dict) and evidence.get("enforced") is False)

def previously_enforced(root=ROOT):
    """DS-24a: an explicit true in the committed ancestry cannot be reversed."""
    path = "spec/drive-sync-acceptance.json"
    revisions = subprocess.check_output(
        ["git", "log", "--format=%H", "--diff-filter=AM", "HEAD", "--", path],
        cwd=root, text=True,
    ).splitlines()
    for revision in revisions:
        raw = subprocess.check_output(["git", "show", f"{revision}:{path}"], cwd=root, text=True)
        try:
            prior = json.loads(raw)
        except ValueError:
            continue
        if isinstance(prior, dict) and prior.get("enforced") is True:
            return True
    return False


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--fingerprint", action="store_true", help="print current code fingerprint for the device checklist")
    parser.add_argument("--play-upload", action="store_true", help="print true or false: may the release upload the AAB to Play's internal track (DS-24a)")
    args = parser.parse_args()
    if args.play_upload:
        try:
            allowed = play_upload_allowed(json.loads(EVIDENCE.read_text()))
        except (OSError, ValueError):
            allowed = False
        print("true" if allowed else "false")
        return 0
    expected = fingerprint()
    if args.fingerprint:
        print(expected)
        return 0
    evidence = None
    try:
        evidence = json.loads(EVIDENCE.read_text())
        errors = problems(evidence, expected)
    except (OSError, ValueError, AttributeError, TypeError):
        errors = ["acceptance evidence missing or invalid"]
    if not enforced(evidence) and previously_enforced():
        print("DS-24 release blocked: enforcement cannot be disabled after activation (DS-24a).")
        return 1
    if errors:
        if not enforced(evidence if isinstance(evidence, dict) else None):
            # DS-24a: site releases warn until the gate is enforced before the first Play upload.
            print("DS-24 WARNING: device acceptance is not enforced yet (DS-24a). Enforce it before promoting beyond Play internal testing. Missing:")
            for error in errors:
                print(" - " + error)
            return 0
        print("DS-24 release blocked. Complete the real-device checklist in spec/32-drive-sync.md:")
        for error in errors:
            print(" - " + error)
        return 1
    print("DS-24: recorded device acceptance matches the current sync code.")
    return 0

if __name__ == "__main__":
    raise SystemExit(main())
