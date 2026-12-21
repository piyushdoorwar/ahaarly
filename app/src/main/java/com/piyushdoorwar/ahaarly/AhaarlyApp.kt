package com.piyushdoorwar.ahaarly

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.room.Room
import com.piyushdoorwar.ahaarly.claude.ClaudeService
import com.piyushdoorwar.ahaarly.core.auth.AuthConfig
import com.piyushdoorwar.ahaarly.core.integrity.IntegrityConfig
import com.piyushdoorwar.ahaarly.core.update.BackendVersionGate
import com.piyushdoorwar.ahaarly.data.auth.BackendAuthClient
import com.piyushdoorwar.ahaarly.data.auth.GoogleCredentialHelper
import com.piyushdoorwar.ahaarly.data.auth.GoogleIdTokenOutcome
import com.piyushdoorwar.ahaarly.data.backup.BackupRepository
import com.piyushdoorwar.ahaarly.data.backup.SyncSettingsTracker
import com.piyushdoorwar.ahaarly.data.catalog.MyFoodCatalogWorker
import com.piyushdoorwar.ahaarly.data.catalog.catalogDraftExpired
import com.piyushdoorwar.ahaarly.data.db.AhaarlyDatabase
import com.piyushdoorwar.ahaarly.data.db.DayChatRepository
import com.piyushdoorwar.ahaarly.data.db.DrinkRepository
import com.piyushdoorwar.ahaarly.data.db.EntrySyncRepository
import com.piyushdoorwar.ahaarly.data.db.PackagedSaveRepository
import com.piyushdoorwar.ahaarly.data.db.backupRestoreMigration
import com.piyushdoorwar.ahaarly.data.db.conversationMigration
import com.piyushdoorwar.ahaarly.data.db.drinkMigration
import com.piyushdoorwar.ahaarly.data.db.foodEditMigration
import com.piyushdoorwar.ahaarly.data.db.myFoodCatalogMigration
import com.piyushdoorwar.ahaarly.data.db.promptVersionMigration
import com.piyushdoorwar.ahaarly.data.db.replyFailureMigration
import com.piyushdoorwar.ahaarly.data.db.syncOutboxCallback
import com.piyushdoorwar.ahaarly.data.db.syncOutboxMigration
import com.piyushdoorwar.ahaarly.data.db.usageCreditsMigration
import com.piyushdoorwar.ahaarly.data.db.usageRouteMigration
import com.piyushdoorwar.ahaarly.data.drive.DriveBackup
import com.piyushdoorwar.ahaarly.data.drive.DriveSyncScheduler
import com.piyushdoorwar.ahaarly.data.drive.RoomSyncSource
import com.piyushdoorwar.ahaarly.data.images.PhotoStore
import com.piyushdoorwar.ahaarly.data.prefs.SettingsStore
import com.piyushdoorwar.ahaarly.data.secure.SessionStore
import com.piyushdoorwar.ahaarly.data.telemetry.AppTelemetry
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway
import com.piyushdoorwar.ahaarly.health.HealthSyncGateway
import com.piyushdoorwar.ahaarly.ui.components.SavedFoodFeedback
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

open class AhaarlyApp : Application() {
    val container by lazy { createContainer() }
    internal open fun createContainer() = AppContainer(this)

    override fun onCreate() {
        super.onCreate()
        container.telemetry.installCrashHandler()
    }
}

