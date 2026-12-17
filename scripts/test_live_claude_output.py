#!/usr/bin/env python3
"""Tests for scripts/check_live_claude_output.py (CL-05f guard, RL-21)."""
import os
import subprocess
import sys
import tempfile
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from check_live_claude_output import check  # noqa: E402

PASS = '<testcase name="CL-05f food chat request is accepted on every route" classname="x"/>'
SKIP = '<testcase name="CL-05f chat title request is accepted" classname="x"><skipped/></testcase>'
FAIL = '<testcase name="CL-05f a stated drink volume comes back as a valid proposal" classname="x"><failure message="m"/></testcase>'
EXPERIMENT = '<testcase name="CL-09b compare full and reduced replay" classname="x"><skipped/></testcase>'


def suite(*cases: str) -> str:
    return '<?xml version="1.0"?><testsuite name="LiveClaudeContractTest">' + "".join(cases) + "</testsuite>"


class LiveClaudeGuard(unittest.TestCase):
    def test_all_skipped_fails_even_though_the_build_succeeds(self):
        problems = check(suite(SKIP, EXPERIMENT))
        self.assertTrue(any("skipped" in p for p in problems))
        self.assertTrue(any("no live test passed" in p for p in problems))

    def test_passed_with_only_the_optional_experiment_skipped_passes(self):
        self.assertEqual(check(suite(PASS, EXPERIMENT)), [])

    def test_experiment_skip_fails_when_the_experiment_is_required(self):
        self.assertTrue(check(suite(PASS, EXPERIMENT), experiment=True))

    def test_any_other_skip_fails(self):
        self.assertTrue(any("skipped" in p for p in check(suite(PASS, SKIP))))

    def test_a_failure_fails(self):
        self.assertTrue(any("failed" in p for p in check(suite(PASS, FAIL))))

    def test_invalid_xml_fails(self):
        self.assertTrue(check("not xml"))

    def test_a_missing_result_file_fails_from_the_command_line(self):
        r = subprocess.run([sys.executable, os.path.join(HERE, "check_live_claude_output.py"),
                            os.path.join(tempfile.gettempdir(), "no-such-live-result.xml")],
                           capture_output=True, text=True)
        self.assertEqual(r.returncode, 1)
        self.assertIn("did not run", r.stderr)

    def test_a_passing_file_exits_zero_from_the_command_line(self):
        with tempfile.NamedTemporaryFile("w", suffix=".xml", delete=False) as f:
            f.write(suite(PASS, EXPERIMENT))
        try:
            r = subprocess.run([sys.executable, os.path.join(HERE, "check_live_claude_output.py"), f.name],
                               capture_output=True, text=True)
            self.assertEqual(r.returncode, 0, r.stderr)
        finally:
            os.unlink(f.name)


if __name__ == "__main__":
    unittest.main()
