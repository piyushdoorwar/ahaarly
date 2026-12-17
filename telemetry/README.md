# Ahaarly Telemetry Worker and Grafana Dashboards

Implements [spec 21](../spec/21-observability.md) (`OB-01`, `OB-02`, `OB-07`, `OB-08`):

- `src/index.js` and `src/scrubber.js`: Cloudflare Worker routed on
  `https://ahaarly.com/telemetry/*`, writing 90-day time-series events to
  Workers Analytics Engine (`ahaarly_backend` and `ahaarly_android`) and scrubbed stack
  traces to Workers Logs.
- `grafana/ahaarly-backend.json`: Grafana Cloud dashboard for Lightsail VM, `.NET 10`
  runtime, PostgreSQL, HTTP status/latency, and barcode lookup results across My Foods and the Ahaarly catalog.
- `grafana/ahaarly-android.json`: Grafana Cloud dashboard for anonymous active installs,
  crashes, non-fatal errors, feature adoption, and Health Connect data-kind operations.

OB-L16: backend dataset rows with `index1 = 'apk_download'` contain only environment
(`blob1`), APK version (`blob2`), country (`blob3`) and interval response count (`double1`).
These are origin GET 200/206 responses, not unique downloads; cache hits bypass the origin.
Existing heartbeat rows retain their layout; filter by `index1` when querying.

## Website audience (OB-L13)

Import `grafana/ahaarly-website-audience.json` into Grafana Cloud after setup:

1. Confirm Infinity is installed (plugin ID `yesoreyeram-infinity-datasource`). Create a **dedicated** Infinity data source named `Ahaarly Cloudflare Web Analytics`; do not change the shared default.
2. In Cloudflare, create a separate token with **Account Analytics Read** for the site's account and **Zone Analytics Read** for the `ahaarly.com` zone only (spec 36 DM-08; add it to an existing token or create a new one). No write permissions. Enter the token directly in Grafana's secure Bearer token field, not in this repo, dashboard JSON, chat, or a panel header.
3. Set Allowed hosts to `https://api.cloudflare.com`, use server-side requests and the JSONata backend parser. The dashboard sends POST requests to `https://api.cloudflare.com/client/v4/graphql`. GraphQL uses POST for reads.
4. Import the dashboard, set the two constant variables `CF_ACCOUNT_ID` and `CF_ZONE_ID` to the correct IDs in Dashboard settings (`CF_ZONE_ID` is the `ahaarly.com` zone), and select the dedicated Infinity source. These are identifiers, not bearer credentials. Keep the dashboard restricted to operators.
5. In Cloudflare's GraphQL settings/discovery API, verify `rumPageloadEventsAdaptiveGroups` for the account and `httpRequestsAdaptiveGroups` for the zone, including retention and max query duration. The Free zone HTTP adaptive dataset has at least 31 days of retention per current docs; do not assume the same for RUM. Use the default 7-day interval or shorten it if necessary. Avoid intervals exceeding 30 days or the smaller dataset limit.
6. Run each panel for the same host and range as the Cloudflare dashboards; confirm daily values, country codes/map, top breakdowns, and edge request counts. Check a GraphQL error surfaces as an error, not zero traffic. Empty successful data is distinct from provider failure. Record live acceptance before marking OB-L13 Built.

RUM uses page view count and sum of visits; visits are not unique visitors. Top pages
and referrer hosts are bounded lists, not totals. Edge HTTP counts are separate from
RUM (include API/static assets and cache hits); never add them to page views.
Dashboard refresh is manual to conserve query budget. No beacon, Worker or browser
tracking changes are needed.

