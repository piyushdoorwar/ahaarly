#!/usr/bin/env python3
"""RL-04 (RV-Q4): signing certificate pins are required.

Two uses:

  check_cert_pin.py VARIABLE ACTUAL_DIGEST
      Release workflow. Compares the signed output's certificate SHA-256 with the expected
      digest held in the environment variable VARIABLE. Fails when the variable is unset,
      empty or malformed, or the digests differ. The error names the variable and prints
      both digests (public fingerprints, never a password or keystore).

  check_cert_pin.py --require-variables
      Preflight (RL-21). Fails when either repository or production-environment variable is
      missing or malformed. Reads variables with `gh variable list`.

A digest is 64 hex digits; case and the separators `:`, `-` and whitespace are ignored.
"""
import json
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PINS = ("AHAARLY_RELEASE_CERT_SHA256", "AHAARLY_UPLOAD_CERT_SHA256")
ENVIRONMENT = "production"
_SEPARATORS = re.compile(r"[\s:\-]")
_DIGEST = re.compile(r"[0-9a-f]{64}")


def normalise(value: str | None) -> str | None:
    """The 64 lower-case hex digits of a digest, or None when it is missing or malformed."""
    if value is None:
        return None
    digits = _SEPARATORS.sub("", value).lower()
    return digits if _DIGEST.fullmatch(digits) else None


def compare(variable: str, expected_raw: str | None, actual_raw: str) -> tuple[bool, str]:
    """(ok, message) for one signing job."""
    actual = normalise(actual_raw)
    if actual is None:
        return False, f"Could not read the signed output's certificate SHA-256 (got {actual_raw!r})."
    if expected_raw is None or not expected_raw.strip():
        return False, (
            f"{variable} is not set. Set it to the expected certificate SHA-256 (RL-04). "
            f"Signed output digest: {actual}"
        )
    expected = normalise(expected_raw)
    if expected is None:
        return False, (
            f"{variable} is malformed: it must be 64 hex digits (case and ':' separators are "
            f"ignored). Signed output digest: {actual}"
        )
    if expected != actual:
        return False, f"{variable} does not match the signed output: expected {expected}, got {actual}"
    return True, f"{variable} matches the signed output: {actual}"


def missing_pins(values: dict[str, str]) -> list[str]:
    """Pins that are absent or malformed, each with the reason."""
    problems = []
    for name in PINS:
        raw = values.get(name)
        if raw is None or not raw.strip():
            problems.append(f"{name} is not set")
        elif normalise(raw) is None:
            problems.append(f"{name} is malformed (must be 64 hex digits)")
    return problems


def _gh_variables(environment: str | None = None) -> dict[str, str]:
    command = ["gh", "variable", "list", "--json", "name,value"]
    if environment:
        command += ["--env", environment]
    result = subprocess.run(command, cwd=ROOT, capture_output=True, text=True)
    if result.returncode != 0:
        if environment:
            return {}
        raise SystemExit(f"Couldn't list repository variables: {result.stderr.strip()}")
    return {row["name"]: row.get("value", "") for row in json.loads(result.stdout or "[]")}


def main(argv: list[str]) -> int:
    if argv == ["--require-variables"]:
        values = _gh_variables()
        # An environment value overrides the repository one inside that environment's jobs.
        values.update(_gh_variables(ENVIRONMENT))
        problems = missing_pins(values)
        for problem in problems:
            print(f"Missing pin: {problem} (RL-04).", file=sys.stderr)
        if problems:
            return 1
        print("Signing certificate pins are set: " + ", ".join(PINS))
        return 0
    if len(argv) == 2:
        import os

        variable, actual = argv
        ok, message = compare(variable, os.environ.get(variable), actual)
        print(message if ok else f"::error::{message}")
        return 0 if ok else 1
    print(__doc__, file=sys.stderr)
    return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
