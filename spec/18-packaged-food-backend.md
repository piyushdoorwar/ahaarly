# 18 Packaged food backend and hosting

Status: Approved (Built and live: the backend API, PostgreSQL schema, container stack, transition updater `UP-08`, CI/CD `PB-01`..`PB-05`, the Lightsail VM, Cloudflare Tunnel, domain cutover and AWS publishing `PB-06`..`PB-09`, and the per-account rate limits `PB-10`. Not complete: load test `PB-11` and live Grafana alerts `PB-12` before M11; VM memory alert definition implemented, hosted proxy rules depend on spec 24 and PB-11)

## Product lookup

> Superseded by [spec 27](27-shared-food-catalog.md) (Approved): Ahaarly stops using
> Open Food Facts, and the server serves only its own reviewed catalog.
> PB-01..PB-04 stay as written until that code ships.

- PB-01 `GET /api/v1/products/{barcode}` requires a valid signed-in Ahaarly
  session (`Authorization: Bearer <token>`, [spec 19](19-google-auth.md); `401`
  when unauthenticated or revoked, `403` when disabled). It accepts a valid
  GTIN-8, GTIN-12, GTIN-13 or GTIN-14, using the check digit and a canonical
  14-digit text key that preserves leading zeroes. Invalid input returns `400`.
  An authoritative upstream miss returns `404`. Unavailable data returns `503`
  when there is no saved product. Rate-limited clients receive `429`. *(test)*
- PB-02 The response includes available product identity, quantity, ingredients,
  per-100-unit nutrients, source attribution, last successful check, and stale status.
  Unknown values stay absent. Products are fetched without an AI call. The product
  catalog table contains public product data and does not store meal history; user
  accounts and sessions follow [spec 19](19-google-auth.md). *(test)*
- PB-03 Store the normalized public product data in PostgreSQL. Recheck a product on
  the next request once 30 days have passed. A refresh failure preserves the last
  successful record and backs off for 30 minutes. Cache upstream misses for six
  hours. Concurrent requests for the same barcode share the upstream refresh, and
  the first deployment limits upstream lookups across the single API process.
  Open Food Facts receives the product code and Ahaarly User-Agent. *(test)*
- PB-04 A public health endpoint returns service readiness, including database access,
  without returning configuration. The admin surface is read-only and protected by
  Cloudflare Access. It reports aggregate lookup outcomes, recent request latency,
  and aggregate user and session counts ([spec 19](19-google-auth.md)). Continuous
  backend, VM, PostgreSQL, and Android telemetry follows [spec 21](21-observability.md).
  Android barcode capture and search UX follow [spec 20](20-barcode-lookup.md). *(test)*

## Code and deployment

- PB-05 Use .NET 10 Minimal APIs in `backend/` and organize each feature using
  Request, Endpoint, and Response (REPR). EF Core with Npgsql owns schema changes
  via committed code-first migrations. Use a PostgreSQL container for development
  and CI. Apply the migration bundle once during production deployment. Automated
  checks cover unit and in-process HTTP integration tests (`dotnet test`), migrated
  container and API contract verification (`backend/tests/smoke.sh`), and headless
  Playwright browser checks against the served site, release manifests, and APK
  download routes. *(test)*
- PB-06 The production origin runs on one AWS Lightsail Linux VM in `ap-southeast-2`.
  One application container serves the website and API. PostgreSQL has its own
  private internal container network and persistent volume. PostgreSQL has no
  published host port or public network route. Only the application, migration,
  and backup jobs join that network. Cloudflare terminates public HTTPS, applies
  its WAF rules, and forwards requests over Tunnel to the app listener on host
  loopback. The instance firewall has no public application or database listeners.
  Back up PostgreSQL off the host, and verify a restore before the DNS cutover.
