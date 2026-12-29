#!/usr/bin/env python3
"""SEC-20: fail when something that ships has a known high or critical vulnerability.

Usage: check_dependencies.py [--gradle TREE.txt] [--nuget LIST.json] [--npm package-lock.json]

  --gradle  output of `./gradlew :app:dependencies --configuration playReleaseRuntimeClasspath`
  --nuget   output of `dotnet list PROJECT package --include-transitive --format json`
  --npm     a package-lock.json; development packages don't ship and are left out

The list is OSV.dev, which gathers the GitHub, NuGet, npm and Maven advisories. Its API is public and
gets package names and versions only (https://google.github.io/osv.dev/post-v1-querybatch/).

An exception is one line in .github/dependency-exceptions.txt: the advisory, an end date at most 30
days away, and the reason. An expired or longer one fails the build.
"""

import argparse
import datetime
import json
import pathlib
import re
import sys
import time
import urllib.parse
import urllib.request

API = "https://api.osv.dev/v1/"
EXCEPTIONS = pathlib.Path(__file__).resolve().parent.parent / ".github" / "dependency-exceptions.txt"
MAX_DAYS = 30
BATCH = 500
BLOCKING = {"HIGH", "CRITICAL"}


def purl(kind, name, version):
    return f"pkg:{kind}/" + "/".join(urllib.parse.quote(part, safe="") for part in name.split("/")) + "@" + urllib.parse.quote(version, safe="")


def gradle_packages(text):
    """`group:artifact:asked -> used (*)`: the version that is really used."""
    found = set()
    for line in text.splitlines():
        match = re.search(r"(?:\+---|\\---) ([\w.\-]+):([\w.\-]+)(?::(\{[^}]*\}|\S+))?(?: -> (\S+))?", line)
        if not match or line.rstrip().endswith(("(c)", "(n)")):
            continue
        group, artifact, asked, used = match.groups()
        version = used or asked
        if used and ":" in used:  # replaced by another module
            group, artifact, version = used.split(":")
        version = re.sub(r"^\{strictly ([^}]+)\}$", r"\1", version or "")
        if version:
            found.add(purl("maven", f"{group}/{artifact}", version))
    return found


def nuget_packages(text):
    found = set()
    for project in json.loads(text).get("projects", []):
        for framework in project.get("frameworks", []):
            for package in framework.get("topLevelPackages", []) + framework.get("transitivePackages", []):
                found.add(purl("nuget", package["id"], package["resolvedVersion"]))
    return found


def npm_packages(text):
    found = set()
    for path, package in json.loads(text).get("packages", {}).items():
        if path and not package.get("dev") and not package.get("link") and "version" in package:
            found.add(purl("npm", package.get("name") or path.split("node_modules/")[-1], package["version"]))
    return found


def exceptions(text, today):
    """Returns the allowed advisories and what is wrong with the file."""
    allowed, problems = set(), []
    for number, raw in enumerate(text.splitlines(), 1):
        line = raw.split("#", 1)[0].strip()
        if not line:
            continue
        parts = line.split(None, 2)
        try:
            advisory, end, _reason = parts[0], datetime.date.fromisoformat(parts[1]), parts[2]
        except (IndexError, ValueError):
            problems.append(f"line {number}: write the advisory, an end date (YYYY-MM-DD) and the reason")
            continue
        if end < today:
            problems.append(f"line {number}: the exception for {advisory} ended on {end}")
        elif end > today + datetime.timedelta(days=MAX_DAYS):
            problems.append(f"line {number}: the exception for {advisory} is longer than {MAX_DAYS} days")
        else:
            allowed.add(advisory)
    return allowed, problems


def fetch(path, body=None):
    request = urllib.request.Request(API + path, data=json.dumps(body).encode() if body is not None else None,
                                     headers={"Content-Type": "application/json", "User-Agent": "dependency-check"})
    for attempt in range(4):
        try:
            with urllib.request.urlopen(request, timeout=30) as response:
                return json.load(response)
        except OSError:
            if attempt == 3:
                raise
            time.sleep(2 ** attempt * 3)


def advisories(packages, fetch=fetch):
    """{advisory id: [packages]} for every package."""
    found = {}
    waiting = [(package, None) for package in sorted(packages)]
    while waiting:
        batch, waiting = waiting[:BATCH], waiting[BATCH:]
        queries = [{"package": {"purl": package}, **({"page_token": token} if token else {})} for package, token in batch]
        results = fetch("querybatch", {"queries": queries})["results"]
        if len(results) != len(batch):
            raise ValueError("the advisory list answered for fewer packages than asked")
        for (package, _), result in zip(batch, results):
            for item in (result or {}).get("vulns", []):
                found.setdefault(item["id"], []).append(package)
            if (result or {}).get("next_page_token"):
                waiting.append((package, result["next_page_token"]))
    return found


def check(packages, allowed, fetch=fetch):
    """Returns (blocking, noted) lines."""
    blocking, noted = [], []
    for advisory, affected in sorted(advisories(packages, fetch).items()):
        detail = fetch("vulns/" + urllib.parse.quote(advisory, safe=""))
        if detail.get("withdrawn"):
            continue
        severity = str((detail.get("database_specific") or {}).get("severity") or "UNKNOWN").upper()
        names = {advisory, *detail.get("aliases", [])}
        line = f"{severity} {advisory} {', '.join(affected)}: {detail.get('summary') or 'no summary'}"
        if severity in BLOCKING and not names & allowed:
            blocking.append(line)
        else:
            noted.append(line + (" (exception)" if names & allowed else ""))
    return blocking, noted


def main(argv=None):
    parser = argparse.ArgumentParser()
    for name in ("gradle", "nuget", "npm"):
        parser.add_argument("--" + name, type=pathlib.Path)
    options = parser.parse_args(argv)
    packages = set()
    for path, read in ((options.gradle, gradle_packages), (options.nuget, nuget_packages)):
        if path:
            found = read(path.read_text())
            if not found:
                print(f"{path}: no packages found, so nothing would be checked", file=sys.stderr)
                return 1
            packages |= found
    if options.npm:
        packages |= npm_packages(options.npm.read_text())
    allowed, problems = exceptions(EXCEPTIONS.read_text() if EXCEPTIONS.exists() else "", datetime.date.today())
    for problem in problems:
        print(f"{EXCEPTIONS.name}: {problem}", file=sys.stderr)
    blocking, noted = check(packages, allowed) if packages else ([], [])
    for line in noted:
        print("note: " + line)
    for line in blocking:
        print("BLOCKING: " + line, file=sys.stderr)
    print(f"Checked {len(packages)} packages that ship: {len(blocking)} blocking, {len(noted)} noted.")
    return 1 if blocking or problems else 0


if __name__ == "__main__":
    sys.exit(main())
