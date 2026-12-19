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
    "apk_url": "https://ahaarly.com/downloads/ahaarly-1.2.3.apk",
    "apk_sha256": hashlib.sha256(apk).hexdigest(),
    "apk_size": len(apk),
    "notes_url": "https://ahaarly.com/releases/",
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
      # GA-N4: plain HTTP to the local stub is allowed only outside Production.
      ASPNETCORE_ENVIRONMENT: Staging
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
# RL-30 / PB-05: use the production migration bundle against populated historical schemas.
compose run --rm migrate UserAccountsAndSessions
compose exec -T postgres psql -U catalog_migrator -d ahaarly -v ON_ERROR_STOP=1 <<'SQL'
INSERT INTO products ("Barcode", "Document", "CheckedAt", "NextCheckAt")
VALUES ('00000096385074', '{"name":"Legacy cache fixture"}', now(), now() + interval '1 day');
INSERT INTO users ("Id", "GoogleSub", "Email", "DisplayName", "ProfileJson", "SeenNoticesJson", "SignInCount", "CreatedAt", "LastSeenAt", "DisabledAt")
VALUES
('2f0c7a52-9d41-4c5e-8a63-1b2c3d4e5f60', 'smoke-legacy-sub', 'legacy@example.com', 'Legacy fixture',
 '{"calorieTarget":1900}', '["welcome_v1"]', 7, '2026-12-07T01:00:00Z', '2026-12-08T01:00:00Z', NULL),
('2f0c7a52-9d41-4c5e-8a63-1b2c3d4e5f61', 'smoke-disabled-sub', 'disabled@example.com', 'Disabled fixture',
 NULL, '[]', 2, '2026-12-07T01:00:00Z', '2026-12-08T01:00:00Z', '2026-12-09T01:00:00Z');
INSERT INTO user_sessions ("Id", "UserId", "TokenHash", "CreatedAt", "LastSeenAt", "ExpiresAt", "RevokedAt")
VALUES
('2f0c7a52-9d41-4c5e-8a63-1b2c3d4e5f62', '2f0c7a52-9d41-4c5e-8a63-1b2c3d4e5f60', repeat('a',64),
 '2026-12-07T02:00:00Z', '2026-12-08T02:00:00Z', '2027-01-01T00:00:00Z', NULL),
('2f0c7a52-9d41-4c5e-8a63-1b2c3d4e5f63', '2f0c7a52-9d41-4c5e-8a63-1b2c3d4e5f61', repeat('b',64),
 '2026-12-07T02:00:00Z', '2026-12-08T02:00:00Z', '2027-01-01T00:00:00Z', '2026-12-09T01:00:00Z');
SQL

compose run --rm migrate DatabaseSchemas
compose exec -T postgres psql -U catalog_migrator -d ahaarly -v ON_ERROR_STOP=1 <<'SQL'
-- Seed the first-party catalog before subsequent identity migrations, not after them.
INSERT INTO catalog.products ("Id", "Barcode", "Document", "SearchName", "SearchBrand", "Version", "Retired", "Served",
    "CreatedAt", "CreatedBy", "UpdatedAt", "UpdatedBy")
VALUES ('01900000-0000-7000-8000-000000000001', '01234567890128',
    '{"barcode":"01234567890128","name":"Test rice crackers","brand":"Example","basis":"g","source":"label_photo","nutrients":{"kcal":301,"protein_g":5,"carbs_g":59,"fat_g":5}}',
    'test rice crackers','example',1,false,false,now(),'system',now(),'system');
INSERT INTO catalog.revisions ("ProductId", "Version", "Document", "Retired", "CreatedAt", "CreatedBy", "UpdatedAt", "UpdatedBy")
SELECT "Id", "Version", "Document", false, "CreatedAt", "CreatedBy", "UpdatedAt", "UpdatedBy"
FROM catalog.products WHERE "Barcode" = '01234567890128';
INSERT INTO catalog.drafts ("Id", "Barcode", "Document", "Channel", "Action", "BaseVersion", "SubmitterId",
    "CreatedAt", "CreatedBy", "UpdatedAt", "UpdatedBy")
SELECT '2f0c7a52-9d41-4c5e-8a63-1b2c3d4e5f64', "Barcode", "Document", 'android', 'update', 1,
    '2f0c7a52-9d41-4c5e-8a63-1b2c3d4e5f60', now(), 'app', now(), 'app'
FROM catalog.products WHERE "Barcode" = '01234567890128';
INSERT INTO catalog.draft_quotas ("UserId", "Day", "Count", "CreatedAt", "CreatedBy", "UpdatedAt", "UpdatedBy")
VALUES ('2f0c7a52-9d41-4c5e-8a63-1b2c3d4e5f60', '2026-12-08', 2, now(), 'app', now(), 'app');
SQL

