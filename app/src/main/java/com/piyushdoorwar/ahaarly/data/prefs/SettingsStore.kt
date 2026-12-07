package com.piyushdoorwar.ahaarly.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.piyushdoorwar.ahaarly.core.lookup.HealthKind
import com.piyushdoorwar.ahaarly.core.model.AboutMe
import com.piyushdoorwar.ahaarly.data.backup.BackupPreferences
import com.piyushdoorwar.ahaarly.data.backup.BackupProfile
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private val Context.settingsStore by preferencesDataStore("settings")

@Serializable
data class ClaudeModel(val id: String, val name: String)

data class Settings(
    val models: List<ClaudeModel>,
    val fetchedAt: Long?,
    val chatSelection: String?,
    val summarySelection: String?,
    val effort: String,
    val photoDays: Int,
    val aboutMe: AboutMe = AboutMe(),
    val sharedKinds: Set<HealthKind> = emptySet(),
    val olderHistory: Boolean = false,
    val profileName: String = "",
    val profilePhoto: String? = null,
    val nutritionPromptSeen: Boolean = false,
) {
    val chatModel get() = resolve(chatSelection, "sonnet", "claude-sonnet-5-5")
    val summaryModel get() = resolve(summarySelection, "haiku", "claude-haiku-5-5")

    fun missing(selection: String?): Boolean =
        selection != null && fetchedAt != null && models.none { it.id == selection }

    private fun resolve(selection: String?, family: String, fallback: String): String =
        selection?.takeUnless(::missing)
            ?: models.firstOrNull { it.id.startsWith("claude-$family-") }?.id
            ?: fallback
}

class SettingsStore(private val context: Context) {
    private val chat = stringPreferencesKey("chat_model")
    private val summary = stringPreferencesKey("summary_model")
    private val effort = stringPreferencesKey("chat_effort")
    private val photoDays = intPreferencesKey("photo_retention_days")
    private val models = stringPreferencesKey("models")
    private val fetchedAt = longPreferencesKey("models_fetched_at")
    private val aboutMe = stringPreferencesKey("about_me")
    private val shared = stringSetPreferencesKey("shared_health_kinds")
    private val history = booleanPreferencesKey("older_health_history")
    private val profileName = stringPreferencesKey("profile_name")
    private val profilePhoto = stringPreferencesKey("profile_photo")
    private val nutritionPromptSeen = booleanPreferencesKey("nutrition_prompt_seen")

    val values = context.settingsStore.data.map {
        Settings(
            models = it[models]?.let { saved -> Json.decodeFromString<List<ClaudeModel>>(saved) }.orEmpty(),
            fetchedAt = it[fetchedAt],
            chatSelection = it[chat],
            summarySelection = it[summary],
            effort = it[effort] ?: "medium",
            photoDays = it[photoDays] ?: 30,
            aboutMe = it[aboutMe]?.let { saved -> runCatching { Json.decodeFromString<AboutMe>(saved) }.getOrNull() } ?: AboutMe(),
            sharedKinds = it[shared].orEmpty().mapNotNull(HealthKind::of).toSet(),
            olderHistory = it[history] ?: false,
            profileName = it[profileName].orEmpty(),
            profilePhoto = it[profilePhoto],
            nutritionPromptSeen = it[nutritionPromptSeen] ?: false,
        )
    }

    suspend fun cacheModels(list: List<ClaudeModel>) = context.settingsStore.edit {
        it[models] = Json.encodeToString(list)
        it[fetchedAt] = System.currentTimeMillis()
    }

    suspend fun clearModels() = context.settingsStore.edit {
        it.remove(models)
        it.remove(fetchedAt)
    }

    suspend fun selectModel(id: String?, forSummary: Boolean) = context.settingsStore.edit {
        val pref = if (forSummary) summary else chat
        if (id == null) it.remove(pref) else it[pref] = id
    }

    suspend fun setEffort(value: String) = context.settingsStore.edit { it[effort] = value }
    suspend fun setPhotoDays(value: Int) = context.settingsStore.edit { it[photoDays] = value }
    suspend fun setOlderHistory(on: Boolean) = context.settingsStore.edit { it[history] = on }
    suspend fun markNutritionPromptSeen() = context.settingsStore.edit { it[nutritionPromptSeen] = true }
    suspend fun saveProfile(name: String, about: AboutMe) = context.settingsStore.edit {
        it[profileName] = name
        it[aboutMe] = Json.encodeToString(about)
    }

    suspend fun setProfilePhoto(filename: String?): String? {
        var previous: String? = null
        context.settingsStore.edit {
            previous = it[profilePhoto]
            if (filename == null) it.remove(profilePhoto) else it[profilePhoto] = filename
        }
        return previous
    }

    internal suspend fun restoreBackup(value: BackupPreferences, profile: BackupProfile, photo: String?) =
        context.settingsStore.edit {
            if (value.model == null) it.remove(chat) else it[chat] = value.model
            if (value.summaryModel == null) it.remove(summary) else it[summary] = value.summaryModel
            it[effort] = value.effort
            it[photoDays] = value.photoDays
            it[profileName] = profile.name
            it[aboutMe] = Json.encodeToString(profile.about_me)
            if (photo == null) it.remove(profilePhoto) else it[profilePhoto] = photo
        }
    suspend fun setShared(kind: HealthKind, on: Boolean) = context.settingsStore.edit {
        val current = it[shared].orEmpty()
        it[shared] = if (on) current + kind.key else current - kind.key
    }
}
