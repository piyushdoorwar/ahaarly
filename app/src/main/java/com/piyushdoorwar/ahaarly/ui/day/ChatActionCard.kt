package com.piyushdoorwar.ahaarly.ui.day

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.layout.fillMaxWidth
import com.piyushdoorwar.ahaarly.core.lookup.WebSearchCard
import com.piyushdoorwar.ahaarly.core.lookup.WebSearch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.foundation.layout.FlowRow
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.core.chat.ActionDetails
import com.piyushdoorwar.ahaarly.core.chat.DrinkChange
import com.piyushdoorwar.ahaarly.data.db.ChatActionRow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.core.model.displayAmount
import com.piyushdoorwar.ahaarly.data.db.DRINK_DELETING
import com.piyushdoorwar.ahaarly.data.db.DrinkEntry
import com.piyushdoorwar.ahaarly.data.db.FoodEntry
import com.piyushdoorwar.ahaarly.data.db.isLogged
import com.piyushdoorwar.ahaarly.data.db.isLoggedDrink
import com.piyushdoorwar.ahaarly.data.db.target
import com.piyushdoorwar.ahaarly.data.db.summary
import com.piyushdoorwar.ahaarly.ui.components.ActivityStatus
import com.piyushdoorwar.ahaarly.ui.components.ActivityStatusLine
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import com.piyushdoorwar.ahaarly.ui.components.ChipLabel

