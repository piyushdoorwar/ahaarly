#!/usr/bin/env bash
set -euo pipefail

image=${1:-ahaarly:local}
require_playwright=${2:-}
source_dir=$(cd "$(dirname "$0")" && pwd)
deployment="$source_dir/../deploy"
temporary=$(mktemp -d)
project="ahaarly-smoke-$(basename "$temporary" | tr '[:upper:]' '[:lower:]' | tr -d '.')"
export AHAARLY_IMAGE="$image"
export AHAARLY_SITE_DIRECTORY=/app/releases/current/site
export AHAARLY_MANIFEST_DIRECTORY=/app/releases/current
export CATALOG_APP_PASSWORD CATALOG_MIGRATOR_PASSWORD
CATALOG_APP_PASSWORD=$(openssl rand -hex 16)
CATALOG_MIGRATOR_PASSWORD=$(openssl rand -hex 16)
export AHAARLY_PORT
AHAARLY_PORT=$(python3 -c 'import socket; s=socket.socket(); s.bind(("127.0.0.1",0)); print(s.getsockname()[1])')

mkdir -p "$temporary/public/downloads" "$temporary/public/versions/initial"
cp -a "$source_dir/../../site" "$temporary/public/versions/initial/site"
rm "$temporary/public/versions/initial/site/"{latest,releases}.json
ln -s versions/initial "$temporary/public/current"
chmod 755 "$temporary"
cp "$deployment/compose.yaml" "$deployment/database.sh" "$temporary/"
printf 'synthetic apk fixture\n' > "$temporary/public/downloads/ahaarly-1.2.3.apk"

# Generate an ephemeral RS256 JWKS and signed Google ID token in temporary storage (never committed).
test_tokens=$(python3 - "$temporary" <<'PY'
import base64, hashlib, json, subprocess, sys, time
from pathlib import Path

tmp = Path(sys.argv[1])
apk = (tmp / "public" / "downloads" / "ahaarly-1.2.3.apk").read_bytes()
(tmp / "public" / "current" / "latest.json").write_text(json.dumps({
    "schema": 1,
    "version": "1.2.3",
    "tag": "v1.2.3",
    "published_at": "2026-12-07T10:00:00Z",
    "apk_url": "https://ahaarly.piyushdoorwar.com/downloads/ahaarly-1.2.3.apk",
    "apk_sha256": hashlib.sha256(apk).hexdigest(),
    "apk_size": len(apk),
    "notes_url": "https://ahaarly.piyushdoorwar.com/releases/",
    "notes": "### Added\n- **Packaged food catalog** on PostgreSQL",
}, indent=2) + "\n")
(tmp / "public" / "current" / "releases.json").write_text(json.dumps([{
    "version": "1.2.3",
    "tag": "v1.2.3",
    "published_at": "2026-12-07T10:00:00Z",
    "prerelease": False,
    "notes": "### Added\n- **Packaged food catalog** on PostgreSQL",
}], indent=2) + "\n")

key_path = tmp / "ephemeral_rsa.key"
subprocess.run(
    ["openssl", "genpkey", "-algorithm", "RSA", "-pkeyopt", "rsa_keygen_bits:2048", "-out", str(key_path)],
    check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
)
mod_hex = subprocess.check_output(
    ["openssl", "rsa", "-in", str(key_path), "-modulus", "-noout"],
    stderr=subprocess.DEVNULL,
).decode().strip().split("=", 1)[1]
mod_bytes = bytes.fromhex(mod_hex)
exp_bytes = (65537).to_bytes(3, "big")

def b64u(data: bytes) -> str:
    return base64.urlsafe_b64encode(data).rstrip(b"=").decode()

(tmp / "jwks.json").write_text(json.dumps({"keys": [{
    "kty": "RSA",
    "use": "sig",
    "alg": "RS256",
    "kid": "smoke-kid-1",
    "n": b64u(mod_bytes),
    "e": b64u(exp_bytes),
}]}))
(tmp / "jwks.json").chmod(0o644)

now = int(time.time())
header = b64u(json.dumps({"alg": "RS256", "typ": "JWT", "kid": "smoke-kid-1"}).encode())
claims = b64u(json.dumps({
    "iss": "https://accounts.google.com",
    "aud": "362336860135-t916ki1gq06j0uqjff09rs9fj1gvlcp0.apps.googleusercontent.com",
    "sub": "smoke-google-sub-1",
    "email": "smoke.user@example.com",
    "email_verified": True,
    "name": "Smoke User",
    "iat": now - 10,
    "nbf": now - 10,
    "exp": now + 3600,
}).encode())
def sign(claims):
    signing_input = f"{header}.{claims}".encode()
    sig = subprocess.check_output(
        ["openssl", "dgst", "-sha256", "-sign", str(key_path)],
        input=signing_input,
    )
    print(f"{header}.{claims}.{b64u(sig)}")

sign(claims)
deletion_claims = json.loads(base64.urlsafe_b64decode(claims + "=" * (-len(claims) % 4)))
deletion_claims.update(sub="smoke-google-deletion-sub", email="deletion.smoke@example.com")
sign(b64u(json.dumps(deletion_claims, separators=(",", ":")).encode()))
key_path.unlink()
PY
)
mapfile -t test_tokens_array <<< "$test_tokens"
export AHAARLY_TEST_ID_TOKEN="${test_tokens_array[0]}"
export AHAARLY_TEST_DELETION_ID_TOKEN="${test_tokens_array[1]}"

