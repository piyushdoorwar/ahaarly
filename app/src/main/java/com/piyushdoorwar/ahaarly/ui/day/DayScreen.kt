package com.piyushdoorwar.ahaarly.ui.day

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import com.piyushdoorwar.ahaarly.ui.components.InteractiveCard
import com.piyushdoorwar.ahaarly.data.db.TURN_STEPS
import com.piyushdoorwar.ahaarly.data.db.MEAL_PLAN
import com.piyushdoorwar.ahaarly.data.db.PLAN_MEAL_REQUEST
import com.piyushdoorwar.ahaarly.data.db.PLAN_MEAL_RESPONSE
import com.piyushdoorwar.ahaarly.data.db.PLAN_NUDGE
import com.piyushdoorwar.ahaarly.data.db.MealPlanProjection
import com.piyushdoorwar.ahaarly.data.db.storedMealPlan
import com.piyushdoorwar.ahaarly.data.db.PACKAGED_SAVE
import com.piyushdoorwar.ahaarly.data.db.PACKAGED_SHARE
import com.piyushdoorwar.ahaarly.data.db.packagedSave
import com.piyushdoorwar.ahaarly.data.db.packagedSaveId
import com.piyushdoorwar.ahaarly.core.barcode.match
import com.piyushdoorwar.ahaarly.core.barcode.PackagedMatchKind
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.focus.focusRequester
import com.piyushdoorwar.ahaarly.ui.components.rememberModalEntryFocus
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.AlertDialog
import com.piyushdoorwar.ahaarly.core.chat.QuickEntry
import com.piyushdoorwar.ahaarly.data.db.isQuickReply
import com.piyushdoorwar.ahaarly.data.db.isLocalBarcodeReply
import com.piyushdoorwar.ahaarly.data.db.isReportableAiReply
import com.piyushdoorwar.ahaarly.data.db.isLocalHelp
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.piyushdoorwar.ahaarly.ui.components.LocalBackgroundMotionBlocked
import com.piyushdoorwar.ahaarly.ui.components.motionSurfaceFocused
import com.piyushdoorwar.ahaarly.data.db.STOPPED_REPLY
import com.piyushdoorwar.ahaarly.data.db.stoppedText
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.snapshotFlow
import com.piyushdoorwar.ahaarly.ui.components.appMotionEnabled
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import com.piyushdoorwar.ahaarly.data.db.ChatMessage
import com.piyushdoorwar.ahaarly.data.db.ADD_SERVING_EQUIVALENT
import com.piyushdoorwar.ahaarly.data.db.EDIT_APPLIED
import com.piyushdoorwar.ahaarly.data.db.PROPOSAL_TARGET_CHANGED
import com.piyushdoorwar.ahaarly.data.db.editOriginal
import com.piyushdoorwar.ahaarly.data.db.matchesEditTarget
import com.piyushdoorwar.ahaarly.data.db.servingEquivalentOffer
import com.piyushdoorwar.ahaarly.data.db.withFoodEdit
import com.piyushdoorwar.ahaarly.ui.foods.MyFoodEditor
import com.piyushdoorwar.ahaarly.core.chat.ReplyFailure
import com.piyushdoorwar.ahaarly.core.chat.ChoiceQuestion
import com.piyushdoorwar.ahaarly.core.chat.choiceState
import com.piyushdoorwar.ahaarly.data.db.isLogged
import com.piyushdoorwar.ahaarly.data.db.isCopiedReply
import com.piyushdoorwar.ahaarly.data.db.asMyFood
import com.piyushdoorwar.ahaarly.data.db.DRINK_PROPOSED
import com.piyushdoorwar.ahaarly.data.db.DrinkEntry
import com.piyushdoorwar.ahaarly.data.db.isLoggedDrink
import com.piyushdoorwar.ahaarly.data.db.summary
import com.piyushdoorwar.ahaarly.core.chat.reportText
import com.piyushdoorwar.ahaarly.core.chat.savedFoodCardText
import com.piyushdoorwar.ahaarly.core.model.displayAmount
import com.piyushdoorwar.ahaarly.data.db.FoodEntry
import com.piyushdoorwar.ahaarly.data.db.imagePaths
import com.piyushdoorwar.ahaarly.data.db.isLabelFallback
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.ui.barcode.BarcodeLookup
import com.piyushdoorwar.ahaarly.ui.barcode.BarcodeNudgeLine
import com.piyushdoorwar.ahaarly.ui.barcode.BarcodeAssociationSheet
import com.piyushdoorwar.ahaarly.core.barcode.BarcodeNudges
import com.piyushdoorwar.ahaarly.ui.barcode.BarcodeMatch
import com.piyushdoorwar.ahaarly.ui.barcode.PackagedPortion
import com.piyushdoorwar.ahaarly.ui.components.AppMark
import com.piyushdoorwar.ahaarly.ui.components.ActivityStatus
import com.piyushdoorwar.ahaarly.ui.components.ActivityStatusLine
import com.piyushdoorwar.ahaarly.ui.components.HeaderIcon
import com.piyushdoorwar.ahaarly.ui.components.ScreenContentWidth
import com.piyushdoorwar.ahaarly.ui.components.SaveFeedbackEvent
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import com.piyushdoorwar.ahaarly.ui.update.UpdateBanner
import com.piyushdoorwar.ahaarly.ui.update.UpdateViewModel
import java.io.File
import java.time.Instant
import androidx.compose.ui.text.style.TextOverflow
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray

