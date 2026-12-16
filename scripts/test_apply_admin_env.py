#!/usr/bin/env python3
"""PB-07: the deploy script keeps admin settings exactly, including a base64 value's trailing '='."""
import re
import subprocess
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
KEY = "k3Jk8Zs0qk0b9m1QxX5l0o6bV3n2cA7dE9fG1hI2jK4="  # 32 bytes in base64: 44 characters, ends in '='
EXPECTED = ["AHAARLY_HOSTED_AI_KEY_ENCRYPTION_KEY", "AHAARLY_HOSTED_AI_VOUCHER_PEPPER", "AHAARLY_ADMIN_AI_KEY_ENCRYPTION_KEY"]


def settings_loop() -> str:
    text = (ROOT / "backend/deploy/apply.sh").read_text()
    match = re.search(r"    if \[\[ -f \$directory/admin\.env \]\]; then\n.*?\n    fi\n", text, re.S)
    assert match, "the admin.env loop moved; update this test"
    return match.group(0)


class ApplyAdminEnvTests(unittest.TestCase):
    def test_pb_07_base64_values_keep_their_trailing_equals(self):
        with tempfile.TemporaryDirectory() as directory:
            lines = [f"{name}={KEY}" for name in EXPECTED]
            lines += ["AHAARLY_ADMIN_ALLOWED_EMAILS=a@example.com", "NOT_ALLOWED=secret", "no equals sign"]
            (Path(directory) / "admin.env").write_text("\n".join(lines))  # no final newline on purpose
            script = f"directory='{directory}'\n{settings_loop()}\n" + "".join(
                f'echo "{name}=${{{name}:-unset}}"\n' for name in EXPECTED + ["AHAARLY_ADMIN_ALLOWED_EMAILS", "NOT_ALLOWED"]
            )
            out = subprocess.run(["bash", "-c", script], capture_output=True, text=True, check=True).stdout.splitlines()
        values = dict(line.split("=", 1) for line in out)
        for name in EXPECTED:
            self.assertEqual(KEY, values[name], name)
        self.assertEqual("a@example.com", values["AHAARLY_ADMIN_ALLOWED_EMAILS"])
        self.assertEqual("unset", values["NOT_ALLOWED"])


if __name__ == "__main__":
    unittest.main()
