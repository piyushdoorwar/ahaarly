# 21 First-party observability and telemetry

Status: Approved (OB-L6 five operational alert definitions and paused group renderer implemented; CI/live activation and PB-L1 notification pending; OB-L11 overview dashboard/query contracts implemented for available metrics; CI/live acceptance and missing source contracts pending; OB-L7 historical Android exit reporting implemented; CI/device/live acceptance pending; OB-L1 account aggregate heartbeat, Worker and dashboards implemented; CI/live acceptance pending; OB-L14 edge country and OB-L15 app-open device metadata and OB-L16 origin APK counts implemented; CI and rollout acceptance pending; OB-L13 dashboard and query contracts implemented (live data source configuration/acceptance pending); OB-L17 dashboard implemented (live setup/acceptance and OB-L1 live acceptance pending; OB-L11 link implemented); spec 33 learning integration planned). Previous status: Built

Ahaarly sends first-party operational metrics, basic app feature usage, non-fatal error
codes, and crash stack traces to a Cloudflare Worker on the shared domain. The Worker
stores structured 90-day time-series events in Cloudflare Workers Analytics Engine and
detailed error/crash records in Cloudflare Workers Logs. Dashboards run in Grafana Cloud
(Free tier) querying Cloudflare's Analytics Engine SQL API, alongside Cloudflare's
built-in Observability Query Builder. No food or drink logs, chat messages, photos,
barcodes, Health Connect values, emails, or API/session keys ever enter telemetry.

## Cloudflare Telemetry Worker

- OB-01 Deploy a Cloudflare Worker (`telemetry/` in the repository, configured with the
  Cloudflare `cf` CLI / `cloudflare.config.ts`) routed on
  `https://ahaarly.com/telemetry/*` ahead of the Lightsail Tunnel route so
  telemetry ingestion stays reachable at Cloudflare's edge even when the Lightsail VM or
  tunnel is unavailable. Enable Workers Observability (`observability.enabled = true`,
  `observability.traces.enabled = true`) with structured JSON logs and bind two Workers
  Analytics Engine datasets (`BACKEND_METRICS` -> `ahaarly_backend` and
  `ANDROID_TELEMETRY` -> `ahaarly_android`, within the Workers Free allowance of 100,000
  data points written/day, 10,000 SQL queries/day, 90-day retention, and 200,000 Workers
  Log events/day). Expose two ingestion routes:
  - `POST /telemetry/v1/android`: public edge endpoint requiring no embedded secret in
    the APK. Enforce `Content-Type: application/json`, body size `<= 32 KB` (`413` when
    larger), per-IP rate limiting (`6` requests/minute per IP; `429` on excess), a daily
    global Android budget (`80,000` points/day via the SQLite-backed `AndroidDailyBudget`
    Durable Object, reserving `20,000`/day for backend metrics; `429` on excess), batch
    cap (`1..25` events per request, at most `5` `error`/`crash` events written per batch),
    in-isolate `console.error` deduplication per unique error/crash signature over a
    5-minute window so Android crashes cannot exhaust the 200,000/day Workers Logs quota,
    allow-listed event categories/names, and secret/PII scrubbing (`OB-07`) before
    writing. Return `202` on accepted batches and `400` on malformed input. A batch with some
    invalid events is accepted: valid events are written and the response lists the rejected
    ones; only a batch with no valid event gets `400`. Error and crash events beyond the
    per-batch cap of five are dropped without a response error. *(test)*
  - `POST /telemetry/v1/backend`: internal ingestion endpoint requiring
    `Authorization: Bearer <TELEMETRY_BACKEND_SECRET>` verified in constant time against
    the Worker secret (matching the GitHub Actions secret of the same name used by
    the production API deploy). Return `401` on missing or invalid credentials, `400` on invalid JSON or
    schema, `503` when the metrics binding is unavailable, and `202` when written. *(test)*
- OB-01a Verify backend telemetry after each production Worker rollout. The December 8,
  2026 deployment dropped `TELEMETRY_BACKEND_SECRET`. The Worker kept running while
  backend heartbeats received `401` and the Grafana panels stopped receiving data.
  1. Deploy with the matching production secret supplied through `cf deploy --secrets-file`.
     Check the active version for `TELEMETRY_BACKEND_SECRET` and `BACKEND_METRICS` by name.
     Keep the secret file outside the checkout and keep its contents out of logs.
  2. Verify `GET /telemetry/health` returns `200`. Check Workers Logs for a `202` on a
     real backend heartbeat after the deployment, then confirm a newer `heartbeat` row
     in `ahaarly_backend` and a new point in the live Grafana dashboard.
  3. If a heartbeat fails or the dataset stays stale after three 60-second intervals,
     check the binding and identify the previous working Worker version. Check
     the panel queries against their schema marker when a field changes, such as
     `catalog_v2` for barcode lookups.