cat > "$temporary/fixture.yaml" <<YAML
services:
  app:
    environment:
      GoogleAuth__CertsUrl: http://provider:8080/oauth2/v3/certs
  provider:
    image: python:3.13-alpine
    command: ["python", "/mock.py"]
    volumes:
      - "$source_dir/provider.py:/mock.py:ro"
      - "$temporary/jwks.json:/jwks.json:ro"
    networks: [outbound]
YAML

compose() {
    docker compose -p "$project" -f "$temporary/compose.yaml" -f "$temporary/fixture.yaml" "$@"
}
cleanup() {
    local result=$?
    if (( result != 0 )); then compose logs app postgres provider >&2; fi
    compose down -v >/dev/null
    rm -rf -- "$temporary"
}
trap cleanup EXIT

compose up -d --wait postgres provider
compose run --rm migrate UserAccountsAndSessions
compose exec -T postgres psql -U catalog_migrator -d ahaarly -v ON_ERROR_STOP=1 <<'SQL'
INSERT INTO products ("Barcode", "Document", "CheckedAt", "NextCheckAt")
VALUES ('00000096385074', '{"name":"Legacy cache fixture"}', now(), now() + interval '1 day');
INSERT INTO users ("Id", "GoogleSub", "Email", "DisplayName", "SeenNoticesJson", "SignInCount", "CreatedAt", "LastSeenAt")
VALUES ('2f0c7a52-9d41-4c5e-8a63-1b2c3d4e5f60', 'smoke-legacy-sub', 'legacy@example.com', 'Legacy fixture', '[]', 1,
    now() - interval '2 days', now() - interval '1 day');
SQL
compose run --rm migrate
# PB-13 / PB-16: the cache table is gone, nothing is left in public, and live users moved with their data.
legacy_tables=$(compose exec -T postgres psql -U catalog_migrator -d ahaarly -tAc \
    "SELECT count(*) FROM pg_tables WHERE schemaname = 'public' AND tablename <> '__EFMigrationsHistory';")
[[ $legacy_tables == "0" ]] || { echo "PB-13 public schema still has $legacy_tables tables" >&2; exit 1; }
moved=$(compose exec -T postgres psql -U catalog_migrator -d ahaarly -tA <<'SQL'
SET ROLE catalog_app;
SELECT concat_ws('|', "Id", "CreatedBy", "UpdatedBy", "UpdatedAt" = "LastSeenAt")
FROM identity.users WHERE "GoogleSub" = 'smoke-legacy-sub';
SQL
)
[[ $moved == *"2f0c7a52-9d41-4c5e-8a63-1b2c3d4e5f60|system|system|t" ]] || { echo "PB-16 user move failed: $moved" >&2; exit 1; }

