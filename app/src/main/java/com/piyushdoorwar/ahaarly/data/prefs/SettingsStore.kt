package com.piyushdoorwar.ahaarly.data.prefs

import com.piyushdoorwar.ahaarly.core.chat.PhotoPolicy
import androidx.datastore.preferences.core.Preferences
import com.piyushdoorwar.ahaarly.core.credits.CreditsCacheScope
import com.piyushdoorwar.ahaarly.core.credits.CreditsSummary
import com.piyushdoorwar.ahaarly.core.credits.RememberedCredits

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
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
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import com.piyushdoorwar.ahaarly.core.lookup.HealthKind
import com.piyushdoorwar.ahaarly.core.model.AboutMe
import com.piyushdoorwar.ahaarly.data.backup.BackupPreferences
import com.piyushdoorwar.ahaarly.data.backup.BackupProfile
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json

private val Context.settingsStore by preferencesDataStore(
    name = "settings",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

data class Settings(
    val photoDays: Int,
    val aboutMe: AboutMe = AboutMe(),
    val sharedKinds: Set<HealthKind> = emptySet(),
    val profileName: String = "",
    val profilePhoto: String? = null,
    val nutritionPromptSeen: Boolean = false,
    val dashboard: DashboardPreferences = DashboardPreferences(),
    val dashboardSources: Set<DashboardSource> = emptySet(),
    val hydrationSync: Boolean = false,
    val account: SignedInAccount? = null,
    val accountCheckedAt: Long? = null,
    val creditsScope: CreditsCacheScope? = null,
    val cachedCredits: CreditsSummary? = null,
    /** UC-27: when [cachedCredits] was read from the server. */
    val cachedCreditsAt: Long? = null,
    val waitlist: com.piyushdoorwar.ahaarly.core.auth.WaitlistReceipt? = null,
    val profileSyncVersion: String? = null,
    val diagnosticsEnabled: Boolean = true,
    val shareCatalogProducts: Boolean = true,
    /** PK-17a: the account for which the one-time saved-foods sharing sweep has run. */
    val catalogBackfillOwner: String? = null,
    val quickNoticeSeen: Boolean = false,
    val hostedAiIntroSeen: Boolean = false,
    val dismissedBarcodeNudges: Set<String> = emptySet(),
    val savePackagedFoods: Boolean = true,
    val mealPlanSuggestion: Boolean = true,
    val mealPlanDismissedDay: String? = null,
    val showLabelInsights: Boolean = true,
    /** ST-27 / SEC-03: blank the recent-apps thumbnail; included in the settings backup. */
    /** DX-40 */
    val theme: com.piyushdoorwar.ahaarly.core.look.ThemeChoice = com.piyushdoorwar.ahaarly.core.look.ThemeChoice.DEVICE,
    val hideRecentsPreview: Boolean = com.piyushdoorwar.ahaarly.core.privacy.RecentsPreview.HIDE_BY_DEFAULT,
    /** SEC-13: stays on this phone; not in backups. */
    val appLock: Boolean = false,
    val lockAfter: com.piyushdoorwar.ahaarly.core.privacy.LockAfter = com.piyushdoorwar.ahaarly.core.privacy.LockAfter.ONE_MINUTE,
    /** DH-28..DH-33: device preferences, in the settings backup; the permission never is. */
    val waterReminder: com.piyushdoorwar.ahaarly.core.dashboard.WaterReminderSettings =
        com.piyushdoorwar.ahaarly.core.dashboard.WaterReminderSettings(),
    /** DH-28: the in-context notification question was shown once; the app does not ask again by itself. */
    val waterReminderAsked: Boolean = false,
    /** DH-30, DH-33: only the last post and today's count are kept. */
    val waterReminderPostedAt: Long? = null,
    val waterReminderPostedDay: String? = null,
    val waterReminderPostedCount: Int = 0,
    val deletionCheckRequired: Boolean = false,
    /** ON-01: local only. Never in the profile sync, the backup export or the account's seen notices. */
    val onboarding: com.piyushdoorwar.ahaarly.core.onboarding.OnboardingProgress? = null,
    /** ON-04 phase 1: the Terms version accepted on this phone, and when. Local only until GA-05d ships. */
    val termsAcceptedVersion: String? = null,
    val termsAcceptedAt: Long? = null,
    /** CG-09: today's worked-out automatic calorie goal and its parts; local only, never synced or sent. */
    val automaticGoal: com.piyushdoorwar.ahaarly.core.goal.AutomaticGoal? = null,
    /** PT-11: today's worked-out automatic protein target and its parts; local only. */
    val automaticProtein: com.piyushdoorwar.ahaarly.core.goal.AutomaticProtein? = null,
) {
    /** CG-09: the stored automatic goal when it was worked out for [day]. */
    fun automaticGoalFor(day: LocalDate): com.piyushdoorwar.ahaarly.core.goal.AutomaticGoal? =
        automaticGoal?.takeIf { aboutMe.automaticCalories && it.date == day.toString() }

    /** CG-19: the calorie target in effect for [day]: the automatic goal in Automatic mode, else the Fixed number. */
    fun calorieTargetOn(day: LocalDate): Int? = if (aboutMe.automaticCalories) {
        automaticGoalFor(day)?.calories ?: dashboard.targetsOn(day).takeIf { it.caloriesAutomatic }?.calories
    } else aboutMe.calorieTarget

    /** PT-11: the stored automatic protein target when it was worked out for [day]. */
    fun automaticProteinFor(day: LocalDate): com.piyushdoorwar.ahaarly.core.goal.AutomaticProtein? =
        automaticProtein?.takeIf { aboutMe.automaticProtein && it.date == day.toString() }

    /** PT-20: the protein target in effect for [day]: the automatic low end, else the Fixed number. */
    fun proteinTargetOn(day: LocalDate): Int? = if (aboutMe.automaticProtein) {
        automaticProteinFor(day)?.grams ?: dashboard.targetsOn(day).takeIf { it.proteinAutomatic }?.protein
    } else aboutMe.proteinTarget

    /** PT-19: the profile block's protein line for [day]. */
    fun claudeProteinLine(day: LocalDate): String? = com.piyushdoorwar.ahaarly.core.goal.ProteinGoal.claudeLine(
        aboutMe.proteinModeInEffect, aboutMe.proteinTarget, automaticProteinFor(day), sharedKinds)

    /** CG-18: the profile block's calorie line for [day]. */
    fun claudeCalorieLine(day: LocalDate): String? = com.piyushdoorwar.ahaarly.core.goal.CalorieGoal.claudeLine(
        aboutMe.mode, aboutMe.calorieTarget, automaticGoalFor(day), sharedKinds)
}

class SettingsStore(private val context: Context) {
    private val photoDays = intPreferencesKey("photo_retention_days")
    private val aboutMe = stringPreferencesKey("about_me")
    // Previous Health Connect grants or sharing switches do not record this disclosure.
    private val shared = stringSetPreferencesKey("shared_health_kinds_anthropic")
    private val profileName = stringPreferencesKey("profile_name")
    private val profilePhoto = stringPreferencesKey("profile_photo")
    private val nutritionPromptSeen = booleanPreferencesKey("nutrition_prompt_seen")
    private val onboardingProgress = stringPreferencesKey("onboarding_progress")
    private val termsAcceptedVersion = stringPreferencesKey("terms_accepted_version")
    private val termsAcceptedAt = longPreferencesKey("terms_accepted_at")

    private val dashboard = stringPreferencesKey("dashboard_preferences")
    private val automaticGoal = stringPreferencesKey("automatic_calorie_goal")
    private val automaticProtein = stringPreferencesKey("automatic_protein")
    private val dashboardSources = stringSetPreferencesKey("dashboard_sources")
    private val hydrationSync = booleanPreferencesKey("hydration_sync")
    private val localOwner = stringPreferencesKey("verified_local_owner")
    private val localSubjectHash = stringPreferencesKey("verified_local_subject_hash")
    private val signedInAccount = stringPreferencesKey("signed_in_account")
    private val creditsGeneration = stringPreferencesKey("credits_cache_generation")
    private val creditsCache = stringPreferencesKey("credits_display_cache")
    private val accountCheckedAt = longPreferencesKey("signed_in_checked_at")
    private val deletionCheckRequired = booleanPreferencesKey("deletion_check_required")
    private val waitlistReceipt = stringPreferencesKey("waitlist_receipt")
    private val profileSyncVersion = stringPreferencesKey("pending_profile_sync")
    private val diagnosticsAndUsage = booleanPreferencesKey("diagnostics_and_usage")
    private val shareCatalogProducts = booleanPreferencesKey("share_catalog_products")
    private val savePackagedFoods = booleanPreferencesKey("save_packaged_foods")
    private val showLabelInsights = booleanPreferencesKey("show_label_insights")
    private val hideRecentsPreview = booleanPreferencesKey("hide_recents_preview")
    private val appLock = booleanPreferencesKey("app_lock")
    private val lockAfter = stringPreferencesKey("app_lock_after")
    private val theme = stringPreferencesKey("theme")
    private val waterReminder = stringPreferencesKey("water_reminder")
    private val waterReminderAsked = booleanPreferencesKey("water_reminder_permission_asked")
    private val waterReminderPostedAt = longPreferencesKey("water_reminder_posted_at")
    private val waterReminderPostedDay = stringPreferencesKey("water_reminder_posted_day")
    private val waterReminderPostedCount = intPreferencesKey("water_reminder_posted_count")
    private val mealPlanSuggestion = booleanPreferencesKey("meal_plan_suggestion")
    private val mealPlanDismissedDay = stringPreferencesKey("meal_plan_dismissed_day")
    private val catalogBackfillOwner = stringPreferencesKey("catalog_backfill_owner")
    private val dismissedBarcodeNudges = stringSetPreferencesKey("dismissed_barcode_nudges")
    private val telemetryInstallId = stringPreferencesKey("telemetry_install_id")
    private val onboardingMilestones = stringSetPreferencesKey("telemetry_onboarding_milestones")
    private val retentionFirstDay = longPreferencesKey("telemetry_retention_first_day")
    private val retentionLastDay = longPreferencesKey("telemetry_retention_last_day")
    private val quickNoticeAccounts = stringSetPreferencesKey("quick_notice_accounts")
    private val hostedAiIntroAccounts = stringSetPreferencesKey("hosted_ai_intro_accounts")

    private fun readDashboard(value: String?) =
        value?.let { Json.decodeFromString<DashboardPreferences>(it) } ?: DashboardPreferences()

    private fun today() = DayBoundary.dayOf(Instant.now(), ZoneId.systemDefault())

    private fun accountIn(prefs: Preferences): SignedInAccount? =
        prefs[signedInAccount]?.let { runCatching { Json.decodeFromString<SignedInAccount>(it) }.getOrNull() }

    private fun scopeIn(prefs: Preferences): CreditsCacheScope? =
        accountIn(prefs)?.id?.let { id -> prefs[creditsGeneration]?.let { CreditsCacheScope(id, it) } }

    suspend fun prepareCreditsScope(accountId: String): CreditsCacheScope? {
        val prefs = context.settingsStore.edit {
            if (accountIn(it)?.id == accountId && it[creditsGeneration] == null) {
                it[creditsGeneration] = UUID.randomUUID().toString()
            }
        }
        return scopeIn(prefs)?.takeIf { it.accountId == accountId }
    }

    suspend fun rememberCredits(scope: CreditsCacheScope, summary: CreditsSummary): Boolean {
        val prefs = context.settingsStore.edit {
            if (scopeIn(it) == scope) {
                it[creditsCache] = Json.encodeToString(RememberedCredits.from(scope, summary, System.currentTimeMillis()))
            }
        }
        return scopeIn(prefs) == scope
    }

    val values = context.settingsStore.data.map {
        Settings(
            photoDays = it[photoDays] ?: PhotoPolicy.DEFAULT_RETENTION_DAYS,
            aboutMe = it[aboutMe]?.let { saved -> runCatching { Json.decodeFromString<AboutMe>(saved) }.getOrNull() } ?: AboutMe(),
            sharedKinds = it[shared].orEmpty().mapNotNull(HealthKind::of).toSet(),
            profileName = it[profileName].orEmpty(),
            profilePhoto = it[profilePhoto],
            nutritionPromptSeen = it[nutritionPromptSeen] ?: false,
            onboarding = it[onboardingProgress]?.let { saved ->
                runCatching { Json.decodeFromString<com.piyushdoorwar.ahaarly.core.onboarding.OnboardingProgress>(saved) }.getOrNull()
            },
            termsAcceptedVersion = it[termsAcceptedVersion],
            termsAcceptedAt = it[termsAcceptedAt],
            dashboard = readDashboard(it[dashboard]),
            dashboardSources = DashboardSource.entries.filter { source -> source.name in it[dashboardSources].orEmpty() }.toSet(),
            hydrationSync = it[hydrationSync] ?: false,
            account = it[signedInAccount]?.let { saved ->
                runCatching { Json.decodeFromString<SignedInAccount>(saved) }.getOrNull()
            },
            accountCheckedAt = it[accountCheckedAt],
            creditsScope = scopeIn(it),
            cachedCredits = it[creditsCache]?.let { raw ->
                runCatching { Json.decodeFromString<RememberedCredits>(raw).forScope(scopeIn(it)) }.getOrNull()
            },
            cachedCreditsAt = it[creditsCache]?.let { raw -> runCatching { Json.decodeFromString<RememberedCredits>(raw).savedAt }.getOrNull() },
            deletionCheckRequired = it[deletionCheckRequired] ?: false,
            waitlist = it[waitlistReceipt]?.let { value -> runCatching {
                Json.decodeFromString<com.piyushdoorwar.ahaarly.core.auth.WaitlistReceipt>(value).takeIf { receipt -> receipt.valid() }
            }.getOrNull() },
            profileSyncVersion = it[profileSyncVersion],
            diagnosticsEnabled = it[diagnosticsAndUsage] ?: true,
            shareCatalogProducts = it[shareCatalogProducts] ?: true,
            savePackagedFoods = it[savePackagedFoods] ?: true,
            showLabelInsights = it[showLabelInsights] ?: true,
            theme = com.piyushdoorwar.ahaarly.core.look.ThemeChoice.of(it[theme]),
            appLock = it[appLock] == true, lockAfter = com.piyushdoorwar.ahaarly.core.privacy.LockAfter.of(it[lockAfter]),
            hideRecentsPreview = it[hideRecentsPreview] ?: com.piyushdoorwar.ahaarly.core.privacy.RecentsPreview.HIDE_BY_DEFAULT,
            waterReminder = it[waterReminder]?.let { saved ->
                runCatching { Json.decodeFromString<com.piyushdoorwar.ahaarly.core.dashboard.WaterReminderSettings>(saved).orDefaults() }.getOrNull()
            } ?: com.piyushdoorwar.ahaarly.core.dashboard.WaterReminderSettings(),
            waterReminderAsked = it[waterReminderAsked] ?: false,
            waterReminderPostedAt = it[waterReminderPostedAt],
            waterReminderPostedDay = it[waterReminderPostedDay],
            waterReminderPostedCount = it[waterReminderPostedCount] ?: 0,
            mealPlanSuggestion = it[mealPlanSuggestion] ?: true,
            mealPlanDismissedDay = it[mealPlanDismissedDay],
            catalogBackfillOwner = it[catalogBackfillOwner],
            hostedAiIntroSeen = it[signedInAccount]?.let { encoded ->
                runCatching { Json.decodeFromString<SignedInAccount>(encoded) }.getOrNull()?.let { account ->
                    com.piyushdoorwar.ahaarly.core.auth.HostedAiIntroPolicy.seen(account, it[hostedAiIntroAccounts].orEmpty())
                }
            } ?: false,
            quickNoticeSeen = it[signedInAccount]?.let { encoded ->
                runCatching { Json.decodeFromString<SignedInAccount>(encoded) }.getOrNull()?.let { account ->
                    account.id in it[quickNoticeAccounts].orEmpty() ||
                        com.piyushdoorwar.ahaarly.core.auth.AuthConfig.NOTICE_QUICK_ENTRY in account.seenNotices
                }
            } ?: false,
            dismissedBarcodeNudges = it[dismissedBarcodeNudges].orEmpty(),
            automaticGoal = it[automaticGoal]?.let { saved ->
                runCatching { Json.decodeFromString<com.piyushdoorwar.ahaarly.core.goal.AutomaticGoal>(saved) }.getOrNull()
            },
            automaticProtein = it[automaticProtein]?.let { saved ->
                runCatching { Json.decodeFromString<com.piyushdoorwar.ahaarly.core.goal.AutomaticProtein>(saved) }.getOrNull()
            },
        )
    }

    /** ON-01, ON-02: saved on every change so a rotation or process death resumes at the same step. */
    suspend fun saveOnboarding(progress: com.piyushdoorwar.ahaarly.core.onboarding.OnboardingProgress) =
        context.settingsStore.edit { it[onboardingProgress] = Json.encodeToString(progress) }

    /** ON-04 phase 1: remember the accepted Terms version on this phone. */
    suspend fun acceptTerms(version: String, atEpochMs: Long) = context.settingsStore.edit {
        it[termsAcceptedVersion] = version
        it[termsAcceptedAt] = atEpochMs
    }

    suspend fun setPhotoDays(value: Int) = context.settingsStore.edit { it[photoDays] = value }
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
                DashboardPreferences().withTargets(today(), DailyTargets(about.calorieTarget.takeIf { !about.automaticCalories },
                    about.proteinTarget.takeIf { !about.automaticProtein })),
            )
        }
    }

    suspend fun setDashboardSource(source: DashboardSource, enabled: Boolean) = context.settingsStore.edit {
        val current = it[dashboardSources].orEmpty()
        it[dashboardSources] = if (enabled) current + source.name else current - source.name
    }

    suspend fun setHydrationSync(enabled: Boolean) = context.settingsStore.edit { it[hydrationSync] = enabled }

    suspend fun setGlassSize(value: Double) = context.settingsStore.edit {
        require(com.piyushdoorwar.ahaarly.core.dashboard.validDrinkMl(value))
        it[dashboard] = Json.encodeToString(readDashboard(it[dashboard]).copy(glassMl = value))
    }

    suspend fun markHostedAiIntroSeen(accountId: String): Boolean = context.settingsStore.edit { prefs ->
        val account = prefs[signedInAccount]?.let { Json.decodeFromString<SignedInAccount>(it) } ?: return@edit
        if (account.id != accountId) return@edit
        if (accountId !in prefs[hostedAiIntroAccounts].orEmpty()) {
            prefs[hostedAiIntroAccounts] = prefs[hostedAiIntroAccounts].orEmpty() + accountId
            prefs[profileSyncVersion] = UUID.randomUUID().toString()
        }
    }[hostedAiIntroAccounts].orEmpty().contains(accountId)

    suspend fun markQuickNoticeSeen() = context.settingsStore.edit { prefs ->
        val account = prefs[signedInAccount]?.let { Json.decodeFromString<SignedInAccount>(it) } ?: return@edit
        prefs[quickNoticeAccounts] = prefs[quickNoticeAccounts].orEmpty() + account.id
        prefs[profileSyncVersion] = UUID.randomUUID().toString()
    }

    suspend fun setBottleSize(value: Double) = context.settingsStore.edit {
        it[dashboard] = Json.encodeToString(readDashboard(it[dashboard]).copy(bottleMl = value))
    }

    /** MP-35: only an explicit confirmation can call this; preserve every other profile value. */
    internal suspend fun addAvoidedFood(raw: String, expectedAccountId: String): Boolean {
        val name = raw.trim()
        if (name.isBlank() || name.length > 40) return false
        var accepted = false
        context.settingsStore.edit { prefs ->
            val account = prefs[signedInAccount]?.let { Json.decodeFromString<SignedInAccount>(it) }
            if (account?.id != expectedAccountId) return@edit
            val current = prefs[aboutMe]?.let { Json.decodeFromString<AboutMe>(it) } ?: AboutMe()
            val updated = current.foodPreferences.withAvoidedFood(name)
            accepted = updated.avoidedFoods.any { it.equals(name, ignoreCase = true) }
            if (updated != current.foodPreferences) prefs[aboutMe] = Json.encodeToString(current.copy(foodPreferences = updated))
        }
        return accepted
    }

    /** PR-17: the glass size is saved with the targets; null leaves it as it is. */
    suspend fun saveProfile(name: String, about: AboutMe, fluids: Int?, steps: Int?, glassMl: Double? = null) = context.settingsStore.edit {
        require(glassMl == null || com.piyushdoorwar.ahaarly.core.dashboard.validDrinkMl(glassMl))
        val current = readDashboard(it[dashboard])
        val targets = savedTargets(current.targetsOn(today()), about, fluids, steps)
        val updated = current.withTargets(today(), targets)
        it[dashboard] = Json.encodeToString(glassMl?.let { ml -> updated.copy(glassMl = ml) } ?: updated)
        it[profileName] = name
        val previous = it[aboutMe]?.let { stored -> runCatching { Json.decodeFromString<AboutMe>(stored) }.getOrNull() } ?: AboutMe()
        it[aboutMe] = Json.encodeToString(withSavedDates(previous, about, System.currentTimeMillis()))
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

    internal suspend fun restoreBackup(value: BackupPreferences, profile: BackupProfile, photo: String?) {
        // MP-68: only a backup that carries a plan replaces the current one.
        value.mealPlan?.let { restored -> FixedMealPlanStore(context).update { restored.withoutOffers() } }
        context.settingsStore.edit {
            // BK-22, ST-06: model and effort from older backups are ignored.
            it[photoDays] = value.photoDays
            it[mealPlanSuggestion] = value.mealPlanSuggestion
            it[hideRecentsPreview] = value.hideRecentsPreview
            it[theme] = value.theme
            // DH-33: the switch, window and interval restore; the permission and history never do.
            it[waterReminder] = Json.encodeToString((value.waterReminder ?: com.piyushdoorwar.ahaarly.core.dashboard.WaterReminderSettings()).orDefaults())
            it.remove(mealPlanDismissedDay)
            it[profileName] = profile.name
            // CG-21: mode, weight and height restore with About me; an older backup without a mode
            // resolves by CG-12. Today's goal is worked out again at the next foreground computation.
            val restoredAbout = restoredCalorieGoalFields(profile.about_me)
            it[aboutMe] = Json.encodeToString(restoredAbout)
            it.remove(automaticGoal)
            it.remove(automaticProtein)
            it[profileSyncVersion] = UUID.randomUUID().toString()
            it[dashboard] = Json.encodeToString(value.dashboard ?: DashboardPreferences().withTargets(
                today(), DailyTargets(restoredAbout.calorieTarget.takeIf { !restoredAbout.automaticCalories },
                    restoredAbout.proteinTarget.takeIf { !restoredAbout.automaticProtein }),
            ))
            if (photo == null) it.remove(profilePhoto) else it[profilePhoto] = photo
        }
    }
    /**
     * CG-09, DH-09a: store today's automatic goal and record it in target history with the automatic marker.
     * With no goal (CG-10) nothing is recorded for [day], and an automatic entry already recorded for it is cleared.
     * Ignored once the mode is Fixed, so a late computation never overwrites a typed target.
     */
    /** CG-12: both automatic targets can be worked out and nothing was chosen, so Automatic is stored. */
    suspend fun adoptAutomaticMode() = context.settingsStore.edit {
        val about = it[aboutMe]?.let { stored -> runCatching { Json.decodeFromString<AboutMe>(stored) }.getOrNull() } ?: AboutMe()
        if (com.piyushdoorwar.ahaarly.core.goal.CalorieGoal.modeChosen(about.calorieMode, about.proteinMode)) return@edit
        val automatic = com.piyushdoorwar.ahaarly.core.goal.CalorieGoal.AUTOMATIC
        it[aboutMe] = Json.encodeToString(about.copy(calorieMode = automatic, proteinMode = automatic))
    }

    suspend fun recordAutomaticGoal(day: LocalDate, goal: com.piyushdoorwar.ahaarly.core.goal.AutomaticGoal?) =
        context.settingsStore.edit {
            val about = it[aboutMe]?.let { stored -> runCatching { Json.decodeFromString<AboutMe>(stored) }.getOrNull() } ?: AboutMe()
            if (!about.automaticCalories) return@edit
            require(goal == null || goal.date == day.toString())
            val current = readDashboard(it[dashboard])
            val onDay = current.targetsOn(day)
            if (goal != null) {
                it[automaticGoal] = Json.encodeToString(goal)
                it[dashboard] = Json.encodeToString(current.withTargets(day,
                    onDay.copy(calories = goal.calories, caloriesAutomatic = true)))
            } else {
                it.remove(automaticGoal)
                if (current.targets[day.toString()]?.caloriesAutomatic == true) {
                    it[dashboard] = Json.encodeToString(current.copy(targets = current.targets +
                        (day.toString() to onDay.copy(calories = null, caloriesAutomatic = false))))
                }
            }
        }

    /** PT-11, PT-18: as [recordAutomaticGoal], for the protein target. */
    suspend fun recordAutomaticProtein(day: LocalDate, target: com.piyushdoorwar.ahaarly.core.goal.AutomaticProtein?) =
        context.settingsStore.edit {
            val about = it[aboutMe]?.let { stored -> runCatching { Json.decodeFromString<AboutMe>(stored) }.getOrNull() } ?: AboutMe()
            if (!about.automaticProtein) return@edit
            require(target == null || target.date == day.toString())
            val current = readDashboard(it[dashboard])
            val onDay = current.targetsOn(day)
            if (target != null) {
                it[automaticProtein] = Json.encodeToString(target)
                it[dashboard] = Json.encodeToString(current.withTargets(day,
                    onDay.copy(protein = target.grams, proteinAutomatic = true)))
            } else {
                it.remove(automaticProtein)
                if (current.targets[day.toString()]?.proteinAutomatic == true) {
                    it[dashboard] = Json.encodeToString(current.copy(targets = current.targets +
                        (day.toString() to onDay.copy(protein = null, proteinAutomatic = false))))
                }
            }
        }

    /** MP-81: Stop planning a meal, or its Undo, changes only Meals I plan. */
    suspend fun setMealSlots(slots: Set<String>) = context.settingsStore.edit {
        val about = it[aboutMe]?.let { stored -> runCatching { Json.decodeFromString<AboutMe>(stored) }.getOrNull() } ?: AboutMe()
        it[aboutMe] = Json.encodeToString(about.copy(foodPreferences = about.foodPreferences.copy(mealSlots = slots)))
    }

    suspend fun setShared(kind: HealthKind, on: Boolean) = context.settingsStore.edit {
        val current = it[shared].orEmpty()
        it[shared] = if (on) current + kind.key else current - kind.key
    }

    /** RSI-18 isolated shadow only: require an already verified owner, a fresh account
     * check and no pending deletion recovery. Never claim/rebind or refresh here. */
    internal suspend fun permitsIsolatedSavedFoodRead(accountId: String, nowEpochMs: Long): Boolean {
        val prefs = context.settingsStore.data.first()
        val account = prefs[signedInAccount]?.let { encoded ->
            runCatching { Json.decodeFromString<SignedInAccount>(encoded) }.getOrNull()
        }
        return account?.id == accountId && prefs[localOwner] == accountId &&
            prefs[deletionCheckRequired] != true &&
            !AuthPolicy.isRefreshDue(prefs[accountCheckedAt], nowEpochMs)
    }

    suspend fun claimLocalLibrary(verifiedId: String, subjectHash: String? = null, rebind: Boolean = false): Boolean =
        context.settingsStore.edit { prefs ->
            if (AuthPolicy.canUseLocalLibrary(prefs[localOwner], verifiedId) ||
                rebind && AuthPolicy.canRebindLocalLibrary(prefs[localOwner], verifiedId, prefs[localSubjectHash], subjectHash)) {
                prefs[localOwner] = verifiedId
                if (subjectHash != null) prefs[localSubjectHash] = subjectHash
            }
        }[localOwner] == verifiedId

    suspend fun canRebindLocalLibrary(verifiedId: String, subjectHash: String?): Boolean =
        context.settingsStore.data.map { prefs ->
            AuthPolicy.canRebindLocalLibrary(prefs[localOwner], verifiedId, prefs[localSubjectHash], subjectHash)
        }.first()

    suspend fun saveAccount(account: SignedInAccount, checkedAtEpochMs: Long, syncedProfile: String? = null,
        verifiedSignIn: Boolean = false) =
        context.settingsStore.edit {
            if (accountIn(it)?.id != account.id || verifiedSignIn) {
                it.remove(creditsCache)
                it[creditsGeneration] = UUID.randomUUID().toString()
            }
            it[signedInAccount] = Json.encodeToString(account)
            it.remove(waitlistReceipt)
            it[accountCheckedAt] = checkedAtEpochMs
            if (verifiedSignIn) it.remove(deletionCheckRequired)
            if (syncedProfile != null && it[profileSyncVersion] == syncedProfile) it.remove(profileSyncVersion)
        }

    suspend fun saveWaitlist(receipt: com.piyushdoorwar.ahaarly.core.auth.WaitlistReceipt?) = context.settingsStore.edit {
        if (receipt == null) it.remove(waitlistReceipt)
        else { require(receipt.valid()); it[waitlistReceipt] = Json.encodeToString(receipt) }
    }

    // Local boolean only; not exported with backup/profile or sent to telemetry.
    internal suspend fun setDeletionCheckRequired(required: Boolean) = context.settingsStore.edit {
        if (required) it[deletionCheckRequired] = true else it.remove(deletionCheckRequired)
    }

    suspend fun clearAccount() = context.settingsStore.edit {
        it.remove(signedInAccount)
        it.remove(accountCheckedAt)
        it.remove(creditsCache)
        it.remove(creditsGeneration)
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
                prefs.remove(onboardingMilestones)
                prefs.remove(retentionFirstDay)
                prefs.remove(retentionLastDay)
                resolved = null
            } else {
                val existing = prefs[telemetryInstallId]
                val valid = if (com.piyushdoorwar.ahaarly.core.telemetry.TelemetryScrubber.isValidInstallId(existing)) {
                    existing!!
                } else {
                    prefs.remove(onboardingMilestones)
                    prefs.remove(retentionFirstDay)
                    prefs.remove(retentionLastDay)
                    UUID.randomUUID().toString().also { prefs[telemetryInstallId] = it }
                }
                resolved = valid
            }
        }
        return resolved
    }

    // OB-L4: claim once per UTC day, across restarts and concurrent callers.
    // All epoch state stays in the existing private settings store.
    internal suspend fun claimAppOpen(day: Long): com.piyushdoorwar.ahaarly.core.telemetry.RetentionAge? {
        if (day < 0 || day > LocalDate.of(9999, 12, 31).toEpochDay()) return null
        var claimed: com.piyushdoorwar.ahaarly.core.telemetry.RetentionAge? = null
        context.settingsStore.edit { prefs ->
            if (prefs[diagnosticsAndUsage] == false) return@edit
            if (!com.piyushdoorwar.ahaarly.core.telemetry.TelemetryScrubber.isValidInstallId(prefs[telemetryInstallId])) {
                prefs[telemetryInstallId] = UUID.randomUUID().toString()
                prefs.remove(onboardingMilestones)
                prefs.remove(retentionFirstDay)
                prefs.remove(retentionLastDay)
            }
            val first = prefs[retentionFirstDay] ?: day
            val last = prefs[retentionLastDay]
            if (day < first || (last != null && day <= last)) return@edit
            val age = com.piyushdoorwar.ahaarly.core.telemetry.RetentionAge.from(first, day) ?: return@edit
            prefs[retentionFirstDay] = first
            prefs[retentionLastDay] = day
            claimed = age
        }
        return claimed
    }

    // OB-L3: one durable claim per consent/install epoch. Claim before enqueue:
    // a process/disk failure may lose a sample, but never repeats local emission.
    internal suspend fun claimOnboarding(name: String): Boolean {
        if (name !in com.piyushdoorwar.ahaarly.core.telemetry.TelemetryScrubber.eventsByCategory
                .getValue("onboarding")) return false
        var claimed = false
        context.settingsStore.edit { prefs ->
            if (prefs[diagnosticsAndUsage] == false) return@edit
            if (!com.piyushdoorwar.ahaarly.core.telemetry.TelemetryScrubber.isValidInstallId(prefs[telemetryInstallId])) {
                prefs[telemetryInstallId] = UUID.randomUUID().toString()
                prefs.remove(onboardingMilestones)
                prefs.remove(retentionFirstDay)
                prefs.remove(retentionLastDay)
            }
            val seen = prefs[onboardingMilestones].orEmpty()
            if (name !in seen) {
                prefs[onboardingMilestones] = seen + name
                claimed = true
            }
        }
        return claimed
    }

    suspend fun setMealPlanSuggestion(enabled: Boolean) = context.settingsStore.edit { it[mealPlanSuggestion] = enabled }

    internal suspend fun dismissMealPlanSuggestion(day: LocalDate) = context.settingsStore.edit {
        it[mealPlanDismissedDay] = day.toString()
    }

    suspend fun setShowLabelInsights(enabled: Boolean) = context.settingsStore.edit {
        it[showLabelInsights] = enabled
    }

    suspend fun setTheme(value: com.piyushdoorwar.ahaarly.core.look.ThemeChoice) = context.settingsStore.edit { it[theme] = value.key }

    suspend fun setAppLock(on: Boolean) = context.settingsStore.edit { it[appLock] = on }

    suspend fun setLockAfter(value: com.piyushdoorwar.ahaarly.core.privacy.LockAfter) = context.settingsStore.edit { it[lockAfter] = value.key }

    suspend fun setHideRecentsPreview(enabled: Boolean) = context.settingsStore.edit {
        it[hideRecentsPreview] = enabled
    }

    /** DH-28: saves at once, outside the Daily targets draft. */
    suspend fun setWaterReminder(value: com.piyushdoorwar.ahaarly.core.dashboard.WaterReminderSettings) {
        require(value.valid())
        context.settingsStore.edit { it[waterReminder] = Json.encodeToString(value) }
    }

    suspend fun markWaterReminderAsked() = context.settingsStore.edit { it[waterReminderAsked] = true }

    /** DH-30: the last post and the count for its local calendar day. */
    suspend fun recordWaterReminderPosted(at: Instant, day: LocalDate) = context.settingsStore.edit {
        val sameDay = it[waterReminderPostedDay] == day.toString()
        it[waterReminderPostedAt] = at.toEpochMilli()
        it[waterReminderPostedDay] = day.toString()
        it[waterReminderPostedCount] = (if (sameDay) it[waterReminderPostedCount] ?: 0 else 0) + 1
    }

    suspend fun setSavePackagedFoods(enabled: Boolean) = context.settingsStore.edit {
        it[savePackagedFoods] = enabled
    }

    suspend fun setShareCatalogProducts(enabled: Boolean) = context.settingsStore.edit {
        it[shareCatalogProducts] = enabled
    }

    suspend fun dismissBarcodeNudge(key: String) = context.settingsStore.edit {
        it[dismissedBarcodeNudges] = it[dismissedBarcodeNudges].orEmpty() + key
    }

    suspend fun markCatalogBackfillDone(owner: String) = context.settingsStore.edit { it[catalogBackfillOwner] = owner }

    suspend fun setDiagnosticsEnabled(enabled: Boolean): String? {
        var newId: String? = null
        context.settingsStore.edit { prefs ->
            prefs[diagnosticsAndUsage] = enabled
            prefs.remove(onboardingMilestones)
            prefs.remove(retentionFirstDay)
            prefs.remove(retentionLastDay)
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

/**
 * CG-09, CG-11, PT-12: the targets a Profile save records for today. An Automatic number stays the worked-out one
 * until it is worked out again from the saved values; a Fixed one records what was typed.
 */
internal fun savedTargets(today: DailyTargets, about: AboutMe, fluids: Int?, steps: Int?): DailyTargets {
    val calories = if (about.automaticCalories) today.calories.takeIf { today.caloriesAutomatic } else about.calorieTarget
    val protein = if (about.automaticProtein) today.protein.takeIf { today.proteinAutomatic } else about.proteinTarget
    return DailyTargets(calories, protein, fluids, steps,
        caloriesAutomatic = about.automaticCalories && today.caloriesAutomatic && today.calories != null,
        proteinAutomatic = about.automaticProtein && today.proteinAutomatic && today.protein != null)
}

/** CG-21, CG-16a: restored About me keeps only a known mode and in-range Profile weight and height. */
internal fun restoredCalorieGoalFields(about: AboutMe): AboutMe {
    val goal = com.piyushdoorwar.ahaarly.core.goal.CalorieGoal
    val weightOk = goal.validWeight(about.weightKg)
    val heightOk = goal.validHeight(about.heightCm)
    return about.copy(
        calorieMode = about.calorieMode?.takeIf { it in goal.MODES },
        proteinMode = about.proteinMode?.takeIf { it in goal.MODES },
        strength = about.strength?.takeIf { it in com.piyushdoorwar.ahaarly.core.goal.ProteinGoal.STRENGTH },
        weightKg = about.weightKg.takeIf { weightOk }, weightSavedAt = about.weightSavedAt.takeIf { weightOk },
        heightCm = about.heightCm.takeIf { heightOk }, heightSavedAt = about.heightSavedAt.takeIf { heightOk },
    )
}

/** CG-25: a saved date of this value asks for a new one: the same number was typed again over a newer reading. */
internal const val RETYPED_MEASURE = -1L

/** CG-02, CG-16a: a Profile weight or height is dated when it was saved; an unchanged value keeps its date. */
internal fun withSavedDates(previous: AboutMe, next: AboutMe, nowEpochMs: Long): AboutMe = next.copy(
    weightSavedAt = when {
        next.weightKg == null -> null
        next.weightSavedAt != RETYPED_MEASURE && next.weightKg == previous.weightKg && previous.weightSavedAt != null -> previous.weightSavedAt
        else -> nowEpochMs
    },
    heightSavedAt = when {
        next.heightCm == null -> null
        next.heightSavedAt != RETYPED_MEASURE && next.heightCm == previous.heightCm && previous.heightSavedAt != null -> previous.heightSavedAt
        else -> nowEpochMs
    },
)
