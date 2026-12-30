package com.piyushdoorwar.ahaarly.ui.components

import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlyColors
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import kotlin.math.PI
import kotlin.math.sin

/**
 * LK-61, IC-06: the three empty-state drawings. Original, flat, simple shapes in two or three
 * theme colours (primaryTint, accent, muted), so they follow light and dark. TalkBack ignores
 * them. The Food log's cutlery and the bowl's steam move.
 */
internal enum class EmptyDrawing { FOOD_LOG, MY_FOODS, DASHBOARD }

@Composable
internal fun EmptyStateDrawing(kind: EmptyDrawing, size: Dp = 96.dp, modifier: Modifier = Modifier) {
    val colors = LocalAhaarlyColors.current
    val step = if (kind == EmptyDrawing.FOOD_LOG && appMotionEnabled()) cutleryStep() else null
    val steam = if (kind == EmptyDrawing.DASHBOARD && appMotionEnabled()) steamPhase() else null
    Canvas(modifier.size(size).clearAndSetSemantics {}) {
        when (kind) {
            // Read while drawing, so a move redraws the canvas and nothing recomposes.
            EmptyDrawing.FOOD_LOG -> plate(colors, step?.value ?: 0f)
            EmptyDrawing.MY_FOODS -> jar(colors)
            EmptyDrawing.DASHBOARD -> bowl(colors, steam?.value)
        }
    }
}

/** Where one piece of cutlery is on the 96 x 96 grid: its middle, and its turn from upright. */
internal data class CutleryPose(val x: Float, val y: Float, val turn: Float)

/** LK-61: table-manners positions as (fork, knife), starting set beside the plate. */
internal val CutleryPositions = listOf(
    CutleryPose(8f, 50f, 0f) to CutleryPose(88f, 50f, 0f), // set
    CutleryPose(39f, 53f, 35f) to CutleryPose(57f, 53f, -35f), // resting
    CutleryPose(48f, 50f, 0f) to CutleryPose(48f, 50f, 90f), // ready for the next course
    CutleryPose(43f, 50f, 0f) to CutleryPose(53f, 50f, 0f), // finished
)

/** The pose [step] of the way round: whole numbers are the positions, between them a straight move. */
internal fun cutleryPoses(step: Float): Pair<CutleryPose, CutleryPose> {
    val from = step.toInt()
    val share = AhaarlyMotion.Standard.transform((step - from).coerceIn(0f, 1f))
    val a = CutleryPositions[from % CutleryPositions.size]
    val b = CutleryPositions[(from + 1) % CutleryPositions.size]
    fun mix(p: CutleryPose, q: CutleryPose) =
        CutleryPose(p.x + (q.x - p.x) * share, p.y + (q.y - p.y) * share, p.turn + (q.turn - p.turn) * share)
    return mix(a.first, b.first) to mix(a.second, b.second)
}

/** 0 to the number of positions, holding at each whole number before moving on; then round again. */
@Composable
private fun cutleryStep(): State<Float> {
    val beat = AhaarlyMotion.CUTLERY_HOLD + AhaarlyMotion.CUTLERY_MOVE
    return rememberInfiniteTransition(label = "Cutlery").animateFloat(
        initialValue = 0f, targetValue = CutleryPositions.size.toFloat(),
        animationSpec = infiniteRepeatable(keyframes {
            durationMillis = beat * CutleryPositions.size
            CutleryPositions.indices.forEach { index ->
                index.toFloat() at index * beat using AhaarlyMotion.Linear
                index.toFloat() at index * beat + AhaarlyMotion.CUTLERY_HOLD using AhaarlyMotion.Linear
            }
        }),
        label = "Cutlery position",
    )
}

/** One wisp's look at [phase] of its rise, 0 to 1: how far it has drifted up, its size and its strength. */
internal data class Wisp(val lift: Float, val size: Float, val alpha: Float)

internal fun wisp(phase: Float): Wisp {
    // Nothing at both ends of the rise, fullest half way, so the round has no jump.
    val swell = sin(phase * PI).toFloat()
    return Wisp(lift = 5f - 10f * phase, size = 0.7f + 0.3f * swell, alpha = swell)
}

@Composable
private fun steamPhase(): State<Float> = rememberInfiniteTransition(label = "Steam").animateFloat(
    initialValue = 0f, targetValue = 1f,
    animationSpec = infiniteRepeatable(AhaarlyMotion.steady(AhaarlyMotion.STEAM_RISE)),
    label = "Steam rise",
)

