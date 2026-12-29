package com.piyushdoorwar.ahaarly.data.erase

import android.app.ActivityManager
import android.app.NotificationManager
import android.content.Context
import android.os.Process
import java.io.File
import java.security.KeyStore
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * ST-29: erase everything this app keeps on the phone. The marker is written first, so an erase that is
 * interrupted anywhere finishes at the next start, before anything is opened or shown.
 *
 * Android's own "clear storage" does the work: it removes files, databases, settings, keys, scheduled work
 * and notifications together, and ends the app. [byHand] is for a phone whose owner has blocked that.
 */
internal class PhoneEraser(
    private val marker: File,
    private val clearStorage: () -> Boolean,
    private val endApp: () -> Unit,
    private val byHand: () -> Unit,
    private val goodbyeMillis: Long = 8_000L,
) {
    val interrupted: Boolean get() = marker.exists()

    /** [goodbyes] tell the server and Google that this phone leaves. Offline they are skipped, never awaited for long. */
    suspend fun erase(goodbyes: List<suspend () -> Unit>) = withContext(NonCancellable) {
        marker.parentFile?.mkdirs()
        marker.writeText("erase")
        for (goodbye in goodbyes) {
            // Not cancellable here: whatever happens to a goodbye, the phone's own data goes.
            runCatching { withTimeoutOrNull(goodbyeMillis) { goodbye() } }
        }
        if (!clearStorage()) endApp() // The next start erases by hand, while no file is open.
    }

    /** True when this start had an erase to finish. */
    fun finishAtStart(): Boolean {
        if (!interrupted) return false
        if (clearStorage()) {
            endApp() // Android is clearing it now; nothing may open a file meanwhile.
            return true
        }
        byHand()
        marker.delete()
        return true
    }

    companion object {
        private const val MARKER = "erase-this-phone"
        /** WorkManager's own database is open before the app starts; its jobs are cancelled instead. */
        private fun File.isWorkManagers() = name.startsWith("androidx.work")

        fun of(context: Context): PhoneEraser {
            val marker = File(context.noBackupFilesDir, MARKER)
            return PhoneEraser(marker,
                clearStorage = { context.getSystemService(ActivityManager::class.java).clearApplicationUserData() },
                endApp = { Process.killProcess(Process.myPid()) },
                byHand = {
                    runCatching { androidx.work.WorkManager.getInstance(context).cancelAllWork() }
                    runCatching { context.getSystemService(NotificationManager::class.java).cancelAll() }
                    runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.let { keys ->
                        keys.aliases().toList().forEach(keys::deleteEntry)
                    } }
                    deleteAll(context.dataDir, keep = marker)
                })
        }

        /** Everything under the app's data folder except [keep] and WorkManager's own files. */
        fun deleteAll(data: File, keep: File) {
            for (folder in data.listFiles().orEmpty().filter { it.isDirectory && it.name != "lib" }) {
                folder.walkBottomUp().filter { it != folder && it != keep && !it.isWorkManagers() }.forEach(File::delete)
            }
        }
    }
}
