package com.piyushdoorwar.ahaarly.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/**
 * LK-58: only an element that floats over scrolling content (jump to latest, the toast or
 * snackbar) has a shadow, and it is this one: about 0 2dp 8dp in `scrim` at 16% (32% in dark).
 * Cards, rows, bands, tabs and segments have none.
 */
internal object AhaarlyElevation {
    val floating = 4.dp
    const val LIGHT_ALPHA = .16f
    const val DARK_ALPHA = .32f
}

@Composable
internal fun Modifier.floatingShadow(shape: Shape): Modifier {
    val colors = LocalAhaarlyColors.current
    val alpha = if (colors == DarkAhaarlyColors) AhaarlyElevation.DARK_ALPHA else AhaarlyElevation.LIGHT_ALPHA
    val tint = colors.scrim.copy(alpha = alpha)
    return this.shadow(AhaarlyElevation.floating, shape, clip = false, ambientColor = tint, spotColor = tint)
}
