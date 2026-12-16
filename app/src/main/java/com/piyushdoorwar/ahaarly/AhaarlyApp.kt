package com.piyushdoorwar.ahaarly

import android.app.Application
import androidx.room.Room
import com.piyushdoorwar.ahaarly.claude.ClaudeService
import com.piyushdoorwar.ahaarly.data.backup.BackupRepository
import com.piyushdoorwar.ahaarly.data.backup.SyncSettingsTracker
import com.piyushdoorwar.ahaarly.data.drive.DriveBackup
import com.piyushdoorwar.ahaarly.data.drive.DriveSyncScheduler
import com.piyushdoorwar.ahaarly.data.drive.RoomSyncSource
import com.piyushdoorwar.ahaarly.data.db.AhaarlyDatabase
import com.piyushdoorwar.ahaarly.data.db.conversationMigration
import com.piyushdoorwar.ahaarly.data.db.drinkMigration
import com.piyushdoorwar.ahaarly.data.db.usageRouteMigration
import com.piyushdoorwar.ahaarly.data.db.replyFailureMigration
import com.piyushdoorwar.ahaarly.data.db.foodEditMigration
import com.piyushdoorwar.ahaarly.data.db.promptVersionMigration
import com.piyushdoorwar.ahaarly.data.db.syncOutboxMigration
import com.piyushdoorwar.ahaarly.data.db.syncOutboxCallback
import com.piyushdoorwar.ahaarly.data.db.DrinkRepository
import com.piyushdoorwar.ahaarly.data.db.backupRestoreMigration
import com.piyushdoorwar.ahaarly.data.db.DayChatRepository
import com.piyushdoorwar.ahaarly.data.db.EntrySyncRepository
import com.piyushdoorwar.ahaarly.data.auth.BackendAuthClient
import com.piyushdoorwar.ahaarly.core.update.BackendVersionGate
import com.piyushdoorwar.ahaarly.data.images.PhotoStore
import com.piyushdoorwar.ahaarly.data.prefs.SettingsStore
import com.piyushdoorwar.ahaarly.data.secure.SessionStore
import com.piyushdoorwar.ahaarly.data.telemetry.AppTelemetry
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.MutableSharedFlow

open class AhaarlyApp : Application() {
    val container by lazy { createContainer() }
    internal open fun createContainer() = AppContainer(this)

    override fun onCreate() {
        super.onCreate()
        container.telemetry.installCrashHandler()
    }
}

class AppContainer internal constructor(
    app: Application,
    private val authTransport: ((java.net.URL) -> java.net.HttpURLConnection)? = null,
    internal val requestGoogleIdToken: suspend (android.content.Context, Boolean) -> com.piyushdoorwar.ahaarly.data.auth.GoogleIdTokenOutcome =
        com.piyushdoorwar.ahaarly.data.auth.GoogleCredentialHelper::requestIdToken,
    writeHealth: com.piyushdoorwar.ahaarly.health.HealthSyncGateway? = null,
    claudeService: ClaudeService? = null,
    sessionStore: SessionStore? = null,
    private val startBackground: Boolean = true,
    internal val exportContract: androidx.activity.result.contract.ActivityResultContract<String, android.net.Uri?> =
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json"),
) {
    private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    internal val creditsRefreshRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    internal val insufficientCreditsRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    internal fun requestCreditsRefresh() {
        creditsRefreshRequests.tryEmit(Unit)
    }

    internal fun requestInsufficientCreditsPrompt() {
        insufficientCreditsRequests.tryEmit(Unit)
    }

    val database = Room.databaseBuilder(app, AhaarlyDatabase::class.java, "ahaarly.db")
        .addMigrations(conversationMigration(app), backupRestoreMigration(app), drinkMigration(app),
            usageRouteMigration(app), replyFailureMigration(app), foodEditMigration(app), promptVersionMigration(app),
            syncOutboxMigration(app), com.piyushdoorwar.ahaarly.data.db.myFoodCatalogMigration(app),
            com.piyushdoorwar.ahaarly.data.db.usageCreditsMigration(app)).addCallback(syncOutboxCallback(app)).build()
    val photos = PhotoStore(app)
    val sessions = sessionStore ?: SessionStore(app)
    val versionName = runCatching { app.packageManager.getPackageInfo(app.packageName, 0).versionName }.getOrNull()
    val backendVersion = BackendVersionGate(versionName)
    val authClient = authTransport?.let { BackendAuthClient(versionName, backendVersion,
        com.piyushdoorwar.ahaarly.core.auth.AuthConfig.BASE_URL, it) } ?: BackendAuthClient(versionName, backendVersion)
    internal val savedFoodFeedback = com.piyushdoorwar.ahaarly.ui.components.SavedFoodFeedback()
    val settings = SettingsStore(app)
    internal val syncSettings = SyncSettingsTracker(database, settings)
    internal val syncSource = RoomSyncSource(database, syncSettings, photos, app.cacheDir)
    val telemetry = AppTelemetry(app, settings)
    val claude = claudeService ?: ClaudeService(app)
    val health = HealthConnectGateway(app, telemetry)
    internal val backup = BackupRepository(app, database, settings, photos)
    internal val drive = DriveBackup(app, backup, settings, syncSource, versionName.orEmpty(), telemetry)
    internal val driveScheduler = DriveSyncScheduler(app, drive, database, settings)
    val drinks = DrinkRepository(database, writeHealth ?: health, settings, telemetry::startNutritionWriteAudit)
    val chat = DayChatRepository(database, photos, claude, health, telemetry,
        lookupCatalogProduct = { code -> sessions.useSaved()?.let { authClient.lookupBarcode(code, it).asFood() } })
    internal val packaged = com.piyushdoorwar.ahaarly.data.db.PackagedSaveRepository(database, settings, versionName)
    val sync = EntrySyncRepository(database.dayDao(), writeHealth ?: health, settings, drinks, packaged::approve,
        telemetry::startNutritionWriteAudit)

    init {
        background.launch { SessionStore.clearLegacyApiKey(app) }
        if (startBackground) {
            background.launch { syncSettings.observe() }
            background.launch { driveScheduler.observe() }
            background.launch {
                database.myFoodCatalog().observe().collect { rows ->
                    for (row in rows.filter { it.state == "pending" }) {
                        try {
                            if (com.piyushdoorwar.ahaarly.data.catalog.catalogDraftExpired(row.createdAt))
                                database.myFoodCatalog().finish(row.foodId, row.operationId, "expired")
                            else com.piyushdoorwar.ahaarly.data.catalog.MyFoodCatalogWorker.enqueue(app, row)
                        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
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
            } catch (_: IOException) {
                // A count is best effort. Offline lookups still work using My Foods.
            }
        }
    }
}