- OB-02 Keep Analytics Engine field positions fixed per dataset so SQL queries in Grafana
  have stable column semantics (`index1 <= 96 bytes`, up to 20 `blobs <= 16 KB` total, up
  to 20 `doubles`):
  - `ahaarly_backend`:
    - `index1`: event kind (`heartbeat` or `server_error`).
    - `blob1`: environment (`production`), `blob2`: backend version/tag, `blob3`: route
      template or subsystem (`system`, `/api/v1/catalog/products/{barcode}`, `/api/v1/auth/google`,
      `/api/v1/me`, `postgres`), `blob4`: status or outcome group,
      `blob5`: exception type, error code, or `catalog_v2` for shared-catalog heartbeats.
    - `double1`..`double20` (on `heartbeat`): `double1` process CPU %, `double2` VM memory
      used %, `double3` `.NET` working set MB, `double4` `.NET` managed GC heap MB,
      `double5` `.NET` Gen 2 GC delta, `double6` `.NET` thread count, `double7` `.NET`
      thread-pool pending work items, `double8` VM disk used %, `double9` PostgreSQL
      readiness (`1` or `0`), `double10` PostgreSQL ping latency ms, `double11` PostgreSQL
      active connections, `double12` PostgreSQL database size MB, `double13` interval HTTP
      request count, `double14` interval HTTP `5xx` count, `double15` interval HTTP `429`
      count and `double16` interval HTTP p95 latency ms. On `catalog_v2` heartbeats,
      `double17` is Ahaarly catalog hits, `double18` misses, `double19` unavailable
      lookups, and `double20` My Foods matches. Grafana uses this marker for the barcode
      panel so earlier heartbeat rows retain their original meaning.
  - `ahaarly_android`:
    - `index1`: anonymous `installId` (UUIDv4, unlinked from Google/Ahaarly user accounts).
    - `blob1`: category (`lifecycle`, `feature`, `health_connect`, `error`, `crash`),
      `blob2`: allow-listed event name, `blob3`: app version, `blob4`: Android SDK integer,
      `blob5`: screen/area (`day_chat`, `my_foods`, `barcode`, `dashboard`, `settings`,
      `backup`, `auth`, `update`), `blob6`: allow-listed detail tag or exception class
      name, `blob7`: top application stack frame (`Class.method:line`, empty on non-error
      events), `blob8`: allow-listed error reason (OB-06a, empty on other events), `blob9`:
      Claude model tier of the failed request (`fast`, `deep`, or empty).
    - `double1`: event count (`>= 1`), `double2`: duration/latency ms (`0` when not
      applicable), `double3`: secondary count or fatal flag (`1` on uncaught crash, item
      count on confirmed proposals, else `0`).
  - Whenever the Worker receives a `server_error`, `error`, or `crash` event, it writes
    both the Analytics Engine data point and a structured JSON record to `console.error`
    (persisted in Workers Logs) containing the scrubbed stack frames (`<= 8 KB`) for
    inspection in Cloudflare's Observability Query Builder. *(test)*

## Backend, VM, and PostgreSQL collector (.NET 10)

- OB-03 Collect backend, VM, and PostgreSQL metrics inside `Ahaarly.Api` using built-in
  `.NET 10` APIs (`System.Diagnostics`, Npgsql, Linux `/proc`), adding zero OpenTelemetry
  or third-party APM NuGet packages:
  - A request-timing middleware records per-interval HTTP request counts, `429` and `5xx`
    counts, and bounded latency samples for p95 calculation (excluding `/api/health` noise
    if desired or tagging routes by template, never raw barcode path parameters).
  - A `BackgroundService` (`TelemetryReporter`) runs every 60 seconds when both
    `Telemetry:Endpoint` and `TELEMETRY_BACKEND_SECRET` are configured (disabled by default
    in local dev and existing unit tests). Each tick samples `.NET` process CPU %, working
    set, `GC.GetGCMemoryInfo().HeapSizeBytes`, Gen 2 GC delta, `ThreadPool.ThreadCount`,
    `ThreadPool.PendingWorkItemCount`, Linux `/proc/meminfo` (`MemTotal`, `MemAvailable`),
    filesystem used % via `DriveInfo`, PostgreSQL ping time, `pg_database_size`, and active
    connection count from `pg_stat_activity` for `current_database()`, plus interval deltas
    from `LookupSnapshot`.
  - The production API stage takes `TELEMETRY_BACKEND_SECRET` from GitHub Actions and
    transfers it via the existing encrypted private release bundle. The deploy installs
    the value in a mode-0600 file for the staged API release and supplies it to Compose
    with the production Worker endpoint and the version from the release tag. The
    secret is never emitted in release output or passed as a Systems Manager command
    parameter. Database credentials remain in the VM's `runtime.env` (PB-07).
  - Heartbeats post asynchronously with a 5-second timeout. A failed heartbeat logs the
    HTTP status or a delivery warning at heartbeat cadence. The log omits credentials,
    URLs, payloads and exception messages. Delivery failures leave live API traffic alone.
    *(test)*
- OB-04 In the global exception handler (`Program.cs`) and background error paths, queue a
  `server_error` event to `POST /telemetry/v1/backend` with the matched route template,
  response status code, exception type name, and up to 30 scrubbed stack frames. Never
  include exception message strings that could echo SQL parameters or headers, and never
  read `Authorization`, cookies, tokens, or request/response bodies (`CL-15`, `GA-01`).
  *(test)*

## Android app usage, error, and crash telemetry

- OB-05 Settings includes a **Diagnostics and usage** switch (default **On**, `ST-15`).
  When enabled, `SettingsStore` holds a random UUIDv4 `installId` generated locally on the
  device. The `installId` is never linked to `ownerUserId`, `SessionStore`, Google `sub`,
  or email, and telemetry requests never carry `Authorization` headers or cookies. Turning
  **Diagnostics and usage** **Off** immediately stops recording all usage, error, and crash
  events, deletes any queued events and pending crash files on disk, and erases
  `installId`. Turning it back **On** generates a new random `installId`. Exclude
  `installId` and queued telemetry from manual and Google Drive backups (`BK-03`). *(test)*
