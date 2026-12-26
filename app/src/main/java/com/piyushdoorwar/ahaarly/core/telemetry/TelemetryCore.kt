package com.piyushdoorwar.ahaarly.core.telemetry

import java.io.IOException
import java.net.SocketTimeoutException
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** OB-05..OB-07: Pure-Kotlin wire models, allow-lists, and PII/secret scrubber for app telemetry. */
object TelemetryConfig {
    const val ENDPOINT = "https://ahaarly.com/telemetry/v1/android"
    const val MAX_QUEUED_EVENTS = 100
    const val MAX_QUEUE_BYTES = 64 * 1024
    const val MAX_BATCH_SIZE = 25
    const val MAX_CRASH_BYTES = 16 * 1024
    const val MAX_STACK_FRAMES = 40
    const val MAX_STACK_BYTES = 8_000
    const val FLUSH_INTERVAL_MS = 15L * 60L * 1_000L
    /** OB-06b: errors and crashes upload within this long, at most one such upload per interval. */
    const val ERROR_FLUSH_MS = 60L * 1_000L

    /**
     * OB-06b: when the foreground loop should next upload. Errors pull the regular
     * [FLUSH_INTERVAL_MS] schedule forward to one minute after the last attempt.
     */
    fun nextUploadAt(lastAttemptMs: Long?, scheduledMs: Long, errorPending: Boolean): Long =
        if (!errorPending || lastAttemptMs == null) scheduledMs
        else minOf(scheduledMs, lastAttemptMs + ERROR_FLUSH_MS)

    fun isUploadEligibleVersion(appVersion: String): Boolean {
        val trimmed = appVersion.trim()
        if (trimmed.isEmpty() || trimmed.equals("dev", ignoreCase = true) || trimmed.equals("unknown", ignoreCase = true)) {
            return false
        }
        return !trimmed.endsWith("-dev", ignoreCase = true)
    }

    fun isAllowedEndpoint(url: String): Boolean = url == ENDPOINT
}

@Serializable
data class TelemetryStackFrame(
    val className: String,
    val methodName: String,
    val fileName: String = "",
    val lineNumber: Int = 0,
)

/** RSI-03: only counts of actually observed persisted record identities. */
@Serializable
data class WriteAuditSummary(
    val checked: Int, val duplicates: Int, val unobserved: Int,
    val source: String = "nutrition_sync", val conflicts: Int = 0, val reconciled: Int = 0,
    val outcome: String = "",
) {
    fun sanitized(): WriteAuditSummary? = takeIf {
        checked in 0..10_000 && duplicates in 0..checked && unobserved in 0..10_000 &&
            checked + unobserved in 1..10_000 &&
            source in setOf("nutrition_sync", "hydration_sync", "my_food_save", "my_food_edit", "catalog_delivery") &&
            conflicts in 0..10_000 && reconciled in 0..10_000 &&
            conflicts + reconciled <= checked + unobserved &&
            (source != "nutrition_sync" || conflicts == 0 && reconciled == 0) &&
            (source != "hydration_sync" || duplicates <= conflicts) &&
            if (source in setOf("nutrition_sync", "hydration_sync")) outcome.isEmpty()
            else this == writeAttemptAudit(source, outcome)
    }
}

/** Local/remote operation decisions are not independent duplicate checks. Only an
 * exact matching persisted local receipt is checked; all other targets are unobserved. */
internal fun writeAttemptAudit(source: String, outcome: String): WriteAuditSummary? {
    val allowed = when (source) {
        "my_food_save" -> setOf("acknowledged", "reconciled", "receipt_conflict", "uncertain")
        "my_food_edit" -> setOf("acknowledged", "already_matches", "receipt_conflict", "uncertain")
        "catalog_delivery" -> setOf("acknowledged", "already_listed", "blocked", "retry_pending", "receipt_conflict", "uncertain")
        else -> return null
    }
    if (outcome !in allowed) return null
    val matched = outcome == "reconciled"
    return WriteAuditSummary(checked = if (matched) 1 else 0, duplicates = 0,
        unobserved = if (matched) 0 else 1, source = source,
        conflicts = if (outcome == "receipt_conflict") 1 else 0,
        reconciled = if (matched) 1 else 0, outcome = outcome)
}

