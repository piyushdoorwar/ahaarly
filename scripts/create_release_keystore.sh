#!/usr/bin/env bash
# RL-07: create the release signing keystore and store it as GitHub Actions secrets.
#
# keytool prompts for the passwords; nothing is passed on the command line, written into
# the repo, or kept in shell history. The keystore is written OUTSIDE the repo. Back it up
# offline: losing it means the app can no longer be upgraded in place (and it is the
# future Google Play upload key, RL-14).
#
# Usage: scripts/create_release_keystore.sh [keystore-path]
# Needs: keytool (JDK), gh (logged in, with access to this repo).
set -euo pipefail

KEYSTORE="${1:-$HOME/.android-keys/ahaarly-release.jks}"
ALIAS="ahaarly"

case "$(realpath -m "$KEYSTORE")" in
  "$(git rev-parse --show-toplevel)"/*) echo "Refusing to write the keystore inside the repo." >&2; exit 1 ;;
esac
if [ -e "$KEYSTORE" ]; then
  echo "$KEYSTORE already exists; reusing it (delete it first to make a new one)."
else
  mkdir -p "$(dirname "$KEYSTORE")"
  chmod 700 "$(dirname "$KEYSTORE")"
  echo "Creating $KEYSTORE (alias '$ALIAS'). Use one strong password for both prompts."
  keytool -genkeypair -v -keystore "$KEYSTORE" -storetype PKCS12 -alias "$ALIAS" \
    -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Ahaarly"
  chmod 600 "$KEYSTORE"
fi

read -r -s -p "Keystore password (again, for the GitHub secret): " PASS; echo
PASS_ENV="$PASS" keytool -list -keystore "$KEYSTORE" -storepass:env PASS_ENV >/dev/null 2>&1 \
  || { echo "Password does not open the keystore." >&2; exit 1; }

base64 -w0 "$KEYSTORE" | gh secret set AHAARLY_KEYSTORE_BASE64
printf '%s' "$PASS" | gh secret set AHAARLY_KEYSTORE_PASSWORD
printf '%s' "$PASS" | gh secret set AHAARLY_KEY_PASSWORD
printf '%s' "$ALIAS" | gh secret set AHAARLY_KEY_ALIAS
unset PASS

echo "Secrets set. Now back up $KEYSTORE and its password somewhere safe and offline."
