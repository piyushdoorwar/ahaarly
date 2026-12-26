// OB-02, OB-06, OB-07: Allow-lists and PII/secret scrubber for first-party telemetry.

export const UUID_V4_RE =
  /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;

// TEL-8: SemVer-like only (for example 1.2.3, 1.2.3-rc.1, 0.0.0-dev) so the dimension stays bounded.
export const VERSION_RE = /^\d{1,4}\.\d{1,4}\.\d{1,4}(?:[-+][0-9A-Za-z.-]{1,20})?$/;

export const ANDROID_SCREENS = new Set([
  "day_chat",
  "my_foods",
  "barcode",
  "dashboard",
  "settings",
  "backup",
  "auth",
  "update",
  "app",
]);

/** @type {Record<string, ReadonlySet<string>>} */
export const ANDROID_EVENTS_BY_CATEGORY = {
  lifecycle: new Set(["app_open"]),
  onboarding: new Set(["signed_in", "key_saved", "first_message", "first_log_confirmed",
            "hc_permission_granted", "first_drink", "first_my_food"]),
  learning: new Set(["turn_execution", "proposal_review", "message_outcome", "harness_execution", "write_audit"]),
  feature: new Set([
    "dashboard_opened",
    "chat_message_sent",
    "lookup_tool_used",
    "proposal_confirmed",
    "my_food_saved",
    "barcode_lookup",
    "backup_completed",
    "update_action",
  ]),
  health_connect: new Set(["hc_read", "hc_write"]),
  error: new Set([
    "claude_error",
    "backend_error",
    "hc_error",
    "drive_backup_error",
    "update_error",
    "database_error",
  ]),
  crash: new Set(["uncaught_exception"]),
  process_exit: new Set(["anr_exit", "low_memory_exit"]),
};

export const ALLOWED_FEATURE_DETAILS = new Set([
  "",
  "text_only",
  "with_photo",
  "with_dictation",
  "photo_and_dictation",
  "search_my_foods",
  "search_catalog",
  "get_food_log",
  "get_health_data",
  "food",
  "drink",
  "ai_chat",
  "barcode",
  "manual_edit",
  "scan_hit",
  "scan_miss",
  "manual_hit",
  "manual_miss",
  "lookup_error",
  "nutrition",
  "hydration",
  "steps",
  "weight",
  "height",
  "body_fat",
  "active_calories",
  "exercise",
  "manual_export",
  "manual_import",
  "drive_auto",
  "drive_restore",
  "available",
  "installed",
  "cancelled",
  "failed",
]);

export const ALLOWED_ERROR_CODES = new Set([
  "",
  "http_400",
  "http_401",
  "http_403",
  "http_404",
  "http_429",
  "http_500",
  "http_502",
  "http_503",
  "timeout",
  "network",
  "permission_denied",
  "schema_invalid",
  "hash_mismatch",
  "db_damaged",
  "db_upgrade_failed",
  "db_open_failed",
  "unexpected",
]);

/** OB-06a: reason codes for failed Claude requests, mirrored from ClaudeErrorReason.kt. */
export const ALLOWED_ERROR_REASONS = new Set([
  "grammar_too_large",
  "prompt_too_long",
  "invalid_tool_schema",
  "invalid_request",
  "model_not_found",
  "auth",
  "rate_limited",
  "overloaded",
  "server_error",
  "interrupted",
  "network",
  "other",
]);

/** OB-06a: model tiers a failed Claude request can report (MR-03). */
export const ALLOWED_MODEL_TIERS = new Set(["fast", "deep"]);

export const BACKEND_KINDS = new Set(["heartbeat", "server_error"]);

