import { bindings, defineConfig, triggers } from "cf/config";
import * as entrypoint from "./src/index.js" with { type: "cf-worker" };

// OB-01: Cloudflare Telemetry Worker routed ahead of the Lightsail Tunnel.
export default defineConfig({
  worker: {
    name: "ahaarly-telemetry",
    entrypoint,
    compatibilityDate: "2026-12-08",
    observability: {
      enabled: true,
      redactQueryString: true,
      logs: {
        enabled: true,
        invocationLogs: true,
        headSamplingRate: 1,
        persist: true,
      },
      traces: {
        enabled: true,
        headSamplingRate: 0.1,
        persist: true,
      },
    },
    triggers: [
      triggers.fetch({
        pattern: "ahaarly.piyushdoorwar.com/telemetry/*",
        zone: "piyushdoorwar.com",
      }),
    ],
    env: {
      BACKEND_METRICS: bindings.analyticsEngineDataset({ name: "ahaarly_backend" }),
      ANDROID_TELEMETRY: bindings.analyticsEngineDataset({ name: "ahaarly_android" }),
      ANDROID_RATE_LIMITER: bindings.rateLimit({
        namespace: "1001",
        simple: { limit: 30, period: 60 },
      }),
    },
  },
});
