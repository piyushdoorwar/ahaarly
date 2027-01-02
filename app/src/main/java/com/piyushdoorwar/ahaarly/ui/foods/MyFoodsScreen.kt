package com.piyushdoorwar.ahaarly.ui.foods

import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.LiveRegionMode
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion
import com.piyushdoorwar.ahaarly.ui.components.growOpen
import com.piyushdoorwar.ahaarly.ui.components.appMotionEnabled
import com.piyushdoorwar.ahaarly.ui.components.StateIcon
import com.piyushdoorwar.ahaarly.ui.components.ActivityProgress
import com.piyushdoorwar.ahaarly.core.barcode.CaptureRowState
import com.piyushdoorwar.ahaarly.core.barcode.CaptureRow
import com.piyushdoorwar.ahaarly.core.barcode.CaptureProgress
import com.piyushdoorwar.ahaarly.ui.components.AskDialog
import com.piyushdoorwar.ahaarly.ui.components.keepsMessageAbove
import com.piyushdoorwar.ahaarly.ui.components.growsIntoPage

import com.piyushdoorwar.ahaarly.ui.components.EmptyDrawing
import com.piyushdoorwar.ahaarly.ui.components.pressFeel
import com.piyushdoorwar.ahaarly.ui.components.listRowMotion
import com.piyushdoorwar.ahaarly.ui.components.EmptyState
import com.piyushdoorwar.ahaarly.ui.components.ScreenFade
import com.piyushdoorwar.ahaarly.ui.components.takesFocusBack
import com.piyushdoorwar.ahaarly.ui.components.edgeBounce
import androidx.compose.ui.focus.focusRequester
import com.piyushdoorwar.ahaarly.ui.components.ahaarlyOutlinedFieldColors
import com.piyushdoorwar.ahaarly.ui.components.LocalHeaderIconColor
import com.piyushdoorwar.ahaarly.ui.components.rememberModalFocusOwner
import com.piyushdoorwar.ahaarly.ui.components.FoodLabelInsights
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import com.piyushdoorwar.ahaarly.ui.components.FoodTabSwitch
import com.piyushdoorwar.ahaarly.ui.components.PinnedPageBar
import com.piyushdoorwar.ahaarly.ui.components.ActionSheet
import com.piyushdoorwar.ahaarly.ui.components.ActionSheetRow
import com.piyushdoorwar.ahaarly.ui.components.pageBand
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.piyushdoorwar.ahaarly.ui.components.motionSurfaceFocused
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.core.barcode.CatalogDraftSubmission
import com.piyushdoorwar.ahaarly.core.chat.ChoiceQuestion
import com.piyushdoorwar.ahaarly.core.chat.choiceState
import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.FoodShelf
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.displayAmount
import com.piyushdoorwar.ahaarly.ui.components.FoodInitialTile
import com.piyushdoorwar.ahaarly.ui.components.HeaderIcon
import com.piyushdoorwar.ahaarly.ui.components.PrimaryButton
import com.piyushdoorwar.ahaarly.ui.components.ScreenContentWidth
import com.piyushdoorwar.ahaarly.ui.barcode.BarcodeLookup
import com.piyushdoorwar.ahaarly.ui.barcode.BarcodeNudgeLine
import com.piyushdoorwar.ahaarly.ui.barcode.BarcodeAssociationSheet
import com.piyushdoorwar.ahaarly.core.barcode.BarcodeNudges
import com.piyushdoorwar.ahaarly.core.barcode.CaptureQuestions
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import com.piyushdoorwar.ahaarly.core.model.MyFoodSource
import com.piyushdoorwar.ahaarly.ui.barcode.BarcodeMatch
import com.piyushdoorwar.ahaarly.ui.barcode.catalogNote
import com.piyushdoorwar.ahaarly.ui.day.ChatComposer
import com.piyushdoorwar.ahaarly.ui.day.ChatDraft
import com.piyushdoorwar.ahaarly.ui.day.ProductPhotoSelectionDialog
import com.piyushdoorwar.ahaarly.ui.day.ProductInstructionReference
import com.piyushdoorwar.ahaarly.ui.day.PendingSendBubble
import com.piyushdoorwar.ahaarly.ui.day.ChatMarkdown
import com.piyushdoorwar.ahaarly.ui.day.ChatStatus
import com.piyushdoorwar.ahaarly.ui.day.ChoiceMessage
import com.piyushdoorwar.ahaarly.ui.day.FailedReply
import com.piyushdoorwar.ahaarly.ui.day.MessageWithActions
import com.piyushdoorwar.ahaarly.ui.day.PhotoThumbnail
import com.piyushdoorwar.ahaarly.ui.day.PhotoViewer
import com.piyushdoorwar.ahaarly.ui.day.ReplyReportSheet
import com.piyushdoorwar.ahaarly.ui.day.ReportTarget
import com.piyushdoorwar.ahaarly.ui.day.readableMarkdown
import com.piyushdoorwar.ahaarly.ui.day.rememberMessageEdit
import com.piyushdoorwar.ahaarly.core.chat.reportDraftSummary
import com.piyushdoorwar.ahaarly.core.chat.reportText
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import com.piyushdoorwar.ahaarly.ui.update.UpdateViewModel

