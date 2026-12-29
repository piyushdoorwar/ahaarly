#!/usr/bin/env python3
"""QR-16: what an ordinary phone downloads from Google Play, estimated from the app bundle.

Counts the compressed parts an arm64 phone with an xxhdpi screen gets, so releases compare with each
other; Play's own figure is a little different. Usage: play_download_size.py new.aab [previous.aab]
"""
import re
import sys
import zipfile
from pathlib import Path

LIMIT = 2 * 1000 * 1000
OTHER_ABI = re.compile(r"^[^/]+/lib/(?!arm64-v8a/)")
# A density folder that an xxhdpi phone does not get; anydpi, nodpi and xxhdpi stay.
OTHER_DENSITY = re.compile(r"^[^/]+/res/[^/]*-(ldpi|mdpi|hdpi|xhdpi|tvdpi|xxxhdpi)(-[^/]*)?/")


def download_bytes(bundle):
    with zipfile.ZipFile(bundle) as archive:
        return sum(entry.compress_size for entry in archive.infolist()
                   if not entry.filename.startswith(("BUNDLE-METADATA/", "META-INF/"))
                   and not OTHER_ABI.match(entry.filename) and not OTHER_DENSITY.match(entry.filename))


def report(new, previous=None):
    """The line for the release record, and whether the rise needs a reason in the release notes."""
    line = f"Play download for an ordinary phone: about {new / 1e6:.1f} MB"
    if previous is None:
        return line + ". No earlier release to compare with.", False
    change = new - previous
    return line + f", {abs(change) / 1e6:.1f} MB {'more' if change >= 0 else 'less'} than the release before.", change > LIMIT


def main(arguments):
    sizes = [download_bytes(Path(name)) for name in arguments]
    line, needs_reason = report(*sizes[:2])
    print(line)
    if needs_reason:
        print("::warning::QR-16: the download grew by more than 2 MB. Give the reason in the release notes.")


if __name__ == "__main__":
    if not 1 <= len(sys.argv) - 1 <= 2:
        sys.exit(__doc__)
    main(sys.argv[1:])
