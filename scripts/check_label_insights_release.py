"""LI-21/22: keep Nutrition Insights unavailable in production until a separate approved enablement change."""
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[1]
GRADLE = ROOT / "app/build.gradle.kts"


def problems(source: str) -> list[str]:
    # Fail closed on changes to the currently reviewed literal declaration layout.
    # This is a policy guard, not a general Kotlin parser or proof of APK behavior.
    declarations = re.findall(r'buildConfigField\s*\(\s*"boolean"\s*,\s*"LABEL_INSIGHTS_AVAILABLE"\s*,\s*"([^"]+)"\s*\)', source)
    default = re.search(r'\bdefaultConfig\s*\{(?P<body>.*?)\n\s*\}', source, re.S)
    debug = re.search(r'\bdebug\s*\{(?P<body>.*?)\n\s*\}', source, re.S)
    disabled = r'buildConfigField\s*\(\s*"boolean"\s*,\s*"LABEL_INSIGHTS_AVAILABLE"\s*,\s*"false"\s*\)'
    enabled = disabled.replace('"false"', '"true"')
    errors = []
    if declarations != ["false", "true"] or source.count('"LABEL_INSIGHTS_AVAILABLE"') != 2:
        errors.append("expected only default false and debug true declarations")
    if not default or not re.search(disabled, default.group("body")):
        errors.append("default configuration must explicitly disable insights")
    if not debug or not re.search(enabled, debug.group("body")):
        errors.append("only debug may enable insights")
    return errors


def main() -> int:
    errors = problems(GRADLE.read_text(encoding="utf-8"))
    if errors:
        print("LI-22 blocked: " + "; ".join(errors))
        print("Separate reviewed enablement requires live Terms, physical device/TalkBack, performance, final CI and explicit operator approval.")
        return 1
    print("LI-22: production remains disabled; debug acceptance builds permitted.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
