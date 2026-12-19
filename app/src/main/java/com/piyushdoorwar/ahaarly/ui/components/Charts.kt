package com.piyushdoorwar.ahaarly.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlyShapeTokens
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

/** DESIGN.md: a thin part-to-whole bar with a 2dp surface gap between segments. No text on it. */
@Composable
fun SegmentedBar(parts: List<Pair<Color, Double>>, description: String, modifier: Modifier = Modifier) {
    val colors = LocalAhaarlyColors.current
    val total = parts.sumOf { it.second.coerceAtLeast(0.0) }
    Canvas(modifier.fillMaxWidth().height(10.dp).semantics { contentDescription = description }) {
        val radius = CornerRadius(size.height / 2) // LK-11, LK-57: meters have full radius
        if (total <= 0.0) {
            drawRoundRect(colors.border, cornerRadius = radius)
            return@Canvas
        }
        val gap = 2.dp.toPx()
        val shown = parts.filter { it.second > 0 }
        val width = size.width - gap * (shown.size - 1)
        var x = 0f
        shown.forEach { (color, value) ->
            val w = (width * (value / total)).toFloat()
            drawRoundRect(color, Offset(x, 0f), Size(w, size.height), radius)
            x += w + gap
        }
    }
}

/** A legend row: swatch, name, and the figures that carry the value (never colour alone). */
@Composable
fun SwatchRow(color: Color, label: String, value: String, detail: String? = null) {
    val colors = LocalAhaarlyColors.current
    Row(Modifier.fillMaxWidth().heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)) {
        Box(Modifier.size(10.dp).background(color, AhaarlyShapeTokens.swatch))
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = colors.ink)
        Text(value, style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"), color = colors.ink)
        detail?.let { Text(it, style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), color = colors.muted) }
    }
}
