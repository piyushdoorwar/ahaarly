package com.piyushdoorwar.ahaarly.ui.foods

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.R
import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import com.piyushdoorwar.ahaarly.core.model.displayAmount
import com.piyushdoorwar.ahaarly.core.model.folded
import com.piyushdoorwar.ahaarly.ui.components.DialogHeader
import com.piyushdoorwar.ahaarly.ui.components.HeaderIcon
import com.piyushdoorwar.ahaarly.ui.components.PrimaryButton
import com.piyushdoorwar.ahaarly.ui.components.ScreenContentWidth
import com.piyushdoorwar.ahaarly.ui.day.ChatComposer
import com.piyushdoorwar.ahaarly.ui.day.ChatMarkdown
import com.piyushdoorwar.ahaarly.ui.day.ChatStatus
import com.piyushdoorwar.ahaarly.ui.day.MessageWithActions
import com.piyushdoorwar.ahaarly.ui.day.PhotoThumbnail
import com.piyushdoorwar.ahaarly.ui.day.PhotoViewer
import com.piyushdoorwar.ahaarly.ui.day.readableMarkdown
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

@Composable
fun MyFoodsScreen(vm: MyFoodsViewModel, onBack: () -> Unit, openChat: (FoodReference?) -> Unit) {
    val foods by vm.foods.collectAsStateWithLifecycle(initialValue = emptyList())
    val colors = LocalAhaarlyColors.current
    var query by rememberSaveable { mutableStateOf("") }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var edit by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val q = folded(query)
    val visible = foods.filter { folded(it.food.label + " " + it.food.aliases.joinToString(" ")).contains(q) }
        .sortedBy { it.food.name?.lowercase() }
    Column(Modifier.fillMaxSize().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        SectionHeader("My Foods", onBack) {
            HeaderIcon(R.drawable.ic_add, "Add food") { openChat(null) }
        }
        LazyColumn(Modifier.fillMaxWidth().widthIn(max = ScreenContentWidth), contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Search saved foods") }, singleLine = true)
                error?.let { Text(it, color = colors.warning) }
            }
            if (visible.isEmpty()) item { Text(if (q.isEmpty()) "No saved foods yet. Tap + to add one." else "No matching foods.", color = colors.muted) }
            items(visible, key = { it.id }) { ref ->
                Surface(Modifier.fillMaxWidth().clickable { selectedId = ref.id }, shape = MaterialTheme.shapes.medium,
                    color = colors.surface, border = BorderStroke(1.dp, colors.border)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(ref.food.label, style = MaterialTheme.typography.titleMedium)
                        Text("${ref.food.serving} · ${displayAmount(ref.food.nutrients.getValue("kcal"))} kcal", color = colors.muted)
                    }
                }
            }
        }
    }
    foods.firstOrNull { it.id == selectedId }?.let { selected ->
        when {
            edit -> MyFoodEditor(selected.food, onDismiss = { edit = false },
                onSave = { vm.store(it, selected.id, { edit = false }, { error = "Couldn't save the food." }) }, title = "Edit saved food")
            deleting -> AlertDialog(onDismissRequest = { deleting = false }, title = { Text("Delete saved food?") },
                text = { Text("${selected.food.label}. Past food log entries keep their saved values.") },
                confirmButton = { TextButton(onClick = {
                    vm.removeFood(selected.id) { removed ->
                        deleting = false
                        if (removed) selectedId = null else error = "Couldn't delete the food."
                    }
                }) { Text("Delete", color = colors.danger) } },
                dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancel") } })
            else -> Dialog(onDismissRequest = { selectedId = null }) {
                Surface(shape = MaterialTheme.shapes.large, color = colors.surface) {
                    Column(Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        DialogHeader("Saved food", onClose = { selectedId = null }) {
                            HeaderIcon(R.drawable.ic_edit, "Edit ${selected.food.label}") { edit = true }
                            HeaderIcon(R.drawable.ic_delete, "Delete ${selected.food.label}", Modifier, tint = colors.danger) {
                                deleting = true
                            }
                        }
                        Column(Modifier.weight(1f, fill = false).heightIn(max = 440.dp).padding(horizontal = 8.dp)
                            .verticalScroll(rememberScrollState())) {
                            FoodLabel(selected.food)
                        }
                        PrimaryButton({ selectedId = null; openChat(selected) }, Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                            Text("Update with AI")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FoodEditorChatScreen(vm: MyFoodsViewModel, onBack: () -> Unit, openAiSetup: () -> Unit) {
    val session by vm.session.collectAsStateWithLifecycle()
    val colors = LocalAhaarlyColors.current
    var review by remember(session.id) { mutableStateOf(false) }
    var discard by remember(session.id) { mutableStateOf(false) }
    var saving by remember(session.id) { mutableStateOf(false) }
    var viewing by remember(session.id) { mutableStateOf<Pair<List<java.io.File>, Int>?>(null) }
    val list = rememberLazyListState()
    val hasStatus = session.action.sending || session.action.error != null || session.awaiting
    val count = session.turns.size + (if (session.hasProposal) 1 else 0) + (if (hasStatus) 1 else 0)
    val follow = !list.canScrollForward

    fun close() {
        if (session.turns.isEmpty() && session.draft.text.isBlank() && session.draft.photos.isEmpty()) {
            vm.end()
            onBack()
        } else discard = true
    }

    BackHandler { close() }
    LaunchedEffect(count, session.action.replyText) {
        if (count > 0 && follow) {
            withFrameNanos { }
            list.scrollToItem(count - 1)
            val layout = list.layoutInfo
            val last = layout.visibleItemsInfo.lastOrNull()
            val remaining = last?.let { it.offset + it.size - layout.viewportEndOffset } ?: 0
            if (remaining > 0) list.scroll { scrollBy(remaining.toFloat()) }
        }
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        SectionHeader(if (session.foodId == null) "Add food" else "Update food", ::close)
        LazyColumn(Modifier.weight(1f).widthIn(max = ScreenContentWidth).fillMaxWidth(), state = list,
            contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            itemsIndexed(session.turns, key = { index, _ -> index }) { _, turn ->
                MessageWithActions(turn.sentAt, if (turn.user) turn.text else readableMarkdown(turn.text), Modifier.fillMaxWidth(),
                    if (turn.user) Alignment.End else Alignment.Start) {
                    turn.photos.chunked(2).forEach { group ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            group.forEach { file -> PhotoThumbnail(file, Modifier.size(96.dp)) { viewing = turn.photos to turn.photos.indexOf(file) } }
                        }
                    }
                    if (turn.text.isNotBlank()) {
                        if (turn.user) Surface(shape = MaterialTheme.shapes.medium, color = colors.primaryTint) {
                            Text(turn.text, Modifier.padding(10.dp))
                        } else ChatMarkdown(turn.text)
                    }
                }
            }
            if (session.hasProposal) item {
                Surface(shape = MaterialTheme.shapes.large, color = colors.surface, border = BorderStroke(1.dp, colors.border)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FoodLabel(session.food)
                        val issues = session.food.issues()
                        if (issues.isNotEmpty()) Text("Check: ${issues.joinToString(", ")}", color = colors.warning)
                        PrimaryButton({ review = true }, enabled = !session.action.busy && !saving) { Text("Review draft") }
                    }
                }
            }
            if (hasStatus) item { ChatStatus(session.action, session.awaiting, openAiSetup) { vm.send(retry = true) } }
            if (count == 0) item {
                Text("Share a label, food photo, or nutrition details.", color = colors.muted)
            }
        }
        ChatComposer(session.draft, !session.action.busy && !session.awaiting && !saving, vm, session.id,
            Modifier.widthIn(max = ScreenContentWidth).padding(horizontal = 16.dp, vertical = 8.dp))
    }
    viewing?.let { (files, start) -> PhotoViewer(files, start) { viewing = null } }
    if (review) MyFoodEditor(session.food, onDismiss = { if (!saving) review = false }, onSave = { food ->
        if (!saving) {
            saving = true
            vm.store(food, session.foodId, { vm.end(); onBack() }, {
                saving = false
                review = false
                vm.showError("Couldn't save the food.")
            })
        }
    })
    if (discard) AlertDialog(onDismissRequest = { discard = false }, title = { Text("Discard this draft?") },
        text = { Text("This clears the temporary conversation and its photos.") },
        confirmButton = { TextButton(onClick = { vm.end(); onBack() }) { Text("Discard") } },
        dismissButton = { TextButton(onClick = { discard = false }) { Text("Keep editing") } })
}

@Composable
internal fun FoodLabel(food: MyFood) {
    val colors = LocalAhaarlyColors.current
    Text(food.label.ifBlank { "New food" }, style = MaterialTheme.typography.titleLarge)
    if (food.serving.isNotBlank()) Text("Per ${food.serving}", color = colors.muted)
    food.equivalent_amount?.let { Text("Reference portion = ${displayAmount(it)} ${food.equivalent_unit.orEmpty()}", color = colors.muted) }
    if (food.aliases.isNotEmpty()) Text("Also called ${food.aliases.joinToString(", ")}", color = colors.muted)
    NutrientCatalog.all.forEach { nutrient ->
        food.nutrients[nutrient.key]?.let { value ->
            HorizontalDivider(Modifier.padding(vertical = 3.dp), color = colors.border)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(nutrient.label, Modifier.weight(1f))
                Text("${displayAmount(value)} ${nutrient.unit.symbol}", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
internal fun SectionHeader(title: String, onBack: () -> Unit, actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().widthIn(max = ScreenContentWidth).padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically) {
        HeaderIcon(R.drawable.ic_back, "Back", onBack)
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        actions()
    }
}
