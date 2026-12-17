package com.piyushdoorwar.ahaarly.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlyShapeTokens
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

internal fun LazyListScope.pageBand(
    title: String, description: String, onBack: (() -> Unit)?, actions: @Composable () -> Unit = {},
) {
    item(key = "page-band") {
        val colors = LocalAhaarlyColors.current
        val shape = AhaarlyShapeTokens.band
        Box(Modifier.fillMaxWidth().padding(top = AhaarlySpacing.s).clip(shape)) {
            Canvas(Modifier.matchParentSize()) {
                drawRect(Brush.linearGradient(listOf(colors.bandStart, colors.bandEnd),
                    start = Offset.Zero, end = Offset(size.width, size.width * 0.577f)))
                val highlight = colors.bandHighlight
                val right = size.width
                drawCircle(highlight, 40.dp.toPx(), Offset(right + 19.dp.toPx(), size.height + 32.dp.toPx()),
                    style = Stroke(10.dp.toPx()))
                drawCircle(colors.primaryTint.copy(alpha = .15f), 42.dp.toPx(), Offset(right - 83.dp.toPx(), -32.dp.toPx()))
                drawCircle(colors.onBand.copy(alpha = .2f), 24.dp.toPx(), Offset(right + 2.dp.toPx(), 19.dp.toPx()),
                    style = Stroke(1.dp.toPx()))
                val glow = Offset(0f, 0f)
                drawCircle(Brush.radialGradient(listOf(highlight.copy(alpha = .1f), highlight.copy(alpha = 0f)),
                    center = glow, radius = 64.dp.toPx()), 64.dp.toPx(), glow)
            }
            CompositionLocalProvider(LocalContentColor provides colors.onBand, LocalHeaderIconColor provides colors.onBand) {
                Row(Modifier.fillMaxWidth().padding(AhaarlySpacing.m), horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s),
                    verticalAlignment = Alignment.CenterVertically) {
                    // NV-02: a tab's own screen is a destination and has no Back arrow.
                    if (onBack != null) HeaderIcon(AppIcons.back, "Back", onBack)
                    CompactInfoGroup(Modifier.weight(1f)) {
                        Text(buildAnnotatedString {
                            append(title.substringBefore(' '))
                            val rest = title.substringAfter(' ', "")
                            if (rest.isNotEmpty()) withStyle(SpanStyle(color = colors.bandHighlight)) { append(" $rest") }
                        }, Modifier.semantics { heading() }, color = colors.onBand, style = MaterialTheme.typography.titleLarge)
                        Text(description, color = colors.onBand.copy(alpha = .85f),
                            style = MaterialTheme.typography.bodyMedium)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s),
                        verticalAlignment = Alignment.CenterVertically) { actions() }
                }
            }
        }
    }
}

@Composable
internal fun PinnedPageBar(
    title: String, state: LazyListState, onBack: (() -> Unit)?,
    modifier: Modifier = Modifier, subtitle: String? = null, actions: @Composable () -> Unit = {},
) {
    val colors = LocalAhaarlyColors.current
    val pinned by remember(state) { derivedStateOf { state.firstVisibleItemIndex > 0 } }
    // LK-04: drawn over the list (callers put it in a Box after the list), so it takes no layout space
    // and the content does not jump when it fades in.
    val duration = appMotionDuration(150)
    AnimatedVisibility(pinned, modifier, enter = fadeIn(tween(duration)), exit = fadeOut(tween(duration))) {
        Row(Modifier.widthIn(max = ScreenContentWidth).fillMaxWidth().background(colors.background)
            .padding(horizontal = AhaarlySpacing.l, vertical = AhaarlySpacing.xs), horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s),
            verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) HeaderIcon(AppIcons.back, "Back", onBack)
            CompactInfoGroup(Modifier.weight(1f)) {
                Text(title, Modifier.semantics { heading() }, color = colors.ink, style = MaterialTheme.typography.titleLarge)
                if (subtitle != null) Text(subtitle, color = colors.muted, style = MaterialTheme.typography.bodySmall)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s),
                verticalAlignment = Alignment.CenterVertically) { actions() }
        }
    }
}

@Composable
internal fun IconTile(@DrawableRes icon: Int, compact: Boolean = false) {
    val colors = LocalAhaarlyColors.current
    Box(Modifier.size(if (compact) 32.dp else 40.dp).background(colors.primaryTint, MaterialTheme.shapes.medium),
        contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), null, Modifier.size(if (compact) 18.dp else 20.dp), tint = colors.accent)
    }
}

@Composable
internal fun InteractiveCard(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = LocalAhaarlyColors.current
    val shape = MaterialTheme.shapes.large
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val underline by animateFloatAsState(if (pressed || focused) 1f else 0f, tween(appMotionDuration(120)), label = "Card highlight")
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp).clip(shape).background(colors.surfaceRaised)
        .then(if (focused) Modifier.border(2.dp, colors.accent, shape) else Modifier)
        .clickable(interactionSource = interaction, enabled = enabled, role = Role.Button, onClick = onClick)
        .drawWithContent {
            drawContent()
            val thickness = 3.dp.toPx()
            drawRect(colors.accent, Offset(0f, size.height - thickness), Size(size.width, thickness), alpha = underline)
        }.padding(AhaarlySpacing.l),
        verticalAlignment = Alignment.CenterVertically, content = content)
}

@Composable
internal fun StatusBadge(label: String, tint: Color, fill: Color = tint.copy(alpha = .1f)) {
    Text(label, Modifier.background(fill, AhaarlyShapeTokens.pill)
        .padding(horizontal = AhaarlySpacing.s, vertical = AhaarlySpacing.xxs), color = tint, style = MaterialTheme.typography.labelSmall)
}