@Composable
fun MyFoodsScreen(
    vm: MyFoodsViewModel, updates: UpdateViewModel, onBack: (() -> Unit)?, onFoodLog: () -> Unit, onUnauthorized: (Int, String) -> Unit,
    openChat: (FoodReference?, MyFood?, Boolean, Boolean) -> Unit,
    resumeChat: () -> Unit = {},
    openSeeding: () -> Unit = {},
    creditBalance: Long? = null,
    onViewCredits: (() -> Unit)? = null,
) {
    val foods by vm.foods.collectAsStateWithLifecycle(initialValue = emptyList())
    val catalogReceipts by vm.catalogReceipts.collectAsStateWithLifecycle(initialValue = emptyList())
    val pending by vm.pending.collectAsStateWithLifecycle()
    val recovery by vm.saveRecovery.collectAsStateWithLifecycle()
    val recoveryError by vm.saveRecoveryError.collectAsStateWithLifecycle()
    val storing by vm.storing.collectAsStateWithLifecycle()
    var checkRecovery by remember { mutableStateOf(false) }
    var discardRecovery by remember { mutableStateOf(false) }
    val canSeed by vm.canSeed.collectAsStateWithLifecycle()
    LaunchedEffect(vm) { vm.refreshSeederAccess() }
    val colors = LocalAhaarlyColors.current
    val discoveryAvailable = com.piyushdoorwar.ahaarly.ui.components.LocalShowLabelInsights.current
    var discoveryOpen by remember { mutableStateOf(false) }
    val discoveryOpener = remember { FocusRequester() }
    LaunchedEffect(discoveryAvailable) { if (!discoveryAvailable) discoveryOpen = false }
    var query by rememberSaveable { mutableStateOf("") }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var edit by rememberSaveable { mutableStateOf(false) }
    var addManually by rememberSaveable { mutableStateOf(false) }
    val deletion by vm.deletion.collectAsStateWithLifecycle()
    LaunchedEffect(deletion) {
        val completed = deletion?.takeIf { it.deleted } ?: return@LaunchedEffect
        if (selectedId == completed.id) {
            selectedId = null
            edit = false
        }
        vm.dismissDeletion(completed.id)
    }
    var barcodeOpen by remember { mutableStateOf(false) }
    var attachBarcodeTo by remember { mutableStateOf<FoodReference?>(null) }
    // MF-23: the saved barcode's own sheet, and the food whose barcode is being changed.
    var barcodeOf by remember { mutableStateOf<FoodReference?>(null) }
    var changeBarcodeOf by remember { mutableStateOf<FoodReference?>(null) }
    val barcodeDismissals by vm.barcodeNudgeDismissals.collectAsStateWithLifecycle(initialValue = null)
    var barcodeActions by rememberSaveable { mutableStateOf(false) }
    // LK-100: + offers Describe with AI and Enter manually.
    var addActions by rememberSaveable { mutableStateOf(false) }
    val bandAdd = remember { FocusRequester() }
    val pinnedAdd = remember { FocusRequester() }
    val bandBarcode = remember { FocusRequester() }
    val pinnedBarcode = remember { FocusRequester() }
    val modalFocus = rememberModalFocusOwner()
    var recheck by remember { mutableStateOf<FoodReference?>(null) }
    var match by remember { mutableStateOf<BarcodeMatch?>(null) }
    var matchedSavedId by rememberSaveable { mutableStateOf<String?>(null) }
    var editorAttempt by remember(addManually, selectedId, edit, match) { mutableStateOf(FoodSaveAttempt()) }
    // After process recreation, an old rememberSaveable editor flag may reopen
    // a blank manual form. Surface the durable recovery instead of a fresh save.
    LaunchedEffect(recovery?.operationId) {
        val interrupted = recovery ?: return@LaunchedEffect
        if (!storing && interrupted.operationId != editorAttempt.operationId) {
            addManually = false
            edit = false
            selectedId = null
            match = null
        }
    }
    fun saveEditor(food: MyFood, id: String?, onSaved: () -> Unit) {
        if (storing || editorAttempt.saving) return
        editorAttempt = editorAttempt.begin(food)
        vm.store(food, id, { editorAttempt = FoodSaveAttempt(); onSaved() }, {
            editorAttempt = editorAttempt.failed(it)
        }, operationId = editorAttempt.operationId, original = foods.firstOrNull { it.id == id }?.food)
    }
    val editorBusy = storing || editorAttempt.saving
    val sameFood = remember { SameFoodGate() } // MF-20
    val lastLogged by vm.lastLoggedFoods.collectAsStateWithLifecycle(emptyList())
    val shelf = remember(foods, lastLogged, query) { FoodShelf.arrange(foods, lastLogged, query) } // MF-21
    val selected = foods.firstOrNull { it.id == selectedId }
    // NB-10: back from a food, its row has focus again.
    val pageReturn = com.piyushdoorwar.ahaarly.ui.components.rememberPageReturn()
    ScreenFade(selected?.id) { displayedId, active ->
    val displayed = foods.firstOrNull { it.id == displayedId }
    if (displayed != null) {
    val selected = displayed
    // LK-75: the page grows out of the row that opened it and shrinks back into it on Back.
    Box(Modifier.fillMaxSize().growsIntoPage("food:" + selected.id)) {
    FoodDetailPage(selected, onBack = { selectedId = null }, onEdit = { edit = true },
        onDelete = { vm.requestDeletion(selected) }, onUpdate = { selectedId = null; openChat(selected, null, false, false) },
        barcodeMatch = selected.id == matchedSavedId,
        catalogStatus = catalogReceipts.firstOrNull { it.foodId == selected.id }?.state,
        onShareCatalog = if (vm.canReviewSavedCatalog(selected.food)) ({ vm.shareReviewedSavedFood(selected) }) else null,
        screenActive = active,
        modalActive = edit || barcodeOpen || match != null || attachBarcodeTo != null ||
            barcodeOf != null || changeBarcodeOf != null || deletion != null || storing,
        // LT-12a: a web-found food is shared once it has a barcode, so it can be given one here.
        onAddBarcode = if (selected.food.barcode == null &&
            selected.food.source in setOf(MyFoodSource.LABEL_PHOTO, MyFoodSource.WEB_SEARCH)) {
            { attachBarcodeTo = selected }
        } else null,
        showBarcodeNudge = barcodeDismissals?.let { BarcodeNudges.eligible(selected.food, false, it,
            foods.filterNot { ref -> ref.id == selected.id }.map { ref -> ref.food }) } == true,
        onDismissBarcodeNudge = { BarcodeNudges.key(selected.food)?.let(vm::dismissBarcodeNudge) },
        onRecheck = if (selected.food.barcode != null) {
            { recheck = selected; barcodeOpen = true }
        } else null,
        onBarcode = if (selected.food.barcode != null) ({ barcodeOf = selected }) else null,
    )
    }
    } else if (displayedId == null) Column(Modifier.fillMaxSize().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        val list = rememberLazyListState()
        val actions: @Composable () -> Unit = {
            val band = LocalHeaderIconColor.current != null
            val barcodeOpener = if (band) bandBarcode else pinnedBarcode
            HeaderIcon(AppIcons.packagedFood, "Barcode", Modifier.focusRequester(barcodeOpener)) {
                modalFocus.capture(barcodeOpener, if (band) pinnedBarcode else bandBarcode)
                if (canSeed) barcodeActions = true else barcodeOpen = true
            }
            val addOpener = if (band) bandAdd else pinnedAdd
            HeaderIcon(AppIcons.add, "Add food", Modifier.focusRequester(addOpener)) {
                modalFocus.capture(addOpener, if (band) pinnedAdd else bandAdd)
                addActions = true
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(Modifier.widthIn(max = ScreenContentWidth).fillMaxWidth().edgeBounce(), state = list,
                contentPadding = PaddingValues(start = AhaarlySpacing.l, end = AhaarlySpacing.l, bottom = AhaarlySpacing.xl),
                verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)) {
                pageBand("My Foods", "Find and manage your saved foods", onBack, actions)
                // NV-05: the same switch as on the Food log, with My Foods chosen.
                item(key = "food-switch") { FoodTabSwitch(myFoods = true, onFoodLog = onFoodLog, onMyFoods = {}) }
                item {
                    // LK-90: a Search key that closes the keyboard, and a clear button while it holds text.
                    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
                    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(bottom = AhaarlySpacing.xs),
                        colors = ahaarlyOutlinedFieldColors(), label = { Text("Search saved foods") }, singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { keyboard?.hide() }),
                        trailingIcon = if (query.isNotEmpty()) ({
                            androidx.compose.material3.IconButton(onClick = { query = "" }) {
                                androidx.compose.material3.Icon(painterResource(AppIcons.close), "Clear search")
                            }
                        }) else null)
                    if (discoveryAvailable) TextButton(onClick = { modalFocus.capture(discoveryOpener); discoveryOpen = true },
                        modifier = Modifier.focusRequester(discoveryOpener)) { Text("Discover catalog") }
                }
                // MF-17: a confirmed review may have committed before the app stopped.
                if (recovery != null || recoveryError != null) item {
                    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = colors.surface,
                        border = BorderStroke(1.dp, colors.border)) {
                        Column(Modifier.padding(AhaarlySpacing.m), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
                            Text("Interrupted save", style = MaterialTheme.typography.titleSmall)
                            recovery?.let { Text(it.food.label + " · " + it.food.serving, color = colors.muted) }
                            Text(recoveryError ?: "Check the reviewed save before trying again. A committed catalog receipt is not duplicated.")
                            Row {
                                TextButton(enabled = !storing && recovery != null, onClick = { checkRecovery = true }) { Text("Check save") }
                                TextButton(enabled = !storing, onClick = { discardRecovery = true }) { Text("Discard review", color = colors.danger) }
                            }
                        }
                    }
                }
                // MF-Q11: an unfinished food session from an earlier visit.
                pending?.let { saved ->
                    item {
                        // LK-91: discarding the unfinished food asks first, as the draft page does.
                        var confirmPendingDiscard by remember { mutableStateOf(false) }
                        if (confirmPendingDiscard) AskDialog(onDismissRequest = { confirmPendingDiscard = false },
                            title = { Text("Discard this draft?") },
                            text = { Text("This clears the temporary conversation and its photos.") },
                            confirmButton = { TextButton(onClick = { confirmPendingDiscard = false; vm.discardPending() }) {
                                Text("Discard", color = colors.danger) } },
                            dismissButton = { TextButton(onClick = { confirmPendingDiscard = false }) { Text("Keep") } })
                        Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = colors.surface,
                            border = BorderStroke(1.dp, colors.border)) {
                            Column(Modifier.padding(AhaarlySpacing.m), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
                                Text("Unfinished food", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall)
                                Text(saved.food.name?.takeIf(String::isNotBlank) ?: "A food you were adding with AI",
                                    color = colors.muted)
                                Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.l)) {
                                    TextButton(onClick = { vm.resume(); resumeChat() }) { Text("Resume") }
                                    TextButton(onClick = { confirmPendingDiscard = true }) { Text("Discard", color = colors.danger) }
                                }
                            }
                        }
                    }
                }
                // LK-61: an empty list gets the drawing; a search with no results does not.
                if (shelf.all.isEmpty()) item {
                    if (query.isBlank()) EmptyState(EmptyDrawing.MY_FOODS, "No saved foods yet. Tap + to add one.")
                    else Text(noFoodMatch(query), color = colors.muted)
                }
                if (shelf.recent.isNotEmpty()) {
                    item(key = "recent") { ListGroupTitle("Recent") }
                    items(shelf.recent, key = { "recent:" + it.id }) { ref ->
                        SavedFoodRow(ref.food, Modifier.takesFocusBack("recent:" + ref.id, pageReturn), enabled = !editorBusy,
                            onEdit = { pageReturn.opener = "recent:" + ref.id; selectedId = ref.id; edit = true }, onDelete = { vm.requestDeletion(ref) }) {
                            pageReturn.opener = "recent:" + ref.id; selectedId = ref.id }
                    }
                    item(key = "all") { ListGroupTitle("All foods") }
                }
                items(shelf.all, key = { it.id }) { ref ->
                    Box(listRowMotion().growsIntoPage("food:" + ref.id)) { SavedFoodRow(ref.food, Modifier.takesFocusBack(ref.id, pageReturn), enabled = !editorBusy,
                        onEdit = { pageReturn.opener = ref.id; selectedId = ref.id; edit = true }, onDelete = { vm.requestDeletion(ref) }) {
                        pageReturn.opener = ref.id; selectedId = ref.id } } // LK-69, LK-75
                }
            }
            PinnedPageBar("My Foods", list, onBack, modifier = Modifier.align(Alignment.TopCenter), actions = actions)
        }
    }
    }
    if (checkRecovery && recovery != null) AskDialog(
        onDismissRequest = { if (!storing) checkRecovery = false },
        title = { Text("Check reviewed save?") },
        text = { Text(recovery?.let { it.food.label + " · " + it.food.serving +
            ". Retry uses the original record and does not duplicate a committed catalog receipt." }.orEmpty()) },
        confirmButton = { TextButton(enabled = !storing, onClick = {
            checkRecovery = false
            vm.retryReviewedSave()
        }) { Text("Check and retry") } },
        dismissButton = { TextButton(enabled = !storing, onClick = { checkRecovery = false }) { Text("Cancel") } },
    )
    if (discardRecovery) AskDialog(
        onDismissRequest = { if (!storing) discardRecovery = false },
        title = { Text("Discard interrupted review?") },
        text = { Text("This clears the pending review, not any saved food.") },
        confirmButton = { TextButton(enabled = !storing, onClick = {
            discardRecovery = false
            vm.discardReviewedSave()
        }) { Text("Discard review", color = colors.danger) } },
        dismissButton = { TextButton(enabled = !storing, onClick = { discardRecovery = false }) { Text("Cancel") } },
    )
    if (addManually) MyFoodEditor(MyFood(), title = "Add food manually", busy = editorBusy, onDismiss = { addManually = false },
        saveError = editorAttempt.error, onSave = { food -> sameFood.check(food, null, foods) { saveEditor(food, null) { addManually = false } } })
    selected?.let { selected ->
        when {
            edit && match == null -> MyFoodEditor(
                selected.food, onDismiss = { edit = false },
                onSave = { saveEditor(it, selected.id) { edit = false } },
                title = "Edit saved food", onBarcode = { barcodeOpen = true }, saved = selected.food,
                busy = editorBusy, saveError = editorAttempt.error,
            )
            else -> Unit
        }
    }
    // Keep the dialog independent of the observed row: Room can emit its removal before
    // the delete coroutine returns, and the operation survives activity recreation.
    deletion?.takeUnless { it.deleted }?.let { attempt ->
        AskDialog(
            onDismissRequest = { vm.dismissDeletion(attempt.id) },
            title = { Text("Delete saved food?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                    Text("${attempt.label}. Past food log entries keep their saved values.")
                    if (attempt.deleting) Row(
                        horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        com.piyushdoorwar.ahaarly.ui.components.ActivityProgress(Modifier.size(20.dp))
                        Text("Deleting…")
                    }
                    attempt.error?.let { Text(it, color = colors.danger) }
                }
            },
            confirmButton = { TextButton(enabled = !attempt.deleting, onClick = { vm.confirmDeletion(attempt.id) }) {
                Text(if (attempt.deleting) "Deleting…" else if (attempt.error != null) "Retry" else "Delete",
                    color = if (attempt.deleting) colors.muted else colors.danger)
            } },
            dismissButton = { TextButton(enabled = !attempt.deleting, onClick = { vm.dismissDeletion(attempt.id) }) {
                Text("Cancel")
            } },
        )
    }
    if (addActions) ActionSheet(onDismiss = { addActions = false }, title = "Add food") {
        ActionSheetRow("Describe with AI", detail = "Tell the chat about the food or send a photo", icon = AppIcons.chat) {
            addActions = false
            openChat(null, null, false, false)
        }
        ActionSheetRow("Enter manually", detail = "Type the name and nutrition yourself", icon = AppIcons.edit) {
            addActions = false
            addManually = true
        }
    }
    if (barcodeActions) ActionSheet(onDismiss = { barcodeActions = false }, title = "Barcode") {
        ActionSheetRow("Look up barcode", icon = AppIcons.packagedFood) {
            barcodeActions = false
            barcodeOpen = true
        }
        if (canSeed) ActionSheetRow("Add to catalog", enabled = pending == null, icon = AppIcons.add) {
            barcodeActions = false
            openSeeding()
        }
    }
    attachBarcodeTo?.let { ref ->
        BarcodeAssociationSheet(ref.food.label, onClose = { attachBarcodeTo = null },
            onConfirm = { code, done -> vm.attachSavedBarcode(ref, code) { attached ->
                if (attached) attachBarcodeTo = null
                done(attached)
            } })
    }
    barcodeOf?.let { ref ->
        ActionSheet(onDismiss = { barcodeOf = null }, title = "Barcode ${ref.food.barcode.orEmpty()}") {
            ActionSheetRow("Re-check catalog", icon = AppIcons.refresh) {
                barcodeOf = null
                recheck = ref
                barcodeOpen = true
            }
            ActionSheetRow("Change barcode", icon = AppIcons.packagedFood) { barcodeOf = null; changeBarcodeOf = ref }
            ActionSheetRow("Remove barcode", danger = true, icon = AppIcons.delete) {
                barcodeOf = null
                vm.removeSavedBarcode(ref)
            }
        }
    }
    changeBarcodeOf?.let { ref ->
        BarcodeAssociationSheet(ref.food.label, onClose = { changeBarcodeOf = null },
            onConfirm = { code, done -> vm.changeSavedBarcode(ref, code) { changed ->
                if (changed) changeBarcodeOf = null
                done(changed)
            } }, change = true)
    }
    if (barcodeOpen) BarcodeLookup(
        updates = updates,
        onDismiss = { barcodeOpen = false; recheck = null },
        onMatch = { result ->
            barcodeOpen = false
            if (result.savedId != null && !result.fromCatalog && !result.editManually) {
                edit = false
                selectedId = result.savedId
                matchedSavedId = result.savedId
            } else {
                match = if (edit && selected != null) result.copy(savedId = selected.id) else result
                edit = false
            }
            recheck = null
        },
        onCamera = {},
        onLabelCapture = { code, confirmedMiss ->
            barcodeOpen = false
            val target = recheck ?: selected?.takeIf { edit }
            openChat(target, MyFood(barcode = code), true, confirmedMiss)
            edit = false
            recheck = null
        },
        onUnauthorized = onUnauthorized,
        recheck = recheck,
    )
    var webReview by remember { mutableStateOf<Pair<BarcodeMatch, MyFood>?>(null) }
    var webAttempt by remember(webReview) { mutableStateOf(FoodSaveAttempt()) }
    if (discoveryAvailable && discoveryOpen) CatalogDiscovery(onDismiss = { discoveryOpen = false }, onMatch = { result ->
        discoveryOpen = false
        val saved = foods.firstOrNull { it.food.barcode == result.food.barcode }
        match = result.copy(savedId = saved?.id)
    })
    modalFocus.RestoreWhenClosed(discoveryOpen || addActions || barcodeActions || barcodeOpen || match != null || webReview != null || addManually || storing)
    match?.let { result ->
        if (webReview == null) MyFoodEditor(result.food, busy = editorBusy, saveError = editorAttempt.error,
            onDismiss = { match = null }, onSave = { food ->
            sameFood.check(food, result.savedId, foods) {
                if (result.webResult && food.source == com.piyushdoorwar.ahaarly.core.model.MyFoodSource.WEB_SEARCH)
                    webReview = result to food
                else saveEditor(food, result.savedId) { match = null }
            }
        }, catalogNote = result.catalogNote(), printedInsightServing = result.printedServing,
            catalogInsightContext = result.fromCatalog, catalogInsights = result.nutritionInsights,
            onBarcode = { match = null; barcodeOpen = true },
            onEstimate = { match = null; openChat(selected?.takeIf { it.id == result.savedId }, result.food, true, false) },
            saved = foods.firstOrNull { it.id == result.savedId }?.food)
    }
    SameFoodQuestions(sameFood, editorBusy, editorAttempt.error) { food, saved ->
        saveEditor(food, saved.id) { sameFood.updating = null; addManually = false; match = null }
    }
    webReview?.let { (result, food) ->
        com.piyushdoorwar.ahaarly.ui.barcode.WebContributionReview(food,
            onBack = {
                if (!webAttempt.saving && !storing) {
                    // The editor was removed while consent was visible; restore its reviewed values.
                    match = reviewedWebMatch(result, food)
                    webReview = null
                }
            }, busy = webAttempt.saving || storing, saveError = webAttempt.error, onSave = { draft ->
                if (!webAttempt.saving && !storing) {
                    webAttempt = webAttempt.begin(food)
                    vm.store(food, result.savedId, { webReview = null; match = null },
                        { webAttempt = webAttempt.failed(it) }, catalogDraft = draft,
                        operationId = webAttempt.operationId, original = foods.firstOrNull { it.id == result.savedId }?.food)
                }
            })
    }
}