- PB-07 One GitHub Actions release run builds and tests the backend image, pushes
  it to GitHub Container Registry, and pulls it by digest for deployment. The
  production-environment-scoped GitHub OIDC role sends versioned bundles through
  private S3 and AWS Systems Manager. The release graph backs up and migrates
  PostgreSQL, deploys and checks the API, then switches the site and update manifests.
  Keep a previously healthy API image for rollback. Database credentials live on the
  VM. The API deploy provisions the backend telemetry secret from GitHub Actions
  (OB-03), and also the `/admin` settings when they are set in the `production`
  environment (values are read back exactly, including a trailing `=` of base64, so a 32-byte
  key stays 44 characters; a test fails if the deploy script trims it): the
  `AHAARLY_ADMIN_ALLOWED_EMAILS` secret (SC-11) and the
  `AHAARLY_ACCESS_ISSUER` and `AHAARLY_ACCESS_AUDIENCE` variables, plus the
  `AHAARLY_ADMIN_AI_KEY_ENCRYPTION_KEY` secret (spec 35 AV-01: 32 random bytes, base64,
  for example `openssl rand -base64 32`). The runner checks
  their format and never prints them. They are stored with the release on the VM
  (mode `0600`), so a rollback keeps the settings it was deployed with, and they take
  precedence over `runtime.env`. A setting left unset in GitHub keeps the VM's value.
  The initial role and node registration are one-time AWS bootstrap steps.
- PB-08 Public traffic uses `https://ahaarly.piyushdoorwar.com`. Transfer DNS control
  for `piyushdoorwar.com` from GoDaddy nameservers to Cloudflare (importing and
  verifying all existing DNS records first; GoDaddy remains the registrar), route
  `ahaarly.piyushdoorwar.com` to the Lightsail Cloudflare Tunnel (`127.0.0.1:8080`),
  enable Cloudflare-managed WAF rules, and protect `/admin` with Cloudflare Access.
  The existing website is served at `/`, the authenticated app and catalog API under
  `/api`, signed release assets under `/downloads`, and the operator metrics under
  `/admin`. Keep the existing site assets and design. The shared origin allows future
  browser sign-in to use same-origin cookies. Production DNS moves after release and
  preflight. *(test)*
- PB-09 Publish signed APKs and the release manifests from GitHub Actions to the AWS
  origin (`ahaarly-deployment` CloudFormation stack is active in `ap-southeast-2`;
  provision the Lightsail Ubuntu 24.04 VM, enroll its SSM `mi-...` node ID in the
  stack, set `/opt/ahaarly/runtime.env` and the backup timer, and configure the
  GitHub `production` environment variables). Keep public downloads independent of
  GitHub repository visibility. Before pushing and cutting over DNS, update the
  hosting, Google Sign-In, and barcode lookup disclosures in `RL-16`,
  `SU-01`..`SU-07`, `site/privacy/index.html`, and `PrivacyActivity` (`HC-02`,
  `GA-07`). Publish a transition APK while GitHub Pages remains active if upgrading
  existing installs, verify `/`, `/latest.json`, `/downloads/*.apk`, Google Sign-In,
  and barcode lookup over Cloudflare -> AWS, and only then retire GitHub Pages or
  change repository visibility. *(test)*
- PB-09a **Approved, scheduled later.** Reconcile the live private deployment bucket with
  [the deployment template](../backend/deploy/aws.yaml). The review found live expiry
  for current deployment bundles at 7 days and database backups at 30 days. The template
  also declares versioning and expiry for noncurrent objects. Confirm the live settings
  again before applying the intended versioning and lifecycle rules. Verify both current
  and noncurrent expiry, measure retained storage, and restore an older database backup
  into an isolated database to confirm it is usable. Preserve bucket access controls and
  encryption.

## Catalog sourcing (draft)

Status: Replaced by [spec 27 Shared food catalog](27-shared-food-catalog.md) (2026-12-09):
Ahaarly uses no outside product database and builds its own catalog from label photos and
cited web pages. Kept below for the reasoning. Today the catalog fetches one barcode at a time from the Open Food Facts API
and keeps what it found (PB-03).

Constraints known so far:

- The full Open Food Facts download is about 16 GB, which is too much to keep whole on the
  current Lightsail VM. Open Food Facts publishes a nightly full export (MongoDB dump,
  JSONL, and a simplified Parquet export) and daily change files for the last 14 days;
  change files do not report deleted products. The data is under ODbL, so a catalog built
  from it must stay open with attribution; individual contents are under DbCL.
- The Open Food Facts live API is rate-limited per client, which will not scale with
  many users if every miss goes upstream.
- No single source covers everything. Indian packaged foods are thinly covered by open
  sources, and the first market is India.
- USDA FoodData Central branded foods are public domain (CC0), mostly US products, about
  3 GB unzipped per release, published twice a year.
- Commercial APIs (Nutritionix, FatSecret, Edamam) charge per call and often restrict
  storing results; terms must be checked before any use.

Options under consideration:

