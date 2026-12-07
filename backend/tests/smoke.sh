#!/usr/bin/env bash
set -euo pipefail

image=${1:-ahaarly:local}
require_playwright=${2:-}
source_dir=$(cd "$(dirname "$0")" && pwd)
deployment="$source_dir/../deploy"
temporary=$(mktemp -d)
project="ahaarly-smoke-$(basename "$temporary" | tr '[:upper:]' '[:lower:]' | tr -d '.')"
export AHAARLY_IMAGE="$image"
export CATALOG_APP_PASSWORD="$(openssl rand -hex 16)"
export CATALOG_MIGRATOR_PASSWORD="$(openssl rand -hex 16)"
export AHAARLY_PORT
AHAARLY_PORT=$(python3 -c 'import socket; s=socket.socket(); s.bind(("127.0.0.1",0)); print(s.getsockname()[1])')

mkdir -m 755 "$temporary/public" "$temporary/public/downloads"
chmod 755 "$temporary"
cp "$deployment/compose.yaml" "$deployment/database.sh" "$temporary/"
printf 'synthetic apk fixture\n' > "$temporary/public/downloads/ahaarly-1.2.3.apk"
python3 - "$temporary/public" <<'PY'
import hashlib, json, sys
from pathlib import Path

pub = Path(sys.argv[1])
apk = (pub / "downloads" / "ahaarly-1.2.3.apk").read_bytes()
(pub / "latest.json").write_text(json.dumps({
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
(pub / "releases.json").write_text(json.dumps([{
    "version": "1.2.3",
    "tag": "v1.2.3",
    "published_at": "2026-12-07T10:00:00Z",
    "prerelease": False,
    "html_url": None,
    "notes": "### Added\n- **Packaged food catalog** on PostgreSQL",
}], indent=2) + "\n")
PY
cat > "$temporary/fixture.yaml" <<YAML
services:
  app:
    environment:
      OpenFoodFacts__BaseAddress: http://provider:8080/
  provider:
    image: python:3.13-alpine
    command: ["python", "/mock.py"]
    volumes:
      - "$source_dir/provider.py:/mock.py:ro"
    networks: [outbound]
YAML

compose() {
    docker compose -p "$project" -f "$temporary/compose.yaml" -f "$temporary/fixture.yaml" "$@"
}
cleanup() {
    local result=$?
    if (( result != 0 )); then compose logs app postgres provider >&2; fi
    compose down -v >/dev/null
    python3 -c 'import shutil,sys; shutil.rmtree(sys.argv[1])' "$temporary"
}
trap cleanup EXIT

compose up -d --wait postgres provider
compose run --rm migrate
compose up -d app
for attempt in {1..25}; do
    if curl -fsS "http://127.0.0.1:$AHAARLY_PORT/api/health" >/dev/null 2>&1; then break; fi
    sleep 1
done
docker inspect "$(compose ps -q postgres)" --format '{{json .HostConfig.PortBindings}}' |
    python3 -c 'import json,sys; assert not json.load(sys.stdin), "PostgreSQL must have no host ports"'
python3 - "$AHAARLY_PORT" <<'PY'
import concurrent.futures
import json
import sys
from urllib.error import HTTPError
from urllib.request import urlopen

base = f"http://127.0.0.1:{sys.argv[1]}"


def get(path):
    try:
        with urlopen(base + path, timeout=10) as response:
            return response.status, response.read()
    except HTTPError as error:
        return error.code, error.read()


assert get("/")[0] == 200, "Site and API must share one origin"
assert json.loads(get("/latest.json")[1])["version"] == "1.2.3"
assert get("/downloads/ahaarly-1.2.3.apk")[0] == 200
assert get("/api/health")[0] == 200
assert get("/admin")[0] == 404, "Admin must be disabled without Access configuration"
assert get("/api/v1/products/1234567890123")[0] == 400, "PB-01 invalid check digit"
assert get("/api/v1/products/4006381333931")[0] == 404, "PB-01 upstream miss"
assert get("/api/v1/products/4006381333931")[0] == 404, "PB-03 saved miss"
assert get("/api/not-found")[0] == 404
path = "/api/v1/products/1234567890128"
with concurrent.futures.ThreadPoolExecutor() as workers:
    results = list(workers.map(get, [path, path, path]))
assert all(status == 200 for status, _ in results), "PB-03 coalesce concurrent misses"
records = [json.loads(body) for _, body in results]
assert all(data == records[0] for data in records)
assert records[0]["product"]["nutrients"] == {"energy-kcal": 301, "salt": 0.5}
assert records[0]["barcode"] == "01234567890128"
assert records[0]["stale"] is False
PY

if [[ $require_playwright == "--playwright" || -d "$source_dir/e2e/node_modules" ]]; then
    AHAARLY_BASE_URL="http://127.0.0.1:$AHAARLY_PORT" npm --prefix "$source_dir/e2e" test
fi

compose exec -T postgres psql -U catalog_migrator -d ahaarly -v ON_ERROR_STOP=1 -c \
    'UPDATE products SET "CheckedAt" = now() - interval '\''31 days'\'', "NextCheckAt" = now() - interval '\''1 second'\'' WHERE "Barcode" = '\''01234567890128'\''' >/dev/null
curl -fsS "http://127.0.0.1:$AHAARLY_PORT/api/v1/products/1234567890128" |
    python3 -c 'import json,sys; product=json.load(sys.stdin); assert product["stale"], "PB-03 stale on upstream failure"; assert product["product"]["name"] == "Test rice crackers"'

# PB-06: verify custom-format pg_dump and clean restore into an isolated database.
compose exec -T postgres pg_dump -U catalog_migrator -d ahaarly --format=custom > "$temporary/catalog.dump"
test -s "$temporary/catalog.dump"
compose exec -T postgres psql -U catalog_migrator -d postgres -v ON_ERROR_STOP=1 -c \
    'CREATE DATABASE ahaarly_restore_check;' >/dev/null
compose exec -T postgres pg_restore -U catalog_migrator -d ahaarly_restore_check --no-owner --no-privileges < "$temporary/catalog.dump"
restored=$(compose exec -T postgres psql -U catalog_migrator -d ahaarly_restore_check -tAc \
    'SELECT "Document"->>'\''name'\'' FROM products WHERE "Barcode" = '\''01234567890128'\'';')
[[ $restored == "Test rice crackers" ]] || { echo "PB-06 restore check failed: $restored" >&2; exit 1; }
