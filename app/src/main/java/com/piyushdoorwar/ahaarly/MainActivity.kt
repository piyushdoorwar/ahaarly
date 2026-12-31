package com.piyushdoorwar.ahaarly

import com.piyushdoorwar.ahaarly.ui.sharedItems
import com.piyushdoorwar.ahaarly.ui.publishShortcuts
import com.piyushdoorwar.ahaarly.core.chat.WayIn
import com.piyushdoorwar.ahaarly.data.nextMinuteOrClockChange
import com.piyushdoorwar.ahaarly.ui.components.AskDialog
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import com.piyushdoorwar.ahaarly.ui.components.MessageHost
import androidx.compose.ui.Modifier
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import com.piyushdoorwar.ahaarly.ui.components.NavMotion
import com.piyushdoorwar.ahaarly.ui.components.TabTrail
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.piyushdoorwar.ahaarly.core.chat.PhotoPolicy
import com.piyushdoorwar.ahaarly.core.credits.creditsRing
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway
import com.piyushdoorwar.ahaarly.ui.foods.CatalogSeedScreen
import com.piyushdoorwar.ahaarly.ui.auth.AuthGateState
import com.piyushdoorwar.ahaarly.ui.auth.AuthViewModel
import com.piyushdoorwar.ahaarly.ui.auth.SignInScreen
import com.piyushdoorwar.ahaarly.ui.onboarding.OnboardingScreen
import com.piyushdoorwar.ahaarly.ui.onboarding.OnboardingTermsStep
import com.piyushdoorwar.ahaarly.ui.dashboard.DashboardScreen
import com.piyushdoorwar.ahaarly.ui.dashboard.DashboardViewModel
import com.piyushdoorwar.ahaarly.ui.day.DayScreen
import com.piyushdoorwar.ahaarly.ui.day.DayViewModel
import com.piyushdoorwar.ahaarly.ui.day.FoodLogScreen
import com.piyushdoorwar.ahaarly.ui.foods.FoodEditorChatScreen
import com.piyushdoorwar.ahaarly.ui.foods.MyFoodsScreen
import com.piyushdoorwar.ahaarly.ui.foods.MyFoodsViewModel
import com.piyushdoorwar.ahaarly.ui.components.safeOpenUrl
import com.piyushdoorwar.ahaarly.ui.components.safeStartActivity
import com.piyushdoorwar.ahaarly.ui.privacy.PrivacyActivity
import com.piyushdoorwar.ahaarly.ui.settings.ProfileScreen
import com.piyushdoorwar.ahaarly.ui.components.AppBottomBar
import com.piyushdoorwar.ahaarly.ui.components.AppTab
import com.piyushdoorwar.ahaarly.ui.plan.MealPlanScreen
import com.piyushdoorwar.ahaarly.ui.settings.BackupRecoveryScreen
import com.piyushdoorwar.ahaarly.ui.settings.BackupScreen
import com.piyushdoorwar.ahaarly.ui.settings.BackupStartup
import com.piyushdoorwar.ahaarly.ui.settings.BackupViewModel
import com.piyushdoorwar.ahaarly.ui.settings.HealthConnectScreen
import com.piyushdoorwar.ahaarly.ui.settings.CreditsScreen
import com.piyushdoorwar.ahaarly.ui.settings.VoucherRedemptionScreen
import com.piyushdoorwar.ahaarly.ui.settings.SettingsScreen
import com.piyushdoorwar.ahaarly.ui.settings.SettingsViewModel
import com.piyushdoorwar.ahaarly.ui.settings.UsageScreen
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlyTheme
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import com.piyushdoorwar.ahaarly.ui.update.UpdateViewModel
import com.piyushdoorwar.ahaarly.ui.update.UpdateRequiredNotice
import com.piyushdoorwar.ahaarly.ui.update.RequiredUpdateGate
import com.piyushdoorwar.ahaarly.core.privacy.RecentsPreview
import com.piyushdoorwar.ahaarly.data.db.DatabaseState
import com.piyushdoorwar.ahaarly.ui.settings.DatabaseRecoveryScreen
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    private val auth: AuthViewModel by viewModels()
    private val updates: UpdateViewModel by viewModels()
    private val day: DayViewModel by viewModels()
    private val settings: SettingsViewModel by viewModels()
    /** BL-12: the Buy credits page (Play build only). */
    private val buyCredits: com.piyushdoorwar.ahaarly.ui.settings.BuyCreditsViewModel by viewModels()
    private val foods: MyFoodsViewModel by viewModels()
    private val dashboard: DashboardViewModel by viewModels()
    private val mealPlan: com.piyushdoorwar.ahaarly.ui.plan.MealPlanViewModel by viewModels()
    private val backup: BackupViewModel by viewModels()
    private val onboarding: com.piyushdoorwar.ahaarly.ui.onboarding.OnboardingViewModel by viewModels()
    /** DH-31: a water reminder tap waits here until the signed-in app can open Add drink. */
    private val openAddDrink = kotlinx.coroutines.flow.MutableStateFlow(false)
    /** NV-18: an app icon shortcut waits here only until the app has opened. */
    private val shortcut = kotlinx.coroutines.flow.MutableStateFlow<WayIn?>(null)

    /** NV-18: also a shortcut tapped while the sign-in or setup screen is already open. */
    @androidx.compose.runtime.Composable
    private fun ForgetShortcut() {
        val waiting by shortcut.collectAsStateWithLifecycle()
        LaunchedEffect(waiting) { shortcut.value = null }
    }
    /** DH-28: the one in-context notification question, after a saved drink. */
    private val askWaterPermission = kotlinx.coroutines.flow.MutableStateFlow(false)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** SEC-18: the closed list of ways in; anything else is ignored. */
    private fun handleIntent(intent: Intent?) {
        handleReminderIntent(intent)
        WayIn.of(intent?.action)?.let { way ->
            intent?.action = null
            shortcut.value = way
        }
        intent?.sharedItems(this)?.let { shared ->
            intent.action = null
            lifecycleScope.launch { (application as AhaarlyApp).container.sharedInbox.receive(shared) }
        }
    }

    /**
     * DC-19: the share sheet starts a second copy of the app inside the other app. That copy only takes the
     * items, while it may still read them, then brings the app itself forward.
     */
    private fun passOnShare(): Boolean {
        val shared = intent?.sharedItems(this) ?: return false
        passing = true
        window.setBackgroundDrawableResource(R.color.background)
        lifecycleScope.launch {
            (application as AhaarlyApp).container.sharedInbox.receive(shared)
            finish()
            startActivity(Intent(this@MainActivity, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        }
        return true
    }

    private fun handleReminderIntent(intent: Intent?) {
        if (intent?.action != com.piyushdoorwar.ahaarly.data.reminders.WaterReminders.ACTION_ADD_DRINK) return
        intent.action = null
        com.piyushdoorwar.ahaarly.data.reminders.WaterReminders.clear(this)
        openAddDrink.value = true
    }

    /** DX-40: the theme changes in place, so typed values and open sheets stay; the bars' icons follow it. */
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        window.setBackgroundDrawableResource(R.color.background)
        enableEdgeToEdge()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.piyushdoorwar.ahaarly.ui.components.AppClock.is24Hour = android.text.format.DateFormat.is24HourFormat(this)
        enableEdgeToEdge()
        // ST-27 / SEC-03: hidden until the stored preference is read, then it follows the switch.
        setRecentsScreenshotEnabled(RecentsPreview.screenshotEnabled(RecentsPreview.HIDE_BY_DEFAULT))
        if (savedInstanceState == null && !isTaskRoot && passOnShare()) return
        if (savedInstanceState == null) handleIntent(intent)
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.Default) { publishShortcuts(applicationContext) } // NV-18
        // QR-03: nothing that reads the data starts until the database has opened.
        val gate = (application as AhaarlyApp).container.databaseGate
        if (gate.state.value == DatabaseState.Ready) start()
        else lifecycleScope.launch {
            launch { gate.open() }
            gate.awaitReady()
            start()
        }
        lifecycleScope.launch {
            // This process still holds the old database, also when a background job met the damage: start again.
            gate.awaitDamageInUse()
            startActivity(Intent.makeRestartActivityTask(componentName))
            Runtime.getRuntime().exit(0)
        }
        setContent {
            AhaarlyTheme {
                val data by gate.state.collectAsStateWithLifecycle()
                when (data) {
                    DatabaseState.Checking -> Box(Modifier.fillMaxSize().background(LocalAhaarlyColors.current.background))
                    is DatabaseState.Unusable -> if (!started) DatabaseRecoveryScreen(androidx.lifecycle.viewmodel.compose.viewModel())
                    DatabaseState.Ready -> {
                        // SEC-13: locked, the app is not composed at all; its saved state waits for the unlock.
                        val locked by appLock.locked.collectAsStateWithLifecycle()
                        val kept = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
                        when (locked) {
                            null -> Box(Modifier.fillMaxSize().background(LocalAhaarlyColors.current.background))
                            true -> com.piyushdoorwar.ahaarly.ui.lock.AppLockScreen(onShown = {
                                blank.show()
                                if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) appLock.offer(this)
                            }) { appLock.ask(this, "Unlock Ahaarly") {} }
                            false -> kept.SaveableStateProvider("app") { AppContent() }
                        }
                    }
                }
            }
        }
    }

    private var started = false
    private var passing = false
    private val appLock get() = (application as AhaarlyApp).container.appLock
    private val blank by lazy { com.piyushdoorwar.ahaarly.ui.lock.BlankWhileAway(this) }
    private var lockedBeforeStop: Boolean? = null

    /** The parts of start-up that read the data, once it is open (QR-03). */
    private fun start() {
        started = true
        // DH-28, DH-31: a newly saved drink (by hand, from chat or in View drinks) clears a posted
        // reminder, and the first one asks once for the notification permission.
        lifecycleScope.launch {
            val container = (application as AhaarlyApp).container
            var previous: Pair<Long, Long>? = null
            container.database.drinkDao().observeLoggedMarker().collect { marker ->
                val parts = marker.split(':')
                val current = (parts.getOrNull(0)?.toLongOrNull() ?: 0L) to (parts.getOrNull(1)?.toLongOrNull() ?: 0L)
                val before = previous
                previous = current
                if (before == null || (current.first <= before.first && current.second <= before.second)) return@collect
                com.piyushdoorwar.ahaarly.data.reminders.WaterReminders.clear(this@MainActivity)
                val preferences = container.settings.values.first()
                if (preferences.waterReminder.on && !preferences.waterReminderAsked &&
                    !com.piyushdoorwar.ahaarly.data.reminders.WaterReminders.permissionGranted(this@MainActivity))
                    askWaterPermission.value = true
            }
        }
        lifecycleScope.launch {
            (application as AhaarlyApp).container.settings.values
                .map { it.hideRecentsPreview || it.appLock }
                .distinctUntilChanged()
                .collect { hide -> setRecentsScreenshotEnabled(RecentsPreview.screenshotEnabled(hide)) }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                (application as AhaarlyApp).container.telemetry.runForegroundUploads()
            }
        }
        lifecycleScope.launch {
            // CG-09: today's automatic calorie goal is worked out the first time the app is in the foreground
            // in a food day (and checked each minute so midnight is noticed); Health Connect is read only here (HC-17).
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                backup.startup.first { it == BackupStartup.READY }
                val goals = (application as AhaarlyApp).container.calorieGoal
                while (true) {
                    try { goals.ensureToday() } catch (error: kotlinx.coroutines.CancellationException) { throw error }
                    catch (_: Exception) { /* Tried again on the next pass. */ }
                    nextMinuteOrClockChange()
                }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                backup.startup.first { it == BackupStartup.READY }
                while (true) {
                    day.refreshDate(active = true)
                    nextMinuteOrClockChange()
                }
            }
        }
        lifecycleScope.launch {
            // QR-01: one word per app start when the phone's clock can't be right; logging still works.
            backup.startup.first { it == BackupStartup.READY }
            (application as AhaarlyApp).container.checkClock()
        }
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) driveForeground(true)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) resumed()
    }

    @Composable
    private fun AppContent() {
                val backupStartup by backup.startup.collectAsStateWithLifecycle()
                val recoveredRestore by backup.recoveredRestore.collectAsStateWithLifecycle()
                LaunchedEffect(backupStartup, recoveredRestore) {
                    if (backupStartup == BackupStartup.READY && recoveredRestore) {
                        day.resetAfterRestore()
                        foods.end()
                        auth.syncLocalProfile()
                        backup.acknowledgeRecoveredRestore()
                    }
                }
                if (backupStartup != BackupStartup.READY) {
                    BackupRecoveryScreen(backupStartup == BackupStartup.FAILED, backup::recover)
                    return
                }
                // UP-14: a newer version from Google Play is installed before the app is used.
                if (RequiredUpdateGate(updates)) return
                val authState by auth.state.collectAsStateWithLifecycle()
                val updateRequired by updates.required.collectAsStateWithLifecycle()
                when (val gate = authState) {
                    AuthGateState.Loading -> {
                        Box(Modifier.fillMaxSize().background(LocalAhaarlyColors.current.background))
                        return
                    }
                    is AuthGateState.SignedOut -> {
                        val termsGate = gate.terms
                        if (termsGate != null) {
                            // ON-04: step 1 runs before any account exists; nothing is sent until the user agrees.
                            OnboardingTermsStep(
                                gate = termsGate, onRead = auth::termsRead, onChecked = auth::termsChecked,
                                onAgree = auth::agreeTerms, onDecline = auth::declineTerms,
                                onOpenPrivacy = { safeStartActivity(Intent(this@MainActivity, PrivacyActivity::class.java)) },
                            )
                            return
                        }
                        ForgetShortcut() // NV-18: forgotten when not signed in
                        LaunchedEffect(gate.waitlist?.accountId) { checkWaitlistWithActivity() }
                        SignInScreen(
                            busy = gate.busy,
                            error = gate.error,
                            waitlist = gate.waitlist,
                            onLeaveWaitlist = auth::leaveWaitlist,
                            onContinueWithGoogle = { runGoogleSignIn() },
                            deletion = gate.deletion, rebind = gate.rebind, recoveryOperation = gate.recoveryOperation,
                            onDeletionAction = { if (gate.rebind) auth.confirmRebind() else runGoogleSignIn(gate.deletion) },
                            onDismissGate = auth::dismissDeletionGate,
                            onOpenPrivacy = { safeStartActivity(Intent(this@MainActivity, PrivacyActivity::class.java)) },
                            onOpenTerms = { safeOpenUrl("https://ahaarly.com/terms/") },
                            updateRequired = updateRequired?.let { requirement ->
                                { UpdateRequiredNotice(updates, requirement, "Install a newer version to sign in to Ahaarly.") }
                            },
                        )
                        return
                    }
                    is AuthGateState.SignedIn -> Unit
                }
                val signedIn = authState as AuthGateState.SignedIn
                LaunchedEffect(signedIn.account.id) { settings.refreshCredits() }
                val nav = rememberNavController()
                var showInsufficientCredits by rememberSaveable(signedIn.account.id) { mutableStateOf(false) }
                LaunchedEffect(signedIn.account.id) {
                    (application as AhaarlyApp).container.insufficientCreditsRequests.collect {
                        showInsufficientCredits = true
                    }
                }
                val sheetCredits by settings.credits.collectAsStateWithLifecycle()
                // BL-11, HA-71: Buy credits beside Redeem voucher, Play build only, while packs are offered.
                val sheetOffersPacks = settings.billingSupported &&
                    com.piyushdoorwar.ahaarly.core.billing.PlayBillingConfig.fromPlayBilling(sheetCredits.summary?.playBilling) is
                        com.piyushdoorwar.ahaarly.core.billing.PlayBillingConfig.Available
                if (showInsufficientCredits) AskDialog(
                    onDismissRequest = { showInsufficientCredits = false },
                    title = { Text("Not enough credits") },
                    text = {
                        Text(if (sheetOffersPacks) "Your message and photos are saved. Buy credits or redeem a voucher, then retry the message."
                            else "Your message and photos are saved. Redeem a voucher in Credits, then retry the message.")
                    },
                    confirmButton = {
                        Row {
                            if (sheetOffersPacks) TextButton(onClick = {
                                showInsufficientCredits = false
                                nav.navigate("buy_credits")
                            }) { Text("Buy credits") }
                            TextButton(onClick = {
                                showInsufficientCredits = false
                                nav.navigate("credits")
                            }) { Text("Redeem voucher") }
                        }
                    },
                    dismissButton = { TextButton(onClick = { showInsufficientCredits = false }) { Text("Later") } },
                )
                val pendingFood by foods.pending.collectAsStateWithLifecycle()
                var resumeFoodDraft by rememberSaveable { mutableStateOf(false) }
                val openEntryFood: (String, String?) -> Unit = { entryId, actionId ->
                    day.saveToMyFoods(entryId, actionId) {
                        if (pendingFood != null || foods.session.value.turns.isNotEmpty()) resumeFoodDraft = true
                        else foods.startFromEntry(entryId, actionId, { nav.navigate("food_editor_chat") },
                            { day.showError("Couldn't open this food in My Foods. Try again.") })
                    }
                }
                val captureSave by day.captureSave.collectAsStateWithLifecycle()
                captureSave?.let { open ->
                    // MF-12/MF-18: the PK-10 gap editor, or PK-09's comparison with the saved food.
                    key(open.entryId, open.existing?.id) {
                        com.piyushdoorwar.ahaarly.ui.foods.MyFoodEditor(open.food,
                            title = if (open.existing == null) "Save to My Foods" else "Update saved food",
                            saved = open.existing?.food, captureDetails = open.existing == null,
                            busy = open.busy, saveError = open.error, showSaveErrorOnOpen = true,
                            onDismiss = day::closeCaptureSave, onSave = day::saveCapture)
                    }
                }
                if (resumeFoodDraft) AskDialog(
                    onDismissRequest = { resumeFoodDraft = false }, title = { Text("You have an unfinished food draft") },
                    text = { Text("Resume it to save or discard it before starting another food.") },
                    confirmButton = { TextButton({
                        resumeFoodDraft = false
                        foods.resume()
                        nav.navigate("food_editor_chat")
                    }) { Text("Resume draft") } },
                    dismissButton = { TextButton({ resumeFoodDraft = false }) { Text("Cancel") } },
                )
                val preferences by settings.settings.collectAsStateWithLifecycle()
                val creditState by settings.credits.collectAsStateWithLifecycle()
                val credits = creditState.forScope(preferences?.creditsScope, preferences?.cachedCredits, preferences?.cachedCreditsAt)
                if (preferences?.account?.id != signedIn.account.id || preferences == null) {
                    Box(Modifier.fillMaxSize().background(LocalAhaarlyColors.current.background))
                    return
                }
                // Spec 39: one guided setup (Terms, Welcome, Permissions, Backup, Credits, Done) before Chat. The
                // progress is local only (ON-01); an install with none starts after Terms (ON-13).
                val onboardingProgress = preferences?.onboarding
                LaunchedEffect(signedIn.account.id, onboardingProgress == null) {
                    if (onboardingProgress == null) onboarding.ensureStarted(signedIn.account.id)
                }
                if (onboardingProgress == null) {
                    Box(Modifier.fillMaxSize().background(LocalAhaarlyColors.current.background))
                    return
                }
                if (!onboardingProgress.finished) {
                    ForgetShortcut() // NV-18
                    OnboardingScreen(
                        progress = onboardingProgress, account = signedIn.account, vm = onboarding,
                        settings = settings, backup = backup, buyCredits = buyCredits,
                        onSignOut = auth::signOut, onFinished = { auth.syncLocalProfile() },
                        onRestored = {
                            day.resetAfterRestore()
                            auth.syncLocalProfile()
                            foods.end()
                        },
                        onOpenTerms = { safeOpenUrl("https://ahaarly.com/terms/") },
                        onOpenUrl = { safeOpenUrl(it) },
                    )
                    return
                }
                val healthAvailable = settings.gateway.availability() == HealthConnectGateway.Availability.AVAILABLE
                var askForNutrition by rememberSaveable { mutableStateOf(false) }
                val permissionLauncher = rememberLauncherForActivityResult(settings.gateway.permissionContract()) {
                    settings.refreshPermissions()
                }
                val closeNutritionPrompt = {
                    askForNutrition = false
                    settings.markNutritionPromptSeen(auth::syncLocalProfile)
                }
                if (askForNutrition && healthAvailable) {
                    AskDialog(onDismissRequest = closeNutritionPrompt, title = { Text("Connect nutrition") },
                        text = { Text("Ahaarly uses Health Connect to save the food entries you approve and verify that they synced.") },
                        confirmButton = { TextButton(onClick = {
                            closeNutritionPrompt()
                            permissionLauncher.launch(settings.gateway.permissions)
                        }) { Text("Continue") } },
                        dismissButton = { TextButton(onClick = closeNutritionPrompt) { Text("Not now") } })
                }
                // NV-01/NV-02: the five tabs. A tab replaces the screen above Chat; Back returns to the
                // tab I was on before (NV-14) and, from Chat with nothing before it, leaves the app.
                val currentEntry by nav.currentBackStackEntryAsState()
                val currentRoute = currentEntry?.destination?.route
                val profileOnStack = remember(currentEntry) { runCatching { nav.getBackStackEntry("profile") }.isSuccess }
                val activeTab = visibleTabFor(currentRoute, profileOnStack)
                var profileLeave by remember { mutableStateOf<(() -> Unit)?>(null) }
                // NV-14: the tabs visited, so Back returns to where I was; UC-14: each tab keeps its place.
                val tabTrail = remember { TabTrail() }
                LaunchedEffect(currentRoute) {
                    // Only a tab's own page counts, not Settings, My Foods or a chat opened from Food log.
                    val route = currentRoute
                    if (NavMotion.isTabRoot(route)) activeTab?.let(tabTrail::visit)
                }
                fun pruneTabChildren() {
                    // NV-15: pop child pages without saving them. Navigation Compose saves
                    // the entire popped stack, so saving Settings with Profile would restore Settings.
                    while (nav.currentDestination?.route != null && !isRememberedTabRoute(nav.currentDestination?.route)) {
                        if (nav.currentDestination?.route == "day_from_log") {
                            nav.currentBackStackEntry?.savedStateHandle?.get<String>("return_to_log_chat")?.let { day.openChat(it) }
                        }
                        if (!nav.popBackStack()) break
                    }
                }
                val goToTab: (AppTab) -> Unit = { tab ->
                    pruneTabChildren()
                    val route = tabRoute(tab)
                    when {
                        route == null -> nav.popBackStack("day", inclusive = false, saveState = true)
                        route == nav.currentDestination?.route -> Unit
                        else -> nav.navigate(route) {
                            popUpTo("day") { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                    // A saved stack created by a previous app version may still contain child pages.
                    pruneTabChildren()
                }

                val selectTab: (AppTab) -> Unit = { tab ->
                    // NV-06: leaving Profile by a tab asks first when it has unsaved edits.
                    if ((currentRoute == "profile" && tab != AppTab.PROFILE) || currentRoute == "dashboard_targets" ||
                        currentRoute == "profile_targets") profileLeave = { goToTab(tab) }
                    else goToTab(tab)
                }
                // DH-31, DH-45: a reminder tap opens today's chat with Add drink over it, Water preselected.
                val addDrinkRequested by openAddDrink.collectAsStateWithLifecycle()
                val dayAction by day.action.collectAsStateWithLifecycle()
                LaunchedEffect(addDrinkRequested, dayAction.busy) {
                    // The chat cannot be switched while an action runs; wait for it to finish.
                    if (addDrinkRequested && !dayAction.busy) {
                        openAddDrink.value = false
                        day.openToday()
                        day.requestAddWater()
                        goToTab(AppTab.CHAT)
                    }
                }
                // NV-18, DC-19: today's chat opens with the shortcut's screen, or with what was shared in its draft.
                val shortcutWaiting by shortcut.collectAsStateWithLifecycle()
                val shareWaiting by day.shareWaiting.collectAsStateWithLifecycle()
                LaunchedEffect(shortcutWaiting, shareWaiting, dayAction.busy) {
                    if (dayAction.busy || shortcutWaiting == null && !shareWaiting) return@LaunchedEffect
                    val way = shortcutWaiting
                    shortcut.value = null
                    day.openToday()
                    if (shareWaiting) day.takeShare()
                    way?.let(day::requestWayIn)
                    goToTab(AppTab.CHAT)
                }
                // DH-28: asked once, in context, after a saved drink; never at onboarding.
                val askWater by askWaterPermission.collectAsStateWithLifecycle()
                val notificationPermission = rememberLauncherForActivityResult(
                    androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }
                if (askWater) AskDialog(
                    onDismissRequest = { askWaterPermission.value = false; settings.markWaterReminderAsked() },
                    title = { Text("Get water reminders?") },
                    text = { Text("Ahaarly can remind you to drink water during the day. Android asks before the app can show them.") },
                    confirmButton = {
                        TextButton(onClick = {
                            askWaterPermission.value = false
                            settings.markWaterReminderAsked()
                            notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        }) { Text("Continue") }
                    },
                    dismissButton = { TextButton(onClick = { askWaterPermission.value = false; settings.markWaterReminderAsked() }) { Text("Not now") } },
                )
                androidx.compose.runtime.CompositionLocalProvider(
                    com.piyushdoorwar.ahaarly.ui.components.LocalShowLabelInsights provides (BuildConfig.LABEL_INSIGHTS_AVAILABLE && preferences?.showLabelInsights == true),
                    // AW-18: every allergen line follows the saved preferences at once.
                    com.piyushdoorwar.ahaarly.ui.components.LocalFoodPreferences provides
                        (preferences?.aboutMe?.foodPreferences ?: com.piyushdoorwar.ahaarly.core.model.FoodPreferences()),
                ) {
                // NV-17: from 600dp wide the tabs stand at the start edge; in a short window the bar gives
                // its place to the keyboard. The pages keep their place in the layout, so nothing is lost.
                val windowShape = com.piyushdoorwar.ahaarly.ui.components.LocalWindowShape.current
                val rail = activeTab != null && windowShape.rail
                val bar = activeTab != null && !windowShape.rail &&
                    !com.piyushdoorwar.ahaarly.ui.components.typingInShortWindow()
                Row(Modifier.fillMaxSize().background(LocalAhaarlyColors.current.background)) {
                if (rail) activeTab?.let { com.piyushdoorwar.ahaarly.ui.components.AppNavigationRail(it, selectTab) }
                Column(Modifier.weight(1f).fillMaxHeight()
                    .then(if (rail) Modifier.consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Start))
                        else Modifier)) {
                // The bar pads itself for the navigation bar and keyboard, so the screens above it do not.
                MessageHost((application as AhaarlyApp).container.messages, onView = {
                    // LK-73: the message bar offers View, which opens My Foods.
                    nav.navigate("my_foods") { popUpTo("day"); launchSingleTop = true }
                }.takeIf { currentRoute != "my_foods" }, modifier = Modifier.weight(1f).fillMaxWidth()
                    .then(if (bar) Modifier.consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                        else Modifier)) {
                val motion = com.piyushdoorwar.ahaarly.ui.components.appMotionEnabled()
                NavHost(
                    nav,
                    startDestination = "day",
                    // NB-01 / LK-74..76: one fade through for every route, the shared X axis between Profile,
                    // Settings and their pages; never the library's scale-down default.
                    enterTransition = { NavMotion.enter(motion, initialState.destination.route, targetState.destination.route) },
                    exitTransition = { NavMotion.exit(motion, initialState.destination.route, targetState.destination.route) },
                    popEnterTransition = { NavMotion.enter(motion, initialState.destination.route, targetState.destination.route) },
                    popExitTransition = { NavMotion.exit(motion, initialState.destination.route, targetState.destination.route) },
                    predictivePopEnterTransition = { _ -> NavMotion.enter(motion, initialState.destination.route, targetState.destination.route) },
                    predictivePopExitTransition = { _ -> NavMotion.exit(motion, initialState.destination.route, targetState.destination.route) },
                ) {
                    val chatDestination: @Composable (NavBackStackEntry) -> Unit = { entry ->
                        LaunchedEffect(Unit) {
                            (application as AhaarlyApp).container.telemetry.setActiveScreen("day_chat")
                        }
                        val offerDriveRestore by backup.offerDriveRestore.collectAsStateWithLifecycle()
                        val returnChat by entry.savedStateHandle.getStateFlow<String?>("return_to_log_chat", null)
                            .collectAsStateWithLifecycle()
                        val backToLog: (() -> Unit)? = returnChat?.let { original ->
                            {
                                if (day.action.value.busy) (application as AhaarlyApp).container.messages.show(com.piyushdoorwar.ahaarly.ui.components.WAIT_FOR_REPLY)
                                else {
                                    day.openChat(original)
                                    nav.popFrom(entry)
                                }
                            }
                        }
                        com.piyushdoorwar.ahaarly.ui.components.PageBackHandler(enabled = backToLog != null) { backToLog?.invoke() }
                        DayScreen(
                            day, updates,
                            drinkSheet = { chatId, daily, close ->
                                val today by day.today.collectAsStateWithLifecycle()
                                val chatDay by day.chatDay.collectAsStateWithLifecycle()
                                com.piyushdoorwar.ahaarly.ui.dashboard.ChatDrinkSheet(dashboard, chatId, daily, chatDay, today,
                                    java.time.ZoneId.systemDefault(), preferences, close)
                            },
                            drinkEditSheet = { drink, change, saved, close ->
                                val today by day.today.collectAsStateWithLifecycle()
                                com.piyushdoorwar.ahaarly.ui.dashboard.ChatDrinkEditSheet(dashboard, drink, change, today,
                                    java.time.ZoneId.systemDefault(), preferences, saved, close)
                            },
                            openSettings = {
                                // NV-06: Settings opened from chat sits inside the Profile tab.
                                goToTab(AppTab.PROFILE)
                                nav.navigate("settings")
                            },
                            openProfile = { goToTab(AppTab.PROFILE) },
                            requestNutritionPermission = { askForNutrition = true },
                            openAiSetup = { nav.navigate("credits") },
                            openFoods = {
                                nav.navigate("my_foods") {
                                    popUpTo("day")
                                    launchSingleTop = true
                                }
                            },
                            openDashboard = { goToTab(AppTab.DASHBOARD) },
                            openFoodLogFor = { date -> nav.navigate("food_log/$date") },
                            openIntent = ::startActivity,
                            retentionDays = preferences?.photoDays ?: PhotoPolicy.DEFAULT_RETENTION_DAYS,
                            creditBalance = credits.summary?.balanceCredits,
                            creditsRing = creditsRing(credits.summary),
                            glassMl = preferences?.dashboard?.quickGlassMl ?: 250.0,
                            bottleMl = preferences?.dashboard?.bottleMl,
                            showQuickNotice = preferences?.quickNoticeSeen == false,
                            onQuickNoticeSeen = { settings.markQuickNoticeSeen(auth::syncLocalProfile) },
                            healthAvailable = healthAvailable,
                            hydrationSync = preferences?.hydrationSync == true,
                            onUnauthorized = auth::rejectSession,
                            showDriveRestore = offerDriveRestore,
                            onDriveRestore = {
                                backup.dismissDriveRestoreOffer()
                                nav.navigate("backup")
                            },
                            onDismissDriveRestore = backup::dismissDriveRestoreOffer,
                            onBackToFoodLog = backToLog,
                            openBarcodeFoodFromEntry = { row, code ->
                                if (pendingFood != null || foods.session.value.turns.isNotEmpty() || foods.session.value.hasProposal)
                                    resumeFoodDraft = true
                                else foods.startBarcodeFromEntry(row, code, { nav.navigate("food_editor_chat") },
                                    { day.showError("Couldn't attach this barcode. The product may already be saved, or the entry changed.") })
                            },
                            openFoodFromEntry = openEntryFood,
                        )
                    }
                    composable("day") { entry -> chatDestination(entry) }
                    // A chat opened from the Food log for another day; Back returns to the log.
                    composable("day_from_log") { entry -> chatDestination(entry) }
                    composable("food_log/{date}") { entry ->
                        val date = LocalDate.parse(requireNotNull(entry.arguments?.getString("date")))
                        FoodLogScreen(day, requestNutritionPermission = { askForNutrition = true },
                            day = date, hydrationSync = preferences?.hydrationSync == true,
                            onSaveEntry = { openEntryFood(it, null) },
                            onOpenAffectedDay = { affected ->
                                val original = day.selected.value.id
                                day.openDay(affected)
                                nav.navigate("day_from_log")
                                nav.currentBackStackEntry?.savedStateHandle?.set("return_to_log_chat", original)
                            },
                            onOpenChat = { origin ->
                                day.openChat(origin.chat_id, origin.id)
                                nav.popBackStack("day", inclusive = false)
                            },
                            onLoggedAgain = { goToTab(AppTab.CHAT) },
                            onBack = { nav.popFrom(entry) },
                            onMyFoods = { nav.navigate("my_foods") { popUpTo("day"); launchSingleTop = true } })
                    }
                    // NV-05: the Food log tab opens today's log, with no Back arrow.
                    composable("food_log") {
                        val today by day.today.collectAsStateWithLifecycle()
                        FoodLogScreen(day, requestNutritionPermission = { askForNutrition = true },
                            day = today, hydrationSync = preferences?.hydrationSync == true,
                            onSaveEntry = { openEntryFood(it, null) },
                            onOpenAffectedDay = { affected ->
                                val original = day.selected.value.id
                                day.openDay(affected)
                                nav.navigate("day_from_log")
                                nav.currentBackStackEntry?.savedStateHandle?.set("return_to_log_chat", original)
                            },
                            onOpenChat = { origin ->
                                day.openChat(origin.chat_id, origin.id)
                                nav.popBackStack("day", inclusive = false)
                            },
                            onLoggedAgain = { goToTab(AppTab.CHAT) },
                            onBack = null,
                            onMyFoods = { nav.navigate("my_foods") { popUpTo("day"); launchSingleTop = true } })
                    }
                    composable("dashboard") {
                        LaunchedEffect(Unit) {
                            val telemetry = (application as AhaarlyApp).container.telemetry
                            telemetry.setActiveScreen("dashboard")
                            telemetry.recordFeature("dashboard_opened", "dashboard")
                        }
                        // PR-19: Daily targets opens on the Dashboard tab, so Profile keeps its own place.
                        DashboardScreen(dashboard, { nav.navigate("dashboard_targets") { launchSingleTop = true } }) { date ->
                            nav.navigate("food_log/$date")
                        }
                    }
                    composable("my_foods") {
                        LaunchedEffect(Unit) {
                            (application as AhaarlyApp).container.telemetry.setActiveScreen("my_foods")
                        }
                        MyFoodsScreen(foods, updates, onBack = null, onFoodLog = { goToTab(AppTab.FOOD_LOG) },
                            onUnauthorized = auth::rejectSession,
                            creditBalance = credits.summary?.balanceCredits,
                            onViewCredits = { nav.navigate("credits") },
                            openChat = { ref, seed, labelPhoto, confirmedMiss ->
                                foods.start(ref, seed, labelPhoto, catalogMiss = confirmedMiss)
                                nav.navigate("food_editor_chat")
                            },
                            resumeChat = { nav.navigate("food_editor_chat") },
                            openSeeding = { nav.navigate("catalog_seed") },
                            )
                    }
                    composable("catalog_seed") { entry ->
                        CatalogSeedScreen(updates, auth::rejectSession, onDone = { nav.popFrom(entry) }, onLabel = { code ->
                            foods.start(seed = MyFood(barcode = code), labelPhoto = true, seeding = true, catalogMiss = true)
                            nav.navigate("food_editor_chat")
                        })
                    }
                    composable("food_editor_chat") { entry ->
                        FoodEditorChatScreen(foods, { nav.popFrom(entry) }, { nav.navigate("credits") },
                            creditBalance = credits.summary?.balanceCredits,
                            onViewCredits = { nav.navigate("credits") },
                            onSeedSubmitted = { alreadyListed ->
                                val message = if (alreadyListed) "Already in the catalog" else "Draft submitted for review"
                                (application as AhaarlyApp).container.messages.show(message)
                                if (nav.previousBackStackEntry?.destination?.route == "catalog_seed") nav.popFrom(entry)
                                else nav.navigate("catalog_seed") {
                                    popUpTo("food_editor_chat") { inclusive = true }
                                }
                            })
                    }
                    composable("settings") { entry ->
                        // Collect inside the destination so request progress is not a captured navigation snapshot.
                        val currentAuth by auth.state.collectAsStateWithLifecycle()
                        val currentAccount = currentAuth as? AuthGateState.SignedIn
                        if (currentAccount != null) SettingsScreen(
                            settings, updates,
                            signingOut = currentAccount.signingOut,
                            deletionRequest = currentAccount.deletionRequest,
                            onOpenDeletion = auth::openDeletionConfirmation,
                            onRequestDeletion = auth::requestDeletion,
                            onDismissDeletion = auth::dismissDeletionConfirmation,
                            email = currentAccount.account.email,
                            everywhere = currentAccount.everywhere,
                            onOpenEverywhere = auth::openSignOutEverywhere,
                            onSignOutEverywhere = auth::signOutEverywhere,
                            onDismissEverywhere = auth::dismissSignOutEverywhere,
                            onErase = { nav.navigate("erase_data") },
                            onBack = { nav.popFrom(entry) },
                            onCredits = { nav.navigate("credits") },
                            onHealthConnect = { nav.navigate("health_connect") },
                            onPermissions = { nav.navigate("permissions") },
                            onBackup = { nav.navigate("backup") },
                            onPrivacy = { safeStartActivity(Intent(this@MainActivity, PrivacyActivity::class.java)) },
                            onTerms = { safeOpenUrl("https://ahaarly.com/terms/") },
                            onUsage = { nav.navigate("usage") },
                            openIntent = { safeStartActivity(it) },
                        )
                    }
                    composable("health_connect") { entry ->
                        HealthConnectScreen(settings, { nav.popFrom(entry) }, { safeStartActivity(it) },
                            openDailyTargets = { nav.navigate("profile_targets") { launchSingleTop = true } })
                    }
                    // ON-14: the three permission rows, the Drive row and Run setup again.
                    composable("permissions") { entry ->
                        com.piyushdoorwar.ahaarly.ui.settings.PermissionsScreen(onboarding, backup, signedIn.account.id,
                            onBack = { nav.popFrom(entry) },
                            onBackup = { nav.navigate("backup") },
                            onRunSetupAgain = {
                                // The setup ends in Chat (ON-01), so leave Settings before it starts.
                                goToTab(AppTab.CHAT)
                                backup.hideDriveBackups()
                                onboarding.runAgain(signedIn.account.id)
                            },
                        )
                    }
                    composable("credits") { entry ->
                        CreditsScreen(
                            settings,
                            { nav.popFrom(entry) },
                            { nav.navigate("usage") },
                            {
                                settings.clearVoucherRedemption()
                                nav.navigate("voucher_redemption")
                            },
                            { waiting ->
                                // HA-48: one tap on a waiting voucher opens its page, already redeeming.
                                settings.selectWaitingVoucher(waiting)
                                nav.navigate("voucher_redemption")
                            },
                            onBuyCredits = { nav.navigate("buy_credits") },
                        )
                    }
                    composable("buy_credits") { entry ->
                        com.piyushdoorwar.ahaarly.ui.settings.BuyCreditsScreen(
                            settings, buyCredits,
                            onBack = { nav.popFrom(entry) },
                            onOpenTerms = { safeOpenUrl(it) },
                            onRedeemVoucher = {
                                settings.openRedeemVoucher()
                                nav.navigate("voucher_redemption")
                            },
                        )
                    }
                    composable("voucher_redemption") { entry ->
                        VoucherRedemptionScreen(
                            settings,
                            onBack = { nav.popFrom(entry) },
                            onOpenTerms = {
                                safeOpenUrl("https://ahaarly.com/terms/")
                            },
                        )
                    }
                    composable("usage") { entry -> UsageScreen(settings) { nav.popFrom(entry) } }
                    // CG-17: Daily targets opened from Settings > Health Connect, inside the Profile tab.
                    composable("profile_targets") { entry ->
                        val currentAuth by auth.state.collectAsStateWithLifecycle()
                        val currentAccount = currentAuth as? AuthGateState.SignedIn
                        if (currentAccount != null) ProfileScreen(settings, currentAccount.account.email, onBack = { nav.popFrom(entry) },
                            openSettings = {}, fixedSection = "targets",
                            leaveRequest = profileLeave, onLeaveHandled = { profileLeave = null },
                            updateNotice = updateRequired?.let { requirement ->
                                { UpdateRequiredNotice(updates, requirement, "Profile changes stay on this phone until you update and sync resumes.") }
                            },
                            onSaved = { auth.syncLocalProfile() },
                        )
                    }
                    composable("dashboard_targets") { entry ->
                        val currentAuth by auth.state.collectAsStateWithLifecycle()
                        val currentAccount = currentAuth as? AuthGateState.SignedIn
                        if (currentAccount != null) ProfileScreen(settings, currentAccount.account.email, onBack = { nav.popFrom(entry) },
                            openSettings = {}, fixedSection = "targets",
                            leaveRequest = profileLeave, onLeaveHandled = { profileLeave = null },
                            updateNotice = updateRequired?.let { requirement ->
                                { UpdateRequiredNotice(updates, requirement, "Profile changes stay on this phone until you update and sync resumes.") }
                            },
                            onSaved = { auth.syncLocalProfile() },
                        )
                    }
                    composable("profile") { entry ->
                        val currentAuth by auth.state.collectAsStateWithLifecycle()
                        val currentAccount = currentAuth as? AuthGateState.SignedIn
                        if (currentAccount != null) ProfileScreen(settings, currentAccount.account.email, onBack = { nav.popFrom(entry) },
                            openSettings = { nav.navigate("settings") },
                            signingOut = currentAccount.signingOut,
                            accountActionBusy = currentAccount.deletionRequest.busy || currentAccount.deletionRequest.dialogOpen ||
                                currentAccount.everywhere.dialogOpen,
                            onSignOut = auth::signOut,
                            leaveRequest = profileLeave, onLeaveHandled = { profileLeave = null },
                            updateNotice = updateRequired?.let { requirement ->
                                { UpdateRequiredNotice(updates, requirement, "Profile changes stay on this phone until you update and sync resumes.") }
                            },
                            // NV-06: saving keeps me on Profile.
                            onSaved = { auth.syncLocalProfile() },
                        )
                    }
                    // NV-07 / MP-60: the Meal plan tab, one fixed plan with its own small chat.
                    composable("meal_plan") {
                        MealPlanScreen(mealPlan, openToday = { target ->
                            if (day.action.value.busy) false else {
                                if (target == null) day.openToday()
                                else day.openChat(target.chatId, jump = target.messageId, review = target.messageId)
                                goToTab(AppTab.CHAT)
                                true
                            }
                        })
                    }
                    composable("erase_data") { entry ->
                        val chatAction by day.action.collectAsStateWithLifecycle()
                        val foodSession by foods.session.collectAsStateWithLifecycle()
                        val profileAction by settings.profileAction.collectAsStateWithLifecycle()
                        val buying by buyCredits.state.collectAsStateWithLifecycle()
                        val erase: com.piyushdoorwar.ahaarly.ui.settings.EraseViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
                        com.piyushdoorwar.ahaarly.ui.settings.EraseDataScreen(erase, backup, signedIn.account,
                            replying = chatAction.busy || foodSession.action.busy, saving = profileAction.busy, buying = buying.locked,
                            exportContract = (application as AhaarlyApp).container.exportContract, onBack = { nav.popFrom(entry) })
                    }
                    composable("backup") { entry ->
                        val chatAction by day.action.collectAsStateWithLifecycle()
                        val foodSession by foods.session.collectAsStateWithLifecycle()
                        val profileAction by settings.profileAction.collectAsStateWithLifecycle()
                        BackupScreen(backup, signedIn.account, { nav.popFrom(entry) },
                            canRestore = !chatAction.busy && !foodSession.action.busy && !profileAction.busy,
                            exportContract = (application as AhaarlyApp).container.exportContract) {
                            day.resetAfterRestore()
                            auth.syncLocalProfile()
                            foods.end()
                            nav.popBackStack("day", inclusive = false)
                        }
                    }
                }
                }
                // NV-14: Back from a tab's own page returns to the previous tab. This is registered after
                // the NavHost so it outranks the NavHost's own pop to Chat; a page's own handler (Profile's
                // unsaved edits, a Dashboard detail, a sheet) is registered later still and wins over it.
                com.piyushdoorwar.ahaarly.ui.components.PageBackHandler(enabled = NavMotion.isTabRoot(currentRoute) && tabTrail.previous != null) {
                    tabTrail.back()?.let(goToTab)
                }
                if (bar) activeTab?.let { AppBottomBar(it, selectTab) }
                }
                }
                }
    }

    override fun onStart() {
        super.onStart()
        // SEC-13: newly locked, the windows stay blank until the lock screen has replaced the app.
        if (appLock.locked.value != true || lockedBeforeStop == true) blank.show()
        if (started) driveForeground(true)
    }

    override fun onStop() {
        lockedBeforeStop = appLock.locked.value
        if (appLock.on && !isChangingConfigurations) blank.hide()
        if (started) driveForeground(false)
        // FL-19: in the background nobody can tap Undo, so the removal goes on.
        if (!isChangingConfigurations) (application as AhaarlyApp).container.messages.endWait()
        super.onStop()
    }

    private fun driveForeground(on: Boolean) = (application as AhaarlyApp).container.driveScheduler.foreground(on)

    private fun checkWaitlistWithActivity() {
        if (auth.shouldCheckWaitlistOnOpen()) runGoogleSignIn(authorizedOnly = true)
    }

    private fun runGoogleSignIn(deletion: com.piyushdoorwar.ahaarly.core.auth.DeletionNotice? = null, authorizedOnly: Boolean = false) {
        if (!auth.beginGoogleSignIn(deletion)) return
        auth.launchGoogleSignIn(deletion) {
            val container = (application as AhaarlyApp).container
            val nonce = runCatching { container.authClient.fetchAuthNonce() }.getOrNull()
            if (nonce != null) com.piyushdoorwar.ahaarly.data.auth.GoogleCredentialHelper.requestIdToken(this@MainActivity, authorizedOnly, nonce)
            else container.requestGoogleIdToken(this@MainActivity, authorizedOnly)
        }
    }

    override fun onResume() {
        super.onResume()
        com.piyushdoorwar.ahaarly.ui.components.AppClock.is24Hour = android.text.format.DateFormat.is24HourFormat(this)
        if (started) resumed()
        if (!passing) appLock.offer(this)
    }

    private fun resumed() {
        lifecycleScope.launch { dashboard.checkConnection() }
        auth.onResume()
        checkWaitlistWithActivity()
        updates.onResume()
        settings.refreshPermissions()
    }

    override fun onPause() {
        if (started) day.refreshDate(active = false)
        super.onPause()
    }
}