@Serializable
data class TelemetryEvent(
    val category: String,
    val name: String,
    val screen: String = "app",
    val detail: String = "",
    val errorCode: String = "",
    val exceptionClass: String = "",
    val frames: List<TelemetryStackFrame> = emptyList(),
    val count: Int = 1,
    val durationMs: Double = 0.0,
    val secondary: Double = 0.0,
    /** OB-06a: a ClaudeErrorReason code, empty for other events. */
    val reason: String = "",
    /** OB-06a: model tier of a failed Claude request (`fast` or `deep`), else empty. */
    val tier: String = "",
    /** OB-L15: optional coarse device metadata, only for app_open. */
    val manufacturer: String = "",
    val model: String = "",
    val language: String = "",
    val formFactor: String = "",
    val learning: LearningSummary? = null,
    val harness: HarnessTelemetrySummary? = null,
    val writeAudit: WriteAuditSummary? = null,
    /** OB-L7: version of the exited process, never the version uploading its history. */
    val exitVersion: String = "",
    /** OB-L4: coarse UTC consent-epoch age and week, exact checkpoint only. */
    val installAgeBucket: String = "",
    val installCohortWeek: String = "",
    val returnDay: String = "",
)

@Serializable
data class TelemetryBatch(
    val installId: String,
    val appVersion: String,
    val sdkInt: Int,
    val events: List<TelemetryEvent>,
)

object TelemetryScrubber {
    private val json = Json { encodeDefaults = false; ignoreUnknownKeys = true }

    private val uuidV4Regex =
        Regex("^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$", RegexOption.IGNORE_CASE)

    val allowedScreens = setOf(
        "day_chat",
        "my_foods",
        "barcode",
        "dashboard",
        "settings",
        "backup",
        "auth",
        "update",
        "app",
    )

    val eventsByCategory: Map<String, Set<String>> = mapOf(
        "lifecycle" to setOf("app_open"),
        "onboarding" to setOf("signed_in", "hosted_ai_intro_seen", "first_message", "first_log_confirmed",
            "hc_permission_granted", "first_drink", "first_my_food"),
        "learning" to setOf("turn_execution", "proposal_review", "message_outcome", "harness_execution", "write_audit"),
        "feature" to setOf(
            "dashboard_opened",
            "chat_message_sent",
            "lookup_tool_used",
            "proposal_confirmed",
            "my_food_saved",
            "barcode_lookup",
            "backup_completed",
            "update_action",
        ),
        "health_connect" to setOf("hc_read", "hc_write"),
        "error" to setOf(
            "claude_error",
            "backend_error",
            "hc_error",
            "drive_backup_error",
            "update_error",
            "database_error",
        ),
        "crash" to setOf("uncaught_exception"),
        "process_exit" to setOf("anr_exit", "low_memory_exit"),
    )

    val allowedFeatureDetails = setOf(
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
    )

    val allowedErrorCodes = setOf(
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
    )

