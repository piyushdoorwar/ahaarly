package com.piyushdoorwar.ahaarly.data.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.core.net.toUri
import android.provider.Settings
import com.piyushdoorwar.ahaarly.core.update.InstallOutcome
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * UP-04, UP-05: hands a verified APK to the system installer. Android shows its own
 * confirmation and refuses an APK signed with a different key.
 */
class ApkInstaller(private val context: Context) {

    /** UP-05: "Install unknown apps" must be allowed for Ahaarly first. */
    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    fun unknownSourcesSettingsIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun install(apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
        }
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            session.openWrite("ahaarly.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val callback = PendingIntent.getBroadcast(
                context,
                sessionId,
                Intent(context, InstallResultReceiver::class.java).setPackage(context.packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            session.commit(callback.intentSender)
        }
    }

    companion object {
        fun updatesDir(context: Context) = File(context.cacheDir, "updates")

        /** UP-06: leftovers from an earlier attempt are removed on start. */
        fun clearDownloads(context: Context) {
            updatesDir(context).deleteRecursively()
        }
    }
}

/** UP-04a: the latest installer outcome, read by the update banner. */
object InstallEvents {
    private val _outcome = MutableStateFlow<InstallOutcome?>(null)
    val outcome: StateFlow<InstallOutcome?> = _outcome
    fun publish(o: InstallOutcome) { _outcome.value = o }
    fun consume() { _outcome.value = null }
}

/** Receives the install session status; launches Android's confirmation screen when asked. */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                confirm?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)?.let(context::startActivity)
            }
            else -> {
                ApkInstaller.clearDownloads(context)
                InstallEvents.publish(InstallOutcome.fromStatus(status))
            }
        }
    }
}
