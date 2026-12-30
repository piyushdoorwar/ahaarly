package com.piyushdoorwar.ahaarly.ui.components

import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.heading
import androidx.annotation.DrawableRes
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.layout.layout
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.R
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

val ScreenContentWidth = 640.dp
internal val LocalHeaderIconColor = compositionLocalOf<Color?> { null }

@Composable
fun AppMark(size: Dp, filled: Boolean) {
    val colors = LocalAhaarlyColors.current
    Surface(
        modifier = Modifier.size(size),
        shape = MaterialTheme.shapes.large,
        color = if (filled) colors.primary else colors.primaryTint,
        contentColor = if (filled) colors.onPrimary else colors.accent,
    ) {
        Box(contentAlignment = Alignment.Center) {
            // The adaptive launcher vector includes a safe zone around the bowl.
            Icon(
                painterResource(R.drawable.ic_launcher_foreground),
                contentDescription = null,
                modifier = Modifier.requiredSize(size * 1.3f),
            )
        }
    }
}

@Composable
fun HeaderIcon(@DrawableRes icon: Int, label: String, onClick: () -> Unit) = HeaderIcon(icon, label, Modifier, onClick = onClick)

@Composable
fun HeaderIcon(
    @DrawableRes icon: Int, label: String, modifier: Modifier, tint: Color? = null, enabled: Boolean = true,
    alignEnd: Boolean = false, endGlyphInset: Dp = 0.dp, glyphSize: Dp = 23.dp, onClick: () -> Unit,
) {
    val colors = LocalAhaarlyColors.current
    val bandTint = LocalHeaderIconColor.current
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    // LK-45: keyboard focus is visible on plain secondary headers as well as bands.
    val focusOutline = if (focused && enabled) Modifier.border(2.dp, bandTint ?: colors.accent, CircleShape) else Modifier
    IconButton(
        onClick = onClick, enabled = enabled, interactionSource = interactions,
        modifier = modifier.size(48.dp).then(focusOutline).semantics { contentDescription = label },
        colors = IconButtonDefaults.iconButtonColors(
            contentColor = tint ?: bandTint ?: colors.ink,
            disabledContentColor = bandTint?.copy(alpha = .48f) ?: colors.muted,
        ),
    ) {
        Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(glyphSize).then(if (alignEnd) Modifier.layout { measurable, constraints ->
                val glyph = measurable.measure(constraints)
                val shift = ((48.dp - glyphSize) / 2 + endGlyphInset).roundToPx()
                layout(glyph.width, glyph.height) { glyph.placeRelative(shift, 0) }
            } else Modifier))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TooltipIconButton(
    @DrawableRes icon: Int, label: String, tint: Color = LocalHeaderIconColor.current ?: LocalAhaarlyColors.current.accent,
    enabled: Boolean = true, modifier: Modifier = Modifier, glyphSize: Dp = 23.dp, onClick: () -> Unit,
) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
    ) {
        HeaderIcon(icon, label, modifier, tint = tint, enabled = enabled, glyphSize = glyphSize, onClick = onClick)
    }
}

/** DESIGN.md dialog header: close X and title on the left, icon actions on the right. */
@Composable
fun DialogHeader(title: String, onClose: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    val focus = rememberModalEntryFocus()
    Row(Modifier.fillMaxWidth().modalEscape(onClose), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
        Text(title, Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.titleLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s),
            verticalAlignment = Alignment.CenterVertically, content = actions)
        // UC-38: close is at the end of every header.
        HeaderIcon(AppIcons.close, "Close", Modifier.focusRequester(focus), onClick = onClose)
    }
}

@Composable
fun PrimaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    pressedScale: Float = com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.PRESSED_SCALE,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = LocalAhaarlyColors.current
    val interaction = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp).pressFeel(interaction, enabled, pressedScale), // LK-64, LK-70
        enabled = enabled,
        interactionSource = interaction,
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.primary,
            contentColor = colors.onPrimary,
            disabledContainerColor = colors.surfaceRaised,
            disabledContentColor = colors.muted,
        ),
        shape = MaterialTheme.shapes.medium,
        content = content,
    )
}
