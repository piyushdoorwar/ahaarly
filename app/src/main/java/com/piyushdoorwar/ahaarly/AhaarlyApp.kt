package com.piyushdoorwar.ahaarly

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import com.piyushdoorwar.ahaarly.claude.ClaudeService
import com.piyushdoorwar.ahaarly.core.auth.AuthConfig
import com.piyushdoorwar.ahaarly.core.integrity.IntegrityConfig
import com.piyushdoorwar.ahaarly.core.update.BackendVersionGate
import com.piyushdoorwar.ahaarly.data.auth.BackendAuthClient
import com.piyushdoorwar.ahaarly.data.auth.GoogleCredentialHelper
import com.piyushdoorwar.ahaarly.data.auth.GoogleIdTokenOutcome
import com.piyushdoorwar.ahaarly.data.backup.BackupRepository
import com.piyushdoorwar.ahaarly.data.backup.RestoreUndoFile
import com.piyushdoorwar.ahaarly.data.backup.SyncSettingsTracker
import com.piyushdoorwar.ahaarly.data.catalog.MyFoodCatalogWorker
import com.piyushdoorwar.ahaarly.data.catalog.catalogDraftExpired
import com.piyushdoorwar.ahaarly.data.db.AhaarlyDatabase
import com.piyushdoorwar.ahaarly.data.db.DatabaseGate
import com.piyushdoorwar.ahaarly.data.db.DatabaseRecovery
import com.piyushdoorwar.ahaarly.data.db.DayChatRepository
import com.piyushdoorwar.ahaarly.data.db.DrinkRepository
import com.piyushdoorwar.ahaarly.data.db.EntrySyncRepository
import com.piyushdoorwar.ahaarly.data.db.PackagedSaveRepository
import com.piyushdoorwar.ahaarly.core.barcode.CatalogDiscoveryRequest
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
        // ST-29: an interrupted erase finishes before anything is opened or shown.
        runCatching { com.piyushdoorwar.ahaarly.data.erase.PhoneEraser.of(this).finishAtStart() }
        container.telemetry.installCrashHandler()
        com.piyushdoorwar.ahaarly.data.MainThreadCheck.start(this) // QR-11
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

    /** Work that must outlive its screen, such as a removal whose Undo time is over (FL-19). */
    internal fun launch(work: suspend CoroutineScope.() -> Unit) = background.launch(block = work)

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

    /** QR-03: opened before anything else uses it; damage is kept and shown, never deleted. */
    internal val databaseGate by lazy {
        DatabaseGate(app, report = { telemetry.recordError("database_error", "app", errorCodeOverride = it.code) })
    }
    val database: AhaarlyDatabase get() = databaseGate.database
    internal val databaseRecovery by lazy { DatabaseRecovery(app, databaseGate, settings, photos, versionName.orEmpty()) }
    val photos by lazy { PhotoStore(app) }
    /** DC-19 */
    internal val sharedInbox by lazy { com.piyushdoorwar.ahaarly.data.SharedInbox(photos::stageShared) }
    val sessions by lazy { sessionStore ?: SessionStore(app) }
    val versionName by lazy { runCatching { app.packageManager.getPackageInfo(app.packageName, 0).versionName }.getOrNull() }
    val backendVersion by lazy { BackendVersionGate(versionName) }
    val authClient by lazy {
        authTransport?.let { BackendAuthClient(versionName, backendVersion, AuthConfig.BASE_URL, it) }
            ?: BackendAuthClient(versionName, backendVersion)
    }
    internal val savedFoodFeedback by lazy { SavedFoodFeedback(messages) }
    /** UC-23: the one passing message, across every screen. */
    internal val messages = com.piyushdoorwar.ahaarly.ui.components.Messages()
    private var clockChecked = false

    /** QR-01: says once per app start that the phone's date and time can't be right. */
    internal suspend fun checkClock() {
        if (clockChecked) return
        clockChecked = true
        val newest = try {
            listOfNotNull(database.dayDao().latestLoggedEatenAt(), database.drinkDao().latestLoggedConsumedAt()).maxOrNull()
        } catch (error: kotlinx.coroutines.CancellationException) { throw error } catch (_: Exception) { null }
        val built = java.time.LocalDate.ofEpochDay(BuildConfig.BUILD_EPOCH_DAY)
        if (com.piyushdoorwar.ahaarly.core.time.ClockCheck.looksWrong(java.time.Instant.now(), java.time.ZoneId.systemDefault(), built,
                newest?.let(java.time.Instant::ofEpochMilli))) messages.show(com.piyushdoorwar.ahaarly.core.time.ClockCheck.MESSAGE)
    }
    val settings by lazy { SettingsStore(app) }
    /** SEC-13 */
    internal val appLock = com.piyushdoorwar.ahaarly.ui.lock.AppLockController(app, messages) { background.launch { settings.setAppLock(false) } }
    internal val mealPlanStore by lazy { com.piyushdoorwar.ahaarly.data.prefs.FixedMealPlanStore(app) }
    internal val syncSettings by lazy { SyncSettingsTracker(database, settings) }
    internal val syncSource by lazy { RoomSyncSource(database, syncSettings, photos, app.cacheDir) }
    val telemetry by lazy { AppTelemetry(app, settings) }
    /** PI-01, PI-10: Play Integrity in the Play build; the site build's class is a no-op. Memory only (PI-15). */
    internal val integrity by lazy { com.piyushdoorwar.ahaarly.data.integrity.AppIntegrity(app, background) }
    val claude by lazy { claudeService ?: ClaudeService(app, integrity.gate) }
    /** BL-01, BL-10: Google Play Billing in the Play build; the site build's class is a no-op. */
    internal val billing by lazy { com.piyushdoorwar.ahaarly.data.billing.AppBilling(app, background) }
    /** BL-16, BL-19: the purchase outbox, sends and sync. Null in the site build, which sells nothing. */
    internal val playPurchases: com.piyushdoorwar.ahaarly.core.billing.PlayPurchaseSync? by lazy {
        if (!billing.supported) null
        else com.piyushdoorwar.ahaarly.core.billing.PlayPurchaseSync(
            source = billing,
            outbox = com.piyushdoorwar.ahaarly.data.billing.PurchaseOutboxFile(app),
            sender = { productId, token -> sendPlayPurchase(productId, token) },
            // BL-19: a grant refreshes the summary, which moves the ring (LK-80).
            onGranted = ::requestCreditsRefresh,
        )
    }
    private val startupPurchaseSync = java.util.concurrent.atomic.AtomicBoolean(false)
    val health by lazy { HealthConnectGateway(app, telemetry) }
    /** Spec 41: the automatic daily calorie goal, worked out on the phone. */
    internal val calorieGoal by lazy { com.piyushdoorwar.ahaarly.data.goal.CalorieGoalService(settings, health) }
    internal val backup by lazy { BackupRepository(app, database, settings, photos) }
    internal val drive by lazy { DriveBackup(app, backup, settings, syncSource, versionName.orEmpty(), telemetry) }
    internal val driveScheduler by lazy { DriveSyncScheduler(app, drive, database, settings) }
    val drinks by lazy { DrinkRepository(database, writeHealth ?: health, settings, telemetry::startNutritionWriteAudit) }
    val chat by lazy {
        DayChatRepository(database, photos, claude, health, telemetry,
            lookupCatalogProduct = { code -> sessions.useSaved()?.let { authClient.lookupBarcode(code, it).asFood() } },
            catalogSearch = { query -> sessions.useSaved()?.let {
                authClient.discoverCatalog(CatalogDiscoveryRequest(query, emptyList()), it).products } },
            catalogRow = { code -> sessions.useSaved()?.let { authClient.lookupBarcode(code, it) } })
    }
    internal val packaged by lazy { PackagedSaveRepository(database, settings.values, versionName) }
    val sync by lazy {
        EntrySyncRepository(database.dayDao(), writeHealth ?: health, settings, drinks, packaged::approve,
            telemetry::startNutritionWriteAudit)
    }

    init {
        background.launch {
            runCatching { SessionStore.clearLegacyApiKey(app) }
            runCatching { photos.cleanupTempFiles() }
            runCatching {
                val started = System.currentTimeMillis() - (android.os.SystemClock.elapsedRealtime() - android.os.Process.getStartElapsedRealtime())
                com.piyushdoorwar.ahaarly.data.TempFiles.clean(app.cacheDir, started)
            }
            runCatching { RestoreUndoFile(java.io.File(app.noBackupFilesDir, "restore-undo")).current() } // BK-31: drops one past 7 days
        }
        // DX-40: Android itself keeps the choice, so the first frame, system bars, sheets and dialogs follow it too.
        background.launch {
            settings.values.map { it.theme }.distinctUntilChanged().collect { choice ->
                app.getSystemService(android.app.UiModeManager::class.java).setApplicationNightMode(when (choice.dark) {
                    null -> android.app.UiModeManager.MODE_NIGHT_AUTO // follows the phone for one app
                    true -> android.app.UiModeManager.MODE_NIGHT_YES
                    false -> android.app.UiModeManager.MODE_NIGHT_NO
                })
            }
        }
        app.registerActivityLifecycleCallbacks(appLock)
        background.launch(Dispatchers.Main.immediate) {
            settings.values.map { it.appLock to it.lockAfter }.distinctUntilChanged().collect { (on, after) -> appLock.setting(on, after) }
        }
        if (startBackground) {
            // DH-30, DH-32: the local water reminder check; it decides itself whether to post.
            runCatching { com.piyushdoorwar.ahaarly.data.reminders.WaterReminders.schedule(app) }
            // DX-41: an update moves to the chime's channel before the next reminder is due.
            runCatching { com.piyushdoorwar.ahaarly.data.reminders.WaterReminders.ensureChannel(app) }
            background.launch { databaseGate.open() }
            background.launch { databaseGate.awaitReady(); syncSettings.observe() }
            // PI-06, PI-10: the remembered credits summary drives warm-up, at start and after each refresh.
            background.launch {
                settings.values
                    .map { IntegrityConfig.fromIntegrity(it.cachedCredits?.integrity) }
                    .distinctUntilChanged()
                    .collect { integrity.configure(it) }
            }
            background.launch { databaseGate.awaitReady(); driveScheduler.observe() }
            // BL-16: purchases Google Play returns while the app runs go to the outbox, then to the server.
            background.launch {
                val sync = playPurchases ?: return@launch
                billing.updates.collect { update -> if (update.purchases.isNotEmpty()) sync.received(update.purchases) }
            }
            background.launch {
                databaseGate.awaitReady()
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

    /** BL-17: one purchase send with the saved session; a 401 takes the usual session-expired path (GA-03). */
    private suspend fun sendPlayPurchase(productId: String, purchaseToken: String): com.piyushdoorwar.ahaarly.core.billing.PurchaseOutcome {
        val session = sessions.useSaved()?.takeIf { it.isNotBlank() }
            ?: return com.piyushdoorwar.ahaarly.core.billing.PurchaseOutcome.SignInNeeded
        val outcome = authClient.sendPlayPurchase(session, productId, purchaseToken, integrity.gate)
        if (outcome == com.piyushdoorwar.ahaarly.core.billing.PurchaseOutcome.SignInNeeded) reportUnauthorizedSession(401, session)
        return outcome
    }

    /** BL-19: a purchase sync in the background; it skips itself while another one runs. */
    internal fun syncPlayPurchases() {
        val sync = playPurchases ?: return
        background.launch { sync.sync() }
    }

    /** BL-19: the one sync at start, after the first credits summary answer or failure of a signed-in account. */
    internal fun syncPlayPurchasesAtStart() {
        if (startupPurchaseSync.compareAndSet(false, true)) syncPlayPurchases()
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
