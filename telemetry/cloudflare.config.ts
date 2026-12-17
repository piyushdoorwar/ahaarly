import { bindings, defineConfig, exports as workerExports, triggers } from "cf/config";
import * as entrypoint from "./src/index.js" with { type: "cf-worker" };

// OB-01, TEL-1: Cloudflare Telemetry Worker routed ahead of the Lightsail Tunnel.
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
    exports: {
      AndroidDailyBudget: workerExports.durableObject({ storage: "sqlite" }),
    },
    triggers: [
      triggers.fetch({
        pattern: "ahaarly.com/telemetry/*",
        zone: "ahaarly.com",
      }),
    ],
    env: {
      BACKEND_METRICS: bindings.analyticsEngineDataset({ name: "ahaarly_backend" }),
      ANDROID_TELEMETRY: bindings.analyticsEngineDataset({ name: "ahaarly_android" }),
      ANDROID_DAILY_BUDGET: bindings.durableObject({
        worker: "ahaarly-telemetry",
        exportName: "AndroidDailyBudget",
      }),
      ANDROID_RATE_LIMITER: bindings.rateLimit({
        namespace: "1001",
        simple: { limit: 6, period: 60 },
      }),
    },
  },
});
