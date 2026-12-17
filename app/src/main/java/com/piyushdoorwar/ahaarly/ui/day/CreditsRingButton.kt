package com.piyushdoorwar.ahaarly.ui.day

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.core.credits.CreditsRing
import com.piyushdoorwar.ahaarly.core.credits.CreditsRingState
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

/**
 * NV-12: a 28dp ring in a 48dp target showing the share of credits left. The number is a
 * fixed-size icon annotation (like the calendar day, MN-01); the label and tooltip carry the
 * state and follow the Text setting.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CreditsRingButton(ring: CreditsRing, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalAhaarlyColors.current
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val tone = when (ring.state) {
        CreditsRingState.Ok -> colors.accent
        CreditsRingState.Low -> colors.warning
        CreditsRingState.None -> colors.danger
        CreditsRingState.Unknown -> colors.muted
    }
    val track = if (ring.state == CreditsRingState.None) colors.danger else colors.border
    // Fixed size: 10dp of text whatever the font scale, since the label carries the meaning.
    val numberSize = with(LocalDensity.current) { 10.dp.toSp() }
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(ring.label) } },
        state = rememberTooltipState(),
    ) {
        IconButton(
            onClick = onClick, interactionSource = interactions,
            modifier = modifier.size(48.dp)
                .then(if (focused) Modifier.border(2.dp, colors.accent, CircleShape) else Modifier)
                .semantics { contentDescription = ring.label; role = Role.Button },
        ) {
            Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(28.dp)) {
                    val stroke = 3.dp.toPx()
                    val inset = stroke / 2
                    val arcSize = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke)
                    val topLeft = androidx.compose.ui.geometry.Offset(inset, inset)
                    drawArc(track, 0f, 360f, useCenter = false, topLeft = topLeft, size = arcSize, style = Stroke(stroke))
                    val percent = ring.percent ?: 0
                    if (percent > 0) drawArc(tone, -90f, 360f * percent / 100f, useCenter = false, topLeft = topLeft,
                        size = arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                }
                ring.percent?.let {
                    Text(it.toString(), color = tone, fontSize = numberSize, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, softWrap = false)
                }
            }
        }
    }
}
