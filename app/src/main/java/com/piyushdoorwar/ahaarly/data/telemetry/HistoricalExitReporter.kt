package com.piyushdoorwar.ahaarly.data.telemetry

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.util.AtomicFile
import com.piyushdoorwar.ahaarly.core.telemetry.ExitHistory
import com.piyushdoorwar.ahaarly.core.telemetry.TelemetryEvent
import java.io.File

/** OB-L7: best-effort system exit history. Called off the UI thread under the consent mutex. */
internal class HistoricalExitReporter(context: Context, private val version: String) {
    private val manager = context.getSystemService(ActivityManager::class.java)
    private val packageName = context.packageName
    private val checkpointFile = AtomicFile(File(context.noBackupFilesDir, "telemetry-exit-checkpoint"))
    private var lastSummary: String? = null
    private var readThisProcess = false

    fun publishScreen(screen: String) {
        if (Build.VERSION.SDK_INT < 30 || !readThisProcess) return
        val summary = ExitHistory.summary(version, screen)
        val key = summary.decodeToString()
        if (key == lastSummary) return
        try {
            manager?.setProcessStateSummary(summary)
            lastSummary = key
        } catch (_: Exception) {
            // Unsupported or throttled updates must not disrupt navigation.
        }
    }

    fun readOnce(now: Long = System.currentTimeMillis()): List<TelemetryEvent> {
        if (Build.VERSION.SDK_INT < 30 || readThisProcess || manager == null) return emptyList()
        val checkpoint = runCatching { checkpointFile.readFully().decodeToString().toLong() }.getOrNull()
        val records = if (checkpoint == null || checkpoint <= 0) emptyList() else try {
            manager.getHistoricalProcessExitReasons(null, 0, ExitHistory.MAX_RECORDS)
                .filter { it.processName == packageName }
                .map {
                    ExitHistory.Record(it.timestamp, it.pid, when (it.reason) {
                        ApplicationExitInfo.REASON_ANR -> ExitHistory.Kind.ANR
                        ApplicationExitInfo.REASON_LOW_MEMORY -> ExitHistory.Kind.LOW_MEMORY
                        else -> ExitHistory.Kind.OTHER
                    }, it.processStateSummary)
                }
        } catch (_: Exception) {
            return emptyList()
        }
        val plan = ExitHistory.plan(checkpoint, now, records)
        // Claim before enqueue to prefer a missed diagnostic over a duplicate after process death.
        if (checkpoint != plan.checkpoint && !persistCheckpoint(plan.checkpoint)) return emptyList()
        readThisProcess = true
        return plan.events
    }

    private fun persistCheckpoint(value: Long): Boolean {
        val stream = try { checkpointFile.startWrite() } catch (_: Exception) { return false }
        return try {
            stream.write(value.toString().encodeToByteArray())
            checkpointFile.finishWrite(stream)
            checkpointFile.readFully().decodeToString() == value.toString()
        } catch (_: Exception) {
            checkpointFile.failWrite(stream)
            false
        }
    }

    fun clear(): Boolean {
        readThisProcess = false
        lastSummary = null
        if (Build.VERSION.SDK_INT >= 30) {
            runCatching { manager?.setProcessStateSummary(byteArrayOf()) }
        }
        return try {
            checkpointFile.delete()
            val file = checkpointFile.baseFile
            !file.exists() && !File(file.path + ".bak").exists() && !File(file.path + ".new").exists()
        } catch (_: Exception) {
            false
        }
    }
}
