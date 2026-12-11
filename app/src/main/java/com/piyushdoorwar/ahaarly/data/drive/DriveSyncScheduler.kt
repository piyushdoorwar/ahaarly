package com.piyushdoorwar.ahaarly.data.drive

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.piyushdoorwar.ahaarly.data.db.AhaarlyDatabase
import com.piyushdoorwar.ahaarly.data.db.PendingSyncChanges
import com.piyushdoorwar.ahaarly.data.prefs.SettingsStore
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withContext

private const val TRIGGER_WORK = "ahaarly-drive-sync-trigger"
private const val UPLOAD_WORK = "ahaarly-drive-sync-upload"

/** Replacing a debounce trigger never cancels an in-flight upload. */
internal fun enqueueIncrementalTrigger(context: Context, immediate: Boolean, unmetered: Boolean) {
    val trigger = OneTimeWorkRequestBuilder<DriveSyncTriggerWorker>()
        .setInitialDelay(if (immediate) 0L else SYNC_DEBOUNCE_SECONDS, TimeUnit.SECONDS)
        .setConstraints(Constraints.Builder().setRequiredNetworkType(
            if (unmetered) NetworkType.UNMETERED else NetworkType.CONNECTED).build())
        .build()
    WorkManager.getInstance(context).enqueueUniqueWork(TRIGGER_WORK, ExistingWorkPolicy.REPLACE, trigger)
}

internal fun cancelIncrementalWork(context: Context) {
    val manager = WorkManager.getInstance(context)
    manager.cancelUniqueWork(TRIGGER_WORK)
    manager.cancelUniqueWork(UPLOAD_WORK)
}

/** A short trigger queues a serialized upload. A trigger arriving mid-upload is not lost. */
class DriveSyncTriggerWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        if (!INCREMENTAL_BACKUP_ENABLED) return@withContext Result.success()
        val request = OneTimeWorkRequestBuilder<DriveBackupWorker>()
            .setInputData(workDataOf("incremental_trigger" to true))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30L, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(applicationContext)
            .enqueueUniqueWork(UPLOAD_WORK, ExistingWorkPolicy.APPEND_OR_REPLACE, request).result.get()
        Result.success()
    }
}

internal data class SyncScheduleState(
    val owner: String?, val connected: Boolean, val blocked: Boolean, val initialComplete: Boolean,
    val changes: PendingSyncChanges, val foreground: Boolean, val started: Boolean,
    val deviceId: String? = null,
) {
    val eligible: Boolean get() = connected && !blocked && (!initialComplete || changes.count > 0)
}

internal data class SyncSchedulePlan(val immediate: Boolean, val unmetered: Boolean)

internal fun syncSchedulePlan(previous: SyncScheduleState?, next: SyncScheduleState): SyncSchedulePlan? {
    if (!next.started || !next.eligible) return null
    val reopened = next.foreground && previous?.foreground != true
    val backgrounded = !next.foreground && previous?.foreground == true
    val newlyConnected = previous == null || previous.owner != next.owner || !previous.connected || previous.blocked ||
        previous.deviceId != next.deviceId || previous.initialComplete && !next.initialComplete
    val changed = (next.changes.latest ?: Long.MIN_VALUE) > (previous?.changes?.latest ?: Long.MIN_VALUE) ||
        next.changes.count > (previous?.changes?.count ?: 0)
    if (!reopened && !backgrounded && !newlyConnected && !changed) return null
    return SyncSchedulePlan(
        immediate = incrementalDelaySeconds(next.foreground, reopened || newlyConnected) == 0L,
        unmetered = initialSyncNeedsUnmetered(next.initialComplete, automatic = true),
    )
}

internal class DriveSyncScheduler(
    private val context: Context, private val drive: DriveBackup,
    private val database: AhaarlyDatabase, private val settings: SettingsStore,
) {
    private data class ActivityState(val started: Boolean = false, val foreground: Boolean = false)
    private val activity = MutableStateFlow(ActivityState())

    fun foreground(value: Boolean) {
        activity.value = ActivityState(started = value || activity.value.started, foreground = value)
    }

    suspend fun observe() {
        if (!INCREMENTAL_BACKUP_ENABLED) return
        var previous: SyncScheduleState? = null
        combine(drive.status, settings.values, database.syncOutbox().observePending(), activity) { status, prefs, changes, lifecycle ->
            val connected = status.owner != null && status.owner == prefs.account?.id && drive.authorization.available()
            SyncScheduleState(status.owner, connected, status.automaticBlocked, status.initialSnapshotComplete,
                changes, lifecycle.foreground, lifecycle.started, status.deviceId)
        }.distinctUntilChanged().collect { next ->
            if (next.connected && (previous?.connected != true || previous?.owner != next.owner)) drive.ensureDailyWork()
            if (!next.connected || next.blocked) {
                if (previous?.connected == true && previous?.blocked != true) cancelIncrementalWork(context)
            } else syncSchedulePlan(previous, next)?.let { plan ->
                enqueueIncrementalTrigger(context, plan.immediate, plan.unmetered)
            }
            previous = next
        }
    }
}
