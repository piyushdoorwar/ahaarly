#!/usr/bin/env bash
set -euo pipefail
umask 027

bundle=$1
release=$2
[[ $release =~ ^[0-9a-f]{40}$ ]] || exit 2
root=/opt/ahaarly
staging="$root/releases/$release"
mkdir -p "$staging"
install -d -m 0755 "$root/public" "$root/public/downloads"
exec 9>"$root/deploy.lock"
flock -n 9
previous=
if [[ -L $root/current ]]; then
    previous=$(readlink "$root/current")
fi

rm -rf -- "$staging/publication"
tar -xzf "$bundle" -C "$staging"
docker load --input "$staging/app.tar"
rm "$staging/app.tar"
ln -sfn "$root/runtime.env" "$staging/.env"
ln -sfn "$root/public" "$staging/public"

compose() {
    local directory=$1
    local version=$2
    shift 2
    AHAARLY_IMAGE="ahaarly:$version" docker compose --project-directory "$directory" "$@"
}

check_ready() {
    for attempt in {1..30}; do
        if curl --silent --fail --max-time 3 http://127.0.0.1:8080/api/health >/dev/null &&
            curl --silent --fail --max-time 3 http://127.0.0.1:8080/ >/dev/null; then
            return 0
        fi
        sleep 2
    done
    return 1
}

compose "$staging" "$release" up -d --wait postgres

if [[ -n $previous ]]; then
    AWS_REGION="${AWS_REGION:-ap-southeast-2}" /bin/bash "$staging/backup.sh" "$previous" "$(basename "$previous")"
fi

compose "$staging" "$release" run --rm migrate
compose "$staging" "$release" up -d app
if ! check_ready; then
    if [[ -n $previous && $previous != "$staging" ]]; then
        compose "$previous" "$(basename "$previous")" up -d app
        check_ready
    fi
    exit 1
fi

if [[ -d $staging/publication/downloads ]]; then
    for apk in "$staging"/publication/downloads/*.apk; do
        [[ -e $apk ]] || continue
        destination="$root/public/downloads/$(basename "$apk")"
        if [[ -e $destination ]]; then
            cmp --silent "$apk" "$destination"
        else
            install -m 0644 "$apk" "$destination.new"
            mv "$destination.new" "$destination"
        fi
    done
    for manifest in releases.json latest.json; do
        install -m 0644 "$staging/publication/$manifest" "$root/public/$manifest.new"
        mv "$root/public/$manifest.new" "$root/public/$manifest"
    done
fi

ln -sfn "$staging" "$root/current"
# Keep the current and preceding application bundles. Database backups live in S3.
for directory in "$root"/releases/*; do
    [[ -d $directory && $directory != "$staging" && $directory != "$previous" ]] || continue
    version=$(basename "$directory")
    [[ $version =~ ^[0-9a-f]{40}$ ]] || continue
    docker image rm "ahaarly:$version" >/dev/null 2>&1 || true
    rm -rf -- "$directory"
done
