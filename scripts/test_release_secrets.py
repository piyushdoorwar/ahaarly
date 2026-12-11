#!/usr/bin/env python3
"""RL-21: the preflight's secret list comes from release.yml and cannot drift."""
import importlib.util
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
spec = importlib.util.spec_from_file_location("release_secrets", ROOT / "scripts/release_secrets.py")
MOD = importlib.util.module_from_spec(spec)
spec.loader.exec_module(MOD)

FIXTURE = """
jobs:
  android:
    environment: production
    env:
      AHAARLY_KEYSTORE_BASE64: ${{ secrets.AHAARLY_KEYSTORE_BASE64 }}
      GH_TOKEN: ${{ secrets.GITHUB_TOKEN }}
    steps:
      - run: echo "${{ secrets.TELEMETRY_BACKEND_SECRET }}" | wc -c
      - run: echo ${{secrets.AHAARLY_KEYSTORE_BASE64}}
"""

SIGNING = {
    "AHAARLY_KEYSTORE_BASE64", "AHAARLY_KEYSTORE_PASSWORD", "AHAARLY_KEY_ALIAS", "AHAARLY_KEY_PASSWORD",
    "AHAARLY_UPLOAD_KEYSTORE_BASE64", "AHAARLY_UPLOAD_KEYSTORE_PASSWORD",
    "AHAARLY_UPLOAD_KEY_ALIAS", "AHAARLY_UPLOAD_KEY_PASSWORD",
}


class ReleaseSecretsTests(unittest.TestCase):
    def test_rl_21_secret_names_parsed_from_the_workflow(self):
        self.assertEqual({"AHAARLY_KEYSTORE_BASE64", "TELEMETRY_BACKEND_SECRET"}, MOD.required(FIXTURE))
        self.assertEqual({"production"}, MOD.environments(FIXTURE))

    def test_rl_21_release_workflow_names_all_eight_signing_secrets(self):
        needed = MOD.required((ROOT / ".github/workflows/release.yml").read_text())
        self.assertTrue(SIGNING <= needed, sorted(SIGNING - needed))
        self.assertNotIn("GITHUB_TOKEN", needed)

    def test_rl_21_reports_only_absent_names_in_order(self):
        self.assertEqual(["B", "C"], MOD.missing({"C", "A", "B"}, {"A", "D"}))
        self.assertEqual([], MOD.missing({"A"}, {"A", "B"}))


if __name__ == "__main__":
    unittest.main()
