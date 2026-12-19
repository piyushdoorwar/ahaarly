package com.piyushdoorwar.ahaarly.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlyColors
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

/**
 * LK-61, IC-06: the three empty-state drawings. Original, flat, simple shapes in two or three
 * theme colours (primaryTint, accent, muted), so they follow light and dark. TalkBack ignores
 * them, and they never animate.
 */
internal enum class EmptyDrawing { FOOD_LOG, MY_FOODS, DASHBOARD }

@Composable
internal fun EmptyStateDrawing(kind: EmptyDrawing, size: Dp = 96.dp, modifier: Modifier = Modifier) {
    val colors = LocalAhaarlyColors.current
    Canvas(modifier.size(size).clearAndSetSemantics {}) {
        when (kind) {
            EmptyDrawing.FOOD_LOG -> plate(colors)
            EmptyDrawing.MY_FOODS -> jar(colors)
            EmptyDrawing.DASHBOARD -> bowl(colors)
        }
    }
}

/** An empty screen: one drawing above one bodyMedium line, and at most the action the screen already has. */
@Composable
internal fun EmptyState(kind: EmptyDrawing, text: String, modifier: Modifier = Modifier, size: Dp = 96.dp) {
    val colors = LocalAhaarlyColors.current
    Column(modifier.fillMaxWidth().padding(vertical = AhaarlySpacing.l), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)) {
        EmptyStateDrawing(kind, size)
        Text(text, color = colors.muted, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
    }
}

// Each drawing is laid out on a 96 x 96 grid and scaled to the canvas.
private fun DrawScope.u(value: Float) = value * size.minDimension / 96f

/** An empty plate between a fork and a spoon. */
private fun DrawScope.plate(c: AhaarlyColors) {
    val centre = Offset(u(48f), u(50f))
    drawCircle(c.primaryTint, u(30f), centre)
    drawCircle(c.accent, u(30f), centre, style = Stroke(u(3f)))
    drawCircle(c.accent, u(19f), centre, style = Stroke(u(2f)), alpha = .5f)
    // fork
    drawRoundRect(c.muted, Offset(u(8f), u(40f)), Size(u(4f), u(36f)), CornerRadius(u(2f)))
    for (x in listOf(6f, 10f, 14f)) drawLine(c.muted, Offset(u(x), u(22f)), Offset(u(x), u(36f)), u(2f), StrokeCap.Round)
    drawLine(c.muted, Offset(u(6f), u(36f)), Offset(u(14f), u(36f)), u(3f), StrokeCap.Round)
    // spoon
    drawOval(c.muted, Offset(u(81f), u(22f)), Size(u(10f), u(15f)))
    drawRoundRect(c.muted, Offset(u(84f), u(36f)), Size(u(4f), u(40f)), CornerRadius(u(2f)))
}

/** A storage jar with a lid and a leaf label. */
private fun DrawScope.jar(c: AhaarlyColors) {
    drawRoundRect(c.primaryTint, Offset(u(24f), u(26f)), Size(u(48f), u(58f)), CornerRadius(u(12f)))
    drawRoundRect(c.accent, Offset(u(24f), u(26f)), Size(u(48f), u(58f)), CornerRadius(u(12f)), style = Stroke(u(3f)))
    drawRoundRect(c.accent, Offset(u(30f), u(14f)), Size(u(36f), u(12f)), CornerRadius(u(6f)))
    drawOval(c.muted, Offset(u(36f), u(48f)), Size(u(24f), u(14f)))
    drawLine(c.primaryTint, Offset(u(39f), u(55f)), Offset(u(57f), u(55f)), u(2f), StrokeCap.Round)
}

/** A bowl with a little steam. */
private fun DrawScope.bowl(c: AhaarlyColors) {
    drawArc(c.accent, 0f, 180f, useCenter = true, topLeft = Offset(u(14f), u(28f)), size = Size(u(68f), u(52f)))
    drawRoundRect(c.primaryTint, Offset(u(10f), u(50f)), Size(u(76f), u(6f)), CornerRadius(u(3f)))
    drawRoundRect(c.accent, Offset(u(38f), u(80f)), Size(u(20f), u(6f)), CornerRadius(u(3f)))
    for (x in listOf(36f, 48f, 60f)) drawLine(c.muted, Offset(u(x), u(20f)), Offset(u(x), u(40f)), u(3f), StrokeCap.Round)
}
