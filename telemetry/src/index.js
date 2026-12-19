import {
  ALLOWED_ERROR_CODES,
  ALLOWED_ERROR_REASONS,
  ALLOWED_MODEL_TIERS,
  ALLOWED_FEATURE_DETAILS,
  ANDROID_EVENTS_BY_CATEGORY,
  ANDROID_SCREENS,
  BACKEND_KINDS,
  UUID_V4_RE,
  VERSION_RE,
  finiteMetric,
  sanitizeLearning, executionQuality, sanitizeWriteAudit,
  sanitizeHarness,
  sanitizeExceptionClass,
  sanitizeDeviceLabel,
  sanitizeDeviceLanguage,
  sanitizeStackFrames,
  scrubString,
} from "./scrubber.js";

const MAX_BODY_BYTES = 32 * 1024;
const MAX_ANDROID_BATCH = 25;
const MAX_ERROR_EVENTS_PER_BATCH = 5;
const ANDROID_DAILY_POINT_BUDGET = 80_000; // Reserves 20k of the 100k/day free AE quota for backend metrics.
const ERROR_LOG_DEDUPE_WINDOW_MS = 5 * 60 * 1000;
const ERROR_LOG_DEDUPE_MAX_KEYS = 256;
const MAX_DOWNLOAD_DIMENSIONS = 248; // Leave one point each for the heartbeat and overflow.

/** @type {Map<string, number>} */
const recentErrorLogs = new Map();

/** TEL-1: emit each unique Android error/crash signature to console.error at most once per 5 min per isolate. */
function shouldEmitAndroidErrorLog(errorLog, nowMs = Date.now()) {
  const key = [
    errorLog.appVersion ?? "",
    errorLog.category ?? "",
    errorLog.name ?? "",
    errorLog.exceptionClass ?? "",
    errorLog.topFrame ?? "",
    errorLog.reason ?? "",
  ].join("|");
  const prev = recentErrorLogs.get(key);
  if (prev !== undefined && nowMs - prev < ERROR_LOG_DEDUPE_WINDOW_MS) {
    return false;
  }
  if (recentErrorLogs.size >= ERROR_LOG_DEDUPE_MAX_KEYS) {
    for (const [k, ts] of recentErrorLogs) {
      if (nowMs - ts >= ERROR_LOG_DEDUPE_WINDOW_MS) recentErrorLogs.delete(k);
    }
    if (recentErrorLogs.size >= ERROR_LOG_DEDUPE_MAX_KEYS) {
      const oldest = recentErrorLogs.keys().next().value;
      if (oldest !== undefined) recentErrorLogs.delete(oldest);
    }
  }
  recentErrorLogs.set(key, nowMs);
  return true;
}

export function resetErrorLogDedupeForTests() {
  recentErrorLogs.clear();
}

/**
 * TEL-1: SQLite-backed Durable Object tracking the daily global Android Analytics Engine point budget.
 * Uses the standard Durable Object fetch interface so Node unit tests need no cloudflare:workers import.
 */
export class AndroidDailyBudget {
  /** @param {any} state @param {Record<string, any>} env */
  constructor(state, env) {
    this.state = state;
    this.env = env;
    this.loaded = false;
    this.day = "";
    this.count = 0;
  }

  /** @param {Request} request */
  async fetch(request) {
    if (request.method !== "POST") {
      return Response.json({ error: "method_not_allowed" }, { status: 405 });
    }
    const body = await request.json();
    const count = Number.isInteger(body?.count) && body.count > 0 ? body.count : 0;
    const limit = Number.isInteger(body?.limit) && body.limit > 0 ? body.limit : ANDROID_DAILY_POINT_BUDGET;
    const today = typeof body?.day === "string" && /^\d{4}-\d{2}-\d{2}$/.test(body.day)
      ? body.day
      : new Date().toISOString().slice(0, 10);

    if (!this.loaded) {
      const stored = await this.state.storage.get("budget");
      if (stored && typeof stored.day === "string" && typeof stored.count === "number") {
        this.day = stored.day;
        this.count = stored.count;
      }
      this.loaded = true;
    }

    if (this.day !== today) {
      this.day = today;
      this.count = 0;
    }

    if (this.count + count > limit) {
      return Response.json({ allowed: false, used: this.count, limit });
    }

    this.count += count;
    await this.state.storage.put("budget", { day: this.day, count: this.count });
    return Response.json({ allowed: true, used: this.count, limit });
  }
}