/** MF-21 */
@Composable
internal fun ListGroupTitle(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = LocalAhaarlyColors.current.muted)

/** UC-32: tile, name, detail, then the figure and the three-dot button, as on every list; a long press opens the same sheet. */
@Composable
private fun SavedFoodRow(food: MyFood, modifier: Modifier = Modifier, enabled: Boolean, onEdit: () -> Unit, onDelete: () -> Unit, onClick: () -> Unit) {
    val colors = LocalAhaarlyColors.current
    val type = MaterialTheme.typography
    val product = listOfNotNull(food.brand, food.size).filter(String::isNotBlank).joinToString(", ")
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    var options by remember { mutableStateOf(false) }
    Surface(modifier = modifier.fillMaxWidth().heightIn(min = 48.dp).pressFeel(interaction), // LK-64
        shape = MaterialTheme.shapes.medium, color = colors.surface, border = BorderStroke(1.dp, colors.border)) {
        Row(Modifier.combinedClickable(interactionSource = interaction, indication = androidx.compose.material3.ripple(), role = Role.Button,
            onLongClickLabel = "Show food options", onLongClick = { options = true }, onClick = onClick)
            .padding(start = AhaarlySpacing.m, top = AhaarlySpacing.xs, bottom = AhaarlySpacing.xs), horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.m),
            verticalAlignment = Alignment.CenterVertically) {
            FoodInitialTile(food.name.orEmpty())
            Column(Modifier.weight(1f).padding(vertical = AhaarlySpacing.s), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xxs)) {
                Text(food.name.orEmpty(), style = type.titleMedium, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                if (product.isNotEmpty()) Text(product, style = type.labelMedium, color = colors.muted)
                // BK-20, BK-21: a food that fails today's save rules is shown, not hidden or deleted.
                val missing = food.issues()
                if (missing.isNotEmpty()) Text("Needs review: ${missing.joinToString(", ")}", style = type.labelMedium,
                    color = colors.warning)
            }
            FoodLabelInsights(food, compact = true)
            Column(Modifier.widthIn(max = 112.dp), horizontalAlignment = Alignment.End) {
                food.nutrients["kcal"]?.let {
                    Text("${displayAmount(it, "kcal")} kcal", style = type.labelLarge.copy(fontFeatureSettings = "tnum"),
                        textAlign = TextAlign.End)
                }
                if (food.serving.isNotBlank()) Text(food.serving, style = type.labelMedium,
                    color = colors.muted, textAlign = TextAlign.End)
            }
            com.piyushdoorwar.ahaarly.ui.components.HeaderIcon(AppIcons.more, "Options for ${food.name.orEmpty()}", Modifier, enabled = enabled) { options = true }
        }
    }
    if (options) ActionSheet(onDismiss = { options = false }, title = food.name.orEmpty()) {
        ActionSheetRow("Edit", icon = AppIcons.edit, enabled = enabled) { options = false; onEdit() }
        ActionSheetRow("Delete", icon = AppIcons.delete, danger = true, enabled = enabled) { options = false; onDelete() }
    }
}

