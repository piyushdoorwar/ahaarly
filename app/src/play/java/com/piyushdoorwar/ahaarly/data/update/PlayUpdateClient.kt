package com.piyushdoorwar.ahaarly.data.update

import android.content.Context
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.piyushdoorwar.ahaarly.core.update.PlayUpdateInfo
import com.piyushdoorwar.ahaarly.core.update.PlayUpdatePrefs
import com.piyushdoorwar.ahaarly.core.update.PlayUpdateSource
import java.time.Instant
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * UP-13: the thin wrapper around Google Play's `AppUpdateManager`. Play on the phone answers;
 * nothing is sent to Ahaarly. A build Play did not install reports no update or fails quietly.
 */
class PlayUpdateClient(context: Context) : PlayUpdateSource {
    private val manager = AppUpdateManagerFactory.create(context.applicationContext)
    @Volatile private var latest: AppUpdateInfo? = null

    override suspend fun info(): PlayUpdateInfo = suspendCancellableCoroutine { continuation ->
        manager.appUpdateInfo
            .addOnSuccessListener { info ->
                latest = info
                if (continuation.isActive) continuation.resume(PlayUpdateInfo(
                    availability = info.updateAvailability(),
                    versionCode = info.availableVersionCode(),
                    flexibleAllowed = info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE),
                    immediateAllowed = info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE),
                    installStatus = info.installStatus(),
                ))
            }
            .addOnFailureListener { error -> if (continuation.isActive) continuation.resumeWithException(error) }
    }

    /** Opens Play's consent (flexible) or full-screen (immediate) flow for the latest answer. */
    fun start(type: Int, launcher: ActivityResultLauncher<IntentSenderRequest>): Boolean {
        val info = latest ?: return false
        latest = null
        return runCatching {
            manager.startUpdateFlowForResult(info, launcher, AppUpdateOptions.newBuilder(type).build())
        }.getOrDefault(false)
    }

    override fun complete() {
        manager.completeUpdate()
    }

    /** Download progress, downloaded, installed, cancelled or failed; returns the unregister call. */
    fun listen(onState: (status: Int, bytesDownloaded: Long, totalBytes: Long) -> Unit): () -> Unit {
        val listener = InstallStateUpdatedListener { state ->
            onState(state.installStatus(), state.bytesDownloaded(), state.totalBytesToDownload())
        }
        manager.registerListener(listener)
        return { manager.unregisterListener(listener) }
    }
}

private val Context.playUpdateStore by preferencesDataStore(name = "play_updates")

/** UP-13 2, 3: when Play was last asked and the version code I tapped Later on. */
class PlayUpdateStore(private val context: Context) : PlayUpdatePrefs {
    private val lastCheck = longPreferencesKey("last_check_epoch_ms")
    private val dismissed = intPreferencesKey("dismissed_version_code")

    override suspend fun lastCheck(): Instant? =
        context.playUpdateStore.data.first()[lastCheck]?.let(Instant::ofEpochMilli)

    override suspend fun recordCheck(at: Instant) {
        context.playUpdateStore.edit { it[lastCheck] = at.toEpochMilli() }
    }

    override suspend fun dismissedVersionCode(): Int? = context.playUpdateStore.data.first()[dismissed]

    override suspend fun dismiss(versionCode: Int) {
        context.playUpdateStore.edit { it[dismissed] = versionCode }
    }
}
