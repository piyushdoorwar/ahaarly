package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.core.chat.WayIn
import com.piyushdoorwar.ahaarly.ui.components.AskDialog
import com.piyushdoorwar.ahaarly.ui.components.keepsMessageAbove
import com.piyushdoorwar.ahaarly.core.credits.CreditsRing
import com.piyushdoorwar.ahaarly.core.credits.creditsRing
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import com.piyushdoorwar.ahaarly.ui.components.edgeBounce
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
import com.piyushdoorwar.ahaarly.core.barcode.asUpdateOf
import com.piyushdoorwar.ahaarly.core.barcode.match
import com.piyushdoorwar.ahaarly.core.barcode.PackagedMatchKind
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.piyushdoorwar.ahaarly.core.chat.QuickEntry
import com.piyushdoorwar.ahaarly.data.db.isQuickReply
import com.piyushdoorwar.ahaarly.data.db.isDrinkTurnReply
import com.piyushdoorwar.ahaarly.data.db.isLocalProposalReply
import com.piyushdoorwar.ahaarly.data.db.isSelectFoodReply
import com.piyushdoorwar.ahaarly.data.db.CHOSEN_AMOUNT
import com.piyushdoorwar.ahaarly.data.db.HYDRATION_OFF
import com.piyushdoorwar.ahaarly.data.db.switchedOffDrink
import com.piyushdoorwar.ahaarly.data.db.chosenAmount
import com.piyushdoorwar.ahaarly.data.db.chosenAmountId
import com.piyushdoorwar.ahaarly.data.db.localDoneLine
import com.piyushdoorwar.ahaarly.data.db.isReportableAiReply
import com.piyushdoorwar.ahaarly.data.db.isLocalHelp
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.piyushdoorwar.ahaarly.core.time.ChatDay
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
import com.piyushdoorwar.ahaarly.core.chat.ChoiceQuestion
import com.piyushdoorwar.ahaarly.core.chat.choiceState
import com.piyushdoorwar.ahaarly.data.db.isLogged
import com.piyushdoorwar.ahaarly.data.db.shownChange
import com.piyushdoorwar.ahaarly.data.db.isCopiedReply
import com.piyushdoorwar.ahaarly.data.db.asMyFood
import com.piyushdoorwar.ahaarly.data.db.inMyFoods
import com.piyushdoorwar.ahaarly.data.db.DRINK_PROPOSED
import com.piyushdoorwar.ahaarly.core.dashboard.validDrinkMl
import com.piyushdoorwar.ahaarly.data.db.DRINK_DELETING
import com.piyushdoorwar.ahaarly.data.db.DrinkEntry
import com.piyushdoorwar.ahaarly.data.db.isLoggedDrink
import com.piyushdoorwar.ahaarly.data.db.summary
import com.piyushdoorwar.ahaarly.core.chat.reportText
import com.piyushdoorwar.ahaarly.core.chat.savedFoodCardText
import com.piyushdoorwar.ahaarly.data.db.FoodEntry
import com.piyushdoorwar.ahaarly.data.db.imagePaths
import com.piyushdoorwar.ahaarly.core.look.MealPhoto
import com.piyushdoorwar.ahaarly.data.db.isLabelFallback
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.ui.barcode.BarcodeLookup
import com.piyushdoorwar.ahaarly.ui.barcode.BarcodeNudgeLine
import com.piyushdoorwar.ahaarly.ui.barcode.BarcodeAssociationSheet
import com.piyushdoorwar.ahaarly.core.barcode.BarcodeNudges
import com.piyushdoorwar.ahaarly.core.barcode.WEB_READER
import com.piyushdoorwar.ahaarly.ui.barcode.BarcodeMatch
import com.piyushdoorwar.ahaarly.ui.barcode.PackagedPortion
import com.piyushdoorwar.ahaarly.ui.components.ActivityStatus
import com.piyushdoorwar.ahaarly.ui.components.ActivityStatusLine
import com.piyushdoorwar.ahaarly.ui.components.ScreenContentWidth
import com.piyushdoorwar.ahaarly.ui.components.SaveFeedbackEvent
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import com.piyushdoorwar.ahaarly.ui.update.UpdateViewModel
import java.time.Instant
import com.piyushdoorwar.ahaarly.data.db.ChatActionRow
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