- CS-O1 Import a filtered subset of open data into PostgreSQL: only products with a
  barcode and nutrition, possibly only selected countries, refreshed from the daily change
  files. Lookups become local database reads.
- CS-O2 Fan out on a miss: try sources in priority order at request time and keep what
  each source allows.
- CS-O3 A background collation job that gathers several sources, merges fields by a rule
  (source priority, freshness, completeness), and records the source of every field.
- CS-O4 Community products: a food saved from a label photo after a miss is offered, with
  the user's opt-in and product data only, to Ahaarly's catalog as unverified, reviewed
  before other users see it, and optionally contributed to Open Food Facts (PL-Q17).
- CS-O5 Product images: show a front-of-pack thumbnail from Open Food Facts (CC BY-SA)
  with attribution.

Inputs that will decide it: barcode miss counts by source (OB-L5), the VM's disk budget,
and the Open Food Facts rate limits at the expected number of users.

## Database layout

Status: Built 2026-12-10 (PB-13..PB-16, server and Android record IDs).

- PB-13 **Schemas group tables by area.** PostgreSQL tables live in a schema named for their
  area, in the singular, with plural table names:
  - `catalog.products`: the current approved row per product (SC-13).
  - `catalog.revisions`: every approved version of a product, for `/admin` history only.
  - `catalog.drafts`: pending and resolved proposals (SC-07, SC-12, SC-26).
  - `catalog.audit_entries`: who did what, with the reason and the values before and
    after (SC-12, SC-26). Row metadata (PB-15) cannot replace it: it keeps only the last
    writer, not the change.
  - `catalog.draft_quotas`: one counter per account and UTC day for the daily draft limit
    (SC-09). It cannot be derived from `catalog.drafts`, because reviewing a draft clears
    its account ID (SC-10).
  - `identity.users` and `identity.sessions` (GA-02). `user` is a reserved word in
    PostgreSQL, so the schema is `identity`.
  The migration that creates a schema also grants the application role the same table
  rights it has in `public`, because the database init script runs only on a new volume.
  Nothing new goes in `public`. *(test: the migrated model maps every table to these
  names)*
- PB-14 **Record IDs are UUIDv7.** Every new primary key that is a UUID is a version 7 UUID,
  created in application code (PostgreSQL 17 has no generator). `catalog.products` is keyed
  by its own `Id`; `Barcode` is a separate canonical GTIN column, unique when present and
  nullable so a product without a barcode can be stored later (SC-Q3). Every entry path
  (SC-07, SC-22, SC-25) still requires a barcode today. `catalog.revisions` is keyed by
  product `Id` and `Version`; `catalog.draft_quotas` by account and day. IDs that already
  exist keep their value. Values that must not reveal when they were made stay random v4:
  the anonymous telemetry install ID (OB-02), sync nonces, and session tokens (which are
  not UUIDs). Code never reads a time or an order from an ID. *(test)*
- PB-15 **Every table carries row metadata.** `CreatedAt`, `CreatedBy`, `UpdatedAt` and
  `UpdatedBy` are set by the database context on every save, never by the caller, so no
  write path can forget them. A row's first save sets all four; later saves set the
  `Updated` pair. The actor is the operator's email (lower case) for `/admin` and MCP
  requests, `app` for anything a signed-in phone request causes (sign-in, profile, drafts),
  and `system` for anything else. An account ID or a user's email is never an actor, so
  SC-10 holds. Bulk statements that bypass the context set the same columns in their SQL,
  except the served mark a public lookup sets (SC-23), which is not a change to the
  product and leaves its metadata alone. The minimal account deletion record (GA-L3,
  GA-L7) is the privacy exception: it has domain dates and no actor columns; the user
  link is cleared on completion and the record is purged after 90 days.
  `CreatedAt` replaces the older per-table creation and audit timestamps; domain times
  such as `LastSeenAt`, `ReviewedAt` and `ExpiresAt` stay. A product's `UpdatedAt` is the
  time of its current version (SC-14), since only a version change saves the row. *(test)*
- PB-16 Existing `public.users` and `public.user_sessions` rows move to `identity` with their
  IDs and data unchanged; their metadata is filled from `CreatedAt` and `LastSeenAt` with
  actor `system`. The release backup (PB-07) runs before this migration as for any other.

## AI improvement service and storage (foundation partial)

