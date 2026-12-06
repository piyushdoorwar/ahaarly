package com.piyushdoorwar.ahaarly.ui.day

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.R
import com.piyushdoorwar.ahaarly.data.db.ChatMessage
import com.piyushdoorwar.ahaarly.data.db.FoodEntry
import com.piyushdoorwar.ahaarly.data.db.imagePaths
import com.piyushdoorwar.ahaarly.ui.components.AppMark
import com.piyushdoorwar.ahaarly.ui.components.HeaderIcon
import com.piyushdoorwar.ahaarly.ui.components.ScreenContentWidth
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import com.piyushdoorwar.ahaarly.ui.update.UpdateBanner
import com.piyushdoorwar.ahaarly.ui.update.UpdateViewModel
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

@Composable
fun DayScreen(
    vm: DayViewModel,
    updates: UpdateViewModel,
    openSettings: () -> Unit,
    openAiSetup: () -> Unit,
    openIntent: (Intent) -> Unit,
    retentionDays: Int,
    needsApiKey: Boolean,
) {
    val day by vm.day.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()
    val content by vm.content.collectAsStateWithLifecycle()
    val otherNutrition by vm.otherNutrition.collectAsStateWithLifecycle()
    LifecycleResumeEffect(day) {
        vm.showDay(day)
        onPauseOrDispose { vm.hideDay(day) }
    }
    val drafts by vm.drafts.collectAsStateWithLifecycle()
    val action by vm.action.collectAsStateWithLifecycle()
    val updateState by updates.banner.collectAsStateWithLifecycle()
    val colors = LocalAhaarlyColors.current
    val messages = content.messages.takeIf { content.day == day }.orEmpty()
    val entries = content.entries.takeIf { content.day == day }.orEmpty()
    val byMessage = remember(entries) { entries.groupBy(FoodEntry::proposal_message_id) }
    val logged = remember(entries) { entries.filter { it.status != "proposed" } }
    val awaiting = messages.lastOrNull()?.awaiting_reply == true
    val draft = drafts[day] ?: ChatDraft()
    var reviewing by remember(day) { mutableStateOf<String?>(null) }
    var editing by remember(day) { mutableStateOf<String?>(null) }
    val reviewRows = reviewing?.let { byMessage[it] }.orEmpty().filter { it.status == "proposed" }

    Column(Modifier.fillMaxSize().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        DayHeader(day, today, enabled = !action.busy, onSelect = vm::select, onSettings = openSettings)
        UpdateBanner(
            state = updateState,
            onUpdate = updates::update,
            onLater = updates::later,
            onOpenPermission = { openIntent(updates.permissionSettingsIntent()) },
            modifier = Modifier.widthIn(max = ScreenContentWidth).padding(horizontal = 20.dp),
        )
        if (logged.isNotEmpty()) DayTotals(
            logged,
            Modifier.widthIn(max = ScreenContentWidth).padding(horizontal = 20.dp, vertical = 9.dp),
        )
        val list = key(day) { rememberLazyListState() }
        val showStatus = action.sending || action.error != null || awaiting
        val latestMessage = messages.lastOrNull()
        var seenMessageId by remember(day) { mutableStateOf<String?>(null) }
        val wasAtBottom = !list.canScrollForward
        LaunchedEffect(day, latestMessage?.id, showStatus, action.replyText) {
            val sent = latestMessage?.role == "user" && latestMessage.id != seenMessageId
            seenMessageId = latestMessage?.id
            if ((!wasAtBottom && !sent) || (latestMessage == null && !showStatus)) return@LaunchedEffect
            withFrameNanos { }
            if (list.isScrollInProgress) return@LaunchedEffect
            val layout = list.layoutInfo
            val index = if (showStatus) layout.totalItemsCount - 1 else messages.lastIndex
            if (index < 0 || index >= layout.totalItemsCount) return@LaunchedEffect
            val target = layout.visibleItemsInfo.firstOrNull { it.index == index }
            if (target == null) list.scrollToItem(index)
            else {
                val overflow = target.offset + target.size + layout.afterContentPadding - layout.viewportEndOffset
                if (overflow > 0) list.scrollBy(overflow.toFloat())
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f).widthIn(max = ScreenContentWidth).fillMaxWidth(),
            state = list,
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            if (messages.isEmpty()) item {
                val empty = if (!showStatus && otherNutrition.isEmpty()) Modifier.fillParentMaxHeight() else Modifier
                ConversationPrompt(needsApiKey && !action.needsKey, openAiSetup, empty)
            }
            items(messages, key = { it.id }) { message ->
                val proposal = byMessage[message.id].orEmpty().filter { it.status == "proposed" }
                val saved = byMessage[message.id].orEmpty().filter { it.status != "proposed" }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (message.text != null || message.image_paths != null) {
                        MessageBubble(message, retentionDays, vm.photos::file)
                    } else if (proposal.isNotEmpty() || saved.isNotEmpty()) {
                        val summary = (proposal + saved).joinToString("\n") { row ->
                            "${row.name} · ${row.quantity} ${row.unit} · ${formatEnergy(row.kcal)} kcal" +
                                " · ${row.protein_g} g protein · ${row.carbs_g} g carbs · ${row.fat_g} g fat"
                        }
                        MessageMeta(message.created_at, summary)
                    }
                    if (proposal.isNotEmpty()) ProposalCard(
                        rows = proposal, enabled = !action.busy,
                        onEdit = { editing = it.id },
                        onReview = { reviewing = message.id },
                        onDiscard = { vm.discard(message.id) },
                    )
                    if (saved.isNotEmpty()) SavedProposal(
                        saved, enabled = !action.busy, retry = vm::retrySync, openSettings = openSettings,
                    )
                }
            }
            if (otherNutrition.isNotEmpty()) {
                item {
                    HorizontalDivider(color = colors.border)
                    Text("Also in Health Connect", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium)
                    val energy = otherNutrition.mapNotNull(OtherNutrition::kcal)
                    if (energy.isNotEmpty()) Text("${formatEnergy(energy.sum())} kcal from other apps",
                        color = colors.muted, style = MaterialTheme.typography.bodyMedium)
                }
                items(otherNutrition, key = { "health-${it.id}" }) { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(row.name)
                            Text("${row.source} · ${row.time.format(DateTimeFormatter.ofPattern("HH:mm"))}",
                                color = colors.muted, style = MaterialTheme.typography.bodyMedium)
                        }
                        row.kcal?.let { Text("${formatEnergy(it)} kcal") }
                    }
                }
            }
            if (showStatus) item {
                ChatStatus(action, awaiting, openAiSetup, onRetry = { vm.send(retry = true) })
            }
        }
        ChatComposer(
            draft = draft, enabled = !action.busy && !awaiting, vm = vm, day = day,
            modifier = Modifier.widthIn(max = ScreenContentWidth).padding(horizontal = 20.dp, vertical = 8.dp),
        )
    }
    if (reviewRows.isNotEmpty()) ReviewSheet(
        rows = reviewRows,
        onDismiss = { reviewing = null },
        onEdit = { editing = it.id },
        onApprove = {
            reviewing = null
            vm.approve(reviewRows)
        },
        enabled = !action.busy && editing == null,
    )
    entries.firstOrNull { it.id == editing && it.status == "proposed" }?.let { row ->
        FoodEditor(
            row = row,
            onDismiss = { editing = null },
            onSave = { vm.edit(it); editing = null },
            onRemove = { vm.removeItem(row.id); editing = null },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DayHeader(
    day: LocalDate, today: LocalDate, enabled: Boolean, onSelect: (LocalDate) -> Unit, onSettings: () -> Unit,
) {
    var picker by rememberSaveable { mutableStateOf(false) }
    val colors = LocalAhaarlyColors.current
    val dateLabel = day.format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH))
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            Modifier.widthIn(max = ScreenContentWidth).fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppMark(size = 34.dp, filled = true)
            Text("Ahaarly", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            HeaderIcon(R.drawable.ic_settings, "Settings", onSettings)
        }
        Row(
            Modifier.widthIn(max = ScreenContentWidth).fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { onSelect(day.minusDays(1)) }, enabled = enabled) {
                Icon(painterResource(R.drawable.ic_previous), "Previous day")
            }
            TextButton(onClick = { picker = true }, enabled = enabled, modifier = Modifier.weight(1f)) {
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
            IconButton(onClick = { onSelect(day.plusDays(1)) }, enabled = enabled && day < today) {
                Icon(painterResource(R.drawable.ic_next), "Next day")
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
private fun ConversationPrompt(needsApiKey: Boolean, openAiSetup: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalAhaarlyColors.current
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.padding(vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AppMark(size = 60.dp, filled = false)
            Text("What did you eat?", textAlign = TextAlign.Center, style = MaterialTheme.typography.headlineMedium)
            Text("Describe a meal or add a photo.", textAlign = TextAlign.Center, color = colors.muted)
            if (needsApiKey) {
                TextButton(onClick = openAiSetup) { Text("Set up API key") }
            }
        }
    }
}

@Composable
private fun MessageBubble(message: ChatMessage, retentionDays: Int, photoFile: (String) -> File) {
    val colors = LocalAhaarlyColors.current
    if (message.role == "user") {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
            Box(Modifier.fillMaxWidth(0.85f), contentAlignment = Alignment.CenterEnd) {
                Surface(shape = MaterialTheme.shapes.large, color = colors.primaryTint, contentColor = colors.ink) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        message.imagePaths().chunked(2).forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                pair.forEach { path ->
                                    val file = photoFile(path)
                                    if (file.isFile) PhotoThumbnail(file, Modifier.size(100.dp))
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
            MessageMeta(message.created_at, message.text)
        }
    } else {
        Column {
            message.text?.let {
                ChatMarkdown(it, Modifier.padding(end = 12.dp))
            }
            MessageMeta(message.created_at, message.text?.let(::readableMarkdown))
        }
    }
}

@Composable
private fun MessageMeta(at: Long, text: String?) {
    val context = LocalContext.current
    val colors = LocalAhaarlyColors.current
    val time = DateFormat.getTimeFormat(context).format(Date(at))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(time, color = colors.muted, style = MaterialTheme.typography.labelSmall)
        if (!text.isNullOrBlank()) {
            IconButton(onClick = {
                context.getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("Ahaarly message", text))
            }) {
                Icon(painterResource(R.drawable.ic_copy), "Copy message", Modifier.size(17.dp), tint = colors.muted)
            }
        }
    }
}

@Composable
private fun ChatStatus(action: ChatAction, awaiting: Boolean, openAiSetup: () -> Unit, onRetry: () -> Unit) {
    val colors = LocalAhaarlyColors.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (action.sending && action.replyText.isNotEmpty()) {
            ChatMarkdown(action.replyText)
        } else if (action.sending) Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            Text("Working on your request…", color = colors.muted, style = MaterialTheme.typography.bodyMedium)
        } else {
            val error = action.error ?: if (awaiting) "This message is waiting for a reply." else null
            error?.let { Text(it, color = colors.body, style = MaterialTheme.typography.bodyMedium) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (action.needsKey) TextButton(onClick = openAiSetup) { Text("Open AI setup") }
                if (awaiting) TextButton(onClick = onRetry) { Text("Retry") }
            }
        }
    }
}

private fun formatEnergy(value: Double): String =
    java.text.NumberFormat.getNumberInstance(Locale.ENGLISH).apply { maximumFractionDigits = 1 }.format(value)