/** An empty screen: one drawing above one short line, and at most the action the screen already has. */
@Composable
internal fun EmptyState(kind: EmptyDrawing, text: String, modifier: Modifier = Modifier, size: Dp = 96.dp) {
    val colors = LocalAhaarlyColors.current
    Column(modifier.fillMaxWidth().padding(vertical = AhaarlySpacing.l), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)) {
        EmptyStateDrawing(kind, size)
        Text(text, color = colors.muted, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
    }
}

// Each drawing is laid out on a 96 x 96 grid and scaled to the canvas.
private fun DrawScope.u(value: Float) = value * size.minDimension / 96f

/** An empty plate with a fork and a knife, wherever [step] has taken them. */
private fun DrawScope.plate(c: AhaarlyColors, step: Float) {
    val centre = Offset(u(48f), u(50f))
    drawCircle(c.primaryTint, u(30f), centre)
    drawCircle(c.accent, u(30f), centre, style = Stroke(u(3f)))
    drawCircle(c.accent, u(19f), centre, style = Stroke(u(2f)), alpha = .5f)
    val (fork, knife) = cutleryPoses(step)
    // Each is drawn upright around its middle, then turned.
    piece(fork) { x, y ->
        drawRoundRect(c.muted, Offset(x - u(2f), y - u(6f)), Size(u(4f), u(30f)), CornerRadius(u(2f)))
        for (tine in listOf(-4f, 0f, 4f)) drawLine(c.muted, Offset(x + u(tine), y - u(22f)), Offset(x + u(tine), y - u(10f)), u(2f), StrokeCap.Round)
        drawLine(c.muted, Offset(x - u(4f), y - u(9f)), Offset(x + u(4f), y - u(9f)), u(3f), StrokeCap.Round)
    }
    piece(knife) { x, y ->
        drawRoundRect(c.muted, Offset(x - u(3f), y - u(23f)), Size(u(6f), u(27f)), CornerRadius(u(3f)))
        drawRoundRect(c.muted, Offset(x - u(2f), y - u(1f)), Size(u(4f), u(25f)), CornerRadius(u(2f)))
    }
}

private fun DrawScope.piece(pose: CutleryPose, draw: DrawScope.(Float, Float) -> Unit) {
    val at = Offset(u(pose.x), u(pose.y))
    rotate(pose.turn, at) { draw(at.x, at.y) }
}

/** A storage jar with a lid and a leaf label. */
private fun DrawScope.jar(c: AhaarlyColors) {
    drawRoundRect(c.primaryTint, Offset(u(24f), u(26f)), Size(u(48f), u(58f)), CornerRadius(u(12f)))
    drawRoundRect(c.accent, Offset(u(24f), u(26f)), Size(u(48f), u(58f)), CornerRadius(u(12f)), style = Stroke(u(3f)))
    drawRoundRect(c.accent, Offset(u(30f), u(14f)), Size(u(36f), u(12f)), CornerRadius(u(6f)))
    drawOval(c.muted, Offset(u(36f), u(48f)), Size(u(24f), u(14f)))
    drawLine(c.primaryTint, Offset(u(39f), u(55f)), Offset(u(57f), u(55f)), u(2f), StrokeCap.Round)
}

/** A bowl with three curly wisps of steam; [phase] is null when they stand still. */
private fun DrawScope.bowl(c: AhaarlyColors, phase: Float?) {
    drawArc(c.accent, 0f, 180f, useCenter = true, topLeft = Offset(u(14f), u(28f)), size = Size(u(68f), u(52f)))
    drawRoundRect(c.primaryTint, Offset(u(10f), u(50f)), Size(u(76f), u(6f)), CornerRadius(u(3f)))
    drawRoundRect(c.accent, Offset(u(38f), u(80f)), Size(u(20f), u(6f)), CornerRadius(u(3f)))
    listOf(34f, 48f, 62f).forEachIndexed { index, x ->
        // A third of a round apart, so one is always rising.
        val look = if (phase == null) Wisp(0f, 1f, 1f) else wisp((phase + index / 3f) % 1f)
        val foot = 44f + look.lift
        val half = 13f * look.size
        val bend = 6f * look.size
        val curl = Path().apply {
            moveTo(u(x), u(foot))
            cubicTo(u(x - bend), u(foot - half / 2f), u(x + bend), u(foot - half / 2f), u(x), u(foot - half))
            cubicTo(u(x - bend), u(foot - half * 1.5f), u(x + bend), u(foot - half * 1.5f), u(x), u(foot - half * 2f))
        }
        drawPath(curl, c.muted, alpha = look.alpha, style = Stroke(u(3f), cap = StrokeCap.Round))
    }
}
