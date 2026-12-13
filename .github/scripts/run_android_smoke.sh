#!/usr/bin/env bash
# PL-26: run the emulator UI smoke suite and print each failing test with its assertion.
# Called as one line from android-emulator-runner, which runs every line of its `script`
# in a separate `sh -c`, so multi-line shell (heredocs, variables) must live here.
set -uo pipefail
status=0
./gradlew --no-daemon --console=plain --max-workers=2 connectedPlayDebugAndroidTest || status=$?
python3 - <<'PY'
import pathlib
import xml.etree.ElementTree as ET

for report in pathlib.Path("app/build/outputs/androidTest-results/connected").rglob("TEST-*.xml"):
    for case in ET.parse(report).iter("testcase"):
        for failure in list(case.findall("failure")) + list(case.findall("error")):
            print("FAILED:", case.get("classname"), case.get("name"))
            print(failure.text or failure.get("message", "No failure details"))
PY
exit "$status"
