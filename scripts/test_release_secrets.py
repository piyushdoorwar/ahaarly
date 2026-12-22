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

    def test_pl_10_only_explicit_false_defers_play_credentials(self):
        self.assertFalse(MOD.play_enabled({"enforced": False}))
        self.assertFalse(MOD.play_enabled({"enforced": False, "internal_track_before_acceptance": False}))
        for evidence in ({"enforced": True}, {}, None, {"enforced": "false"},
                         {"enforced": False, "internal_track_before_acceptance": True}):
            self.assertTrue(MOD.play_enabled(evidence))

    def test_pl_10_release_is_internal_and_requires_drive_acceptance(self):
        workflow = (ROOT / ".github/workflows/release.yml").read_text()
        self.assertIn('play_upload: ${{ steps.drive.outputs.enabled }}', workflow)
        self.assertIn("if: needs.prepare.outputs.play_upload == 'true'", workflow)
        play = workflow.split("  publish_play:\n", 1)[1]
        self.assertIn("environment: production", play)
        self.assertIn("tracks: internal", play)
        self.assertIn("status: completed", play)
        self.assertIn("secrets." + MOD.PLAY_SECRET, play)
        self.assertIn("sha256sum --check --strict SHA256SUMS", play)
        self.assertNotIn("tracks: production", play)
        # DS-24a (relaxed 2026-12-17): the upload decision comes from the guard, which allows an
        # enforced gate or the operator's explicit internal-track flag; never a bare "not false".
        self.assertIn("check_drive_acceptance.py --play-upload", workflow)
        self.assertIn("needs.prepare.outputs.play_upload == 'true'", workflow)

    def test_rl_21_reusable_workflow_callers_need_repository_level_secrets(self):
        fixture = """
jobs:
  build:
    environment: production
    env:
      A: ${{ secrets.ONLY_IN_BUILD }}
  api:
    uses: ./.github/workflows/deploy.yml
    secrets:
      PASSED: ${{ secrets.PASSED_TO_CALLEE }}
"""
        self.assertEqual({"PASSED_TO_CALLEE"}, MOD.caller_secrets(fixture))
        real = MOD.caller_secrets((ROOT / ".github/workflows/release.yml").read_text())
        self.assertIn("AHAARLY_HOSTED_AI_KEY_ENCRYPTION_KEY", real)
        self.assertIn("AHAARLY_HOSTED_AI_VOUCHER_PEPPER", real)
        self.assertNotIn("AHAARLY_KEYSTORE_BASE64", real)

    def test_pi_26_play_integrity_key_is_read_but_optional(self):
        workflow = (ROOT / ".github/workflows/release.yml").read_text()
        name = "AHAARLY_PLAY_INTEGRITY_SERVICE_ACCOUNT_JSON"
        self.assertIn(name, MOD.required(workflow))
        self.assertIn(name, MOD.caller_secrets(workflow))
        self.assertNotIn(name, MOD.required_for_release(workflow))
        # Every other secret stays required.
        self.assertEqual(MOD.required(workflow) - MOD.OPTIONAL, MOD.required_for_release(workflow))
        deploy = (ROOT / ".github/workflows/deploy-aws.yml").read_text()
        self.assertIn(name + ":\n        required: false", deploy)
        self.assertIn("vars.AHAARLY_PLAY_INTEGRITY_CLOUD_PROJECT_NUMBER", deploy)

    def test_bl_46_play_billing_key_and_secret_are_read_but_optional(self):
        workflow = (ROOT / ".github/workflows/release.yml").read_text()
        deploy = (ROOT / ".github/workflows/deploy-aws.yml").read_text()
        for name in ("AHAARLY_PLAY_BILLING_SERVICE_ACCOUNT_JSON", "AHAARLY_PLAY_BILLING_SECRET"):
            self.assertIn(name, MOD.required(workflow))
            self.assertIn(name, MOD.caller_secrets(workflow))
            self.assertNotIn(name, MOD.required_for_release(workflow))
            self.assertIn(name + ":\n        required: false", deploy)
        self.assertEqual({"AHAARLY_PLAY_INTEGRITY_SERVICE_ACCOUNT_JSON", "AHAARLY_PLAY_BILLING_SERVICE_ACCOUNT_JSON",
                          "AHAARLY_PLAY_BILLING_SECRET"}, MOD.OPTIONAL)
        self.assertIn("vars.AHAARLY_PLAY_BILLING_RTDN_PUSH_EMAIL", deploy)

    def test_rl_21_reports_only_absent_names_in_order(self):
        self.assertEqual(["B", "C"], MOD.missing({"C", "A", "B"}, {"A", "D"}))
        self.assertEqual([], MOD.missing({"A"}, {"A", "B"}))


if __name__ == "__main__":
    unittest.main()