- OB-06 When **Diagnostics and usage** is **On**, the Android app records:
  - **Uncaught crashes:** `AhaarlyApp` installs a `Thread.UncaughtExceptionHandler` that
    synchronously writes one bounded, scrubbed crash file (`<= 16 KB`) to app-private cache
    before chaining to the previous handler. On next process start, the pending crash is
    moved into the upload queue and deleted from disk. *(test)*
  - **Non-fatal errors:** structured error events (`claude_error`, `backend_error`,
    `hc_error`, `drive_backup_error`, `update_error`, `database_error`) carrying the HTTP status or safe
    error category (`http_401`, `http_429`, `http_503`, `timeout`, `network`,
    `permission_denied`, `schema_invalid`, `hash_mismatch`; for QR-03 `db_damaged`,
    `db_upgrade_failed`, `db_open_failed`) and exception class name.
  - OB-06a **Claude errors** (`claude_error`) carry the HTTP status the API returned
    (`http_400`, `http_401`, ...), the model tier of the failed request (`fast` or `deep`,
    MR-03), and one reason from a fixed list: `grammar_too_large`, `prompt_too_long`,
    `invalid_tool_schema`, `invalid_request`, `model_not_found`, `auth`, `rate_limited`,
    `overloaded`, `server_error`, `interrupted`, `network`, `other`. The app derives the
    reason on the device from the API error type and fixed message patterns; the API's
    message itself is never stored or sent (CL-15, OB-07). The Worker accepts only listed
    reasons and tiers and stores anything else as empty. *(test)*
  - **Feature usage and Health Connect activity:** allow-listed events tracking what
    features are used without capturing user content:
    - `app_open` and `dashboard_opened`
    - `chat_message_sent` (`detail`: `text_only`, `with_photo`, `with_dictation`,
      `photo_and_dictation`)
    - `lookup_tool_used` (`detail`: `search_my_foods`, `get_food_log`, `get_health_data`)
    - `proposal_confirmed` (`detail`: `food` or `drink`; `double3`: item count)
    - `my_food_saved` (`detail`: `ai_chat`, `barcode`, `manual_edit`)
    - `barcode_lookup` (`detail`: `scan_hit`, `scan_miss`, `manual_hit`, `manual_miss`,
      `lookup_error`)
    - `hc_read` and `hc_write` (`detail`: `nutrition`, `hydration`, `steps`, `weight`,
      `height`, `body_fat`, `active_calories`, `exercise`)
    - `backup_completed` (`detail`: `manual_export`, `manual_import`, `drive_auto`,
      `drive_restore`)
    - `update_action` (`detail`: `available`, `installed`, `cancelled`, `failed`)
  - **Queueing and upload:** store queued events in a bounded app-private buffer (at most
    100 events / `64 KB`, dropping oldest non-crash events first when full). Flush batches
    of up to 25 events over HTTPS strictly to
    `https://ahaarly.com/telemetry/v1/android` on startup (when a pending
    crash exists or events are due) and every 15 minutes during a continuous foreground
    session while enabled, with at most one upload attempt per interval except for a
    pending crash on startup. Respect the Worker body limit when forming batches and
    leave undelivered events queued for retry. OB-06b An `error` or `crash` event queued
    during a foreground session is uploaded promptly: within one minute of being queued,
    and at most one such upload a minute. Other events keep the 15-minute interval. Do not schedule background wakeups solely for telemetry
    (`R-04`), and disable network uploads on `-dev` local builds unless explicitly forced
    in tests. *(test)*
- OB-07 A pure-Kotlin scrubber in `core/telemetry/` validates and sanitizes every event
  before disk persistence and network upload (mirrored by server-side scrubbing in the
  Cloudflare Worker):
  - Reject unknown event names or categories outside the allow-list.
  - Redact any occurrence of `sk-ant-`, `Bearer `, JWT-shaped three-part tokens, email
    addresses, `content://` or `/data/` file paths, and 8-to-14-digit numeric barcode
    sequences from every string field.
  - Strip free-form `Throwable.message` text from crash and error payloads, retaining only
    the exception class name, allow-listed error code, and up to 40 stack frames
    (`className`, `methodName`, `fileName`, `lineNumber`). Never log or transmit API keys,
    session tokens, food/drink names, chat text, photos, nutrient numbers, or Health
    Connect readings (`CL-15`, `ST-03`, `GA-05`). *(test)*

- OB-06c **Readable stack frames.** Release builds shrink and optimise code but keep
  class and method names (no obfuscation), so exception classes and frames in Grafana and
  Workers Logs read as written in the source. Each GitHub Release also attaches R8's
  `mapping.txt` as `ahaarly-<version>-mapping.txt.gz` (about 9 MB, gzipped from about 150 MB), and
  `scripts/retrace.sh <tag>` decodes
  frames whose line numbers R8 changed by inlining. The source is public, so the names and
  mapping reveal nothing that is not already published.

## Dashboards and privacy disclosure

- OB-08 Connect **Grafana Cloud (Free tier)** to Cloudflare Workers Analytics Engine's SQL
  API (`https://api.cloudflare.com/client/v4/accounts/<account_id>/analytics_engine/sql`)
  via the Altinity ClickHouse data source plugin using HTTP POST and a read-only
  Cloudflare API token scoped strictly to `Account Analytics: Read` (stored only in
  Grafana Cloud). Commit two
  secret-free, variable-driven Grafana dashboard definitions under `telemetry/grafana/`:
  - `ahaarly-backend.json`: VM CPU, RAM, and disk usage; `.NET` working set, managed GC
    heap, Gen 2 GC rate, active threads, and thread-pool queue depth; PostgreSQL readiness,
    ping latency, active connections, and database size; API request volume, `429`/`5xx`
    rates, p95 latency, and barcode results by My Foods, Ahaarly catalog, miss, or unavailable.
    The readiness, request count, `5xx` count, and database size panels show no data
    when the selected time range contains no heartbeat rows.
  - `ahaarly-android.json`: distinct active installs over the last 24 hours and 30 days,
    the share of active installs without an uncaught crash in the dashboard time range
    (no rate when there are zero active installs), crash and non-fatal error breakdowns by app version,
    exception/error code, error reason, and model tier, feature adoption across chat/photos/dictation/barcode/My Foods/
    drinks/Drive backup/updates, and Health Connect read/write counts by data kind.
  Full crash and backend `5xx` stack traces remain searchable in Cloudflare Dashboard ->
  Workers & Pages -> Observability (Query Builder).
- OB-09 Update `RL-16`, `SU-04`, `site/privacy/index.html`, and `PrivacyActivity` (`HC-02`)
  to disclose first-party diagnostics and usage telemetry:
  - State clearly that Ahaarly has no ads and no third-party advertising/tracking SDKs, and
    that **Diagnostics and usage** is on by default and can be turned off anytime in
    Settings.
  - List what is collected: an anonymous random install ID (not linked to the Google
    account), app version, Android version, which app features and Health Connect data
    types are used (counts only, never values), error codes and reasons (with the Claude
    model tier of a failed request), and crash stack traces, sent
    to Ahaarly's Cloudflare Worker (retained up to 90 days in Cloudflare and viewed by the
    developer in Cloudflare and Grafana Cloud).
  - List what is never collected: food or drink names, chat messages, photos, barcodes,
    Health Connect measurements, profile notes, Google account email/ID, session tokens, or
    the Anthropic API key.
  - State that turning **Diagnostics and usage** off in Settings stops collection, deletes
    queued events on the phone, and resets the anonymous install ID.

