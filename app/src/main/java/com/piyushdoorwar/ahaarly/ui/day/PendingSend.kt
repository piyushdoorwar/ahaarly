package com.piyushdoorwar.ahaarly.ui.day

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

/** LK-19: presentation only. The draft remains recoverable until the real turn is committed. */
data class PendingSend(val id: String, val chatId: String, val draft: ChatDraft, val fromComposer: Boolean) {
    internal fun visibleIn(openChatId: String, persistedIds: List<String>): Boolean =
        chatId == openChatId && id !in persistedIds
}

@Composable
internal fun PendingSendBubble(pending: PendingSend) {
    val colors = LocalAhaarlyColors.current
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
        pending.draft.photos.chunked(2).forEach { photos ->
            Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                photos.forEach { PhotoThumbnail(it, Modifier.size(96.dp)) }
            }
        }
        // Same shape and padding as the sent bubble, so nothing moves when the message lands.
        if (pending.draft.text.isNotBlank() || pending.draft.change != null) Surface(
            shape = MaterialTheme.shapes.large, color = colors.primaryTint, contentColor = colors.ink,
        ) {
            Column(Modifier.padding(AhaarlySpacing.m), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                pending.draft.change?.let { SentChangeLine(it.title) }
                if (pending.draft.text.isNotBlank()) Text(pending.draft.text.trim())
            }
        }
        Text("Preparing message…", color = colors.muted, style = MaterialTheme.typography.labelSmall)
    }
}