RSI-08..10 ([spec 33](33-ai-continuous-improvement.md)) adds logical background service and proposed learning schema: candidates, evaluations, revisions, audit_entries, job_checkpoints. PB-13..15 UUID/metadata, separate audit, draft-only worker privileges, operator approval, retention, concurrency and transaction tests. Existing deployment/database initially; service credentials, bounded idempotent jobs and kill switch. No user-linked meal/chat/health store, private backup access or catalog/auth API change. New planned slice, not built PB-13..16 migration.

RSI-22..26 evaluates optional provider-neutral retain/recall/reflect in the background worker. PostgreSQL learning tables remain authoritative; baseline structured retrieval first. Hindsight is an isolated synthetic/non-personal PoC with separate credentials, budgets, retention/invalidation/rebuild tests and no production data access. Adoption/deployment requires separate approval; no new schema/provider dependency is mandated. See [spec 33](33-ai-continuous-improvement.md).

## Capacity and per-user limits (PL-Q11)

- PB-10 Every authenticated endpoint is rate-limited per account, in addition to the per-IP
  limits on sign-in (GA-01): a general limit (starting value 60 requests a minute) and a
  tighter one for the AI proxy (starting value 20 requests a minute), plus the daily AI
  cap of HA-14. Limits live in configuration, not code. Above a limit the API returns
  `429` with a `Retry-After` header and a reason (`rate_limited` or `daily_ai_cap`); the
  app shows a plain message saying when to try again, and keeps the draft (DC-17). The
  starting values are tuned by PB-11. The general fixed-window bucket is shared by
  all valid app sessions for the same account, independent of IP and endpoint;
  anonymous, invalid, revoked and disabled sessions do not consume it. It replaces
  the old lookup-only IP bucket; sign-in keeps its separate per-IP limit. Reject
  before endpoint execution and before activity writes. Return a positive delta
  in seconds in Retry-After. Buckets are in memory on the single API instance and
  reset on restart; revisit distributed enforcement if scaled horizontally.
  The existing catalog daily quota is separate. AI proxy limits and its daily cap
  take effect when spec 24 is implemented. *(test)*
- PB-11 Before the production release (M11), load-test the API on the production VM
  size: the AI proxy with streamed responses from a stub that delays like Anthropic (many
  open streams, little CPU), catalog lookups, and sign-ins. Record the number of
  concurrent users and open streams it holds at acceptable latency and memory, in
  `decisions.md`. Resize the Lightsail VM, or set the limits lower, if the result is below
  the closed-test peak with headroom. Never load-test against Anthropic's real API.
- PB-11a **Approved, scheduled later, before the PB-11 release gate.** Start with the
  shipped catalog and account endpoints on an isolated VM matching production (2 vCPU,
  2 GB RAM, 60 GB storage, Sydney). Test catalog hits and misses on a cold and warm service,
  Google sign-in and session/profile requests, and overlap with backup or deployment.
  Set latency and error targets before the run. Record sustained requests per second and
  concurrent clients at those targets, with p50/p95 latency, errors and rate limits, VM
  memory and CPU burst headroom, and PostgreSQL connections and lock waits. Add the AI
  proxy scenario with a stub when that path exists. Use these results to decide whether
  to tune, resize or raise the account cap. Keep the current VM size until that evidence
  supports changing it.
- PB-12 Before production, add Grafana alerts (OB-L6) for VM memory above 85% for 10
  minutes, AI proxy error rate above 5% for 10 minutes, and AI proxy time to first byte
  above a threshold set from PB-11. VM memory rule definition implemented with a recent
  production heartbeat and ten-minute pending period; CI/live activation pending. Proxy
  rules remain unavailable until spec 24 telemetry and PB-11 latency baseline exist.

## Edge observability, after cutover

Status: PB-L1 lands before the open beta (M10c); PB-L2 waits until after production (M11),
unless the beta shows it is needed (PL-Q14).

- PB-L1 Enable Cloudflare Tunnel Health Alerts (free Zero Trust notification; setup and
  operator email delivery verification documented in telemetry/README.md, live acceptance pending) so
  tunnel disconnects or degraded status send an operator alert, and use Cloudflare
  Edge Analytics alongside `/admin` (`PB-04`), `/api/health`, and the Cloudflare
  telemetry Worker + Grafana Cloud dashboards ([spec 21](21-observability.md)) for
  request volume, status codes, WAF blocks, VM/.NET/PostgreSQL health, and catalog
  lookup latency.