@Composable
fun DayScreen(
    vm: DayViewModel,
    updates: UpdateViewModel,
    openSettings: () -> Unit,
    openProfile: () -> Unit,
    requestNutritionPermission: () -> Unit,
    calorieTarget: (LocalDate) -> Int?,
    openAiSetup: () -> Unit,
    openFoods: () -> Unit,
    openDashboard: () -> Unit,
    openFoodLogFor: (String) -> Unit,
    openIntent: (Intent) -> Unit,
    retentionDays: Int,
    needsApiKey: Boolean,
    profileName: String,
    profilePhoto: java.io.File?,
    healthAvailable: Boolean,
    hydrationSync: Boolean,
    onUnauthorized: (Int, String) -> Unit,
    showDriveRestore: Boolean,
    onDriveRestore: () -> Unit,
    onDismissDriveRestore: () -> Unit,
    onBackToFoodLog: (() -> Unit)? = null,
    openBarcodeFoodFromEntry: (FoodEntry, String) -> Unit = { _, _ -> },
    openFoodFromEntry: (String, String?) -> Unit,
    glassMl: Double = 250.0,
    bottleMl: Double? = null,
    showQuickNotice: Boolean = false,
    onQuickNoticeSeen: () -> Unit = {},
    onAiForDraft: () -> Unit = openAiSetup,
) {
    val chat by vm.selected.collectAsStateWithLifecycle()
    val failureDetails by vm.failureDetails.collectAsStateWithLifecycle()
    val composerFocus = remember(chat.id) { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val today by vm.today.collectAsStateWithLifecycle()
    val openFoodLog = { openFoodLogFor((chat.daily ?: today).toString()) }
    var barcodeOpen by remember(chat.id) { mutableStateOf(false) }
    var labelPhoto by remember(chat.id) { mutableStateOf(false) }
    var barcodeMatch by remember(chat.id) { mutableStateOf<BarcodeMatch?>(null) }
    val barcodeReviews = remember(chat.id) { mutableStateMapOf<String, BarcodeReviewDraft>() }
    var webContributionReview by remember(chat.id) { mutableStateOf(false) }
    LifecycleResumeEffect(today) {
        vm.showDay(today)
        onPauseOrDispose { vm.hideDay(today) }
    }
    val content by vm.content.collectAsStateWithLifecycle()
    val mealPlans by vm.mealPlans.collectAsStateWithLifecycle()
    val suggestionSettings by vm.mealSuggestionSettings.collectAsStateWithLifecycle()
    val otherMealNutrition by vm.otherNutrition.collectAsStateWithLifecycle()
    // Spec 14: the totals strip follows the open default chat's day; a manual chat has none.
    val dayLog by remember(chat.daily) { chat.daily?.let(vm::log) ?: flowOf(emptyList()) }
        .collectAsStateWithLifecycle(emptyList())
    val conversations by vm.conversations.collectAsStateWithLifecycle()
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val focusManager = LocalFocusManager.current
    val drawerOpen = drawer.targetValue == DrawerValue.Open
    var drawerWasOpened by remember { mutableStateOf(false) }
    // Also covers swipe, Back and scrim dismissal, not just the header button.
    LaunchedEffect(drawerOpen) {
        if (drawerOpen || drawerWasOpened) {
            focusManager.clearFocus(force = true)
            keyboard?.hide()
        }
        drawerWasOpened = drawerOpen
    }
    val scope = rememberCoroutineScope()
    val drafts by vm.drafts.collectAsStateWithLifecycle()
    val action by vm.action.collectAsStateWithLifecycle()
    val updateState by updates.banner.collectAsStateWithLifecycle()
    val colors = LocalAhaarlyColors.current
    val entries = content.entries.takeIf { content.chatId == chat.id }.orEmpty()
    val drinksByMessage = remember(content) {
        content.drinks.takeIf { content.chatId == chat.id }.orEmpty().groupBy(DrinkEntry::proposalMessageId)
    }
    // LT-03: lookup calls and results are stored for replay but are not shown.
    val thread = content.messages.takeIf { content.chatId == chat.id }.orEmpty()
    val choices = remember(thread) {
        thread.filter { it.role == "assistant" }.mapNotNull { message ->
            message.choiceBlocks()?.let(ChoiceQuestion::fromBlocks)?.let { message.id to it }
        }.toMap()
    }
    val messages = thread.filter { message ->
        if (message.isLabelFallback()) return@filter false
        message.id in choices || message.text != null || message.image_paths != null || message.awaiting_reply ||
            entries.any { it.proposal_message_id == message.id } || drinksByMessage[message.id].orEmpty().any {
                it.status == DRINK_PROPOSED || it.isLoggedDrink()
            } || content.actions.any { it.message_id == message.id }
    }
    val receiptIds = remember(entries) { entries.filter { it.isLogged() || it.status == EDIT_APPLIED }
        .map { it.editOriginal()?.id ?: it.id }.distinct() }
    val editedIds = remember(entries) { entries.filter { it.status == EDIT_APPLIED }.mapNotNull { it.editOriginal()?.id }.distinct() }
    val receiptDrinks by remember(receiptIds) { vm.editDrinks(receiptIds) }.collectAsStateWithLifecycle(emptyList())
    val receiptTargets by remember(editedIds) { vm.editTargets(editedIds) }.collectAsStateWithLifecycle(emptyList())
    val receiptFoods = remember(receiptTargets) { receiptTargets.associateBy(FoodEntry::id) }
    val byMessage = remember(entries) { entries.groupBy(FoodEntry::proposal_message_id) }
    val originals = remember(entries) { entries.filter { it.status == "proposed" }.mapNotNull { row ->
        row.editOriginal()?.let { row.id to it }
    }.toMap() }
    val targetIds = remember(originals) { originals.values.map(FoodEntry::id).distinct() }
    val targets = key(targetIds) { remember(targetIds) { vm.editTargets(targetIds) }.collectAsStateWithLifecycle(initialValue = null).value }
    val linked = key(targetIds) { remember(targetIds) { vm.editDrinks(targetIds) }.collectAsStateWithLifecycle(initialValue = null).value }
    val changedProposals = remember(targets, originals, entries) {
        val byId = targets?.associateBy(FoodEntry::id)
        if (byId == null) emptySet() else entries.mapNotNull { row ->
            val original = originals[row.id]
            row.proposal_message_id?.takeIf { original != null && !original.matchesEditTarget(byId[original.id]) }
        }.toSet()
    }
    LaunchedEffect(changedProposals) { if (changedProposals.isNotEmpty()) vm.markChangedProposals(changedProposals) }
    fun resolution(message: ChatMessage): String? = message.proposal_resolution ?: PROPOSAL_TARGET_CHANGED.takeIf { message.id in changedProposals }
    val logged = remember(dayLog) { dayLog.filter(FoodEntry::isLogged) }
    val dateLabel = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH)
    val subtitle = when (val day = chat.daily) {
        today -> "Today · ${today.format(dateLabel)}"
        null -> conversations.find { it.id == chat.id }?.title ?: "New chat"
        else -> day.format(dateLabel)
    }
    val draft = drafts[chat.id] ?: ChatDraft()
    val pendingSend = action.pendingSend?.takeIf { it.visibleIn(chat.id, messages.map(ChatMessage::id)) }
    var reporting by remember(chat.id) { mutableStateOf<ReportTarget?>(null) }
    reporting?.let { target -> ReplyReportSheet(target, vm.reportAppVersion, onDismiss = { reporting = null }, submit = { vm.submitReport(target.messageId, it) }) }
    var reviewing by remember(chat.id) { mutableStateOf<String?>(null) }
    var saveFeedback by remember(chat.id) { mutableStateOf<Pair<String, SaveFeedbackEvent>?>(null) }
    var foodSaveFeedback by remember(chat.id) { mutableStateOf<Pair<String, SaveFeedbackEvent>?>(null) }
    var editing by remember(chat.id) { mutableStateOf<FoodEntry?>(null) }
    var editingDrink by remember(chat.id) { mutableStateOf<DrinkEntry?>(null) }
    var editFeedback by remember(chat.id) { mutableStateOf(ProposalEditFeedback()) }
    fun openFoodEditor(row: FoodEntry) {
        if (action.busy || editing != null || editingDrink != null) return
        editFeedback = ProposalEditFeedback()
        editing = row
    }
    fun openDrinkEditor(row: DrinkEntry) {
        if (action.busy || editing != null || editingDrink != null) return
        editFeedback = ProposalEditFeedback()
        editingDrink = row
    }
    fun submitProposalEdit(operation: ProposalEditOperation,
        submit: (() -> Unit, (ProposalEditFailure) -> Unit) -> Unit) {
        if (action.busy || !editFeedback.canSubmit) return
        editFeedback = editFeedback.begin(operation)
        submit({
            editFeedback = ProposalEditFeedback()
            editing = null
            editingDrink = null
        }, { failure -> editFeedback = editFeedback.failed(failure) })
    }
    var editingEquivalent by rememberSaveable(chat.id) { mutableStateOf<String?>(null) }
    var editingCardFood by remember(chat.id) { mutableStateOf<com.piyushdoorwar.ahaarly.core.model.FoodReference?>(null) }
    val savedFoods by vm.foods.collectAsStateWithLifecycle(emptyList())
    val autoSavePackaged by vm.savePackagedFoods.collectAsStateWithLifecycle(initialValue = true)
    val catalogSharePolicy by vm.catalogSharePolicy.collectAsStateWithLifecycle(initialValue = null)
    val firstShare = catalogSharePolicy?.let { (enabled, seen) -> enabled && !seen } == true &&
        content.actions.any { it.type == PACKAGED_SHARE && it.state == "consent" }
    LaunchedEffect(chat.id, catalogSharePolicy, content.actions.map { it.id to it.state }) {
        if (catalogSharePolicy != null && content.actions.any { it.type == PACKAGED_SHARE && it.state in setOf("ready", "consent") })
            vm.flushPackagedShares()
    }
    if (firstShare) AlertDialog(onDismissRequest = {}, title = { Text("Share new products with Ahaarly?") },
        text = { Text("When you save a new packaged product read from its label, Ahaarly automatically sends its barcode, name, brand, pack size and label nutrition for review. Never your photos or what you ate. You can turn this off in Settings.") },
        confirmButton = { TextButton(onClick = { vm.decideCatalogShare(true) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = { vm.decideCatalogShare(false) }) { Text("Turn off") } })
    var packagedDetails by remember(chat.id) { mutableStateOf<Pair<String, MyFood>?>(null) }
    var packagedComparison by remember(chat.id) { mutableStateOf<Pair<com.piyushdoorwar.ahaarly.core.model.FoodReference, MyFood>?>(null) }
    // EC-01: refresh local time while the screen is composed; Room invalidation covers edits.
    var starterNow by remember { mutableStateOf(java.time.ZonedDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            starterNow = java.time.ZonedDateTime.now()
            kotlinx.coroutines.delay(60_000)
        }
    }
    val starterDay = DayBoundary.dayOf(starterNow.toInstant(), starterNow.zone)
    val history by remember(starterDay) { vm.starterHistory(starterDay) }.collectAsStateWithLifecycle(initialValue = null)
    val quickExamples = remember(savedFoods, glassMl, bottleMl, history, starterNow, needsApiKey) {
        history?.let { QuickEntry.examples(savedFoods.filter { it.food.issues().isEmpty() },
            glassMl, bottleMl, it, starterNow, hasKey = !needsApiKey) }.orEmpty()
    }
    if (showQuickNotice) AlertDialog(onDismissRequest = onQuickNoticeSeen,
        title = { Text("Log without AI") },
        text = { Text("Without an AI key, you can log simple entries like 250 ml water, lunch 600 kcal or 2 roti from My Foods. Photos, descriptions and questions need AI.") },
        confirmButton = { TextButton(onClick = { onQuickNoticeSeen(); openAiSetup() }) { Text("Set up AI") } },
        dismissButton = { TextButton(onClick = onQuickNoticeSeen) { Text("Got it") } })
    if (needsApiKey && action.needsKey && draft.photos.isNotEmpty()) AlertDialog(
        onDismissRequest = vm::dismissAiRequired, title = { Text("Add your API key to log with AI") },
        text = { Text("Your text and photos will stay in the draft. Meal photos and unclear nutrition labels need AI; clear labels can be read on your device.") },
        confirmButton = { TextButton(onClick = { vm.dismissAiRequired(); onAiForDraft() }) { Text("Set up AI") } },
        dismissButton = { TextButton(onClick = vm::dismissAiRequired) { Text("Not now") } })
    val followUpsEnabled = !action.busy && reviewing == null && editing == null && editingDrink == null &&
        editingEquivalent == null && editingCardFood == null && packagedDetails == null && packagedComparison == null && !barcodeOpen
    val changeFromCard: (List<String>, String?) -> Unit = { ids, name ->
        vm.changeFromCard(ids, name); composerFocus.requestFocus(); keyboard?.show()
    }
    val barcodeDismissals by vm.barcodeNudgeDismissals.collectAsStateWithLifecycle(initialValue = null)
    var barcodeNudgeEntry by remember(chat.id) { mutableStateOf<FoodEntry?>(null) }
    val equivalentOffers = remember(content.actions, savedFoods, content.chatId, chat.id) {
        if (content.chatId != chat.id) emptyList() else content.actions.mapNotNull { row ->
            val offer = row.servingEquivalentOffer() ?: return@mapNotNull null
            val ref = savedFoods.firstOrNull { it.id == offer.foodId && !it.food.supportsEquivalent(offer.measure) }
                ?: return@mapNotNull null
            Triple(row, ref, offer)
        }
    }
    val selectedEquivalent = equivalentOffers.firstOrNull { it.first.id == editingEquivalent }
    val equivalentButtons: @Composable (String?) -> Unit = { messageId ->
        equivalentOffers.filter { it.first.message_id == messageId }.forEach { (row, ref, offer) ->
            Column {
                Text(ref.food.label, color = colors.muted, style = MaterialTheme.typography.bodySmall)
                TextButton(enabled = !action.busy, onClick = { editingEquivalent = row.id }) { Text(offer.label) }
            }
        }
    }
    val reviewDrinks = reviewing?.let { drinksByMessage[it] }.orEmpty().filter { it.status == DRINK_PROPOSED }
    val reviewRows = reviewing?.let { byMessage[it] }.orEmpty().filter { it.status == "proposed" }
    val reviewOriginals = reviewRows.mapNotNull { row -> originals[row.id]?.let { row.id to it } }.toMap()
    val reviewLinked = linked.orEmpty().filter { drink -> reviewOriginals.values.any { it.id == drink.foodEntryId } }
    val changedDrinks = reviewRows.mapNotNull { row ->
        val original = reviewOriginals[row.id] ?: return@mapNotNull null
        val drink = reviewLinked.firstOrNull { it.foodEntryId == original.id } ?: return@mapNotNull null
        drink.withFoodEdit(original, row).takeUnless { it == drink }
    }
    val reviewResolved = thread.firstOrNull { it.id == reviewing }?.let(::resolution) != null
    LaunchedEffect(reviewing, reviewRows.size, reviewDrinks.size, editing, editingDrink, content.chatId) {
        if (content.chatId == chat.id && reviewing != null && reviewRows.isEmpty() && reviewDrinks.isEmpty() &&
            editing == null && editingDrink == null) reviewing = null
    }

    ModalNavigationDrawer(drawerState = drawer, drawerContent = {
        ModalDrawerSheet(drawerState = drawer, windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)) {
            ChatMenu(vm, close = { scope.launch { drawer.close() } }, openDashboard = openDashboard,
                profileName = profileName, profilePhoto = profilePhoto, openProfile = openProfile, openSettings = openSettings,
                drawerOpen = drawerOpen)
        }
    }) {
        CompositionLocalProvider(LocalBackgroundMotionBlocked provides (drawer.currentValue != DrawerValue.Closed ||
            drawer.targetValue != DrawerValue.Closed)) {
        Column(Modifier.fillMaxSize().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            ChatHeader(subtitle, onMenu = {
                focusManager.clearFocus(force = true)
                keyboard?.hide()
                scope.launch { drawer.open() }
            }, onFoods = openFoods, onFoodLog = openFoodLog,
                onBackToFoodLog = onBackToFoodLog)
            if (!healthAvailable) Text("Health Connect is unavailable. Food logs stay on this device.",
                modifier = Modifier.widthIn(max = ScreenContentWidth).fillMaxWidth().padding(horizontal = AhaarlySpacing.l, vertical = AhaarlySpacing.s),
                style = MaterialTheme.typography.bodyMedium, color = colors.muted)
            UpdateBanner(
                state = updateState,
                onUpdate = updates::update,
                onLater = updates::later,
                onOpenPermission = { openIntent(updates.permissionSettingsIntent()) },
                modifier = Modifier.widthIn(max = ScreenContentWidth).padding(horizontal = AhaarlySpacing.l),
            )
            chat.daily?.let { DayTotals(logged, calorieTarget(it), Modifier.widthIn(max = ScreenContentWidth)) }
            val list = key(chat.id) { rememberLazyListState() }
            val showStatus = action.sending || action.status != null || action.error != null || action.labelHint != null
            val latestMessage = messages.lastOrNull()
            // CS-01: follow intent survives growth of a streaming reply or a late proposal card.
            var followLatest by rememberSaveable(chat.id) { mutableStateOf(true) }
            var seenSendId by rememberSaveable(chat.id) { mutableStateOf<String?>(null) }
            val sendId = pendingSend?.id ?: messages.lastOrNull { it.role == "user" }?.id
            val hasTail = messages.isNotEmpty() || pendingSend != null || showStatus
            val surfaceFocused = motionSurfaceFocused() && reviewing == null && editing == null &&
                editingDrink == null && !barcodeOpen && reporting == null
            val animateFollow = appMotionEnabled()
            val historyScroll = remember(chat.id, list) {
                object : NestedScrollConnection {
                    private var towardEnd = false
                    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                        if (source == NestedScrollSource.UserInput && available.y != 0f) {
                            towardEnd = available.y < 0f
                            followLatest = chatFollowAfterScroll(followLatest, available.y > 0f, false)
                        }
                        return Offset.Zero
                    }
                    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                        if (source == NestedScrollSource.UserInput && towardEnd && !list.canScrollForward)
                            followLatest = true
                        return Offset.Zero
                    }
                    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                        if (towardEnd && !list.canScrollForward) followLatest = true
                        towardEnd = false
                        return Velocity.Zero
                    }
                }
            }
            LaunchedEffect(chat.id, sendId, chat.jump) {
                if (chat.jump != null) {
                    followLatest = false
                    seenSendId = sendId
                } else if (sendId != null && sendId != seenSendId) {
                    seenSendId = sendId
                    followLatest = true
                }
            }
            LaunchedEffect(chat.id, chat.jump, messages.size, surfaceFocused) {
                if (!surfaceFocused) return@LaunchedEffect
                val target = chat.jump ?: return@LaunchedEffect
                val index = messages.indexOfFirst { it.id == target }
                if (index >= 0) {
                    followLatest = false
                    withFrameNanos { }
                    list.scrollToItem(index)
                    vm.clearJump()
                }
            }
            LaunchedEffect(chat.id, followLatest, surfaceFocused, animateFollow, chat.jump, hasTail,
                latestMessage?.id, pendingSend?.id, showStatus) {
                if (!followLatest || !surfaceFocused || chat.jump != null || !hasTail) return@LaunchedEffect
                // Observe actual layout growth, including same-message cards and animated height changes.
                // Ignore offsets so programmatic motion does not continually restart itself.
                snapshotFlow {
                    val layout = list.layoutInfo
                    Triple(layout.totalItemsCount, layout.viewportSize.height,
                        layout.visibleItemsInfo.lastOrNull { it.key != "chat-latest-anchor" }?.let { it.index to it.size })
                }.collectLatest {
                    withFrameNanos { }
                    if (list.canScrollForward) {
                        val tail = list.layoutInfo.totalItemsCount - 1
                        if (tail >= 0) {
                            // A separate end anchor works even when the last reply is taller than the viewport.
                            if (animateFollow) list.animateScrollToItem(tail) else list.scrollToItem(tail)
                        }
                    }
                }
            }
            Box(Modifier.weight(1f).widthIn(max = ScreenContentWidth).fillMaxWidth()) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().nestedScroll(historyScroll),
                    state = list,
                    contentPadding = PaddingValues(horizontal = AhaarlySpacing.l, vertical = AhaarlySpacing.l),
                    verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xl),
                ) {
                    if (messages.isEmpty() && pendingSend == null) item {
                        val empty = if (!showStatus) Modifier.fillParentMaxHeight() else Modifier
                        ConversationPrompt(needsApiKey && !action.needsKey, openAiSetup, empty,
                            showDriveRestore = showDriveRestore && chat.daily == today,
                            onDriveRestore = onDriveRestore,
                            onDismissDriveRestore = onDismissDriveRestore,
                            starters = if (chat.daily != null && thread.isEmpty() && !action.busy &&
                                draft.text.isBlank() && draft.photos.isEmpty()) quickExamples else emptyList(),
                            onStarter = {
                                if (vm.fillStarter(chat.id, it)) {
                                    composerFocus.requestFocus()
                                    keyboard?.show()
                                }
                            })
                    }
                    itemsIndexed(messages, key = { _, message -> message.id }) { index, message ->
                        val proposal = byMessage[message.id].orEmpty().filter { it.status == "proposed" }
                        val saved = byMessage[message.id].orEmpty().filter(FoodEntry::isLogged)
                        val edits = byMessage[message.id].orEmpty().filter { it.status == EDIT_APPLIED }
                        val proposedDrinks = drinksByMessage[message.id].orEmpty().filter { it.status == DRINK_PROPOSED }
                        val savedDrinks = drinksByMessage[message.id].orEmpty().filter(DrinkEntry::isLoggedDrink)
                        val messageActions = content.actions.filter { it.message_id == message.id }
                        val receipts = messageActions.filter {
                            it.type !in setOf(ADD_SERVING_EQUIVALENT, TURN_STEPS, STOPPED_REPLY, REPORT_MARKER, PACKAGED_SAVE, PACKAGED_SHARE,
                                MEAL_PLAN, PLAN_MEAL_REQUEST, PLAN_MEAL_RESPONSE, PLAN_NUDGE) &&
                                !(it.state == "dismissed" && it.type in setOf("save_food", "suggest_food"))
                        }
                        val receiptDetails = remember(receipts) {
                            receipts.associateWith { row ->
                                runCatching { Json.decodeFromString<com.piyushdoorwar.ahaarly.core.chat.ActionDetails>(row.payload) }.getOrNull()
                            }
                        }
                        val savedCardSummary = receiptDetails.values.firstNotNullOfOrNull { it?.savedFood?.let(::savedFoodCardText) }
                        val outcomes = loggedOutcomes(saved, edits, savedDrinks, receiptDrinks)
                        val asked = choices[message.id]
                        val reported = messageActions.any { it.type == REPORT_MARKER }
                        var expanded by rememberSaveable(message.id) { mutableStateOf(false) }
                        val selectedReply = reportText(
                            message.text?.let(::readableMarkdown),
                            asked?.question?.readableText(),
                            (proposal + saved + edits).map { it.summary() } +
                                receipts.filter { it.id == message.id }.mapNotNull { row ->
                                    receiptDetails[row]?.let { it.savedFood?.let(::savedFoodCardText) ?: it.title }
                                },
                            (proposedDrinks + savedDrinks).map { "${it.label}: ${it.volumeMl} mL" },
                        )
                        val reportAction: (() -> Unit)? = if (message.isReportableAiReply() && !reported && selectedReply.isNotBlank()) {
                            { reporting = ReportTarget(message.id, selectedReply, message.ai_model, message.prompt_version) }
                        } else null
                        Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                            val date = DayBoundary.dayOf(Instant.ofEpochMilli(message.created_at), ZoneId.systemDefault())
                            val prior = messages.getOrNull(index - 1)?.let {
                                DayBoundary.dayOf(Instant.ofEpochMilli(it.created_at), ZoneId.systemDefault())
                            }
                            if (date != prior) Text(date.format(DateTimeFormatter.ofPattern("EEE, d MMM")),
                                color = colors.muted, style = MaterialTheme.typography.labelMedium)
                            if (reported && !expanded) {
                                Text("You reported this reply", color = colors.muted)
                                TextButton(onClick = { expanded = true }) { Text("Show") }
                                return@Column
                            }
                            if (reported) TextButton(onClick = { expanded = false }) { Text("Hide reported reply") }
                            if (message.role == "assistant") FinishedSteps(messageActions)
                            if (asked != null) {
                                val later = messages.asSequence().drop(index + 1).filter { it.role == "user" }
                                    .mapNotNull(ChatMessage::choiceBlocks)
                                ChoiceMessage(message.created_at, message.text, asked, choiceState(later, asked.toolId),
                                    enabled = !action.busy, onOther = { composerFocus.requestFocus(); keyboard?.show() },
                                    onSend = vm::answerChoice, showTime = false, onReport = reportAction)
                            } else if (message.text != null || message.image_paths != null) {
                                if (message.isCopiedReply()) {
                                    val colors = LocalAhaarlyColors.current
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                                        Icon(painterResource(AppIcons.copy), null, Modifier.size(14.dp), tint = colors.muted)
                                        Text(message.text.orEmpty(), color = colors.muted, style = MaterialTheme.typography.labelMedium)
                                    }
                                    val copyStatus = when {
                                        resolution(message) == "user_discarded" -> "Discarded · Not logged"
                                        resolution(message) == null && proposal.isEmpty() && proposedDrinks.isEmpty() &&
                                            saved.isEmpty() && edits.isEmpty() && savedDrinks.isEmpty() -> "No active copy"
                                        else -> null
                                    }
                                    copyStatus?.let {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                                            Icon(painterResource(AppIcons.close), null, Modifier.size(14.dp), tint = colors.muted)
                                            Text(it, color = colors.muted, style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                } else if (!message.isQuickReply() || message.isLocalBarcodeReply()) MessageBubble(message, retentionDays, vm.photos::file, showTime = false, onReport = reportAction)
                                if (message.isLocalHelp()) {
                                    TextButton(onClick = openAiSetup) { Text("Set up AI") }
                                    val prior = messages.getOrNull(index - 1)?.takeIf { it.role == "user" && it.api_content == "[]" }
                                    if (prior?.text != null) TextButton(enabled = draft.text.isBlank() && draft.photos.isEmpty(), onClick = {
                                        vm.type(prior.text.orEmpty()); composerFocus.requestFocus(); keyboard?.show()
                                    }) { Text("Edit and send again") }
                                }
                            }
                            if (message.awaiting_reply && action.turnId != message.id) {
                                FailedReply(message.reply_failure, !action.busy, openAiSetup,
                                    onRetry = { followLatest = true; vm.retryReply(message.id) }, onDiscard = { vm.discardReply(message.id) },
                                    detail = failureDetails[message.id],
                                    stoppedText = messageActions.firstNotNullOfOrNull { it.stoppedText() })
                            }
                            val summary = (saved + edits).takeIf { message.text == null && it.isNotEmpty() }
                                ?.joinToString("\n") { it.summary() } ?: savedCardSummary
                            val currentRows = (saved + edits.mapNotNull { row ->
                                row.editOriginal()?.id?.let(receiptFoods::get)?.takeIf(FoodEntry::isLogged)
                            }).distinctBy(FoodEntry::id)
                            val packagedOutcomes = packagedReceiptRows(currentRows, messageActions)
                            val renderedReceipts: @Composable () -> Unit = {
                                TurnOutcomes(outcomes, receiptFoods, receipts.size + packagedOutcomes.size, action.busy, vm::retryTurnSync,
                                    requestNutritionPermission, saveFeedback = saveFeedback?.takeIf { it.first == message.id }?.second) { receiptIndex ->
                                    if (receiptIndex >= receipts.size) {
                                        val product = packagedOutcomes[receiptIndex - receipts.size]
                                        val row = product.entry
                                        val ref = savedFoods.firstOrNull { it.id == row.my_food_id }
                                        key("packaged:${row.id}") {
                                            PackagedOutcomeRow(product, followUpsEnabled, ref != null,
                                                saveFeedback = foodSaveFeedback?.takeIf { it.first == row.id }?.second,
                                                onView = { ref?.let { editingCardFood = it } },
                                                onUndo = { vm.undoPackagedSave(row.id) },
                                                onUpdate = { ref?.let { packagedComparison = it to product.capture.food } },
                                                onSave = { packagedDetails = row.id to product.capture.food })
                                        }
                                    } else {
                                        val row = receipts[receiptIndex]
                                        key(row.id) { ChatActionCard(row, vm, latestMessage?.id == message.id, action, openFoodFromEntry,
                                             cardFood = receiptDetails[row]?.takeIf { row.type == "show_food" }
                                                 ?.targets?.singleOrNull()?.let { target ->
                                                     savedFoods.firstOrNull { it.id == target.id && it.food.issues().isEmpty() }
                                                 },
                                             ) { details ->
                                                // SK-21, SK-22: open the screen; Back returns to this chat and its draft.
                                                when (details.screen) {
                                                    "dashboard", "drinks" -> openDashboard()
                                                    "food_log" -> details.date?.let(openFoodLogFor) ?: openFoodLog()
                                                    "my_foods" -> openFoods()
                                                    "barcode_scanner" -> barcodeOpen = true
                                                    "settings" -> openSettings()
                                                    "profile" -> openProfile()
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            val receiptContent: @Composable () -> Unit = {
                                if (summary == null && savedDrinks.isEmpty() && (receipts.isEmpty() || reportAction == null)) renderedReceipts()
                                else MessageWithActions(message.created_at, summary, showTime = false, onReport = reportAction) { renderedReceipts() }
                                // FU-02: actions that operate on a shown log or saved food are outside the receipt.
                                receipts.forEach { row ->
                                    val details = receiptDetails[row]
                                    when (row.type) {
                                        "show_food" -> {
                                            val ref = details?.targets?.singleOrNull()?.let { target ->
                                                savedFoods.firstOrNull { it.id == target.id && it.food.issues().isEmpty() }
                                            }
                                            SavedFoodInfoFollowUps(ref.takeIf { details?.savedFood != null }, followUpsEnabled, onLogPortion = { text ->
                                                vm.type(text + if (draft.text.isBlank()) "" else "\n" + draft.text)
                                                composerFocus.requestFocus(); keyboard?.show()
                                            }, onEdit = { editingCardFood = it })
                                        }
                                        "show_log" -> details?.targets?.forEach { target ->
                                            if (details.targets.size > 1) Text(target.item ?: target.label, color = colors.muted,
                                                style = MaterialTheme.typography.labelMedium)
                                            ReceiptFollowUps(followUpsEnabled,
                                                { changeFromCard(listOf(target.id), target.item ?: target.label) },
                                                { vm.logAgain(listOf(target.id)) })
                                        }
                                        else -> Unit
                                    }
                                }
                                val standaloneDrinks = savedDrinks.filter { it.foodEntryId == null }
                                if (currentRows.isNotEmpty() || standaloneDrinks.isNotEmpty()) {
                                    val ids = currentRows.map(FoodEntry::id)
                                    val single = currentRows.singleOrNull()?.takeIf { standaloneDrinks.isEmpty() }
                                    val saveable = single?.takeIf { it.source != "my_food" && it.my_food_id == null && it.asMyFood().issues().isEmpty() &&
                                        messageActions.none { action -> action.id == packagedSaveId(it.id) } &&
                                        receipts.none { action -> action.type in setOf("save_food", "suggest_food") &&
                                            action.state in setOf("ready", "offered", "confirmed") &&
                                            receiptDetails[action]?.targets?.any { target -> target.id == it.id } == true } }
                                    ReceiptFollowUps(enabled = followUpsEnabled,
                                        onChange = if (ids.isEmpty()) null else ({ changeFromCard(ids, single?.name) }),
                                        onLogAgain = { vm.logAgain(ids, standaloneDrinks.map(DrinkEntry::id)) },
                                        onSave = saveable?.let { row -> { openFoodFromEntry(row.id, null) } })
                                }
                            }
                            val presentation = ReceiptPresentation(proposal, proposedDrinks,
                                saved.isNotEmpty() || edits.isNotEmpty() || savedDrinks.isNotEmpty(), receipts.isNotEmpty() || packagedOutcomes.isNotEmpty())
                            if (presentation.hasContent) {
                                ReceiptTransition(presentation) { presentation, active ->
                                    Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                                        val proposalSummary = presentation.foods.takeIf { it.isNotEmpty() }?.joinToString("\n") { it.summary() }
                                        if (presentation.hasProposal) {
                                            MessageWithActions(message.created_at, proposalSummary.takeIf { active }, showTime = false, onReport = reportAction.takeIf { active }) {
                                                ProposalCard(
                                                    rows = presentation.foods, enabled = active && !action.busy && resolution(message) == null &&
                                                        (presentation.foods.none { it.edit_snapshot != null } || targets != null && linked != null),
                                                    onEdit = { openFoodEditor(it) },
                                                    onReview = { reviewing = message.id },
                                                    readWithoutAi = message.isQuickReply() || message.isLocalBarcodeReply(),
                                                    onDiscard = {
                                                        barcodeReviews.remove(message.id)
                                                        vm.discard(message.id)
                                                    },
                                                    drinks = presentation.drinks, onEditDrink = { openDrinkEditor(it) },
                                                    resolution = resolution(message),
                                                    onSaveFood = { openFoodFromEntry(it.id, null) },
                                                    copiedLocally = message.isCopiedReply(),
                                                    packagedLine = { row, enabled ->
                                                        val marker = messageActions.firstOrNull { it.id == packagedSaveId(row.id) }
                                                        val capture = marker?.packagedSave()
                                                        if (marker != null && capture != null) {
                                                            val matched = if (capture.complete) capture.match(savedFoods) else null
                                                            val status = when {
                                                                marker.state == "skipped" -> "Will not save to My Foods"
                                                                !autoSavePackaged -> "Automatic My Foods saving is off; save from the receipt if needed"
                                                                !capture.complete -> "To save it, add: " + capture.missing.joinToString(", ") { it.replace("per_100.", "").replace('_', ' ') }
                                                                matched?.kind == PackagedMatchKind.AMBIGUOUS -> "Several saved foods match; review before saving"
                                                                matched?.existing != null -> "Already in My Foods"
                                                                else -> "Will be saved to My Foods"
                                                            }
                                                            Text(status, Modifier.padding(horizontal = AhaarlySpacing.m), color = colors.muted,
                                                                style = MaterialTheme.typography.bodySmall)
                                                            if (marker.state == "ready") {
                                                                if (!capture.complete) TextButton(enabled = enabled, onClick = {
                                                                    packagedDetails = row.id to capture.food
                                                                }) { Text("Add details") }
                                                                if (autoSavePackaged) TextButton(enabled = enabled, onClick = { vm.skipPackagedSave(row.id) }) { Text("Don't save") }
                                                            }
                                                            true
                                                        } else false
                                                    },
                                                    barcodeNudge = { row, enabled ->
                                                        val food = row.asMyFood()
                                                        val dismissed = barcodeDismissals
                                                        if (dismissed != null && row.my_food_id == null && row.source != "my_food" &&
                                                            row.edit_snapshot == null && BarcodeNudges.eligible(food, true, dismissed, savedFoods.map { it.food })) {
                                                            BarcodeNudgeLine("Scan barcode", enabled && reviewing == null && editing == null && editingDrink == null,
                                                                onScan = { barcodeNudgeEntry = row },
                                                                onDismiss = { BarcodeNudges.key(food)?.let(vm::dismissBarcodeNudge) })
                                                        }
                                                    },
                                                )
                                            }
                                        }
                                        if (active && presentation.hasReceipt) receiptContent()
                                    }
                                }
                            }
                            messageActions.firstOrNull { it.storedMealPlan() != null }?.let { row ->
                                val plan = requireNotNull(row.storedMealPlan())
                                MealPlanCard(plan, mealPlans ?: MealPlanProjection(), today, action,
                                    discarded = row.state == "discarded", onDiscard = { vm.discardMealPlan(plan.id) },
                                    onLog = { index -> vm.logPlannedMeal(plan.id, index) })
                            }
                            if (proposal.isEmpty() && proposedDrinks.isEmpty()) equivalentButtons(message.id)
                            Box(Modifier.fillMaxWidth(), contentAlignment = if (message.role == "user") Alignment.CenterEnd
                                else Alignment.CenterStart) { MessageMeta(message.created_at) }
                        }
                    }
                    pendingSend?.let { pending -> item(key = "pending:${pending.id}") { PendingSendBubble(pending) } }
                    if (showStatus) item {
                        ChatStatus(action, openAiSetup)
                    }
                    if (hasTail) item(key = "chat-latest-anchor") { Spacer(Modifier.height(1.dp)) }
                }
                if (showJumpToLatest(followLatest, hasTail && list.canScrollForward, surfaceFocused)) {
                    Surface(
                        onClick = { followLatest = true },
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = AhaarlySpacing.s).size(48.dp),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface,
                        contentColor = colors.ink,
                        border = BorderStroke(1.dp, colors.border),
                        shadowElevation = 2.dp,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painterResource(AppIcons.back),
                                contentDescription = "Jump to latest message",
                                modifier = Modifier.size(24.dp).rotate(-90f),
                            )
                        }
                    }
                }
            }
            val hasLoggedForPlan = logged.isNotEmpty() || otherMealNutrition.any { DayBoundary.dayOf(it.time.toInstant(), it.time.zone) == today }
            val suggestion = suggestionSettings?.let { (enabled, dismissed) ->
                mealPlans?.let { mealPlanSuggestionText(today, chat.daily, enabled, dismissed, it, hasLoggedForPlan) }
            }
            val labelEditor by vm.labelEditor.collectAsStateWithLifecycle()
            labelEditor?.takeIf { it.chatId == chat.id && it.draft == draft }?.let { editor ->
                LocalLabelEditorDialog(editor, action.busy, action.error, vm::dismissLabelEditor,
                    { name, amount -> vm.reviewLabelEditor(editor, name, amount) })
            }
            val productSelection by vm.productPhotoSelection.collectAsStateWithLifecycle()
            productSelection?.takeIf { it.chatId == chat.id && it.draft == draft && !action.busy }?.let { selection ->
                ProductPhotoSelectionDialog(selection.draft, selection.choices, vm::dismissProductPhotoSelection) { indices ->
                    vm.selectProductPhotos(selection, indices)
                }
            }
            if (draft.referenceText.isNotBlank()) {
                ProductInstructionReference(draft.referenceText)
            }
            if (draft.remainingPhotos.isNotEmpty()) {
                Row(Modifier.widthIn(max = ScreenContentWidth).fillMaxWidth().padding(horizontal = AhaarlySpacing.l),
                    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("${draft.remainingPhotos.size} remaining photos kept for later",
                        Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    TextButton(enabled = !action.busy, onClick = { vm.restoreRemainingPhotos(chat.id, draft) }) {
                        Text("Restore remaining photos")
                    }
                }
            }
            ChatComposer(
                draft = if (pendingSend?.fromComposer == true) ChatDraft() else draft, enabled = !action.busy, vm = vm, draftId = chat.id,
                modifier = Modifier.widthIn(max = ScreenContentWidth).padding(horizontal = AhaarlySpacing.l, vertical = AhaarlySpacing.s),
                onBarcode = { barcodeOpen = true }, requestLabelPhoto = labelPhoto,
                barcodeFlowActive = barcodeOpen || barcodeMatch != null || labelPhoto,
                onLabelPhotoRequested = { labelPhoto = false },
                mealPlanAction = suggestion,
                onMealPlan = { vm.sendPlanSuggestion(today, hasLoggedForPlan) },
                focusRequester = composerFocus, canStopReply = action.canStopReply, needsApiKey = needsApiKey,
            )
            if (messages.isEmpty()) Row(
                Modifier.widthIn(max = ScreenContentWidth).padding(start = AhaarlySpacing.l, end = AhaarlySpacing.l, bottom = AhaarlySpacing.s),
                horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s), verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(AppIcons.info), null, Modifier.size(12.dp), tint = colors.muted)
                Text("Estimates can be wrong. Check them before you save.", color = colors.muted,
                    style = MaterialTheme.typography.labelSmall)
            }
        }
    }
    }
    barcodeNudgeEntry?.let { row ->
        BarcodeAssociationSheet(row.asMyFood().label, onClose = { barcodeNudgeEntry = null },
            onConfirm = { code, done ->
                barcodeNudgeEntry = null
                done(true)
                openBarcodeFoodFromEntry(row, code)
            })
    }
    if (barcodeOpen) BarcodeLookup(
        updates = updates,
        onDismiss = { barcodeOpen = false },
        onMatch = { barcodeOpen = false; barcodeMatch = it },
        onCamera = { _ -> barcodeOpen = false; labelPhoto = true },
        onUnauthorized = onUnauthorized,
    )
    barcodeMatch?.let { product ->
        PackagedPortion(product, chat.daily ?: today, today,
            onDismiss = { barcodeMatch = null },
            onCamera = { barcodeMatch = null; labelPhoto = true },
            onReview = { match, amount, date, time, meal, save ->
                val unit = match.food.unit.orEmpty()
                val entry = vm.manualEntry(match.food, match.savedId, date, amount, unit, meal, time)
                if (entry != null) {
                    vm.addBarcodeProposal(entry) { saved ->
                        barcodeMatch = null
                        saved.proposal_message_id?.let { messageId ->
                            barcodeReviews[messageId] = BarcodeReviewDraft(saved, if (save) match.food else null, match.webResult)
                        }
                    }
                }
            },
        )
    }
    val activeBarcodeReview = reviewing?.let(barcodeReviews::get)
    if (webContributionReview && activeBarcodeReview?.saveFood != null) {
        com.piyushdoorwar.ahaarly.ui.barcode.WebContributionReview(activeBarcodeReview.saveFood,
            onBack = { webContributionReview = false }, busy = action.busy,
            saveError = action.error, onSave = { draft ->
                val messageId = reviewing
                vm.approve(reviewRows, reviewDrinks, reviewLinked, saveFood = activeBarcodeReview.saveFood,
                    catalogDraft = draft) {
                    webContributionReview = false
                    reviewing = null
                    if (messageId != null) {
                        barcodeReviews.remove(messageId)
                        saveFeedback = messageId to SaveFeedbackEvent(android.os.SystemClock.elapsedRealtime())
                    }
                }
            })
    } else if (reviewRows.isNotEmpty() || reviewDrinks.isNotEmpty()) ReviewSheet(
        rows = reviewRows,
        onDismiss = { if (editing == null && editingDrink == null && !editFeedback.busy) reviewing = null },
        onEdit = { openFoodEditor(it) },
        onApprove = {
            val messageId = reviewing
            if (activeBarcodeReview?.needsWebConfirmation == true && activeBarcodeReview.saveFood != null) {
                webContributionReview = true
            } else {
                vm.approve(reviewRows, reviewDrinks, reviewLinked, saveFood = activeBarcodeReview?.saveFood) {
                    reviewing = null
                    if (messageId != null) {
                        barcodeReviews.remove(messageId)
                        saveFeedback = messageId to SaveFeedbackEvent(android.os.SystemClock.elapsedRealtime())
                    }
                }
            }
        },
        enabled = !action.busy && !reviewResolved && editing == null && editingDrink == null && selectedEquivalent == null &&
            (reviewOriginals.isEmpty() || targets != null && linked != null),
        drinks = reviewDrinks, hydrationSync = hydrationSync, onEditDrink = { openDrinkEditor(it) },
        editOriginals = reviewOriginals, revisedDrinks = changedDrinks, targetChanged = reviewResolved,
        saving = action.savingLocally, saveError = action.error,
        blockedReason = when {
            action.busy -> "Another action is in progress. Try again when it finishes."
            editing != null || editingDrink != null || selectedEquivalent != null -> "Finish or close the item editor before saving."
            reviewOriginals.isNotEmpty() && (targets == null || linked == null) -> "Checking the original entries. Try again when the check finishes."
            else -> null
        },
        readWithoutAi = thread.firstOrNull { it.id == reviewing }?.let {
            it.isQuickReply() || it.isLocalBarcodeReply()
        } == true,
        equivalentActions = if (equivalentOffers.any { it.first.message_id == reviewing }) ({ equivalentButtons(reviewing) }) else null,
    )
    packagedDetails?.let { (entryId, food) ->
        MyFoodEditor(food, title = "Add product details", onDismiss = { packagedDetails = null },
            captureDetails = true, busy = action.busy, saveError = action.error, onSave = { vm.addPackagedDetails(entryId, it) { created ->
                packagedDetails = null
                if (created) foodSaveFeedback = entryId to SaveFeedbackEvent(android.os.SystemClock.elapsedRealtime())
            } })
    }
    packagedComparison?.let { (ref, food) ->
        MyFoodEditor(food, title = "Update saved food", saved = ref.food, busy = action.busy, saveError = action.error, onDismiss = { packagedComparison = null },
            onSave = { vm.saveCardFood(ref, it) { packagedComparison = null } })
    }
    editingCardFood?.let { ref ->
        MyFoodEditor(ref.food, title = "Edit saved food", saved = ref.food, busy = action.busy, saveError = action.error,
            onDismiss = { editingCardFood = null }, onSave = { vm.saveCardFood(ref, it) { editingCardFood = null } })
    }
    selectedEquivalent?.let { (_, ref, offer) ->
        MyFoodEditor(ref.food, title = "Edit saved food", saved = ref.food, busy = action.busy, saveError = action.error, requestedEquivalent = offer.measure,
            onDismiss = { editingEquivalent = null }, onSave = { food ->
                vm.saveEquivalent(ref, food, offer.measure) { editingEquivalent = null }
            })
    }
    editingDrink?.let { row ->
        DrinkProposalEditor(row, onDismiss = { if (!editFeedback.busy) editingDrink = null },
            busy = editFeedback.busy, canSubmit = !action.busy && editFeedback.canSubmit,
            progress = editFeedback.operation?.progress, saveError = editFeedback.error?.message,
            onSave = { updated -> submitProposalEdit(ProposalEditOperation.APPLY) { saved, failed ->
                vm.editDrink(row, updated, saved, failed)
            } }, onRemove = { submitProposalEdit(ProposalEditOperation.REMOVE) { saved, failed ->
                vm.removeDrink(row, saved, failed)
            } })
    }
    editing?.let { row ->
        FoodEditor(
            row = row,
            onDismiss = { if (!editFeedback.busy) editing = null },
            busy = editFeedback.busy, canSubmit = !action.busy && editFeedback.canSubmit,
            progress = editFeedback.operation?.progress, saveError = editFeedback.error?.message,
            onSave = { updated -> submitProposalEdit(ProposalEditOperation.APPLY) { saved, failed ->
                vm.edit(row, updated, emptySet(), saved, failed)
            } },
            onRemove = { submitProposalEdit(ProposalEditOperation.REMOVE) { saved, failed ->
                vm.removeItem(row, saved, failed)
            } },
            packagedReview = content.actions.any { it.id == packagedSaveId(row.id) },
            onReviewSave = { edited, changed -> submitProposalEdit(ProposalEditOperation.APPLY) { saved, failed ->
                vm.edit(row, edited, changed, saved, failed)
            } },
        )
    }
}