compose run --rm migrate AccountDeletionLifecycle
compose exec -T postgres psql -U catalog_migrator -d ahaarly -v ON_ERROR_STOP=1 <<'SQL'
INSERT INTO identity.account_deletions ("Id", "UserId", "SubjectHash", "RequestedAt")
VALUES ('2f0c7a52-9d41-4c5e-8a63-1b2c3d4e5f65', '2f0c7a52-9d41-4c5e-8a63-1b2c3d4e5f61',
    repeat('c',64), '2026-12-09T01:00:00Z');
SQL

compose run --rm migrate AiReplyReports
compose exec -T postgres psql -U catalog_migrator -d ahaarly -v ON_ERROR_STOP=1 <<'SQL'
INSERT INTO identity.ai_reply_reports ("Id", "ReporterId", "Reply", "Reason", "AppVersion",
    "CreatedAt", "CreatedBy", "UpdatedAt", "UpdatedBy")
VALUES ('2f0c7a52-9d41-4c5e-8a63-1b2c3d4e5f66', '2f0c7a52-9d41-4c5e-8a63-1b2c3d4e5f60',
    'Invented reply fixture', 'incorrect', '1.2.3', now(), 'app', now(), 'app');
SQL
compose run --rm migrate

migration_history() {
    compose exec -T postgres psql -U catalog_migrator -d ahaarly -tAc \
        'SELECT "MigrationId" FROM public."__EFMigrationsHistory" ORDER BY "MigrationId";'
}
history_before=$(migration_history)
for migration in 20261207110749_InitialCatalog 20261207130558_UserAccountsAndSessions \
    20261210041605_DatabaseSchemas 20261210120000_AccountDeletionLifecycle \
    20261210130000_AiReplyReports 20261210140000_AccountWaitlist; do
    grep -Fxq "$migration" <<< "$history_before" || { echo "PB-05 missing migration: $migration" >&2; exit 1; }
done
# Applying the same deployment bundle again must neither replay history nor alter data.
compose run --rm migrate
[[ $(migration_history) == "$history_before" ]] || { echo "PB-05 migration history changed on repeat" >&2; exit 1; }