@Composable
fun FoodEditorChatScreen(
    vm: MyFoodsViewModel, onBack: () -> Unit, openAiSetup: () -> Unit,
    onSeedSubmitted: (alreadyListed: Boolean) -> Unit = {},
    creditBalance: Long? = null,
    onViewCredits: (() -> Unit)? = null,
) {
    val session by vm.session.collectAsStateWithLifecycle()
    val pending by vm.pending.collectAsStateWithLifecycle()
    LaunchedEffect(pending?.id) {
        if (pending?.loggedSeed != null && session.turns.isEmpty()) vm.resume()
    }
    val composerFocus = remember(session.id) { FocusRequester() }
    val editTurn = rememberMessageEdit(session.id, session.draft, composerFocus, vm::editTurn)
    val keyboard = LocalSoftwareKeyboardController.current
    val foods by vm.foods.collectAsStateWithLifecycle(initialValue = emptyList())
    val saved = foods.firstOrNull { it.id == session.foodId }?.food
    val colors = LocalAhaarlyColors.current
    var review by remember(session.id) { mutableStateOf(false) }
    val captureComplete = session.captureMode && session.hasProposal && CaptureQuestions.complete(session.food) &&
        (!session.recheckCapture || session.turns.isNotEmpty())
    LaunchedEffect(session.id, captureComplete) {
        if (captureComplete && !session.action.busy) review = true
    }
    var discard by remember(session.id) { mutableStateOf(false) }
    var saveAttempt by remember(session.id) { mutableStateOf(FoodSaveAttempt()) }
    val storing by vm.storing.collectAsStateWithLifecycle()
    val saving = saveAttempt.saving || storing
    var sharing by remember(session.id) { mutableStateOf<Pair<MyFood, CatalogDraftReview>?>(null) }
    var reviewedFood by remember(session.id) { mutableStateOf<MyFood?>(null) }
    val reviewOpener = remember(session.id) { FocusRequester() }
    val reviewFocus = rememberModalFocusOwner()
    reviewFocus.RestoreWhenClosed(review || sharing != null || saving)
    var submittingSeed by remember(session.id) { mutableStateOf(false) }
    var savingConsent by remember(session.id) { mutableStateOf(false) }
    var reporting by remember(session.id) { mutableStateOf<ReportTarget?>(null) }
    var expandedReport by rememberSaveable(session.id) { mutableStateOf<String?>(null) }
    var attachDraftBarcode by remember(session.id) { mutableStateOf<MyFood?>(null) }
    val draftBarcodeOpener = remember(session.id) { FocusRequester() }
    val draftBarcodeFocus = rememberModalFocusOwner()
    draftBarcodeFocus.RestoreWhenClosed(attachDraftBarcode != null || review || sharing != null,
        preferFallback = session.food.barcode != null)
    val barcodeDismissals by vm.barcodeNudgeDismissals.collectAsStateWithLifecycle(initialValue = null)

    val sameFood = remember(session.id) { SameFoodGate() } // MF-20
    fun saveFood(food: MyFood, draft: CatalogDraftSubmission? = null, turnOffSharing: Boolean = false, instead: FoodReference? = null) {
        if (savingConsent) return
        if (sharing != null) {
            savingConsent = true
            saveAttempt = saveAttempt.begin(food)
        }
        vm.store(food, instead?.id ?: session.foodId, { onBack() }, {
            // The consent dialog (if present) and the reviewed input remain retryable.
            savingConsent = false
            saveAttempt = saveAttempt.failed(it)
        }, sourceAction = session.loggedSeed?.actionId, catalogDraft = draft, turnOffSharing = turnOffSharing,
            operationId = session.id, sessionId = session.id, original = instead?.food ?: saved)
    }

    var viewing by remember(session.id) { mutableStateOf<Pair<List<java.io.File>, Int>?>(null) }
    val list = rememberLazyListState()
    val hasStatus = session.action.sending || session.action.error != null
    // LR-14: the first reply and its draft wait for the second look.
    val lookingAgain = session.action.secondLook
    val turns = session.turns.filter { !it.hidden || it.unanswered && session.action.turnId != it.id }
        .let { shown -> if (lookingAgain && shown.lastOrNull()?.user == false) shown.dropLast(1) else shown }
    val showDraft = session.hasProposal && !lookingAgain
    val proposalReports = remember(session.turns) {
        session.turns.filter { !it.user && !it.hidden }
            .mapNotNull { turn -> reportDraftSummary(turn.blocks)?.let { turn.id to it } }.toMap()
    }
    val activeDraftTurn = turns.lastOrNull { it.id in proposalReports }
    val showLabelGuidance = (session.captureMode || session.action.capture != null) && !showDraft
    val pendingSend = session.action.pendingSend?.takeIf { it.visibleIn(session.id, turns.map(FoodTurn::id)) }
    val count = turns.size + listOf(showDraft, hasStatus, showLabelGuidance, pendingSend != null).count { it }
    val follow = !list.canScrollForward

    val messages = com.piyushdoorwar.ahaarly.ui.components.LocalMessages.current
    fun close() {
        if (saving || submittingSeed || savingConsent) { messages?.show(com.piyushdoorwar.ahaarly.ui.components.WAIT_FOR_SAVE); return }
        if (session.turns.isEmpty() && session.draft.text.isBlank() && session.draft.allPhotos.isEmpty() &&
            session.catalogBarcode == null) {
            vm.end()
            onBack()
        } else discard = true
    }

    com.piyushdoorwar.ahaarly.ui.components.PageBackHandler { close() }
    val surfaceFocused = motionSurfaceFocused()
    LaunchedEffect(count, session.action.replyText, surfaceFocused) {
        if (surfaceFocused && count > 0 && follow) {
            withFrameNanos { }
            list.scrollToItem(count - 1)
            val layout = list.layoutInfo
            val last = layout.visibleItemsInfo.lastOrNull()
            val remaining = last?.let { it.offset + it.size - layout.viewportEndOffset } ?: 0
            if (remaining > 0) list.scroll { scrollBy(remaining.toFloat()) }
        }
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        SectionHeader(when {
            session.seeding -> "Add catalog product"
            session.foodId == null -> "Add food"
            else -> "Update food"
        }, ::close)
        LazyColumn(Modifier.weight(1f).widthIn(max = ScreenContentWidth).fillMaxWidth().edgeBounce(), state = list,
            contentPadding = PaddingValues(AhaarlySpacing.l), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)) {
            itemsIndexed(turns, key = { _, turn -> turn.id }) { index, turn ->
                Column turnContent@ {
                    if (turn.reported && expandedReport != turn.id) {
                        Text("You reported this reply", color = colors.muted)
                        TextButton(onClick = { expandedReport = turn.id }) { Text("Show") }
                        return@turnContent
                    }
                    if (turn.reported) TextButton(onClick = { expandedReport = null }) { Text("Hide reported reply") }
                    val asked = if (turn.user) null else remember(turn.blocks) { ChoiceQuestion.fromBlocks(turn.blocks) }
                    val report = if (!turn.user && !turn.hidden && !turn.reported) {
                        val text = reportText(readableMarkdown(turn.text), asked?.question?.readableText(),
                            listOfNotNull(proposalReports[turn.id]), emptyList())
                        if (text.isBlank()) null else ({ reporting = ReportTarget(turn.id, text, turn.aiModel, turn.promptVersion) })
                    } else null
                    if (asked != null) {
                        val later = turns.asSequence().drop(index + 1).filter(FoodTurn::user).map(FoodTurn::blocks)
                        ChoiceMessage(turn.sentAt, turn.text, asked, choiceState(later, asked.toolId),
                            enabled = !session.action.busy && !saving,
                            onOther = { composerFocus.requestFocus(); keyboard?.show() },
                            onSend = { _, values -> vm.answerChoice(asked.toolId, values) }, onReport = report)
                    } else if (!turn.hidden) {
                        MessageWithActions(turn.sentAt, if (turn.user) turn.text else readableMarkdown(turn.text), Modifier.fillMaxWidth(),
                            if (turn.user) Alignment.End else Alignment.Start, onReport = report,
                            onEdit = if (turn.user && !session.action.busy && !saving && (turn.text.isNotBlank() || turn.photos.any { it.isFile }))
                                ({ editTurn(turn.id) }) else null) {
                            turn.photos.chunked(2).forEach { group ->
                                Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                                    group.forEach { file -> PhotoThumbnail(file, Modifier.size(96.dp)) { viewing = turn.photos to turn.photos.indexOf(file) } }
                                }
                            }
                            if (turn.text.isNotBlank()) {
                                if (turn.user) Surface(shape = MaterialTheme.shapes.medium, color = colors.primaryTint) {
                                    Text(turn.text, Modifier.padding(AhaarlySpacing.m))
                                } else ChatMarkdown(turn.text)
                            }
                        }
                    }
                    if (turn.unanswered && session.action.turnId != turn.id) {
                        FailedReply(turn.replyFailure, !session.action.busy && !saving, openAiSetup,
                            onRetry = { vm.retryReply(turn.id) }, onDiscard = { vm.discardReply(turn.id) },
                            onEdit = { editTurn(turn.id) }, detail = turn.failureDetail, stoppedText = turn.stoppedText)
                    }
                }
            }
            if (showDraft) item {
                val turn = activeDraftTurn
                if (turn?.reported == true && expandedReport != turn.id) return@item
                val report: (() -> Unit)? = turn?.takeUnless(FoodTurn::reported)?.let {
                    val text = reportText(readableMarkdown(it.text), null, listOfNotNull(proposalReports[it.id]), emptyList())
                    ({ reporting = ReportTarget(it.id, text, it.aiModel, it.promptVersion) })
                }
                MessageWithActions(turn?.sentAt ?: 0L, null, Modifier.fillMaxWidth(), showTime = false, onReport = report) {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)) {
                        Text(session.food.label.ifBlank { "New food" }, style = MaterialTheme.typography.titleLarge)
                        if (session.labelReader == "ocr_rules") Text("Read from label", color = colors.muted)
                        FoodLabelInsights(session.food, capture = session.captureMode)
                        NutritionFactsLabel(session.food)
                        FoodChangeSummary(saved, session.food)
                        if (!session.seeding && barcodeDismissals?.let { BarcodeNudges.eligible(session.food, false, it,
                            foods.filterNot { ref -> ref.id == session.foodId }.map { ref -> ref.food }) } == true) {
                            BarcodeNudgeLine("Scan barcode", !session.action.busy && !saving && !review,
                                onScan = { draftBarcodeFocus.capture(draftBarcodeOpener, reviewOpener); attachDraftBarcode = session.food },
                                onDismiss = { BarcodeNudges.key(session.food)?.let(vm::dismissBarcodeNudge) },
                                scanModifier = Modifier.focusRequester(draftBarcodeOpener))
                        }
                        if (session.captureMode) CaptureGapCard(session, enabled = !session.action.busy && !saving && !review,
                            onAnswer = { key, value -> vm.answerCaptureGap(key, value) }, onPhoto = vm::requestCapturePhoto)
                        if (session.recheckCapture && CaptureQuestions.complete(session.food) &&
                            session.catalogLabelPhoto == null && session.turns.isEmpty()) {
                            Text("Your saved product is intact. Photograph the label to check it, or return to My Foods.", color = colors.muted)
                            TextButton(enabled = !session.action.busy && !saving, onClick = vm::retakeLabelPhoto) { Text("Photograph the label") }
                        }
                        val issues = session.food.issues()
                        if (issues.isNotEmpty() && !session.captureMode) Text("Check: ${issues.joinToString(", ")}", color = colors.warning)
                        PrimaryButton({ reviewFocus.capture(reviewOpener); review = true },
                            Modifier.focusRequester(reviewOpener).fillMaxWidth(), enabled = !session.action.busy && !saving) {
                            Text("Review draft")
                        }
                    }
                }
            }
            pendingSend?.let { pending -> item(key = "pending:${pending.id}") { PendingSendBubble(pending) } }
            if (showLabelGuidance) item(key = "capture-checklist") {
                val working = session.action.capture != null
                Column(Modifier.growOpen(working)) {
                    // LR-18: while rows are looking, the barcode row itself says that the code is there.
                    if (session.catalogBarcode != null && !working) Text(if (session.catalogMiss) "Barcode captured. Not in Ahaarly yet." else "Barcode captured.",
                        color = colors.muted)
                    CaptureGapCard(session, enabled = !session.action.busy && !saving, onAnswer = { key, value ->
                        vm.answerCaptureGap(key, value)
                    }, onPhoto = vm::requestCapturePhoto)
                }
            }
            if (hasStatus) item { ChatStatus(session.action, openAiSetup, vm::sendWithoutPhoto.takeIf { session.draft.text.isNotBlank() }) }
            if (count == 0) item {
                Text(session.loggedSeed?.let { "Using ${it.eaten.label} from your log." }
                    ?: "Share a label, food photo, or nutrition details. A barcode is optional.", color = colors.muted)
            }
        }
        if (!session.seeding && !session.hasProposal) TextButton(enabled = !session.action.busy && !saving,
            onClick = { review = true }) { Text("Enter food details manually") }
        val captureSelection by vm.capturePhotoSelection.collectAsStateWithLifecycle()
        captureSelection?.takeIf { it.sessionId == session.id && it.draft == session.draft && !session.action.busy }?.let { selection ->
            ProductPhotoSelectionDialog(selection.draft, selection.choices, vm::dismissCapturePhotoSelection) { indices ->
                vm.selectCapturePhotos(selection, indices)
            }
        }
        if (session.draft.referenceText.isNotBlank()) ProductInstructionReference(session.draft.referenceText)
        if (session.draft.remainingPhotos.isNotEmpty()) Text(
            "${session.draft.remainingPhotos.size} photos kept for the next independent product",
            modifier = Modifier.padding(horizontal = AhaarlySpacing.l), style = MaterialTheme.typography.bodySmall)
        com.piyushdoorwar.ahaarly.ui.components.OfflineLine(
            Modifier.widthIn(max = ScreenContentWidth).fillMaxWidth().padding(horizontal = AhaarlySpacing.xl))
        ChatComposer(if (pendingSend?.fromComposer == true) ChatDraft() else session.draft, !session.action.busy && !saving, vm, session.id,
            Modifier.keepsMessageAbove().widthIn(max = ScreenContentWidth).padding(horizontal = AhaarlySpacing.l, vertical = AhaarlySpacing.s),
            requestLabelPhoto = session.labelPhotoRequested, onLabelPhotoRequested = vm::clearLabelPhotoRequest,
            focusRequester = composerFocus, canStopReply = session.action.canStopReply && !saving,
            creditBalance = creditBalance, onViewCredits = onViewCredits)
    }
    attachDraftBarcode?.let { expected ->
        BarcodeAssociationSheet(expected.label, onClose = { attachDraftBarcode = null },
            onConfirm = { code, done -> vm.attachDraftBarcode(expected, code) { attached ->
                if (attached) attachDraftBarcode = null
                done(attached)
            } })
    }
    viewing?.let { (files, start) -> PhotoViewer(files, start) { viewing = null } }
    reporting?.let { target ->
        ReplyReportSheet(target, vm.reportAppVersion, onDismiss = { reporting = null },
            submit = { vm.submitReport(target.messageId, it) })
    }
    if (review && sharing == null) MyFoodEditor(reviewedFood ?: session.food, onDismiss = {
        if (!saving) {
            review = false
            reviewedFood = null
            saveAttempt = FoodSaveAttempt()
        }
    }, onSave = { food ->
        if (!saving) sameFood.check(food, session.foodId, foods) {
            saveAttempt = saveAttempt.begin(food)
            vm.reviewCatalogSubmission(food) { draft ->
                when {
                    draft == null -> saveFood(food)
                    draft is CatalogDraftReview.Ready && !session.seeding -> saveFood(food, draft.draft)
                    else -> {
                        // Reopening after a seeding or label-check dialog restores the exact reviewed values.
                        reviewedFood = food
                        sharing = food to draft
                    }
                }
            }
        }
    }, saved = saved, loggedSeed = session.loggedSeed, reviewingCapture = !session.captureMode,
        captureDetails = session.captureMode, busy = saving, saveError = saveAttempt.error,
        showSaveErrorOnOpen = true)
    SameFoodQuestions(sameFood, saving, saveAttempt.error) { food, saved ->
        if (!saving) {
            saveAttempt = saveAttempt.begin(food)
            saveFood(food, instead = saved)
        }
    }
    sharing?.let { (food, result) ->
        val consentBusy = submittingSeed || savingConsent || storing || session.action.busy
        fun returnToReview() {
            if (submittingSeed || savingConsent || storing || session.action.busy) return
            sharing = null
            saveAttempt = saveAttempt.returnedToReview()
        }
        AskDialog(
            onDismissRequest = ::returnToReview,
            title = { Text(when {
                result !is CatalogDraftReview.Ready -> "Check the label before sharing"
                session.seeding -> "Submit this product for review?"
                else -> "Share new products with Ahaarly?"
            }) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                    when (result) {
                        is CatalogDraftReview.Ready -> {
                            Text("Share if the product details and nutrition values match the photographed label.")
                            if (session.seeding) session.action.error?.let { Text(it, color = colors.warning) }
                        }
                        is CatalogDraftReview.Blocked -> Text(result.message)
                    }
                    if (savingConsent) Text("Saving…")
                    if (!consentBusy) saveAttempt.error?.let { Text(it, color = colors.danger) }
                }
            },
            confirmButton = {
                if (result is CatalogDraftReview.Ready) TextButton(enabled = !consentBusy, onClick = {
                    if (submittingSeed || savingConsent || storing || session.action.busy) return@TextButton
                    if (session.seeding) {
                        submittingSeed = true
                        vm.submitSeed(result.draft, onComplete = { alreadyListed ->
                            vm.end()
                            onSeedSubmitted(alreadyListed)
                        }, onFailure = { submittingSeed = false })
                    } else saveFood(food, result.draft)
                }) {
                    Text(when {
                        submittingSeed -> "Submitting…"
                        savingConsent -> "Saving…"
                        session.seeding -> "Submit draft"
                        // LK-97: the action names what it does.
                        else -> "Save and share"
                    })
                } else if (result is CatalogDraftReview.Blocked && result.retake) TextButton(enabled = !consentBusy, onClick = {
                    returnToReview()
                    review = false
                    reviewedFood = null
                    saveAttempt = FoodSaveAttempt()
                    vm.retakeLabelPhoto()
                }) { Text("Retake photo") }
                else TextButton(enabled = !consentBusy, onClick = ::returnToReview) { Text("Edit details") }
            },
            dismissButton = {
                if (session.seeding) TextButton(onClick = ::returnToReview, enabled = !consentBusy) { Text("Back to review") }
                else TextButton(enabled = !consentBusy, onClick = { saveFood(food) }) { Text("Save to My Foods only") }
            },
        )
    }
    if (discard) AskDialog(onDismissRequest = { discard = false }, title = { Text("Discard this draft?") },
        text = { Text("This clears the temporary conversation and its photos.") },
        confirmButton = { TextButton(onClick = { vm.end(discarded = true); onBack() }) { Text("Discard", color = colors.danger) } },
        dismissButton = { TextButton(onClick = { discard = false }) { Text("Keep editing") } })
}

