package com.piyushdoorwar.ahaarly.ui.day

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import com.piyushdoorwar.ahaarly.ui.components.AppMark
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.piyushdoorwar.ahaarly.ui.components.appMotionDuration
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.core.chat.ChatSearchDates
import com.piyushdoorwar.ahaarly.core.chat.chatHistoryDate
import com.piyushdoorwar.ahaarly.data.db.Conversation
import com.piyushdoorwar.ahaarly.ui.components.ActivityProgress
import com.piyushdoorwar.ahaarly.ui.components.HeaderIcon
import com.piyushdoorwar.ahaarly.ui.settings.ProfileAvatar
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.flowOf

@Composable
internal fun ChatMenu(
    vm: DayViewModel, close: () -> Unit, openDashboard: () -> Unit,
    profileName: String, profilePhoto: File?, openProfile: () -> Unit, openSettings: () -> Unit,
    drawerOpen: Boolean,
) {
    val chats by vm.conversations.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()
    val action by vm.action.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    // A new drawer session always starts with a non-editable search activation control.
    var searchActive by remember(drawerOpen) { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Conversation?>(null) }
    val colors = LocalAhaarlyColors.current
    val search = query.trim()
    val searchFlow = remember(search) { if (search.isEmpty()) flowOf(emptyList()) else vm.search(search) }
    val hits = key(search) { searchFlow.collectAsStateWithLifecycle(initialValue = emptyList()).value }
    val locale = LocalConfiguration.current.locales[0]
    val dateSearch = remember(locale) { ChatSearchDates(locale) }
    val zone = ZoneId.systemDefault()
    val datedChats = remember(chats, zone) {
        chats.map { chat ->
            val daily = chat.daily_date?.let(LocalDate::parse)
            chat to chatHistoryDate(daily, chat.created_at, zone)
        }
    }
    val shownChats = remember(datedChats, search, dateSearch, today) {
        if (search.isEmpty()) datedChats else datedChats.filter { (chat, date) ->
            chat.title.contains(search, ignoreCase = true) || dateSearch.matches(date, search, today)
        }
    }

    Column(Modifier.fillMaxHeight().padding(start = 16.dp, end = 16.dp, top = 8.dp).navigationBarsPadding().imePadding()) {
        LazyColumn(Modifier.weight(1f)) {
            item {
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppMark(36.dp, filled = true)
                    Text("Ahaarly", Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleMedium, color = colors.ink)
                }
                Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    MenuButton("Dashboard", AppIcons.dashboard, !action.busy) { close(); openDashboard() }
                    if (drawerOpen && searchActive) ChatSearchField(query, onQueryChange = { query = it })
                    else ChatSearchActivation(query, onActivate = { if (drawerOpen) searchActive = true },
                        onClear = { query = "" })
                    MenuButton("New chat", AppIcons.newChat, !action.busy, outlined = true) { vm.newChat(); close() }
                }
                Text("Chats", Modifier.padding(start = 12.dp, top = 16.dp, bottom = 4.dp), color = colors.muted,
                    style = MaterialTheme.typography.labelMedium)
            }
            items(shownChats, key = { it.first.id }) { (chat, date) ->
                val day = chat.daily_date?.let(LocalDate::parse)
                var options by remember { mutableStateOf(false) }
                var focused by remember { mutableStateOf(false) }
                val pointer = remember { MutableInteractionSource() }
                val hovered by pointer.collectIsHoveredAsState()
                val pressed by pointer.collectIsPressedAsState()
                val current = selected.id == chat.id
                val shape = MaterialTheme.shapes.medium
                val background by animateColorAsState(when {
                    current -> colors.primary
                    pressed -> colors.primaryTint
                    else -> Color.Transparent
                }, tween(appMotionDuration(120)), label = "Chat row")
                val iconColor = when {
                    current -> com.piyushdoorwar.ahaarly.ui.theme.LightAhaarlyColors.primaryTint
                    pressed -> colors.accent
                    else -> colors.ink
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()
                    .clip(shape).background(background)
                    .then(if (focused) Modifier.border(2.dp, if (current) colors.onPrimary else colors.accent, shape) else Modifier)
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
                            .combinedClickable(interactionSource = pointer, enabled = !action.busy, role = Role.Button, onLongClickLabel = "Chat options",
                                onLongClick = { options = true }, onClick = { vm.openChat(chat.id); close() })
                            .semantics { this.selected = current }
                            .heightIn(min = 48.dp).padding(start = 8.dp, top = 6.dp, bottom = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
                            Icon(painterResource(if (day == null) AppIcons.chat else AppIcons.calendar),
                                null, Modifier.size(if (day == null) 22.dp else 32.dp), tint = iconColor)
                            if (day != null) {
                                // The drawable body spans y=400..800 in its 960-unit viewport.
                                val density = LocalDensity.current
                                Text(day.dayOfMonth.toString(), Modifier.offset(y = 4.dp),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = with(density) { 9.dp.toSp() }, lineHeight = with(density) { 9.dp.toSp() },
                                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                                    ), color = iconColor, maxLines = 1)
                            }
                        }
                        Column(Modifier.weight(1f)) {
                            Text(chat.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (current) FontWeight.Medium else null,
                                color = if (current) colors.onPrimary else iconColor)
                            val label = dateSearch.label(date)
                            Text(if (date == today) "Today · $label" else label,
                                style = MaterialTheme.typography.labelSmall, color = if (current) colors.onPrimary else colors.muted)
                        }
                    }
                    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                        if (hovered || focused || options) IconButton(onClick = { options = true }, enabled = !action.busy) {
                            Icon(painterResource(AppIcons.more), "Options for ${chat.title}", Modifier.size(20.dp), tint = iconColor)
                        }
                        DropdownMenu(expanded = options, onDismissRequest = { options = false }, containerColor = colors.surfaceRaised) {
                            DropdownMenuItem(text = { Text("Rename") }, onClick = { options = false; renaming = chat })
                        }
                    }
                }
            }
            if (search.isNotEmpty()) {
                items(hits, key = { it.message_id }) { hit ->
                    val from = (hit.excerpt.indexOf(search, ignoreCase = true) - 28).coerceAtLeast(0)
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
        Row(Modifier.fillMaxWidth().height(64.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).heightIn(min = 48.dp).clickable(role = Role.Button, onClickLabel = "Open Profile") {
                close()
                openProfile()
            }, horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                ProfileAvatar(profileName, profilePhoto, 40.dp)
                Text(profileName.ifBlank { "Add your name" }, style = MaterialTheme.typography.labelLarge,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            HeaderIcon(AppIcons.settings, "Settings", Modifier, alignEnd = true) { close(); openSettings() }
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
                        if (suggesting) ActivityProgress(Modifier.size(20.dp))
                        else IconButton(onClick = {
                            suggesting = true
                            problem = null
                            vm.suggestTitle(chat.id) { title, error ->
                                suggesting = false
                                title?.let { name = it }
                                problem = error
                            }
                        }) { Icon(painterResource(AppIcons.sparkle), "Suggest a title", tint = colors.accent) }
                    })
                    problem?.let { Text(it, color = colors.warning, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { vm.rename(chat.id, name); renaming = null }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } })
    }
}