function backendSecret(env) {
  return typeof env.TELEMETRY_BACKEND_SECRET === "string" ? env.TELEMETRY_BACKEND_SECRET.trim() : "";
}

/**
 * Constant-time token verification over fixed-size SHA-256 digests so token length
 * and content do not leak through timing side-channels.
 * @param {string} provided
 * @param {string} expected
 * @returns {Promise<boolean>}
 */
async function verifyBearerSecret(provided, expected) {
  const encoder = new TextEncoder();
  const [providedHash, expectedHash] = await Promise.all([
    crypto.subtle.digest("SHA-256", encoder.encode(provided)),
    crypto.subtle.digest("SHA-256", encoder.encode(expected)),
  ]);
  const subtle = /** @type {SubtleCrypto & { timingSafeEqual?: (a: ArrayBuffer, b: ArrayBuffer) => boolean }} */ (
    crypto.subtle
  );
  if (typeof subtle.timingSafeEqual === "function") {
    return subtle.timingSafeEqual(providedHash, expectedHash);
  }
  const a = new Uint8Array(providedHash);
  const b = new Uint8Array(expectedHash);
  let diff = a.length ^ b.length;
  for (let i = 0; i < a.length && i < b.length; i++) {
    diff |= a[i] ^ b[i];
  }
  return diff === 0;
}

/**
 * Streams the request body up to maxBytes, aborting early with 413 if exceeded.
 * @param {Request} request
 * @param {number} maxBytes
 * @returns {Promise<{ ok: true, text: string } | { ok: false, status: number, error: string }>}
 */
async function readBoundedJsonText(request, maxBytes) {
  const contentLength = request.headers.get("content-length");
  if (contentLength !== null) {
    const declared = Number(contentLength);
    if (!Number.isFinite(declared) || declared < 0) {
      return { ok: false, status: 400, error: "invalid_content_length" };
    }
    if (declared > maxBytes) {
      return { ok: false, status: 413, error: "payload_too_large" };
    }
  }
  if (!request.body) {
    return { ok: false, status: 400, error: "empty_body" };
  }
  const reader = request.body.getReader();
  /** @type {Uint8Array[]} */
  const chunks = [];
  let total = 0;
  try {
    while (true) {
      const { done, value } = await reader.read();
      if (done) {
        break;
      }
      if (value) {
        total += value.byteLength;
        if (total > maxBytes) {
          await reader.cancel();
          return { ok: false, status: 413, error: "payload_too_large" };
        }
        chunks.push(value);
      }
    }
  } finally {
    reader.releaseLock();
  }
  if (total === 0) {
    return { ok: false, status: 400, error: "empty_body" };
  }
  const merged = new Uint8Array(total);
  let offset = 0;
  for (const chunk of chunks) {
    merged.set(chunk, offset);
    offset += chunk.byteLength;
  }
  return { ok: true, text: new TextDecoder("utf-8", { fatal: false }).decode(merged) };
}

// TEL-7: log once per isolate when the limiter binding is missing (it fails open).
let warnedMissingLimiter = false;

/**
 * Handles POST /telemetry/v1/android (`OB-01`, `OB-02`, `OB-06`, `OB-07`).
 * @param {Request} request
 * @param {Record<string, any>} env
 * @returns {Promise<Response>}
 */
