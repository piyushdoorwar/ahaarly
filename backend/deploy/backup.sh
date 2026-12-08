#!/usr/bin/env bash
set -euo pipefail
umask 077
directory=$1
version=$2
root=${AHAARLY_DEPLOY_ROOT:-/opt/ahaarly}
backup=$(mktemp)
trap 'unlink "$backup"' EXIT
bucket=$(cat "$root/backup-bucket")
[[ $bucket =~ ^[0-9a-z][0-9a-z.-]+[0-9a-z]$ ]] || exit 2
AHAARLY_IMAGE="ahaarly:$version" docker compose --project-directory "$directory" exec -T postgres \
    pg_dump -U catalog_migrator -d ahaarly --format=custom > "$backup"
test -s "$backup"
aws s3 cp "$backup" "s3://$bucket/backups/$(date -u +%Y%m%dT%H%M%S%N).dump" --only-show-errors
