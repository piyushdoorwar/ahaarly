#!/usr/bin/env python3
"""RL-09: fail closed on private material before it reaches the public repo.

Reports paths and reasons only; never prints the matched secret.
  --staged   files staged for commit (pre-commit hook)
  --tracked  files in the index
  --history  every blob in every reachable commit (pre-push hook, CI)
"""
import argparse
import hashlib
import re
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]

# RL-10: binaries allowed in the repo, pinned by SHA-256. Add fonts here when bundled.
APPROVED_BINARY = {
    # Gradle 9.9.3 wrapper, verified in CI by gradle/actions/wrapper-validation.
    'gradle/wrapper/gradle-wrapper.jar': '621008afc4f5d59357fcf06ffa644dd5aade5e091bdc363742710445f73cdaf8',
    # Original DM Sans variable TTF from google/fonts, OFL in app/src/main/assets.
    'app/src/main/res/font/dm_sans.ttf': '8cd08d97e89c24d0aa92edd2f0f4c8ee6195eee9b7c9f154865a58b02f0c1c0d',
    'ui-preview/assets/dm-sans.ttf': '8cd08d97e89c24d0aa92edd2f0f4c8ee6195eee9b7c9f154865a58b02f0c1c0d',
    # WS-03: identical approved DM Sans blob served by the website under its OFL licence.
    'site/assets/fonts/dm-sans.ttf': '8cd08d97e89c24d0aa92edd2f0f4c8ee6195eee9b7c9f154865a58b02f0c1c0d',
    # Generated meal photo for the preview's attachment flow. Contains no personal data.
    'ui-preview/assets/demo-meal.webp': '59f9ecc0357acadd00e427b38cff09ccede0c1e885a272aefd3064b8ab1d9e32',
    # WS-20: the same fictional lunch in the homepage illustration.
    'site/assets/demo-meal.webp': '59f9ecc0357acadd00e427b38cff09ccede0c1e885a272aefd3064b8ab1d9e32',
    # The same preview assets under the folder's earlier name, present in history only.
    'figma-preview/assets/dm-sans.ttf': '8cd08d97e89c24d0aa92edd2f0f4c8ee6195eee9b7c9f154865a58b02f0c1c0d',
    'figma-preview/assets/demo-meal.webp': '59f9ecc0357acadd00e427b38cff09ccede0c1e885a272aefd3064b8ab1d9e32',
    # DX-41: "Liquid Fill Glass" by Ezcah, CC0 1.0 (freesound.org/s/206016), trimmed and made louder.
    'app/src/main/res/raw/water_chime.mp3': '4d824ca6d52d7fd6cf0b4ff2e6b39c4e66a2f169783b9c37f8881949935c4b13',
    # Site social card, rendered from site/assets/social-card.svg (invented content only).
    'site/assets/social-card.png': '38af6fcafa8844540daf57ee1023b9c7dece955f2a8eface1e1e804357e3f737',
}

# The previous public social card remains valid in historical commits only.
HISTORICAL_BINARY = {
    'site/assets/social-card.png': '0a9775ba13ecdd0af3f8b43f37b6d4da44542ea77415fef29a31c0a1badd3d00',
}

PRIVATE_PATH = re.compile(
    r'(^|/)(build|captures|\.gradle|\.kotlin|\.idea)(/|$)'
    r'|(^|/)(local|keystore)\.properties$'
    r'|(^|/)\.env'
    r'|\.(jks|keystore|p12|pem|apk|aab|log)$'
    r'|(^|/)ahaarly-backup-[^/]*\.json$'
)
MEDIA = ('.png', '.jpg', '.jpeg', '.webp', '.gif', '.heic', '.mp4', '.mp3', '.pdf')
SECRET = re.compile(
    r'-----BEGIN (?:RSA |EC |OPENSSH |ENCRYPTED )?PRIVATE KEY-----'
    r'|\bsk-ant-[A-Za-z0-9_-]{20,}'
    r'|\b(?:gh[pousr]_[A-Za-z0-9]{30,}|github_pat_[A-Za-z0-9_]{50,})\b'
    r'|\bAKIA[A-Z0-9]{16}\b'
    r'|\bAIza[0-9A-Za-z_-]{35}\b'
)
# A secret-looking key assigned a literal value. Lines that read from env/secrets are fine.
ASSIGNMENT = re.compile(
    r'(?im)^\s*["\']?(?:anthropic[._-]?api[._-]?key|api[._-]?key|store[._-]?password|key[._-]?password'
    r'|keystore[._-]?password|password|secret|token)["\']?\s*[=:]\s*["\']?([^\s"\'#]{6,})'
)
SAFE_VALUE = re.compile(r'^(\$\{\{|\$[A-Z_]|System\.getenv|os\.environ|os\.getenv|signingEnv|env\.|secrets\.|<)')


def git(*args):
    return subprocess.check_output(['git', *args], cwd=ROOT)


def problems(path, data, history=False):
    reasons = []
    if PRIVATE_PATH.search(path):
        reasons.append('private or generated path')
    if path in APPROVED_BINARY:
        digest = hashlib.sha256(data).hexdigest()
        if digest != APPROVED_BINARY[path] and not (history and digest == HISTORICAL_BINARY.get(path)):
            reasons.append('approved binary changed: verify provenance, then update its checksum')
        return reasons
    if path.lower().endswith(MEDIA):
        reasons.append('media file (screenshots and photos may hold personal data)')
    try:
        text = data.decode('utf-8')
    except UnicodeDecodeError:
        return reasons + ['unapproved binary']
    if SECRET.search(text):
        reasons.append('possible key or token')
    if path != 'scripts/public_guard.py':
        for m in ASSIGNMENT.finditer(text):
            if not SAFE_VALUE.match(m.group(1)):
                reasons.append('populated secret-like setting')
                break
    return reasons


def main():
    parser = argparse.ArgumentParser()
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument('--staged', action='store_true')
    mode.add_argument('--tracked', action='store_true')
    mode.add_argument('--history', action='store_true')
    args = parser.parse_args()
    failures = []
    if args.history:
        seen = set()
        for rev in git('rev-list', '--all').decode().split():
            for entry in filter(None, git('ls-tree', '-rz', '--full-tree', rev).split(b'\0')):
                meta, path_b = entry.split(b'\t', 1)
                mode_, _kind, oid = meta.split()
                path = path_b.decode()
                if (path, oid) in seen:
                    continue
                seen.add((path, oid))
                reasons = (['symlink or submodule'] if mode_ in (b'120000', b'160000')
                           else problems(path, git('cat-file', 'blob', oid.decode()), history=True))
                if reasons:
                    failures.append((f'{rev[:8]}:{path}', reasons))
    else:
        listing = (git('diff', '--cached', '--name-only', '--diff-filter=ACMR', '-z') if args.staged
                   else git('ls-files', '-z'))
        for path_b in filter(None, listing.split(b'\0')):
            path = path_b.decode()
            mode_ = git('ls-files', '-s', '--', path).split()[0]
            reasons = (['symlink or submodule'] if mode_ in (b'120000', b'160000')
                       else problems(path, git('show', ':' + path)))
            if reasons:
                failures.append((path, reasons))
    if failures:
        print('STOP: possible private material. Do not commit or push; review locally first.')
        for path, reasons in failures:
            print(f'  {path}: {", ".join(reasons)}')
        return 1
    print('Public guard passed. Still review the diff: patterns cannot catch every secret.')
    return 0


if __name__ == '__main__':
    raise SystemExit(main())