async function handleAndroidTelemetry(request, env) {
  if (!env.ANDROID_RATE_LIMITER || typeof env.ANDROID_RATE_LIMITER.limit !== "function") {
    if (!warnedMissingLimiter) {
      warnedMissingLimiter = true;
      console.error(JSON.stringify({ type: "telemetry_config", problem: "ANDROID_RATE_LIMITER binding missing" }));
    }
  }
  if (env.ANDROID_RATE_LIMITER && typeof env.ANDROID_RATE_LIMITER.limit === "function") {
    const clientIp = request.headers.get("CF-Connecting-IP") || "anonymous";
    const limitResult = await env.ANDROID_RATE_LIMITER.limit({ key: clientIp });
    if (!limitResult.success) {
      return Response.json({ error: "rate_limited" }, { status: 429 });
    }
  }

  const bodyResult = await readBoundedJsonText(request, MAX_BODY_BYTES);
  if (!bodyResult.ok) {
    return Response.json({ error: bodyResult.error }, { status: bodyResult.status });
  }

  let payload;
  try {
    payload = JSON.parse(bodyResult.text);
  } catch {
    return Response.json({ error: "invalid_json" }, { status: 400 });
  }

  if (!payload || typeof payload !== "object") {
    return Response.json({ error: "invalid_payload" }, { status: 400 });
  }

  const installId = typeof payload.installId === "string" ? payload.installId.trim().toLowerCase() : "";
  if (!UUID_V4_RE.test(installId)) {
    return Response.json({ error: "invalid_install_id" }, { status: 400 });
  }

  const appVersion = typeof payload.appVersion === "string" ? payload.appVersion.trim() : "";
  if (!VERSION_RE.test(appVersion)) {
    return Response.json({ error: "invalid_app_version" }, { status: 400 });
  }

  const sdkInt = payload.sdkInt;
  if (typeof sdkInt !== "number" || !Number.isInteger(sdkInt) || sdkInt < 26 || sdkInt > 60) {
    return Response.json({ error: "invalid_sdk" }, { status: 400 });
  }

  if (!Array.isArray(payload.events) || payload.events.length === 0 || payload.events.length > MAX_ANDROID_BATCH) {
    return Response.json({ error: "invalid_events_batch" }, { status: 400 });
  }

  // OB-L14: Cloudflare edge metadata only; never trust a client body/header country.
  const edgeCountry = request.cf?.country;
  const country = typeof edgeCountry === "string" && edgeCountry.length === 2 && /^[A-Z]{2}$/.test(edgeCountry) && edgeCountry !== "XX"
    ? edgeCountry
    : "";

  /** @type {Array<{ dataPoint: { indexes: string[], blobs: string[], doubles: number[] }, errorLog?: Record<string, unknown> }>} */
  const prepared = [];
  /** @type {Array<{ index: number, error: string }>} */
  const rejected = [];
  let errorOrCrashCount = 0;

  for (let index = 0; index < payload.events.length; index += 1) {
    const rawEvent = payload.events[index];
    if (!rawEvent || typeof rawEvent !== "object") {
      rejected.push({ index, error: "invalid_event" });
      continue;
    }
    const category = typeof rawEvent.category === "string" ? rawEvent.category : "";
    const allowedNames = ANDROID_EVENTS_BY_CATEGORY[category];
    if (!allowedNames) {
      rejected.push({ index, error: "invalid_category" });
      continue;
    }
    const name = typeof rawEvent.name === "string" ? rawEvent.name : "";
    if (!allowedNames.has(name)) {
      rejected.push({ index, error: "invalid_event_name" });
      continue;
    }
    // OB-L3: fixed milestone only. Existing anonymous install index enables
    // distinct-install aggregation; ignore all client content/device fields.
    if (category === "onboarding") {
      if ((rawEvent.count ?? 1) !== 1) {
        rejected.push({ index, error: "invalid_onboarding_count" });
        continue;
      }
      prepared.push({ dataPoint: {
        indexes: [installId],
        blobs: ["onboarding", name, appVersion, "", "app", "", "", "", "", "", "", "", "", ""],
        doubles: [1, 0, 0],
      } });
      continue;
    }
    if (category === "learning") {
      if (name === "write_audit") {
        const audit = sanitizeWriteAudit(rawEvent.writeAudit);
        if (!audit) {
          rejected.push({ index, error: "invalid_write_audit" });
          continue;
        }
        prepared.push({dataPoint: {
          indexes: ["learning"],
          blobs: ["learning", name, appVersion, "", audit.outcome ? "my_foods" : "day_chat", audit.source,
            ...(audit.outcome ? [audit.outcome] : [])],
          doubles: [1, audit.checked, audit.duplicates, audit.unobserved,
            ...(audit.source !== "nutrition_sync" ? [audit.conflicts, audit.reconciled] : [])],
        }});
        continue;
      }
      if (name === "harness_execution") {
        const summary = sanitizeHarness(rawEvent.harness);
        if (!summary) {
          rejected.push({ index, error: "invalid_harness_summary" });
          continue;
        }
        prepared.push({ dataPoint: {
          indexes: ["learning"],
          blobs: ["learning", name, appVersion, "", "day_chat", summary.skill, String(summary.graphVersion),
            summary.mode, String(summary.skillVersion), "", "", "", "", "", "", summary.modelVersion],
          doubles: summary.values,
        } });
        continue;
      }
      const summary = sanitizeLearning(rawEvent.learning);
      if (!summary || (["superseded","action_executed"].includes(summary.outcome) && name !== "proposal_review") || (name === "message_outcome" && (summary.outcome !== "reply_ready" || summary.taskExecutions === 0 || summary.qualityObserved || summary.costMatched))) {
        rejected.push({ index, error: "invalid_learning_summary" });
        continue;
      }
      // No install/account identifier, country, device data, stack, or arbitrary content.
      prepared.push({ dataPoint: {
        indexes: ["learning"],
        blobs: ["learning", name, appVersion, "", summary.skill.startsWith("my_food_") ? "my_foods" : "day_chat", summary.skill, summary.promptVersion,
          summary.outcome, summary.tier, summary.initialRouteReason, summary.photoCount === null ? "" : String(summary.photoCount), summary.editBucket,
          summary.activeMs === null ? "" : "active_measured", "", summary.error, summary.modelVersion,
          name === "turn_execution" ? executionQuality(summary) : ""],
        doubles: [1, summary.activeMs ?? finiteMetric(rawEvent.durationMs ?? 0, 3_600_000), summary.firstTextMs ?? -1, ...summary.values,
          summary.retry ? 1 : 0, summary.knownCostMicros, summary.pricedCalls, summary.unknownCostCalls, summary.syncPending ? 1 : 0, summary.costMatched ? 1 : 0, summary.validationFailures, summary.taskExecutions, summary.taskComplete ? 1 : 0],
      } });
      continue;
    }
    const screen = typeof rawEvent.screen === "string" && ANDROID_SCREENS.has(rawEvent.screen)
      ? rawEvent.screen
      : "app";

    // OB-L7: only counts and an allow-listed prior version/screen; no OS diagnostics or logs.
    if (category === "process_exit") {
      const version = rawEvent.exitVersion;
      const count = rawEvent.count ?? 1;
      if (typeof version !== "string" ||
          (version !== "unknown" && !/^[0-9]{1,10}\.[0-9]{1,10}\.[0-9]{1,10}$/.test(version)) ||
          !Number.isSafeInteger(count) || count < 1 || count > 64 || sdkInt < 30) {
        rejected.push({ index, error: "invalid_process_exit" });
        continue;
      }
      prepared.push({ dataPoint: {
        indexes: [installId],
        blobs: [category, name, version, "", screen, "", "", "", "", "", "", "", "", ""],
        doubles: [count, 0, 0],
      } });
      continue;
    }

    let detail = "";
    let topFrame = "";
    let reason = "";
    let tier = "";
    /** @type {Record<string, unknown> | undefined} */
    let errorLog;

    if (category === "error" || category === "crash") {
      const errorCode =
        typeof rawEvent.errorCode === "string" && ALLOWED_ERROR_CODES.has(rawEvent.errorCode)
          ? rawEvent.errorCode
          : "unexpected";
      const exceptionClass = sanitizeExceptionClass(rawEvent.exceptionClass);
      detail = exceptionClass
        ? (errorCode ? `${errorCode}:${exceptionClass}` : exceptionClass).slice(0, 140)
        : errorCode;
      // OB-06a: listed codes only; anything else is stored as empty.
      reason = typeof rawEvent.reason === "string" && ALLOWED_ERROR_REASONS.has(rawEvent.reason) ? rawEvent.reason : "";
      tier = typeof rawEvent.tier === "string" && ALLOWED_MODEL_TIERS.has(rawEvent.tier) ? rawEvent.tier : "";
      const stack = sanitizeStackFrames(rawEvent.frames, "com.piyushdoorwar.ahaarly");
      topFrame = stack.topFrame;
      errorLog = {
        type: category === "crash" ? "android_crash" : "android_error",
        event: name,
        appVersion,
        sdkInt,
        screen,
        errorCode,
        reason: reason || undefined,
        tier: tier || undefined,
        exceptionClass: exceptionClass || undefined,
        topFrame: topFrame || undefined,
        frames: stack.frames,
      };
    } else {
      const candidateDetail = typeof rawEvent.detail === "string" ? rawEvent.detail : "";
      if (!ALLOWED_FEATURE_DETAILS.has(candidateDetail)) {
        rejected.push({ index, error: "invalid_event_detail" });
        continue;
      }
      detail = candidateDetail;
    }

    const count = Math.max(1, Math.min(10_000, Math.trunc(finiteMetric(rawEvent.count ?? 1, 10_000)) || 1));
    const durationMs = finiteMetric(rawEvent.durationMs ?? 0, 3_600_000);
    const secondary = category === "crash" ? 1 : finiteMetric(rawEvent.secondary ?? 0, 10_000);

    // OB-L15: device dimensions are accepted only on the lifecycle app_open event.
    const isAppOpen = category === "lifecycle" && name === "app_open";
    const manufacturer = isAppOpen ? sanitizeDeviceLabel(rawEvent.manufacturer) : "";
    const model = isAppOpen ? sanitizeDeviceLabel(rawEvent.model) : "";
    const language = isAppOpen ? sanitizeDeviceLanguage(rawEvent.language) : "";
    const formFactor = isAppOpen && ["phone", "tablet"].includes(rawEvent.formFactor)
      ? rawEvent.formFactor : "";

    // OB-L4: optional only on app_open; preserve legacy point shape.
    const age = rawEvent.installAgeBucket ?? "";
    const week = rawEvent.installCohortWeek ?? "";
    const day = rawEvent.returnDay ?? "";
    const retention = [];
    if (isAppOpen && (age !== "" || week !== "" || day !== "")) {
      const weekDate = typeof week === "string" && /^\d{4}-\d{2}-\d{2}$/.test(week)
        ? new Date(week + "T00:00:00Z") : new Date(NaN);
      const validWeek = Number.isFinite(weekDate.getTime()) && weekDate.getUTCFullYear() >= 1969 &&
        weekDate.toISOString().slice(0, 10) === week && weekDate.getUTCDay() === 1;
      const validMarker = (["0", "2-6", "14-29"].includes(age) && day === "") ||
        (age === "1" && day === "1") ||
        (age === "7-13" && ["", "7"].includes(day)) ||
        (age === "30+" && ["", "30"].includes(day));
      if (!validWeek || !validMarker || (rawEvent.count ?? 1) !== 1) {
        rejected.push({ index, error: "invalid_retention_age" });
        continue;
      }
      retention.push(age, week, day);
    }

    if (category === "error" || category === "crash") {
      errorOrCrashCount += 1;
      if (errorOrCrashCount > MAX_ERROR_EVENTS_PER_BATCH) {
        continue;
      }
    }

    prepared.push({
      dataPoint: {
        indexes: [installId],
        blobs: [category, name, appVersion, String(sdkInt), screen, detail, topFrame, reason, tier, country,
          manufacturer, model, language, formFactor, ...retention],
        doubles: [count, durationMs, secondary],
      },
      errorLog,
    });
  }

  if (prepared.length === 0 && rejected.length > 0) {
    return Response.json({ error: rejected[0].error, rejected }, { status: 400 });
  }

  if (prepared.length > 0 && env.ANDROID_DAILY_BUDGET && typeof env.ANDROID_DAILY_BUDGET.idFromName === "function") {
    const id = env.ANDROID_DAILY_BUDGET.idFromName("global");
    const stub = env.ANDROID_DAILY_BUDGET.get(id);
    const budgetResp = await stub.fetch("https://budget.internal/consume", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ count: prepared.length, limit: ANDROID_DAILY_POINT_BUDGET }),
    });
    if (budgetResp.ok) {
      const budget = await budgetResp.json();
      if (budget && budget.allowed === false) {
        return Response.json({ error: "daily_budget_exceeded" }, { status: 429 });
      }
    }
  }

  for (const item of prepared) {
    if (env.ANDROID_TELEMETRY && typeof env.ANDROID_TELEMETRY.writeDataPoint === "function") {
      env.ANDROID_TELEMETRY.writeDataPoint(item.dataPoint);
    }
    if (item.errorLog && shouldEmitAndroidErrorLog(item.errorLog)) {
      console.error(JSON.stringify(item.errorLog));
    }
  }

  return Response.json(
    rejected.length > 0
      ? { status: "accepted", written: prepared.length, rejected }
      : { status: "accepted", written: prepared.length },
    { status: 202 },
  );
}

