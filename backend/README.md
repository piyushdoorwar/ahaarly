# Ahaarly backend

The [backend specification](../spec/18-packaged-food-backend.md) defines the API,
database, and release cutover. The ASP.NET Core application serves the existing
`site/` files at `/` and the authenticated barcode API under `/api/v1`.
The public `GET /api/health` endpoint checks PostgreSQL readiness.

## Local verification

Run from the repository root:

```sh
dotnet test backend/Ahaarly.Api.Tests/Ahaarly.Api.Tests.csproj
python3 .github/scripts/test_release_generator.py
npm --prefix backend/tests/e2e install
npx --prefix backend/tests/e2e playwright install chromium
docker build -f backend/Dockerfile -t ahaarly:local .
bash backend/tests/smoke.sh ahaarly:local --playwright
```

- The xUnit suite covers barcode validation, signed-in lookups, Cloudflare Access
  assertion validation, catalog forms, review, and MCP tools.
- The smoke suite applies the catalog migration to an isolated PostgreSQL 17 database
  with a legacy cache fixture. It then checks the running API and site in Chromium and
  verifies a `pg_dump` / `pg_restore` round-trip.

## Authenticated API limits (PB-10)

All authenticated phone endpoints share one fixed minute bucket per verified account,
across sessions and IP addresses. The old lookup-only IP bucket is replaced. Sign-in
retains its independent IP bucket. Environment settings (restart to apply):

| Setting | Default | Purpose |
|---|---:|---|
| `RateLimits__AccountPerMinute` | 60 | All authenticated app requests |
| `RateLimits__SignInPerMinute` | 20 | Google sign-in per IP |
| `RateLimits__AiPerMinute` | 20 | Reserved for future hosted AI |

Limits must be in 1–10000. Rejections return 429, `rate_limited`, `Retry-After` seconds
and `Cache-Control: no-store`. The catalog's separate daily quota returns
`daily_draft_limit`. The minute buckets are process-local, reset on restart;
use shared enforcement before deploying multiple replicas.

## Account capacity (GA-09–11)

Set `Accounts__Cap` (default 500, range 0–100000) in the API environment and restart
the origin to change capacity. Existing accounts remain admitted even if the cap is
reduced. Disabled accounts do not consume capacity. New accounts at capacity are
waitlisted without sessions. Sign-in and a one-minute reconciliation worker promote
the oldest waiting accounts into available slots. The protected /admin overview
shows the cap, admitted count and queue length; Admit next N also respects the cap.
The migration adds a nullable waitlist timestamp and index, preserving existing users.
Do not roll it back while waiting accounts exist. No email or push notification.

## Catalog admin and MCP

Open `/admin/catalog` and select **Add product**. A manual save publishes the product
immediately. Open **Review queue** to create a draft, save an edit, delete an individual
draft, or approve a revision. Android label contributions enter this queue. An edit
creates a new pending ID so an earlier review cannot approve a newer revision.

The MCP tools at `/admin/mcp` search and read approved products and pending drafts.
`add_product`, `update_product`, and `retire_product` stage changes for approval.
Use `update_draft` to correct a pending draft, then `approve_draft` with its new ID
to publish the reviewed revision. `delete_draft` withdraws the operator's own MCP drafts.
Submission uses `POST /api/v1/catalog/drafts`. Browser approval uses
`POST /admin/review/{barcode}/approve/{draftId}`.

Cover `/admin` and its descendants with the same Cloudflare Access application and
limit access to the operator's Google email. In the GitHub `production` environment,
set the secret `AHAARLY_ADMIN_ALLOWED_EMAILS` (comma-separated, no spaces) and the
variables `AHAARLY_ACCESS_ISSUER` (`https://<team>.cloudflareaccess.com`) and
`AHAARLY_ACCESS_AUDIENCE` (the application's AUD tag). The API deploy checks and
delivers them with the release (PB-07); any left unset keeps its `runtime.env` value
(`CLOUDFLARE_ACCESS_ISSUER`, `CLOUDFLARE_ACCESS_AUDIENCE`,
`AHAARLY_ADMIN_ALLOWED_EMAILS`). Enable Managed OAuth on the existing
Access application for compatible MCP clients. The origin validates the signed
`Cf-Access-Jwt-Assertion` on each request.

Android uses the signed-in catalog capability to show **Add products**. Operators
in the admin allowlist can seed immediately. Set `AHAARLY_CATALOG_SEEDER_EMAILS` in
`runtime.env` to invite other verified Google accounts (comma-separated). Seeding
sends products to the review queue and leaves the contributor's My Foods library alone.

For a client that supports custom service headers, add a narrowly scoped Access Service
Auth policy and configure `AHAARLY_MCP_SERVICE_CLIENT_ID` and
`AHAARLY_MCP_SERVICE_OPERATOR_EMAIL`. The signed service identity can use only the MCP
route and maps to the allowlisted email in the audit log.
[Cloudflare Access Managed OAuth](https://developers.cloudflare.com/cloudflare-one/access-controls/applications/http-apps/managed-oauth/)

`DatabaseSchemas` drops the old `products` cache, creates the reviewed catalog empty in
the `catalog` schema, and moves `users` and `user_sessions` to `identity.users` and
`identity.sessions` with their data (PB-13..PB-16). It also grants `catalog_app` table
rights in the new schemas, since `database.sh` runs only on a new volume. Any rollback to
the previous API needs a database restore from the pre-migration backup. Older installed
apps get a catalog miss and can still use My Foods.

New rows get UUIDv7 IDs and `CreatedAt`/`CreatedBy`/`UpdatedAt`/`UpdatedBy`, set by
`CatalogDb` on save. The actor is the operator email for `/admin` and MCP, `app` for phone
requests and `system` otherwise; it is never an account ID.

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
   protected admin page. Set the GitHub Actions secret `TELEMETRY_BACKEND_SECRET` to
   match the Cloudflare Worker secret. The API release provisions the heartbeat
   configuration ([spec 21](../spec/21-observability.md)). The container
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
