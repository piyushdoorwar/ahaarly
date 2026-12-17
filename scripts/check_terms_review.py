"""TM-05: release guard. The Terms review is a human reading against every change since the last tag."""
from datetime import date, datetime, timedelta, timezone
from pathlib import Path
import re
import subprocess
import sys

# CI-11: the project works in IST, so compare dates in IST rather than UTC.
IST = timezone(timedelta(hours=5, minutes=30))
ROOT = Path(__file__).resolve().parents[1]
TERMS = ROOT / "site/terms/index.html"
HOME = ROOT / "site/index.html"
STALE_OWN_KEY_RE = re.compile(r"\byour own (?:anthropic )?key\b|anthropic bills you directly", re.IGNORECASE)


def check(html: str, commit_day: date, today: date, home_html: str | None = None) -> str | None:
    """Returns the failure reason, or None when the review is current."""
    match = re.search(r'<meta name="ahaarly-terms-reviewed" content="(\d{4}-\d{2}-\d{2})"', html)
    if not match:
        return "the Terms page has no ahaarly-terms-reviewed date"
    if not re.search(r'class="updated">Version: [0-9]{1,2} [A-Z][a-z]+ [0-9]{4}<', html):
        return "the Terms page has no visible version date"
    reviewed = date.fromisoformat(match.group(1))
    if reviewed < commit_day:
        return f"the Terms were last reviewed {reviewed}, before this commit ({commit_day})"
    if reviewed > today:
        return f"the Terms review date {reviewed} is in the future"
    if home_html is not None and STALE_OWN_KEY_RE.search(home_html):
        return "site/index.html still contains stale bring-your-own-key billing copy (SITE-1)"
    return None


def main() -> int:
    commit_day = datetime.fromtimestamp(int(subprocess.check_output(
        ["git", "show", "-s", "--format=%ct", "HEAD"], cwd=ROOT, text=True).strip()), IST).date()
    reason = check(
        TERMS.read_text(encoding="utf-8"),
        commit_day,
        datetime.now(IST).date(),
        HOME.read_text(encoding="utf-8"),
    )
    if reason:
        print(f"Terms review failed: {reason}. Read site/terms/ against every change since the last "
              "tag, update it, set ahaarly-terms-reviewed to today, commit and push (TM-05).")
        return 1
    print("Terms review is current for this commit (TM-05).")
    return 0


if __name__ == "__main__":
    sys.exit(main())