/**
 * Handles POST /telemetry/v1/backend (`OB-01`..`OB-04`, `OB-07`).
 * @param {Request} request
 * @param {Record<string, any>} env
 * @returns {Promise<Response>}
 */
async function handleBackendTelemetry(request, env) {
  const expectedSecret = backendSecret(env);
  const authHeader = request.headers.get("authorization") || "";
  const bearerPrefix = "Bearer ";
  if (!expectedSecret || !authHeader.startsWith(bearerPrefix)) {
    return Response.json({ error: "unauthorized" }, { status: 401 });
  }
  const providedSecret = authHeader.slice(bearerPrefix.length).trim();
  if (!providedSecret || !(await verifyBearerSecret(providedSecret, expectedSecret))) {
    return Response.json({ error: "unauthorized" }, { status: 401 });
  }
  const { BACKEND_METRICS: metrics } = env;
  if (typeof metrics?.writeDataPoint !== "function") {
    return Response.json({ error: "telemetry_unavailable" }, { status: 503 });
  }

  const bodyResult = await readBoundedJsonText(request, MAX_BODY_BYTES);
  if (!bodyResult.ok) {
    return Response.json({ error: bodyResult.error }, { status: bodyResult.status });
  }

  let payload;
  try {
    payload = JSON.parse(bodyResult.text);
  } catch {
    return Response.json({ error: "invalid_json" }, { status: 400 });
  }

  if (!payload || typeof payload !== "object") {
    return Response.json({ error: "invalid_payload" }, { status: 400 });
  }

  const kind = typeof payload.kind === "string" ? payload.kind : "";
  if (!BACKEND_KINDS.has(kind)) {
    return Response.json({ error: "invalid_kind" }, { status: 400 });
  }

  const environment = scrubString(payload.environment || "production", 32) || "production";
  const version = VERSION_RE.test(String(payload.version || ""))
    ? String(payload.version)
    : "unknown";
  const route = scrubString(payload.route || "system", 120) || "system";
  const statusGroup = scrubString(payload.status || "ok", 32) || "ok";
  const catalogVersion = kind === "heartbeat" && typeof payload.metrics?.localFoodHits === "number";
  const exceptionClass = kind === "server_error" ? sanitizeExceptionClass(payload.exceptionClass) :
    catalogVersion ? "catalog_v2" : "";

  /** @type {number[]} */
  let doubles;
  if (kind === "heartbeat") {
    const m = payload.metrics && typeof payload.metrics === "object" ? payload.metrics : {};
    doubles = [
      finiteMetric(m.processCpuPct, 6400),
      finiteMetric(m.vmMemoryUsedPct, 100),
      finiteMetric(m.workingSetMb, 1_000_000),
      finiteMetric(m.gcHeapMb, 1_000_000),
      finiteMetric(m.gen2GcDelta, 1_000_000),
      finiteMetric(m.threadCount, 100_000),
      finiteMetric(m.threadPoolPending, 10_000_000),
      finiteMetric(m.vmDiskUsedPct, 100),
      m.postgresReady ? 1 : 0,
      finiteMetric(m.postgresLatencyMs, 600_000),
      finiteMetric(m.postgresConnections, 100_000),
      finiteMetric(m.postgresSizeMb, 10_000_000),
      finiteMetric(m.httpRequests, 100_000_000),
      finiteMetric(m.http5xx, 100_000_000),
      finiteMetric(m.http429, 100_000_000),
      finiteMetric(m.httpP95Ms, 600_000),
      finiteMetric(m.catalogHits, 100_000_000),
      finiteMetric(m.catalogMisses ?? m.catalogUpstreamFetches, 100_000_000),
      finiteMetric(m.catalogUnavailable ?? m.catalogUpstreamFailures, 100_000_000),
      finiteMetric(m.localFoodHits, 100_000_000),
    ];
  } else {
    const statusCode = finiteMetric(payload.statusCode ?? 500, 599);
    const stack = sanitizeStackFrames(payload.frames, "Ahaarly.Api");
    doubles = [1, statusCode];
    console.error(
      JSON.stringify({
        type: "backend_server_error",
        environment,
        version,
        route,
        status: statusGroup,
        statusCode,
        exceptionClass: exceptionClass || "Exception",
        topFrame: stack.topFrame || undefined,
        frames: stack.frames,
      }),
    );
  }

  metrics.writeDataPoint({
    indexes: [kind],
    blobs: [environment, version, route, statusGroup, exceptionClass],
    doubles,
  });

  // OB-L1: a separate, fixed-width gauge keeps the 20 heartbeat doubles unchanged.
  // Missing, malformed or inconsistent samples never turn into false zero counts.
  const a = payload.accounts;
  const accountCounts = kind === "heartbeat" && a && typeof a === "object" && !Array.isArray(a)
    ? [a.total, a.newToday, a.active1d, a.active7d, a.active30d] : [];
  const hasAccounts = accountCounts.length === 5 &&
    accountCounts.every(n => Number.isSafeInteger(n) && n >= 0 && n <= 100_000_000) &&
    accountCounts[1] <= accountCounts[0] && accountCounts[2] <= accountCounts[3] &&
    accountCounts[3] <= accountCounts[4] && accountCounts[4] <= accountCounts[0];
  if (hasAccounts) {
    metrics.writeDataPoint({ indexes: ["account_totals"], blobs: [environment], doubles: accountCounts });
  }
  // OB-L10: a distinct daily gauge, without changing heartbeat or account column meanings.
  const b = payload.business;
  const businessCounts = kind === "heartbeat" && b && typeof b === "object" && !Array.isArray(b)
    ? [b.accountCap, b.admitted, b.waitlisted, b.draftsSubmitted, b.draftsPending, b.draftsApproved, b.approvedProducts, b.reportsSubmitted, b.reportsPending, b.deletionsPending] : [];
  const hasBusiness = businessCounts.length === 10 &&
    businessCounts.every(n => Number.isSafeInteger(n) && n >= 0 && n <= 100_000_000) &&
    businessCounts[0] <= 100_000 &&
    businessCounts[4] + businessCounts[5] <= businessCounts[3] &&
    businessCounts[8] <= businessCounts[7];
  if (hasBusiness) {
    metrics.writeDataPoint({ indexes: ["business_totals"], blobs: [environment], doubles: businessCounts });
  }
  // AV-22: the previous UTC day's admin AI check totals, counts only.
  const c = payload.aiChecks;
  const aiCheckCounts = kind === "heartbeat" && c && typeof c === "object" && !Array.isArray(c)
    ? [c.checks, c.failed, c.suggestionsShown, c.applied, c.dropped, c.inputTokens, c.outputTokens, c.costMicroUsd] : [];
  const hasAiChecks = aiCheckCounts.length === 8 &&
    aiCheckCounts.every(n => Number.isSafeInteger(n) && n >= 0) &&
    aiCheckCounts.slice(0, 5).every(n => n <= 100_000_000) &&
    aiCheckCounts[1] <= aiCheckCounts[0];
  if (hasAiChecks) {
    metrics.writeDataPoint({ indexes: ["ai_check_totals"], blobs: [environment], doubles: aiCheckCounts });
  }
  // Account cap may be lowered below admitted count; do not reject legitimate over-cap gauges.
  // OB-L16: reserve points for the optional gauges; preserve overflow counts.
  const downloadLimit = MAX_DOWNLOAD_DIMENSIONS - (hasAccounts ? 1 : 0) - (hasBusiness ? 1 : 0) - (hasAiChecks ? 1 : 0);
  // OB-L16: authenticated heartbeat carries interval aggregates, not download records.
  if (kind === "heartbeat" && Array.isArray(payload.downloads)) {
    const seen = new Set();
    let dimensions = 0;
    let overflow = 0;
    for (const entry of payload.downloads.slice(0, 257)) {
      if (!entry || typeof entry !== "object") continue;
      const apkVersion = entry.version;
      const country = entry.country;
      const count = entry.count;
      if (typeof apkVersion !== "string" || apkVersion.length > 32 ||
          (apkVersion !== "other" && !/^[0-9]{1,10}\.[0-9]{1,10}\.[0-9]{1,10}$/.test(apkVersion)) ||
          apkVersion.trim() !== apkVersion ||
          typeof country !== "string" ||
          (country !== "" && (country.length !== 2 || !/^[A-Z]{2}$/.test(country) || country === "XX")) ||
          (apkVersion === "other" && country !== "") ||
          !Number.isSafeInteger(count) || count < 1 || count > 100_000_000) continue;
      const key = apkVersion + ":" + country;
      if (seen.has(key)) continue;
      seen.add(key);
      if (apkVersion === "other" || dimensions === downloadLimit) {
        overflow += count;
        continue;
      }
      dimensions++;
      metrics.writeDataPoint({
        indexes: ["apk_download"],
        blobs: [environment, apkVersion, country],
        doubles: [count],
      });
    }
    if (overflow > 0) {
      metrics.writeDataPoint({
        indexes: ["apk_download"],
        blobs: [environment, "other", ""],
        doubles: [overflow],
      });
    }
  }

  return Response.json({ status: "accepted" }, { status: 202 });
}