class AppContainer internal constructor(
    private val app: Application,
    private val authTransport: ((URL) -> HttpURLConnection)? = null,
    internal val requestGoogleIdToken: suspend (Context, Boolean) -> GoogleIdTokenOutcome =
        GoogleCredentialHelper::requestIdToken,
    private val writeHealth: HealthSyncGateway? = null,
    private val claudeService: ClaudeService? = null,
    private val sessionStore: SessionStore? = null,
    private val startBackground: Boolean = true,
    internal val exportContract: ActivityResultContract<String, Uri?> =
        ActivityResultContracts.CreateDocument("application/json"),
) {
    private val backgroundHandler = CoroutineExceptionHandler { _, _ -> /* Guarded background scope (APP-4). */ }
    private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO + backgroundHandler)
    internal val creditsRefreshRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    internal val insufficientCreditsRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    /** X-4: every authoritative 401 across AI, credits, vouchers, and catalog flows routes here. */
    internal val unauthorizedSessions = MutableSharedFlow<Pair<Int, String>>(extraBufferCapacity = 4)

    internal fun requestCreditsRefresh() {
        creditsRefreshRequests.tryEmit(Unit)
    }

    internal fun requestInsufficientCreditsPrompt() {
        insufficientCreditsRequests.tryEmit(Unit)
    }

    internal fun reportUnauthorizedSession(statusCode: Int, sessionToken: String) {
        if (com.piyushdoorwar.ahaarly.core.auth.AuthPolicy.isAuthoritativeSignOutStatus(statusCode) && sessionToken.isNotBlank()) {
            unauthorizedSessions.tryEmit(statusCode to sessionToken)
        }
    }

    val database by lazy {
        Room.databaseBuilder(app, AhaarlyDatabase::class.java, "ahaarly.db")
            .addMigrations(
                conversationMigration(app), backupRestoreMigration(app), drinkMigration(app),
                usageRouteMigration(app), replyFailureMigration(app), foodEditMigration(app),
                promptVersionMigration(app), syncOutboxMigration(app), myFoodCatalogMigration(app),
                usageCreditsMigration(app),
            ).addCallback(syncOutboxCallback(app)).build()
    }
    val photos by lazy { PhotoStore(app) }
    val sessions by lazy { sessionStore ?: SessionStore(app) }
    val versionName by lazy { runCatching { app.packageManager.getPackageInfo(app.packageName, 0).versionName }.getOrNull() }
    val backendVersion by lazy { BackendVersionGate(versionName) }
    val authClient by lazy {
        authTransport?.let { BackendAuthClient(versionName, backendVersion, AuthConfig.BASE_URL, it) }
            ?: BackendAuthClient(versionName, backendVersion)
    }
    internal val savedFoodFeedback by lazy { SavedFoodFeedback() }
    val settings by lazy { SettingsStore(app) }
    internal val mealPlanStore by lazy { com.piyushdoorwar.ahaarly.data.prefs.FixedMealPlanStore(app) }
    internal val syncSettings by lazy { SyncSettingsTracker(database, settings) }
    internal val syncSource by lazy { RoomSyncSource(database, syncSettings, photos, app.cacheDir) }
    val telemetry by lazy { AppTelemetry(app, settings) }
    /** PI-01, PI-10: Play Integrity in the Play build; the site build's class is a no-op. Memory only (PI-15). */
    internal val integrity by lazy { com.piyushdoorwar.ahaarly.data.integrity.AppIntegrity(app, background) }
    val claude by lazy { claudeService ?: ClaudeService(app, integrity.gate) }
    val health by lazy { HealthConnectGateway(app, telemetry) }
    /** Spec 41: the automatic daily calorie goal, worked out on the phone. */
    internal val calorieGoal by lazy { com.piyushdoorwar.ahaarly.data.goal.CalorieGoalService(settings, health) }
    internal val backup by lazy { BackupRepository(app, database, settings, photos) }
    internal val drive by lazy { DriveBackup(app, backup, settings, syncSource, versionName.orEmpty(), telemetry) }
    internal val driveScheduler by lazy { DriveSyncScheduler(app, drive, database, settings) }
    val drinks by lazy { DrinkRepository(database, writeHealth ?: health, settings, telemetry::startNutritionWriteAudit) }
    val chat by lazy {
        DayChatRepository(database, photos, claude, health, telemetry,
            lookupCatalogProduct = { code -> sessions.useSaved()?.let { authClient.lookupBarcode(code, it).asFood() } })
    }
    internal val packaged by lazy { PackagedSaveRepository(database, settings, versionName) }
    val sync by lazy {
        EntrySyncRepository(database.dayDao(), writeHealth ?: health, settings, drinks, packaged::approve,
            telemetry::startNutritionWriteAudit)
    }

    init {
        background.launch {
            runCatching { SessionStore.clearLegacyApiKey(app) }
            runCatching { photos.cleanupTempFiles() }
        }
        if (startBackground) {
            // DH-30, DH-32: the local water reminder check; it decides itself whether to post.
            runCatching { com.piyushdoorwar.ahaarly.data.reminders.WaterReminders.schedule(app) }
            background.launch { syncSettings.observe() }
            // PI-06, PI-10: the remembered credits summary drives warm-up, at start and after each refresh.
            background.launch {
                settings.values
                    .map { IntegrityConfig.fromIntegrity(it.cachedCredits?.integrity) }
                    .distinctUntilChanged()
                    .collect { integrity.configure(it) }
            }
            background.launch { driveScheduler.observe() }
            background.launch {
                database.myFoodCatalog().observe().collect { rows ->
                    for (row in rows.filter { it.state == "pending" }) {
                        try {
                            if (catalogDraftExpired(row.createdAt))
                                database.myFoodCatalog().finish(row.foodId, row.operationId, "expired")
                            else MyFoodCatalogWorker.enqueue(app, row)
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) { /* Receipt remains pending; next startup retries scheduling. */ }
                    }
                }
            }
        }
    }

    internal fun reportLocalCatalogMatch() {
        background.launch {
            try {
                sessions.useSaved()?.let { authClient.recordLocalCatalogMatch(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // A count is best effort. Offline lookups still work using My Foods.
            }
        }
    }
}