- PB-L2 Optional edge request logs use Cloudflare Logpush (`HTTP requests` dataset,
  within the Free plan's 25 GB monthly allowance) delivered to a dedicated `logs/`
  prefix in private S3 (or Cloudflare R2 free tier) with a 7-to-14-day lifecycle
  expiration. Exclude `Authorization`, cookies, session or ID tokens, and request
  or response bodies (`CL-15`, `GA-01`), and keep barcode lookups unlinked to user
  accounts (`RL-16`).

RSI-08/10: isolated, unregistered LearningDraftDb maps candidates and draft-created
audit entries to the learning schema and enforces immutable append-only draft
receipts, UUIDv7, metadata and unique fingerprints. SQLite integration tests
exercise the relational contract. Production PostgreSQL migrations and separate
least-privilege credentials, remaining tables, retention, evaluation and the
RSI-09 worker are not deployed or enabled. Existing catalog and identity model
and service registration remain unchanged.

### PB-11a capacity harness implementation slice

Added an isolated mixed HTTP capacity smoke harness with configurable concurrency/request count and predeclared p95, throughput, error and throttling targets; synthetic Google tokens, catalog hit/miss and authenticated session/profile GET, cold-origin and warm-origin phases, optional local pg_dump overlap, aggregate JSON output, process resource and PostgreSQL connection/activity/lock-wait sampling. CI runs a bounded correctness smoke and uploads the report. No production traffic, real Google/Anthropic calls or VM/account-cap change. The one-row fixture, runner/testhost resource sampling and cold-origin semantics are not production-equivalent measurements. Representative sustained VM-size tests, deployment overlap, VM CPU burst/disk/memory telemetry and PB-11 release decision remain pending. See backend/README.md for the isolated runbook and limitations.

Follow-up: the isolated seed size is configurable up to 40,001 synthetic catalog products using the existing PostgreSQL discovery seed; lookup hits are distributed deterministically. Default remains one product. Real representative-load measurements remain pending.

PB-11a sustained harness v2: configurable closed-loop timed ramp stages with explicit bounded request budget and pacing, semantic response validation, successful RPS targets, guaranteed initial resource sample, real disposable pg_dump process overlap with archive header validation, and in-process replacement origin readiness/session carryover while traffic runs. JSON compares overlap phases against same-concurrency/same-duration warm baseline. CI adds a bounded five-second-per-stage synthetic smoke with 1,001 invented products, matching PostgreSQL service client and no production credentials/traffic. Deployment handover is a simulation, not a production image rollout. VM-equivalent sustained measurement, actual rollout/backup restore capacity evidence, infrastructure CPU credits/memory/disk/wait-duration, future AI stubs and PB-11 release decision remain outstanding. CI pending.

RSI-09/10 / PB-13..15 PostgreSQL isolated migration slice: frozen embedded SQL versions 001 (draft, audit, evaluation, review, revision, checkpoint/control, evidence, monitoring and recall metadata) and 002 (engineering reproduction receipts), explicit maintenance-only migrator with transactional advisory lock, checksum-bound contiguous version history, atomic upgrade, idempotent replay and downgrade/unversioned/mixed-database refusal. Dedicated database naming and absence of other application schemas/tables checked; existing catalog migrations and Program unchanged. Pre-provisioned distinct NOLOGIN worker, reviewer and read-only roles receive explicit table/column grants; no runtime owner/DDL/delete or migration-ledger access, worker cannot create review decisions, reviewer cannot fabricate evaluation/reproduction evidence, read-only cannot mutate. Provisioning login credentials, network/database-instance isolation and verification of inherited/external grants remain operator responsibilities; no production role/database/connection or hosted worker created. Versioned migration ledger carries row metadata; UUID keys supplied by application as UUIDv7. CI adds loopback PostgreSQL tests for fresh/version-1 upgrade, failed DDL rollback, concurrent migration and dedup, control CAS, metadata/receipt and role denial. CI acceptance, full restricted-role end-to-end worker/reviewer execution, production provisioning, backup/restore and physical deployment remain pending.

PB-13–15 / RSI-09/10/13–15: optional isolated PostgreSQL reviewer connection now checks effective restricted privileges before queue/detail/decision handling. Real restricted-login regression verifies reviewer/worker/reader/owner/mixed-role boundaries, concurrent decisions, rollback and inactive revision lineage; CI passed 2026-12-15 (e4f6f8a2). No production credential provisioning, migration or activation.
