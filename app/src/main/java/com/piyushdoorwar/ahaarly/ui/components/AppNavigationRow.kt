package com.piyushdoorwar.ahaarly.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

/** LK-43: one accessible navigation action, plain leading glyph and visible trailing chevron. */
@Composable
internal fun AppNavigationRow(
    title: String,
    onClick: () -> Unit,
    detail: String? = null,
    @DrawableRes icon: Int? = null,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAhaarlyColors.current
    val shape = MaterialTheme.shapes.medium
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val page = LocalPageReturn.current
    Row(
        modifier.takesFocusBack(title).fillMaxWidth().heightIn(min = 56.dp).pressFeel(interactions, enabled).clip(shape)
            .then(if (focused) Modifier.border(2.dp, colors.accent, shape) else Modifier)
            .clickable(interactionSource = interactions, enabled = enabled, role = Role.Button, onClick = { page?.opener = title; onClick() })
            .padding(vertical = AhaarlySpacing.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.m),
    ) {
        icon?.let { glyph ->
            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                Icon(painterResource(glyph), null, Modifier.size(20.dp), tint = if (enabled) colors.ink else colors.muted) // LK-56
            }
        }
        CompactInfoGroup(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = if (enabled) colors.ink else colors.muted)
            detail?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.muted) }
        }
        Icon(painterResource(AppIcons.next), null, Modifier.size(20.dp), tint = colors.muted)
    }
}