References: [Cloudflare GraphQL limits](https://developers.cloudflare.com/analytics/graphql-api/limits/),
[dataset discovery](https://developers.cloudflare.com/analytics/graphql-api/features/discovery/settings/),
[Infinity configuration](https://grafana.com/docs/plugins/yesoreyeram-infinity-datasource/latest/configure/),
[Infinity URL options](https://grafana.com/docs/plugins/yesoreyeram-infinity-datasource/latest/advanced-features/url/).

## Unified audience dashboard (OB-L17)

Import `grafana/ahaarly-audience.json` after configuring the two read-only data sources
above: the dedicated Web Analytics Infinity source and the existing Cloudflare
Analytics Engine Altinity source (named `Cloudflare Analytics Engine`). Set the
same account/zone variables as the website dashboard. The existing three dashboards
link to it; the OB-L11 overview now links both to it and the detailed dashboards.

The acquisition stages are adjacent country tables, not joined cohorts. Website
visits, origin APK responses and observed active installation IDs have different
denominators. Do not calculate conversions from them. The global distinct install
count is separate from country-group counts; travel/version changes can produce
overlap. Countries with fewer than five observed distinct IDs, or missing country,
are returned only as a single Other/unknown aggregate (sum of per-country distinct
counts). No small-country labels leave SQL. Named device dimensions require five
observed IDs and are queried one at a time; missing/small device groups are omitted.
Device dimensions use app-open events only, so legacy builds may be absent.
Production download counts are sample-weighted origin responses, not total downloads.

OB-L1 global account gauges are now wired into the fourth stage and Android dashboard.
The existing backend heartbeat samples at most once per UTC hour: all extant account
records (including waitlisted/disabled), new records since UTC midnight, and rolling
1/7/30-day LastSeenAt counts. No account-level fields or install join leave the database.
A separate account_totals point has blob1 environment and double1..5 total, newToday,
active1d, active7d, active30d. Keep gauges as the latest snapshot within the selected
range, never sum or sample-weight them. Missing samples are unavailable, not zero.
One write slot is reserved when the gauge is present; download overflow is preserved.
Import the updated Android and audience dashboards after deploying the backend and Worker;
verify live values and no-data behaviour before marking OB-L1 accepted.
Verify the actual panels with both sources configured before rollout; compare
same-range totals to the individual dashboards, verify small-country suppression,
and distinguish missing telemetry or query errors from zero traffic.

## Operational overview (OB-L11)

Import the repository's grafana/ahaarly-overview.json after configuring both existing
read-only sources above. Select the Analytics Engine Altinity source and the dedicated
Cloudflare Web Analytics Infinity source, and set the account/zone constants. Use the
same provider range as detailed dashboards; seven days is the default and refresh is
manual. No additional service, tracking, permissions or credentials are introduced.

Sections are business/adoption, operator work, app health, AI execution, backend/VM
and Cloudflare. Account gauges show the latest snapshot in range (including sampling
time); they are not summed. Installs are not accounts. Crash-free installs and exit
counts remain separate. AI estimates are based on the existing execution and review
contracts with explicit priced coverage, not a bill or revenue. API p95 is the maximum
reported interval p95, not pooled latency; HTTP 5xx share has no value for zero requests.
Edge requests and RUM visits are independent. The work queues, waitlist/cap,
credits/revenue, hosted AI streams, WAF counts and tunnel status are explicitly
unavailable in this dashboard until the OB-L10, spec 24 or separate validated
Cloudflare contracts exist; use the protected operator console and Cloudflare for
the relevant authoritative views. No fake zero or inference from unrelated metrics.

Dashboard and panel links preserve the selected time interval and point to existing
details. Re-import the four detailed dashboards for their overview links. Verify
account snapshot age, same-range source values, no-data handling, provider errors,
both source selections and links in Grafana before recording live acceptance.
The JSON/query contract is implemented; live import, OB-L10 coverage, remaining
Cloudflare contracts and live OB-L6/PB-12 alert activation are not complete.

## Operational alerts (OB-L6 / PB-12 / PB-L1)

The source of truth for rule definitions is grafana/operational-alerts.json.
The renderer produces a Grafana-managed legacy provisioning API rule group, with
stable rule UIDs and explicit existing contact point. It never calls Grafana itself.
Rules evaluate once per minute; use a dedicated operator-only folder/group and the
existing read-only Altinity ClickHouse datasource with server-side alert support.

| Rule | Condition | Pending |
| --- | --- | --- |
| Missing production heartbeat | No heartbeat in preceding 10 minutes | None |
| PostgreSQL unready | Latest heartbeat within 3 minutes reports false | None |
| API 5xx share | Weighted 5-minute ratio > 2%, nonzero request denominator | 10 minutes |
| VM memory | Latest heartbeat within 3 minutes > 85% | 10 minutes |
| Crash-free installs by version | 24-hour share < 99%, at least 100 observed anonymous installs per version | 5 minutes |

The 100-install minimum and 5-minute pending period are initial conservative
defaults chosen for the small beta; tune against actual install volume. Historical
process exits are not uncaught crashes and are excluded from the crash-free
cohort. Distinct installs are observed IDs, not accounts or exact population
counts under sampling. Below-minimum cohorts intentionally do not fire; a
query execution error remains Error. Backend absence is independently monitored;
no request denominator or recent measurement is NoData, never fabricated zero.
The heartbeat absence query returns a count even when there are no rows.

Deployment and acceptance (operator action; not performed by CI):
1. In Grafana, confirm the Altinity datasource is healthy and supports backend
   alert queries, identify its UID, create a dedicated Ahaarly operations folder
   and an existing email contact point with the intended operator recipient.
   Test the contact point and verify receipt. Do not edit shared routing.
2. Render the paused payload from the repo root:
   node telemetry/grafana/render-operational-alerts.mjs DATASOURCE_UID FOLDER_UID "CONTACT_POINT_NAME" > /tmp/ahaarly-alerts.json
3. Inspect all queries in Explore and preview them in Grafana alerting. Ensure
   numeric table results contain one numeric value per row, with version as a
   string label for crash-free. Check raw SQL, time windows, backend data-source
   execution, no-data and error paths. Do not activate if preview fails.
4. Review any existing rules in the dedicated group; the group PUT replaces
   its contents, so never point this at a shared group. With a scoped Grafana
   service account token stored outside the repo, PUT the rendered JSON to
   /api/v1/provisioning/folder/FOLDER_UID/rule-groups/ahaarly-operations
   (Content-Type application/json). Review the response and rule group.
   No account-specific IDs or tokens belong in version control.
5. Validate rule states and contact-point delivery with an isolated test alert;
   never deliberately interrupt production. Render again with --activate and
   PUT only after operator approval and preview. Verify each evaluation and
   delivery of firing/resolved notifications. To pause, render without the
   flag and apply to the same dedicated group. Confirm datasource-error/no-data
   routing in the operator's notification policy, including synthetic alerts.
6. PB-L1: in Cloudflare Notifications, configure the native Tunnel Health Alert
   for the Ahaarly tunnel and intended operator email, verify the scope,
   notification settings and receipt using supported test facilities or
   an isolated nonproduction tunnel. No request-volume proxy for tunnel status.
7. Hosted AI error >5% for 10 minutes and TTFB alert remain deferred until spec
   24 supplies the proxy metrics and PB-11 determines the TTFB threshold.

References: [Grafana alert provisioning](https://grafana.com/docs/grafana/latest/developer-resources/api-reference/http-api/api-legacy/alerting_provisioning/),
[Altinity datasource alerting](https://grafana.com/grafana/plugins/vertamedia-clickhouse-datasource/),
[Cloudflare tunnel observability](https://developers.cloudflare.com/tunnel/observability/).
Live rule import, query evaluation and notification acceptance remain pending.

## Local verification

```sh
npm --prefix telemetry test
```

## Deployment and runtime credentials

1. Deploy `ahaarly-telemetry` (`cloudflare.config.ts`) to the Cloudflare account hosting
   `ahaarly.com`, routed on `ahaarly.com/telemetry/*`. The deploy
   tools are pinned in `package.json` (`cf` with Wrangler as its build tool). Use
   Node.js 24.22.0 or a newer release in the Node.js 24 series for these commands:

   ```bash
   cd telemetry
   npm ci
   npx cf auth login            # once; the sign-in lasts a few hours
   npx cf deploy --dry-run      # builds and lists the bindings, uploads nothing
   npx cf deploy --tag vX.Y.Z --message "what changed"
   ```
2. Set `TELEMETRY_BACKEND_SECRET` as a Worker secret in Cloudflare and add the matching
   GitHub Actions secret. The API release stage provisions the secret on Lightsail
   and sets the endpoint and version from the deployment configuration and release tag.
3. In Grafana Cloud, configure the **Altinity plugin for ClickHouse** data source with:
   - URL: `https://api.cloudflare.com/client/v4/accounts/<ACCOUNT_ID>/analytics_engine/sql`
   - Enable **Use POST method**.
   - Custom HTTP header `Authorization`: `Bearer <CLOUDFLARE_ANALYTICS_READ_TOKEN>`
   - Import `grafana/ahaarly-backend.json` and `grafana/ahaarly-android.json`; after configuring both sources, import `grafana/ahaarly-overview.json`.

## RSI-01..03 initial learning telemetry

The Android dataset uses `index1 = 'learning'` for anonymous execution summaries only. Existing audience queries exclude that index. Blob6 is skill, blob7 prompt version, blob8 outcome, blob9 tier, blob15 fixed error; doubles 4–11 contain attempts, lookups, corrections, escalations, input, output, cache-write and cache-read tokens. Double1 is one observed execution and double2 elapsed milliseconds. No identifier or device dimensions are stored on those rows. Explicit retries count separately; proposal-ready does not mean confirmed logging. Token counts cover completed provider calls only. Unknown and absent data must not be interpreted as success. No raw reports or user content are collected by this path.

Learning schema extension: blob16 is an allow-listed model version or mixed/unknown. Doubles 12–16 are explicit retry flag, known estimated USD micros, priced calls, unpriced calls (including incomplete calls), and pending sync flag. `proposal_review` rows are counted separately; do not add them to execution denominators. Existing rows without new metrics are unpriced for cost comparisons (priced calls must be positive).
RSI-03 extension: double17 is a locally matched confirmation-cost flag and double18 counts observed validation failures in an execution. A bounded in-memory receipt keyed by the local proposal is consumed at confirm/discard and cleared on opt-out; no key enters a telemetry event, queue, backup or server. A lost, evicted or unmatched receipt is explicitly unknown. Review costs include only the matched proposal-producing execution, not earlier explicit retries. The dashboard separates matched fully priced confirmations from missing/partial pricing and reports validation-affected executions, ready-after-recovery and not-ready retries. Blocked reviews count prevented stale/repeated requests, never actual duplicate writes. User edits include food/drink removal and drink edits.

RSI-03 task-chain extension: doubles 19 and 20 are observed executions in a matched confirmation chain and complete-prefix flag. Same local unanswered turn key links explicit retries in bounded memory; only the final review carries combined known cost/call counts. Execution samples are unchanged. Missing prefix, restart, opt-out, eviction, overflow and legacy rows never enter fully priced task cost. Complete chain does not imply complete pricing; require positive priced calls and zero unpriced calls as well. No key leaves memory; durable attribution and full intent denominators remain open.

## OB-L7 historical Android exits

On an enabled startup, Android's own bounded historical process-exit list supplies ANR
and low-memory exit counts. The prior process stores only a release-version string and
an allow-listed screen in the OS state summary. Missing state is unknown version and
app screen, not the uploading build. A local atomic no-backup checkpoint prevents
recounting; first enable/reset does not backfill. Advancing before queueing deliberately
prefers a lost diagnostic to a repeated local observation on interruption. OS history is
bounded and best effort; unsupported low-memory attribution is not guessed. The ordinary
telemetry queue can retry delivery, so these counts are not an exactly-once or live ANR rate.

Worker rows use blob1=process_exit, blob2=anr_exit or low_memory_exit, blob3=prior
version, blob5=screen, double1=count, and the existing anonymous install index. No OS
timestamp, process ID, description, trace, memory values, country or device dimensions
are stored. The Android dashboard groups the sampled counts by reason, prior version,
and screen. Deploy the updated Worker before offering the Android build so its new
event names are accepted. Verify real process exits on an opted-in physical device,
opt-out/reset, and dashboard ingestion before release acceptance; use Play Console
Android vitals independently.

OB-L3 onboarding points use the existing anonymous install index and fixed milestone names only, with no country/device/context attributes. Local durable claims reset when diagnostics are disabled or the anonymous ID is replaced. Analytics Engine can sample or drop points and HTTP retries can repeat delivery; use distinct install counts, not sums of events. Stage counts and the signed-in reference are not a strictly nested conversion cohort, because features are optional and existing installations may enter the window mid-journey. Confirm SQL datasource compatibility before rollout and deploy the Worker schema before the Android release.

OB-L4 retention: lifecycle app_open optional blobs 15–17 are age bucket, Monday UTC cohort week, exact return day (1/7/30 or empty). Existing app-open device fields stay unchanged. Old clients omit all three. One claimed open per UTC day changes lifecycle counts from process-level to daily observation; dashboards should use distinct installs, not compare raw app-open event counts across versions. The retention table uses a fixed 90-day ingestion window, 56-day cohort range, exact-day markers and distinct observed cohort denominator; day-zero coverage and maturity gates disclose limitations. Delayed uploads, loss, opt-out and sampling bias observed retention; no OS-install-date backfill. Validate actual datasource SQL and deploy Worker before Android rollout.

OB-L5: the existing heartbeat continues reporting aggregate outcome deltas. The protected admin catalog-demand screen uses bounded process-local missing-GTIN aggregate counts; no barcode is exported to the Worker or Grafana. The ranking resets after seven days or process restart and counts requests, not distinct users.

OB-L10 business_totals gauge: doubles 1–10 are account cap, admitted, waitlisted, retained drafts submitted, pending, approved, active approved products, retained reports submitted, pending, and pending deletion requests. Read only the latest production point within the chosen range; never sum gauges. Snapshot daily UTC per origin, failed reads omitted, no identifiers or content. Retained rows may decrease after retention; these are not lifetime counts. The Worker ignores malformed optional gauges without rejecting the operational heartbeat and reserves space for them alongside downloads. Deploy Worker before enabling updated backend; import overview and compare counts with admin, accounting for daily lag.

AV-22 ai_check_totals gauge: doubles 1–8 are the admin AI checks run on the previous complete UTC day, failed checks, suggestions shown, values applied, items dropped, input tokens, output tokens and estimated cost in micro-USD. It rides the daily business snapshot; a restart may resend the same day, so read only the latest point and never sum. Counts only: no barcode, product, operator or email. The Worker ignores a malformed gauge without rejecting the heartbeat and reserves a point for it alongside downloads. Backend dashboard panel "Admin AI checks · previous UTC day".

RSI-03 hydration write audit: same learning/write_audit index, blob6 hydration_sync, doubles 1–4 observation, checked, duplicates and unobserved, doubles 5–6 receipt conflicts and reconciled. Nutrition retains its previous four-double layout. Hydration identity observations come only from existing permitted retry/review reads; successful provider writes alone are not checked, and no extra health reads are introduced. No IDs or volumes leave the device. Distinct source denominator and coverage panel; live acceptance pending. Deploy Worker before app rollout.
