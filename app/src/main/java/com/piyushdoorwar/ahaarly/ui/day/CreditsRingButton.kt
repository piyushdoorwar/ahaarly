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
import androidx.compose.runtime.setValue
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
import kotlin.math.roundToInt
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
    // LK-80: when credits are added the ring sweeps from the old share to the new one while the
    // figure counts up (600ms, standard). A drop as credits are used moves at once.
    val shown = rememberCreditsSweep(ring.percent)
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
                    val percent = if (ring.percent == null) 0f else shown.value
                    if (percent > 0f) drawArc(tone, -90f, 360f * percent / 100f, useCenter = false, topLeft = topLeft,
                        size = arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                }
                ring.percent?.let {
                    Text(shown.value.roundToInt().toString(), color = tone, fontSize = numberSize, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, softWrap = false)
                }
            }
            // HA-48: a waiting voucher adds a small accent dot at the ring's top end; the label says it too.
            if (ring.voucherWaiting) {
                val accent = colors.accent
                Canvas(Modifier.size(28.dp)) {
                    val r = 3.5.dp.toPx()
                    drawCircle(accent, r, androidx.compose.ui.geometry.Offset(size.width - r, r))
                }
            }
        }
    }
}

/** LK-80: a rise sweeps over 600ms; a fall, the first value and motion off move at once. */
internal fun creditsSweeps(from: Float?, to: Float, motion: Boolean): Boolean = motion && from != null && to > from

@Composable
private fun rememberCreditsSweep(percent: Int?): androidx.compose.animation.core.Animatable<Float, androidx.compose.animation.core.AnimationVector1D> {
    val motion = com.piyushdoorwar.ahaarly.ui.components.appMotionEnabled()
    val shown = remember { androidx.compose.animation.core.Animatable((percent ?: 0).toFloat()) }
    var last by remember { androidx.compose.runtime.mutableStateOf<Float?>(percent?.toFloat()) }
    androidx.compose.runtime.LaunchedEffect(percent) {
        val target = (percent ?: return@LaunchedEffect).toFloat()
        val sweeps = creditsSweeps(last, target, motion)
        last = target
        if (sweeps) shown.animateTo(target, com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.inPlace(
            com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.CREDITS))
        else shown.snapTo(target)
    }
    return shown
}