/** LK-94: a search with no match says what to do next. */
internal fun noFoodMatch(query: String): String = "No saved food matches \u201c${query.trim()}\u201d. Tap + to add it."

@Composable
internal fun SectionHeader(title: String, onBack: () -> Unit, subtitle: String? = null, actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().widthIn(max = ScreenContentWidth).padding(horizontal = AhaarlySpacing.m, vertical = AhaarlySpacing.xs),
        verticalAlignment = Alignment.CenterVertically) {
        HeaderIcon(AppIcons.back, "Back", onBack)
        Column(Modifier.weight(1f)) {
            // LK-85: the page title is a heading; an empty title is not drawn or read.
            if (title.isNotEmpty()) Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = LocalAhaarlyColors.current.muted)
        }
        actions()
    }
}


/** PK-14: one question, with a checklist derived from the current capture. */
/** LR-18: rows found together are checked one after another, in row order, with the usual icon change (LK-16). */
@Composable
private fun CaptureChecklist(sessionId: String, rows: Map<CaptureRow, CaptureRowState>, working: Boolean) {
    val colors = LocalAhaarlyColors.current
    val motion = appMotionEnabled()
    val found = rows.filterValues { it == CaptureRowState.FOUND }.keys
    var shown by remember(sessionId) { mutableStateOf(found) }
    var news by remember(sessionId) { mutableStateOf("") }
    LaunchedEffect(found, motion) {
        val added = CaptureProgress.newlyFound(shown, rows)
        shown = shown intersect found
        CaptureProgress.announcement(added)?.let { news = it }
        added.forEachIndexed { index, row ->
            if (motion && index > 0) kotlinx.coroutines.delay(AhaarlyMotion.SMALL.toLong())
            shown = shown + row
        }
    }
    rows.forEach { (row, actual) ->
        val state = if (actual == CaptureRowState.FOUND && motion && row !in shown && working) CaptureRowState.LOOKING else actual
        Row(Modifier.clearAndSetSemantics { contentDescription = "${row.label}, ${actual.spoken}" },
            horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
            StateIcon(state, Modifier.size(18.dp)) { icon ->
                if (icon == CaptureRowState.LOOKING) ActivityProgress(Modifier.size(18.dp), colors.muted)
                else Icon(painterResource(if (icon == CaptureRowState.FOUND) AppIcons.statusDone else AppIcons.statusWaiting),
                    contentDescription = null, modifier = Modifier.size(18.dp), tint = colors.muted)
            }
            Text(row.label, style = MaterialTheme.typography.bodySmall)
        }
    }
    if (news.isNotEmpty()) Box(Modifier.size(1.dp).semantics {
        contentDescription = news
        liveRegion = LiveRegionMode.Polite
    })
}

