#!/usr/bin/env python3
"""RL-04 (RV-Q4): the certificate pin check fails on unset, malformed and mismatched pins."""
import importlib.util
import os
import subprocess
import sys
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SCRIPT = ROOT / "scripts/check_cert_pin.py"
spec = importlib.util.spec_from_file_location("check_cert_pin", SCRIPT)
MOD = importlib.util.module_from_spec(spec)
spec.loader.exec_module(MOD)

DIGEST = "ab" * 32
OTHER = "cd" * 32
COLONS = ":".join(DIGEST[i:i + 2].upper() for i in range(0, 64, 2))


def run(variable: str, value: str | None, actual: str) -> subprocess.CompletedProcess:
    env = {k: v for k, v in os.environ.items() if k != variable}
    if value is not None:
        env[variable] = value
    return subprocess.run([sys.executable, str(SCRIPT), variable, actual],
                          env=env, capture_output=True, text=True)


class CertPinTest(unittest.TestCase):
    def test_RL_04_match_passes_ignoring_case_and_separators(self):
        ok, message = MOD.compare("AHAARLY_RELEASE_CERT_SHA256", COLONS, DIGEST)
        self.assertTrue(ok, message)
        self.assertEqual(run("AHAARLY_RELEASE_CERT_SHA256", COLONS, DIGEST).returncode, 0)

    def test_RL_04_mismatch_fails_and_prints_both_digests(self):
        result = run("AHAARLY_UPLOAD_CERT_SHA256", OTHER, DIGEST)
        self.assertEqual(result.returncode, 1)
        self.assertIn("AHAARLY_UPLOAD_CERT_SHA256", result.stdout)
        self.assertIn(DIGEST, result.stdout)
        self.assertIn(OTHER, result.stdout)

    def test_RL_04_unset_or_empty_fails_and_names_the_variable(self):
        for value in (None, "", "   "):
            result = run("AHAARLY_RELEASE_CERT_SHA256", value, DIGEST)
            self.assertEqual(result.returncode, 1, value)
            self.assertIn("AHAARLY_RELEASE_CERT_SHA256 is not set", result.stdout)
            self.assertIn(DIGEST, result.stdout)

    def test_RL_04_malformed_pin_fails(self):
        for value in ("abc", DIGEST + "00", DIGEST[:-1] + "g", "SHA256: " + DIGEST):
            result = run("AHAARLY_RELEASE_CERT_SHA256", value, DIGEST)
            self.assertEqual(result.returncode, 1, value)
            self.assertIn("malformed", result.stdout)

    def test_RL_04_unreadable_actual_digest_fails(self):
        self.assertEqual(run("AHAARLY_RELEASE_CERT_SHA256", DIGEST, "").returncode, 1)

    def test_RL_21_preflight_requires_both_pins(self):
        self.assertEqual(MOD.missing_pins({n: DIGEST for n in MOD.PINS}), [])
        problems = MOD.missing_pins({"AHAARLY_RELEASE_CERT_SHA256": DIGEST,
                                     "AHAARLY_UPLOAD_CERT_SHA256": "nope"})
        self.assertEqual(len(problems), 1)
        self.assertIn("AHAARLY_UPLOAD_CERT_SHA256 is malformed", problems[0])
        self.assertEqual(len(MOD.missing_pins({})), 2)

    def test_RL_04_release_workflow_uses_the_required_check(self):
        workflow = (ROOT / ".github/workflows/release.yml").read_text()
        for name in MOD.PINS:
            self.assertIn(f"scripts/check_cert_pin.py {name}", workflow)
        self.assertNotIn('if [ -n "$EXPECTED_', workflow)
        preflight = (ROOT / "scripts/release_preflight.sh").read_text()
        self.assertIn("check_cert_pin.py --require-variables", preflight)


if __name__ == "__main__":
    unittest.main()
