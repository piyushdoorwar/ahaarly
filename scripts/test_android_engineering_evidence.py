import json
import tempfile
import unittest
from pathlib import Path
from xml.etree.ElementTree import Element, SubElement, tostring
from verify_android_engineering_evidence import FIXTURES, VARIANTS, verify

class EvidenceTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.commit = "a" * 40
        (self.root / "identity.json").write_text(json.dumps(
            {"commit": self.commit, "run_id": "123", "attempt": "1"}))
        for variant in VARIANTS:
            (self.root / variant).mkdir()
            for fixture in FIXTURES:
                self.write(variant, fixture)

    def write(self, variant, fixture, mutation=None):
        classname, name, _ = fixture
        suite = Element("testsuite", name=classname, failures="0", errors="0", skipped="0")
        case = SubElement(suite, "testcase", name=name, classname=classname)
        if mutation:
            mutation(suite, case)
        (self.root / variant / f"TEST-{classname}.xml").write_bytes(tostring(suite))

    def check(self):
        return verify(self.root, self.commit, "123", "1")

    def test_both_variants_and_typed_defect(self):
        summary = self.check()
        self.assertEqual([row["defect"] for row in summary["observations"]],
                         ["ToolContractMismatch", "PersistenceInvariantMismatch"])
        self.assertEqual(summary["fixture_version"], 1)
        for row in summary["observations"]:
            self.assertEqual(set(row["report_sha256"]), set(VARIANTS))
            self.assertEqual(row["result"], "not_reproduced")

    def test_stale_commit_or_attempt(self):
        for commit, attempt in [("b"*40, "1"), (self.commit, "2")]:
            with self.assertRaises(ValueError):
                verify(self.root, commit, "123", attempt)

    def test_missing_duplicate_wrong_or_failed_fixture(self):
        for mutation in [
            lambda suite, case: suite.remove(case),
            lambda suite, case: suite.append(case),
            lambda suite, case: case.set("name", "another fixture"),
            lambda suite, case: SubElement(case, "skipped"),
            lambda suite, case: SubElement(case, "failure"),
            lambda suite, case: suite.set("errors", "1"),
        ]:
            with self.subTest(mutation=mutation):
                self.write(VARIANTS[0], FIXTURES[0], mutation)
                with self.assertRaises(ValueError):
                    self.check()
        self.write(VARIANTS[0], FIXTURES[0])
        (self.root / VARIANTS[1] / f"TEST-{FIXTURES[0][0]}.xml").unlink()
        with self.assertRaises(OSError):
            self.check()

    def test_malformed_or_unsafe_xml(self):
        report = self.root / VARIANTS[0] / f"TEST-{FIXTURES[0][0]}.xml"
        report.write_text("<!DOCTYPE testsuite>")
        with self.assertRaises(ValueError):
            self.check()

if __name__ == "__main__":
    unittest.main()
