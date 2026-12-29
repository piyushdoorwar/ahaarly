#!/usr/bin/env python3
import tempfile
import unittest
import zipfile
from pathlib import Path

import play_download_size as size


class PlayDownloadSizeTest(unittest.TestCase):
    def test_qr_16_counts_only_what_an_ordinary_phone_gets(self):
        with tempfile.TemporaryDirectory() as folder:
            bundle = Path(folder, "app.aab")
            with zipfile.ZipFile(bundle, "w") as archive:
                for name in ("base/dex/classes.dex", "base/lib/arm64-v8a/a.so", "base/res/drawable-xxhdpi-v4/a.png",
                             "base/res/drawable/ic.xml", "base/res/mipmap-anydpi-v26/ic.xml"):
                    archive.writestr(name, b"x" * 100)
                for name in ("base/lib/x86_64/a.so", "base/lib/armeabi-v7a/a.so", "base/res/drawable-hdpi-v4/a.png",
                             "base/res/drawable-xxxhdpi/a.png", "BUNDLE-METADATA/map.txt", "META-INF/KEY.RSA"):
                    archive.writestr(name, b"x" * 100)
            self.assertEqual(size.download_bytes(bundle), 500)

    def test_qr_16_a_rise_over_2_mb_needs_a_reason(self):
        self.assertEqual(size.report(12_000_000), ("Play download for an ordinary phone: about 12.0 MB. No earlier release to compare with.", False))
        self.assertFalse(size.report(12_000_000, 10_000_000)[1])
        self.assertTrue(size.report(12_000_001, 10_000_000)[1])
        self.assertIn("1.0 MB less", size.report(9_000_000, 10_000_000)[0])


if __name__ == "__main__":
    unittest.main()
