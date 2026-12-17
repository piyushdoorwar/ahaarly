#!/usr/bin/env python3
"""CL-05f guard: read the filtered Gradle output of the live Claude check on stdin and fail
when the check did not really run.

A plain `gradle test` run reports BUILD SUCCESSFUL when every live test is skipped (no key
set), which once let a release preflight pass without calling Claude. This passes only when
at least one live test PASSED, nothing FAILED, and nothing was SKIPPED except the opt-in
CL-09b experiment (skipped unless AHAARLY_LIVE_HISTORY_EXPERIMENT=1; pass --experiment
to require it too). Prints test names and counts only, never request or response bodies.
"""
import re
import sys

EXPERIMENT = "CL-09b"
RESULT = re.compile(r"LiveClaudeContractTest\s*>\s*(?P<name>.+?)\s+(?P<state>PASSED|FAILED|SKIPPED)\s*$")


def check(text: str, experiment: bool = False) -> list[str]:
    passed, failed, skipped = [], [], []
    for line in text.splitlines():
        m = RESULT.search(line.strip())
        if not m:
            continue
        {"PASSED": passed, "FAILED": failed, "SKIPPED": skipped}[m["state"]].append(m["name"])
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
    problems = check(sys.stdin.read(), experiment="--experiment" in argv)
    for problem in problems:
        print(f"CL-05f guard: {problem}", file=sys.stderr)
    if not problems:
        print("CL-05f guard: live tests ran and passed.")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
