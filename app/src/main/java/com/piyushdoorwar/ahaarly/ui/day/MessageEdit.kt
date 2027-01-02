package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.ui.components.AskDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import com.piyushdoorwar.ahaarly.core.chat.ChangeReply
import java.io.File
import kotlinx.coroutines.flow.first

internal const val REPLACE_DRAFT_TITLE = "Replace your draft?"

/** FU-07: a composer that holds this is never overwritten without asking. */
internal val ChatDraft.holdsSomething: Boolean get() = text.isNotBlank() || allPhotos.isNotEmpty()

/** FU-07: a sent message as a new draft; FR-07: [unanswered] is the message it replaces once it is sent. */
internal fun editedDraft(text: String?, photos: List<File>, unanswered: String?, change: ChangeReply? = null): ChatDraft =
    ChatDraft(text = text.orEmpty(), photos = photos, replaces = unanswered, change = change)

/** FU-12: an unsent draft from before the strip, which held the entry IDs in its text. */
internal fun ChatDraft.withoutTypedReference(): ChatDraft = if (change != null) this
    else ChangeReply.legacy(text)?.let { copy(text = it.words, change = it.change) } ?: this

/** FR-07: a composer I emptied is no longer the correction of an older message. */
internal fun ChatDraft.keepingReplaced(): ChatDraft = if (replaces != null && !holdsSomething) copy(replaces = null) else this

/**
 * NC-15: the drafts after **Go to today**, or null when each chat keeps its own: today's draft is not empty,
 * there is nothing to take along, or the draft is about an entry or a message of its own chat.
 */
internal fun draftsMovedTo(drafts: Map<String, ChatDraft>, from: String, today: String): Map<String, ChatDraft>? {
    val draft = drafts[from] ?: return null
    val waiting = drafts[today]
    if (from == today || !draft.holdsSomething || draft.change != null || draft.replaces != null) return null
    if (waiting != null && (waiting.holdsSomething || waiting.referenceText.isNotBlank() || waiting.change != null)) return null
    return drafts - from + (today to draft)
}

/**
 * FU-07, FR-07: puts one of my messages back in the composer and focuses it. Nothing is sent, and
 * a draft already there is replaced only after I say so. [stage] calls back once the draft is set.
 */
@Composable
internal fun rememberMessageEdit(
    chat: String, draft: ChatDraft, composer: FocusRequester, stage: (id: String, done: () -> Unit) -> Unit,
): (String) -> Unit {
    var asking by remember(chat) { mutableStateOf<String?>(null) }
    var staged by remember(chat) { mutableIntStateOf(0) }
    val keyboard = LocalSoftwareKeyboardController.current
    val window = LocalWindowInfo.current
    LaunchedEffect(staged) {
        if (staged == 0) return@LaunchedEffect
        // The sheet or question that led here closes first and hands its focus back.
        snapshotFlow { window.isWindowFocused }.first { it }
        repeat(6) { withFrameNanos { } }
        composer.requestFocus()
        keyboard?.show()
    }
    val start: (String) -> Unit = { id -> stage(id) { staged++ } }
    asking?.let { id ->
        AskDialog(
            onDismissRequest = { asking = null },
            title = { Text(REPLACE_DRAFT_TITLE) },
            confirmButton = { TextButton(onClick = { asking = null; start(id) }) { Text("Replace") } },
            dismissButton = { TextButton(onClick = { asking = null }) { Text("Keep draft") } },
        )
    }
    return { id -> if (draft.holdsSomething) asking = id else start(id) }
}