const SECRET_PATTERNS = [
  /sk-ant-[A-Za-z0-9_-]+/gi,
  /\bBearer\s+[A-Za-z0-9._~+/=-]+/gi,
  /\beyJ[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}\b/g,
  /[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}/g,
  /\bcontent:\/\/[^\s"'<>]+/gi,
  /\/data\/(?:user|data)\/[^\s"'<>]+/gi,
  /\b\d{8,14}\b/g,
];

/**
 * Scrubs secret patterns, emails, device URIs, and GTIN barcodes from a string,
 * and caps length to maxLen characters.
 * @param {unknown} input
 * @param {number} maxLen
 * @returns {string}
 */
export function scrubString(input, maxLen = 160) {
  if (typeof input !== "string" || input.length === 0) {
    return "";
  }
  let cleaned = input.replace(/[\r\n\t]+/g, " ").trim();
  for (const pattern of SECRET_PATTERNS) {
    cleaned = cleaned.replace(pattern, "[REDACTED]");
  }
  if (cleaned.length > maxLen) {
    cleaned = cleaned.slice(0, maxLen);
  }
  return cleaned;
}

/** OB-L15: mirror Android's printable, bounded, secret-scrubbed device labels. */
export function sanitizeDeviceLabel(raw) {
  if (typeof raw !== "string") return "";
  const trimmed = raw.trim();
  if (/[^ -~]/.test(trimmed)) return "";
  if (scrubString(trimmed, trimmed.length) !== trimmed || trimmed.includes("[REDACTED]")) return "";
  return trimmed.slice(0, 40).trimEnd();
}

export function sanitizeDeviceLanguage(raw) {
  return typeof raw === "string" && raw.length === 2 && /^[a-z]{2}$/.test(raw) ? raw : "";
}

/**
 * Sanitizes an exception class name (never includes Throwable.message).
 * @param {unknown} rawClass
 * @returns {string}
 */
export function sanitizeExceptionClass(rawClass) {
  if (typeof rawClass !== "string" || rawClass.length === 0) {
    return "";
  }
  const token = scrubString(rawClass, 120).split(/[:\s]/)[0] ?? "";
  return /^[A-Za-z0-9_.$]{1,120}$/.test(token) ? token : "Exception";
}

/**
 * Sanitizes up to 40 structured stack frames and returns compact formatted frames
 * capped at 8 KB total, plus the top application frame (`Class.method:line`).
 * @param {unknown} framesInput
 * @param {string} appPackagePrefix
 * @returns {{ frames: string[], topFrame: string }}
 */
export function sanitizeStackFrames(framesInput, appPackagePrefix = "") {
  if (!Array.isArray(framesInput)) {
    return { frames: [], topFrame: "" };
  }
  /** @type {string[]} */
  const frames = [];
  let topFrame = "";
  let totalBytes = 0;

  for (const item of framesInput.slice(0, 40)) {
    if (!item || typeof item !== "object") {
      continue;
    }
    const className = scrubString(item.className, 140).replace(/[^A-Za-z0-9_.$<>]/g, "");
    const methodName = scrubString(item.methodName, 80).replace(/[^A-Za-z0-9_$<>-]/g, "");
    const fileName = scrubString(item.fileName, 80).replace(/[^A-Za-z0-9_.-]/g, "");
    const line =
      typeof item.lineNumber === "number" &&
      Number.isInteger(item.lineNumber) &&
      item.lineNumber >= 0 &&
      item.lineNumber <= 1_000_000
        ? item.lineNumber
        : 0;
    if (!className && !methodName) {
      continue;
    }
    const shortClass = className.split(".").pop() || className;
    const formatted = `${className}.${methodName || "?"}(${fileName || "Unknown"}:${line})`;
    if (totalBytes + formatted.length > 8000) {
      break;
    }
    totalBytes += formatted.length + 1;
    frames.push(formatted);
    if (!topFrame && (!appPackagePrefix || className.startsWith(appPackagePrefix))) {
      topFrame = `${shortClass}.${methodName || "?"}:${line}`.slice(0, 120);
    }
  }

  if (!topFrame && frames.length > 0) {
    const first = framesInput[0];
    // TEL-2: apply the same character filter as the main loop; the raw class name may be free text.
    const cls = scrubString(first?.className, 140).replace(/[^A-Za-z0-9_.$<>]/g, "").split(".").pop() || "Unknown";
    const fn = scrubString(first?.methodName, 80).replace(/[^A-Za-z0-9_$<>-]/g, "") || "?";
    const ln =
      typeof first?.lineNumber === "number" && Number.isInteger(first.lineNumber) && first.lineNumber >= 0
        ? first.lineNumber
        : 0;
    topFrame = `${cls}.${fn}:${ln}`.slice(0, 120);
  }

  return { frames, topFrame };
}

/**
 * Coerces a numeric metric into a finite non-negative number (or fallback 0).
 * @param {unknown} value
 * @param {number} max
 * @returns {number}
 */
export function finiteMetric(value, max = 1e12) {
  if (typeof value !== "number" || !Number.isFinite(value) || value < 0) {
    return 0;
  }
  return Math.min(value, max);
}


// RSI-01/02: fixed categories only. Missing or malformed aggregates are not successes.
export function sanitizeLearning(raw) {
  if (!raw || typeof raw !== "object" || Array.isArray(raw)) return null;
  const skills = ["unknown", "reply", "food_proposal", "meal_plan", "app_action", "choice", "my_food_draft", "my_food_reply", "my_food_choice", "my_food_editor"];
  const outcomes = ["proposal_ready", "reply_ready", "unresolved", "invalid", "denied", "cancelled", "provider_failure", "local_failure", "confirmed", "user_edited", "discarded", "superseded", "action_executed", "review_blocked"];
  const errors = new Set(["", "correction_limit", "lookup_limit", "plan_meal_obsolete", "refused", "cut_off", "stopped", "local_failure", ...ALLOWED_ERROR_REASONS]);
  const {skill = "unknown", outcome = "unresolved", promptVersion = "", tier = "", error = ""} = raw;
  if (!skills.includes(skill) || !outcomes.includes(outcome) || !errors.has(error)) return null;
  if (typeof promptVersion !== "string" || (promptVersion !== "" && !/^20[0-9]{2}-[0-9]{2}-[0-9]{2}\.[0-9]{1,3}$/.test(promptVersion))) return null;
  if (tier !== "" && !ALLOWED_MODEL_TIERS.has(tier)) return null;
  const values = [];
  for (const key of ["attempts", "lookups", "corrections", "escalations", "inputTokens", "outputTokens", "cacheWriteTokens", "cacheReadTokens"]) {
    const n = raw[key] ?? 0;
    if (!Number.isInteger(n) || n < 0 || n > (key.endsWith("Tokens") ? 100_000_000 : 32)) return null;
    values.push(n);
  }
  const {retry = false, modelVersion = "", knownCostMicros = 0, pricedCalls = 0, unknownCostCalls = 0, syncPending = false, costMatched = false, validationFailures = 0, taskExecutions = 0, taskComplete = false, qualityObserved = false} = raw;
  const models = ["", "unknown", "mixed", "claude-haiku-5-5", "claude-haiku-4-5", "claude-haiku-4-5-20251001", "claude-sonnet-4-5", "claude-sonnet-4-5-20250929", "claude-sonnet-4-6", "claude-sonnet-5", "claude-sonnet-5-5"];
  if (!models.includes(modelVersion) || typeof retry !== "boolean" || typeof syncPending !== "boolean" ||
      !Number.isInteger(knownCostMicros) || knownCostMicros < 0 || knownCostMicros > 1_000_000_000 ||
      [pricedCalls, unknownCostCalls].some(n => !Number.isInteger(n) || n < 0 || n > 32)) return null;
  if (typeof costMatched !== "boolean" || (costMatched && !["confirmed","discarded","superseded"].includes(outcome)) ||
      !Number.isInteger(validationFailures) || validationFailures < 0 || validationFailures > 32) return null;
  if (!Number.isInteger(taskExecutions) || taskExecutions < 0 || taskExecutions > 32 ||
      typeof taskComplete !== "boolean" || (taskComplete && taskExecutions === 0) ||
      (taskExecutions > 0 && !(outcome === "reply_ready" || (["confirmed","discarded","superseded"].includes(outcome) && costMatched)))) return null;
  if (typeof qualityObserved !== "boolean" || (qualityObserved && ["confirmed","user_edited","discarded","superseded","action_executed","review_blocked"].includes(outcome))) return null;
  const {initialRouteReason = "", firstTextMs = null, photoCount = null, activeMs = null, editBucket = ""} = raw;
  if (!["", "text", "photo", "escalation"].includes(initialRouteReason) ||
      (initialRouteReason !== "" && values[0] === 0) ||
      (firstTextMs !== null && (initialRouteReason === "" || !Number.isInteger(firstTextMs) || firstTextMs < 0 || firstTextMs > 3_600_000)) ||
      (["confirmed","discarded","superseded"].includes(outcome) && initialRouteReason !== "" && !costMatched) ||
      (["user_edited","review_blocked"].includes(outcome) && initialRouteReason !== "") ||
      (photoCount !== null && (!Number.isInteger(photoCount) || photoCount < 0 || photoCount > 32)) ||
      (activeMs !== null && (!Number.isInteger(activeMs) || activeMs < 0 || activeMs > 3_600_000)) ||
      (firstTextMs !== null && activeMs !== null && firstTextMs > activeMs) ||
      !["","0","<10%","10-30%",">30%"].includes(editBucket) ||
      (editBucket !== "" && outcome !== "user_edited")) return null;
  if (outcome === "superseded" && (!costMatched || skill !== "my_food_draft")) return null;
  if (outcome === "action_executed" && (skill !== "app_action" || promptVersion !== "" || tier !== "" ||
      error !== "" || retry || modelVersion !== "" || knownCostMicros !== 0 || pricedCalls !== 0 ||
      unknownCostCalls !== 0 || syncPending || costMatched || validationFailures !== 0 || taskExecutions !== 0 ||
      taskComplete || qualityObserved || initialRouteReason !== "" || firstTextMs !== null ||
      photoCount !== null || activeMs !== null || editBucket !== "" || values.some(n => n !== 0))) return null;
  return {initialRouteReason, firstTextMs, photoCount, activeMs, editBucket, skill, outcome, promptVersion, tier, error, values, retry, modelVersion, knownCostMicros, pricedCalls, unknownCostCalls, syncPending, costMatched, validationFailures, taskExecutions, taskComplete, qualityObserved};
}

// RSI-03: an observed execution is not evidence of verified task correctness.
export function executionQuality(summary) {
  if (!summary.qualityObserved) return "unobserved";
  const [attempts,,corrections] = summary.values;
  if (attempts === 0) return "unobserved";
  if (summary.outcome === "cancelled") return "cancelled";
  if (!["proposal_ready","reply_ready"].includes(summary.outcome)) return "not_ready";
  if (["choice","my_food_choice","app_action"].includes(summary.skill)) return "review_or_choice";
  if (["unknown","my_food_editor"].includes(summary.skill) || attempts === 0) return "unobserved";
  if (corrections > 0 || summary.validationFailures > 0) return "recovered_ready";
  return attempts === 1 ? "first_pass_ready" : "multi_call_ready";
}

// RSI-03: actual persisted identity observations, not blocked attempts.
export function sanitizeWriteAudit(raw) {
  if (!raw || typeof raw !== "object" || Array.isArray(raw)) return null;
  const {checked, duplicates, unobserved, source = "nutrition_sync", conflicts = 0, reconciled = 0, outcome = ""} = raw;
  if ([checked, duplicates, unobserved, conflicts, reconciled].some(n=>!Number.isInteger(n)||n<0||n>10000) ||
      duplicates>checked || checked+unobserved<1 || checked+unobserved>10000 ||
      !["nutrition_sync","hydration_sync","my_food_save","my_food_edit","catalog_delivery"].includes(source) || conflicts+reconciled>checked+unobserved ||
      (source==="nutrition_sync" && (conflicts!==0 || reconciled!==0)) ||
      (source==="hydration_sync" && duplicates>conflicts)) return null;
  if (source === "nutrition_sync" || source === "hydration_sync") {
    if (outcome !== "") return null;
  } else {
    const allowed = source === "my_food_save"
      ? ["acknowledged","reconciled","receipt_conflict","uncertain"]
      : source === "my_food_edit"
        ? ["acknowledged","already_matches","receipt_conflict","uncertain"]
        : ["acknowledged","already_listed","blocked","retry_pending","receipt_conflict","uncertain"];
    if (!allowed.includes(outcome)) return null;
    const matched = outcome === "reconciled" ? 1 : 0;
    if (checked !== matched || duplicates !== 0 || unobserved !== 1-matched ||
        conflicts !== (outcome === "receipt_conflict" ? 1 : 0) || reconciled !== matched) return null;
  }
  return {checked, duplicates, unobserved, source, conflicts, reconciled, outcome};
}

// RSI-21: independent wire layout within the existing anonymous learning pipeline.
// Reconstruct every value explicitly. Missing measured values use -1 in storage.
export function sanitizeHarness(raw) {
  if (!raw || typeof raw !== "object" || Array.isArray(raw)) return null;
  const {skill, graphVersion, skillVersion, mode, modelVersion} = raw;
  if (!["food_log", "saved_food_lookup"].includes(skill) || graphVersion !== 1 || skillVersion !== 1 ||
      !["baseline", "optimized"].includes(mode) || typeof modelVersion !== "string" || !modelVersion ||
      !sanitizeLearning({modelVersion})) return null;
  const counts = ["eligible", "executed", "skipped", "fallbacks", "invalidations",
    "guardContext", "guardAccess", "guardBudget", "guardAmbiguity", "guardResult"];
  if (counts.some(k => !Number.isInteger(raw[k]) || raw[k] < 0 || raw[k] > 32)) return null;
  const guards = counts.slice(5).reduce((sum, k) => sum + raw[k], 0);
  if (guards > 32 || raw.executed > raw.eligible || raw.skipped > raw.executed ||
      (mode === "baseline" && (raw.executed !== 0 || raw.skipped !== 0))) return null;
  const limits = {providerCalls: 32, totalTokens: 400_000_000, costMicros: 1_000_000_000,
    latencyMs: 3_600_000, corrections: 32, duplicates: 32};
  for (const [key, max] of Object.entries(limits)) {
    const n = raw[key];
    if (n !== null && n !== undefined && (!Number.isInteger(n) || n < 0 || n > max)) return null;
  }
  if (raw.successful != null && typeof raw.successful !== "boolean") return null;
  if (raw.providerCalls === 0 && ((raw.totalTokens ?? 0) !== 0 || (raw.costMicros ?? 0) !== 0)) return null;
  return {skill, graphVersion, skillVersion, mode, modelVersion,
    values: [1, raw.latencyMs ?? -1, ...counts.map(k => raw[k]),
      raw.providerCalls ?? -1, raw.totalTokens ?? -1, raw.costMicros ?? -1,
      raw.successful == null ? -1 : Number(raw.successful), raw.corrections ?? -1, raw.duplicates ?? -1]};
}