# Validate the final schema using the actual restricted application role.
compose exec -T postgres psql -U catalog_migrator -d ahaarly -v ON_ERROR_STOP=1 <<'SQL'
SET ROLE catalog_app;
DO $$
BEGIN
    IF EXISTS (SELECT FROM pg_tables WHERE schemaname = 'public' AND tablename <> '__EFMigrationsHistory')
        OR EXISTS (SELECT FROM catalog.products WHERE "Barcode" = '00000096385074') THEN
        RAISE EXCEPTION 'PB-13/SC-14 legacy cache or tables survived';
    END IF;
    IF NOT EXISTS (
        SELECT FROM identity.users WHERE "Id" = '2f0c7a52-9d41-4c5e-8a63-1b2c3d4e5f60'
        AND "GoogleSub" = 'smoke-legacy-sub' AND "Email" = 'legacy@example.com'
        AND "DisplayName" = 'Legacy fixture' AND "SignInCount" = 7
        AND "ProfileJson" = '{"calorieTarget":1900}'::jsonb AND "SeenNoticesJson" = '["welcome_v1"]'::jsonb
        AND "CreatedAt" = '2026-12-07T01:00:00Z' AND "LastSeenAt" = '2026-12-08T01:00:00Z'
        AND "CreatedBy" = 'system' AND "UpdatedBy" = 'system' AND "UpdatedAt" = "LastSeenAt"
        AND "DisabledAt" IS NULL AND "WaitlistedAt" IS NULL
    ) OR NOT EXISTS (
        SELECT FROM identity.users WHERE "Id" = '2f0c7a52-9d41-4c5e-8a63-1b2c3d4e5f61'
        AND "DisabledAt" = '2026-12-09T01:00:00Z' AND "WaitlistedAt" IS NULL
    ) THEN RAISE EXCEPTION 'PB-16/GA-11 account data or admission changed'; END IF;
    IF NOT EXISTS (
        SELECT FROM identity.sessions WHERE "Id" = '2f0c7a52-9d41-4c5e-8a63-1b2c3d4e5f62'
        AND "UserId" = '2f0c7a52-9d41-4c5e-8a63-1b2c3d4e5f60' AND "TokenHash" = repeat('a',64)
        AND "CreatedAt" = '2026-12-07T02:00:00Z' AND "LastSeenAt" = '2026-12-08T02:00:00Z'
        AND "ExpiresAt" = '2027-01-01T00:00:00Z' AND "RevokedAt" IS NULL
        AND "CreatedBy" = 'system' AND "UpdatedBy" = 'system' AND "UpdatedAt" = "LastSeenAt"
    ) OR NOT EXISTS (
        SELECT FROM identity.sessions WHERE "Id" = '2f0c7a52-9d41-4c5e-8a63-1b2c3d4e5f63'
        AND "UserId" = '2f0c7a52-9d41-4c5e-8a63-1b2c3d4e5f61' AND "TokenHash" = repeat('b',64)
        AND "RevokedAt" = '2026-12-09T01:00:00Z'
    ) THEN RAISE EXCEPTION 'PB-16 session data or revocation changed'; END IF;
    IF NOT EXISTS (
        SELECT FROM catalog.products p JOIN catalog.revisions r ON r."ProductId" = p."Id"
        WHERE p."Barcode" = '01234567890128' AND p."Version" = 1 AND r."Version" = 1
        AND p."Document" = r."Document" AND p."Document"->>'name' = 'Test rice crackers'
        AND NOT p."Served" AND NOT p."Retired"
    ) OR NOT EXISTS (
        SELECT FROM catalog.drafts WHERE "Id" = '2f0c7a52-9d41-4c5e-8a63-1b2c3d4e5f64'
        AND "SubmitterId" = '2f0c7a52-9d41-4c5e-8a63-1b2c3d4e5f60' AND "BaseVersion" = 1 AND "ReviewedAt" IS NULL
    ) OR NOT EXISTS (
        SELECT FROM catalog.draft_quotas WHERE "UserId" = '2f0c7a52-9d41-4c5e-8a63-1b2c3d4e5f60'
        AND "Day" = '2026-12-08' AND "Count" = 2
    ) THEN RAISE EXCEPTION 'PB-05 catalog data changed'; END IF;
    IF NOT EXISTS (
        SELECT FROM identity.account_deletions WHERE "Id" = '2f0c7a52-9d41-4c5e-8a63-1b2c3d4e5f65'
        AND "UserId" = '2f0c7a52-9d41-4c5e-8a63-1b2c3d4e5f61' AND "SubjectHash" = repeat('c',64)
        AND "RequestedAt" = '2026-12-09T01:00:00Z' AND "DeletedAt" IS NULL
    ) OR NOT EXISTS (
        SELECT FROM identity.ai_reply_reports WHERE "Id" = '2f0c7a52-9d41-4c5e-8a63-1b2c3d4e5f66'
        AND "ReporterId" = '2f0c7a52-9d41-4c5e-8a63-1b2c3d4e5f60' AND "Reply" = 'Invented reply fixture'
        AND "ReviewedAt" IS NULL
    ) THEN RAISE EXCEPTION 'PB-05 deletion/report data changed'; END IF;
    BEGIN
        UPDATE identity.sessions SET "TokenHash" = repeat('a',64)
        WHERE "Id" = '2f0c7a52-9d41-4c5e-8a63-1b2c3d4e5f63';
        RAISE EXCEPTION 'PB-05 session token uniqueness missing';
    EXCEPTION WHEN unique_violation THEN NULL;
    END;
END $$;

-- Test actual FK behavior, then roll back so downstream HTTP fixtures retain their data.
BEGIN;
DELETE FROM identity.users WHERE "Id" IN
    ('2f0c7a52-9d41-4c5e-8a63-1b2c3d4e5f60', '2f0c7a52-9d41-4c5e-8a63-1b2c3d4e5f61');
DO $$
BEGIN
    IF EXISTS (SELECT FROM identity.sessions WHERE "Id" IN
        ('2f0c7a52-9d41-4c5e-8a63-1b2c3d4e5f62', '2f0c7a52-9d41-4c5e-8a63-1b2c3d4e5f63'))
        OR EXISTS (SELECT FROM catalog.draft_quotas WHERE "UserId" = '2f0c7a52-9d41-4c5e-8a63-1b2c3d4e5f60')
        OR NOT EXISTS (SELECT FROM catalog.drafts WHERE "Id" = '2f0c7a52-9d41-4c5e-8a63-1b2c3d4e5f64' AND "SubmitterId" IS NULL)
        OR NOT EXISTS (SELECT FROM identity.ai_reply_reports WHERE "Id" = '2f0c7a52-9d41-4c5e-8a63-1b2c3d4e5f66' AND "ReporterId" IS NULL)
        OR NOT EXISTS (SELECT FROM identity.account_deletions WHERE "Id" = '2f0c7a52-9d41-4c5e-8a63-1b2c3d4e5f65' AND "UserId" IS NULL)
    THEN RAISE EXCEPTION 'PB-05 account deletion FK semantics changed'; END IF;
END $$;
ROLLBACK;
SQL
echo "RL-30/PB-05 staged PostgreSQL upgrade, data preservation, role access, constraints and repeat migration verified"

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
