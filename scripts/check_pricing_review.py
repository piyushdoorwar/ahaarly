"""UL-06: release guard. Price verification is a human review of the official page."""
from pathlib import Path
from datetime import date, datetime, timezone
import re
import subprocess

root = Path(__file__).resolve().parents[1]
source = root / "app/src/main/java/com/piyushdoorwar/ahaarly/core/usage/UsagePricing.kt"
match = re.search(r'const val CHECKED_ON = "(\d{4}-\d{2}-\d{2})"', source.read_text())
if not match:
    raise SystemExit("Pricing check date missing")
checked = date.fromisoformat(match.group(1))
commit = datetime.fromtimestamp(int(subprocess.check_output(
    ["git", "show", "-s", "--format=%ct", "HEAD"], cwd=root, text=True).strip()), timezone.utc).date()
if checked < commit or checked > datetime.now(timezone.utc).date():
    raise SystemExit("Review Anthropic's official pricing page and update CHECKED_ON before tagging this release.")
print(f"Pricing review dated {checked}; tagged commit UTC date {commit}.")