## Later: product, AI cost, and reliability metrics

Status: Approved, built one item at a time in priority order. Each item keeps the privacy
rules of OB-05 and OB-07: counts and numbers only, no content, no account identifiers in
Android telemetry, and an update to the privacy text (OB-09) before it ships.

- OB-L1 **Account totals from the server.** The backend heartbeat adds daily aggregates
  computed in PostgreSQL: total accounts, new sign-ups that day, and accounts seen in the
  last 1, 7, and 30 days (from `LastSeenAt`). Only the totals leave the database. Grafana
  shows daily, weekly, and monthly active accounts alongside active installs.
  Implementation: one aggregate-only database statement at most once per UTC hour,
  new accounts since UTC midnight, rolling 1/7/30-day activity as of sampling, all
  extant accounts including waitlisted/disabled. Missing samples stay absent. A
  separate authenticated account_totals gauge preserves heartbeat columns and the
  250-point budget; dashboards read latest snapshots, never sum gauges. No country,
  account identifiers or joins. Privacy disclosures updated; CI and live comparison
  with database counts pending. *(test)*
- OB-L2 **AI cost and quality per user message.** One `ai_turn` event per completed user
  message, with: tier and model (MR-02), routing reason (MR-08), input, output, cache-write
  and cache-read tokens summed over the message's requests, request count, photo count,
  lookup count, correction count (SK-04), escalation (MR-05), time to first text and total
  time, and the outcome once known (`confirmed`, `edited`, `discarded`, `answered`,
  `action`). Edits are reported as a bucket of the kcal change (`0`, `<10%`, `10-30%`,
  `>30%`), never the values. Grafana shows tokens and estimated cost per message by
  routing reason and outcome. This data sets credit prices before hosted AI (spec 24).
- OB-L3 **Onboarding funnel.** Allow-listed `onboarding` events, once per install:
  `signed_in`, `key_saved`, `first_message`, `first_log_confirmed`,
  `hc_permission_granted`, `first_drink`, `first_my_food`. Grafana shows the step-by-step
  conversion.
- OB-L4 **Retention without tracking.** `app_open` carries a bucket of days since the
  install's first open (`0`, `1`, `2-6`, `7-13`, `14-29`, `30+`), computed on the device.
  Grafana shows day-1, day-7, and day-30 return rates by install week.
- OB-L5 **Barcode misses and sources.** The server counts lookups per barcode and outcome
  (My Foods, Ahaarly catalog, miss, unavailable) in aggregate counters with no user reference, and
  the heartbeat reports totals. An operator view lists the most-requested missing barcodes
  to guide catalog sourcing (spec 18, catalog sourcing).
- OB-L6 **Alerts.** Grafana alert rules, delivered to the operator's email: crash-free
  share below 99% for a version with enough active installs, API `5xx` above 2% for 10
  minutes, PostgreSQL not ready, no backend heartbeat for 10 minutes, and the Cloudflare
  Tunnel health alert (PB-L1).
  Implemented: version-controlled production heartbeat absence (10m), PostgreSQL readiness,
  5xx share (rolling 5m, above 2% for 10m), VM memory (PB-12), and crash-free by version
  (24h, at least 100 observed installs, 5m pending). The minimum cohort and pending period
  are initial operator-tunable defaults, not additional tracking. Queries use existing
  aggregate data; insufficient crash cohorts do not alert; missing backend measurements
  are distinct from healthy zero and execution errors remain errors. Render a dedicated
  paused Grafana rule group with explicit existing email contact point; preview datasource
  evaluations and test delivery before activation. PB-L1 uses native Cloudflare notification,
  not a fabricated metric. CI and live acceptance pending. *(test)*
- OB-L7 **ANRs and other exits.** On start, the app reads
  `ActivityManager.getHistoricalProcessExitReasons` (Android 11+) for exits since the last
  read and reports ANRs and low-memory kills as counts with app version and screen area.
  Play builds also rely on Play Console Android vitals.
  Implemented: bounded main-process history (64 records), local atomic no-backup checkpoint,
  first-enable/reset baseline with no pre-consent backfill, and prior OS state summary with
  only release version and allow-listed screen; missing summary is unknown/app. Claim the
  checkpoint before enqueueing to avoid local recount after interruption (may lose a sample).
  Only ANR and low-memory exit reasons count; no raw trace, PID, timestamp or memory data.
  Existing anonymous install index and bounded foreground queue, separate process_exit event
  category and Grafana counts; no country/device dimensions and no uncaught-crash reclassification.
  Opt-out clears checkpoint and current summary. Worker must be updated before Android rollout;
  real-device and live acceptance pending. *(test)*
- OB-L8 **Capacity.** The Android dataset stays within the Workers Free allowance of
  100,000 data points a day; at about 70% of it for a week, move to the Workers Paid plan
  or sample `feature` events (never `error`, `crash`, or `ai_turn`).
- OB-L9 **OpenTelemetry waits for hosted AI.** No OpenTelemetry SDK in the app or API
  while Claude calls go from the phone. When spec 24 routes Claude through the API, add
  .NET OpenTelemetry tracing for app-to-API-to-Claude requests (timings, token counts,
  status, no content) exported to Grafana Cloud.
- OB-L10 **Business totals from the server.** The daily heartbeat (OB-L1) also sends
  totals computed in PostgreSQL: the account cap, admitted accounts and waitlist length
  (GA-09..GA-11); starter credits granted and the day's starter budget used (HA-06);
  credit packs bought (count and gross amount per pack), credits debited, and the total
  outstanding balance (spec 24); AI proxy requests and Anthropic cost (HA-02); catalog
  drafts submitted, pending and approved, and approved products (SC-07..SC-15); reports
  submitted and pending (RP-05); deletion requests pending (GA-L2). Counts and sums only,
  never a per-account row. Lands with the features it counts; required before the open
  beta (M10c). *(test: the heartbeat payload holds only the listed totals)*
  The same daily snapshot carries the admin AI check totals of the previous UTC day
  (spec 35 AV-22) as a separate optional `ai_check_totals` gauge: checks run, checks
  failed, suggestions shown, values applied, items dropped, input tokens, output tokens
  and estimated cost in micro-US dollars. No barcode, product name or operator email.