compose exec -T postgres psql -U catalog_migrator -d ahaarly -v ON_ERROR_STOP=1 <<'SQL'
INSERT INTO catalog.products ("Id", "Barcode", "Document", "SearchName", "SearchBrand", "Version", "Retired", "Served",
    "CreatedAt", "CreatedBy", "UpdatedAt", "UpdatedBy")
VALUES ('01900000-0000-7000-8000-000000000001', '01234567890128',
    '{"barcode":"01234567890128","name":"Test rice crackers","brand":"Example","basis":"g","source":"label_photo","nutrients":{"kcal":301,"protein_g":5,"carbs_g":59,"fat_g":5}}',
    'test rice crackers','example',1,false,false,now(),'system',now(),'system');
SQL
compose up -d app
for ((attempt = 1; attempt <= 25; attempt++)); do
    if curl -fsS "http://127.0.0.1:$AHAARLY_PORT/api/health" >/dev/null 2>&1; then break; fi
    sleep 1
done
docker inspect "$(compose ps -q postgres)" --format '{{json .HostConfig.PortBindings}}' |
    python3 -c 'import json,sys; assert not json.load(sys.stdin), "PostgreSQL must have no host ports"'

python3 - "$AHAARLY_PORT" "$AHAARLY_TEST_ID_TOKEN" <<'PY'
import concurrent.futures
import json
import sys
from urllib.error import HTTPError
from urllib.request import Request, urlopen

base = f"http://127.0.0.1:{sys.argv[1]}"
id_token = sys.argv[2]


def call(path, method="GET", bearer=None, payload=None):
    headers = {}
    body = None
    if bearer:
        headers["Authorization"] = f"Bearer {bearer}"
    if payload is not None:
        headers["Content-Type"] = "application/json"
        body = json.dumps(payload).encode()
    req = Request(base + path, data=body, headers=headers, method=method)
    try:
        with urlopen(req, timeout=10) as response:
            return response.status, response.read()
    except HTTPError as error:
        return error.code, error.read()


assert call("/")[0] == 200, "Site and API must share one origin"
assert json.loads(call("/latest.json")[1])["version"] == "1.2.3"
assert call("/downloads/ahaarly-1.2.3.apk")[0] == 200
assert call("/api/health")[0] == 200
assert call("/admin")[0] == 404, "Admin must be disabled without Access configuration"
assert call("/api/v1/catalog/products/1234567890128")[0] == 401, "GA-04 anonymous barcode lookup forbidden"
assert call("/api/v1/me")[0] == 401, "GA-03 anonymous profile forbidden"

status, auth_body = call("/api/v1/auth/google", method="POST", payload={"idToken": id_token})
assert status == 200, f"GA-01 Google sign-in failed: {status}"
auth_json = json.loads(auth_body)
assert auth_json["isNewUser"] is True
session_bearer = auth_json["sessionToken"]

status, profile_body = call(
    "/api/v1/me/profile",
    method="PUT",
    bearer=session_bearer,
    payload={
        "displayName": "Asha",
        "profile": {"calorieTarget": 2100, "proteinTarget": 120, "goal": "maintain"},
        "seenNotices": ["welcome_v1"],
    },
)
assert status == 200
assert json.loads(profile_body)["displayName"] == "Asha"

assert call("/api/v1/catalog/products/1234567890123", bearer=session_bearer)[0] == 400, "PB-01 invalid check digit"
assert call("/api/v1/catalog/products/4006381333931", bearer=session_bearer)[0] == 404, "SC-14 first-party catalog miss"
assert call("/api/v1/catalog/products/96385074", bearer=session_bearer)[0] == 404, "SC-14 legacy cache never imported"
assert call("/api/v1/products/1234567890128", bearer=session_bearer)[0] == 404, "SC-14 legacy client fallback"
draft = {"barcode": "4006381333931", "name": "Label fixture", "basis": "g", "source": "label_photo",
         "barcodeMatch": "not_seen", "labelReader": "ocr_rules", "appVersion": "1.2.3",
         "nutrients": {"kcal": 250, "protein_g": 10, "carbs_g": 30, "fat_g": 10}}
