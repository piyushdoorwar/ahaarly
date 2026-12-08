package com.piyushdoorwar.ahaarly.ui.day

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.R
import com.piyushdoorwar.ahaarly.data.db.Conversation
import com.piyushdoorwar.ahaarly.ui.components.HeaderIcon
import com.piyushdoorwar.ahaarly.ui.settings.ProfileAvatar
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.flow.flowOf

@Composable
internal fun ChatMenu(
    vm: DayViewModel, close: () -> Unit, openFoodLog: () -> Unit, openDashboard: () -> Unit,
    profileName: String, profilePhoto: File?, openProfile: () -> Unit, openSettings: () -> Unit,
) {
    val chats by vm.conversations.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()
    val action by vm.action.collectAsStateWithLifecycle()
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var renaming by remember { mutableStateOf<Conversation?>(null) }
    val colors = LocalAhaarlyColors.current
    val searchFlow = remember(query) { if (query.isBlank()) flowOf(emptyList()) else vm.search(query.trim()) }
    val hits by searchFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val dateFormatter = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }

    Column(Modifier.fillMaxHeight().padding(vertical = 8.dp)) {
        val filtering = searching && query.isNotBlank()
        val shownChats = if (filtering) chats.filter { it.title.contains(query.trim(), ignoreCase = true) } else chats
        LazyColumn(Modifier.weight(1f)) {
            item {
                MenuButton("New chat", R.drawable.ic_attach, !action.busy) { vm.newChat(); close() }
                MenuButton("Today's chat", R.drawable.ic_calendar, !action.busy) { vm.openToday(); close() }
                MenuButton("Search chats", R.drawable.ic_search, true) { searching = !searching; if (!searching) query = "" }
                MenuButton("Dashboard", R.drawable.ic_dashboard, !action.busy) { close(); openDashboard() }
                MenuButton("Food log", R.drawable.ic_plate, !action.busy) { close(); openFoodLog() }
                if (searching) OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    label = { Text("Search titles and messages") }, singleLine = true)
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = colors.border)
            }
            items(shownChats, key = { it.id }) { chat ->
                val day = chat.daily_date?.let(LocalDate::parse)
                val actual = Instant.ofEpochMilli(chat.created_at).atZone(ZoneId.systemDefault()).toLocalDate()
                var options by remember { mutableStateOf(false) }
                var focused by remember { mutableStateOf(false) }
                val pointer = remember { MutableInteractionSource() }
                val hovered by pointer.collectIsHoveredAsState()
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()
                    .hoverable(pointer).onFocusChanged { focused = it.hasFocus }.focusGroup()) {
                    Row(
                        Modifier.weight(1f)
                            .onPreviewKeyEvent { event ->
                                val contextKey = event.key == Key(android.view.KeyEvent.KEYCODE_MENU) ||
                                    (event.key == Key.F10 && event.isShiftPressed)
                                if (!action.busy && event.type == KeyEventType.KeyDown && contextKey) {
                                    options = true
                                    true
                                } else false
                            }
                            .pointerInput(action.busy) {
                                if (!action.busy) awaitPointerEventScope {
                                    while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                        if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                                            event.changes.forEach { it.consume() }
                                            options = true
                                        }
                                    }
                                }
                            }
                            .combinedClickable(enabled = !action.busy, role = Role.Button, onLongClickLabel = "Chat options",
                                onLongClick = { options = true }, onClick = { vm.openChat(chat.id); close() })
                            .padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(34.dp), contentAlignment = Alignment.Center) {
                            Icon(painterResource(if (day == null) R.drawable.ic_chat else R.drawable.ic_calendar),
                                null, Modifier.size(if (day == null) 22.dp else 32.dp), tint = colors.accent)
                            if (day != null) Text(day.dayOfMonth.toString(), Modifier.padding(top = 4.dp),
                                style = MaterialTheme.typography.labelSmall, color = colors.accent)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(chat.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = if (selected.id == chat.id) colors.accent else colors.ink)
                            val date = day ?: actual
                            Text(if (date == today) "Today · ${date.format(dateFormatter)}" else date.format(dateFormatter),
                                style = MaterialTheme.typography.labelSmall, color = colors.muted)
                        }
                    }
                    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                        if (hovered || focused || options) IconButton(onClick = { options = true }, enabled = !action.busy) {
                            Icon(painterResource(R.drawable.ic_menu), "Options for ${chat.title}", Modifier.size(20.dp).rotate(90f))
                        }
                        DropdownMenu(expanded = options, onDismissRequest = { options = false }, containerColor = colors.surfaceRaised) {
                            DropdownMenuItem(text = { Text("Rename") }, onClick = { options = false; renaming = chat })
                        }
                    }
                }
            }
            if (filtering) {
                items(hits, key = { it.message_id }) { hit ->
                    val from = (hit.excerpt.indexOf(query.trim(), ignoreCase = true) - 28).coerceAtLeast(0)
                    Column(Modifier.fillMaxWidth().clickable(enabled = !action.busy) {
                        vm.openChat(hit.chat_id, hit.message_id)
                        close()
                    }.padding(14.dp)) {
                        Text(hit.title, style = MaterialTheme.typography.titleSmall)
                        Text(hit.excerpt.drop(from).take(140), color = colors.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (shownChats.isEmpty() && hits.isEmpty()) item {
                    Text("No matching chats.", Modifier.padding(14.dp), color = colors.muted)
                }
            }
        }
        HorizontalDivider(color = colors.border)
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).heightIn(min = 48.dp).clickable(role = Role.Button, onClickLabel = "Open Profile") {
                close()
                openProfile()
            }.padding(horizontal = 4.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                ProfileAvatar(profileName, profilePhoto, 40.dp)
                Text(profileName.ifBlank { "Add your name" }, style = MaterialTheme.typography.labelLarge,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            HeaderIcon(R.drawable.ic_settings, "Settings") { close(); openSettings() }
        }
    }
    renaming?.let { chat ->
        var name by remember(chat.id) { mutableStateOf(chat.title) }
        var suggesting by remember(chat.id) { mutableStateOf(false) }
        var problem by remember(chat.id) { mutableStateOf<String?>(null) }
        AlertDialog(onDismissRequest = { renaming = null }, title = { Text("Rename chat") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text("Title") }, singleLine = true, trailingIcon = {
                        if (suggesting) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        else IconButton(onClick = {
                            suggesting = true
                            problem = null
                            vm.suggestTitle(chat.id) { title, error ->
                                suggesting = false
                                title?.let { name = it }
                                problem = error
                            }
                        }) { Icon(painterResource(R.drawable.ic_sparkle), "Suggest a title", tint = colors.accent) }
                    })
                    problem?.let { Text(it, color = colors.warning, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { vm.rename(chat.id, name); renaming = null }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } })
    }
}

@Composable
private fun MenuButton(label: String, icon: Int, enabled: Boolean, onClick: () -> Unit) {
    TextButton(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(icon), null, Modifier.size(22.dp))
            Text(label)
        }
    }
}
