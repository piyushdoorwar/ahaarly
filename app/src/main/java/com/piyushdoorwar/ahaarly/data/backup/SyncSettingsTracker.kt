package com.piyushdoorwar.ahaarly.data.backup

import androidx.room.withTransaction
import com.piyushdoorwar.ahaarly.data.db.AhaarlyDatabase
import com.piyushdoorwar.ahaarly.data.db.SyncSetting
import com.piyushdoorwar.ahaarly.data.prefs.Settings
import com.piyushdoorwar.ahaarly.data.prefs.SettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Only BK-08's profile/settings are projected. The filename is local; the Drive codec will hash it. */
@Serializable
internal data class SyncProfile(val profile: BackupProfile, val photo: String?)

internal fun backedUpSettings(value: Settings): List<SyncSetting> = listOf(
    SyncSetting("profile", Json.encodeToString(SyncProfile(
        BackupProfile(value.profileName, value.aboutMe), value.profilePhoto))),
    SyncSetting("preferences", Json.encodeToString(
        BackupPreferences(photoDays = value.photoDays, dashboard = value.dashboard, mealPlanSuggestion = value.mealPlanSuggestion,
            hideRecentsPreview = value.hideRecentsPreview, theme = value.theme.key, waterReminder = value.waterReminder))),
)

/**
 * DS-01: DataStore and Room are separate stores, so re-read the durable settings at
 * startup and before taking a sync snapshot. A process death between a DataStore
 * write and this projection is repaired on the next reconciliation.
 */
internal class SyncSettingsTracker(private val database: AhaarlyDatabase, private val settings: SettingsStore) {
    private val mutex = Mutex()
    private val outbox = database.syncOutbox()

    suspend fun reconcile() = mutex.withLock {
        database.withTransaction {
            // Read inside the transaction so a concurrent restore cannot apply an older projection afterwards.
            backedUpSettings(settings.values.first()).forEach { row ->
                if (outbox.insertSetting(row) == -1L) outbox.updateSetting(row.id, row.data)
            }
        }
    }

    suspend fun observe() {
        while (true) {
            try {
                settings.values.collect { reconcile() }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // No settings content is logged. Retry from the durable values.
                delay(5_000)
            }
        }
    }
}
