package com.piyushdoorwar.ahaarly.ui.day

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.core.chat.ChangeReply
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

/** FU-08, FU-10: the strip as the composer shows it; [gone] says why the message cannot go. */
data class ComposerChange(val title: String, val gone: String? = null) {
    companion object {
        /** [logged] is null until the phone has read the entries; the attached names stand in. */
        fun of(change: ChangeReply?, logged: Map<String, String>?): ComposerChange? = when {
            change == null -> null
            logged == null -> ComposerChange(change.title)
            else -> change.current(logged)?.let { ComposerChange(it.title) } ?: ComposerChange(change.title, change.goneReason)
        }
    }
}

/** FU-08: what I am changing, by name, above the words I type. */
@Composable
internal fun ComposerChangeStrip(title: String, enabled: Boolean, onRemove: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalAhaarlyColors.current
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = colors.surfaceRaised) {
        Row(Modifier.padding(start = AhaarlySpacing.m), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
            ChangeTitle(title, ChangeReply.announcement(title), Modifier.weight(1f), live = true)
            IconButton(onClick = onRemove, enabled = enabled, modifier = Modifier.size(48.dp)) {
                Icon(painterResource(AppIcons.close), ChangeReply.removeLabel(title), Modifier.size(20.dp), tint = colors.muted)
            }
        }
    }
}

/** FU-09: the same line above my sent words. */
@Composable
internal fun SentChangeLine(title: String, modifier: Modifier = Modifier) {
    Surface(modifier, shape = MaterialTheme.shapes.medium, color = LocalAhaarlyColors.current.surface) {
        ChangeTitle(title, ChangeReply.sentLabel(title),
            Modifier.heightIn(min = 36.dp).padding(horizontal = AhaarlySpacing.m, vertical = AhaarlySpacing.s))
    }
}

@Composable
private fun ChangeTitle(title: String, spoken: String, modifier: Modifier, live: Boolean = false) {
    val colors = LocalAhaarlyColors.current
    Row(modifier.clearAndSetSemantics {
        contentDescription = spoken
        if (live) liveRegion = LiveRegionMode.Polite
    }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
        Icon(painterResource(AppIcons.edit), null, Modifier.size(20.dp), tint = colors.accent)
        Text(title, Modifier.weight(1f, fill = false), color = colors.body, style = MaterialTheme.typography.labelLarge,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