private fun ChatMessage.choiceBlocks(): JsonArray? = runCatching { Json.decodeFromString<JsonArray>(api_content) }.getOrNull()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatHeader(subtitle: String, onMenu: () -> Unit, onFoods: () -> Unit, onFoodLog: () -> Unit,
    onBackToFoodLog: (() -> Unit)?,
) {
    val colors = LocalAhaarlyColors.current
    Row(
        Modifier.widthIn(max = ScreenContentWidth).fillMaxWidth().padding(horizontal = AhaarlySpacing.l, vertical = AhaarlySpacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBackToFoodLog != null) HeaderIcon(AppIcons.back, "Back to Food log", onClick = onBackToFoodLog)
        HeaderIcon(AppIcons.menu, "Chat menu", onClick = onMenu)
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Ahaarly", style = MaterialTheme.typography.titleLarge)
            Text(subtitle, Modifier.widthIn(max = 220.dp), style = MaterialTheme.typography.labelSmall, color = colors.muted,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        TooltipBox(
            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
            tooltip = { PlainTooltip { Text("Food log") } },
            state = rememberTooltipState(),
        ) { HeaderIcon(AppIcons.foodLog, "Food log", onClick = onFoodLog) }
        HeaderIcon(AppIcons.list, "My Foods", onClick = onFoods)
    }
    HorizontalDivider(color = colors.border)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FoodDatePicker(day: LocalDate, today: LocalDate, enabled: Boolean, onSelect: (LocalDate) -> Unit) {
    var picker by rememberSaveable { mutableStateOf(false) }
    val colors = LocalAhaarlyColors.current
    val dateLabel = day.format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH))
    Column {
        Row(
            Modifier.widthIn(max = ScreenContentWidth).fillMaxWidth().padding(start = AhaarlySpacing.l, end = AhaarlySpacing.l, bottom = AhaarlySpacing.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { onSelect(day.minusDays(1)) }, enabled = enabled, modifier = Modifier.size(48.dp)) {
                Icon(painterResource(AppIcons.previous), "Previous day")
            }
            TextButton(onClick = { picker = true }, enabled = enabled, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        when (day) {
                            today -> "Today"
                            today.minusDays(1) -> "Yesterday"
                            else -> dateLabel
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = if (enabled) colors.ink else colors.muted,
                    )
                    if (day >= today.minusDays(1)) {
                        Text(dateLabel, color = colors.muted, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            IconButton(onClick = { onSelect(day.plusDays(1)) }, enabled = enabled && day < today, modifier = Modifier.size(48.dp)) {
                Icon(painterResource(AppIcons.next), "Next day")
            }
        }
        HorizontalDivider(color = colors.border)
    }
    if (picker) key(today) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = day.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean = pickerDay(utcTimeMillis) <= today
                override fun isSelectableYear(year: Int): Boolean = year <= today.year
            },
        )
        DatePickerDialog(
            onDismissRequest = { picker = false },
            tonalElevation = 0.dp,
            confirmButton = {
                TextButton(
                    enabled = state.selectedDateMillis?.let { pickerDay(it) <= today } == true,
                    onClick = {
                        state.selectedDateMillis?.let { onSelect(pickerDay(it)) }
                        picker = false
                    },
                ) { Text("Open day") }
            },
            dismissButton = { TextButton(onClick = { picker = false }) { Text("Cancel") } },
        ) { DatePicker(state) }
    }
}

