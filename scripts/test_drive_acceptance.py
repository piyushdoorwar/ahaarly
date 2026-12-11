import unittest
from check_drive_acceptance import CHECKS, problems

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

if __name__ == "__main__":
    unittest.main()
