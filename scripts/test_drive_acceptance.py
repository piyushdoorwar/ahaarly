import json
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch
from check_drive_acceptance import CHECKS, enforced, problems, previously_enforced, main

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

if __name__ == "__main__":
    unittest.main()
