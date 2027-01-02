package com.piyushdoorwar.ahaarly.ui.day

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val noteDate = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH)

internal const val GO_TO_TODAY = "Go to today"

/** NC-14: where food with no day of its own goes from this chat. */
internal fun pastChatNote(day: LocalDate): String = "Adding to ${day.format(noteDate)}"

/** NC-17 */
internal fun unsavedCardNote(day: LocalDate): String = "${day.format(noteDate)} has food not saved"

/** NC-14: one line above the composer of a past chat. At large text the button goes under the words. */
@Composable
internal fun PastChatNote(day: LocalDate, enabled: Boolean, onToday: () -> Unit, modifier: Modifier = Modifier) {
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
        Text(pastChatNote(day), Modifier.padding(vertical = AhaarlySpacing.xs).semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium, color = LocalAhaarlyColors.current.body)
        TextButton(onClick = onToday, enabled = enabled, modifier = Modifier.heightIn(min = 48.dp)) { Text(GO_TO_TODAY) }
    }
}

/** NC-17: in today's empty chat, the way back to a card of yesterday that was neither saved nor discarded. */
@Composable
internal fun UnsavedCardNote(day: LocalDate, enabled: Boolean, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalAhaarlyColors.current
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = colors.surfaceRaised) {
        Row(Modifier.clickable(enabled = enabled, role = Role.Button, onClickLabel = "Open the unsaved food", onClick = onOpen)
            .heightIn(min = 48.dp).padding(horizontal = AhaarlySpacing.m, vertical = AhaarlySpacing.s),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
            Icon(painterResource(AppIcons.info), null, Modifier.size(20.dp), tint = colors.accent)
            Text(unsavedCardNote(day), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = colors.ink)
        }
    }
}

/** NC-04: how many sheets, photos and recordings are open over the chat; a chat with one is not left at midnight. */
internal val LocalOpenOverChat = staticCompositionLocalOf<MutableIntState?> { null }

@Composable
internal fun HoldsChat(open: Boolean = true) {
    val count = LocalOpenOverChat.current
    if (open && count != null) DisposableEffect(count) {
        count.intValue++
        onDispose { count.intValue-- }
    }
}
