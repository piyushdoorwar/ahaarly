#!/usr/bin/env python3
"""PB-09 / SU-05 contract tests for .github/scripts/generate_site_releases.py."""
import hashlib
import importlib.util
import json
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

ROOT = Path(__file__).resolve().parents[2]
SPEC = importlib.util.spec_from_file_location(
    "generate_site_releases", ROOT / ".github" / "scripts" / "generate_site_releases.py"
)
MOD = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(MOD)


class ReleaseGeneratorTests(unittest.TestCase):
    def test_pb_09_publish_dir_verifies_apk_checksum_and_rewrites_first_party_urls(self):
        apk_bytes = b"signed-apk-binary-fixture"
        apk_sha = hashlib.sha256(apk_bytes).hexdigest()
        root = "https://github.com/piyushdoorwar/ahaarly"
        release_list = [
            {
                "tag_name": "v0.2.4",
                "draft": False,
                "prerelease": True,
                "published_at": "2026-12-07T12:00:00Z",
                "html_url": "https://github.com/piyushdoorwar/ahaarly/releases/tag/v0.2.4",
                "body": (
                    "## What's Changed\n"
                    f"* Transition **first-party** updater by @maintainer in {root}/pull/1\n"
                    f"* [Fix photo capture]({root}/pull/2)\n"
                    "## New Contributors\n"
                    f"* @maintainer made their first contribution in {root}/pull/1\n"
                    f"**Full Changelog**: {root}/compare/v0.2.3...v0.2.4"
                ),
                "assets": [
                    {
                        "name": "ahaarly-0.2.4.apk",
                        "url": "https://api.github.com/repos/x/assets/1",
                        "browser_download_url": "https://github.com/piyushdoorwar/ahaarly/releases/download/v0.2.4/ahaarly-0.2.4.apk",
                        "size": len(apk_bytes),
                    },
                    {
                        "name": "SHA256SUMS",
                        "url": "https://api.github.com/repos/x/assets/2",
                    },
                ],
            }
        ]

        def fake_get(url, accept="application/vnd.github+json"):
            if url.endswith("/assets/2"):
                return f"{apk_sha}  ahaarly-0.2.4.apk\n".encode()
            if url.endswith("/assets/1"):
                return apk_bytes
            raise AssertionError(f"Unexpected URL {url}")

        with tempfile.TemporaryDirectory() as tmp:
            pub = Path(tmp) / "publication"
            with (
                mock.patch.object(MOD, "releases", return_value=release_list),
                mock.patch.object(MOD, "get", side_effect=fake_get),
                mock.patch.object(sys, "argv", [
                    "generate_site_releases.py", "--publish-dir", str(pub), "--tag", "v0.2.4",
                    "--min-supported", "0.2.3",
                ]),
            ):
                MOD.main()

            latest = json.loads((pub / "latest.json").read_text())
            releases = json.loads((pub / "releases.json").read_text())
            self.assertEqual(latest["version"], "0.2.4")
            self.assertEqual(latest["min_supported"], "0.2.3")
            # SU-05a: the updater downloads the GitHub asset; the site keeps its mirrored copy.
            self.assertEqual(latest["apk_url"], f"{root}/releases/download/v0.2.4/ahaarly-0.2.4.apk")
            self.assertEqual(latest["notes_url"], "https://ahaarly.piyushdoorwar.com/releases/")
            self.assertEqual(latest["apk_sha256"], apk_sha)
            self.assertEqual((pub / "downloads" / "ahaarly-0.2.4.apk").read_bytes(), apk_bytes)
            self.assertNotIn("html_url", releases[0])
            clean_notes = "## What's Changed\n* Transition **first-party** updater\n* Fix photo capture"
            self.assertEqual(releases[0]["notes"], clean_notes)
            self.assertEqual(latest["notes"], clean_notes)
            self.assertNotIn(root, (pub / "releases.json").read_text())
            self.assertNotIn(root, json.dumps({k: v for k, v in latest.items() if k != "apk_url"}))

            with (
                mock.patch.object(MOD, "releases", return_value=release_list),
                mock.patch.object(MOD, "get", side_effect=fake_get),
                mock.patch.object(sys, "argv", [
                    "generator", "--publish-dir", str(pub / "incompatible"), "--min-supported", "0.2.10",
                ]),
            ):
                with self.assertRaisesRegex(ValueError, "minimum supported version exceeds"):
                    MOD.main()
            self.assertFalse((pub / "incompatible" / "latest.json").exists())

    def test_su_05a_rejects_an_unexpected_apk_download_url(self):
        apk_bytes = b"signed-apk-binary-fixture"
        apk_sha = hashlib.sha256(apk_bytes).hexdigest()
        release_list = [{
            "tag_name": "v0.2.4",
            "draft": False,
            "prerelease": False,
            "published_at": "2026-12-07T12:00:00Z",
            "body": "Notes",
            "assets": [
                {
                    "name": "ahaarly-0.2.4.apk",
                    "url": "https://api.github.com/repos/x/assets/1",
                    "browser_download_url": "https://github.com/someone-else/ahaarly/releases/download/v0.2.4/ahaarly-0.2.4.apk",
                    "size": len(apk_bytes),
                },
                {"name": "SHA256SUMS", "url": "https://api.github.com/repos/x/assets/2"},
            ],
        }]

        def fake_get(url, accept="application/vnd.github+json"):
            return f"{apk_sha}  ahaarly-0.2.4.apk\n".encode() if url.endswith("/assets/2") else apk_bytes

        with (
            tempfile.TemporaryDirectory() as tmp,
            mock.patch.object(MOD, "releases", return_value=release_list),
            mock.patch.object(MOD, "get", side_effect=fake_get),
            mock.patch.object(sys, "argv", ["generator", "--publish-dir", tmp]),
        ):
            with self.assertRaisesRegex(ValueError, "Unexpected download URL"):
                MOD.main()
            self.assertFalse((Path(tmp) / "latest.json").exists())

    def test_release_tag_without_signed_apk_is_rejected(self):
        with (
            tempfile.TemporaryDirectory() as tmp,
            mock.patch.object(MOD, "releases", return_value=[{"tag_name": "v0.2.4", "html_url": ""}]),
            mock.patch.object(sys, "argv", ["generator", "--publish-dir", tmp, "--tag", "v0.2.4"]),
        ):
            with self.assertRaisesRegex(ValueError, "Expected v0.2.4 as the latest signed release"):
                MOD.main()
            self.assertFalse((Path(tmp) / "latest.json").exists())

    def test_pb_09_publish_dir_rejects_corrupted_apk_bytes(self):
        apk_bytes = b"good-bytes"
        apk_sha = hashlib.sha256(apk_bytes).hexdigest()
        release_list = [
            {
                "tag_name": "v0.2.4",
                "draft": False,
                "prerelease": False,
                "published_at": "2026-12-07T12:00:00Z",
                "html_url": "https://github.com/piyushdoorwar/ahaarly/releases/tag/v0.2.4",
                "body": "Notes",
                "assets": [
                    {
                        "name": "ahaarly-0.2.4.apk",
                        "url": "https://api.github.com/repos/x/assets/1",
                        "browser_download_url": "https://github.com/x/ahaarly-0.2.4.apk",
                        "size": len(apk_bytes),
                    },
                    {"name": "SHA256SUMS", "url": "https://api.github.com/repos/x/assets/2"},
                ],
            }
        ]

        def fake_get(url, accept="application/vnd.github+json"):
            if url.endswith("/assets/2"):
                return f"{apk_sha}  ahaarly-0.2.4.apk\n".encode()
            return b"tampered!!"

        with tempfile.TemporaryDirectory() as tmp:
            with (
                mock.patch.object(MOD, "releases", return_value=release_list),
                mock.patch.object(MOD, "get", side_effect=fake_get),
                mock.patch.object(sys, "argv", ["generate_site_releases.py", "--publish-dir", tmp]),
            ):
                with self.assertRaisesRegex(ValueError, "failed verification"):
                    MOD.main()


if __name__ == "__main__":
    unittest.main()
