package com.piyushdoorwar.ahaarly.data.update

import android.content.Context
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.model.AppUpdateType
import com.piyushdoorwar.ahaarly.core.update.PlayUpdateInfo
import com.piyushdoorwar.ahaarly.core.update.PlayUpdateSource
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * UP-13, UP-14: the thin wrapper around Google Play's `AppUpdateManager`. Play on the phone
 * answers; nothing is sent to Ahaarly. A build Play did not install reports no update or fails.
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
                    immediateAllowed = info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE),
                ))
            }
            .addOnFailureListener { error -> if (continuation.isActive) continuation.resumeWithException(error) }
    }

    /** Opens Play's full-screen update for the latest answer; false when Play would not start it. */
    fun start(type: Int, launcher: ActivityResultLauncher<IntentSenderRequest>): Boolean {
        val info = latest ?: return false
        latest = null
        return runCatching {
            manager.startUpdateFlowForResult(info, launcher, AppUpdateOptions.newBuilder(type).build())
        }.getOrDefault(false)
    }
}
