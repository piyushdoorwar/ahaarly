# Ahaarly Telemetry Worker and Grafana Dashboards

Implements [spec 21](../spec/21-observability.md) (`OB-01`, `OB-02`, `OB-07`, `OB-08`):

- `src/index.js` and `src/scrubber.js`: Cloudflare Worker routed on
  `https://ahaarly.piyushdoorwar.com/telemetry/*`, writing 90-day time-series events to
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
2. In Cloudflare, create a separate token with **Account Analytics Read** for the site's account and **Zone Analytics Read** for the parent zone only. No write permissions. Enter the token directly in Grafana's secure Bearer token field, not in this repo, dashboard JSON, chat, or a panel header.
3. Set Allowed hosts to `https://api.cloudflare.com`, use server-side requests and the JSONata backend parser. The dashboard sends POST requests to `https://api.cloudflare.com/client/v4/graphql`. GraphQL uses POST for reads.
4. Import the dashboard, set the two constant variables `CF_ACCOUNT_ID` and `CF_ZONE_ID` to the correct IDs in Dashboard settings, and select the dedicated Infinity source. These are identifiers, not bearer credentials. Keep the dashboard restricted to operators.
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

## Local verification

```sh
npm --prefix telemetry test
```

## Deployment and runtime credentials

1. Deploy `ahaarly-telemetry` (`cloudflare.config.ts`) to the Cloudflare account hosting
   `piyushdoorwar.com`, routed on `ahaarly.piyushdoorwar.com/telemetry/*`. The deploy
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
   - Import `grafana/ahaarly-backend.json` and `grafana/ahaarly-android.json`.
