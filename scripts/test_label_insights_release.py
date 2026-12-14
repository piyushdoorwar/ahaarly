"""Regression tests for the disabled production Nutrition Insights policy."""
import unittest
from check_label_insights_release import GRADLE, problems

FIXTURE = '''
android {
    defaultConfig {
        buildConfigField("boolean", "LABEL_INSIGHTS_AVAILABLE", "false")
    }
    buildTypes {
        debug {
            buildConfigField("boolean", "LABEL_INSIGHTS_AVAILABLE", "true")
        }
        release {
        }
    }
}
'''


class LabelInsightsReleaseTest(unittest.TestCase):
    def test_current_configuration(self):
        self.assertEqual([], problems(GRADLE.read_text(encoding="utf-8")))

    def test_debug_only(self):
        self.assertEqual([], problems(FIXTURE))

    def test_default_enabled_blocks(self):
        self.assertTrue(problems(FIXTURE.replace('"false"', '"true"')))

    def test_release_override_blocks(self):
        self.assertTrue(problems(FIXTURE.replace("release {", 'release {\n buildConfigField("boolean", "LABEL_INSIGHTS_AVAILABLE", "true")')))

    def test_missing_or_nonliteral_blocks(self):
        self.assertTrue(problems(FIXTURE.replace('"false"', "flag")))
        self.assertTrue(problems(FIXTURE.replace('buildConfigField("boolean", "LABEL_INSIGHTS_AVAILABLE", "false")', "")))


if __name__ == "__main__":
    unittest.main()