private fun pickerDay(utc: Long): LocalDate = Instant.ofEpochMilli(utc).atOffset(ZoneOffset.UTC).toLocalDate()

@Composable
private fun ConversationPrompt(
    needsApiKey: Boolean, openAiSetup: () -> Unit, modifier: Modifier = Modifier,
    showDriveRestore: Boolean,
    onDriveRestore: () -> Unit,
    onDismissDriveRestore: () -> Unit,
    starters: List<String>,
    onStarter: (String) -> Unit,
) {
    val colors = LocalAhaarlyColors.current
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.padding(vertical = AhaarlySpacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.m),
        ) {
            AppMark(size = 60.dp, filled = false)
            Text("What did you eat?", textAlign = TextAlign.Center, style = MaterialTheme.typography.headlineMedium)
            Text(if (needsApiKey) "Log simple entries without AI, or set up AI for descriptions and photos." else "Tell me what you ate, or send a photo.", textAlign = TextAlign.Center, color = colors.muted,
                style = MaterialTheme.typography.bodyMedium)
            Column(
                Modifier.widthIn(max = 372.dp).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s),
            ) {
                starters.forEach { starter ->
                    InteractiveCard(onClick = { onStarter(starter) }) {
                        Text(starter, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
                            color = colors.ink, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            if (needsApiKey) {
                TextButton(onClick = openAiSetup) { Text("Set up API key") }
            }
            if (showDriveRestore) {
                TextButton(onClick = onDriveRestore) { Text("Restore from Google Drive") }
                TextButton(onClick = onDismissDriveRestore) { Text("Not now") }
            }
        }
    }
}

@Composable
internal fun MessageBubble(message: ChatMessage, retentionDays: Int, photoFile: (String) -> File, showTime: Boolean = true,
    onReport: (() -> Unit)? = null) {
    val colors = LocalAhaarlyColors.current
    val photos = message.imagePaths().map(photoFile)
    val available = photos.filter(File::isFile)
    var viewing by remember(message.id) { mutableStateOf<Int?>(null) }
    viewing?.let { PhotoViewer(available, it) { viewing = null } }
    if (message.role == "user") {
        MessageWithActions(message.created_at, message.text, Modifier.fillMaxWidth(), Alignment.End, showTime = showTime) {
            Box(Modifier.fillMaxWidth(0.85f), contentAlignment = Alignment.CenterEnd) {
                Surface(shape = MaterialTheme.shapes.large, color = colors.primaryTint, contentColor = colors.ink) {
                    Column(Modifier.padding(AhaarlySpacing.m), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                        photos.chunked(2).forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                                pair.forEach { file ->
                                    if (file.isFile) PhotoThumbnail(file, Modifier.size(100.dp)) { viewing = available.indexOf(file) }
                                    else Text(
                                        if (retentionDays > 0) "Photo removed after $retentionDays days" else "Photo removed",
                                        color = colors.muted, style = MaterialTheme.typography.labelMedium,
                                    )
                                }
                            }
                        }
                        message.text?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
                    }
                }
            }
        }
    } else {
        MessageWithActions(message.created_at, message.text?.let(::readableMarkdown), showTime = showTime, onReport = onReport) {
            message.text?.let {
                ChatMarkdown(it, Modifier.padding(end = AhaarlySpacing.m))
            }
        }
    }
}

