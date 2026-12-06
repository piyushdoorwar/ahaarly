package com.piyushdoorwar.ahaarly.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Type scale from DESIGN.md. The family switches to bundled DM Sans when the font files
 * are added (see spec/decisions.md); until then the system sans is used.
 */
val AhaarlyFontFamily: FontFamily = FontFamily.SansSerif

private fun style(size: Int, line: Int, weight: FontWeight) = TextStyle(
    fontFamily = AhaarlyFontFamily,
    fontSize = size.sp,
    lineHeight = line.sp,
    fontWeight = weight,
)

val AhaarlyTypography = Typography(
    titleLarge = style(22, 28, FontWeight.SemiBold),
    titleMedium = style(17, 24, FontWeight.SemiBold),
    bodyLarge = style(16, 24, FontWeight.Normal),
    bodyMedium = style(14, 20, FontWeight.Normal),
    labelLarge = style(14, 20, FontWeight.Medium),
    labelMedium = style(12, 16, FontWeight.Medium),
)