@Composable
fun DayScreen(
    vm: DayViewModel,
    updates: UpdateViewModel,
    openSettings: () -> Unit,
    openProfile: () -> Unit,
    requestNutritionPermission: () -> Unit,
    openAiSetup: () -> Unit,
    openFoods: () -> Unit,
    openDashboard: () -> Unit,
    openFoodLogFor: (String) -> Unit,
    openIntent: (Intent) -> Unit,
    retentionDays: Int,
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
    creditBalance: Long? = null,
    creditsRing: CreditsRing = creditsRing(null),
    openCredits: () -> Unit = openAiSetup,
    /** DH-44: the Add drink sheet for the open chat. */
    drinkSheet: @Composable (chat: String, daily: LocalDate?, close: () -> Unit) -> Unit = { _, _, _ -> },
    /** SK-68: the drink editor over the chat, with the corrected values filled in. */
    drinkEditSheet: @Composable (drink: DrinkEntry, change: com.piyushdoorwar.ahaarly.core.chat.DrinkChange, saved: () -> Unit, close: () -> Unit) -> Unit =
        { _, _, _, _ -> },
) {
    val chat by vm.selected.collectAsStateWithLifecycle()
    val failureDetails by vm.failureDetails.collectAsStateWithLifecycle()
    val composerFocus = remember(chat.id) { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val today by vm.today.collectAsStateWithLifecycle()
    // NC-06: where food with no day of its own goes from this chat. NC-16: the header and totals show the chat's own date.
    val foodDay = ChatDay.foodDay(chat.daily, today)
    val openFoodLog = { openFoodLogFor(foodDay.toString()) }
    var barcodeOpen by remember(chat.id) { mutableStateOf(false) }
    var choosingFood by remember(chat.id) { mutableStateOf(false) }
    var correctingDrink by remember(chat.id) {
        mutableStateOf<Triple<ChatActionRow, DrinkEntry, com.piyushdoorwar.ahaarly.core.chat.DrinkChange>?>(null)
    }
    var addingWater by rememberSaveable(chat.id) { mutableStateOf(false) }
    val wayIn by vm.wayIn.collectAsStateWithLifecycle()
    var labelPhoto by remember(chat.id) { mutableStateOf(false) }
    var barcodeMatch by remember(chat.id) { mutableStateOf<BarcodeMatch?>(null) }
    val barcodeReviews = remember(chat.id) { mutableStateMapOf<String, BarcodeReviewDraft>() }
    var webContributionReview by remember(chat.id) { mutableStateOf(false) }
    // DH-45: a reminder tap opens the sheet over today's default chat.
    // NV-18: so do the app icon shortcuts, each with its own screen; nothing is logged or sent.
    LaunchedEffect(wayIn, chat.id, today) {
        val way = wayIn ?: return@LaunchedEffect
        if (chat.daily != today) return@LaunchedEffect
        vm.consumeWayIn()
        when (way) {
            WayIn.ADD_WATER -> addingWater = true
            WayIn.LOG_FOOD -> { runCatching { composerFocus.requestFocus() }; keyboard?.show() }
            WayIn.TAKE_PHOTO -> labelPhoto = true
            WayIn.SCAN_BARCODE -> barcodeOpen = true
        }
    }
    LifecycleResumeEffect(today) {
        vm.showDay(today)
        onPauseOrDispose { vm.hideDay(today) }
    }
    val content by vm.content.collectAsStateWithLifecycle()
    val mealPlans by vm.mealPlans.collectAsStateWithLifecycle()
    // Spec 14: the totals strip follows the open default chat's food day; a manual chat has none.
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
    // LK-101: a discarded proposal waits DISCARD_UNDO_MS with Undo before its rows go.
    var pendingDiscard by remember(chat.id) { mutableStateOf<String?>(null) }
    val commitDiscard: (String) -> Unit = { id ->
        barcodeReviews.remove(id)
        vm.discardWhenIdle(id)
    }
    LaunchedEffect(pendingDiscard) {
        val id = pendingDiscard ?: return@LaunchedEffect
        kotlinx.coroutines.delay(DISCARD_UNDO_MS)
        snapshotFlow { action.busy }.first { !it }
        commitDiscard(id)
        pendingDiscard = null
    }
    com.piyushdoorwar.ahaarly.ui.components.EndsWait(CHAT_WAIT, chat.id)
    androidx.compose.runtime.DisposableEffect(chat.id) {
        onDispose { pendingDiscard?.let(commitDiscard) }
    }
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
                it.status == DRINK_PROPOSED || it.isLoggedDrink() || it.status == DRINK_DELETING
            } || content.actions.any { it.message_id == message.id } || message.isDrinkTurnReply() ||
            message.isDiscardedEstimate()
    }
    val entrances = remember(chat.id) { TurnEntrances(System.currentTimeMillis()) }
    // DC-18: a deleted photo leaves its thumbnail and the card at once.
    val photoDeletions by vm.photos.deletions.collectAsStateWithLifecycle()
    val mealTurns = remember(messages) { messages.map { MealPhoto.Turn(it.role, it.imagePaths()) } }
    // CF-17: a second log of the same thing is pointed out from what is already logged on that food day.
    val proposedDays = remember(entries) { entries.filter { it.status == "proposed" }.map { it.date }.distinct() }
    val loggedOnProposedDays by remember(proposedDays) { vm.loggedOn(proposedDays) }.collectAsStateWithLifecycle(emptyList())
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
    // FU-08, FU-10: the strip follows the entries as they are logged now.
    val attachedIds = draft.change?.ids.orEmpty()
    val attachedRows = key(attachedIds) { remember(attachedIds) { vm.editTargets(attachedIds) }.collectAsStateWithLifecycle(initialValue = null).value }
    val composerChange = ComposerChange.of(draft.change, attachedRows?.filter(FoodEntry::isLogged)?.associate { it.id to it.name })
    val editMessage = rememberMessageEdit(chat.id, draft, composerFocus, vm::editMessage)
    val pendingSend = action.pendingSend?.takeIf { it.visibleIn(chat.id, messages.map(ChatMessage::id)) }
    var reporting by remember(chat.id) { mutableStateOf<ReportTarget?>(null) }
    reporting?.let { target -> ReplyReportSheet(target, vm.reportAppVersion, onDismiss = { reporting = null }, submit = { vm.submitReport(target.messageId, it) }) }
    var reviewing by remember(chat.id) { mutableStateOf<String?>(null) }
    var saveFeedback by remember(chat.id) { mutableStateOf<Pair<String, SaveFeedbackEvent>?>(null) }
    var foodSaveFeedback by remember(chat.id) { mutableStateOf<Pair<String, SaveFeedbackEvent>?>(null) }
    // QR-04: an open editor comes back after Android ends the app.
    var editing by com.piyushdoorwar.ahaarly.ui.components.rememberOpenRow<FoodEntry>(chat.id)
    var editingDrink by com.piyushdoorwar.ahaarly.ui.components.rememberOpenRow<DrinkEntry>(chat.id)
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
    // DH-36, DH-39: the Count in hydration switch; a Not set saved food starts Off and Remember starts checked.
    var rememberOff by remember(chat.id) { mutableStateOf(emptySet<String>()) }
    val fluidCandidates = remember(entries, savedFoods) {
        entries.filter { it.status == "proposed" && it.edit_snapshot == null }.mapNotNull { row ->
            val food = savedFoods.firstOrNull { it.id == row.my_food_id }?.food ?: return@mapNotNull null
            if (food.counts_in_hydration != null) null
            else food.volumeMl(row.quantity, row.unit)?.takeIf(::validDrinkMl)?.let { row.id to it }
        }.toMap()
    }
    // CF-20: the unsaved rows of Select food cards; each card is its own review.
    val selectFoodRows = remember(thread, entries) {
        val cards = thread.filter(ChatMessage::isSelectFoodReply).map(ChatMessage::id).toSet()
        entries.filter { it.status == "proposed" && it.edit_snapshot == null && it.proposal_message_id in cards }.associateBy(FoodEntry::id)
    }
    fun savedFoodOf(row: FoodEntry): MyFood? = savedFoods.firstOrNull { it.id == row.my_food_id }?.food?.takeIf { it.issues().isEmpty() }
    // DH-36, CF-24b: the drinks switched off on unsaved cards, stored with the card and kept at its amount.
    val offFluids = remember(content.actions, content.chatId, chat.id) {
        if (content.chatId != chat.id) emptyMap() else content.actions.mapNotNull { it.switchedOffDrink() }
            .mapNotNull { drink -> drink.foodEntryId?.let { it to drink.volumeMl } }.toMap()
    }
    var addingAmount by remember(chat.id) { mutableStateOf<FoodEntry?>(null) }
    // DH-35a: the on-device fluid test; a food switched Off in this review (offFluids) never shows the note.
    val noAmount = remember(entries, savedFoods, content.drinks, offFluids) {
        entries.filter { it.status == "proposed" && it.edit_snapshot == null }.filter { row ->
            val saved = savedFoods.firstOrNull { it.id == row.my_food_id }?.food
            com.piyushdoorwar.ahaarly.core.chat.FluidNote.applies(row.name, row.quantity, row.unit, saved,
                hasDrinkRow = content.drinks.any { it.foodEntryId == row.id && it.status == DRINK_PROPOSED },
                switchedOff = row.id in offFluids)
        }.map { it.id }.toSet()
    }
    val fluidControls = FluidControls(fluidCandidates, offFluids, fluidCandidates.keys - rememberOff,
        noAmount = noAmount, onAddAmount = { addingAmount = it },
        onSet = { food, drink, on ->
            if (drink != null && !on) vm.removeDrink(drink, {}, {})
            else if (drink == null && on) (offFluids[food.id] ?: fluidCandidates[food.id])?.let { vm.addFluid(food, it) }
        }, onRemember = { id, on -> rememberOff = if (on) rememberOff - id else rememberOff + id })
    fun rememberChosenFluids(rows: List<FoodEntry>, drinks: List<DrinkEntry>) {
        val ids = rows.filter { row -> row.id in fluidCandidates && row.id !in rememberOff && drinks.any { it.foodEntryId == row.id } }
            .mapNotNull { it.my_food_id }
        if (ids.isNotEmpty()) vm.rememberFluid(ids)
    }
    /** CF-11, CF-20: the one Save of an unsaved proposal, from the review sheet or from a Select food card. */
    fun saveProposal(messageId: String?, rows: List<FoodEntry>, drinks: List<DrinkEntry>, linkedDrinks: List<DrinkEntry> = emptyList(),
        saveFood: MyFood? = null, onCard: Boolean = false, saved: () -> Unit = {}) =
        vm.approve(rows, drinks, linkedDrinks, saveFood = saveFood, cardMessageId = messageId.takeIf { onCard }) {
            rememberChosenFluids(rows, drinks)
            saved()
            if (messageId != null) {
                barcodeReviews.remove(messageId)
                saveFeedback = messageId to SaveFeedbackEvent(android.os.SystemClock.elapsedRealtime())
            }
        }
    val autoSavePackaged by vm.savePackagedFoods.collectAsStateWithLifecycle(initialValue = true)
    val catalogSharePolicy by vm.catalogSharePolicy.collectAsStateWithLifecycle(initialValue = null)
    LaunchedEffect(chat.id, catalogSharePolicy, content.actions.map { it.id to it.state }) {
        if (catalogSharePolicy != null && content.actions.any { it.type == PACKAGED_SHARE && it.state in setOf("ready", "consent") })
            vm.flushPackagedShares()
    }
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
    val quickExamples = remember(savedFoods, glassMl, bottleMl, history, starterNow) {
        history?.let { QuickEntry.examples(savedFoods.filter { it.food.issues().isEmpty() },
            glassMl, bottleMl, it, starterNow, hasKey = true) }.orEmpty()
    }
    if (showQuickNotice) AskDialog(onDismissRequest = onQuickNoticeSeen,
        title = { Text("Log without AI") },
        text = { Text("Simple entries, saved foods and water can be logged without AI credits. Photos, descriptions and questions use credits.") },
        confirmButton = { TextButton(onClick = { onQuickNoticeSeen(); openAiSetup() }) { Text("View credits") } },
        dismissButton = { TextButton(onClick = onQuickNoticeSeen) { Text("Got it") } })
    val followUpsEnabled = !action.busy && reviewing == null && editing == null && editingDrink == null &&
        editingEquivalent == null && editingCardFood == null && packagedDetails == null && packagedComparison == null && !barcodeOpen
    // NC-04: at midnight the new day's chat waits for whatever is open over this one.
    val openOverChat = remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val surfaceOpen = openOverChat.intValue > 0 || !followUpsEnabled && !action.busy || addingAmount != null || addingWater || choosingFood || labelPhoto ||
        correctingDrink != null || webContributionReview || reporting != null
    androidx.compose.runtime.DisposableEffect(surfaceOpen) {
        vm.surfaceOpen = surfaceOpen
        onDispose { vm.surfaceOpen = false }
    }
    val changeFromCard: (List<String>, List<String>) -> Unit = { ids, names ->
        vm.changeFromCard(ids, names); composerFocus.requestFocus(); keyboard?.show()
    }
    val barcodeDismissals by vm.barcodeNudgeDismissals.collectAsStateWithLifecycle(initialValue = null)
    var barcodeNudgeEntry by remember(chat.id) { mutableStateOf<FoodEntry?>(null) }
    var webBarcodeEntry by remember(chat.id) { mutableStateOf<Pair<String, MyFood>?>(null) }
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
    // MP-65: consume the exact committed proposal only after its chat content arrives.
    LaunchedEffect(chat.openReview, content, action.busy) {
        val requested = chat.openReview ?: return@LaunchedEffect
        if (action.busy || content.chatId != chat.id || thread.none { it.id == requested }) return@LaunchedEffect
        val card = thread.first { it.id == requested }
        // NC-17, DH-48: a card of drinks alone opens too; a Select food card is its own review (CF-20).
        if ((byMessage[requested].orEmpty().any { it.status == "proposed" } || drinksByMessage[requested].orEmpty().any { it.status == DRINK_PROPOSED }) &&
            resolution(card) == null && !card.isSelectFoodReply()) reviewing = requested
        vm.clearReviewRequest()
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

    // NV-04: Menu opens the chat drawer from the start edge, as before the bottom tabs.
    ModalNavigationDrawer(drawerState = drawer, drawerContent = {
        ModalDrawerSheet(drawerState = drawer, windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)) {
            ChatMenu(vm, close = { scope.launch { drawer.close() } }, drawerOpen = drawerOpen)
        }
    }) {
        CompositionLocalProvider(LocalOpenOverChat provides openOverChat, LocalBackgroundMotionBlocked provides (drawer.currentValue != DrawerValue.Closed ||
            drawer.targetValue != DrawerValue.Closed)) {
        Column(Modifier.fillMaxSize().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            ChatHeader(subtitle, onMenu = {
                focusManager.clearFocus(force = true)
                keyboard?.hide()
                scope.launch { drawer.open() }
            }, creditsRing = creditsRing, onCredits = openCredits, onBackToFoodLog = onBackToFoodLog)
            if (!healthAvailable) Text("Health Connect is unavailable. Food logs stay on this device.",
                modifier = Modifier.widthIn(max = ScreenContentWidth).fillMaxWidth().padding(horizontal = AhaarlySpacing.l, vertical = AhaarlySpacing.s),
                style = MaterialTheme.typography.bodyMedium, color = colors.muted)
            // NV-17: in a short window the keyboard takes the strip's place.
            if (!com.piyushdoorwar.ahaarly.ui.components.typingInShortWindow()) chat.daily?.let { day ->
                DayTotals(logged, Modifier.widthIn(max = ScreenContentWidth), day) {
                    focusManager.clearFocus(force = true)
                    openFoodLog()
                }
            }
            // Do not lay out a stale or placeholder thread while Room loads the selected chat.
            if (!content.loaded || content.chatId != chat.id) {
                Spacer(Modifier.weight(1f))
            } else key(vm.viewportSession, chat.id, chat.openRevision) {
            // CF-24: a Select food card says itself that it is saving or could not be saved.
            val saidOnCard = action.shownOnCard && byMessage[action.cardMessageId].orEmpty().any { it.status == "proposed" }
            val showStatus = !saidOnCard && !action.changingAmount && (action.sending || action.status != null || action.error != null || action.labelHint != null)
            val initialIndex = chatInitialListIndex(messages.size, pendingSend != null, showStatus,
                messages.indexOfFirst { it.id == chat.jump })
            val list = rememberLazyListState(initialFirstVisibleItemIndex = initialIndex)
            val latestMessage = messages.lastOrNull()
            // CS-01: follow intent survives growth of a streaming reply or a late proposal card.
            var followLatest by rememberSaveable(chat.id) { mutableStateOf(true) }
            // DH-44, DH-45: the saved drink turn lands at the end, so follow it.
            LaunchedEffect(addingWater) { if (addingWater) followLatest = true }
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
                    modifier = Modifier.fillMaxSize().nestedScroll(historyScroll).edgeBounce(),
                    state = list,
                    contentPadding = PaddingValues(horizontal = AhaarlySpacing.l, vertical = AhaarlySpacing.l),
                    verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xl),
                ) {
                    if (messages.isEmpty() && pendingSend == null) item {
                        val empty = if (!showStatus) Modifier.fillParentMaxHeight() else Modifier
                        ConversationPrompt(openAiSetup, empty,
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
                        // LK-60: the photo the user sent with this turn, while it is kept on the phone.
                        val mealPhoto = remember(mealTurns, index, photoDeletions, proposal.isNotEmpty() || saved.isNotEmpty()) {
                            if (proposal.isEmpty() && saved.isEmpty()) null
                            else MealPhoto.sourcePhoto(mealTurns, index) { vm.photos.file(it).isFile }?.let(vm.photos::file)
                        }
                        val receipts = messageActions.filter {
                            it.type !in setOf(ADD_SERVING_EQUIVALENT, TURN_STEPS, STOPPED_REPLY, REPORT_MARKER, CHOSEN_AMOUNT, HYDRATION_OFF, PACKAGED_SAVE, PACKAGED_SHARE,
                                MEAL_PLAN, PLAN_MEAL_REQUEST, PLAN_MEAL_RESPONSE, PLAN_NUDGE) &&
                                !(it.state == "dismissed" && it.type in setOf("save_food", "suggest_food"))
                        }
                        val receiptDetails = remember(receipts) {
                            receipts.associateWith { row ->
                                runCatching { Json.decodeFromString<com.piyushdoorwar.ahaarly.core.chat.ActionDetails>(row.payload) }.getOrNull()
                            }
                        }
                        val savedCardSummary = receiptDetails.values.firstNotNullOfOrNull { it?.savedFood?.let(::savedFoodCardText) }
                        val knownStatuses = setOf("proposed", "confirmed", "sync_failed", "synced", EDIT_APPLIED, "pending_delete", "discarded", "removed")
                        // DH-46, DH-48: a drink turn's card follows the drink, or says it was removed.
                        val drinkTurn = message.isDrinkTurnReply()
                        val outcomes = loggedOutcomes(saved, edits,
                            if (drinkTurn) drinkTurnRows(message, drinksByMessage[message.id].orEmpty())
                            else drinksByMessage[message.id].orEmpty().filter { it.isLoggedDrink() || it.status == DRINK_DELETING }, receiptDrinks,
                            other = byMessage[message.id].orEmpty().filter { it.status !in knownStatuses }.map { it.name })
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
                                Modifier.semantics { heading() }, color = colors.muted, style = MaterialTheme.typography.labelMedium)
                            if (reported && !expanded) {
                                Text("You reported this reply", color = colors.muted)
                                TextButton(onClick = { expanded = true },
                                    modifier = Modifier.semantics { contentDescription = "Show reported reply" }) { Text("Show") }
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
                                } else if (message.localDoneLine() != null) {
                                    // MP-73, LK-10: a local logging reply is one quiet done-line; the card below is the review.
                                    ActivityStatusLine(requireNotNull(message.localDoneLine()), ActivityStatus.DONE,
                                        style = MaterialTheme.typography.labelMedium)
                                } else if (!message.isQuickReply() || message.isLocalProposalReply()) MessageBubble(message, retentionDays, vm.photos::file, showTime = false, onReport = reportAction,
                                    onDeletePhoto = vm::deletePhoto, wasDeleted = remember(photoDeletions) { { file -> vm.photos.wasDeleted(file) } },
                                    entering = message.role == "user" && entrances.claim(message.id, message.created_at),
                                    onEdit = if (action.busy) null else ({ editMessage(message.id) }))
                                if (message.isLocalHelp()) {
                                    TextButton(onClick = openAiSetup) { Text("View credits") }
                                    val prior = messages.getOrNull(index - 1)?.takeIf { it.role == "user" && it.api_content == "[]" }
                                    if (prior?.text != null) TextButton(enabled = !action.busy, onClick = { editMessage(prior.id) }) { Text("Edit and send again") }
                                }
                            }
                            if (message.awaiting_reply && action.turnId != message.id) {
                                FailedReply(message.reply_failure, !action.busy, openAiSetup,
                                    onRetry = { followLatest = true; vm.retryReply(message.id) }, onDiscard = { vm.discardReply(message.id) },
                                    onEdit = { editMessage(message.id) }, detail = failureDetails[message.id],
                                    stoppedText = messageActions.firstNotNullOfOrNull { it.stoppedText() },
                                    change = message.shownChange())
                            }
                            val summary = (saved + edits).takeIf { message.text == null && it.isNotEmpty() }
                                ?.joinToString("\n") { it.summary() } ?: savedCardSummary
                            val currentRows = (saved + edits.mapNotNull { row ->
                                row.editOriginal()?.id?.let(receiptFoods::get)?.takeIf(FoodEntry::isLogged)
                            }).distinctBy(FoodEntry::id)
                            val packagedOutcomes = packagedReceiptRows(currentRows, messageActions)
                            val renderedReceipts: @Composable () -> Unit = {
                                TurnOutcomes(outcomes, receiptFoods, receipts.size + packagedOutcomes.size, { id -> entries.firstOrNull { it.id == id } }, action.busy, vm::retryTurnSync,
                                    requestNutritionPermission, saveFeedback = saveFeedback?.takeIf { it.first == message.id }?.second,
                                    photo = mealPhoto,
                                    chatDay = if (drinkTurn) chat.daily ?: DayBoundary.dayOf(Instant.ofEpochMilli(message.created_at), ZoneId.systemDefault()) else null) { receiptIndex ->
                                    if (receiptIndex >= receipts.size) {
                                        val product = packagedOutcomes[receiptIndex - receipts.size]
                                        val row = product.entry
                                        val ref = savedFoods.firstOrNull { it.id == row.my_food_id }
                                        key("packaged:${row.id}") {
                                            PackagedOutcomeRow(product, followUpsEnabled, ref != null,
                                                saveFeedback = foodSaveFeedback?.takeIf { it.first == row.id }?.second,
                                                onView = { ref?.let { editingCardFood = it } },
                                                onUndo = { vm.undoPackagedSave(row.id) },
                                                onUpdate = { ref?.let { packagedComparison = it to product.capture.food.asUpdateOf(it.food) } },
                                                onSave = { packagedDetails = row.id to product.capture.food })
                                        }
                                    } else {
                                        val row = receipts[receiptIndex]
                                        key(row.id) { ChatActionCard(row, vm, latestMessage?.id == message.id, action, openFoodFromEntry,
                                             cardFood = receiptDetails[row]?.takeIf { row.type == "show_food" }
                                                 ?.targets?.singleOrNull()?.let { target ->
                                                     savedFoods.firstOrNull { it.id == target.id && it.food.issues().isEmpty() }
                                                 },
                                             onEditDrink = { edited, drink, change -> correctingDrink = Triple(edited, drink, change) },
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
                            val standaloneDrinks = savedDrinks.filter { it.foodEntryId == null }
                            // FU-06: the time moves onto the follow-up row whenever that row shows.
                            val timeOnFollowUps = followUpsCarryTime(
                                saved.isNotEmpty() || edits.isNotEmpty() || savedDrinks.isNotEmpty() || receipts.isNotEmpty() || packagedOutcomes.isNotEmpty(),
                                currentRows.size, standaloneDrinks.size, messageActions.any { it.storedMealPlan() != null })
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
                                                vm.removeChange() // FU-08: a portion is a new entry
                                                vm.type(text + if (draft.text.isBlank()) "" else "\n" + draft.text)
                                                composerFocus.requestFocus(); keyboard?.show()
                                            }, onEdit = { editingCardFood = it })
                                        }
                                        "show_log" -> details?.targets?.forEach { target ->
                                            if (details.targets.size > 1) Text(target.item ?: target.label, color = colors.muted,
                                                style = MaterialTheme.typography.labelMedium)
                                            ReceiptFollowUps(followUpsEnabled,
                                                { changeFromCard(listOf(target.id), listOf(target.item ?: target.label)) },
                                                { vm.logAgain(listOf(target.id)) })
                                        }
                                        else -> Unit
                                    }
                                }
                                if (currentRows.isNotEmpty() || standaloneDrinks.isNotEmpty()) {
                                    val ids = currentRows.map(FoodEntry::id)
                                    val single = currentRows.singleOrNull()?.takeIf { standaloneDrinks.isEmpty() }
                                    val saveable = single?.takeIf { it.source != "my_food" && it.my_food_id == null && it.asMyFood().issues().isEmpty() &&
                                        messageActions.none { action -> action.id == packagedSaveId(it.id) } &&
                                        receipts.none { action -> action.type in setOf("save_food", "suggest_food") &&
                                            action.state in setOf("ready", "offered", "confirmed") &&
                                            receiptDetails[action]?.targets?.any { target -> target.id == it.id } == true } }
                                    ReceiptFollowUps(enabled = followUpsEnabled,
                                        onChange = if (ids.isEmpty()) null else ({ changeFromCard(ids, currentRows.map(FoodEntry::name)) }),
                                        onLogAgain = { vm.logAgain(ids, standaloneDrinks.map(DrinkEntry::id)) },
                                        onSave = saveable?.let { row -> { openFoodFromEntry(row.id, null) } },
                                        time = message.created_at.takeIf { timeOnFollowUps })
                                }
                            }
                            // LK-101: a discarded estimate leaves one quiet line (a copy has its own, above).
                            if (message.proposal_resolution == "user_discarded" && !message.isCopiedReply())
                                Text("Discarded", color = LocalAhaarlyColors.current.muted, style = MaterialTheme.typography.labelMedium)
                            val presentation = ReceiptPresentation(proposal, proposedDrinks,
                                saved.isNotEmpty() || edits.isNotEmpty() || savedDrinks.isNotEmpty() ||
                                    outcomes.drinks.isNotEmpty() || outcomes.other.isNotEmpty(), receipts.isNotEmpty() || packagedOutcomes.isNotEmpty())
                            if (presentation.hasContent) {
                                ReceiptTransition(presentation) { presentation, active ->
                                    Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                                        val proposalSummary = presentation.foods.takeIf { it.isNotEmpty() }?.joinToString("\n") { it.summary() }
                                        if (presentation.hasProposal) {
                                            MessageWithActions(message.created_at, proposalSummary.takeIf { active }, showTime = false, onReport = reportAction.takeIf { active }) {
                                                if (pendingDiscard == message.id) DiscardedLine(onUndo = { pendingDiscard = null },
                                                    line = if (message.isSelectFoodReply()) FOOD_DISCARDED_LINE else DISCARDED_LINE)
                                                else ProposalCard(
                                                    logged = if (active) loggedOnProposedDays else emptyList(),
                                                    rows = presentation.foods, enabled = active && !action.busy && resolution(message) == null &&
                                                        (presentation.foods.none { it.edit_snapshot != null } || targets != null && linked != null),
                                                    onEdit = { openFoodEditor(it) },
                                                    onReview = { reviewing = message.id },
                                                    chosen = presentation.foods.singleOrNull()?.takeIf { message.isSelectFoodReply() && it.edit_snapshot == null }?.let { row ->
                                                        val own = action.cardMessageId == message.id
                                                        // The opening amount leaves with a saved card; the card fading out keeps its chip.
                                                        val chip = remember(row.id) { arrayOf<Double?>(1.0) }
                                                        if (active) chip[0] = row.chosenAmount(messageActions.firstOrNull { it.id == chosenAmountId(row.id) }).chip
                                                        ChosenCardControls(
                                                            scale = chip[0],
                                                            onScale = { vm.setChosenScale(row, it) },
                                                            onSave = { saveProposal(message.id, listOf(row), presentation.drinks, onCard = true) },
                                                            saving = own && action.savingLocally, error = action.error.takeIf { own })
                                                    },
                                                    onChangeMeal = vm::changeMeal,
                                                    readWithoutAi = message.isQuickReply() || message.isLocalProposalReply(),
                                                    onDiscard = {
                                                        // LK-101: one pending discard at a time; an earlier one commits now.
                                                        pendingDiscard?.takeIf { it != message.id }?.let(commitDiscard)
                                                        pendingDiscard = message.id
                                                    },
                                                    drinks = presentation.drinks, onEditDrink = { openDrinkEditor(it) },
                                                    fluid = fluidControls,
                                                    resolution = resolution(message),
                                                    onSaveFood = { openFoodFromEntry(it.id, null) },
                                                    copiedLocally = message.isCopiedReply(),
                                                    foodDay = foodDay,
                                                    photo = mealPhoto,
                                                    entering = entrances.claim("proposal:" + message.id, message.created_at),
                                                    isPackaged = { row -> messageActions.any { it.id == packagedSaveId(row.id) && it.packagedSave() != null } },
                                                    isSaved = { row -> row.inMyFoods(savedFoods) },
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
                                                            // LT-12a, SC-19: a web result without a barcode asks for the pack's own.
                                                            val key = BarcodeNudges.key(capture.food)
                                                            if (marker.state == "ready" && capture.labelReader == WEB_READER &&
                                                                capture.food.barcode == null && key != null &&
                                                                barcodeDismissals?.contains(key) == false) {
                                                                BarcodeNudgeLine("Scan barcode", enabled && reviewing == null && editing == null &&
                                                                    editingDrink == null, onScan = { webBarcodeEntry = row.id to capture.food },
                                                                    onDismiss = { vm.dismissBarcodeNudge(key) })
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
                                MealPlanCard(plan, mealPlans ?: MealPlanProjection())
                            }
                            if (proposal.isEmpty() && proposedDrinks.isEmpty()) equivalentButtons(message.id)
                            if (!timeOnFollowUps) Box(Modifier.fillMaxWidth(), contentAlignment = if (message.role == "user") Alignment.CenterEnd
                                else Alignment.CenterStart) { MessageMeta(message.created_at) }
                        }
                    }
                    pendingSend?.let { pending -> item(key = "pending:${pending.id}") { PendingSendBubble(pending) } }
                    if (showStatus) item {
                        ChatStatus(action, openAiSetup, vm::sendWithoutPhoto.takeIf { draft.text.isNotBlank() })
                    }
                    if (hasTail) item(key = "chat-latest-anchor") { Spacer(Modifier.height(1.dp)) }
                }
                if (showJumpToLatest(followLatest, hasTail && list.canScrollForward, surfaceFocused)) {
                    JumpToLatestButton(Modifier.align(Alignment.BottomCenter)) { followLatest = true }
                }
            }
            }
            if (choosingFood) ChosenFoodFlow(savedFoods, vm) { choosingFood = false }
            correctingDrink?.let { (row, drink, change) ->
                drinkEditSheet(drink, change, { correctingDrink = null; vm.drinkCorrected(row) },
                    { correctingDrink = null; vm.drinkCorrectionClosed(row) })
            }
            if (addingWater) drinkSheet(chat.id, chat.daily) { addingWater = false }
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
            com.piyushdoorwar.ahaarly.ui.components.OfflineLine(
                Modifier.widthIn(max = ScreenContentWidth).fillMaxWidth().padding(horizontal = AhaarlySpacing.xl))
            val besideComposer = Modifier.widthIn(max = ScreenContentWidth).padding(horizontal = AhaarlySpacing.l)
            ChatDay.noteDay(chat.daily, today)?.let { PastChatNote(it, !action.busy, vm::goToToday, besideComposer) }
            val unsaved by vm.unsavedYesterday.collectAsStateWithLifecycle()
            if (chat.daily == today && content.loaded && content.chatId == chat.id && messages.isEmpty() && pendingSend == null)
                unsaved?.let { card -> UnsavedCardNote(card.day, !action.busy, { vm.openUnsaved(card) }, besideComposer) }
            ChatComposer(
                draft = if (pendingSend?.fromComposer == true) ChatDraft() else draft, enabled = !action.busy, vm = vm, draftId = chat.id,
                modifier = Modifier.keepsMessageAbove().widthIn(max = ScreenContentWidth).padding(horizontal = AhaarlySpacing.l, vertical = AhaarlySpacing.s),
                onBarcode = { barcodeOpen = true }, requestLabelPhoto = labelPhoto,
                barcodeFlowActive = barcodeOpen || barcodeMatch != null || labelPhoto,
                onLabelPhotoRequested = { labelPhoto = false },
                onSelectFood = { choosingFood = true },
                onAddWater = { addingWater = true },
                focusRequester = composerFocus, canStopReply = action.canStopReply,
                creditBalance = creditBalance,
                onViewCredits = openAiSetup,
                textEditable = composerTextEditable(action.busy, action.canStopReply, pendingSend != null),
                change = composerChange.takeIf { pendingSend?.fromComposer != true },
            )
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
    webBarcodeEntry?.let { (entryId, food) ->
        BarcodeAssociationSheet(food.label, onClose = { webBarcodeEntry = null },
            onConfirm = { code, done ->
                vm.attachWebBarcode(entryId, code) { attached ->
                    done(attached)
                    if (attached) webBarcodeEntry = null
                }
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
        val opened = remember(product) { java.time.ZonedDateTime.now() } // NC-19
        PackagedPortion(product, foodDay, today,
            onDismiss = { barcodeMatch = null },
            onCamera = { barcodeMatch = null; labelPhoto = true },
            onReview = { match, amount, date, time, meal, save ->
                val unit = match.food.unit.orEmpty()
                val entry = vm.manualEntry(match.food, match.savedId, date, amount, unit, meal, time, opened)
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
        fromCard = true,
        rows = reviewRows,
        onDismiss = { if (editing == null && editingDrink == null && !editFeedback.busy) reviewing = null },
        onEdit = { openFoodEditor(it) },
        onApprove = {
            val messageId = reviewing
            if (activeBarcodeReview?.needsWebConfirmation == true && activeBarcodeReview.saveFood != null) {
                webContributionReview = true
            } else saveProposal(messageId, reviewRows, reviewDrinks, reviewLinked, activeBarcodeReview?.saveFood) { reviewing = null }
        },
        enabled = !action.busy && !reviewResolved && editing == null && editingDrink == null && selectedEquivalent == null &&
            (reviewOriginals.isEmpty() || targets != null && linked != null),
        drinks = reviewDrinks, hydrationSync = hydrationSync, onEditDrink = { openDrinkEditor(it) },
        fluid = fluidControls,
        editOriginals = reviewOriginals, revisedDrinks = changedDrinks, targetChanged = reviewResolved,
        saving = action.savingLocally, saveError = action.error,
        blockedReason = when {
            action.busy -> "Another action is in progress. Try again when it finishes."
            editing != null || editingDrink != null || selectedEquivalent != null -> "Finish or close the item editor before saving."
            reviewOriginals.isNotEmpty() && (targets == null || linked == null) -> "Checking the original entries. Try again when the check finishes."
            else -> null
        },
        readWithoutAi = thread.firstOrNull { it.id == reviewing }?.let {
            it.isQuickReply() || it.isLocalProposalReply()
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
    addingAmount?.let { food ->
        // DH-35a: the existing drink editor with the volume empty and the item linked (DH-10 validation).
        val blank = remember(food.id) { DrinkEntry(com.piyushdoorwar.ahaarly.core.model.RecordIds.new(), food.date, food.eaten_at,
            food.eaten_at_offset, food.name, false, 1.0, food.id, food.proposal_message_id, DRINK_PROPOSED) }
        DrinkProposalEditor(blank, onDismiss = { addingAmount = null }, emptyVolume = true, canSubmit = !action.busy,
            onSave = { updated -> vm.addFluid(food, updated.volumeMl); addingAmount = null }, onRemove = {})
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
            savedFood = row.takeIf { it.id in selectFoodRows }?.let(::savedFoodOf),
            card = row.takeIf { it.id in selectFoodRows }
                ?.chosenAmount(content.actions.firstOrNull { it.id == chosenAmountId(row.id) }),
            onReviewSave = { edited, changed -> submitProposalEdit(ProposalEditOperation.APPLY) { saved, failed ->
                vm.edit(row, edited, changed, saved, failed)
            } },
        )
    }
}

/** LK-101: keeps a discarded estimate's turn in the thread, even when the reply had no words. */
internal fun ChatMessage.isDiscardedEstimate(): Boolean =
    role == "assistant" && proposal_resolution == "user_discarded"