@Composable
internal fun ChatStatus(action: ChatAction, openAiSetup: () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
        if (action.sending && action.replyText.isNotEmpty()) {
            ChatMarkdown(action.replyText)
        } else if (action.sending || action.status != null) {
            ActivityStatusLine(action.status ?: "Working on your request…", ActivityStatus.RUNNING,
                style = MaterialTheme.typography.bodyMedium)
        } else {
            action.labelHint?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = LocalAhaarlyColors.current.body) }
            action.error?.let { ActivityStatusLine(it, ActivityStatus.FAILED, style = MaterialTheme.typography.bodyMedium) }
            if (action.needsKey) TextButton(onClick = openAiSetup) { Text("Open AI setup") }
        }
    }
}

@Composable
internal fun FailedReply(
    reason: String?, enabled: Boolean, openAiSetup: () -> Unit, onRetry: () -> Unit, onDiscard: () -> Unit,
    detail: String? = null, stoppedText: String? = null,
) {
    Column(Modifier.fillMaxWidth()) {
        if (reason == ReplyFailure.STOPPED) {
            Text("Stopped", style = MaterialTheme.typography.labelMedium, color = LocalAhaarlyColors.current.muted)
            stoppedText?.takeIf(String::isNotBlank)?.let { Text(it, color = LocalAhaarlyColors.current.muted) }
        } else ActivityStatusLine(ReplyFailure.message(reason), ActivityStatus.FAILED,
            style = MaterialTheme.typography.bodyMedium)
        // CL-12: shown until the app restarts, never stored.
        detail?.let { Text(it, color = LocalAhaarlyColors.current.muted, style = MaterialTheme.typography.bodySmall) }
        Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
            if (ReplyFailure.canRetry(reason)) TextButton(enabled = enabled, onClick = onRetry) { Text("Retry") }
            TextButton(enabled = enabled, onClick = onDiscard) { Text("Discard") }
            if (ReplyFailure.needsKey(reason)) TextButton(enabled = enabled, onClick = openAiSetup) { Text("Open Settings") }
        }
    }
}


