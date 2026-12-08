# Ahaarly backend

The [backend specification](../spec/18-packaged-food-backend.md) defines the API,
database, and release cutover. The ASP.NET Core application serves the existing
`site/` files at `/` and the authenticated barcode API under `/api/v1`.
The public `GET /api/health` endpoint checks PostgreSQL readiness.

## Local verification

Run from the repository root:

```sh
dotnet test backend/Ahaarly.Api.Tests/Ahaarly.Api.Tests.csproj
python3 backend/tests/test_release_generator.py
npm --prefix backend/tests/e2e install
npx --prefix backend/tests/e2e playwright install chromium
docker build -f backend/Dockerfile -t ahaarly:local .
bash backend/tests/smoke.sh ahaarly:local --playwright
```

- `Ahaarly.Api.Tests` covers requirement-named xUnit unit and in-process HTTP
  integration tests (`PB-01`..`PB-04`, `PB-08`, `PB-09`), including GTIN
  canonicalization, Open Food Facts normalization and rate budget, 30-day cache /
  30-minute failure backoff / 6-hour miss TTL, single-flight coalescing, client
  rate limiting (`429`), and Cloudflare Access RS256 JWT validation.
- `smoke.sh` starts an isolated PostgreSQL 17 instance with no host ports, applies
  the checked-in EF Core migration bundle, runs the Playwright Chromium E2E and
  live container API contract suite against the served site and manifests, checks
  stale fallback, and verifies a `pg_dump` / `pg_restore` round-trip.

## AWS bootstrap

1. Deploy `backend/deploy/aws.yaml` in `ap-southeast-2` with `CAPABILITY_IAM`.
   Use the exact OIDC subject for the GitHub `production` environment. If the
   GitHub OIDC provider already exists, pass its ARN to the stack.
2. Start the Lightsail Linux instance and install Docker with Compose, the AWS CLI,
   and `cloudflared`. Enroll the instance as one Systems Manager managed node
   using the stack's `NodeRoleName`. Update the stack's `ManagedNodeId` parameter
   once the node is online. Keep the public application and database ports closed.
3. Create `/opt/ahaarly/runtime.env` on the VM with mode `0600`. Set strong hex
   values for `CATALOG_APP_PASSWORD` and `CATALOG_MIGRATOR_PASSWORD`. Set
   `CLOUDFLARE_ACCESS_ISSUER` and `CLOUDFLARE_ACCESS_AUDIENCE` when configuring the
   protected admin page, and set `AHAARLY_TELEMETRY_ENDPOINT` plus
   `TELEMETRY_BACKEND_SECRET` to enable 60-second VM/.NET/PostgreSQL heartbeats to the
   Cloudflare Telemetry Worker ([spec 21](../spec/21-observability.md)). The container
   signs in to PostgreSQL with its separate application role. Install the two `backend/deploy/systemd/ahaarly-backup.*`
   units and enable the timer after the first deployment. Restore a backup into
   a separate database before going live.
4. Configure the GitHub `production` environment for `main` and set
   `AHAARLY_DEPLOY_ROLE`, `AHAARLY_ARTIFACT_BUCKET`, `AHAARLY_DEPLOY_DOCUMENT`, and
   `AHAARLY_MANAGED_NODE` from the stack outputs and managed-node ID. Run **Release**
   from `main` with a pushed version tag. The workflow publishes the backend image
   to the repository's GitHub Container Registry package and pulls it by digest
   with the workflow token. The existing private S3 bucket and Systems Manager
   document transfer the image to Lightsail.

The release backs up the catalog before applying the schema migration. The API
rolls out and passes its readiness check before the workflow switches the live
static site and updater manifests. On the first staged rollout, the workflow
copies the active site from the previous API container so it stays live until
publication. Keep migrations compatible with the preceding API so a failed
readiness check can restore that image. A destructive schema change needs a
reviewed database restore procedure.

## Cloudflare and release cutover

1. While GitHub Releases and Pages remain active, tag and publish a signed transition
   APK from the updater-only change (`e78b8dc`) with the existing release key. It accepts
   same-domain `/downloads/` URLs. Verify a device running the current release can install
   it and keep its data. The build with mandatory sign-in should be offered after the
   public API is reachable.
2. Deploy the backend and test the origin through a temporary Cloudflare Tunnel hostname.
   Verify readiness, manifests, the mirrored transition APK's size and SHA-256, and
   Cloudflare Access on `/admin`. Restore a PostgreSQL backup into a separate database.
3. Before changing the GoDaddy nameservers, import and compare the DNS records in
   Cloudflare. Preserve email, domain verification and other sites' records. GoDaddy
   remains the registrar. Route the production hostname to the tunnel at
   `http://127.0.0.1:8080` and verify `/`, `/latest.json`, the APK, and `/api/health`.
4. Verify Google sign-in on a phone running the new signed build, including a returning
   account, then check barcode lookup, Drive backup/restore, and an in-app update from
   the transition APK. Keep Pages and the transition APK available until these checks
   pass. Repo visibility can then change independently.

The Tunnel and public DNS setup use Cloudflare's controls. GitHub deploy jobs
use OIDC and publish builds through AWS; keep production runtime credentials and
the tunnel token on the origin.
