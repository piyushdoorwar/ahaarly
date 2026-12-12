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
