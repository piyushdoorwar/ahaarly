"""RL-03a: tests for the CI changed-area rules."""

import pathlib
import sys
import unittest

sys.path.insert(0, str(pathlib.Path(__file__).parent))
from changed_areas import areas, changed  # noqa: E402


class ChangedAreasTest(unittest.TestCase):
    def test_docs_only_runs_neither_job(self):
        self.assertEqual(areas(["spec/22-assistant-skills.md", "README.md", "ui-preview/views.js"]), (False, False))

    def test_android_change_runs_only_android(self):
        self.assertEqual(areas(["app/src/main/java/Example.kt"]), (True, False))
        self.assertEqual(areas(["gradle/libs.versions.toml"]), (True, False))

    def test_service_change_runs_only_services(self):
        self.assertEqual(areas(["backend/Ahaarly.Api/Program.cs"]), (False, True))
        self.assertEqual(areas(["site/index.html", "telemetry/src/index.js"]), (False, True))

    def test_ci_workflow_runs_both(self):
        self.assertEqual(areas([".github/workflows/ci.yml"]), (True, True))

    def test_shared_nutrient_catalog_runs_both(self):
        self.assertEqual(areas(["app/src/main/resources/ahaarly-nutrients.json"]), (True, True))

    def test_shared_http_and_insight_fixtures_run_both(self):
        self.assertEqual(areas(["app/src/test/resources/contracts/operations.json"]), (True, True))
        self.assertEqual(areas(["shared/label-insights/golden-vectors-v2.json"]), (True, True))

    def test_unknown_path_runs_both(self):
        self.assertEqual(areas(["tools/new_thing.sh"]), (True, True))

    def test_unknown_previous_commit_means_everything(self):
        self.assertIsNone(changed("0000000000000000000000000000000000000000", "HEAD"))
        self.assertIsNone(changed("", "HEAD"))


if __name__ == "__main__":
    unittest.main()
