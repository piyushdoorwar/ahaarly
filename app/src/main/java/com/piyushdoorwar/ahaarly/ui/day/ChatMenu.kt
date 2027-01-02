package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.ui.components.LimitedTextField
import com.piyushdoorwar.ahaarly.core.text.TextLimit
import com.piyushdoorwar.ahaarly.ui.components.ActionSheet
import com.piyushdoorwar.ahaarly.ui.components.ActionSheetRow
import com.piyushdoorwar.ahaarly.ui.components.AskDialog
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.components.modalEscape
import com.piyushdoorwar.ahaarly.ui.components.rememberModalEntryFocus
import com.piyushdoorwar.ahaarly.ui.components.rememberModalFocusOwner
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.core.chat.ChatSearchDates
import com.piyushdoorwar.ahaarly.data.db.Conversation
import com.piyushdoorwar.ahaarly.ui.components.ActivityProgress
import com.piyushdoorwar.ahaarly.ui.components.AppMark
import com.piyushdoorwar.ahaarly.ui.components.HeaderIcon
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf

@Composable
internal fun ChatMenu(vm: DayViewModel, close: () -> Unit, drawerOpen: Boolean) {
    val chats by vm.conversations.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()
    val drafts by vm.drafts.collectAsStateWithLifecycle()
    val action by vm.action.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    // A new drawer session always starts with a non-editable search activation control.
    var searchSession by remember(drawerOpen) { mutableStateOf(DrawerSearchSession(drawerOpen)) }
    var renaming by remember { mutableStateOf<Conversation?>(null) }
    // LK-102: the chat being deleted, and whether it may go (null while checking).
    var deleting by remember { mutableStateOf<Conversation?>(null) }
    var deletable by remember { mutableStateOf<Boolean?>(null) }
    var pickingDay by remember { mutableStateOf(false) }
    val renameFocus = rememberModalFocusOwner()
    val drawerFallback = remember { FocusRequester() }
    renameFocus.RestoreWhenClosed(renaming != null || deleting != null || !drawerOpen)
    val colors = LocalAhaarlyColors.current
    val search = query.trim()
    // APP-34: debounce message search so Room's full-scan query does not run on every keystroke.
    var debouncedSearch by remember { mutableStateOf("") }
    LaunchedEffect(search) {
        if (search.isEmpty()) {
            debouncedSearch = ""
        } else {
            delay(200)
            debouncedSearch = search
        }
    }
    val searchFlow = remember(debouncedSearch) { if (debouncedSearch.isEmpty()) flowOf(emptyList()) else vm.search(debouncedSearch) }
    val hits = key(debouncedSearch) { searchFlow.collectAsStateWithLifecycle(initialValue = emptyList()).value }
    val locale = LocalConfiguration.current.locales[0]
    val dateSearch = remember(locale) { ChatSearchDates(locale) }
    val zone = ZoneId.systemDefault()
    // NC-02: today's chat and unsent drafts show here too; a search looks through stored chats only (NC-18).
    val drafted = draftedDays(drafts)
    val shownChats = remember(chats, zone, drafted, search, dateSearch, today) {
        if (search.isEmpty()) chatMenuRows(chats, drafted, today, zone) else storedChatRows(chats, zone).filter { (chat, date) ->
            chat.title.contains(search, ignoreCase = true) || dateSearch.matches(date, search, today)
        }
    }

    Column(Modifier.fillMaxHeight().padding(start = AhaarlySpacing.l, end = AhaarlySpacing.l, top = AhaarlySpacing.s).navigationBarsPadding().imePadding()) {
        // NV-04: the chat drawer holds the Ahaarly heading, the search, New chat and the conversation list.
        Column {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp),
                horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.m), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(DrawerLeadingSlot.dp), contentAlignment = Alignment.Center) {
                    AppMark(36.dp, filled = true)
                }
                Text("Ahaarly", Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleMedium, color = colors.ink)
            }
            Column(Modifier.padding(top = AhaarlySpacing.s), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                Box(Modifier.focusRequester(drawerFallback)) {
                    if (searchSession.editing) ChatSearchField(query, onQueryChange = { query = it })
                    else ChatSearchActivation(query, onActivate = { searchSession = searchSession.activate() },
                        onClear = { query = "" })
                }
                MenuButton("New chat", AppIcons.newChat, !action.busy) { vm.newChat(); close() }
            }
            // MN-05: any past day opens from here, whether or not it has a chat yet.
            Row(Modifier.fillMaxWidth().padding(top = AhaarlySpacing.s), verticalAlignment = Alignment.CenterVertically) {
                Text("Chats", Modifier.weight(1f), color = colors.muted, style = MaterialTheme.typography.labelMedium)
                HeaderIcon(AppIcons.calendar, "Open a day", Modifier, tint = colors.ink, enabled = !action.busy) { pickingDay = true }
            }
        }
        LazyColumn(Modifier.weight(1f)) {
            items(shownChats, key = { it.chat.id }) { (chat, date, stored) ->
                val day = chat.daily_date?.let(LocalDate::parse)
                var options by remember { mutableStateOf(false) }
                val rowFocus = remember { FocusRequester() }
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
                }, com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.inPlace(appMotionDuration(com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.SMALL)), label = "Chat row")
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
                            .focusRequester(rowFocus)
                            .onPreviewKeyEvent { event ->
                                val contextKey = event.key == Key(android.view.KeyEvent.KEYCODE_MENU) ||
                                    (event.key == Key.F10 && event.isShiftPressed)
                                if (stored && !action.busy && event.type == KeyEventType.KeyDown && contextKey) {
                                    options = true
                                    true
                                } else false
                            }
                            .pointerInput(action.busy, stored) {
                                if (stored && !action.busy) awaitPointerEventScope {
                                    while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                        if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                                            event.changes.forEach { it.consume() }
                                            options = true
                                        }
                                    }
                                }
                            }
                            .combinedClickable(interactionSource = pointer, enabled = !action.busy, role = Role.Button,
                                onLongClickLabel = "Chat options".takeIf { stored }, onLongClick = { options = true }.takeIf { stored }, onClick = { vm.openChat(chat.id); close() })
                            .semantics { this.selected = current }
                            .heightIn(min = 48.dp).padding(top = AhaarlySpacing.s, bottom = AhaarlySpacing.s),
                        horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.m), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(DrawerLeadingSlot.dp), contentAlignment = Alignment.Center) {
                            if (day == null) Icon(painterResource(AppIcons.chat), null, Modifier.size(24.dp), tint = iconColor)
                            else CalendarDayIcon(day.dayOfMonth, iconColor)
                        }
                        Column(Modifier.weight(1f)) {
                            val label = dateSearch.label(date)
                            Text(chat.title.ifEmpty { label }, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (current) FontWeight.Medium else null,
                                color = if (current) colors.onPrimary else iconColor)
                            Text(when {
                                stored -> if (date == today) "Today · $label" else label
                                date == today -> label
                                else -> DRAFT_ONLY
                            },
                                style = MaterialTheme.typography.labelSmall, color = if (current) colors.onPrimary else colors.muted)
                        }
                    }
                    // NC-18: nothing is stored for an empty chat, so there is nothing to rename or delete.
                    if (stored) Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                        // LK-102: the More button shows at all times, not only on hover or focus.
                        IconButton(onClick = { options = true }, enabled = !action.busy) {
                            Icon(painterResource(AppIcons.more), "Options for ${chat.title}", Modifier.size(20.dp), tint = iconColor)
                        }
                        // UC-25: the shared action sheet, as for any item.
                        if (options) ActionSheet(onDismiss = { options = false }, title = chat.title) {
                            ActionSheetRow("Rename", icon = AppIcons.edit) {
                                renameFocus.capture(rowFocus, drawerFallback)
                                options = false
                                renaming = chat
                            }
                            ActionSheetRow("Delete chat", icon = AppIcons.delete, danger = true, enabled = !action.busy) {
                                renameFocus.capture(rowFocus, drawerFallback)
                                options = false
                                deletable = null
                                deleting = chat
                                vm.chatDeletable(chat.id) { deletable = it }
                            }
                        }
                    }
                }
            }
            if (search.isNotEmpty()) {
                items(hits, key = { it.message_id }) { hit ->
                    val excerpt = com.piyushdoorwar.ahaarly.core.chat.ChangeReply.withoutReference(hit.excerpt) // FU-12
                    val from = (excerpt.indexOf(search, ignoreCase = true) - 28).coerceAtLeast(0)
                    Column(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(enabled = !action.busy, role = Role.Button, onClickLabel = "Open matching chat message") {
                        vm.openChat(hit.chat_id, hit.message_id)
                        close()
                    }.padding(AhaarlySpacing.m)) {
                        Text(hit.title, style = MaterialTheme.typography.titleSmall)
                        Text(excerpt.drop(from).take(140), color = colors.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (shownChats.isEmpty() && hits.isEmpty()) item {
                    Text("No matching chats.", Modifier.padding(AhaarlySpacing.m), color = colors.muted)
                }
            }
        }
    }
    if (pickingDay) com.piyushdoorwar.ahaarly.ui.components.DayPickerDialog(com.piyushdoorwar.ahaarly.core.time.ChatDay.foodDay(selected.daily, today), today,
        onPick = { day -> pickingDay = false; vm.openDay(day); close() }, onDismiss = { pickingDay = false })
    renaming?.let { chat ->
        var state by remember(chat.id) { mutableStateOf(RenameChatState(chat.title)) }
        RenameChatDialog(
            state = state,
            onEdit = { state = state.edit(it) },
            onSuggest = {
                if (!state.busy) {
                    state = state.beginSuggestion()
                    vm.suggestTitle(chat.id) { title, error ->
                        state = state.finishSuggestion(title, error)
                    }
                }
            },
            onSave = {
                if (state.canSave) {
                    state = state.beginSave()
                    vm.rename(chat.id, state.name) { error ->
                        if (error == null) renaming = null
                        else state = state.saveFailed(error)
                    }
                }
            },
            onDismiss = { renaming = null },
        )
    }
    deleting?.let { chat ->
        var busy by remember(chat.id) { mutableStateOf(false) }
        var error by remember(chat.id) { mutableStateOf<String?>(null) }
        val dismiss = { if (!busy) { deleting = null } }
        AskDialog(
            onDismissRequest = dismiss,
            title = { Text(if (deletable == false) "Keep ${chat.title}" else "Delete ${chat.title}?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                    Text(when (deletable) {
                        null -> "Checking this chat…"
                        false -> CHAT_HAS_SAVED_ITEMS
                        true -> CHAT_DELETE_BODY
                    })
                    error?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.warning) }
                }
            },
            confirmButton = {
                if (deletable == true) TextButton(enabled = !busy && !action.busy, onClick = {
                    busy = true
                    vm.deleteChat(chat.id) { failure ->
                        busy = false
                        if (failure == null) deleting = null else error = failure
                    }
                }) { Text(if (busy) "Deleting…" else "Delete", color = colors.danger) }
                else if (deletable == false) TextButton(onClick = dismiss) { Text("OK") }
            },
            dismissButton = { if (deletable != false) TextButton(enabled = !busy, onClick = dismiss) { Text("Cancel") } },
        )
    }
}

