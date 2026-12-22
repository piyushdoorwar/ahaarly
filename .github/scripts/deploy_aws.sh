#!/usr/bin/env bash
set -euo pipefail
umask 077

[[ $MANAGED_NODE =~ ^mi-[0-9a-f]+$ ]]
[[ -n $ARTIFACT_BUCKET && -n $DEPLOY_DOCUMENT ]]
[[ $RELEASE_REVISION =~ ^[0-9a-f]{40}$ && $RELEASE_DEPLOYMENT =~ ^[0-9]+-[0-9]+$ ]]

payload=$(mktemp -d "$RUNNER_TEMP/ahaarly-stage.XXXXXX")
archive="$payload.tar.gz"
trap 'rm -rf "$payload" "$archive"' EXIT
cp backend/deploy/apply.sh "$payload/"
printf '%s\n' "$RELEASE_STAGE" "$RELEASE_DEPLOYMENT" "$RELEASE_TAG" > "$payload/stage"

case "$RELEASE_STAGE" in
    migrate)
        stage_number=1
        cp backend/deploy/{backup.sh,compose.yaml,database.sh} "$payload/"
        docker save "ahaarly:$RELEASE_REVISION-$RELEASE_DEPLOYMENT" -o "$payload/app.tar"
        ;;
    api)
        stage_number=2
        if [[ -z ${TELEMETRY_BACKEND_SECRET:-} || $TELEMETRY_BACKEND_SECRET == *$'\r'* ||
              $TELEMETRY_BACKEND_SECRET == *$'\n'* ]]; then
            echo "::error::Set TELEMETRY_BACKEND_SECRET to a nonempty single-line value." >&2
            exit 1
        fi
        printf '%s\n' "$TELEMETRY_BACKEND_SECRET" > "$payload/telemetry.secret"
        unset TELEMETRY_BACKEND_SECRET
        # PB-07: /admin settings from the production environment. Unset ones keep the VM's
        # runtime.env value. Values are checked here and never printed.
        : > "$payload/admin.env"
        if [[ -n ${AHAARLY_ADMIN_ALLOWED_EMAILS:-} ]]; then
            email='[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}'
            if [[ ! $AHAARLY_ADMIN_ALLOWED_EMAILS =~ ^$email(,$email)*$ ]]; then
                echo "::error::Set AHAARLY_ADMIN_ALLOWED_EMAILS to comma-separated email addresses without spaces." >&2
                exit 1
            fi
            printf 'AHAARLY_ADMIN_ALLOWED_EMAILS=%s\n' "$AHAARLY_ADMIN_ALLOWED_EMAILS" >> "$payload/admin.env"
        fi
        unset AHAARLY_ADMIN_ALLOWED_EMAILS
        # AV-01: 32 random bytes in base64 seal operators' Anthropic keys. Never printed.
        if [[ -n ${AHAARLY_ADMIN_AI_KEY_ENCRYPTION_KEY:-} ]]; then
            if [[ ! $AHAARLY_ADMIN_AI_KEY_ENCRYPTION_KEY =~ ^[A-Za-z0-9+/]{43}=$ ]]; then
                echo "::error::Set AHAARLY_ADMIN_AI_KEY_ENCRYPTION_KEY to 32 random bytes in base64 (openssl rand -base64 32)." >&2
                exit 1
            fi
            printf 'AHAARLY_ADMIN_AI_KEY_ENCRYPTION_KEY=%s\n' "$AHAARLY_ADMIN_AI_KEY_ENCRYPTION_KEY" >> "$payload/admin.env"
        fi
        unset AHAARLY_ADMIN_AI_KEY_ENCRYPTION_KEY
        # HA-30/40: independent stable random secrets for hosted key sealing and voucher HMAC.
        for secret_name in AHAARLY_HOSTED_AI_KEY_ENCRYPTION_KEY AHAARLY_HOSTED_AI_VOUCHER_PEPPER; do
            secret_value=${!secret_name:-}
            if [[ -n $secret_value ]]; then
                if [[ ! $secret_value =~ ^[A-Za-z0-9+/]{43}=$ ]]; then
                    echo "::error::Set $secret_name to 32 random bytes in base64 (openssl rand -base64 32)." >&2
                    exit 1
                fi
                printf '%s=%s\n' "$secret_name" "$secret_value" >> "$payload/admin.env"
            fi
            unset "$secret_name" secret_value
        done
        # PI-26: optional Play Integrity decoding key and Cloud project number (RL-07a). Absent values
        # write nothing, so the API reports not_configured. The key is compacted to one line of JSON
        # (read from the environment, never from arguments) and never printed.
        if [[ -n ${AHAARLY_PLAY_INTEGRITY_SERVICE_ACCOUNT_JSON:-} ]]; then
            if ! compact_key=$(printf '%s' "$AHAARLY_PLAY_INTEGRITY_SERVICE_ACCOUNT_JSON" | python3 -c '
import json, sys
key = json.loads(sys.stdin.read())
if not isinstance(key, dict) or key.get("type") != "service_account" or not key.get("client_email") or not key.get("private_key"):
    raise SystemExit(1)
print(json.dumps(key, separators=(",", ":")))
' 2>/dev/null) || [[ -z $compact_key || $compact_key == *$'\n'* || $compact_key == *$'\r'* ]]; then
                echo "::error::Set AHAARLY_PLAY_INTEGRITY_SERVICE_ACCOUNT_JSON to the service account's JSON key file." >&2
                exit 1
            fi
            printf 'AHAARLY_PLAY_INTEGRITY_SERVICE_ACCOUNT_JSON=%s\n' "$compact_key" >> "$payload/admin.env"
            unset compact_key
        fi
        unset AHAARLY_PLAY_INTEGRITY_SERVICE_ACCOUNT_JSON
        if [[ -n ${AHAARLY_PLAY_INTEGRITY_CLOUD_PROJECT_NUMBER:-} ]]; then
            if [[ ! $AHAARLY_PLAY_INTEGRITY_CLOUD_PROJECT_NUMBER =~ ^[1-9][0-9]{0,17}$ ]]; then
                echo "::error::Set AHAARLY_PLAY_INTEGRITY_CLOUD_PROJECT_NUMBER to the Cloud project number (digits only)." >&2
                exit 1
            fi
            printf 'AHAARLY_PLAY_INTEGRITY_CLOUD_PROJECT_NUMBER=%s\n' "$AHAARLY_PLAY_INTEGRITY_CLOUD_PROJECT_NUMBER" >> "$payload/admin.env"
        fi
        # BL-46: optional Play Billing service account key, billing secret and RTDN push email (RL-07a).
        # Absent values write nothing, so the API reports not_configured. Secrets are never printed.
        if [[ -n ${AHAARLY_PLAY_BILLING_SERVICE_ACCOUNT_JSON:-} ]]; then
            if ! compact_key=$(printf '%s' "$AHAARLY_PLAY_BILLING_SERVICE_ACCOUNT_JSON" | python3 -c '
import json, sys
key = json.loads(sys.stdin.read())
if not isinstance(key, dict) or key.get("type") != "service_account" or not key.get("client_email") or not key.get("private_key"):
    raise SystemExit(1)
print(json.dumps(key, separators=(",", ":")))
' 2>/dev/null) || [[ -z $compact_key || $compact_key == *$'\n'* || $compact_key == *$'\r'* ]]; then
                echo "::error::Set AHAARLY_PLAY_BILLING_SERVICE_ACCOUNT_JSON to the billing service account's JSON key file." >&2
                exit 1
            fi
            printf 'AHAARLY_PLAY_BILLING_SERVICE_ACCOUNT_JSON=%s\n' "$compact_key" >> "$payload/admin.env"
            unset compact_key
        fi
        unset AHAARLY_PLAY_BILLING_SERVICE_ACCOUNT_JSON
        if [[ -n ${AHAARLY_PLAY_BILLING_SECRET:-} ]]; then
            # At least 32 random bytes in base64 (openssl rand -base64 32 gives exactly 32).
            if [[ ! $AHAARLY_PLAY_BILLING_SECRET =~ ^[A-Za-z0-9+/]{43,}={0,2}$ ]]; then
                echo "::error::Set AHAARLY_PLAY_BILLING_SECRET to at least 32 random bytes in base64 (openssl rand -base64 32)." >&2
                exit 1
            fi
            printf 'AHAARLY_PLAY_BILLING_SECRET=%s\n' "$AHAARLY_PLAY_BILLING_SECRET" >> "$payload/admin.env"
        fi
        unset AHAARLY_PLAY_BILLING_SECRET
        if [[ -n ${AHAARLY_PLAY_BILLING_RTDN_PUSH_EMAIL:-} ]]; then
            if [[ ! $AHAARLY_PLAY_BILLING_RTDN_PUSH_EMAIL =~ ^[a-z0-9-]+@[a-z0-9-]+\.iam\.gserviceaccount\.com$ ]]; then
                echo "::error::Set AHAARLY_PLAY_BILLING_RTDN_PUSH_EMAIL to the push subscription's service account email." >&2
                exit 1
            fi
            printf 'AHAARLY_PLAY_BILLING_RTDN_PUSH_EMAIL=%s\n' "$AHAARLY_PLAY_BILLING_RTDN_PUSH_EMAIL" >> "$payload/admin.env"
        fi
        if [[ -n ${AHAARLY_ACCESS_ISSUER:-} ]]; then
            if [[ ! $AHAARLY_ACCESS_ISSUER =~ ^https://[a-z0-9-]+\.cloudflareaccess\.com$ ]]; then
                echo "::error::Set AHAARLY_ACCESS_ISSUER to https://<team>.cloudflareaccess.com." >&2
                exit 1
            fi
            printf 'CLOUDFLARE_ACCESS_ISSUER=%s\n' "$AHAARLY_ACCESS_ISSUER" >> "$payload/admin.env"
        fi
        if [[ -n ${AHAARLY_ACCESS_AUDIENCE:-} ]]; then
            if [[ ! $AHAARLY_ACCESS_AUDIENCE =~ ^[0-9a-f]{64}$ ]]; then
                echo "::error::Set AHAARLY_ACCESS_AUDIENCE to the Access application's 64-character AUD tag." >&2
                exit 1
            fi
            printf 'CLOUDFLARE_ACCESS_AUDIENCE=%s\n' "$AHAARLY_ACCESS_AUDIENCE" >> "$payload/admin.env"
        fi
        ;;
    site)
        stage_number=3
        mv "$RUNNER_TEMP/publication" "$payload/"
        ;;
    *) exit 2 ;;
esac

# Reuse the existing SSM document and its Release/Run artifact path for all three stages.
run="$GITHUB_RUN_ID-$GITHUB_RUN_ATTEMPT$stage_number"
tar -C "$payload" -czf "$archive" .
aws s3 cp "$archive" "s3://$ARTIFACT_BUCKET/deploy/$RELEASE_REVISION/$run.tar.gz" --only-show-errors
command_id=$(aws ssm send-command --document-name "$DEPLOY_DOCUMENT" --instance-ids "$MANAGED_NODE" \
    --parameters "Release=$RELEASE_REVISION,Run=$run" --timeout-seconds 120 \
    --query 'Command.CommandId' --output text)
invocation=(--command-id "$command_id" --instance-id "$MANAGED_NODE")
echo "Systems Manager command $command_id"

for ((attempt = 1; attempt <= 72; attempt++)); do
    status=$(aws ssm get-command-invocation "${invocation[@]}" --query Status --output text 2>/dev/null || true)
    case "$status" in
        Success)
            aws ssm get-command-invocation "${invocation[@]}" --query StandardOutputContent --output text
            exit 0
            ;;
        Cancelled|TimedOut|Failed|Cancelling)
            aws ssm get-command-invocation "${invocation[@]}" \
                --query '{Status:Status,Details:StatusDetails,Output:StandardOutputContent,Error:StandardErrorContent}' \
                --output json
            exit 1
            ;;
    esac
    sleep 10
done

echo "::error::Systems Manager command $command_id did not finish in twelve minutes."
exit 1
