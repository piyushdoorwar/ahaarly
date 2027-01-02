package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.ui.components.AskDialog
import com.piyushdoorwar.ahaarly.ui.components.FormSheet
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.core.chat.ChangeReply
import com.piyushdoorwar.ahaarly.core.chat.ReplyFailure
import com.piyushdoorwar.ahaarly.core.chat.ReplyPatience
import com.piyushdoorwar.ahaarly.core.credits.CreditsRing
import com.piyushdoorwar.ahaarly.data.db.ChatMessage
import com.piyushdoorwar.ahaarly.data.db.imagePaths
import com.piyushdoorwar.ahaarly.data.db.ownWords
import com.piyushdoorwar.ahaarly.data.db.shownChange
import com.piyushdoorwar.ahaarly.ui.components.ActivityStatus
import com.piyushdoorwar.ahaarly.ui.components.ActivityStatusLine
import com.piyushdoorwar.ahaarly.ui.components.AppMark
import com.piyushdoorwar.ahaarly.ui.components.HeaderIcon
import com.piyushdoorwar.ahaarly.ui.components.InteractiveCard
import com.piyushdoorwar.ahaarly.ui.components.ScreenContentWidth
import com.piyushdoorwar.ahaarly.ui.components.rememberModalEntryFocus
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import com.piyushdoorwar.ahaarly.ui.theme.floatingShadow
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray

internal fun ChatMessage.choiceBlocks(): JsonArray? =
    runCatching { Json.decodeFromString<JsonArray>(api_content) }.getOrNull()

/** NV-03 / NV-12: Menu on the left, the wordmark and day in the centre, the credits ring on the right. */
@Composable
internal fun ChatHeader(
    subtitle: String,
    onMenu: () -> Unit,
    creditsRing: CreditsRing,
    onCredits: () -> Unit,
    onBackToFoodLog: (() -> Unit)?,
) {
    val colors = LocalAhaarlyColors.current
    Row(
        Modifier.widthIn(max = ScreenContentWidth).fillMaxWidth().padding(horizontal = AhaarlySpacing.l, vertical = AhaarlySpacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBackToFoodLog != null) HeaderIcon(AppIcons.back, "Back to Food log", onClick = onBackToFoodLog)
        HeaderIcon(AppIcons.menu, "Menu", onClick = onMenu)
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Ahaarly", style = MaterialTheme.typography.titleLarge)
            Text(subtitle, Modifier.widthIn(max = 220.dp), style = MaterialTheme.typography.labelSmall, color = colors.muted,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        CreditsRingButton(creditsRing, onClick = onCredits)
        // Keeps the wordmark centred when the Back arrow adds a second icon on the left.
        if (onBackToFoodLog != null) Spacer(Modifier.size(48.dp))
    }
    HorizontalDivider(color = colors.border)
}

@Composable
internal fun JumpToLatestButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = LocalAhaarlyColors.current
    Surface(
        onClick = onClick,
        modifier = modifier.padding(bottom = AhaarlySpacing.s).size(48.dp).floatingShadow(CircleShape),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        contentColor = colors.ink,
        border = BorderStroke(1.dp, colors.border),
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
internal fun ConversationPrompt(
    openAiSetup: () -> Unit,
    modifier: Modifier = Modifier,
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
            if (showDriveRestore) {
                TextButton(onClick = onDriveRestore) { Text("Restore from Google Drive") }
                TextButton(onClick = onDismissDriveRestore) { Text("Not now") }
            }
        }
    }
}

