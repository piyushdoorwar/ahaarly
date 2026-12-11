package com.piyushdoorwar.ahaarly.ui.day

import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import kotlin.math.min

internal const val DrawerLeadingSlot = 40

/** MN-02: a drawer session cannot have an editable field until deliberately activated. */
internal data class DrawerSearchSession(val open: Boolean, private val activated: Boolean = false) {
    val editing get() = open && activated
    fun activate() = if (open) copy(activated = true) else this
}

/** MN-01: calendar_today drawable has interior x=200..760, y=400..800 in 960 units. */
internal data class CalendarInterior(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val centerX get() = (left + right) / 2f
    val centerY get() = (top + bottom) / 2f
    fun fitScale(inkWidth: Float, inkHeight: Float): Float =
        min(1f, min((right - left).coerceAtLeast(0f) / inkWidth.coerceAtLeast(1f),
            (bottom - top).coerceAtLeast(0f) / inkHeight.coerceAtLeast(1f)))
}

internal fun calendarInterior(size: Float, clearance: Float): CalendarInterior =
    CalendarInterior(size * 200f / 960f + clearance, size * 400f / 960f + clearance,
        size * 760f / 960f - clearance, size * 800f / 960f - clearance)

/** A fixed-size icon annotation, not body text. The accessible date is the adjacent full date label. */
@Composable
internal fun CalendarDayIcon(day: Int, tint: Color) {
    val paint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            textAlign = Paint.Align.LEFT
        }
    }
    val bounds = remember { Rect() }
    Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
        Icon(painterResource(AppIcons.calendar), null, Modifier.size(32.dp), tint = tint)
        Canvas(Modifier.size(32.dp)) {
            val label = day.toString()
            // Reserve 2dp and half a physical pixel for font rasterization rounding.
            val interior = calendarInterior(size.width, 2.dp.toPx() + .5f)
            paint.color = tint.toArgb()
            paint.textSize = 12.dp.toPx()
            paint.getTextBounds(label, 0, label.length, bounds)
            repeat(3) {
                val scale = interior.fitScale(bounds.width().toFloat(), bounds.height().toFloat())
                if (scale < 1f) {
                    paint.textSize *= scale * .98f
                    paint.getTextBounds(label, 0, label.length, bounds)
                }
            }
            drawContext.canvas.nativeCanvas.drawText(label,
                interior.centerX - bounds.exactCenterX(), interior.centerY - bounds.exactCenterY(), paint)
        }
    }
}
