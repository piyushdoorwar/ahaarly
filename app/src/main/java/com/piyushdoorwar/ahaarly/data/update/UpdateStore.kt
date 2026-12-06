package com.piyushdoorwar.ahaarly.data.update

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.time.Instant
import kotlinx.coroutines.flow.first

private val Context.updateStore by preferencesDataStore(name = "updates")

/** Last check time, the version I tapped Later on, and the last good manifest. */
class UpdateStore(private val context: Context) {
    private val lastCheck = longPreferencesKey("last_check_epoch_ms")
    private val dismissed = stringPreferencesKey("dismissed_version")
    private val auto = booleanPreferencesKey("automatic_check")
    private val manifest = stringPreferencesKey("latest_manifest")

    suspend fun lastCheck(): Instant? = context.updateStore.data.first()[lastCheck]?.let(Instant::ofEpochMilli)
    suspend fun dismissedVersion(): String? = context.updateStore.data.first()[dismissed]
    suspend fun cachedManifest(): String? = context.updateStore.data.first()[manifest]

    suspend fun recordCheck(at: Instant, manifestJson: String?) = context.updateStore.edit {
        it[lastCheck] = at.toEpochMilli()
        if (manifestJson != null) it[manifest] = manifestJson else it.remove(manifest)
    }

    suspend fun automatic(): Boolean = context.updateStore.data.first()[auto] ?: true

    suspend fun setAutomatic(enabled: Boolean) = context.updateStore.edit { it[auto] = enabled }

    suspend fun recordAttempt(at: Instant) = context.updateStore.edit { it[lastCheck] = at.toEpochMilli() }

    suspend fun dismiss(version: String) = context.updateStore.edit { it[dismissed] = version }
}
