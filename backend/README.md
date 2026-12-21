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

Open **Hosted AI users** in `/admin` to search accounts by email and review their current
credit balance, 30-day usage and call counts, last payment date, and hosted-AI access
block. The page shows usage metadata only, not conversation content.

The MCP tools at `/admin/mcp` search and read approved products and pending drafts.
`add_product`, `update_product`, and `retire_product` stage changes for approval.
Use `update_draft` to correct a pending draft, then `approve_draft` with its new ID
to publish the reviewed revision. `delete_draft` withdraws the operator's own MCP drafts.
Submission uses `POST /api/v1/catalog/drafts`. Browser approval uses
`POST /admin/review/{barcode}/approve/{draftId}`.

Cover `/admin` and its descendants with the same Cloudflare Access application and
limit access to the operator's emails, using the Cloudflare login method restricted to account members. In the GitHub `production` environment,
set the secret `AHAARLY_ADMIN_ALLOWED_EMAILS` (comma-separated, no spaces) and the
variables `AHAARLY_ACCESS_ISSUER` (`https://<team>.cloudflareaccess.com`) and
`AHAARLY_ACCESS_AUDIENCE` (the application's AUD tag). The API deploy checks and
delivers them with the release (PB-07); any left unset keeps its `runtime.env` value
(`CLOUDFLARE_ACCESS_ISSUER`, `CLOUDFLARE_ACCESS_AUDIENCE`,
`AHAARLY_ADMIN_ALLOWED_EMAILS`). For **Check with AI** (spec 35), also set the secret
`AHAARLY_ADMIN_AI_KEY_ENCRYPTION_KEY` to 32 random bytes in base64
(`openssl rand -base64 32`); it seals each operator's own Anthropic key and is never in
the repo or the database. Losing or changing it means operators save their keys again.
`runtime.env` may set `AHAARLY_ADMIN_AI_DEFAULT_MODEL` and `AHAARLY_ADMIN_AI_DAILY_CHECKS`
(default 50). Enable Managed OAuth on the existing
Access application for compatible MCP clients. The origin validates the signed
`Cf-Access-Jwt-Assertion` on each request.

For **Hosted AI** (spec 24), configure two independent, stable 32-byte base64 secrets
in the GitHub `production` environment (or the VM's `runtime.env`):
`AHAARLY_HOSTED_AI_KEY_ENCRYPTION_KEY` for AES-GCM key sealing and
`AHAARLY_HOSTED_AI_VOUCHER_PEPPER` for voucher hashes. Generate each separately
with `openssl rand -base64 32`. Never commit either value. Do not rotate the voucher
pepper casually: existing voucher hashes would no longer match, and replacing the
encryption secret requires saving the hosted key again. The API deploy carries them
through the existing private admin configuration path; unset inputs keep the VM
configuration. After deployment, open `/admin/settings/hosted-ai` and verify/save the
production Anthropic key there, not in CI secrets. Set the dedicated Anthropic
workspace's monthly spend limit in the Anthropic Console (HA-32) and record the
workspace and limit in the project decisions without any credentials.

**Play Integrity** (spec 42, log-only) is optional and reports `not_configured` until both values
exist. In the Google Cloud project linked to the app in Play Console (Play Console > App integrity),
enable the Play Integrity API, create a service account, and create a JSON key for it. Store the
whole key file as the repository secret `AHAARLY_PLAY_INTEGRITY_SERVICE_ACCOUNT_JSON`
(`gh secret set AHAARLY_PLAY_INTEGRITY_SERVICE_ACCOUNT_JSON < key.json`, then delete the local
file) and the project number (digits only) as the repository variable
`AHAARLY_PLAY_INTEGRITY_CLOUD_PROJECT_NUMBER` (`gh variable set ...`). The API deploy checks
both, compacts the key to one line and delivers them with the release as
`PlayIntegrity:ServiceAccountJson` and `PlayIntegrity:CloudProjectNumber` (PB-07); unset values
write nothing. Never commit or paste the key anywhere else. `/admin/settings/hosted-ai/integrity`
then shows **Logging**, the service account name, decode counts, Google errors and the
versioned mode, budgets and token waits. Nothing is blocked, limited or charged on a verdict.

**Play Billing** (spec 43, credit packs) is optional and reports `not_configured` until the
billing key and the billing secret exist; follow operator checklist B1..B13. Store the
`ahaarly-play-billing` service account's whole key file as the repository secret
`AHAARLY_PLAY_BILLING_SERVICE_ACCOUNT_JSON`, 32 random bytes (`openssl rand -base64 32`, generated
once and never regenerated after the first purchase) as the repository secret
`AHAARLY_PLAY_BILLING_SECRET`, and the Pub/Sub push subscription's service account email as the
repository variable `AHAARLY_PLAY_BILLING_RTDN_PUSH_EMAIL`. The API deploy checks all three and
delivers them as `PlayBilling:ServiceAccountJson`, `PlayBilling:Secret` and
`PlayBilling:RtdnPushEmail` (BL-05, BL-46); unset values write nothing and releases never fail
on them (RL-07a). The push subscription posts to `https://ahaarly.com/api/play/rtdn` with that
URL as the token audience (`PlayBilling:RtdnAudience` overrides it). Nothing is sold until
`/admin/settings/hosted-ai/billing` sets **Sell credit packs** to `testers` or `on` with a reason.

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

## PB-11a isolated capacity harness

Use a disposable local PostgreSQL 17 instance with trust authentication on loopback only. The harness accepts a port, never a connection string or an external base URL. Example (do not use a production database or production credentials):

```sh
docker run --rm -d --name ahaarly-capacity-pg -e POSTGRES_HOST_AUTH_METHOD=trust -p 127.0.0.1:55432:5432 postgres:17-alpine
# Wait for pg_isready before running.
AHAARLY_TEST_POSTGRES_PORT=55432 AHAARLY_CAPACITY_CLIENTS=4 AHAARLY_CAPACITY_REQUESTS=12 \
  AHAARLY_CAPACITY_REPORT=/tmp/ahaarly-capacity.json \
  dotnet test backend/Ahaarly.Api.Tests/Ahaarly.Api.Tests.csproj --filter FullyQualifiedName~PB_11a_mixed_catalog_session_capacity --logger 'console;verbosity=detailed'
docker stop ahaarly-capacity-pg
```

The test creates a random database, seeds one invented catalog product, uses a loopback Kestrel origin and synthetic signed Google tokens, and runs cold-origin and warm-origin mixed sign-in, hit, miss and session/profile GET requests. It reports nearest-rank p50/p95 by operation, throughput, error counts (expected misses are not errors), 429s and Retry-After correctness, process CPU/working set/managed heap, and sampled PostgreSQL connections, activity and lock waits. Default CI is a correctness smoke, not a capacity certification. No external Google/Anthropic calls, live accounts, catalog or deployment. Report contains only aggregate synthetic measurements.

Before a capacity experiment, choose settings: `AHAARLY_CAPACITY_CLIENTS` (1–128, default 4), `REQUESTS` per client (8–2000, default 12), `ACCOUNT_LIMIT` (default 60), `SIGNIN_LIMIT` (default 10000; raised to isolate raw capacity), `P95_MS` (default 2000), `ERROR_PERCENT` and `THROTTLE_PERCENT` (both default 0), and `MIN_RPS` (default 0, must set a meaningful target for a real experiment), all with the same prefix. The workload is closed-loop, not a fixed arrival-rate generator. Set `AHAARLY_CAPACITY_CATALOG_ROWS` (1–40001, default 1) to vary the synthetic catalog size; additional rows reuse the existing PostgreSQL discovery fixture generator, and hits are distributed deterministically across them. Repeat with production rate limits and representative sizes. Optional `AHAARLY_CAPACITY_BACKUP=1` requires local PostgreSQL-compatible pg_dump in PATH and adds a real disposable backup overlap phase; a phase with no overlapping requests fails. Never use real production data. Run on an isolated matching VM with a separately collected VM CPU/burst-credit, disk, memory and PostgreSQL wait-duration baseline, and record the settings, samples, observed throughput, p95 and headroom in decisions.md before changing the account cap or VM. Deployment overlap, representative sustained workload measurements, actual VM evidence and future stubbed AI streams remain release-gate work.

### PB-11a sustained profile (v2)

Set AHAARLY_CAPACITY_SECONDS (0 preserves fixed-request smoke; 1–1200 seconds per timed stage), RAMP (1–8 strictly increasing comma-separated concurrency stages ending at CLIENTS; defaults to CLIENTS), TIMED_REQUEST_CAP (8–10000 per client per stage, default 2000), and PACE_MS (0–5000 delay after each timed request). Each stage has a fixed closed-loop concurrency, not fixed offered RPS. Hitting the request budget before duration or failing to observe at least eight requests per client is a failed stage, not evidence of sustained throughput. MIN_RPS now means successful expected responses per second (valid misses count; throttles/errors do not). Set meaningful real-experiment targets and choose a cap/pacing combination in advance. Account/sign-in rate limits are cumulative across phases; optionally raise them explicitly for isolated raw-capacity tests, then repeat with production limits. The report includes aggregate successful RPS, phase comparisons and validated response semantics: canonical barcode/product/version/kcal, expected miss code, matching synthetic account ID/email and usable session.

BACKUP=1 starts a real pg_dump during traffic, verifies successful exit and custom archive header, and counts requests whose measured intervals overlap the dump process. In CI only, AHAARLY_CAPACITY_PG_CONTAINER selects the disposable PostgreSQL service container (64 hex ID) for a matching pg_dump version; otherwise use a local compatible pg_dump. This is process-overlap evidence, not a measurement of database I/O duration or verification of archive restore (the separate restore smoke covers restore). HANDOVER=1 requires timed mode and starts a second loopback Kestrel origin on the same disposable database after traffic begins. After readiness, each client carries its old bearer token to the new origin for an identity-checked profile GET before later sign-ins. Require all clients to carry their session successfully. This models a narrow in-process origin handover, not a container/image rollout, migration, external load balancer, or production failover. Both origin and traffic generator share testhost resources; no deployment against real infrastructure. The fixed CI smoke and 5-second synthetic ramp/overlap smoke produce separate aggregate JSON artifacts. Actual VM-equivalent sustained workload, production-like rollout and VM-level telemetry remain required for the PB-11 release gate.
