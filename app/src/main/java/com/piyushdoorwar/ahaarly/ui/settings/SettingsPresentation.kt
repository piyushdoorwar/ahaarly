package com.piyushdoorwar.ahaarly.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.components.CompactInfoGroup
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

/** LK-49: filled summary, no decorative border. */
@Composable
internal fun SettingsStatusCard(content: @Composable ColumnScope.() -> Unit) {
    val colors = LocalAhaarlyColors.current
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = colors.surfaceRaised) {
        Column(Modifier.padding(AhaarlySpacing.l), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.m), content = content)
    }
}

@Composable
internal fun SettingsDisclosure(label: String, expanded: Boolean, onClick: () -> Unit) {
    val colors = LocalAhaarlyColors.current
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick)
        .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)) {
        Text(label, Modifier.weight(1f), color = colors.ink, style = MaterialTheme.typography.titleMedium)
        Icon(painterResource(AppIcons.next), null, Modifier.size(20.dp).rotate(if (expanded) 270f else 90f), tint = colors.muted)
    }
}

/** LK-50: static contextual information, not a separate interactive target. */
@Composable
internal fun SettingsInfoNote(text: String) {
    val colors = LocalAhaarlyColors.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s),
        verticalAlignment = Alignment.Top) {
        Icon(painterResource(AppIcons.info), null, Modifier.padding(top = 1.dp).size(16.dp), tint = colors.muted)
        Text(text, Modifier.weight(1f), color = colors.muted, style = MaterialTheme.typography.bodySmall)
    }
}

/** LK-51: associated title and supporting text share natural line spacing. */
@Composable
internal fun SettingsHeadingText(title: String, subtitle: String?, modifier: Modifier = Modifier) {
    val colors = LocalAhaarlyColors.current
    CompactInfoGroup(modifier) {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = colors.ink)
        if (subtitle != null) Text(subtitle, color = colors.muted, style = MaterialTheme.typography.bodyMedium)
    }
}
