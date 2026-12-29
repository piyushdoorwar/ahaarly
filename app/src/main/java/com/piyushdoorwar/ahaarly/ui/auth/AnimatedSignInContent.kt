package com.piyushdoorwar.ahaarly.ui.auth

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.components.ActivityProgress
import com.piyushdoorwar.ahaarly.ui.components.AppMark
import com.piyushdoorwar.ahaarly.ui.components.PrimaryButton
import com.piyushdoorwar.ahaarly.ui.components.appMotionEnabled
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import kotlin.math.PI
import kotlin.math.cos

internal const val SignInLoopMillis = com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.SIGN_IN_LOOP

/** Seamless eased cycle; offsets stagger the decorative elements without changing the period. */
internal fun artworkWave(phase: Float, offset: Float = 0f): Float =
    ((1.0 - cos((phase.toDouble() + offset.toDouble()) * 2.0 * PI)) / 2.0).toFloat()

@Composable
internal fun AnimatedSignInContent(
    busy: Boolean,
    error: String?,
    onContinueWithGoogle: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenTerms: () -> Unit,
) {
    val colors = LocalAhaarlyColors.current
    BoxWithConstraints(Modifier.fillMaxSize().background(colors.background).safeDrawingPadding()) {
        val availableHeight = maxHeight
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            // The non-weighted action block is measured first: artwork yields space before controls.
            Box(Modifier.weight(1f).fillMaxWidth().background(colors.primaryTint),
                contentAlignment = Alignment.Center) {
                SignInArtwork(animate = !busy, modifier = Modifier.widthIn(max = 600.dp)
                    .heightIn(max = 440.dp).fillMaxSize())
            }
            Column(
                Modifier.widthIn(max = 420.dp).fillMaxWidth().heightIn(max = availableHeight)
                    .verticalScroll(rememberScrollState()).padding(AhaarlySpacing.l),
                verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.m),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                    AppMark(size = 40.dp, filled = true)
                    Text("Ahaarly", style = MaterialTheme.typography.titleLarge, color = colors.ink)
                }
                Text("Log what you eat by chatting", style = MaterialTheme.typography.bodyLarge, color = colors.muted)
                PrimaryButton(onClick = onContinueWithGoogle, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                        if (busy) ActivityProgress(Modifier.size(18.dp))
                        Text(if (busy) "Signing in..." else "Continue with Google")
                    }
                }
                // Keep the existing native consent contract until the separate Terms flow is approved and built.
                Text("By continuing you confirm you are 18 or older and agree to the Terms of Service",
                    style = MaterialTheme.typography.bodySmall, color = colors.muted)
                com.piyushdoorwar.ahaarly.ui.components.CoveredTapNotice()
                if (error != null) Text(error, style = MaterialTheme.typography.bodyMedium, color = colors.warning,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    TextButton(onClick = onOpenTerms, enabled = !busy) { Text("Terms of Service", color = colors.accent) }
                    TextButton(onClick = onOpenPrivacy, enabled = !busy) { Text("Privacy Policy", color = colors.accent) }
                }
            }
        }
    }
}

@Composable
private fun SignInArtwork(animate: Boolean, modifier: Modifier = Modifier) {
    val colors = LocalAhaarlyColors.current
    val allowed = appMotionEnabled() && animate
    // No animation object is created while motion is disabled or the window loses focus.
    val phase = if (allowed) {
        val transition = rememberInfiniteTransition(label = "sign-in artwork")
        val progress by transition.animateFloat(initialValue = 0f, targetValue = 1f,
            animationSpec = infiniteRepeatable(com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.linear(SignInLoopMillis), RepeatMode.Restart),
            label = "thali loop")
        progress
    } else 0f
    // Canvas is decorative: no semantics, focus, touch interception, network or media asset.
    Canvas(modifier) {
        val factor = minOf(size.width / 420f, size.height / 320f)
        if (factor <= 0f) return@Canvas
        withTransform({
            translate((size.width - 420f * factor) / 2f, (size.height - 320f * factor) / 2f)
            scale(factor, factor, Offset.Zero)
        }) {
            val accent = colors.accent
            val center = Offset(210f, 170f)
            val wave = artworkWave(phase)
            drawCircle(accent.copy(alpha = .08f + .15f * wave), 142f * (.98f + .065f * wave),
                center, style = Stroke(1.5f))
            drawCircle(colors.surface, 135f, center)
            drawCircle(accent, 135f, center, style = Stroke(3f))
            drawCircle(accent.copy(alpha = .45f), 121f, center, style = Stroke(1f))
            val bowls = listOf(Triple(145f, 111f, 44f), Triple(264f, 109f, 44f), Triple(265f, 223f, 42f))
            bowls.forEachIndexed { index, (x, y, radius) ->
                val dy = if (allowed) -3f * artworkWave(phase, index * .325f) else 0f
                val point = Offset(x, y + dy)
                drawCircle(colors.surfaceRaised, radius, point)
                drawCircle(accent, radius, point, style = Stroke(2f))
                drawCircle(accent.copy(alpha = .28f), radius - 7f, point)
                listOf(Offset(-13f, -7f), Offset(12f, 9f), Offset(0f, 16f), Offset(-8f, 5f)).forEach {
                    drawCircle(accent.copy(alpha = .7f), 4f, point + it)
                }
            }
            fun roti(x: Float, y: Float, rx: Float, ry: Float, angle: Float) {
                rotate(angle, Offset(x, y)) {
                    val topLeft = Offset(x - rx, y - ry)
                    val ovalSize = Size(rx * 2f, ry * 2f)
                    drawOval(colors.primaryTint, topLeft, ovalSize)
                    drawOval(accent, topLeft, ovalSize, style = Stroke(2f))
                }
            }
            roti(147f, 220f, 53f, 37f, -18f)
            roti(144f, 210f, 48f, 31f, 12f)
            listOf(Offset(129f, 206f), Offset(151f, 220f), Offset(159f, 197f), Offset(120f, 218f)).forEach {
                drawCircle(accent.copy(alpha = .7f), 3f, it)
            }
            listOf(131f, 157f, 251f).forEachIndexed { index, x ->
                val w = artworkWave(phase, index * .325f)
                val dy = if (allowed) 4f - 11f * w else 0f
                val steam = Path().apply {
                    moveTo(x, 54f + dy)
                    quadraticBezierTo(x - 13f, 42f + dy, x, 30f + dy)
                    quadraticBezierTo(x + 12f, 18f + dy, x, 6f + dy)
                }
                drawPath(steam, accent.copy(alpha = if (allowed) .25f + .55f * w else .6f),
                    style = Stroke(2f, cap = StrokeCap.Round))
            }
        }
    }
}