@Composable
internal fun ChatActionCard(
    row: ChatActionRow, vm: DayViewModel, latest: Boolean, action: ChatAction,
    onOpenFoodEditor: (String, String?) -> Unit,
    cardFood: com.piyushdoorwar.ahaarly.core.model.FoodReference? = null,
    /** SK-68: opens the drink editor over the chat with the new values filled in. */
    onEditDrink: (ChatActionRow, DrinkEntry, DrinkChange) -> Unit = { _, _, _ -> },
    onOpenScreen: (ActionDetails) -> Unit = {},
) {
    val busy = action.busy
    if (row.type == WebSearch.ACTION) {
        WebSearchPrompt(row, open = latest && row.state == "ready", busy = busy,
            onSearch = { vm.searchWeb(row) }, onDecline = { vm.declineWeb(row) })
        return
    }
    val details = remember(row.payload) { Json.decodeFromString<ActionDetails>(row.payload) }
    if (row.type == "add_avoided_food") {
        AvoidedFoodCard(details, row.state, action, row.id, { vm.confirmAvoidedFood(row.id) }, { vm.dismissAvoidedFood(row.id) })
        return
    }
    if (row.type == "show_food") {
        SavedFoodInfoCard(details.savedFood, cardFood)
        return
    }
    val colors = LocalAhaarlyColors.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var choose by remember(row.id) { mutableStateOf(false) }
    var review by remember(row.id) { mutableStateOf<FoodEntry?>(null) }
    var reviewDrink by remember(row.id) { mutableStateOf<DrinkEntry?>(null) }
    var issue by remember(row.id) { mutableStateOf<String?>(null) }
    var pendingReview by remember(row.id) { mutableStateOf<FoodReviewOperation?>(null) }
    val feedback = foodReviewFeedback(pendingReview, busy)

    val copy = row.type.startsWith("copy_")
    val canReview = row.type in setOf("save_food", "suggest_food", "delete_entry", "edit_drink")
    val open = row.state in setOf("ready", "offered") || (copy && row.state == COPY_FAILED)

    suspend fun handleCopy(id: String? = null) {
        issue = null
        try {
            val result = vm.executeCopy(row, id) { text ->
                copyToClipboard(context, if (row.type == "copy_message") readableMarkdown(text) else text)
            }
            if (result == CopyAttemptResult.UNAVAILABLE) issue = "This item is unavailable to copy."
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            issue = "Couldn't start copying. Try again."
        }
    }

    suspend fun select(id: String) {
        if (details.targets.none { it.id == id }) {
            issue = "This item is no longer available."
            return
        }
        if (copy) handleCopy(id)
        else if (details.targets.first { it.id == id }.drink) {
            val drink = vm.loggedDrink(id)
            val change = details.drinkChange
            if (drink == null) issue = "This drink is no longer available."
            else if (row.type == "delete_entry") reviewDrink = drink
            else if (change != null) onEditDrink(row, drink, change)
        }
        else {
            val entry = vm.entry(id)
            val available = entry?.takeIf {
                it.isLogged() || (row.type == "save_food" && it.status == "proposed") ||
                    (row.type == "delete_entry" && it.status == "pending_delete")
            }
            if (available == null) issue = "This item is no longer available."
            else {
                choose = false
                if (row.type in setOf("save_food", "suggest_food")) onOpenFoodEditor(available.id, row.id)
                else review = available
            }
        }
    }

    suspend fun openReview() {
        val only = details.targets.singleOrNull()
        if (copy && details.text != null) handleCopy()
        else if (only != null) select(only.id)
        else if (details.targets.isNotEmpty()) choose = true
        else if (canReview) issue = "This item is no longer available."
    }

    suspend fun finishReview(operation: FoodReviewOperation, work: suspend () -> Unit) {
        try {
            work()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            issue = if (operation == FoodReviewOperation.DISMISS)
                "Couldn't confirm dismissal. Check this suggestion and try again."
            else "Couldn't prepare this review. Try again."
        } finally {
            pendingReview = null
        }
    }

    fun startReview(operation: FoodReviewOperation, work: suspend () -> Unit) {
        if (!open || busy || pendingReview != null) return
        pendingReview = operation
        issue = null
        scope.launch { finishReview(operation, work) }
    }

    fun dismissReview() = startReview(FoodReviewOperation.DISMISS) {
        if (!vm.dismissFoodReview(row)) issue = "This suggestion changed. Check it before trying again."
    }

    LaunchedEffect(row.id, latest) {
        if (!latest || row.state != "ready") return@LaunchedEffect
        val automaticCopy = copy && details.explicitCopy && (details.text != null || details.targets.size == 1)
        if (automaticCopy) openReview()
        else if (canReview) {
            if (pendingReview == null) {
                pendingReview = FoodReviewOperation.PREPARE
                issue = null
                finishReview(FoodReviewOperation.PREPARE) { if (vm.offerAction(row)) openReview() }
            }
        }
        else if (row.type == "show_log") vm.markLogShown(row)
        else if (row.type == "open_screen") {
            vm.markLogShown(row)
            onOpenScreen(details)
        }
    }

    val drinkTarget = details.targets.singleOrNull()?.drink == true
    // SK-68: the row names the drink as it is now, so a saved correction shows its new values.
    val drinkNow by produceState(details.targets.singleOrNull()?.item, row.state) {
        if (row.type == "edit_drink") vm.loggedDrink(details.targets.single().id)?.let { value = it.target().item }
    }
    val savesFood = row.type in setOf("save_food", "suggest_food")
    val title = when {
        savesFood && row.state == "confirmed" -> "Saved to My Foods"
        savesFood && open -> "Save to My Foods?"
        row.type == "edit_drink" && row.state == "confirmed" -> "Drink updated"
        drinkTarget && row.state == "confirmed" -> "Removed from drink log"
        row.type == "delete_entry" && row.state == "confirmed" -> "Removed from ${details.targets.singleOrNull()?.meal ?: "Food log"}"
        copy && row.state == "confirmed" -> "Copied"
        copy && row.state == COPY_FAILED -> "Copy failed"
        copy && row.state == COPY_IN_FLIGHT -> "Copy not yet confirmed"
        else -> details.title
    }
    val icon = when {
        savesFood -> AppIcons.savedFood
        row.type == "edit_drink" -> AppIcons.drink
        row.type == "delete_entry" -> AppIcons.delete
        row.type == "open_screen" -> AppIcons.visibility
        copy -> AppIcons.copy
        else -> AppIcons.foodLog
    }
    val removed = row.type == "delete_entry" && row.state == "confirmed"
    OutcomeRow(icon, title, amount = if (removed) details.targets.singleOrNull()?.energy else null,
        completed = row.state == "confirmed") {
        if (row.type == "edit_drink") {
            drinkNow?.let { OutcomeItem(it) }
            details.drinkChange?.let { Text("Was: ${it.was}", color = colors.muted) }
        } else if (savesFood || row.type == "delete_entry") {
            details.targets.forEach { OutcomeItem(it.item ?: it.label) }
        }
        if (row.type == "show_log" && details.targets.isNotEmpty()) {
            details.targets.forEach { target ->
                OutcomeItem(target.label)
            }
            details.logTotal?.let { Text(it, color = colors.body) }
        } else details.text?.let { Text(it, color = colors.body) }
        details.fluids?.let { Text(it, color = colors.body) }
        if (row.state == "dismissed") Text("Dismissed", color = colors.muted)
    }
    if (canReview && open && !choose) {
        if (pendingReview != null) ActivityStatusLine(requireNotNull(feedback.detail), ActivityStatus.RUNNING, Modifier.padding(start = AhaarlySpacing.xxl))
        else if (busy) Text(requireNotNull(feedback.detail), Modifier.padding(start = AhaarlySpacing.xxl),
            color = colors.muted, style = MaterialTheme.typography.bodySmall)
    }
    if (!choose && (open || !canReview)) issue?.let { ActivityStatusLine(it, ActivityStatus.FAILED, Modifier.padding(start = AhaarlySpacing.xxl)) }
    if (copy && row.state == COPY_FAILED) Text("Couldn't write to the clipboard. Try again.",
        Modifier.padding(start = AhaarlySpacing.xxl), color = colors.danger, style = MaterialTheme.typography.bodySmall)
    if (copy && row.state == COPY_IN_FLIGHT) Text("If this status remains, copy manually from the message.",
        Modifier.padding(start = AhaarlySpacing.xxl), color = colors.muted, style = MaterialTheme.typography.bodySmall)
    if (open && savesFood) {
        FlowRow(Modifier.padding(start = AhaarlySpacing.xxl), horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
            AssistChip(enabled = feedback.enabled, onClick = { startReview(FoodReviewOperation.PREPARE) { openReview() } }, label = { ChipLabel("Save") })
            AssistChip(enabled = feedback.enabled, onClick = ::dismissReview, label = { ChipLabel("Not now") })
        }
    } else if (open && (copy || canReview)) {
        TextButton(enabled = if (copy) !busy else feedback.enabled, onClick = {
            if (copy) scope.launch { openReview() }
            else startReview(FoodReviewOperation.PREPARE) { openReview() }
        }) { Text(if (copy && row.state == COPY_FAILED) "Retry copy" else if (copy) "Copy" else "Review") }
    }
    // FL-19 / SK-20: the row carries Undo while nothing has left Health Connect yet.
    if (removed) com.piyushdoorwar.ahaarly.ui.components.LocalMessages.current?.let { messages ->
        val wait by messages.current.collectAsStateWithLifecycle()
        wait?.takeIf { it.inPlace == row.id }?.let { message ->
            TextButton({ messages.act(message) }, Modifier.padding(start = AhaarlySpacing.xxl).heightIn(min = 48.dp)) { Text("Undo") }
        }
    }
    if (row.type == "open_screen") TextButton(enabled = !busy, onClick = { onOpenScreen(details) }) { Text("Open again") }

    fun dismiss() {
        if (canReview && (busy || pendingReview != null)) return
        review = null
        reviewDrink = null
        choose = false
        if (canReview) dismissReview() else vm.dismissAction(row.id)
    }
    if (choose && open) AlertDialog(onDismissRequest = ::dismiss, title = { Text("Which entry?") },
        text = { Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
            if (canReview && pendingReview != null) ActivityStatusLine(requireNotNull(feedback.detail), ActivityStatus.RUNNING)
            else if (canReview && busy) Text(requireNotNull(feedback.detail), color = colors.muted)
            issue?.let { ActivityStatusLine(it, ActivityStatus.FAILED) }
            details.targets.forEach { target ->
                TextButton(enabled = if (copy) !busy else feedback.enabled, onClick = {
                    if (copy) { choose = false; scope.launch { select(target.id) } }
                    else startReview(FoodReviewOperation.PREPARE) { select(target.id) }
                }) { Text(target.label) }
            }
        } }, confirmButton = { TextButton(enabled = if (copy) true else feedback.enabled, onClick = ::dismiss) { Text("Cancel") } })
    reviewDrink?.takeIf { open }?.let { drink ->
        DeleteDrinkDialog(drink, ::dismiss) {
            reviewDrink = null
            vm.removeLoggedDrink(drink, row.id)
        }
    }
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