/** Original mixed instructions are visible but never included in a product request. */
@Composable
internal fun ProductInstructionReference(text: String) {
    var expanded by remember(text) { mutableStateOf(false) }
    Column(Modifier.widthIn(max = ScreenContentWidth).fillMaxWidth().padding(horizontal = AhaarlySpacing.l)) {
        TextButton(onClick = { expanded = !expanded }) {
            Text(if (expanded) "Hide original instructions" else "Original instructions (reference only)")
        }
        if (expanded) Text(text, style = MaterialTheme.typography.bodySmall)
    }
}

/** RSI-06: show the actual evidence and let the user narrow the draft explicitly. */
@Composable
internal fun ProductPhotoSelectionDialog(
    draft: ChatDraft,
    choices: List<List<Int>>,
    onDismiss: () -> Unit,
    onSelect: (List<Int>) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose one product") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                Text("Choose one product. Other photos stay in this draft for later. Your original text is kept as a reference, not sent. Enter only the selected product’s amount and details.")
                choices.forEach { indices ->
                    Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
                        indices.chunked(2).forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
                                pair.forEach { index ->
                                    PhotoThumbnail(draft.photos[index], Modifier.size(80.dp))
                                }
                            }
                        }
                        val numbers = indices.joinToString(", ") { (it + 1).toString() }
                        TextButton(onClick = { onSelect(indices) }) {
                            Text("Use photo" + (if (indices.size == 1) " " else "s ") + numbers)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.focusRequester(rememberModalEntryFocus())) {
                Text("Keep editing")
            }
        },
    )
}
