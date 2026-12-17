#!/usr/bin/env python3
"""Tests for scripts/check_live_claude_output.py (CL-05f guard, RL-21)."""
import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(__file__))
from check_live_claude_output import check  # noqa: E402

P = "LiveClaudeContractTest > CL-05f food chat request is accepted on every route PASSED"
S = "LiveClaudeContractTest > CL-05f chat title request is accepted SKIPPED"
F = "LiveClaudeContractTest > CL-05f a stated drink volume comes back as a valid proposal FAILED"
X = "LiveClaudeContractTest > CL-09b compare full and reduced replay on an independent synthetic drink SKIPPED"


class LiveClaudeGuard(unittest.TestCase):
    def test_all_skipped_fails_even_though_the_build_succeeds(self):
        out = "\n".join([S, X, "BUILD SUCCESSFUL in 10s"])
        problems = check(out)
        self.assertTrue(any("skipped" in p for p in problems))
        self.assertTrue(any("no live test passed" in p for p in problems))

    def test_passed_with_only_the_optional_experiment_skipped_passes(self):
        self.assertEqual(check("\n".join([P, X, "BUILD SUCCESSFUL"])), [])

    def test_experiment_skip_fails_when_the_experiment_is_required(self):
        self.assertTrue(check("\n".join([P, X]), experiment=True))

    def test_any_other_skip_fails(self):
        self.assertTrue(any("skipped" in p for p in check("\n".join([P, S]))))

    def test_a_failure_fails(self):
        self.assertTrue(any("failed" in p for p in check("\n".join([P, F]))))

    def test_empty_output_fails(self):
        self.assertTrue(check(""))


if __name__ == "__main__":
    unittest.main()
