package com.piyushdoorwar.ahaarly.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.piyushdoorwar.ahaarly.R

// dm_sans.ttf is a variable font (wght 100-1000): each weight must set the axis, or all render at 400.
private fun dmSans(weight: FontWeight) = Font(
    R.font.dm_sans, weight = weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
)

private val AhaarlyFontFamily = FontFamily(
    dmSans(FontWeight.Normal),
    dmSans(FontWeight.Medium),
    dmSans(FontWeight.SemiBold),
    dmSans(FontWeight.Bold),
    dmSans(FontWeight.ExtraBold),
)

private fun style(size: Int, line: Int, weight: FontWeight, tracking: Float = 0f) = TextStyle(
    fontFamily = AhaarlyFontFamily,
    fontSize = size.sp,
    lineHeight = line.sp,
    fontWeight = weight,
    letterSpacing = tracking.sp,
)

/** LK-55: the one type scale. Seven sizes, each with one line height; weights 400, 500 and 600. */
internal object AhaarlyTypeScale {
    val lineHeights = mapOf(11 to 16, 12 to 16, 14 to 20, 16 to 24, 18 to 24, 24 to 32, 32 to 40)
}

// Material's display and headline slots are not used for their own sizes: they map onto the scale.
val AhaarlyTypography = Typography(
    displayLarge = style(32, 40, FontWeight.SemiBold, -0.55f),
    displayMedium = style(32, 40, FontWeight.SemiBold, -0.55f),
    displaySmall = style(32, 40, FontWeight.SemiBold, -0.55f),
    headlineLarge = style(32, 40, FontWeight.SemiBold, -0.55f),
    headlineMedium = style(32, 40, FontWeight.SemiBold, -0.55f),
    headlineSmall = style(24, 32, FontWeight.SemiBold, -0.35f),
    titleLarge = style(24, 32, FontWeight.SemiBold, -0.35f),
    titleMedium = style(18, 24, FontWeight.SemiBold),
    titleSmall = style(14, 20, FontWeight.SemiBold),
    bodyLarge = style(16, 24, FontWeight.Normal),
    bodyMedium = style(14, 20, FontWeight.Normal),
    bodySmall = style(12, 16, FontWeight.Normal),
    labelLarge = style(14, 20, FontWeight.Medium),
    labelMedium = style(12, 16, FontWeight.Medium),
    labelSmall = style(11, 16, FontWeight.Medium),
)
