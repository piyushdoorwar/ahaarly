package com.piyushdoorwar.ahaarly.ui.day

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.foundation.layout.FlowRow
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.core.chat.ActionDetails
import com.piyushdoorwar.ahaarly.data.db.ChatActionRow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.core.model.displayAmount
import com.piyushdoorwar.ahaarly.data.db.DRINK_DELETING
import com.piyushdoorwar.ahaarly.data.db.DrinkEntry
import com.piyushdoorwar.ahaarly.data.db.FoodEntry
import com.piyushdoorwar.ahaarly.data.db.isLogged
import com.piyushdoorwar.ahaarly.data.db.summary
import com.piyushdoorwar.ahaarly.ui.components.ActivityStatus
import com.piyushdoorwar.ahaarly.ui.components.ActivityStatusLine
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

@Composable
internal fun ChatActionCard(
    row: ChatActionRow, vm: DayViewModel, latest: Boolean, busy: Boolean,
    onOpenFoodEditor: (String, String?) -> Unit,
    cardFood: com.piyushdoorwar.ahaarly.core.model.FoodReference? = null,
    followUpsEnabled: Boolean = !busy,
    onLogPortion: (String) -> Unit = {},
    onEditFood: (com.piyushdoorwar.ahaarly.core.model.FoodReference) -> Unit = {},
    onChangeEntry: (com.piyushdoorwar.ahaarly.core.chat.EntryTarget) -> Unit = {},
    onRepeatEntry: (String) -> Unit = {},
    onOpenScreen: (ActionDetails) -> Unit = {},
) {
    val details = remember(row.payload) { Json.decodeFromString<ActionDetails>(row.payload) }
    if (row.type == "show_food") {
        SavedFoodInfoCard(details.savedFood, cardFood, followUpsEnabled, onLogPortion, onEditFood)
        return
    }
    val colors = LocalAhaarlyColors.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalContext.current.getSystemService(ClipboardManager::class.java)
    var choose by remember(row.id) { mutableStateOf(false) }
    var review by remember(row.id) { mutableStateOf<FoodEntry?>(null) }
    var issue by remember(row.id) { mutableStateOf<String?>(null) }

    val copy = row.type.startsWith("copy_")
    val canReview = row.type in setOf("save_food", "suggest_food", "delete_entry")
    val open = row.state in setOf("ready", "offered")

    suspend fun handleCopy(id: String? = null) {
        val text = vm.claimCopy(row, id)
        if (text != null) clipboard.setPrimaryClip(ClipData.newPlainText("Ahaarly",
            if (row.type == "copy_message") readableMarkdown(text) else text))
        else issue = "This item is unavailable to copy."
    }

    suspend fun select(id: String) {
        if (details.targets.none { it.id == id }) return
        if (copy) handleCopy(id)
        else {
            val entry = vm.entry(id)
            val available = entry?.takeIf {
                it.isLogged() || (row.type == "save_food" && it.status == "proposed") ||
                    (row.type == "delete_entry" && it.status == "pending_delete")
            }
            if (available == null) issue = "This item is no longer available."
            else if (row.type in setOf("save_food", "suggest_food")) onOpenFoodEditor(available.id, row.id)
            else review = available
        }
    }

    suspend fun openReview() {
        val only = details.targets.singleOrNull()
        if (copy && details.text != null) handleCopy()
        else if (only != null) select(only.id)
        else if (details.targets.isNotEmpty()) choose = true
    }

    LaunchedEffect(row.id, latest) {
        if (!latest || row.state != "ready") return@LaunchedEffect
        val automaticCopy = copy && details.explicitCopy && (details.text != null || details.targets.size == 1)
        if (automaticCopy) openReview()
        else if (canReview && vm.offerAction(row)) openReview()
        else if (row.type == "show_log") vm.markLogShown(row)
        else if (row.type == "open_screen") {
            vm.markLogShown(row)
            onOpenScreen(details)
        }
    }

    val savesFood = row.type in setOf("save_food", "suggest_food")
    val title = when {
        savesFood && row.state == "confirmed" -> "Saved to My Foods"
        savesFood && open -> "Save to My Foods?"
        row.type == "delete_entry" && row.state == "confirmed" -> "Removed from ${details.targets.singleOrNull()?.meal ?: "Food log"}"
        copy && row.state == "confirmed" -> "Copied"
        else -> details.title
    }
    val icon = when {
        savesFood -> AppIcons.savedFood
        row.type == "delete_entry" -> AppIcons.delete
        row.type == "open_screen" -> AppIcons.visibility
        copy -> AppIcons.copy
        else -> AppIcons.foodLog
    }
    val removed = row.type == "delete_entry" && row.state == "confirmed"
    OutcomeRow(icon, title, amount = if (removed) details.targets.singleOrNull()?.energy else null,
        completed = row.state == "confirmed") {
        if (savesFood || row.type == "delete_entry") {
            details.targets.forEach { OutcomeItem(it.item ?: it.label) }
        }
        if (row.type == "show_log" && details.targets.isNotEmpty()) {
            details.targets.forEach { target ->
                OutcomeItem(target.label)
                ReceiptFollowUps(followUpsEnabled, { onChangeEntry(target) }, { onRepeatEntry(target.id) })
            }
            details.logTotal?.let { Text(it, color = colors.body) }
        } else details.text?.let { Text(it, color = colors.body) }
        if (row.state == "dismissed") Text("Dismissed", color = colors.muted)
    }
    issue?.let { ActivityStatusLine(it, ActivityStatus.FAILED, Modifier.padding(start = 32.dp)) }
    if (open && savesFood) {
        FlowRow(Modifier.padding(start = 32.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AssistChip(enabled = !busy, onClick = { scope.launch { openReview() } }, label = { Text("Save") })
            AssistChip(enabled = !busy, onClick = { vm.dismissAction(row.id) }, label = { Text("Not now") })
        }
    } else if (open && (copy || canReview)) {
        TextButton(enabled = !busy, onClick = { scope.launch { openReview() } }) { Text(if (copy) "Copy" else "Review") }
    }
    if (row.type == "open_screen") TextButton(enabled = !busy, onClick = { onOpenScreen(details) }) { Text("Open again") }

    fun dismiss() {
        review = null
        choose = false
        vm.dismissAction(row.id)
    }
    if (choose && open) AlertDialog(onDismissRequest = ::dismiss, title = { Text("Which entry?") },
        text = { Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) { details.targets.forEach { target ->
            TextButton(onClick = { choose = false; scope.launch { select(target.id) } }) { Text(target.label) }
        } } }, confirmButton = { TextButton(onClick = ::dismiss) { Text("Cancel") } })
    review?.takeIf { open }?.let { entry ->
        if (row.type == "delete_entry") {
            val linked by remember(entry.id) { vm.linkedDrink(entry.id) }.collectAsStateWithLifecycle(null)
            val drink = linked?.takeUnless { it.status == DRINK_DELETING }
            DeleteLogDialog(entry, ::dismiss, drink) {
                review = null
                vm.removeLogged(entry, row.id, drink)
            }
        }
    }
}

@Composable
internal fun DeleteLogDialog(entry: FoodEntry, onDismiss: () -> Unit, drink: DrinkEntry?, onConfirm: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Remove this entry?") },
        text = {
            Text("${entry.summary()} · ${entry.date}\n\nThis removes the entry from the food log and Health Connect." +
                if (drink == null) "" else "\n\nAlso removes ${displayAmount(drink.volumeMl, "mL")} mL of ${drink.label} from the drink log.")
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Remove entry") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}