/** SK-68: the same question for a drink; a linked food stays in the food log. */
@Composable
private fun DeleteDrinkDialog(drink: DrinkEntry, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Remove this drink?") },
        text = {
            Text("${drink.target().label}\n\nThis removes the drink from the drink log and Health Connect." +
                if (drink.foodEntryId == null) "" else " Its food stays in the food log.")
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Remove drink", color = LocalAhaarlyColors.current.danger) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

/** SK-20: chat asks before removing; the Food log's own Remove doesn't (FL-19). */
@Composable
private fun DeleteLogDialog(entry: FoodEntry, onDismiss: () -> Unit, drink: DrinkEntry?, onConfirm: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Remove this entry?") },
        text = {
            Text("${entry.summary()} · ${entry.date}\n\nThis removes the entry from the food log and Health Connect." +
                if (drink == null) "" else "\n\nAlso removes ${displayAmount(drink.volumeMl, "mL")} mL of ${drink.label} from the drink log.")
        },
        confirmButton = { TextButton(onClick = onConfirm) {
            // LK-91 / UC-17: the confirming action is in the danger colour.
            Text("Remove entry", color = LocalAhaarlyColors.current.danger)
        } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

/** LT-12, LT-16: the exact query and its cost, before anything runs. TalkBack reads the full query. */
/** LT-16: follows the default network, so Search turns on again when the phone is back online. */
@Composable
private fun rememberOnline(): Boolean {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(ConnectivityManager::class.java) }
    var online by remember(manager) {
        mutableStateOf(manager?.getNetworkCapabilities(manager.activeNetwork)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true)
    }
    DisposableEffect(manager) {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { online = true }
            override fun onLost(network: Network) { online = false }
        }
        manager?.registerDefaultNetworkCallback(callback)
        onDispose { manager?.unregisterNetworkCallback(callback) }
    }
    return online
}

@Composable
private fun WebSearchPrompt(row: ChatActionRow, open: Boolean, busy: Boolean, onSearch: () -> Unit, onDecline: () -> Unit) {
    val colors = LocalAhaarlyColors.current
    val card = remember(row.payload) { runCatching { Json.decodeFromString<WebSearchCard>(row.payload) }.getOrNull() } ?: return
    androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.fillMaxWidth(),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing.s)) {
        androidx.compose.material3.Text(WebSearch.cardText(card.query), color = colors.ink,
            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium)
        val online = rememberOnline()
        if (open && !online) androidx.compose.material3.Text("You are offline", color = colors.muted,
            style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
        if (open) androidx.compose.foundation.layout.FlowRow(horizontalArrangement =
            androidx.compose.foundation.layout.Arrangement.spacedBy(com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing.s)) {
            com.piyushdoorwar.ahaarly.ui.components.PrimaryButton(onClick = onSearch, enabled = !busy && online) {
                androidx.compose.material3.Text("Search")
            }
            androidx.compose.material3.TextButton(onClick = onDecline, enabled = !busy) { androidx.compose.material3.Text("Not now") }
        }
    }
}
