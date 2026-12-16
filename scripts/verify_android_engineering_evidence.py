"""RSI-06/08/11: isolated same-run Android evidence verification, never runtime intake."""
import argparse
import hashlib
import json
import re
import xml.etree.ElementTree as ET
from pathlib import Path

VERSION = 1
VARIANTS = ("testSiteDebugUnitTest", "testPlayDebugUnitTest")
PREFIX = "com.piyushdoorwar.ahaarly"
FIXTURES = (
    (PREFIX + ".core.chat.SkillValidationTest",
     "RSI-06 engineering fixture rejects wrong surface tool and malformed editor input",
     "ToolContractMismatch"),
    (PREFIX + ".data.db.RepositoryReliabilityTest",
     "RSI-06 engineering fixture rolls back review when catalog evidence conflicts",
     "PersistenceInvariantMismatch"),
)
MAX_REPORT_BYTES = 2 * 1024 * 1024

def verify(root, commit, run_id, attempt):
    if not re.fullmatch(r"[0-9a-f]{40}", commit) or not re.fullmatch(r"[1-9][0-9]{0,19}", run_id) or not re.fullmatch(r"[1-9][0-9]{0,5}", attempt):
        raise ValueError("Invalid CI identity")
    root = Path(root)
    identity = root / "identity.json"
    if identity.stat().st_size > 1024 or json.loads(identity.read_text()) != {"commit": commit, "run_id": run_id, "attempt": attempt}:
        raise ValueError("Evidence belongs to another CI execution")
    observations = []
    for classname, name, defect in FIXTURES:
        hashes = {}
        for variant in VARIANTS:
            report = root / variant / f"TEST-{classname}.xml"
            if report.stat().st_size > MAX_REPORT_BYTES:
                raise ValueError("Oversized fixture report")
            payload = report.read_bytes()
            if len(payload) > MAX_REPORT_BYTES or b"<!DOCTYPE" in payload.upper() or b"<!ENTITY" in payload.upper():
                raise ValueError("Unsafe fixture report")
            suite = ET.fromstring(payload)
            if suite.tag != "testsuite" or suite.get("name") != classname:
                raise ValueError("Wrong fixture suite")
            matches = [case for case in suite.findall("testcase")
                       if case.get("name") == name and case.get("classname") == classname]
            if len(matches) != 1 or len(matches[0]) != 0:
                raise ValueError("Missing, duplicate, skipped or failed fixture")
            if any(suite.get(field) != "0" for field in ("failures", "errors", "skipped")):
                raise ValueError("Fixture suite not fully successful")
            hashes[variant] = hashlib.sha256(payload).hexdigest()
        observations.append({"skill": "MyFoodEditor", "defect": defect, "result": "not_reproduced",
                             "report_sha256": hashes})
    return {"schema": 1, "fixture_version": VERSION, "commit": commit, "run_id": run_id,
            "attempt": attempt, "observations": observations}

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("root", type=Path)
    parser.add_argument("commit")
    parser.add_argument("run_id")
    parser.add_argument("attempt")
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    # Never leave a stale success summary after a failed verification.
    args.output.unlink(missing_ok=True)
    summary = verify(args.root, args.commit, args.run_id, args.attempt)
    args.output.write_text(json.dumps(summary, indent=2) + "\n", encoding="utf-8")

if __name__ == "__main__":
    main()