/** NC-02: under the date of an unused day whose chat holds a draft. */
internal const val DRAFT_ONLY = "Not sent yet"
internal const val CHAT_DELETE_BODY =
    "This removes its messages and photos from this phone and from your next Drive backup. It can't be undone."
internal const val CHAT_HAS_SAVED_ITEMS =
    "This chat has saved food or drinks, so it stays. Delete them in the Food log first if you want the chat gone."
internal const val CHAT_DELETE_BUSY = "Wait for the current action to finish."
internal const val CHAT_DELETE_FAILED = "Couldn't delete this chat. Try again."

/** LK-21/MN-03: enter keyboard focus on Cancel without opening the IME.
 * Native modal isolation remains authoritative; Escape, Back and Cancel share the saving guard. */
@Composable
internal fun RenameChatDialog(
    state: RenameChatState,
    onEdit: (String) -> Unit,
    onSuggest: () -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalAhaarlyColors.current
    val dismiss = { if (!state.saving) onDismiss() }
    AskDialog(onDismissRequest = dismiss, modifier = Modifier.modalEscape(dismiss), title = { Text("Rename chat") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                    LimitedTextField(state.name, onEdit, limit = TextLimit.SHORT_NAME, label = { Text("Title") },
                        enabled = !state.busy, singleLine = true, isError = state.saveBlocker != null, trailingIcon = {
                            if (state.suggesting) ActivityProgress(Modifier.size(20.dp))
                            else IconButton(enabled = !state.busy, onClick = onSuggest) {
                                Icon(painterResource(AppIcons.sparkle), "Suggest a title", tint = colors.accent)
                            }
                        })
                    if (state.saving) Text("Saving…", style = MaterialTheme.typography.bodySmall)
                    state.problem?.let { Text(it, color = colors.warning, style = MaterialTheme.typography.bodySmall) }
                    state.saveBlocker?.let { Text(it, color = colors.warning, style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
                }
            },
            confirmButton = { TextButton(enabled = state.canSave,
                modifier = Modifier.semantics { state.saveBlocker?.let { stateDescription = it } }, onClick = onSave,
            ) { Text(if (state.saving) "Saving…" else "Save") } },
            dismissButton = {
                val entry = rememberModalEntryFocus()
                TextButton(enabled = !state.saving, onClick = dismiss, modifier = Modifier.focusRequester(entry)) { Text("Cancel") }
            })
}

/** Resting search is a button, not a text editor: automatic focus cannot start the IME. */
@Composable
private fun ChatSearchActivation(query: String, onActivate: () -> Unit, onClear: () -> Unit) {
    val colors = LocalAhaarlyColors.current
    val shape = MaterialTheme.shapes.medium
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(shape).background(colors.surfaceRaised)
        .then(if (focused) Modifier.border(2.dp, colors.accent, shape) else Modifier.border(1.dp, colors.fieldBorder, shape)),
        verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).heightIn(min = 56.dp).clickable(
            interactionSource = interaction, role = Role.Button, onClickLabel = "Edit search", onClick = onActivate,
        ).semantics { contentDescription = "Search chats" }.padding(end = AhaarlySpacing.s),
            horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.m), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(DrawerLeadingSlot.dp), contentAlignment = Alignment.Center) {
                Icon(painterResource(AppIcons.search), null, Modifier.size(24.dp), tint = colors.muted)
            }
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
    var focused by remember { mutableStateOf(false) }
    val shape = MaterialTheme.shapes.medium
    val textStyle = MaterialTheme.typography.bodyLarge
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(shape).background(colors.surfaceRaised)
        .then(if (focused) Modifier.border(2.dp, colors.accent, shape) else Modifier),
        verticalAlignment = Alignment.CenterVertically) {
        BasicTextField(
            value = query, onValueChange = onQueryChange, singleLine = true,
            modifier = Modifier.weight(1f).focusRequester(focus).onFocusChanged { focused = it.isFocused }
                .semantics { contentDescription = "Search chats" },
            textStyle = textStyle.copy(color = colors.ink),
            cursorBrush = SolidColor(colors.accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
            decorationBox = { innerTextField ->
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(end = AhaarlySpacing.s),
                    horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.m),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(DrawerLeadingSlot.dp), contentAlignment = Alignment.Center) {
                        Icon(painterResource(AppIcons.search), null, Modifier.size(24.dp), tint = colors.muted)
                    }
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) Text("Search chats", color = colors.muted, style = textStyle)
                        innerTextField()
                    }
                }
            },
        )
        if (query.isNotEmpty()) HeaderIcon(AppIcons.close, "Clear search", Modifier) {
            onQueryChange("")
            focus.requestFocus()
        }
    }
}

@Composable
private fun MenuButton(label: String, icon: Int, enabled: Boolean, onClick: () -> Unit) {
    val colors = LocalAhaarlyColors.current
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val focused by interactions.collectIsFocusedAsState()
    val shape = MaterialTheme.shapes.medium
    val fill by animateColorAsState(when {
        pressed -> colors.primaryTint
        else -> Color.Transparent
    }, com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.inPlace(appMotionDuration(com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.SMALL)), label = "Menu row")
    val tint = if (!enabled) colors.muted else if (pressed) colors.accent else colors.ink
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(shape).background(fill)
        .then(if (focused) Modifier.border(2.dp, colors.accent, shape) else Modifier)
        .clickable(interactionSource = interactions, enabled = enabled, role = Role.Button, onClick = onClick)
        .padding(end = AhaarlySpacing.s, top = AhaarlySpacing.xs, bottom = AhaarlySpacing.xs),
        horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.m), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(DrawerLeadingSlot.dp), contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), null, Modifier.size(24.dp), tint = tint)
        }
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = tint)
    }
}
