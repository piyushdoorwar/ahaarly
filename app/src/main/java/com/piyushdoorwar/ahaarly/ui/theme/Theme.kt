package com.piyushdoorwar.ahaarly.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp

/** 8dp for buttons, cards, fields; 6dp for small elements (DESIGN.md). */
val AhaarlyShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(8.dp),
    extraLarge = RoundedCornerShape(8.dp),
)

/** Light and dark follow the system; dynamic colour is off. */
@Composable
fun AhaarlyTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val c = if (darkTheme) DarkAhaarlyColors else LightAhaarlyColors
    val base = if (darkTheme) darkColorScheme() else lightColorScheme()
    val scheme = base.copy(
        primary = c.primary,
        onPrimary = c.onPrimary,
        primaryContainer = c.primaryTint,
        onPrimaryContainer = c.primary,
        background = c.background,
        onBackground = c.ink,
        surface = c.surface,
        onSurface = c.ink,
        surfaceVariant = c.surfaceSubtle,
        onSurfaceVariant = c.muted,
        surfaceContainerLowest = c.surface,
        surfaceContainerLow = c.surface,
        surfaceContainer = c.surface,
        surfaceContainerHigh = c.surfaceSubtle,
        surfaceContainerHighest = c.surfaceSubtle,
        outline = c.borderStrong,
        outlineVariant = c.border,
        error = c.danger,
    )
    CompositionLocalProvider(LocalAhaarlyColors provides c) {
        MaterialTheme(colorScheme = scheme, typography = AhaarlyTypography, shapes = AhaarlyShapes, content = content)
    }
}
