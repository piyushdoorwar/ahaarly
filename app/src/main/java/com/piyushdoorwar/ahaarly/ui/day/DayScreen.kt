package com.piyushdoorwar.ahaarly.ui.day

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.R
import com.piyushdoorwar.ahaarly.core.chat.PhotoPolicy
import com.piyushdoorwar.ahaarly.data.db.FoodEntry
import com.piyushdoorwar.ahaarly.data.db.imagePaths
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import com.piyushdoorwar.ahaarly.ui.update.UpdateBanner
import com.piyushdoorwar.ahaarly.ui.update.UpdateViewModel
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun DayScreen(
    vm: DayViewModel,
    updates: UpdateViewModel,
    openSettings: () -> Unit,
    openIntent: (Intent) -> Unit,
    retentionDays: Int,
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
    val updateState by updates.state.collectAsStateWithLifecycle()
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

    Column(Modifier.fillMaxSize().background(colors.background).safeDrawingPadding().imePadding()) {
        DayHeader(
            day, today, enabled = !action.busy,
            onSelect = vm::select, onSettings = openSettings,
        )
        Box(Modifier.padding(horizontal = 16.dp)) {
            UpdateBanner(
                state = updateState,
                onUpdate = updates::update,
                onLater = updates::later,
                onOpenPermission = { openIntent(updates.permissionSettingsIntent()) },
            )
        }
        if (logged.isNotEmpty()) DayTotals(logged)
        val list = rememberLazyListState()
        val showStatus = action.sending || action.error != null || awaiting
        LaunchedEffect(day, messages.size, showStatus) {
            withFrameNanos { }
            val lastIndex = list.layoutInfo.totalItemsCount - 1
            if (lastIndex >= 0 && showStatus) list.scrollToItem(lastIndex)
            else if (messages.isNotEmpty() && lastIndex >= 0) list.scrollToItem(messages.lastIndex.coerceAtMost(lastIndex))
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            state = list,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (messages.isEmpty()) item {
                Text(
                    "Tell me what you ate, or add a photo",
                    modifier = Modifier.fillMaxWidth().padding(top = 32.dp),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.muted,
                )
            }
            items(messages, key = { it.id }) { message ->
                val proposal = byMessage[message.id].orEmpty().filter { it.status == "proposed" }
                val saved = byMessage[message.id].orEmpty().filter { it.status != "proposed" }
                val user = message.role == "user"
                if (message.text != null || message.image_paths != null) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = if (user) Alignment.CenterEnd else Alignment.CenterStart) {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = if (user) colors.primaryTint else colors.background,
                            modifier = Modifier.widthIn(max = 380.dp).fillMaxWidth(if (user) 0.87f else 1f),
                        ) {
                            Column(
                                Modifier.padding(if (user) 12.dp else 0.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                message.text?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = colors.body) }
                                val paths = message.imagePaths()
                                for (pair in paths.chunked(2)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        for (path in pair) {
                                            val file = vm.photos.file(path)
                                            if (file.isFile) PhotoThumbnail(file, Modifier.weight(1f).size(106.dp))
                                            else Text(
                                                if (retentionDays > 0) "Photo removed after $retentionDays days" else "Photo removed",
                                                style = MaterialTheme.typography.labelMedium,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                if (proposal.isNotEmpty()) ProposalCard(
                    rows = proposal, enabled = !action.busy,
                    onEdit = { editing = it.id },
                    onReview = { reviewing = message.id },
                    onDiscard = { vm.discard(message.id) },
                )
                if (saved.isNotEmpty()) SavedProposal(saved, enabled = !action.busy, retry = vm::retrySync, openSettings = openSettings)
            }
            if (otherNutrition.isNotEmpty()) {
                item {
                    HorizontalDivider(color = colors.border)
                    Text("Also in Health Connect", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium)
                    val energy = otherNutrition.mapNotNull(OtherNutrition::kcal)
                    if (energy.isNotEmpty()) Text("${formatEnergy(energy.sum())} kcal from other apps", color = colors.muted)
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
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (action.sending) Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("Claude is working on your message", color = colors.muted)
                    }
                    if (!action.sending) {
                        val error = action.error ?: if (awaiting) "This message is waiting for a reply." else null
                        error?.let { Text(it, color = colors.muted) }
                        if (action.needsKey) TextButton(onClick = openSettings) { Text("Open Settings") }
                        if (awaiting) TextButton(onClick = { vm.send(retry = true) }) { Text("Retry") }
                    }
                }
            }
        }
        Composer(
            draft, enabled = !action.busy && !awaiting, vm = vm, day = day,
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
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Ahaarly", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 6.dp))
        IconButton(onClick = { onSelect(day.minusDays(1)) }, enabled = enabled, modifier = Modifier.padding(start = 4.dp)) {
            Icon(painterResource(R.drawable.ic_previous), "Previous day")
        }
        TextButton(onClick = { picker = true }, enabled = enabled, modifier = Modifier.weight(1f)) {
            Text(
                when (day) {
                    today -> "Today"
                    today.minusDays(1) -> "Yesterday"
                    else -> day.format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH))
                },
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
            )
        }
        IconButton(onClick = { onSelect(day.plusDays(1)) }, enabled = enabled && day < today) {
            Icon(painterResource(R.drawable.ic_next), "Next day")
        }
        IconButton(onClick = onSettings) { Icon(painterResource(R.drawable.ic_settings), "Settings") }
    }
    HorizontalDivider(color = colors.border)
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
private fun Composer(draft: ChatDraft, enabled: Boolean, vm: DayViewModel, day: LocalDate) {
    var menu by remember { mutableStateOf(false) }
    var cameraUri by rememberSaveable { mutableStateOf<String?>(null) }
    var attachmentDay by rememberSaveable { mutableStateOf(day.toString()) }
    val colors = LocalAhaarlyColors.current
    val single = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.attach(LocalDate.parse(attachmentDay), listOf(uri))
    }
    val multiple = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(4)) { uris ->
        vm.attach(LocalDate.parse(attachmentDay), uris)
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        cameraUri?.let(Uri::parse)?.let { uri ->
            if (taken) vm.attach(LocalDate.parse(attachmentDay), listOf(uri), camera = true)
            else vm.photos.deleteCameraTarget(uri)
        }
        cameraUri = null
    }
    Surface(color = colors.surface, border = BorderStroke(1.dp, colors.border),
        shape = MaterialTheme.shapes.large, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
        Column(Modifier.fillMaxWidth().padding(6.dp)) {
            if (draft.photos.isNotEmpty()) Row(
                Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                draft.photos.forEachIndexed { index, file ->
                    Box(Modifier.weight(1f, fill = false).widthIn(max = 84.dp), contentAlignment = Alignment.TopEnd) {
                        PhotoThumbnail(file, Modifier.size(72.dp))
                        Surface(color = colors.surface, shape = MaterialTheme.shapes.small) {
                            IconButton(enabled = enabled, onClick = { vm.removePhoto(file) }) {
                                Icon(painterResource(R.drawable.ic_close), "Remove photo ${index + 1}")
                            }
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Box {
                    IconButton(
                        enabled = enabled && draft.photos.size < PhotoPolicy.MAX_ATTACHMENTS,
                        onClick = { menu = true },
                    ) { Icon(painterResource(R.drawable.ic_attach), "Attach photo") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Take photo") }, onClick = {
                            menu = false
                            attachmentDay = day.toString()
                            val uri = vm.prepareCamera() ?: return@DropdownMenuItem
                            cameraUri = uri.toString()
                            try {
                                camera.launch(uri)
                            } catch (_: android.content.ActivityNotFoundException) {
                                vm.photos.deleteCameraTarget(uri)
                                cameraUri = null
                                vm.showError("No camera app is available.")
                            }
                        })
                        DropdownMenuItem(text = { Text("Choose photos") }, onClick = {
                            menu = false
                            attachmentDay = day.toString()
                            val slots = PhotoPolicy.MAX_ATTACHMENTS - draft.photos.size
                            if (slots == 1) single.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            else multiple.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly, maxItems = slots))
                        })
                    }
                }
                OutlinedTextField(
                    value = draft.text, onValueChange = vm::type,
                    enabled = enabled, modifier = Modifier.weight(1f),
                    placeholder = { Text("Message Ahaarly") }, maxLines = 5,
                    shape = MaterialTheme.shapes.medium,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                IconButton(
                    enabled = enabled && (draft.text.isNotBlank() || draft.photos.isNotEmpty()),
                    onClick = { vm.send() },
                ) { Icon(painterResource(R.drawable.ic_send), "Send") }
            }
        }
    }
}

@Composable
private fun PhotoThumbnail(file: File, modifier: Modifier = Modifier) {
    val image by produceState<ImageBitmap?>(null, file) {
        value = withContext(Dispatchers.IO) {
            BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = 4 })?.asImageBitmap()
        }
    }
    image?.let {
        Image(
            bitmap = it, contentDescription = "Attached food photo",
            modifier = modifier.clip(MaterialTheme.shapes.medium),
            contentScale = ContentScale.Crop,
        )
    }
}

private fun formatEnergy(value: Double): String =
    java.text.NumberFormat.getNumberInstance(Locale.ENGLISH).apply { maximumFractionDigits = 1 }.format(value)
