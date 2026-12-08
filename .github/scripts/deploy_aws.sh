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
