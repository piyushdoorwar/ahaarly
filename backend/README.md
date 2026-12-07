# Ahaarly backend

The [backend specification](../spec/18-packaged-food-backend.md) defines the API,
database, and release cutover. The ASP.NET Core application serves the existing
`site/` files at `/` and the public barcode API under `/api`. `GET /api/health`
checks PostgreSQL readiness.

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
   protected admin page. The container signs in to PostgreSQL with its separate
   application role. Install the two `backend/deploy/systemd/ahaarly-backup.*`
   units and enable the timer after the first deployment. Restore a backup into
   a separate database before going live.
4. Configure the GitHub `production` environment for `main` and set
   `AHAARLY_DEPLOY_ROLE`, `AHAARLY_ARTIFACT_BUCKET`, `AHAARLY_DEPLOY_DOCUMENT`, and
   `AHAARLY_MANAGED_NODE` from the stack outputs and managed-node ID. Manually run
   **Deploy Ahaarly to AWS**. After cutover, set the repository variable
   `AHAARLY_AWS_RELEASES=true` to redeploy on successful Android releases.

Deployments update the schema before restarting the app. Keep migrations compatible
with the preceding app release so a failed health check can restore that app image.
For a destructive schema change, plan a reviewed database restore procedure first.

## Cloudflare and release cutover

1. Import and compare the domain's DNS records before changing the GoDaddy
   nameservers. Preserve email, DNS verification, and the other sites' records.
2. Set up Cloudflare Tunnel on Lightsail to reach `http://127.0.0.1:8080`.
   Configure Cloudflare Access on `/admin` and the Cloudflare-managed WAF rules
   for the public hostname. Route the production hostname to the tunnel after
   checking the site, health endpoint, and API on the origin. Use a temporary
   hostname to verify the public Cloudflare route before changing the existing
   site record. GoDaddy remains the registrar.
3. While GitHub Releases are still public, publish a transition APK that accepts
   same-domain `/downloads/` URLs. Allow existing installs to take that update.
   After switching DNS, verify `/`, `/latest.json`, the signed APK, and an
   in-app update with the original signing key. Keep the GitHub Pages fallback
   until these checks pass. Repo visibility can then change independently.

The Tunnel and public DNS setup use Cloudflare's controls. GitHub deploy jobs
use OIDC and publish builds through AWS; keep production runtime credentials and
the tunnel token on the origin.
