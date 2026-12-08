# Ahaarly Telemetry Worker and Grafana Dashboards

Implements [spec 21](../spec/21-observability.md) (`OB-01`, `OB-02`, `OB-07`, `OB-08`):

- `src/index.js` and `src/scrubber.js`: Cloudflare Worker routed on
  `https://ahaarly.piyushdoorwar.com/telemetry/*`, writing 90-day time-series events to
  Workers Analytics Engine (`ahaarly_backend` and `ahaarly_android`) and scrubbed stack
  traces to Workers Logs.
- `grafana/ahaarly-backend.json`: Grafana Cloud dashboard for Lightsail VM, `.NET 10`
  runtime, PostgreSQL, HTTP status/latency, and barcode catalog cache vs upstream metrics.
- `grafana/ahaarly-android.json`: Grafana Cloud dashboard for anonymous active installs,
  crashes, non-fatal errors, feature adoption, and Health Connect data-kind operations.

## Local verification

```sh
npm --prefix telemetry test
```

## Deployment and runtime credentials

1. Deploy `ahaarly-telemetry` (`cloudflare.config.ts`) to the Cloudflare account hosting
   `piyushdoorwar.com`, routed on `ahaarly.piyushdoorwar.com/telemetry/*`.
2. Set `TELEMETRY_BACKEND_SECRET` as a Worker secret in Cloudflare and add the matching
   `TELEMETRY_BACKEND_SECRET=<RANDOM_HEX>` and
   `Telemetry__Endpoint=https://ahaarly.piyushdoorwar.com/telemetry/v1/backend` entries in
   `/opt/ahaarly/runtime.env` on the Lightsail VM.
3. In Grafana Cloud, configure the **Altinity plugin for ClickHouse** data source with:
   - URL: `https://api.cloudflare.com/client/v4/accounts/<ACCOUNT_ID>/analytics_engine/sql`
   - Custom HTTP header `Authorization`: `Bearer <CLOUDFLARE_ANALYTICS_READ_TOKEN>`
   - Import `grafana/ahaarly-backend.json` and `grafana/ahaarly-android.json`.
