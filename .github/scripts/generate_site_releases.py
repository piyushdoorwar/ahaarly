#!/usr/bin/env python3
"""SU-05: publish first-party release manifests and mirror the current signed APK.

The newest non-draft vMAJOR.MINOR.PATCH release with a signed APK (pre-releases included)
becomes latest.json. The APK hash comes from the SHA256SUMS asset. The in-app updater
downloads the GitHub release asset (SU-05a); the website serves the mirrored copy.
"""
import argparse
import hashlib
import json
import os
import re
import urllib.request
from pathlib import Path

REPO = os.environ.get("GITHUB_REPOSITORY", "piyushdoorwar/ahaarly")
TOKEN = os.environ.get("GITHUB_TOKEN", "")
TAG = re.compile(r"^v(\d+)\.(\d+)\.(\d+)$")
PUBLIC_SITE = "https://ahaarly.piyushdoorwar.com"
REPO_PATH = rf"https?://(?:(?:www\.)?github\.com/|api\.github\.com/repos/){re.escape(REPO)}"
REPO_URL = rf"{REPO_PATH}(?:\.git)?(?:[/?#][^\s<>)\]]*)?(?=$|[\s<>)\]])"
REPO_LINK = re.compile(rf"\[([^\]\n]+)\]\(<?{REPO_URL}>?\)", re.I)
REPO_ADDRESS = re.compile(rf"<?{REPO_URL}>?", re.I)
PULL_CREDIT = re.compile(rf"(?: by @[\w-]+)? in <?{REPO_PATH}/pull/\d+>?\s*$", re.I)
GENERATED_CHANGELOG = re.compile(r"^(?:\*\*)?Full Changelog(?:\*\*)?:", re.I)


class StripAuthOnRedirect(urllib.request.HTTPRedirectHandler):
    """Asset downloads redirect to a storage host that rejects the GitHub token."""

    def redirect_request(self, req, fp, code, msg, headers, newurl):
        new = super().redirect_request(req, fp, code, msg, headers, newurl)
        if new is not None:
            new.remove_header("Authorization")
        return new


OPENER = urllib.request.build_opener(StripAuthOnRedirect)


def get(url, accept="application/vnd.github+json"):
    headers = {"Accept": accept, "User-Agent": "Ahaarly-Site-Manifest", "X-GitHub-Api-Version": "2022-11-28"}
    if TOKEN:
        headers["Authorization"] = f"Bearer {TOKEN}"
    with OPENER.open(urllib.request.Request(url, headers=headers), timeout=60) as res:
        return res.read()


def releases():
    out, page = [], 1
    while True:
        batch = json.loads(get(f"https://api.github.com/repos/{REPO}/releases?per_page=100&page={page}"))
        out += batch
        if len(batch) < 100:
            return out
        page += 1


def public_notes(body):
    notes = []
    contributors = False
    for line in (body or "").splitlines():
        if line.startswith("## "):
            contributors = line.strip() == "## New Contributors"
        if contributors or GENERATED_CHANGELOG.match(line.strip()):
            continue
        line = PULL_CREDIT.sub("", line)
        line = REPO_LINK.sub(r"\1", line)
        notes.append(REPO_ADDRESS.sub("", line).rstrip())
    return "\n".join(notes).strip()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--publish-dir", type=Path, required=True, help="Output for the signed APK and manifests")
    parser.add_argument("--tag", help="Require this published tag to be the latest signed release")
    parser.add_argument("--min-supported", help="Minimum Android release version supported by the API")
    args = parser.parse_args()
    minimum = args.min_supported
    if minimum and not re.fullmatch(r"[0-9]{1,6}\.[0-9]{1,6}\.[0-9]{1,6}", minimum):
        parser.error("--min-supported must be MAJOR.MINOR.PATCH")
    output = args.publish_dir
    output.mkdir(parents=True, exist_ok=True)
    tagged = []
    for r in releases():
        m = TAG.match(r.get("tag_name") or "")
        if m and not r.get("draft"):
            tagged.append((tuple(int(x) for x in m.groups()), r))
    tagged.sort(key=lambda t: t[0], reverse=True)

    listing = [{
        "version": r["tag_name"][1:],
        "tag": r["tag_name"],
        "published_at": r.get("published_at"),
        "prerelease": r.get("prerelease", False),
        "notes": public_notes(r.get("body"))[:4000],
    } for _, r in tagged]
    (output / "releases.json").write_text(json.dumps(listing, indent=2) + "\n")

    latest = {}
    for release_version, r in tagged:
        version = r["tag_name"][1:]
        assets = {a["name"]: a for a in r.get("assets", [])}
        apk = assets.get(f"ahaarly-{version}.apk")
        sums = assets.get("SHA256SUMS")
        if not apk or not sums:
            continue  # e.g. releases from before the rename
        text = get(sums["url"], accept="application/octet-stream").decode()
        sha = next((match[1] for line in text.splitlines()
                    if (match := re.fullmatch(r"([a-f0-9]{64}) [ *]" + re.escape(apk["name"]), line))), None)
        if not sha:
            continue
        if minimum and tuple(map(int, minimum.split("."))) > release_version:
            raise ValueError("The minimum supported version exceeds the published APK version")
        content = get(apk["url"], accept="application/octet-stream")
        if hashlib.sha256(content).hexdigest() != sha or len(content) != apk["size"]:
            raise ValueError(f"Signed release asset failed verification: {apk['name']}")
        apk_url = f"https://github.com/{REPO}/releases/download/{r['tag_name']}/{apk['name']}"
        if apk.get("browser_download_url") != apk_url:
            raise ValueError(f"Unexpected download URL for {apk['name']}: {apk.get('browser_download_url')}")
        downloads = output / "downloads"
        downloads.mkdir(exist_ok=True)
        (downloads / apk["name"]).write_bytes(content)
        latest = {
            "schema": 1,
            "version": version,
            "tag": r["tag_name"],
            "published_at": r.get("published_at"),
            "apk_url": apk_url,
            "apk_sha256": sha,
            "apk_size": apk["size"],
            "notes_url": f"{PUBLIC_SITE}/releases/",
            "notes": public_notes(r.get("body"))[:2000],
        }
        if minimum:
            latest["min_supported"] = minimum
        break
    if args.tag and latest.get("tag") != args.tag:
        raise ValueError(f"Expected {args.tag} as the latest signed release, found {latest.get('tag')}")
    if not latest:
        raise ValueError("There is no signed APK release to publish")
    (output / "latest.json").write_text(json.dumps(latest, indent=2) + "\n")
    print(f"releases: {len(listing)}, latest: {latest.get('version', 'none')}")


if __name__ == "__main__":
    main()
