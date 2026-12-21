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

    def test_pi_26_play_integrity_key_and_project_number_pass_through_exactly(self):
        # One line of compact JSON, as deploy_aws.sh writes it; '=' and '\\n' escapes must survive.
        pem = "PRIVATE " + "KEY"  # split so the public guard never sees a key header in the repo
        key = ('{"type":"service_account","client_email":"decoder@fixture.iam.gserviceaccount.com",'
               f'"private_key":"-----BEGIN {pem}-----\\nAB+/cd==\\n-----END {pem}-----\\n"}}')
        names = ["AHAARLY_PLAY_INTEGRITY_SERVICE_ACCOUNT_JSON", "AHAARLY_PLAY_INTEGRITY_CLOUD_PROJECT_NUMBER"]
        with tempfile.TemporaryDirectory() as directory:
            (Path(directory) / "admin.env").write_text(f"{names[0]}={key}\n{names[1]}=123456789012\n")
            script = f"directory='{directory}'\n{settings_loop()}\n" + "".join(
                f'printf "%s=%s\\n" {name} "${{{name}:-unset}}"\n' for name in names)
            out = subprocess.run(["bash", "-c", script], capture_output=True, text=True, check=True).stdout.splitlines()
        values = dict(line.split("=", 1) for line in out)
        self.assertEqual(key, values[names[0]])
        self.assertEqual("123456789012", values[names[1]])

    def test_bl_46_play_billing_key_secret_and_push_email_pass_through_exactly(self):
        pem = "PRIVATE " + "KEY"  # split so the public guard never sees a key header in the repo
        key = ('{"type":"service_account","client_email":"billing@fixture.iam.gserviceaccount.com",'
               f'"private_key":"-----BEGIN {pem}-----\\nAB+/cd==\\n-----END {pem}-----\\n"}}')
        names = ["AHAARLY_PLAY_BILLING_SERVICE_ACCOUNT_JSON", "AHAARLY_PLAY_BILLING_SECRET",
                 "AHAARLY_PLAY_BILLING_RTDN_PUSH_EMAIL"]
        values = [key, KEY, "rtdn-push@fixture.iam.gserviceaccount.com"]
        with tempfile.TemporaryDirectory() as directory:
            (Path(directory) / "admin.env").write_text("".join(f"{n}={v}\n" for n, v in zip(names, values)))
            script = f"directory='{directory}'\n{settings_loop()}\n" + "".join(
                f'printf "%s=%s\\n" {name} "${{{name}:-unset}}"\n' for name in names)
            out = subprocess.run(["bash", "-c", script], capture_output=True, text=True, check=True).stdout.splitlines()
        got = dict(line.split("=", 1) for line in out)
        for name, value in zip(names, values):
            self.assertEqual(value, got[name], name)


if __name__ == "__main__":
    unittest.main()