    private val secretPatterns = listOf(
        Regex("sk-ant-[A-Za-z0-9_-]+", RegexOption.IGNORE_CASE),
        Regex("\\bBearer\\s+[A-Za-z0-9._~+/=-]+", RegexOption.IGNORE_CASE),
        Regex("\\beyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\b"),
        Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}"),
        Regex("\\bcontent://[^\\s\"'<>]+", RegexOption.IGNORE_CASE),
        Regex("/data/(?:user|data)/[^\\s\"'<>]+", RegexOption.IGNORE_CASE),
        Regex("\\b\\d{8,14}\\b"),
    )

    private val exceptionClassPattern = Regex("^[A-Za-z0-9_.\$]{1,120}$")
    private val classTokenClean = Regex("[^A-Za-z0-9_.\$<>]")
    private val methodTokenClean = Regex("[^A-Za-z0-9_\$<>-]")
    private val fileTokenClean = Regex("[^A-Za-z0-9_.-]")

    /** OB-L15: drop suspicious labels before truncation; mirror the Worker. */
    fun sanitizeDeviceLabel(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.any { it !in ' '..'~' }) return ""
        if (scrubString(trimmed, trimmed.length) != trimmed || "[REDACTED]" in trimmed) return ""
        return trimmed.take(40).trimEnd()
    }

    fun sanitizeDeviceLanguage(raw: String): String =
        raw.takeIf { it.length == 2 && it.all { ch -> ch in 'a'..'z' } }.orEmpty()

    fun deviceFormFactor(smallestWidthDp: Int): String = when {
        smallestWidthDp >= 600 -> "tablet"
        smallestWidthDp > 0 -> "phone"
        else -> ""
    }

    fun isValidInstallId(id: String?): Boolean = !id.isNullOrBlank() && uuidV4Regex.matches(id.trim())

    fun scrubString(raw: String?, maxLen: Int = 160): String {
        if (raw.isNullOrEmpty()) return ""
        var cleaned = raw.replace(Regex("[\\r\\n\\t]+"), " ").trim()
        for (pattern in secretPatterns) {
            cleaned = pattern.replace(cleaned, "[REDACTED]")
        }
        return if (cleaned.length > maxLen) cleaned.take(maxLen) else cleaned
    }

    fun sanitizeExceptionClass(rawClass: String?): String {
        if (rawClass.isNullOrBlank()) return ""
        val firstToken = scrubString(rawClass, 120).split(':', ' ').firstOrNull().orEmpty()
        return if (exceptionClassPattern.matches(firstToken)) firstToken else "Exception"
    }

    /** OB-07: Never reads Throwable.message; extracts only exception class name and stack frames. */
    fun extractStackFrames(throwable: Throwable): List<TelemetryStackFrame> {
        val frames = mutableListOf<TelemetryStackFrame>()
        var bytes = 0
        for (element in throwable.stackTrace) {
            if (frames.size >= TelemetryConfig.MAX_STACK_FRAMES) break
            val cls = scrubString(element.className, 140).replace(classTokenClean, "")
            val method = scrubString(element.methodName, 80).replace(methodTokenClean, "")
            val file = scrubString(element.fileName, 80).replace(fileTokenClean, "")
            val line = element.lineNumber.coerceAtLeast(0)
            if (cls.isEmpty() && method.isEmpty()) continue
            val approxBytes = cls.length + method.length + file.length + 40
            if (bytes + approxBytes > TelemetryConfig.MAX_STACK_BYTES) break
            bytes += approxBytes
            frames += TelemetryStackFrame(cls, method, file, line)
        }
        return frames
    }

    fun classifyErrorCode(throwable: Throwable, httpStatus: Int? = null): String {
        if (httpStatus != null) {
            val code = "http_$httpStatus"
            if (code in allowedErrorCodes) return code
            if (httpStatus in 500..599) return "http_503"
            if (httpStatus in 400..499) return "http_400"
        }
        return when (throwable) {
            is SocketTimeoutException -> "timeout"
            is SecurityException -> "permission_denied"
            is SerializationException -> "schema_invalid"
            is IOException -> "network"
            else -> "unexpected"
        }
    }

    fun sanitizeEvent(event: TelemetryEvent): TelemetryEvent? {
        val allowedNames = eventsByCategory[event.category] ?: return null
        if (event.name !in allowedNames) return null
        val screen = if (event.screen in allowedScreens) event.screen else "app"
        val count = event.count.coerceIn(1, 10_000)
        val durationMs = if (event.durationMs.isFinite() && event.durationMs >= 0.0) {
            event.durationMs.coerceAtMost(3_600_000.0)
        } else 0.0
        val secondary = if (event.category == "crash") {
            1.0
        } else if (event.secondary.isFinite() && event.secondary >= 0.0) {
            event.secondary.coerceAtMost(10_000.0)
        } else 0.0

        if (event.category == "onboarding") {
            if (event.count != 1) return null
            return TelemetryEvent("onboarding", event.name)
        }

        if (event.category == "process_exit") {
            if (event.count !in 1..ExitHistory.MAX_RECORDS || !ExitHistory.isVersion(event.exitVersion)) return null
            return TelemetryEvent("process_exit", event.name, screen = screen,
                count = event.count, exitVersion = event.exitVersion)
        }

        if (event.category == "learning") {
            if (event.name == "write_audit") {
                val audit = event.writeAudit?.sanitized() ?: return null
                return TelemetryEvent("learning", "write_audit",
                    screen = if (audit.source in setOf("my_food_save", "my_food_edit", "catalog_delivery")) "my_foods" else "day_chat", writeAudit = audit)
            }
            if (event.name == "harness_execution") {
                val harness = event.harness?.sanitized() ?: return null
                return TelemetryEvent("learning", "harness_execution", screen = "day_chat", harness = harness)
            }
            val summary = event.learning?.sanitized() ?: return null
            if (summary.outcome in setOf("superseded", "action_executed") && event.name != "proposal_review") return null
            if (event.name == "message_outcome" && (summary.outcome != "reply_ready" || summary.taskExecutions == 0 || summary.qualityObserved || summary.costMatched)) return null
            return TelemetryEvent("learning", event.name, screen = if (summary.skill.startsWith("my_food_")) "my_foods" else "day_chat", count = 1,
                durationMs = durationMs, learning = summary)
        }
        return if (event.category == "error" || event.category == "crash") {
            val safeErrorCode = if (event.errorCode in allowedErrorCodes) event.errorCode else "unexpected"
            val safeException = sanitizeExceptionClass(event.exceptionClass)
            val safeFrames = sanitizeFrames(event.frames)
            TelemetryEvent(
                category = event.category,
                name = event.name,
                screen = screen,
                errorCode = safeErrorCode,
                exceptionClass = safeException,
                frames = safeFrames,
                count = count,
                durationMs = durationMs,
                secondary = secondary,
                reason = event.reason.takeIf { it in ClaudeErrorReason.all }.orEmpty(),
                tier = event.tier.takeIf { it in ClaudeErrorReason.tiers }.orEmpty(),
            )
        } else {
            if (event.detail !in allowedFeatureDetails) return null
            val isAppOpen = event.category == "lifecycle" && event.name == "app_open"
            val hasAge = event.installAgeBucket.isNotEmpty() || event.installCohortWeek.isNotEmpty() || event.returnDay.isNotEmpty()
            val keepAge = isAppOpen && hasAge
            if (keepAge && !RetentionAge.valid(event.installAgeBucket, event.installCohortWeek, event.returnDay)) return null
            TelemetryEvent(
                category = event.category,
                name = event.name,
                screen = screen,
                detail = event.detail,
                count = count,
                durationMs = durationMs,
                secondary = secondary,
                manufacturer = if (isAppOpen) sanitizeDeviceLabel(event.manufacturer) else "",
                model = if (isAppOpen) sanitizeDeviceLabel(event.model) else "",
                language = if (isAppOpen) sanitizeDeviceLanguage(event.language) else "",
                formFactor = event.formFactor.takeIf { isAppOpen && it in setOf("phone", "tablet") }.orEmpty(),
                installAgeBucket = event.installAgeBucket.takeIf { keepAge }.orEmpty(),
                installCohortWeek = event.installCohortWeek.takeIf { keepAge }.orEmpty(),
                returnDay = event.returnDay.takeIf { keepAge }.orEmpty(),
            )
        }
    }

    private fun sanitizeFrames(rawFrames: List<TelemetryStackFrame>): List<TelemetryStackFrame> {
        val out = mutableListOf<TelemetryStackFrame>()
        var bytes = 0
        for (item in rawFrames.take(TelemetryConfig.MAX_STACK_FRAMES)) {
            val cls = scrubString(item.className, 140).replace(classTokenClean, "")
            val method = scrubString(item.methodName, 80).replace(methodTokenClean, "")
            val file = scrubString(item.fileName, 80).replace(fileTokenClean, "")
            val line = item.lineNumber.coerceIn(0, 1_000_000)
            if (cls.isEmpty() && method.isEmpty()) continue
            val approx = cls.length + method.length + file.length + 40
            if (bytes + approx > TelemetryConfig.MAX_STACK_BYTES) break
            bytes += approx
            out += TelemetryStackFrame(cls, method, file, line)
        }
        return out
    }

    fun buildCrashEvent(throwable: Throwable, screen: String = "app"): TelemetryEvent {
        val raw = TelemetryEvent(
            category = "crash",
            name = "uncaught_exception",
            screen = screen,
            errorCode = "unexpected",
            exceptionClass = throwable.javaClass.name,
            frames = extractStackFrames(throwable),
            count = 1,
            secondary = 1.0,
        )
        return requireNotNull(sanitizeEvent(raw))
    }

    /** OB-06: Bounded queue <= 100 events and <= 64 KB, dropping oldest non-crash events first. */
    fun trimQueue(
        events: List<TelemetryEvent>,
        maxEvents: Int = TelemetryConfig.MAX_QUEUED_EVENTS,
        maxBytes: Int = TelemetryConfig.MAX_QUEUE_BYTES,
    ): List<TelemetryEvent> {
        val working = events.mapNotNull(::sanitizeEvent).toMutableList()
        while (working.size > maxEvents || encodeQueue(working).encodeToByteArray().size > maxBytes) {
            if (working.isEmpty()) break
            val nonCrashIndex = working.indexOfFirst { it.category != "crash" }
            if (nonCrashIndex >= 0) {
                working.removeAt(nonCrashIndex)
            } else {
                working.removeAt(0)
            }
        }
        return working
    }

    fun encodeEvent(event: TelemetryEvent): String = json.encodeToString(event)
    fun decodeEvent(text: String): TelemetryEvent? =
        runCatching { json.decodeFromString<TelemetryEvent>(text) }.getOrNull()?.let(::sanitizeEvent)

    fun encodeQueue(events: List<TelemetryEvent>): String = json.encodeToString(events)
    fun decodeQueue(text: String): List<TelemetryEvent> =
        runCatching { json.decodeFromString<List<TelemetryEvent>>(text) }.getOrDefault(emptyList())
            .mapNotNull(::sanitizeEvent)

    fun encodeBatch(batch: TelemetryBatch): String = json.encodeToString(batch)
}
