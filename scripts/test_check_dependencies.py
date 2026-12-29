#!/usr/bin/env python3
"""SEC-20: a known vulnerable version fails, and so does an expired exception. Advisories here are invented."""

import datetime
import json
import unittest

import check_dependencies as check

TODAY = datetime.date(2026, 12, 29)
TREE = r"""
playReleaseRuntimeClasspath - Runtime classpath of compilation 'playRelease'.
+--- androidx.core:core-ktx:1.17.0
|    +--- com.example:network:4.9.0 -> 4.12.0 (*)
|    \--- com.example:constraint:1.0 (c)
+--- com.example:strict:{strictly 2.1} -> 2.1
+--- com.example:moved:1.0 -> com.example:arrived:2.0
\--- com.example:managed -> 3.0
"""


def service(vulnerable, details):
    def fetch(path, body=None):
        if path == "querybatch":
            return {"results": [{"vulns": [{"id": name} for name in vulnerable.get(query["package"]["purl"], [])]}
                                if query["package"]["purl"] in vulnerable else {} for query in body["queries"]]}
        return details[path.removeprefix("vulns/")]
    return fetch


class DependencyCheck(unittest.TestCase):
    def test_the_version_that_is_used_is_the_one_checked(self):
        self.assertEqual(check.gradle_packages(TREE), {
            "pkg:maven/androidx.core/core-ktx@1.17.0", "pkg:maven/com.example/network@4.12.0", "pkg:maven/com.example/strict@2.1",
            "pkg:maven/com.example/arrived@2.0", "pkg:maven/com.example/managed@3.0"})
        nuget = {"projects": [{"frameworks": [{"topLevelPackages": [{"id": "Example.Json", "resolvedVersion": "8.0.0"}],
                                               "transitivePackages": [{"id": "Example.Core", "resolvedVersion": "1.2.3"}]}]}]}
        self.assertEqual(check.nuget_packages(json.dumps(nuget)), {"pkg:nuget/Example.Json@8.0.0", "pkg:nuget/Example.Core@1.2.3"})
        npm = {"packages": {"": {}, "node_modules/shipped": {"version": "1.0.0"}, "node_modules/@example/tool": {"version": "2.0.0", "dev": True},
                            "node_modules/a/node_modules/@example/inner": {"version": "3.0.0"}}}
        self.assertEqual(check.npm_packages(json.dumps(npm)), {"pkg:npm/shipped@1.0.0", "pkg:npm/%40example/inner@3.0.0"})

    def test_a_known_high_or_critical_hole_fails_and_a_lower_one_is_noted(self):
        packages = {"pkg:maven/a/bad@1", "pkg:maven/a/meh@1", "pkg:maven/a/good@1", "pkg:maven/a/old@1"}
        fetch = service({"pkg:maven/a/bad@1": ["GHSA-bad"], "pkg:maven/a/meh@1": ["GHSA-meh"], "pkg:maven/a/old@1": ["GHSA-old"]}, {
            "GHSA-bad": {"summary": "Invented hole", "aliases": ["CVE-2026-1"], "database_specific": {"severity": "HIGH"}},
            "GHSA-meh": {"summary": "Small", "database_specific": {"severity": "MODERATE"}},
            "GHSA-old": {"withdrawn": "2026-01-01T00:00:00Z", "database_specific": {"severity": "CRITICAL"}}})
        blocking, noted = check.check(packages, set(), fetch)
        self.assertEqual(blocking, ["HIGH GHSA-bad pkg:maven/a/bad@1: Invented hole"])
        self.assertEqual(len(noted), 1)
        self.assertEqual(check.check(packages, {"CVE-2026-1"}, fetch)[0], [], "an exception can name the CVE")

    def test_an_exception_needs_a_reason_and_an_end_within_thirty_days(self):
        self.assertEqual(check.exceptions("# note\nGHSA-a 2027-01-28 fix is due next week\n", TODAY), ({"GHSA-a"}, []))
        for line in ("GHSA-a 2026-12-28 it was fine", "GHSA-a 2027-01-29 too long", "GHSA-a 2027-01-02", "GHSA-a soon reason"):
            allowed, problems = check.exceptions(line, TODAY)
            self.assertEqual((allowed, len(problems)), (set(), 1), line)

    def test_every_page_of_a_long_answer_is_read(self):
        pages = iter([{"results": [{"vulns": [{"id": "A"}], "next_page_token": "more"}]}, {"results": [{"vulns": [{"id": "B"}]}]}])
        self.assertEqual(set(check.advisories({"pkg:npm/a@1"}, lambda path, body=None: next(pages))), {"A", "B"})
        with self.assertRaises(ValueError):
            check.advisories({"pkg:npm/a@1"}, lambda path, body=None: {"results": []})


if __name__ == "__main__":
    unittest.main()
