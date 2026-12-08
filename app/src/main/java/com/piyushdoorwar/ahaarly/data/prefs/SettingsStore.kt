package com.piyushdoorwar.ahaarly.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.piyushdoorwar.ahaarly.core.auth.AuthPolicy
import com.piyushdoorwar.ahaarly.core.auth.HydratedLocalProfile
import com.piyushdoorwar.ahaarly.core.auth.SignedInAccount
import com.piyushdoorwar.ahaarly.core.dashboard.DailyTargets
import com.piyushdoorwar.ahaarly.core.dashboard.DashboardPreferences
import com.piyushdoorwar.ahaarly.core.dashboard.DashboardSource
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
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
    val dashboard: DashboardPreferences = DashboardPreferences(),
    val dashboardSources: Set<DashboardSource> = emptySet(),
    val hydrationSync: Boolean = false,
    val account: SignedInAccount? = null,
    val accountCheckedAt: Long? = null,
    val profileSyncVersion: String? = null,
    val diagnosticsEnabled: Boolean = true,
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

    private val dashboard = stringPreferencesKey("dashboard_preferences")
    private val dashboardSources = stringSetPreferencesKey("dashboard_sources")
    private val hydrationSync = booleanPreferencesKey("hydration_sync")
    private val localOwner = stringPreferencesKey("verified_local_owner")
    private val signedInAccount = stringPreferencesKey("signed_in_account")
    private val accountCheckedAt = longPreferencesKey("signed_in_checked_at")
    private val profileSyncVersion = stringPreferencesKey("pending_profile_sync")
    private val diagnosticsAndUsage = booleanPreferencesKey("diagnostics_and_usage")
    private val telemetryInstallId = stringPreferencesKey("telemetry_install_id")

    private fun readDashboard(value: String?) =
        value?.let { Json.decodeFromString<DashboardPreferences>(it) } ?: DashboardPreferences()

    private fun today() = DayBoundary.dayOf(Instant.now(), ZoneId.systemDefault())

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
            dashboard = readDashboard(it[dashboard]),
            dashboardSources = DashboardSource.entries.filter { source -> source.name in it[dashboardSources].orEmpty() }.toSet(),
            hydrationSync = it[hydrationSync] ?: false,
            account = it[signedInAccount]?.let { saved ->
                runCatching { Json.decodeFromString<SignedInAccount>(saved) }.getOrNull()
            },
            accountCheckedAt = it[accountCheckedAt],
            profileSyncVersion = it[profileSyncVersion],
            diagnosticsEnabled = it[diagnosticsAndUsage] ?: true,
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
    suspend fun markNutritionPromptSeen() = context.settingsStore.edit {
        if (it[nutritionPromptSeen] != true) {
            it[nutritionPromptSeen] = true
            it[profileSyncVersion] = UUID.randomUUID().toString()
        }
    }

    suspend fun queueProfileSync() = context.settingsStore.edit {
        if (it[profileSyncVersion] == null) it[profileSyncVersion] = UUID.randomUUID().toString()
    }
    suspend fun initializeDashboard() = context.settingsStore.edit {
        if (it[dashboard] == null) {
            val about = it[aboutMe]?.let { stored -> Json.decodeFromString<AboutMe>(stored) } ?: AboutMe()
            it[dashboard] = Json.encodeToString(
                DashboardPreferences().withTargets(today(), DailyTargets(about.calorieTarget, about.proteinTarget)),
            )
        }
    }

    suspend fun setDashboardSource(source: DashboardSource, enabled: Boolean) = context.settingsStore.edit {
        val current = it[dashboardSources].orEmpty()
        it[dashboardSources] = if (enabled) current + source.name else current - source.name
    }

    suspend fun setHydrationSync(enabled: Boolean) = context.settingsStore.edit { it[hydrationSync] = enabled }

    suspend fun setBottleSize(value: Double) = context.settingsStore.edit {
        it[dashboard] = Json.encodeToString(readDashboard(it[dashboard]).copy(bottleMl = value))
    }

    suspend fun saveProfile(name: String, about: AboutMe, fluids: Int?, steps: Int?) = context.settingsStore.edit {
        val targets = DailyTargets(about.calorieTarget, about.proteinTarget, fluids, steps)
        it[dashboard] = Json.encodeToString(readDashboard(it[dashboard]).withTargets(today(), targets))
        it[profileName] = name
        it[aboutMe] = Json.encodeToString(about)
        it[profileSyncVersion] = UUID.randomUUID().toString()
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
            it[profileSyncVersion] = UUID.randomUUID().toString()
            it[dashboard] = Json.encodeToString(value.dashboard ?: DashboardPreferences().withTargets(
                today(), DailyTargets(profile.about_me.calorieTarget, profile.about_me.proteinTarget),
            ))
            if (photo == null) it.remove(profilePhoto) else it[profilePhoto] = photo
        }
    suspend fun setShared(kind: HealthKind, on: Boolean) = context.settingsStore.edit {
        val current = it[shared].orEmpty()
        it[shared] = if (on) current + kind.key else current - kind.key
    }

    suspend fun claimLocalLibrary(verifiedId: String): Boolean = context.settingsStore.edit { prefs ->
        if (AuthPolicy.canUseLocalLibrary(prefs[localOwner], verifiedId)) prefs[localOwner] = verifiedId
    }[localOwner] == verifiedId

    suspend fun saveAccount(account: SignedInAccount, checkedAtEpochMs: Long, syncedProfile: String? = null) =
        context.settingsStore.edit {
            it[signedInAccount] = Json.encodeToString(account)
            it[accountCheckedAt] = checkedAtEpochMs
            if (syncedProfile != null && it[profileSyncVersion] == syncedProfile) it.remove(profileSyncVersion)
        }

    suspend fun clearAccount() = context.settingsStore.edit {
        it.remove(signedInAccount)
        it.remove(accountCheckedAt)
    }

    suspend fun applyHydratedProfile(hydrated: HydratedLocalProfile) = context.settingsStore.edit {
        it[profileName] = hydrated.profileName
        it[aboutMe] = Json.encodeToString(hydrated.aboutMe)
        it[dashboard] = Json.encodeToString(readDashboard(it[dashboard]).withTargets(today(), hydrated.targets))
        if (hydrated.nutritionPromptSeen) it[nutritionPromptSeen] = true
    }

    /** OB-05: Unlinked random UUIDv4; erased when turned off and regenerated when turned back on. */
    suspend fun getOrCreateTelemetryInstallId(): String? {
        var resolved: String? = null
        context.settingsStore.edit { prefs ->
            val enabled = prefs[diagnosticsAndUsage] ?: true
            if (!enabled) {
                prefs.remove(telemetryInstallId)
                resolved = null
            } else {
                val existing = prefs[telemetryInstallId]
                val valid = if (com.piyushdoorwar.ahaarly.core.telemetry.TelemetryScrubber.isValidInstallId(existing)) {
                    existing!!
                } else {
                    UUID.randomUUID().toString().also { prefs[telemetryInstallId] = it }
                }
                resolved = valid
            }
        }
        return resolved
    }

    suspend fun setDiagnosticsEnabled(enabled: Boolean): String? {
        var newId: String? = null
        context.settingsStore.edit { prefs ->
            prefs[diagnosticsAndUsage] = enabled
            if (enabled) {
                val fresh = UUID.randomUUID().toString()
                prefs[telemetryInstallId] = fresh
                newId = fresh
            } else {
                prefs.remove(telemetryInstallId)
                newId = null
            }
        }
        return newId
    }
}
