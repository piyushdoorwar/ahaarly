#!/usr/bin/env bash
set -euo pipefail
umask 027

bundle=$1
revision=$2
[[ $revision =~ ^[0-9a-f]{40}$ ]] || exit 2

root=${AHAARLY_DEPLOY_ROOT:-/opt/ahaarly}
origin=${AHAARLY_DEPLOY_ORIGIN:-http://127.0.0.1:8080}
public="$root/public"
mkdir -p "$root"
install -d -m 0755 "$public" "$public/downloads" "$public/versions"
exec 9>"$root/deploy.lock"
flock -w 30 9

payload=$(mktemp -d "$root/stage.XXXXXX")
trap 'rm -rf -- "$payload"' EXIT
tar -xzf "$bundle" -C "$payload"
mapfile -t stage < "$payload/stage"
phase=${stage[0]}
deployment=${stage[1]}
tag=${stage[2]}
[[ $deployment =~ ^[0-9]+-[0-9]+$ && $tag =~ ^v[0-9]+\.[0-9]+\.[0-9]+$ ]] || exit 2
name="$revision-$deployment"
staging="$root/releases/$name"
active=$(readlink "$root/current" || true)
pending=$(readlink "$root/pending" || true)

swap_link() {
    local target=$1 link=$2
    ln -sfn -- "$target" "$link.next"
    mv -Tf -- "$link.next" "$link"
}

compose() {
    local directory=$1
    shift
    AHAARLY_IMAGE="ahaarly:${directory##*/}" \
        AHAARLY_DATABASE_INIT="$root/database.sh" \
        AHAARLY_SITE_DIRECTORY=/app/releases/current/site \
        AHAARLY_MANIFEST_DIRECTORY=/app/releases/current \
        docker compose --project-directory "$directory" "$@"
}

start_api() {
    local directory=$1
    if [[ -f $directory/telemetry.secret ]]; then
        local TELEMETRY_BACKEND_SECRET AHAARLY_TELEMETRY_ENDPOINT AHAARLY_VERSION
        IFS= read -r TELEMETRY_BACKEND_SECRET < "$directory/telemetry.secret" || return 1
        AHAARLY_TELEMETRY_ENDPOINT=https://ahaarly.com/telemetry/v1/backend
        AHAARLY_VERSION=$(cat "$directory/tag")
        AHAARLY_VERSION=${AHAARLY_VERSION#v}
        export TELEMETRY_BACKEND_SECRET AHAARLY_TELEMETRY_ENDPOINT AHAARLY_VERSION
    fi
    # PB-07: /admin settings delivered with this release override runtime.env. Only these
    # allowlisted names are read; the file is data, never sourced.
    local AHAARLY_ADMIN_ALLOWED_EMAILS CLOUDFLARE_ACCESS_ISSUER CLOUDFLARE_ACCESS_AUDIENCE
    local AHAARLY_ADMIN_AI_KEY_ENCRYPTION_KEY AHAARLY_HOSTED_AI_KEY_ENCRYPTION_KEY
    local AHAARLY_HOSTED_AI_VOUCHER_PEPPER AHAARLY_PLAY_INTEGRITY_SERVICE_ACCOUNT_JSON
    local AHAARLY_PLAY_INTEGRITY_CLOUD_PROJECT_NUMBER AHAARLY_PLAY_BILLING_SERVICE_ACCOUNT_JSON
    local AHAARLY_PLAY_BILLING_SECRET AHAARLY_PLAY_BILLING_RTDN_PUSH_EMAIL key value
    if [[ -f $directory/admin.env ]]; then
        # Split at the first '=' only: `IFS='=' read` would drop the trailing '=' of a base64 value and
        # turn a 44-character key into an undecodable 43-character one.
        while IFS= read -r line || [[ -n $line ]]; do
            [[ $line == *=* ]] || continue
            key=${line%%=*}
            value=${line#*=}
            case $key in
                AHAARLY_ADMIN_ALLOWED_EMAILS|CLOUDFLARE_ACCESS_ISSUER|CLOUDFLARE_ACCESS_AUDIENCE|AHAARLY_ADMIN_AI_KEY_ENCRYPTION_KEY|AHAARLY_HOSTED_AI_KEY_ENCRYPTION_KEY|AHAARLY_HOSTED_AI_VOUCHER_PEPPER|AHAARLY_PLAY_INTEGRITY_SERVICE_ACCOUNT_JSON|AHAARLY_PLAY_INTEGRITY_CLOUD_PROJECT_NUMBER|AHAARLY_PLAY_BILLING_SERVICE_ACCOUNT_JSON|AHAARLY_PLAY_BILLING_SECRET|AHAARLY_PLAY_BILLING_RTDN_PUSH_EMAIL)
                    printf -v "$key" '%s' "$value"
                    export "${key?}"
                    ;;
            esac
        done < "$directory/admin.env"
    fi
    compose "$directory" up -d --no-deps --pull never app
}

get() {
    curl --fail --silent --show-error --max-time 5 "$origin$1"
}

check_api() {
    for ((attempt = 1; attempt <= 30; attempt++)); do
        if get /api/health >/dev/null 2>&1; then return 0; fi
        sleep 2
    done
    echo "The API failed its readiness check." >&2
    return 1
}

seed_live_site() {
    [[ ! -L $public/current ]] || return 0
    local previous_site="$public/versions/initial"
    install -d -m 0755 "$previous_site" "$previous_site/site"
    if [[ -n $active ]]; then
        compose "$active" cp app:/app/wwwroot/. "$previous_site/site"
    fi
    for manifest in latest.json releases.json; do
        if [[ -f $public/$manifest ]]; then
            install -m 0644 "$public/$manifest" "$previous_site/$manifest"
        fi
    done
    swap_link versions/initial "$public/current"
}

migrate() {
    local existing current_tag
    for existing in "$active" "$pending"; do
        [[ -n $existing && -f $existing/tag ]] || continue
        current_tag=$(cat "$existing/tag")
        if [[ $(printf '%s\n' "$tag" "$current_tag" | sort -V | tail -1) != "$tag" ]]; then
            echo "A newer release is already staged on this host ($current_tag)." >&2
            return 1
        fi
    done
    if [[ $pending == "$staging" && -f $staging/migrated ]]; then
        echo "The database migration already succeeded for $tag."
        return
    fi

    echo "Preparing $tag from the image pulled by digest."
    mkdir -p "$staging"
    install -m 0644 "$payload/"{backup.sh,compose.yaml,database.sh} "$staging/"
    ln -sfn "$root/runtime.env" "$staging/.env"
    ln -sfn "$public" "$staging/public"
    install -m 0644 "$staging/database.sh" "$root/database.sh"
    printf '%s\n' "$tag" > "$staging/tag"
    docker load --input "$payload/app.tar"
    seed_live_site
    swap_link "$staging" "$root/pending"

    compose "$staging" up -d --wait postgres
    if [[ -n $active ]]; then
        echo "Backing up the live catalog before changing its schema."
        AWS_REGION="${AWS_REGION:-ap-southeast-2}" bash "$staging/backup.sh" "$active" "${active##*/}"
    fi
    echo "Applying the EF Core migration bundle."
    compose "$staging" run --rm --no-deps --pull never migrate
    touch "$staging/migrated"
}

deploy_api() {
    test "$pending" = "$staging"
    test -f "$staging/migrated"
    test -s "$payload/telemetry.secret"
    install -m 0600 "$payload/telemetry.secret" "$staging/telemetry.secret.next"
    mv -T "$staging/telemetry.secret.next" "$staging/telemetry.secret"
    if [[ -f $payload/admin.env ]]; then
        install -m 0600 "$payload/admin.env" "$staging/admin.env.next"
        mv -T "$staging/admin.env.next" "$staging/admin.env"
    fi
    echo "Starting the API for $tag."
    if [[ $active != "$staging" ]]; then
        printf '%s\n' "$active" > "$staging/previous"
    fi
    local previous
    previous=$(cat "$staging/previous")
    if ! { start_api "$staging" && check_api; }; then
        if [[ -n $previous ]]; then
            echo "Restoring the previous API." >&2
            start_api "$previous"
            check_api
            swap_link "$previous" "$root/current"
        else
            compose "$staging" stop app
        fi
        return 1
    fi
    swap_link "$staging" "$root/current"
    echo "The API is ready."
}

publish_site() {
    test "$pending" = "$staging"
    test "$active" = "$staging"
    check_api

    local snapshot="$public/versions/$name"
    local apk="ahaarly-${tag#v}.apk"
    local destination="$public/downloads/$apk"
    local previous_site previous_api directory directory_name
    previous_site=$(readlink "$public/current")
    previous_api=$(cat "$staging/previous")

    test -s "$payload/publication/site/index.html"
    test -s "$payload/publication/latest.json"
    test -s "$payload/publication/releases.json"
    if [[ -e $destination ]]; then
        cmp "$payload/publication/downloads/$apk" "$destination"
    else
        install -m 0644 "$payload/publication/downloads/$apk" "$destination.next"
        mv -T "$destination.next" "$destination"
    fi
    rm "$payload/publication/downloads/$apk"
    rmdir "$payload/publication/downloads"
    if [[ $previous_site != "versions/$name" ]]; then
        rm -rf -- "$snapshot"
        mv -T "$payload/publication" "$snapshot"
        chmod -R a+rX "$snapshot"
        printf '%s\n' "$previous_site" > "$staging/previous-site"
        swap_link "versions/$name" "$public/current"
    else
        previous_site=$(cat "$staging/previous-site")
    fi

    echo "Checking the site, update manifest and APK for $tag."
    if ! { get / | cmp -s "$snapshot/site/index.html" - &&
           get /latest.json | cmp -s "$snapshot/latest.json" - &&
           get /releases.json | cmp -s "$snapshot/releases.json" - &&
           get "/downloads/$apk" | cmp -s "$destination" -; }; then
        swap_link "$previous_site" "$public/current"
        echo "The site verification failed." >&2
        return 1
    fi

    for directory in "$root/releases/"*; do
        [[ -d $directory && $directory != "$staging" && $directory != "$previous_api" ]] || continue
        directory_name=${directory##*/}
        [[ $directory_name =~ ^[0-9a-f]{40}(-[0-9]+-[0-9]+)?$ ]] || continue
        docker image rm "ahaarly:$directory_name" >/dev/null 2>&1 || true
        rm -rf -- "$directory"
    done
    for directory in "$public/versions/"*; do
        [[ -d $directory && $directory != "$snapshot" && $directory != "$public/$previous_site" ]] || continue
        rm -rf -- "$directory"
    done
    echo "The website and update are live."
}

case "$phase" in
    migrate) migrate ;;
    api) deploy_api ;;
    site) publish_site ;;
    *) exit 2 ;;
esac