submitted = call("/api/v1/catalog/drafts", method="POST", bearer=session_bearer, payload=draft)
assert submitted[0] == 202
assert call("/api/v1/catalog/drafts", method="POST", bearer=session_bearer, payload=draft) == submitted
assert call("/api/v1/catalog/products/4006381333931", bearer=session_bearer)[0] == 404, "SC-10 pending draft stays private"
assert call("/api/not-found")[0] == 404
path = "/api/v1/catalog/products/1234567890128"
with concurrent.futures.ThreadPoolExecutor() as workers:
    results = list(workers.map(lambda p: call(p, bearer=session_bearer), [path, path, path]))
assert all(code == 200 for code, _ in results), "SC-14 serve the same approved version during concurrent lookups"
records = [json.loads(raw) for _, raw in results]
assert all(data == records[0] for data in records)
assert records[0]["product"]["nutrients"] == {"kcal": 301, "protein_g": 5, "carbs_g": 59, "fat_g": 5}
assert records[0]["barcode"] == "01234567890128"
assert records[0]["version"] == 1 and records[0]["source"] == "label_photo"
PY

if [[ $require_playwright == "--playwright" || -d "$source_dir/e2e/node_modules" ]]; then
    AHAARLY_BASE_URL="http://127.0.0.1:$AHAARLY_PORT" \
    AHAARLY_TEST_ID_TOKEN="$AHAARLY_TEST_ID_TOKEN" \
    npm --prefix "$source_dir/e2e" test
fi

served=$(compose exec -T postgres psql -U catalog_migrator -d ahaarly -tA <<'SQL'
SELECT "Served" FROM catalog.products WHERE "Barcode" = '01234567890128';
SQL
)
[[ $served == "t" ]] || { echo "SC-23 served marker check failed" >&2; exit 1; }

# PB-06 / GA-02: verify custom-format pg_dump and clean restore of both products and users.
compose exec -T postgres pg_dump -U catalog_migrator -d ahaarly --format=custom > "$temporary/catalog.dump"
test -s "$temporary/catalog.dump"
compose exec -T postgres psql -U catalog_migrator -d postgres -v ON_ERROR_STOP=1 -c \
    'CREATE DATABASE ahaarly_restore_check;' >/dev/null
compose exec -T postgres pg_restore -U catalog_migrator -d ahaarly_restore_check --no-owner --no-privileges < "$temporary/catalog.dump"
restored=$(compose exec -T postgres psql -U catalog_migrator -d ahaarly_restore_check -tAc \
    'SELECT "Document"->>'\''name'\'' FROM catalog.products WHERE "Barcode" = '\''01234567890128'\'';')
[[ $restored == "Test rice crackers" ]] || { echo "PB-06 restore check failed: $restored" >&2; exit 1; }
restored_user=$(compose exec -T postgres psql -U catalog_migrator -d ahaarly_restore_check -tAc \
    'SELECT "DisplayName" FROM identity.users WHERE "GoogleSub" = '\''smoke-google-sub-1'\'';')
[[ $restored_user == "Asha" ]] || { echo "GA-02 user restore check failed: $restored_user" >&2; exit 1; }

# PB-07 / PB-09: publishing swaps the site and updater on the running API.
revision=$(printf 'a%.0s' {1..40})
staging="$temporary/releases/$revision-1-1"
payload="$temporary/site-payload"
mkdir -p "$staging" "$payload/publication/"{site,downloads}
ln -s "$staging" "$temporary/current"
ln -s "$staging" "$temporary/pending"
touch "$staging/previous"
printf '%s\n' site 1-1 v1.2.4 > "$payload/stage"
printf '<html>New release site</html>\n' > "$payload/publication/site/index.html"
printf '{"tag":"v1.2.4"}\n' > "$payload/publication/latest.json"
printf '[{"tag":"v1.2.4"}]\n' > "$payload/publication/releases.json"
printf 'New APK fixture\n' > "$payload/publication/downloads/ahaarly-1.2.4.apk"
tar -C "$payload" -czf "$temporary/site.tar.gz" .
app_id=$(compose ps -q app)
AHAARLY_DEPLOY_ROOT="$temporary" AHAARLY_DEPLOY_ORIGIN="http://127.0.0.1:$AHAARLY_PORT" \
    bash "$deployment/apply.sh" "$temporary/site.tar.gz" "$revision"
test "$(compose ps -q app)" = "$app_id"
