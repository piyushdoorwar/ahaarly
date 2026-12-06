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

val AhaarlyTypography = Typography(
    displayLarge = style(57, 64, FontWeight.SemiBold, -1.1f),
    displayMedium = style(45, 52, FontWeight.SemiBold, -0.9f),
    displaySmall = style(36, 44, FontWeight.SemiBold, -0.7f),
    headlineLarge = style(32, 40, FontWeight.SemiBold, -0.6f),
    headlineMedium = style(30, 36, FontWeight.SemiBold, -0.55f),
    headlineSmall = style(24, 32, FontWeight.SemiBold, -0.4f),
    titleLarge = style(23, 30, FontWeight.SemiBold, -0.35f),
    titleMedium = style(17, 24, FontWeight.SemiBold),
    titleSmall = style(14, 20, FontWeight.SemiBold),
    bodyLarge = style(16, 24, FontWeight.Normal),
    bodyMedium = style(14, 20, FontWeight.Normal),
    bodySmall = style(12, 17, FontWeight.Normal),
    labelLarge = style(14, 20, FontWeight.Medium),
    labelMedium = style(12, 16, FontWeight.Medium),
    labelSmall = style(11, 15, FontWeight.Medium),
)