@Composable
internal fun MessageBubble(
    message: ChatMessage,
    retentionDays: Int,
    photoFile: (String) -> File,
    showTime: Boolean = true,
    onReport: (() -> Unit)? = null,
    entering: Boolean = false,
    onEdit: (() -> Unit)? = null,
    onDeletePhoto: ((File) -> Unit)? = null,
    wasDeleted: (File) -> Boolean = { false },
) {
    val colors = LocalAhaarlyColors.current
    val photos = message.imagePaths().map(photoFile)
    val available = photos.filter(File::isFile)
    var viewing by remember(message.id) { mutableStateOf<Int?>(null) }
    // LK-71: the viewer grows from the thumbnail that was tapped, and shrinks back into it.
    val thumbnails = remember(message.id) { mutableMapOf<File, androidx.compose.ui.geometry.Rect>() }
    viewing?.let { PhotoViewer(available, it, thumbnails[available.getOrNull(it)], onDeletePhoto) { viewing = null } }
    if (message.role == "user") {
        // FU-09, FU-12: what the message changes, and my own words without any entry reference.
        val change = remember(message.text, message.api_content) { message.shownChange() }
        val words = remember(message.text, message.api_content) { message.ownWords() }
        // LK-66: a sent message enters from just below, with its photos, as the composer clears.
        MessageWithActions(message.created_at, words, Modifier.fillMaxWidth().turnEnter(entering), Alignment.End, showTime = showTime,
            // A photo-only message whose photos are gone has nothing left to edit.
            onEdit = onEdit.takeIf { !words.isNullOrBlank() || available.isNotEmpty() || change != null }) {
            Box(Modifier.fillMaxWidth(0.85f), contentAlignment = Alignment.CenterEnd) {
                Surface(shape = MaterialTheme.shapes.large, color = colors.primaryTint, contentColor = colors.ink) {
                    Column(Modifier.padding(AhaarlySpacing.m), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                        change?.let { SentChangeLine(it.title) }
                        photos.chunked(2).forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                                pair.forEach { file ->
                                    if (file.isFile) PhotoThumbnail(file, Modifier.size(100.dp).onGloballyPositioned {
                                        thumbnails[file] = it.boundsInWindow()
                                    }) { viewing = available.indexOf(file) }
                                    else Text(
                                        when {
                                            wasDeleted(file) -> "Photo deleted"
                                            retentionDays > 0 -> "Photo removed after $retentionDays days"
                                            else -> "Photo removed"
                                        },
                                        color = colors.muted, style = MaterialTheme.typography.labelMedium,
                                    )
                                }
                            }
                        }
                        words?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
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
internal fun ChatStatus(action: ChatAction, openAiSetup: () -> Unit, onSendWithoutPhoto: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
        // LK-67: the status line cross-fades into the reply, which then fades in chunk by chunk.
        val streaming = action.sending && action.replyText.isNotEmpty()
        if (streaming || action.sending || action.status != null) {
            StatusToReply(streaming) { reply ->
                if (reply) StreamingReply(readableMarkdown(action.replyText))
                else ActivityStatusLine(action.status ?: ReplyPatience.waitingText(action.slow), ActivityStatus.RUNNING,
                    style = MaterialTheme.typography.bodyMedium, live = true, indicator = action.capture == null)
            }
        } else {
            action.labelHint?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = LocalAhaarlyColors.current.body) }
            action.error?.let { ActivityStatusLine(it, ActivityStatus.FAILED, style = MaterialTheme.typography.bodyMedium, live = true) }
            if (action.photoNotStored && onSendWithoutPhoto != null) TextButton(onSendWithoutPhoto) { Text("Send without the photo") }
        }
    }
}

@Composable
internal fun FailedReply(
    reason: String?,
    enabled: Boolean,
    openAiSetup: () -> Unit,
    onRetry: () -> Unit,
    onDiscard: () -> Unit,
    onEdit: () -> Unit,
    detail: String? = null,
    stoppedText: String? = null,
    change: com.piyushdoorwar.ahaarly.core.chat.SentChange? = null,
) {
    var confirmDiscard by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        // SR-02, CL-26: text already shown stays, whether I stopped the reply or the app ended a stuck one.
        val partial = stoppedText?.takeIf(String::isNotBlank)
        if (reason == ReplyFailure.STOPPED || partial != null) {
            Text("Stopped", style = MaterialTheme.typography.labelMedium, color = LocalAhaarlyColors.current.muted)
            partial?.let { Text(it, color = LocalAhaarlyColors.current.muted) }
        }
        if (reason != ReplyFailure.STOPPED) ActivityStatusLine(
            if (reason == ReplyFailure.ENTRY_GONE) ChangeReply.goneOnRetry(change) else ReplyFailure.message(reason), ActivityStatus.FAILED,
            style = MaterialTheme.typography.bodyMedium, live = true)
        // CL-12: shown until the app restarts, never stored.
        detail?.let { Text(it, color = LocalAhaarlyColors.current.muted, style = MaterialTheme.typography.bodySmall) }
        Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
            if (ReplyFailure.canRetry(reason)) TextButton(enabled = enabled, onClick = onRetry) { Text("Retry") }
            // FR-07: the message goes back to the composer and leaves the chat only when the new one is sent.
            TextButton(enabled = enabled, onClick = onEdit) { Text("Edit") }
            TextButton(enabled = enabled, onClick = { confirmDiscard = true }) { Text("Discard") }
            if (ReplyFailure.needsCredits(reason)) TextButton(enabled = enabled, onClick = openAiSetup) { Text("Redeem voucher") }
        }
    }
    // LK-91: discarding a failed reply deletes my message and its photos, so it asks first.
    if (confirmDiscard) AskDialog(
        onDismissRequest = { confirmDiscard = false },
        title = { Text(DISCARD_FAILED_TITLE) },
        confirmButton = { TextButton({ confirmDiscard = false; onDiscard() }) {
            Text("Delete", color = LocalAhaarlyColors.current.danger) } },
        dismissButton = { TextButton({ confirmDiscard = false }) { Text("Keep") } },
    )
}

internal const val DISCARD_FAILED_TITLE = "Delete this message and its photos?"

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
    FormSheet(
        ownScroll = true, onDismissRequest = onDismiss,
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
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.focusRequester(rememberModalEntryFocus())) {
                Text("Keep editing")
            }
        },
    )
}