/** NV-01: which tab a route belongs to; pages opened from a tab screen hide the bar. */
internal fun tabFor(route: String?): AppTab? = when (route) {
    "day", "day_from_log" -> AppTab.CHAT
    "dashboard", "dashboard_targets" -> AppTab.DASHBOARD
    "food_log", "food_log/{date}", "my_foods" -> AppTab.FOOD_LOG
    "meal_plan" -> AppTab.MEAL_PLAN
    "profile", "settings" -> AppTab.PROFILE
    else -> null
}

/** NV-15: Profile's nested connection pages expose the tab bar when reached from Profile. */
internal fun visibleTabFor(route: String?, profileOnStack: Boolean): AppTab? =
    tabFor(route) ?: if (profileOnStack && route in setOf("credits", "backup", "erase_data", "health_connect", "permissions", "usage", "profile_targets")) AppTab.PROFILE else null

/** Only a tab's canonical page is a saved navigation root, never a nested page. */
internal fun isRememberedTabRoute(route: String?): Boolean =
    route != null && AppTab.entries.any { (tabRoute(it) ?: "day") == route }

/** The root route of each tab; Chat is the start destination itself. */
internal fun tabRoute(tab: AppTab): String? = when (tab) {
    AppTab.CHAT -> null
    AppTab.DASHBOARD -> "dashboard"
    AppTab.FOOD_LOG -> "food_log"
    AppTab.MEAL_PLAN -> "meal_plan"
    AppTab.PROFILE -> "profile"
}

/** NB-07: pop only when the page asking is still the top of the back stack. A page that is
 *  already leaving stays drawn and takes taps during its exit transition; a second tap on its
 *  arrow must not pop the page underneath, and never the root chat (an empty NavHost). */
internal fun NavController.popFrom(entry: NavBackStackEntry): Boolean =
    currentBackStackEntry?.id == entry.id && popBackStack()

