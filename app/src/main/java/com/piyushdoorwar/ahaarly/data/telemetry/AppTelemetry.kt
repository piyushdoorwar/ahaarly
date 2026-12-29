package com.piyushdoorwar.ahaarly.data.telemetry

import android.content.Context
import android.os.Build
import android.os.SystemClock
import com.piyushdoorwar.ahaarly.core.telemetry.TelemetryBatch
import com.piyushdoorwar.ahaarly.core.telemetry.TelemetryConfig
import com.piyushdoorwar.ahaarly.core.telemetry.TelemetryEvent
import com.piyushdoorwar.ahaarly.core.telemetry.TelemetryScrubber
import com.piyushdoorwar.ahaarly.data.prefs.SettingsStore
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * OB-05..OB-07: Anonymous usage, non-fatal error, and uncaught-crash telemetry client.
 * Never attaches Authorization headers, cookies, user IDs, or personal food/chat data.
 */
class AppTelemetry(
    context: Context,
    private val settings: SettingsStore,
    private val endpointUrl: String = TelemetryConfig.ENDPOINT,
    private val forceUploadInDev: Boolean = false,
) {
    private val appVersion: String by lazy {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull()?.takeIf(String::isNotBlank) ?: "0.0.0-dev"
    }

    private val sdkInt: Int = Build.VERSION.SDK_INT
    private val appResources = context.applicationContext.resources
    private val dir = File(context.cacheDir, "telemetry")
    private val queueFile = File(dir, "queue.json")
    private val crashFile = File(dir, "pending-crash.json")
    private val disabledMarker = File(dir, "disabled")
    private val historicalExits by lazy { HistoricalExitReporter(context.applicationContext, appVersion) }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queueMutex = Mutex()
    private val preferenceMutex = Mutex()
    private val learningReceipts = com.piyushdoorwar.ahaarly.core.telemetry.LearningReceiptStore(
        persistence = LearningReceiptFile(File(context.noBackupFilesDir, "telemetry-learning-receipts")))
    private val crashHandlerInstalled = AtomicBoolean(false)
    private var nextUploadAttemptMs = 0L
    private var lastUploadAttemptMs: Long? = null
    private var errorPending = false
    private val errorQueued = Channel<Unit>(Channel.CONFLATED)
    @Volatile private var enabled: Boolean = !disabledMarker.exists()
    @Volatile private var activeScreen: String = "app"

    init {
        scope.launch {
            settings.values.collectLatest {
                preferenceMutex.withLock {
                    // Read the latest durable choice, not an emission queued before an edit.
                    val isOn = settings.values.first().diagnosticsEnabled
                    enabled = isOn
                    syncDisabledMarker(isOn)
                    if (!isOn) clearDiskState()
                    else learningReceipts.pruneOnStartup()
                }
            }
        }
    }

    fun setActiveScreen(screen: String) {
        if (screen in TelemetryScrubber.allowedScreens && screen != activeScreen) {
            activeScreen = screen
            if (enabled) scope.launch {
                preferenceMutex.withLock {
                    if (enabled && !disabledMarker.exists() && activeScreen == screen &&
                        settings.values.first().diagnosticsEnabled) {
                        historicalExits.publishScreen(screen)
                    }
                }
            }
        }
    }

    /** OB-06: Synchronous crash capture <= 16 KB before delegating to the prior default handler. */
    fun installCrashHandler() {
        if (!crashHandlerInstalled.compareAndSet(false, true)) return
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                if (enabled && !disabledMarker.exists()) {
                    val crash = TelemetryScrubber.buildCrashEvent(throwable, activeScreen)
                    val encoded = TelemetryScrubber.encodeEvent(crash)
                    if (encoded.encodeToByteArray().size <= TelemetryConfig.MAX_CRASH_BYTES) {
                        dir.mkdirs()
                        crashFile.writeText(encoded, Charsets.UTF_8)
                    }
                }
            } catch (_: Throwable) {
                // Never block process termination if disk write fails.
            } finally {
                previous?.uncaughtException(thread, throwable)
            }
        }
    }

    /** OB-05: Toggling off erases installId, clears queued telemetry, and blocks crash persistence. */
    suspend fun setDiagnosticsEnabled(on: Boolean, onOptOutPersisted: () -> Unit = {}) = preferenceMutex.withLock {
        if (!on) {
            enabled = false
            syncDisabledMarker(false)
            withContext(Dispatchers.IO) { learningReceipts.clear() }
        } else if (!settings.values.first().diagnosticsEnabled) {
            // Do not upload old queued diagnostics after a failed or interrupted opt-out.
            clearDiskState(requireDeleted = true)
        }
        try {
            settings.setDiagnosticsEnabled(on)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // A failed DataStore write must not leave runtime collection out of step.
            val actual = try {
                settings.values.first().diagnosticsEnabled
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            }
            enabled = actual
            syncDisabledMarker(actual)
            throw e
        }
        if (!on) onOptOutPersisted()
        enabled = on
        syncDisabledMarker(on)
        if (!on) clearDiskState(requireDeleted = true)
        Unit
    }

    suspend fun runForegroundUploads() = withContext(Dispatchers.IO) {
        if (!forceUploadInDev && !TelemetryConfig.isUploadEligibleVersion(appVersion)) return@withContext
        if (settings.values.first().diagnosticsEnabled && enabled) ingestPendingCrash()

        while (true) {
            if (enabled && settings.values.first().diagnosticsEnabled) {
                // OB-L7: query once per process/consent epoch, before the ordinary foreground flush.
                preferenceMutex.withLock {
                    if (enabled && !disabledMarker.exists() && settings.values.first().diagnosticsEnabled) {
                        historicalExits.readOnce().forEach { enqueueInternal(it) }
                        historicalExits.publishScreen(activeScreen)
                        // OB-L4: same foreground loop, no background wakeups.
                        try {
                            val day = java.time.LocalDate.now(java.time.ZoneOffset.UTC).toEpochDay()
                            settings.claimAppOpen(day)?.let { age ->
                                val config = appResources.configuration
                                enqueueInternal(TelemetryEvent(
                                    category = "lifecycle",
                                    name = "app_open",
                                    screen = activeScreen,
                                    manufacturer = Build.MANUFACTURER.orEmpty(),
                                    model = Build.MODEL.orEmpty(),
                                    language = if (config.locales.isEmpty) "" else config.locales[0].language,
                                    formFactor = TelemetryScrubber.deviceFormFactor(config.smallestScreenWidthDp),
                                    installAgeBucket = age.bucket,
                                    installCohortWeek = age.week,
                                    returnDay = age.exactDay,
                                ))
                            }
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (_: Exception) { /* diagnostics must not affect app use */ }
                    }
                }
                val now = SystemClock.elapsedRealtime()
                // OB-06b: a queued error or crash pulls the next upload forward to within a minute.
                if (now >= TelemetryConfig.nextUploadAt(lastUploadAttemptMs, nextUploadAttemptMs, errorPending)) {
                    lastUploadAttemptMs = now
                    errorPending = false
                    nextUploadAttemptMs = now + TelemetryConfig.FLUSH_INTERVAL_MS
                    flushQueue()
                }
            }
            val due = TelemetryConfig.nextUploadAt(lastUploadAttemptMs, nextUploadAttemptMs, errorPending)
            val waitMs = (due - SystemClock.elapsedRealtime()).let { if (it > 0) it else TelemetryConfig.FLUSH_INTERVAL_MS }
            if (withTimeoutOrNull(waitMs) { errorQueued.receive() } != null) errorPending = true
        }
    }

    /** RSI-01: reuse the opt-out, bounded queue and foreground upload path. */
    internal fun learningGeneration(): Long = learningReceipts.generation()

    /** Capture diagnostics consent generation before a write; never send local record identities. */
    internal fun startNutritionWriteAudit(): (com.piyushdoorwar.ahaarly.core.telemetry.WriteAuditSummary) -> Unit {
        val generation = learningGeneration()
        val observing = enabled
        return { audit ->
            if (observing) recordLearning(TelemetryEvent("learning", "write_audit", screen = "day_chat",
                writeAudit = audit), generation)
        }
    }

    /** RSI-03/05: capture consent before any mutation/remote attempt, without extra reads. */
    internal fun startWriteAttemptAudit(source: String): (String) -> Unit {
        val emit = startNutritionWriteAudit()
        return { outcome ->
            try {
                com.piyushdoorwar.ahaarly.core.telemetry.writeAttemptAudit(source, outcome)?.let(emit)
            } catch (_: Exception) { /* diagnostics cannot change a write outcome */ }
        }
    }

    /** RSI-03/05: capture consent before a targeted saved-food edit. Matching state is
     * not a durable operation receipt and is never counted as a duplicate check. */
    internal suspend fun observeSavedFoodEdit(
        operation: suspend () -> com.piyushdoorwar.ahaarly.data.db.SavedFoodEditResult,
    ): com.piyushdoorwar.ahaarly.data.db.SavedFoodEditResult {
        val audit = startWriteAttemptAudit("my_food_edit")
        val result = try { operation() }
        catch (e: Exception) { audit("uncertain"); throw e }
        audit(when (result) {
            com.piyushdoorwar.ahaarly.data.db.SavedFoodEditResult.COMMITTED -> "acknowledged"
            com.piyushdoorwar.ahaarly.data.db.SavedFoodEditResult.ALREADY_MATCHES -> "already_matches"
            com.piyushdoorwar.ahaarly.data.db.SavedFoodEditResult.CONFLICT -> "receipt_conflict"
        })
        return result
    }

    internal suspend fun recordExecution(event: TelemetryEvent, turnId: String, proposalId: String?, generation: Long) =
        withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) {
            preferenceMutex.withLock {
                if (enabled && !disabledMarker.exists() && learningReceipts.isCurrent(generation) &&
                    runCatching { settings.values.first().diagnosticsEnabled }.getOrDefault(false)) {
                    val observed = event.learning?.let { learningReceipts.recordTurnObserved(turnId, proposalId, it, generation) }
                    if (observed?.accepted == true) {
                        recordLearning(event, generation)
                        observed.completed?.let { completed ->
                            recordLearning(TelemetryEvent("learning", "message_outcome",
                                durationMs = completed.activeMs?.toDouble() ?: 0.0, learning = completed), generation)
                        }
                        observed.superseded?.let { review ->
                            recordLearning(TelemetryEvent("learning", "proposal_review", screen = "my_foods",
                                durationMs = review.activeMs?.toDouble() ?: 0.0, learning = review), generation)
                        }
                    }
                }
            }
        }

    /** Do not start an action observation while diagnostics are disabled. */
    internal fun actionLearningGeneration(): Long? = learningGeneration().takeIf { enabled && !disabledMarker.exists() }

    /** Separate, zero-cost observation of an actually acknowledged AI-origin action. */
    internal suspend fun recordExecutedAction(actionId: String, generation: Long) =
        withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) {
            preferenceMutex.withLock {
                if (enabled && !disabledMarker.exists() && learningReceipts.isCurrent(generation) &&
                    runCatching { settings.values.first().diagnosticsEnabled }.getOrDefault(false) &&
                    learningReceipts.claimAction(actionId, generation)) {
                    recordLearning(TelemetryEvent("learning", "proposal_review", screen = "day_chat",
                        learning = com.piyushdoorwar.ahaarly.core.telemetry.LearningSummary(
                            skill = "app_action", outcome = "action_executed")), generation)
                }
            }
        }

    internal fun recordLearning(event: TelemetryEvent, generation: Long = learningGeneration()) {
        if (!enabled || event.category != "learning" || !learningReceipts.isCurrent(generation)) return
        scope.launch {
            if (learningReceipts.isCurrent(generation)) enqueueLearning(event)
        }
    }

    internal suspend fun enqueueLearning(event: TelemetryEvent) {
        if (event.category == "learning" && enabled && settings.values.first().diagnosticsEnabled) enqueueInternal(event)
    }

    /** RSI-03: review signals are separate from execution samples, never model-error labels. */
    internal suspend fun recordReview(outcome: String, promptVersion: String?, model: String?, syncPending: Boolean = false,
        proposalId: String? = null, editBucket: String = "") {
        val generation = learningGeneration()
        withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) {
            preferenceMutex.withLock {
                if (enabled && !disabledMarker.exists() && learningReceipts.isCurrent(generation) &&
                    runCatching { settings.values.first().diagnosticsEnabled }.getOrDefault(false)) {
                    val receipt = if (proposalId != null && outcome in setOf("confirmed", "discarded"))
                        learningReceipts.take(proposalId) else null
                    val review = com.piyushdoorwar.ahaarly.core.telemetry.learningReviewSummary(
                        outcome, promptVersion, model, syncPending, receipt, editBucket)
                    recordLearning(TelemetryEvent("learning", "proposal_review", screen = "day_chat",
                        durationMs = review.activeMs?.toDouble() ?: 0.0, learning = review), generation)
                }
            }
        }
    }

    /** OB-L2: only a matched, durably claimed My Foods draft emits a terminal review.
     * No unmatched/manual save is counted as an AI confirmation. */
    internal suspend fun finishMyFoodLearning(sessionId: String, outcome: String?, editBucket: String? = null) =
        withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) {
            preferenceMutex.withLock {
                if (enabled && !disabledMarker.exists() &&
                    runCatching { settings.values.first().diagnosticsEnabled }.getOrDefault(false)) {
                    val generation = learningGeneration()
                    val receipt = learningReceipts.take(
                        com.piyushdoorwar.ahaarly.core.telemetry.myFoodLearningKey(sessionId))
                    if (receipt != null && outcome in setOf("confirmed", "discarded", "superseded")) {
                        val review = com.piyushdoorwar.ahaarly.core.telemetry.learningReviewSummary(
                            requireNotNull(outcome), null, null, false, receipt)
                        recordLearning(TelemetryEvent("learning", "proposal_review", screen = "my_foods",
                            durationMs = review.activeMs?.toDouble() ?: 0.0, learning = review), generation)
                        if (outcome == "confirmed") {
                            com.piyushdoorwar.ahaarly.core.telemetry.myFoodReviewEditSummary(receipt, editBucket)?.let { edit ->
                                recordLearning(TelemetryEvent("learning", "proposal_review", screen = "my_foods",
                                    learning = edit), generation)
                            }
                        }
                    }
                }
            }
        }

    // OB-L3: callers observe completed actions; never use account/food IDs or
    // infer milestones from historical records. Serialize with consent changes.
    internal fun recordOnboarding(name: String) {
        if (!enabled || disabledMarker.exists()) return
        val generation = learningGeneration()
        scope.launch {
            preferenceMutex.withLock {
                if (enabled && !disabledMarker.exists() && learningReceipts.isCurrent(generation) &&
                    settings.values.first().diagnosticsEnabled) {
                    try {
                        if (settings.claimOnboarding(name)) enqueueInternal(TelemetryEvent("onboarding", name))
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        // Diagnostics must never change the outcome of a committed action.
                    }
                }
            }
        }
    }

    fun recordFeature(name: String, screen: String, detail: String = "", secondary: Double = 0.0) {
        if (!enabled) return
        val event = TelemetryEvent(
            category = "feature",
            name = name,
            screen = screen,
            detail = detail,
            count = 1,
            secondary = secondary,
        )
        scope.launch { enqueueInternal(event) }
        when {
            name == "chat_message_sent" -> recordOnboarding("first_message")
            name == "proposal_confirmed" && detail == "food" -> recordOnboarding("first_log_confirmed")
            name == "proposal_confirmed" && detail == "drink" -> recordOnboarding("first_drink")
            name == "my_food_saved" -> recordOnboarding("first_my_food")
        }
    }

    fun recordHealthConnect(write: Boolean, kind: String, screen: String = activeScreen) {
        if (!enabled) return
        val event = TelemetryEvent(
            category = "health_connect",
            name = if (write) "hc_write" else "hc_read",
            screen = screen,
            detail = kind,
            count = 1,
        )
        scope.launch { enqueueInternal(event) }
    }

    fun recordError(
        name: String,
        screen: String,
        throwable: Throwable? = null,
        httpStatus: Int? = null,
        errorCodeOverride: String? = null,
        reason: String = "",
        tier: String = "",
    ) {
        if (!enabled) return
        val code = errorCodeOverride ?: throwable?.let { TelemetryScrubber.classifyErrorCode(it, httpStatus) } ?: "unexpected"
        val event = TelemetryEvent(
            reason = reason,
            tier = tier,
            category = "error",
            name = name,
            screen = screen,
            errorCode = code,
            exceptionClass = throwable?.javaClass?.name.orEmpty(),
            frames = throwable?.let(TelemetryScrubber::extractStackFrames).orEmpty(),
            count = 1,
        )
        scope.launch {
            enqueueInternal(event)
            errorQueued.trySend(Unit)
        }
    }

    /** OB-06a: a failed Claude call, with its status, reason code and model tier. */
    fun recordClaudeError(screen: String, error: Throwable, failure: com.piyushdoorwar.ahaarly.claude.ClaudeFailure) {
        val cause = (error as? com.piyushdoorwar.ahaarly.claude.ClaudeCallException)?.cause ?: error
        recordError("claude_error", screen, cause, httpStatus = failure.httpStatus, reason = failure.reason,
            tier = failure.tier)
    }

    private suspend fun ingestPendingCrash() = queueMutex.withLock {
        if (!crashFile.isFile) return@withLock
        val crash = runCatching { crashFile.readText(Charsets.UTF_8) }.getOrNull()
            ?.let(TelemetryScrubber::decodeEvent)
        try { crashFile.delete() } catch (_: Exception) {}
        if (crash == null || !enabled) return@withLock
        val current = readQueueLocked()
        writeQueueLocked(TelemetryScrubber.trimQueue(current + crash))
    }

    private suspend fun enqueueInternal(raw: TelemetryEvent) {
        if (!enabled) return
        val clean = TelemetryScrubber.sanitizeEvent(raw) ?: return
        queueMutex.withLock {
            if (!enabled) return@withLock
            val updated = TelemetryScrubber.trimQueue(readQueueLocked() + clean)
            writeQueueLocked(updated)
        }
    }

    private suspend fun flushQueue() {
        val installId = settings.getOrCreateTelemetryInstallId() ?: return
        while (enabled) {
            currentCoroutineContext().ensureActive()
            // APP-10: snapshot under lock, upload outside lock, then drop delivered events under lock.
            val snapshot = queueMutex.withLock {
                if (!enabled) return@withLock null
                val events = readQueueLocked()
                if (events.isEmpty()) return@withLock null

                var count = minOf(events.size, TelemetryConfig.MAX_BATCH_SIZE)
                var payload = encodeBatch(installId, events.take(count))
                while (payload.size > MAX_UPLOAD_BYTES && count > 1) {
                    count /= 2
                    payload = encodeBatch(installId, events.take(count))
                }
                count to payload
            } ?: break

            val (count, payload) = snapshot
            val ok = payload.size > MAX_UPLOAD_BYTES || postBatch(payload)
            if (!ok) break

            queueMutex.withLock {
                val current = readQueueLocked()
                writeQueueLocked(current.drop(minOf(count, current.size)))
            }
        }
    }

    private fun encodeBatch(installId: String, events: List<TelemetryEvent>): ByteArray =
        TelemetryScrubber.encodeBatch(TelemetryBatch(installId, appVersion, sdkInt, events)).encodeToByteArray()

    private fun postBatch(bytes: ByteArray): Boolean {
        if (!forceUploadInDev && !TelemetryConfig.isAllowedEndpoint(endpointUrl)) return false
        val conn = (URL(endpointUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            instanceFollowRedirects = false
            connectTimeout = 10_000
            readTimeout = 15_000
            doOutput = true
            setRequestProperty("User-Agent", "Ahaarly/$appVersion")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
        }
        return try {
            conn.outputStream.use { it.write(bytes) }
            val code = conn.responseCode
            // 2xx accepted or 400/413 permanent schema rejection removes batch; 429/5xx retries later.
            code in 200..299 || code == 400 || code == 413
        } catch (_: IOException) {
            false
        } finally {
            conn.disconnect()
        }
    }

    /** Off the main thread (QR-11), and finished once begun: it is what stops a crash report after an opt-out. */
    private suspend fun syncDisabledMarker(isOn: Boolean) = withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) {
        try {
            dir.mkdirs()
            if (isOn) {
                if (disabledMarker.exists()) disabledMarker.delete()
            } else {
                if (!disabledMarker.exists()) disabledMarker.writeText("off", Charsets.UTF_8)
            }
        } catch (_: Exception) {
        }
        Unit
    }

    private suspend fun clearDiskState(requireDeleted: Boolean = false) = queueMutex.withLock { withContext(Dispatchers.IO) {
        var failed = !learningReceipts.clear()
        if (!historicalExits.clear()) failed = true
        for (file in listOf(queueFile, crashFile)) {
            try {
                if (file.exists() && !file.delete() && file.exists()) failed = true
            } catch (_: Exception) {
                failed = true
            }
        }
        if (failed && requireDeleted) throw java.io.IOException("Telemetry cleanup incomplete")
        Unit
    } }

    private fun readQueueLocked(): List<TelemetryEvent> {
        if (!queueFile.isFile) return emptyList()
        val text = runCatching { queueFile.readText(Charsets.UTF_8) }.getOrNull() ?: return emptyList()
        return TelemetryScrubber.decodeQueue(text)
    }

    private fun writeQueueLocked(events: List<TelemetryEvent>) {
        try {
            dir.mkdirs()
            if (events.isEmpty()) {
                if (queueFile.exists()) queueFile.delete()
            } else {
                queueFile.writeText(TelemetryScrubber.encodeQueue(events), Charsets.UTF_8)
            }
        } catch (_: Exception) {
        }
    }

    private companion object {
        const val MAX_UPLOAD_BYTES = 32 * 1024
    }
}