@Composable
private fun CaptureGapCard(session: FoodSession, enabled: Boolean,
    onAnswer: (String, String) -> Boolean, onPhoto: (String) -> Unit) {
    val colors = LocalAhaarlyColors.current
    val gaps = CaptureQuestions.gaps(session.food)
    val work = session.action.capture
    val rows = CaptureProgress.rows(session.food, work, session.turns.lastOrNull { it.unanswered }?.phoneRead.orEmpty())
    Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
        CaptureChecklist(session.id, rows, working = work != null)
        val gap = gaps.firstOrNull { it.key != "barcode" }
        if (!CaptureProgress.asksQuestion(work)) Unit
        else if (gap != null && session.draft.photos.isEmpty() && session.turns.none { it.unanswered }) {
            var answer by remember(session.id, gap.key) { mutableStateOf("") }
            var invalid by remember(session.id, gap.key) { mutableStateOf(false) }
            Text(gap.question, style = MaterialTheme.typography.bodyMedium)
            if (gap.key == "basis") {
                if (CaptureQuestions.canChooseBasis(session.food)) Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                    TextButton(enabled = enabled, onClick = { onAnswer(gap.key, "g") }) { Text("Per 100 g") }
                    TextButton(enabled = enabled, onClick = { onAnswer(gap.key, "ml") }) { Text("Per 100 mL") }
                }
            } else {
                OutlinedTextField(answer, { answer = it; invalid = false }, Modifier.fillMaxWidth(),
                    colors = ahaarlyOutlinedFieldColors(), label = { Text(gap.label) }, singleLine = true, enabled = enabled, isError = invalid)
                TextButton(enabled = enabled && answer.isNotBlank(), onClick = {
                    if (onAnswer(gap.key, answer)) { answer = ""; invalid = false } else invalid = true
                }) { Text("Add detail") }
                if (invalid) Text("Check the value and try again.", color = colors.warning)
            }
            gap.photo?.let { label -> TextButton(enabled = enabled, onClick = { onPhoto(gap.key) }) { Text(label) } }
        } else if (gap != null && session.draft.photos.isNotEmpty()) {
            Text("Send the attached photo to fill the missing details.", color = colors.muted)
        }
    }
}