- OB-L11 **One overview dashboard.** Commit `telemetry/grafana/ahaarly-overview.json`, the
  operator's single place to watch Ahaarly, top to bottom: business (accounts, waitlist,
  active users, credits bought and used, revenue against Anthropic cost), work waiting
  (drafts, reports, deletion requests), app health (crash-free rate, ANRs, error rates),
  AI (cost per message, tier split, escalations, OB-L2), backend and VM (latency, 5xx,
  memory, open proxy streams), and Cloudflare (requests, WAF blocks, tunnel status).
  Each panel links to the detailed dashboard (`ahaarly-backend.json`,
  `ahaarly-android.json`). Alerts (OB-L6, PB-12) are defined on the same data. `/admin`
  stays the place to act (approve drafts, review reports, raise the cap); Grafana is the
  place to watch.
  Implemented dashboard and source links: latest OB-L1 account gauges, observed installs,
  crash-free share, ANR/low-memory counts, existing anonymous execution/review costs and
  tier/escalation counts, backend/VM readiness and HTTP metrics, Cloudflare requests and
  RUM visits. Costs are estimates of fully priced samples; no join or fake zero. OB-L10
  business/queue totals, spec 24 credits/revenue/proxy metrics and validated WAF/tunnel
  contracts remain explicitly unavailable with operator links. No live import or alert
  configuration performed. CI, provider data comparison, navigation and live acceptance
  pending. *(test: source query contracts, links, absent-source states and layout)*
- OB-L12 A Claude artifact that summarises the overview dashboard through the Grafana
  connector may follow later as a lighter daily view. It reads Grafana only; it never
  becomes a second source of truth or holds alerts.

## Controlled improvement metrics (planned)

RSI-01..03, RSI-16 ([spec 33](33-ai-continuous-improvement.md)) extend OB-L2, not a parallel pipeline. Allow-listed skill/version/stage/outcome/error/recovery, counts, latency and token/cost aggregates; one logical turn, bounded attempts. Track first-attempt validation, confirmed logging, corrections, recovery, repeated failures and duplicate-write regressions with denominators/sample sizes. Keep OB-05..09 opt-out, scrubber, retention and disclosure. No raw reports, chat, images, food names, nutrients, barcodes, account IDs or health values; worker gets aggregates and synthetic/operator-reviewed non-personal reproductions only.

RSI-21/26 ([spec 33](33-ai-continuous-improvement.md)) extends quality metrics with reuse eligibility/execution, skipped callbacks, guard failures, invalidation/fallback counts, p50/p95 latency and actual tokens/cost per successful task versus baseline. Record memory evaluation metrics and worker resource/cost separately. Only allow-listed aggregate categories; no execution graphs, receipts, arguments, memory content, identifiers or health data. Respect opt-out and retention.

## Later: audience (countries, devices, sources)

Status: Approved 2026-12-10. OB-L13 website dashboard and query contracts implemented (live data source setup/acceptance pending); OB-L14..16 implemented (CI and rollout acceptance pending); OB-L17 aggregate dashboard implemented (live setup/acceptance and OB-L1 live acceptance pending; OB-L11 link implemented). Where people come from and what they use, from data
Cloudflare already has or derives at the edge. Same rules as the section above: counts only,
no IP addresses stored, no account identifiers in Android telemetry, and the privacy text
(OB-09) updated before any new field ships.

What exists today: the site's Cloudflare Web Analytics beacon (SU-04) already records page
views by country, browser, operating system, device type, referrer and page. Cloudflare also
counts every request to the zone by country. None of it is in Grafana yet. Android telemetry
has the Android version and app version but no country or device model.

