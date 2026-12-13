"""TM-05 the guard rejects a stale or missing review date."""
from datetime import date
import importlib.util
from pathlib import Path
import unittest

spec = importlib.util.spec_from_file_location("guard", Path(__file__).with_name("check_terms_review.py"))
guard = importlib.util.module_from_spec(spec)
spec.loader.exec_module(guard)

PAGE = '<meta name="ahaarly-terms-reviewed" content="{}" /><p class="updated">Version: 13 December 2026</p>'
DAY = date(2026, 12, 13)


class TermsReviewTest(unittest.TestCase):
    def test_TM_05_accepts_review_on_commit_day(self):
        self.assertIsNone(guard.check(PAGE.format("2026-12-13"), DAY, DAY))

    def test_TM_05_rejects_review_before_commit(self):
        self.assertIn("before this commit", guard.check(PAGE.format("2026-12-12"), DAY, DAY))

    def test_TM_05_rejects_future_review(self):
        self.assertIn("future", guard.check(PAGE.format("2026-12-14"), DAY, DAY))

    def test_TM_05_rejects_missing_review(self):
        self.assertIn("no ahaarly-terms-reviewed", guard.check("<p>Terms</p>", DAY, DAY))

    def test_TM_05_rejects_missing_version(self):
        page = '<meta name="ahaarly-terms-reviewed" content="2026-12-13" />'
        self.assertIn("visible version", guard.check(page, DAY, DAY))

    def test_TM_05_live_page_has_version(self):
        html = (Path(__file__).resolve().parents[1] / "site/terms/index.html").read_text(encoding="utf-8")
        self.assertRegex(html, r'class="updated">Version: ')


if __name__ == "__main__":
    unittest.main()
