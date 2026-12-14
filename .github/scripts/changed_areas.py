"""RL-03a: decide which CI jobs a change needs, from the paths it touches.

Prints GitHub output lines `android=true|false` and `services=true|false`.
Usage: changed_areas.py <before-sha> <after-sha>
"""

import subprocess
import sys

ANDROID = (
    "app/", "gradle/", "build.gradle.kts", "settings.gradle.kts", "gradle.properties",
    "gradlew", "gradlew.bat", "scripts/test_conversation_migration.py",
)
SERVICES = ("backend/", "site/", "telemetry/", ".dockerignore", ".github/scripts/")
BOTH = (".github/workflows/ci.yml", ".github/scripts/changed_areas.py", "app/src/main/resources/ahaarly-nutrients.json")
# Changes that need neither job; the public guard still runs for every change.
DOCS = (
    "spec/", "ui-preview/", ".githooks/", ".github/ISSUE_TEMPLATE/", ".github/dependabot.yml",
    "scripts/public_guard.py", "LICENSE", ".gitattributes", ".gitignore",
)


def areas(paths):
    android = services = False
    for path in paths:
        if path in BOTH or path.startswith(("app/src/test/resources/contracts/", "shared/label-insights/")):
            android = services = True
        elif path.startswith(ANDROID):
            android = True
        elif path.startswith(SERVICES):
            services = True
        elif path.startswith(DOCS) or ("/" not in path and path.endswith(".md")):
            continue
        else:
            # Unknown paths run everything rather than skip a check.
            android = services = True
    return android, services


def changed(before, after):
    if not before or set(before) == {"0"}:
        return None
    result = subprocess.run(["git", "diff", "--name-only", before, after], capture_output=True, text=True)
    if result.returncode != 0:
        return None
    return [line for line in result.stdout.splitlines() if line]


def main():
    before = sys.argv[1] if len(sys.argv) > 1 else ""
    after = sys.argv[2] if len(sys.argv) > 2 else "HEAD"
    paths = changed(before, after)
    android, services = (True, True) if paths is None else areas(paths)
    print(f"android={'true' if android else 'false'}")
    print(f"services={'true' if services else 'false'}")


if __name__ == "__main__":
    main()
