package com.piyushdoorwar.ahaarly.data.telemetry

import android.content.Context
import android.os.Build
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
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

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
    private val appVersion: String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull()?.takeIf(String::isNotBlank) ?: "0.0.0-dev"

    private val sdkInt: Int = Build.VERSION.SDK_INT
    private val dir = File(context.cacheDir, "telemetry").apply { mkdirs() }
    private val queueFile = File(dir, "queue.json")
    private val crashFile = File(dir, "pending-crash.json")
    private val disabledMarker = File(dir, "disabled")

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queueMutex = Mutex()
    private val crashHandlerInstalled = AtomicBoolean(false)
    @Volatile private var enabled: Boolean = !disabledMarker.exists()
    @Volatile private var activeScreen: String = "app"
    @Volatile private var lastFlushEpochMs: Long = 0L

    init {
        scope.launch {
            settings.values.collectLatest { current ->
                val isOn = current.diagnosticsEnabled
                enabled = isOn
                syncDisabledMarker(isOn)
                if (!isOn) {
                    clearDiskState()
                }
            }
        }
    }

    fun setActiveScreen(screen: String) {
        if (screen in TelemetryScrubber.allowedScreens) {
            activeScreen = screen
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
    suspend fun setDiagnosticsEnabled(on: Boolean) {
        enabled = on
        syncDisabledMarker(on)
        settings.setDiagnosticsEnabled(on)
        if (!on) {
            clearDiskState()
        }
    }

    fun onForegroundResume() {
        scope.launch {
            if (!enabled) {
                clearDiskState()
                return@launch
            }
            val hadCrash = ingestPendingCrash()
            val now = System.currentTimeMillis()
            val due = lastFlushEpochMs == 0L || now - lastFlushEpochMs >= TelemetryConfig.FLUSH_INTERVAL_MS
            if (lastFlushEpochMs == 0L) {
                enqueueInternal(
                    TelemetryEvent(category = "lifecycle", name = "app_open", screen = activeScreen),
                )
            }
            if (hadCrash || due) {
                flushQueue()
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
        throwable: Throwable,
        httpStatus: Int? = null,
        errorCodeOverride: String? = null,
    ) {
        if (!enabled) return
        val code = errorCodeOverride ?: TelemetryScrubber.classifyErrorCode(throwable, httpStatus)
        val event = TelemetryEvent(
            category = "error",
            name = name,
            screen = screen,
            errorCode = code,
            exceptionClass = throwable.javaClass.name,
            frames = TelemetryScrubber.extractStackFrames(throwable),
            count = 1,
        )
        scope.launch { enqueueInternal(event) }
    }

    private suspend fun ingestPendingCrash(): Boolean = queueMutex.withLock {
        if (!crashFile.isFile) return@withLock false
        val crash = runCatching { crashFile.readText(Charsets.UTF_8) }.getOrNull()
            ?.let(TelemetryScrubber::decodeEvent)
        try { crashFile.delete() } catch (_: Exception) {}
        if (crash == null || !enabled) return@withLock false
        val current = readQueueLocked()
        writeQueueLocked(TelemetryScrubber.trimQueue(current + crash))
        true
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

    suspend fun flushQueue() = withContext(Dispatchers.IO) {
        if (!enabled) return@withContext
        if (!forceUploadInDev && !TelemetryConfig.isUploadEligibleVersion(appVersion)) {
            return@withContext
        }
        val installId = settings.getOrCreateTelemetryInstallId() ?: return@withContext
        while (enabled) {
            val batchEvents = queueMutex.withLock {
                val all = readQueueLocked()
                if (all.isEmpty()) emptyList() else all.take(TelemetryConfig.MAX_BATCH_SIZE)
            }
            if (batchEvents.isEmpty()) {
                lastFlushEpochMs = System.currentTimeMillis()
                break
            }
            val payload = TelemetryScrubber.encodeBatch(
                TelemetryBatch(
                    installId = installId,
                    appVersion = appVersion,
                    sdkInt = sdkInt,
                    events = batchEvents,
                ),
            )
            val delivered = postBatch(payload)
            if (!delivered) break
            lastFlushEpochMs = System.currentTimeMillis()
            queueMutex.withLock {
                val current = readQueueLocked()
                val remaining = if (current.size <= batchEvents.size) emptyList()
                else current.drop(batchEvents.size)
                writeQueueLocked(remaining)
            }
        }
    }

    private fun postBatch(jsonPayload: String): Boolean {
        if (!forceUploadInDev && !TelemetryConfig.isAllowedEndpoint(endpointUrl)) return false
        val bytes = jsonPayload.encodeToByteArray()
        if (bytes.size > 32 * 1024) return true // Drop malformed oversized batch so queue never wedges.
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

    private fun syncDisabledMarker(isOn: Boolean) {
        try {
            dir.mkdirs()
            if (isOn) {
                if (disabledMarker.exists()) disabledMarker.delete()
            } else {
                if (!disabledMarker.exists()) disabledMarker.writeText("off", Charsets.UTF_8)
            }
        } catch (_: Exception) {
        }
    }

    private suspend fun clearDiskState() = queueMutex.withLock {
        try { if (queueFile.exists()) queueFile.delete() } catch (_: Exception) {}
        try { if (crashFile.exists()) crashFile.delete() } catch (_: Exception) {}
    }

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
}
