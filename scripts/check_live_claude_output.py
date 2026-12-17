#!/usr/bin/env python3
"""CL-05f guard: read Gradle's JUnit result file for the live Claude check and fail when the
check did not really run.

A plain `gradle test` run reports BUILD SUCCESSFUL when every live test is skipped (no key
set), which once let a release preflight pass without calling Claude. This passes only when
at least one live test passed, nothing failed or errored, and nothing was skipped except the
opt-in CL-09b experiment (skipped unless AHAARLY_LIVE_HISTORY_EXPERIMENT=1; pass
--experiment to require it too). A missing result file fails. Prints test names and counts
only, never request or response bodies.

Usage: check_live_claude_output.py RESULT.xml [--experiment]
"""
import os
import sys
import xml.etree.ElementTree as ET

EXPERIMENT = "CL-09b"


def check(xml_text: str, experiment: bool = False) -> list[str]:
    try:
        root = ET.fromstring(xml_text)
    except ET.ParseError as e:
        return [f"the result file is not valid JUnit XML ({e})"]
    passed, failed, skipped = [], [], []
    for case in root.iter("testcase"):
        name = case.get("name", "?")
        if case.find("failure") is not None or case.find("error") is not None:
            failed.append(name)
        elif case.find("skipped") is not None:
            skipped.append(name)
        else:
            passed.append(name)
    problems = []
    if failed:
        problems.append(f"{len(failed)} live test(s) failed: " + "; ".join(failed))
    unexpected = [n for n in skipped if experiment or EXPERIMENT not in n]
    if unexpected:
        problems.append(
            f"{len(unexpected)} live test(s) were skipped, so Claude was not called: "
            + "; ".join(unexpected)
            + ". Set AHAARLY_LIVE_CLAUDE_KEY (scripts/live_claude_check.sh does this from the variable you name)."
        )
    if not passed:
        problems.append("no live test passed; the check did not run")
    return problems


def main(argv: list[str]) -> int:
    paths = [a for a in argv if not a.startswith("--")]
    if len(paths) != 1:
        print("usage: check_live_claude_output.py RESULT.xml [--experiment]", file=sys.stderr)
        return 2
    if not os.path.isfile(paths[0]):
        print(f"CL-05f guard: no result file at {paths[0]}; the live tests did not run.", file=sys.stderr)
        return 1
    with open(paths[0], encoding="utf-8") as f:
        problems = check(f.read(), experiment="--experiment" in argv)
    for problem in problems:
        print(f"CL-05f guard: {problem}", file=sys.stderr)
    if not problems:
        print("CL-05f guard: live tests ran and passed.")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
