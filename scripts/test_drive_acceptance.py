import json
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch
from check_drive_acceptance import CHECKS, enforced, play_upload_allowed, problems, previously_enforced, main

class AcceptanceTest(unittest.TestCase):
    def test_pending_evidence_blocks_release(self):
        self.assertTrue(problems({}, "fixture"))

    def test_complete_current_evidence_passes(self):
        evidence = dict(source_sha256="fixture", tested_on="2026-01-01",
                        device="Test model", android_version="16",
                        checks={name: "passed" for name in CHECKS})
        self.assertEqual([], problems(evidence, "fixture"))
        self.assertTrue(problems(evidence, "new code"))
        evidence["checks"][CHECKS[0]] = "pending"
        self.assertTrue(problems(evidence, "fixture"))

    def test_DS_24a_committed_activation_cannot_be_reversed(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            def git(*args):
                subprocess.run(["git", *args], cwd=root, check=True, capture_output=True)
            git("init", "-q")
            git("config", "user.name", "Fixture")
            git("config", "user.email", "fixture@example.invalid")
            git("config", "commit.gpgsign", "false")
            evidence = root / "spec" / "drive-sync-acceptance.json"
            evidence.parent.mkdir()
            def commit(value):
                evidence.write_text(json.dumps({"enforced": value}))
                git("add", "spec/drive-sync-acceptance.json")
                git("commit", "-qm", "fixture")
            commit(False)
            self.assertFalse(previously_enforced(root))
            commit(True)
            self.assertTrue(previously_enforced(root))
            commit(False)
            self.assertTrue(previously_enforced(root))

    def test_DS_24a_release_rejects_disabled_gate_even_with_complete_evidence(self):
        evidence = dict(enforced=False, source_sha256="fixture", tested_on="2026-01-01",
                        device="Test model", android_version="16",
                        checks={name: "passed" for name in CHECKS})
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "evidence.json"
            path.write_text(json.dumps(evidence))
            with patch("check_drive_acceptance.EVIDENCE", path), \
                 patch("check_drive_acceptance.fingerprint", return_value="fixture"), \
                 patch("check_drive_acceptance.previously_enforced", return_value=True), \
                 patch("sys.argv", ["check_drive_acceptance.py"]):
                self.assertEqual(1, main())

    def test_DS_24a_only_explicit_false_defers_the_gate(self):
        self.assertFalse(enforced({"enforced": False}))
        self.assertTrue(enforced({"enforced": True}))
        self.assertTrue(enforced({}))
        self.assertTrue(enforced({"enforced": "false"}))
        self.assertTrue(enforced(None))

    def test_DS_24a_play_upload_runs_when_enforced_or_internal_flag_set(self):
        self.assertTrue(play_upload_allowed({"enforced": True}))
        self.assertTrue(play_upload_allowed({"enforced": False, "internal_track_before_acceptance": True}))
        self.assertFalse(play_upload_allowed({"enforced": False}))
        self.assertFalse(play_upload_allowed({"enforced": False, "internal_track_before_acceptance": "true"}))
        self.assertFalse(play_upload_allowed({}))
        self.assertFalse(play_upload_allowed(None))

    def test_DS_24a_play_upload_flag_prints_true_or_false(self):
        for value, expected in ((dict(enforced=False, internal_track_before_acceptance=True), "true"),
                                (dict(enforced=False), "false")):
            with tempfile.TemporaryDirectory() as tmp:
                path = Path(tmp) / "evidence.json"
                path.write_text(json.dumps(value))
                with patch("check_drive_acceptance.EVIDENCE", path), patch("sys.argv", ["check_drive_acceptance.py", "--play-upload"]), \
                     patch("builtins.print") as printed:
                    self.assertEqual(0, main())
                    printed.assert_called_once_with(expected)
        with patch("check_drive_acceptance.EVIDENCE", Path(tempfile.gettempdir()) / "no-such-evidence.json"), \
             patch("sys.argv", ["check_drive_acceptance.py", "--play-upload"]), patch("builtins.print") as printed:
            self.assertEqual(0, main())
            printed.assert_called_once_with("false")

if __name__ == "__main__":
    unittest.main()
