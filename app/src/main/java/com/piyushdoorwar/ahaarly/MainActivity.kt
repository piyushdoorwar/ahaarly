package com.piyushdoorwar.ahaarly

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.piyushdoorwar.ahaarly.ui.components.SaveConfirmationRow
import androidx.compose.ui.Modifier
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.navigation.compose.DefaultNavTransitions
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.piyushdoorwar.ahaarly.core.chat.PhotoPolicy
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway
import com.piyushdoorwar.ahaarly.ui.foods.CatalogSeedScreen
import com.piyushdoorwar.ahaarly.ui.auth.AuthGateState
import com.piyushdoorwar.ahaarly.ui.auth.AuthViewModel
import com.piyushdoorwar.ahaarly.ui.auth.SignInScreen
import com.piyushdoorwar.ahaarly.ui.dashboard.DashboardScreen
import com.piyushdoorwar.ahaarly.ui.dashboard.DashboardViewModel
import com.piyushdoorwar.ahaarly.ui.day.DayScreen
import com.piyushdoorwar.ahaarly.ui.day.DayViewModel
import com.piyushdoorwar.ahaarly.ui.day.FoodLogScreen
import com.piyushdoorwar.ahaarly.ui.foods.FoodEditorChatScreen
import com.piyushdoorwar.ahaarly.ui.foods.MyFoodsScreen
import com.piyushdoorwar.ahaarly.ui.foods.MyFoodsViewModel
import com.piyushdoorwar.ahaarly.ui.privacy.PrivacyActivity
import com.piyushdoorwar.ahaarly.ui.settings.ProfileScreen
import com.piyushdoorwar.ahaarly.ui.settings.HostedAiIntroScreen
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    private val auth: AuthViewModel by viewModels()
    private val updates: UpdateViewModel by viewModels()
    private val day: DayViewModel by viewModels()
    private val settings: SettingsViewModel by viewModels()
    private val foods: MyFoodsViewModel by viewModels()
    private val dashboard: DashboardViewModel by viewModels()
    private val backup: BackupViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                (application as AhaarlyApp).container.telemetry.runForegroundUploads()
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                backup.startup.first { it == BackupStartup.READY }
                while (true) {
                    day.refreshDate(active = true)
                    delay(1000L * (60 - java.time.ZonedDateTime.now().second))
                }
            }
        }
        setContent {
            AhaarlyTheme {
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
                    return@AhaarlyTheme
                }
                val authState by auth.state.collectAsStateWithLifecycle()
                val updateRequired by updates.required.collectAsStateWithLifecycle()
                when (val gate = authState) {
                    AuthGateState.Loading -> {
                        Box(Modifier.fillMaxSize().background(LocalAhaarlyColors.current.background))
                        return@AhaarlyTheme
                    }
                    is AuthGateState.SignedOut -> {
                        LaunchedEffect(gate.waitlist?.accountId) { auth.checkWaitlistOnOpen(this@MainActivity) }
                        SignInScreen(
                            busy = gate.busy,
                            error = gate.error,
                            waitlist = gate.waitlist,
                            onLeaveWaitlist = auth::leaveWaitlist,
                            onContinueWithGoogle = { auth.signInWithGoogle(this@MainActivity) },
                            deletion = gate.deletion, rebind = gate.rebind, recoveryOperation = gate.recoveryOperation,
                            onDeletionAction = { if (gate.rebind) auth.confirmRebind() else auth.signInWithGoogle(this@MainActivity, gate.deletion) },
                            onDismissGate = auth::dismissDeletionGate,
                            onOpenPrivacy = { startActivity(Intent(this@MainActivity, PrivacyActivity::class.java)) },
                            onOpenTerms = { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://ahaarly.piyushdoorwar.com/terms/"))) },
                            updateRequired = updateRequired?.let { requirement ->
                                { UpdateRequiredNotice(updates, requirement, "Install a newer version to sign in to Ahaarly.") }
                            },
                        )
                        return@AhaarlyTheme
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
                if (showInsufficientCredits) AlertDialog(
                    onDismissRequest = { showInsufficientCredits = false },
                    title = { Text("Not enough credits") },
                    text = { Text("Your message and photos are saved. Redeem a voucher in Credits, then retry the message.") },
                    confirmButton = {
                        TextButton(onClick = {
                            showInsufficientCredits = false
                            nav.navigate("credits")
                        }) { Text("Redeem voucher") }
                    },
                    dismissButton = { TextButton(onClick = { showInsufficientCredits = false }) { Text("Later") } },
                )
                val pendingFood by foods.pending.collectAsStateWithLifecycle()
                var resumeFoodDraft by rememberSaveable { mutableStateOf(false) }
                val openEntryFood: (String, String?) -> Unit = { entryId, actionId ->
                    if (pendingFood != null || foods.session.value.turns.isNotEmpty()) resumeFoodDraft = true
                    else foods.startFromEntry(entryId, actionId, { nav.navigate("food_editor_chat") },
                        { day.showError("Couldn't open this food in My Foods. Try again.") })
                }
                if (resumeFoodDraft) AlertDialog(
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
                val credits by settings.credits.collectAsStateWithLifecycle()
                var onboardingError by rememberSaveable(signedIn.account.id) { mutableStateOf(false) }
                var openCreditsAfterIntro by rememberSaveable(signedIn.account.id) { mutableStateOf(false) }
                if (preferences?.account?.id != signedIn.account.id || preferences == null) {
                    Box(Modifier.fillMaxSize().background(LocalAhaarlyColors.current.background))
                    return@AhaarlyTheme
                }
                if (preferences?.hostedAiIntroSeen == false) {
                    val finish = { settings.markHostedAiIntroSeen(signedIn.account.id, auth::syncLocalProfile) { onboardingError = true } }
                    HostedAiIntroScreen(
                        onRedeemVoucher = {
                            settings.markHostedAiIntroSeen(signedIn.account.id, {
                                openCreditsAfterIntro = true
                                auth.syncLocalProfile()
                            }) { onboardingError = true }
                        },
                        onSkip = finish,
                    )
                    if (onboardingError) AlertDialog(onDismissRequest = { onboardingError = false },
                        title = { Text("Couldn't save your choice") }, text = { Text("Try again. Your account and food data are unchanged.") },
                        confirmButton = { TextButton(onClick = { onboardingError = false }) { Text("Close") } })
                    return@AhaarlyTheme
                }
                LaunchedEffect(openCreditsAfterIntro, preferences?.hostedAiIntroSeen) {
                    if (openCreditsAfterIntro && preferences?.hostedAiIntroSeen == true) {
                        nav.navigate("credits")
                        openCreditsAfterIntro = false
                    }
                }
                val healthAvailable = settings.gateway.availability() == HealthConnectGateway.Availability.AVAILABLE
                var askForNutrition by rememberSaveable { mutableStateOf(false) }
                val permissionLauncher = rememberLauncherForActivityResult(settings.gateway.permissionContract()) {
                    settings.refreshPermissions()
                }
                LaunchedEffect(preferences?.nutritionPromptSeen) {
                    if (preferences?.nutritionPromptSeen == false) {
                        if (settings.offerNutritionPermission()) askForNutrition = true
                        else if (healthAvailable) {
                            settings.markNutritionPromptSeen(auth::syncLocalProfile)
                        }
                    }
                }
                val closeNutritionPrompt = {
                    askForNutrition = false
                    settings.markNutritionPromptSeen(auth::syncLocalProfile)
                }
                if (askForNutrition && healthAvailable) {
                    AlertDialog(onDismissRequest = closeNutritionPrompt, title = { Text("Connect nutrition") },
                        text = { Text("Ahaarly uses Health Connect to save the food entries you approve and verify that they synced.") },
                        confirmButton = { TextButton(onClick = {
                            closeNutritionPrompt()
                            permissionLauncher.launch(settings.gateway.permissions)
                        }) { Text("Continue") } },
                        dismissButton = { TextButton(onClick = closeNutritionPrompt) { Text("Not now") } })
                }
                androidx.compose.runtime.CompositionLocalProvider(
                    com.piyushdoorwar.ahaarly.ui.components.LocalShowLabelInsights provides (BuildConfig.LABEL_INSIGHTS_AVAILABLE && preferences?.showLabelInsights == true),
                ) {
                Box(Modifier.fillMaxSize()) {
                NavHost(
                    nav,
                    startDestination = "day",
                    predictivePopEnterTransition = { edge ->
                        if (initialState.destination.route in settingsBackRoutes) EnterTransition.None
                        else DefaultNavTransitions.predictivePopEnterTransition(this, edge)
                    },
                    predictivePopExitTransition = { edge ->
                        if (initialState.destination.route in settingsBackRoutes) {
                            slideOutHorizontally(tween(200, easing = LinearEasing)) { -it }
                        } else DefaultNavTransitions.predictivePopExitTransition(this, edge)
                    },
                ) {
                    composable("day") { entry ->
                        LaunchedEffect(Unit) {
                            (application as AhaarlyApp).container.telemetry.setActiveScreen("day_chat")
                        }
                        val offerDriveRestore by backup.offerDriveRestore.collectAsStateWithLifecycle()
                        val returnChat by entry.savedStateHandle.getStateFlow<String?>("return_to_log_chat", null)
                            .collectAsStateWithLifecycle()
                        val backToLog: (() -> Unit)? = returnChat?.let { original ->
                            {
                                if (!day.action.value.busy) {
                                    day.openChat(original)
                                    nav.popFrom(entry)
                                }
                            }
                        }
                        BackHandler(enabled = backToLog != null) { backToLog?.invoke() }
                        DayScreen(
                            day, updates,
                            openSettings = { nav.navigate("settings") },
                            openProfile = { nav.navigate("profile") },
                            requestNutritionPermission = { askForNutrition = true },
                            openAiSetup = { nav.navigate("credits") },
                            openFoods = { nav.navigate("my_foods") },
                            openDashboard = { nav.navigate("dashboard") },
                            openFoodLogFor = { date -> nav.navigate("food_log/$date") },
                            openIntent = ::startActivity,
                            calorieTarget = { date -> preferences?.dashboard?.targetsOn(date)?.calories },
                            retentionDays = preferences?.photoDays ?: PhotoPolicy.DEFAULT_RETENTION_DAYS,
                            creditBalance = credits.summary?.balanceCredits,
                            glassMl = preferences?.dashboard?.quickGlassMl ?: 250.0,
                            bottleMl = preferences?.dashboard?.bottleMl,
                            showQuickNotice = preferences?.quickNoticeSeen == false,
                            onQuickNoticeSeen = { settings.markQuickNoticeSeen(auth::syncLocalProfile) },
                            profileName = preferences?.profileName.orEmpty(),
                            profilePhoto = preferences?.profilePhoto?.let(settings::profilePhoto),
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
                    composable("food_log/{date}") { entry ->
                        val date = LocalDate.parse(requireNotNull(entry.arguments?.getString("date")))
                        FoodLogScreen(day, requestNutritionPermission = { askForNutrition = true },
                            day = date, hydrationSync = preferences?.hydrationSync == true,
                            onSaveEntry = { openEntryFood(it, null) },
                            onOpenAffectedDay = { affected ->
                                val original = day.selected.value.id
                                day.openChat("day:$affected")
                                nav.navigate("day")
                                nav.currentBackStackEntry?.savedStateHandle?.set("return_to_log_chat", original)
                            },
                            onOpenChat = { origin ->
                                day.openChat(origin.chat_id, origin.id)
                                nav.popBackStack("day", inclusive = false)
                            }) { nav.popFrom(entry) }
                    }
                    composable("dashboard") { entry ->
                        LaunchedEffect(Unit) {
                            val telemetry = (application as AhaarlyApp).container.telemetry
                            telemetry.setActiveScreen("dashboard")
                            telemetry.recordFeature("dashboard_opened", "dashboard")
                        }
                        DashboardScreen(dashboard, { nav.popFrom(entry) }, { nav.navigate("profile") },
                            openPlan = { chatId, messageId ->
                                if (!day.action.value.busy) {
                                    day.openChat(chatId, messageId)
                                    nav.popBackStack("day", inclusive = false)
                                }
                            }) { date ->
                            nav.navigate("food_log/$date")
                        }
                    }
                    composable("my_foods") { entry ->
                        LaunchedEffect(Unit) {
                            (application as AhaarlyApp).container.telemetry.setActiveScreen("my_foods")
                        }
                        MyFoodsScreen(foods, updates, { nav.popFrom(entry) }, auth::rejectSession,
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
                                android.widget.Toast.makeText(this@MainActivity, message, android.widget.Toast.LENGTH_SHORT).show()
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
                            account = currentAccount.account,
                            signingOut = currentAccount.signingOut,
                            onSignOut = auth::signOut,
                            deletionRequest = currentAccount.deletionRequest,
                            onOpenDeletion = auth::openDeletionConfirmation,
                            onRequestDeletion = auth::requestDeletion,
                            onDismissDeletion = auth::dismissDeletionConfirmation,
                            onBack = { nav.popFrom(entry) },
                            onCredits = { nav.navigate("credits") },
                            onHealthConnect = { nav.navigate("health_connect") },
                            onBackup = { nav.navigate("backup") },
                            onPrivacy = { startActivity(Intent(this@MainActivity, PrivacyActivity::class.java)) },
                            onTerms = { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://ahaarly.piyushdoorwar.com/terms/"))) },
                            onUsage = { nav.navigate("usage") },
                            openIntent = ::startActivity,
                        )
                    }
                    composable("health_connect") { entry ->
                        HealthConnectScreen(settings, { nav.popFrom(entry) }, ::startActivity)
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
                        )
                    }
                    composable("voucher_redemption") { entry ->
                        VoucherRedemptionScreen(
                            settings,
                            onBack = { nav.popFrom(entry) },
                            onOpenTerms = {
                                startActivity(Intent(
                                    Intent.ACTION_VIEW,
                                    android.net.Uri.parse("https://ahaarly.piyushdoorwar.com/terms/"),
                                ))
                            },
                        )
                    }
                    composable("usage") { entry -> UsageScreen(settings) { nav.popFrom(entry) } }
                    composable("profile") { entry ->
                        ProfileScreen(settings, signedIn.account.email, onBack = { nav.popFrom(entry) },
                            updateNotice = updateRequired?.let { requirement ->
                                { UpdateRequiredNotice(updates, requirement, "Profile changes stay on this phone until you update and sync resumes.") }
                            },
                            onSaved = {
                                auth.syncLocalProfile()
                                nav.popFrom(entry)
                            },
                        )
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
                val saveFeedback by foods.saveFeedback.collectAsStateWithLifecycle()
                saveFeedback?.let { event ->
                    val fresh = event.isFresh(android.os.SystemClock.elapsedRealtime())
                    LaunchedEffect(event) {
                        if (fresh) delay(2_000)
                        foods.dismissSaveFeedback(event)
                    }
                    if (fresh) Surface(
                        modifier = Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(16.dp),
                        shape = MaterialTheme.shapes.large,
                        color = LocalAhaarlyColors.current.surface,
                        border = androidx.compose.foundation.BorderStroke(1.dp, LocalAhaarlyColors.current.border),
                    ) {
                        SaveConfirmationRow(event.text, event, Modifier.padding(16.dp))
                    }
                }
                }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        (application as AhaarlyApp).container.driveScheduler.foreground(true)
    }

    override fun onStop() {
        (application as AhaarlyApp).container.driveScheduler.foreground(false)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch { dashboard.checkConnection() }
        auth.onResume()
        auth.checkWaitlistOnOpen(this)
        updates.onResume()
        settings.refreshPermissions()
    }

    override fun onPause() {
        day.refreshDate(active = false)
        super.onPause()
    }
}

private val settingsBackRoutes = setOf("settings", "credits", "voucher_redemption", "health_connect")

/** NB-07: pop only when the page asking is still the top of the back stack. A page that is
 *  already leaving stays drawn and takes taps during its exit transition; a second tap on its
 *  arrow must not pop the page underneath, and never the root chat (an empty NavHost). */
internal fun NavController.popFrom(entry: NavBackStackEntry): Boolean =
    currentBackStackEntry?.id == entry.id && popBackStack()