/**
 * OB-L18: a rejected Android batch is dropped by the app, so log the Worker's own machine error
 * code (never the payload or any client field) to make the rejection diagnosable.
 * @param {Response} response
 */
async function logAndroidRejection(response) {
  if (response.status !== 400 && response.status !== 413) return;
  let error = "unknown";
  try {
    const body = await response.clone().json();
    if (typeof body?.error === "string" && /^[a-z_]{1,48}$/.test(body.error)) error = body.error;
  } catch {
    // Keep "unknown": the body is ours, but a log line must never throw.
  }
  console.warn(JSON.stringify({ type: "android_telemetry_rejected", status: response.status, error }));
}

export default {
  /**
   * @param {Request} request
   * @param {Record<string, any>} env
   * @returns {Promise<Response>}
   */
  async fetch(request, env) {
    try {
      const url = new URL(request.url);

      if (request.method === "GET" && url.pathname === "/telemetry/health") {
        const ready = backendSecret(env) && typeof env.BACKEND_METRICS?.writeDataPoint === "function";
        return Response.json(
          { status: ready ? "ready" : "unavailable" },
          { status: ready ? 200 : 503, headers: { "Cache-Control": "no-store" } },
        );
      }

      if (request.method !== "POST") {
        return Response.json({ error: "method_not_allowed" }, { status: 405 });
      }

      const contentType = (request.headers.get("content-type") || "").toLowerCase();
      if (!contentType.includes("application/json")) {
        return Response.json({ error: "unsupported_media_type" }, { status: 415 });
      }

      if (url.pathname === "/telemetry/v1/android") {
        const response = await handleAndroidTelemetry(request, env);
        await logAndroidRejection(response);
        return response;
      }

      if (url.pathname === "/telemetry/v1/backend") {
        return await handleBackendTelemetry(request, env);
      }

      return Response.json({ error: "not_found" }, { status: 404 });
    } catch (err) {
      const exceptionClass = err instanceof Error ? sanitizeExceptionClass(err.name) : "Error";
      console.error(
        JSON.stringify({
          type: "telemetry_worker_error",
          exceptionClass,
          path: new URL(request.url).pathname,
        }),
      );
      return Response.json({ error: "internal_error" }, { status: 500 });
    }
  },
};