- OB-L13 **Site visitors in Grafana, with no new collection.** Grafana reads the Web
  Analytics and zone traffic data from Cloudflare's GraphQL Analytics API through a Grafana
  data source that can query it (for example the Infinity plugin; check what Grafana Cloud
  offers and Cloudflare's dataset names and plan limits when building). Use a separate
  read-only Cloudflare token scoped to account and zone analytics read, stored only in
  Grafana Cloud. Panels: page views and visits over time; a world map and a table by country;
  browser, operating system and device type (desktop, mobile, tablet); top referrers; top
  pages. Nothing new is collected, so SU-04 and the privacy policy already cover it.
  Use Grafana Infinity with server-side bearer authentication and an exact Cloudflare API
  allowed host. Query account-scoped `rumPageloadEventsAdaptiveGroups` filtered to the
  Ahaarly hostname for page views/visits and breakdowns, and zone-scoped
  `httpRequestsAdaptiveGroups` filtered to the same host and `requestSource: eyeball`
  for separate edge request counts (not visitors). Use aggregate dimensions only;
  no query strings, full referrer URLs, IPs, or raw user agents. Default to seven days,
  manual refresh, bounded group limits and explicit provider-error handling; confirm
  dataset-specific retention/query limits using the settings API before enabling.
  Commit an importable website dashboard separately from OB-L17, with configurable
  account/zone IDs and data source; no credentials in the repository or dashboard.
  Live acceptance requires a dedicated read-only data source and comparison with
  Cloudflare for the same hostname/time range. *(test: dashboard query contracts)*
- OB-L14 **Country on app telemetry, set by the Worker.** The telemetry Worker adds the
  two-letter country code Cloudflare derives for each request (`request.cf.country`) to every
  Android event it writes, as a new fixed column (`blob10`). The app never sends a country
  and the Worker ignores any it sends. The Worker never stores the IP address, city, region
  or coordinates; an unknown country is stored as empty. Accept only two uppercase
  ASCII letters from the edge; Cloudflare's unknown `XX` and non-country `T1`, missing
  or malformed values map to empty. Append `blob10` without shifting existing columns;
  do not add location to error/crash log records. Update the website and in-app privacy
  disclosures before enabling collection in production. *(test: the Worker writes the
  edge country, ignores client body/header country, and handles unknown values)*
- OB-L15 **Device on app open.** The `app_open` event adds the device manufacturer and model
  (`Build.MANUFACTURER`, `Build.MODEL`, each trimmed to 40 printable characters), the app's
  language (the two-letter language of the current locale, not the region), and a form
  factor (`phone` or `tablet`, from the smallest screen width) as new fixed columns
  (`blob11`..`blob14`). Only `app_open` carries them; older clients and all other events
  have empty values in those columns. The app reads these fields only while diagnostics
  is enabled, with no additional permissions. Classify smallest width of 600 dp or more
  as tablet, positive smaller widths as phone, and undefined widths as empty. Accept
  only lowercase two-letter language codes, otherwise empty. For device labels, use
  trimmed printable ASCII, capped at 40 characters; discard labels containing other
  characters or matching OB-07 secret/PII patterns before truncation. Apply the same
  checks on the app and Worker; never include device fields in error/crash logs.
  Update both privacy disclosures before rollout. *(test)*
- OB-L16 **Downloads by country and version.** The backend counts responses to
  `/downloads/*.apk` per interval by app version and by the country Cloudflare passes to
  the origin (`CF-IPCountry`), and the heartbeat reports the totals. In-app updates download
  from GitHub (SU-05a), so these counts cover website origin responses only. Count GET
  200 and 206 responses for actual release files named `ahaarly-MAJOR.MINOR.PATCH.apk`;
  exclude HEAD, 304, failures and non-release names. Range responses are not unique
  downloads; Cloudflare/browser cache hits do not reach the origin (SU-08). Do not change
  caching to count them. Accept only two uppercase ASCII country letters from the existing
  private origin's Cloudflare header, with missing/invalid/XX stored as empty. No per-download
  row, IP address, user agent, raw URL or query string is kept. Aggregate in a bounded
  interval buffer (256 version/country pairs, excess grouped as version `other`, empty
  country); drain with the existing heartbeat, with the same best-effort delivery policy.
  The authenticated Worker emits separate `apk_download` aggregate points in the existing
  backend dataset (`index1=apk_download`, `blob1=environment`, `blob2=APK version`,
  `blob3=country`, `double1=count`), preserving heartbeat columns and legacy payloads.
  Validate dimensions and counts again at ingestion. Cloudflare allows 250 writes per
  invocation. Keep one point for the heartbeat and one for `other`, and fold totals
  beyond 248 distinct download dimensions into `other`. Update the website privacy
  disclosure. [Analytics Engine limits](https://developers.cloudflare.com/analytics/analytics-engine/limits/)
  *(test: success/range selection, bounded aggregation, interval reset, heartbeat payload
  and Worker storage contain only the approved dimensions and counts)*
- OB-L17 **Audience dashboard.** Commit `telemetry/grafana/ahaarly-audience.json`: site
  visitors by country, browser, OS, device type, referrer and page (OB-L13); APK downloads
  by country and version (OB-L16); active installs by country, Android version, app
  version, device manufacturer and model, language and form factor (OB-L14, OB-L15); and a
  rough funnel by country of visits, then downloads, then active installs, then signed-in
  accounts (OB-L1 totals only, never joined per person). The overview dashboard (OB-L11)
  links to it. Countries with fewer than 5 active installs in the range are grouped as
  "Other" on install panels so a single person cannot be picked out.
  For country panels, return only named countries with at least five observed distinct
  install IDs; aggregate all smaller/unknown country groups server-side into a single
  Other count, never send the individual small country labels to Grafana. Counts in
  Other are sums of per-country distinct counts (not globally unique installs).
  Use the same minimum-five threshold for named device dimensions, one dimension at
  a time; do not expose combined fingerprints. Active-install dimensions may overlap
  across the range (travel, upgrades); do not add them to obtain unique installs.
  Present country-level acquisition stages as adjacent aggregate tables, not joined
  identities or conversion percentages. Country-level signed-in accounts are unavailable
  from OB-L1 (global totals only); show a clearly labeled unavailable state until OB-L1
  exists, then only global account totals. Do not invent country attribution. Add a
  link from the existing operational dashboards; the OB-L11 overview link is implemented
  in the repository dashboard definitions, with live import/navigation acceptance pending. Keep the OB-L13
  authentication/configuration dependency explicit. *(test: query contract and privacy)*
- Privacy text for OB-L14 and OB-L15 (OB-09): add "the country Cloudflare derives from the
  connection (the IP address itself is not stored), the device maker and model, the app's
  language and whether it is a phone or tablet" to the list of what Diagnostics and usage
  collects. Turning Diagnostics and usage off stops these too.

- OB-L18 **Rejected app batches are visible.** When the Worker answers an Android telemetry
  request with `400` or `413`, it writes one structured line to Workers Logs,
  `{"type":"android_telemetry_rejected","status":<code>,"error":"<fixed error code>"}`, using only
  the Worker's own machine error code (for example `invalid_event_detail`). It never logs the
  payload, install ID, version, event names or any other client field. The app still drops a
  permanently rejected batch (OB-02), so this makes that loss diagnosable instead of silent.
  Terms impact: none; no new data is collected. Architecture impact: none (one log line in the
  existing Worker, Workers Logs already enabled by OB-01). *(test: a rejected payload logs the
  error code and nothing the client sent)*

### RSI-21 harness telemetry contract (partial)

Within the existing learning index, harness_execution uses blob6 skill, blob7 graph version,
blob8 baseline/optimized mode, blob9 skill version and blob16 allowlisted model. Numeric columns
1–18 are sample, latency ms, eligible, executed, skipped, fallbacks, invalidations, context/access/
budget/ambiguity/result guard counts, actual calls, total tokens, cost micros, success, corrections
and duplicates. For measured fields -1 means unknown; exclude these from measured denominators
and never treat them as zero. A successful task is a measured success, not a certified callback.
Compare only compatible cohorts and include fallback cost and latency in both cohorts. Cost per
success requires complete cost and outcome coverage; use weighted sample sizes and percentiles
rather than averaging percentiles. No synthetic measurements or identifier fields are accepted
as categories. The dashboard source includes compatible cohort count/coverage and measured-latency panels,
with cost per success withheld for incomplete cost or outcome coverage; weighted quantiles
exclude unknown latency. Query contract tests added. The producer, live dashboard verification
and disable/rollback integration are not enabled. CI pending.

RSI-01..03 observed execution quality and write coverage slice: Day Chat and My Foods provider execution summaries carry an explicit observation marker. Worker derives first-pass ready (one attempt, no validation/correction), multi-call ready, recovered ready, review/choice, not ready, cancelled or unobserved; blob17 is the allow-listed quality dimension. Grafana reports initial observed denominators including failure and cancellation, excludes explicit retries and separates legacy/zero-attempt/unknown observations. The surface-wide cohort avoids attributing pre-classification failures to a guessed intent; output-skill/version breakdown is descriptive. Ready means validated response/draft or observed reply, not verified task correctness. My Foods incomplete capture remains clarification; offline/local tasks and preflight not comprehensively covered; no upload/opt-out gap inferred as success. Nutrition sync write_audit uses existing authorized owned Health Connect reads only: count target client identities with a nonblank persisted record ID, those with multiple distinct coexisting record IDs, and unobserved targets. Repeated copies of one record do not count; an observed ambiguous duplicate is not silently adopted. No extra read, permission, identifier, food/health value or content uploaded. Scoped sync observations are not distinct users or semantic duplicate writes; hydration, local/catalog write audit coverage and independently labelled all-intent success remain open. Tests added; CI/live Grafana and privacy acceptance pending. Deploy compatible Worker before a client release; no deployment performed.

### OB-L3 onboarding milestones (implementation slice)

Seven fixed milestones are observed after successful local sign-in/key save, durable message initiation, confirmed food/drink log, saved food and a successful nonempty Health Connect permission read. Existing feature-success events are reused for food/chat milestones. One local DataStore claim per anonymous consent epoch precedes enqueue; opt-out clears claims and install ID, with no historical backfill or account identifier. Loss between claim and enqueue is possible; upload retries may duplicate delivery, so dashboard counts distinct observed install IDs, never sums milestone events. Worker accepts only the seven names and unit count, drops other dimensions, and does not collect account data or content. Android and website privacy disclosures updated. Dashboard displays stage counts and signed-in reference, not a mathematically ordered new-install cohort conversion rate. CI/live datasource acceptance and comprehensive manual log entry coverage pending; deploy Worker before Android rollout so old schema cannot reject mixed batches.

OB-L3 regression follow-up: durable concurrent claims and recreated SettingsStore, opt-out/opt-in reset, Kotlin scrubber and Worker fixed shape, and dashboard distinct-count contracts covered by tests. Actual conversion-cohort and live datasource acceptance remain open.

### OB-L4 retention measurement contract (implementation clarification)

The anonymous diagnostics install epoch begins at its first observed enabled foreground open, not the OS installation date. Store only UTC epoch days locally; claim at most one foreground app-open per UTC day, including across process restarts, while retaining the legacy app-open envelope and optional device dimensions. Do not backfill historical activity or reset the epoch on a clock rollback. Clear both day claims on diagnostics opt-out or anonymous ID replacement. Alongside the six age buckets, send the Monday UTC cohort week and a fixed exact-day marker only for day 1, 7 or 30 (otherwise empty); broad buckets alone cannot distinguish exact-day return from later return. No exact first-open date, timestamp, account identifier or additional tracking ID is sent. The Worker validates week/bucket/marker consistency, ignores these fields on other events and accepts legacy app-open payloads. Grafana reports distinct observed cohort installs and exact-day returning installs, including day-zero coverage, with a mature-cohort gate and bounded observation window; a missing/immature denominator is not zero. Sampling, missing day-zero uploads, consent reset and offline/delivery loss mean this is observed consent-epoch retention, not exact installation retention. No background wakeups or provider calls. Privacy text updated before rollout.

OB-L4 implementation: local UTC day claims and rollback guard, exact checkpoint markers and six buckets, optional Worker validation with legacy envelope compatibility, two Grafana panels and both privacy disclosures. Fixed 90-day ingestion window with 56-day cohort range and maturity-gated rates (8/14/37 days since Monday); observed distinct cohort denominator and day-zero coverage are explicit. CI/live query acceptance pending.

OB-L4 regression slice covers UTC day boundaries, clock rollback, concurrent claims, consent epoch reset, legacy event compatibility, allow-listed cohort and marker values, and maturity/denominator query shape. Live Analytics Engine query validation remains separate.

OB-L2 execution timing implementation slice: Day Chat and My Foods capture the initial provider routing reason (text/photo/escalation) and first nonblank streamed text callback elapsed from the execution's monotonic start. Later calls do not replace either observation. Tool-only, cancelled-before-text and legacy samples have unknown timing, not zero; no text is retained. The existing anonymous learning event uses blob10 for initial route and double3 for first-text milliseconds (-1 unknown), preserving the other columns. The Android dashboard groups execution timing and known estimated cost by route/outcome. This is callback latency, not rendered-frame latency, and explicit retries remain separate execution samples. Full logical-message counts, photo count, edit magnitude and complete final outcome attribution remain planned; CI/live acceptance pending. Deploy compatible Worker before rollout.

OB-L2 logical outcome attribution follow-up: the existing seven-day bounded local receipt now retains aggregate calls, lookups, corrections, escalations, token/cache counts, estimated cost and original staged photo count (not repeated across retries). Active processing milliseconds sum measured execution intervals, excluding idle time between retries; first text uses accumulated active time when the prefix is known. Missing/legacy prefixes, changed photo count and overflow are explicit unknowns. Day Chat observed replies emit a separate message_outcome row; confirmed/discarded proposals consume the receipt once in existing proposal_review, never combine these denominators with turn_execution. My Foods reports per-execution photo counts; its multi-turn draft-to-save association is not yet measured. Food-row edits emit only absolute relative kcal change categories (zero baseline nonzero change unknown), not original or edited kcal values. Blob11 is photo count text (empty unknown), blob12 edit category and blob13 active timing coverage. No additional user identifier or content. Abandoned/unreviewed and preflight-only turns, complete action/choice classification, exact delivery deduplication, live dashboard and CI acceptance remain open. No production activation.

OB-L5 initial sourcing implementation: existing heartbeat source/outcome counters remain unchanged. The authenticated catalog lookup adds only canonical GTIN and aggregate request count for authoritative catalog misses to a bounded process-local seven-day window (4,096 distinct codes; overflow requests counted separately). No account, session, timestamp per request, local match barcode, or scan history. The protected /admin/catalog-demand ranks up to 100 unresolved codes, excludes active products, routes retired and pending products to existing review, and prefills a new draft for other codes. Requests include repeated lookups and background rechecks; not distinct people or unique scan intent. Restart resets ranking; durable multi-origin aggregate storage and separation of background rechecks remain open. No automatic sourcing, approval, or new telemetry export. CI/live acceptance pending.

OB-L10/11 business snapshot implementation: daily UTC aggregate read on healthy DB, independent of hourly account totals, with a consistent read transaction and three-second budget. Optional fixed ten-number business_totals gauge: account cap, non-disabled admitted/waitlisted counts, retained draft rows submitted/pending/approved, active approved products, retained reports submitted/pending, pending deletion requests linked to extant accounts. Submitted counts are current retained rows (including draft revisions), not lifetime counters; retention can reduce them. Failed samples remain absent; retry on next heartbeat. Restarts can emit another daily snapshot, so dashboard uses latest timestamp, not sums. No account identifiers, content, credit/revenue or hosted AI metrics. Overview capacity and queue panels use latest daily gauge and link to protected operator console. CI, live data source and deployment acceptance pending.

OB-L8 capacity monitoring slice: Android dashboard estimates Analytics Engine points using weighted row counts across today (partial) and seven previous complete UTC dates, including all event types. The specified 100,000/day reference and 70,000 review threshold are explicit; missing dates remain unknown. Operator checks seven consecutive completed days and verifies account-wide provider usage before changing plan or considering feature-only sampling. No sampling, account changes or new telemetry. Dashboard query contract tests added; CI/live query and provider quota comparison pending.

OB-L2 My Foods logical attribution slice: reuse bounded private turn retry receipts and the latest complete AI draft receipt, namespaced by local session/turn keys. Completed replies emit logical outcomes; the latest complete AI draft is consumed once after a newly committed reviewed local save or explicit session discard. Reconciled saves consume without another confirmation; local OCR replacement and non-discard closures clear attribution; seeding is not a My Foods save. No IDs or food values leave the device. Superseded drafts, interrupted/expired receipts, unresolved turns and unobserved outcomes remain incomplete; no session-wide cost or independently verified correctness claim. CI/live acceptance pending.

OB-L5 durable catalog demand slice: PostgreSQL stores only canonical missing barcode, saturating count and aligned seven-day UTC window start; one overflow counter and at most 4,096 distinct tracked barcodes. Serialized capacity/rollover transactions across origin instances, periodic expiry, and read-side window filtering. Dedicated miss-only write budget (300 ms), fail-open on missed observations; counts are successfully stored requests, not people or all requests. No account/event history or raw barcodes in exported telemetry. Current active products remain excluded from protected sourcing ranking. SQLite restart/context and retention tests added; PostgreSQL migration, contention, live capacity/retention and CI acceptance pending. Database backup retention follows existing policy.

OB-L2 final-review edit and logical outcome slice: a committed My Foods AI draft final review emits a separate, non-cost `user_edited` observation only after consuming a matched draft receipt and only for changed product values. The coarse bucket is derived locally from the displayed draft and final review at the same reference; changed reference or unavailable kcal is unknown. The existing reviewed-save snapshot retains only the bucket, including during explicit retry; no additional raw food values, identifiers or costs enter diagnostics. Reconciled writes, discarded reviews and unmatched/manual saves do not emit edits. Grafana separates answered replies, action/plan offers and clarifications using existing skill categories, not assertions of completed action; matched confirmations/discards are separated from unmatched reviews, and complete-chain token totals include cache and request counts independently of timing. Regression coverage added; CI/live acceptance pending. Exact delivery deduplication, superseded/abandoned drafts, all-intent terminal action execution and independently verified correctness remain open.

RSI-03/05 targeted saved-food edit slice: card edits, saved barcode association and equivalent-portion edits compare the full reviewed original and desired payload in the existing Room transaction. An exact current desired value returns already-matches without rewriting, invalidating catalog receipts or replaying success feedback; a deleted or differing target or conflicting barcode stays blocked. The user can retry while the reviewed original is retained; this is not a durable operation receipt across restart and does not establish that a prior request committed. Existing MF-17 durable reviewed saves remain authoritative for create/edit from My Foods. Consent-generation-gated `my_food_edit` audit uses fixed acknowledged/already_matches/receipt_conflict/uncertain categories; all are unobserved for independent duplicate identity. No raw values, barcode, identity or additional reads for telemetry. Worker-first compatibility rollout, CI and physical-device/live acceptance pending. Regression tests cover repeated edits, stale and deleted targets, preserved nutrition and conflicting barcodes. Broader write auditing remains partial.

OB-L2 / RSI-01..03 logical completion slice: the existing consent-scoped no-backup checkpoint retains up to 128 local SHA-256 completion claims for seven days, shared by completed turn and scoped observed-action claims. A terminal reply or proposal claims its turn before returning cost or recreating a receipt; repeated terminal delivery and repeated non-retry failed prefix recording are suppressed within the retained window. Explicit retries still aggregate distinct observed attempts; no per-attempt stable ID or remote exactly-once delivery is claimed. Replaced current AI My Foods drafts emit a distinct matched superseded review (including replacement by local OCR), not a user discard or a new confirmation; cost remains separate from execution samples. An acknowledged AI-origin saved preference or logged-food removal action emits a separate zero-cost action_executed observation only after the existing successful transition; no offer, navigation, unrelated action, or inferred success counts. Worker and dashboard contracts isolate this denominator, require matched superseded evidence and reject cost on action observations. Claims/digests stay local, are bounded and erased on diagnostics opt-out; failed checkpoint suppresses logical attribution, and expiry/eviction/corruption/crash/queue loss and remote replay remain coverage limitations. No exact all-intent outcome or independently verified task correctness claim. Worker-first rollout, CI and live acceptance pending.

AV-22 transactional follow-up: count reserved attempts in checks, only terminal `failed` in failures, and sum observed usage/cost only. An unresolved pending receipt does not assert zero provider consumption or a confirmed failure. No additional identifying fields or learning ingestion.