/** Resting search is a button, not a text editor: automatic focus cannot start the IME. */
@Composable
private fun ChatSearchActivation(query: String, onActivate: () -> Unit, onClear: () -> Unit) {
    val colors = LocalAhaarlyColors.current
    val shape = MaterialTheme.shapes.medium
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(shape).background(colors.surfaceRaised)
        .border(if (focused) 2.dp else 1.dp, if (focused) colors.accent else colors.border, shape),
        verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).heightIn(min = 56.dp).clickable(
            interactionSource = interaction, role = Role.Button, onClickLabel = "Edit search", onClick = onActivate,
        ).semantics { contentDescription = "Search chats" }.padding(start = 12.dp, end = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(AppIcons.search), null, Modifier.size(20.dp), tint = colors.muted)
            Text(query.ifBlank { "Search chats" }, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (query.isBlank()) colors.muted else colors.ink, style = MaterialTheme.typography.bodyLarge)
        }
        if (query.isNotEmpty()) HeaderIcon(AppIcons.close, "Clear search", Modifier, onClick = onClear)
    }
}

@Composable
private fun ChatSearchField(query: String, onQueryChange: (String) -> Unit) {
    val colors = LocalAhaarlyColors.current
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    // This composable exists only after an explicit activation in this drawer session.
    LaunchedEffect(Unit) {
        focus.requestFocus()
        keyboard?.show()
    }
    OutlinedTextField(
        value = query, onValueChange = onQueryChange, singleLine = true,
        modifier = Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = "Search chats" },
        placeholder = { Text("Search chats") },
        leadingIcon = { Icon(painterResource(AppIcons.search), null, Modifier.size(20.dp), tint = colors.muted) },
        trailingIcon = if (query.isEmpty()) null else {
            {
                HeaderIcon(AppIcons.close, "Clear search", Modifier) {
                    onQueryChange("")
                    focus.requestFocus()
                }
            }
        },
        shape = MaterialTheme.shapes.medium,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = colors.surfaceRaised, unfocusedContainerColor = colors.surfaceRaised,
            focusedBorderColor = colors.accent, unfocusedBorderColor = colors.border,
            focusedPlaceholderColor = colors.muted, unfocusedPlaceholderColor = colors.muted,
        ),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
    )
}

@Composable
private fun MenuButton(label: String, icon: Int, enabled: Boolean, outlined: Boolean = false, onClick: () -> Unit) {
    val colors = LocalAhaarlyColors.current
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val focused by interactions.collectIsFocusedAsState()
    val shape = MaterialTheme.shapes.medium
    val fill by animateColorAsState(when {
        pressed -> colors.primaryTint
        outlined -> colors.surface
        else -> Color.Transparent
    }, tween(appMotionDuration(120)), label = "Menu row")
    val tint = if (!enabled) colors.muted else if (pressed) colors.accent else colors.ink
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(shape).background(fill)
        .then(when {
            focused -> Modifier.border(2.dp, colors.accent, shape)
            outlined -> Modifier.border(1.dp, colors.borderStrong, shape)
            else -> Modifier
        })
        .clickable(interactionSource = interactions, enabled = enabled, role = Role.Button, onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(icon), null, Modifier.size(24.dp), tint = tint)
        Text(label, style = MaterialTheme.typography.bodyLarge, color = tint)
    }
}
