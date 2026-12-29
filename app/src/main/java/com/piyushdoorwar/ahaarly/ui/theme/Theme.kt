package com.piyushdoorwar.ahaarly.ui.theme

import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.piyushdoorwar.ahaarly.ui.components.LocalWindowShape
import com.piyushdoorwar.ahaarly.ui.components.currentWindowShape

object AhaarlyShapeTokens {
    val band = RoundedCornerShape(16.dp) // LK-54, LK-57
    val pill = RoundedCornerShape(percent = 50)
    val swatch = RoundedCornerShape(6.dp) // LK-57: the nearest of the five radii
}

object AhaarlyTextTokens {
    val avatarLarge = 24.sp // LK-55: titleLarge
    val avatarCompact = 16.sp
    const val tabLabelBase = 12f
    const val tabLabelMax = 14f
}

/** LK-57: the five corner radii. Every shape in the app takes one of these. */
internal object AhaarlyRadii {
    val values = listOf(6.dp, 12.dp, 16.dp, 24.dp) // and full (pill)
}

private val AhaarlyShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(6.dp), // DESIGN.md: chips and compact tags use 6dp corners
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun AhaarlyTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val c = if (darkTheme) DarkAhaarlyColors else LightAhaarlyColors
    val base = if (darkTheme) darkColorScheme() else lightColorScheme()
    val scheme = base.copy(
        primary = c.accent,
        onPrimary = c.onAccent,
        primaryContainer = c.primaryTint,
        onPrimaryContainer = c.ink,
        inversePrimary = if (darkTheme) LightAhaarlyColors.accent else DarkAhaarlyColors.accent,
        secondary = c.accent,
        onSecondary = c.onAccent,
        secondaryContainer = c.primaryTint,
        onSecondaryContainer = c.accent, // DESIGN.md: selected chips use primaryTint with primary text (segments: SegmentedControl)
        tertiary = c.accent,
        onTertiary = c.onAccent,
        tertiaryContainer = c.primaryTint,
        onTertiaryContainer = c.ink,
        background = c.background,
        onBackground = c.ink,
        surface = c.surface,
        onSurface = c.ink,
        surfaceVariant = c.surfaceSubtle,
        onSurfaceVariant = c.muted,
        surfaceTint = c.surface,
        surfaceDim = c.background,
        surfaceBright = c.surfaceRaised,
        surfaceContainerLowest = c.background,
        surfaceContainerLow = c.surface,
        surfaceContainer = c.surface,
        surfaceContainerHigh = c.surfaceSubtle,
        surfaceContainerHighest = c.surfaceRaised,
        inverseSurface = c.ink,
        inverseOnSurface = c.background,
        outline = c.borderStrong,
        outlineVariant = c.border,
        error = c.danger,
        onError = c.background,
        errorContainer = c.danger.copy(alpha = 0.13f).compositeOver(c.surface),
        onErrorContainer = c.danger,
    )
    // LK-53: the app's own edge bounce (ui/components/EdgeBounce.kt) replaces Android's stretch.
    CompositionLocalProvider(LocalAhaarlyColors provides c, LocalOverscrollFactory provides null,
        LocalWindowShape provides currentWindowShape()) {
        MaterialTheme(colorScheme = scheme, typography = AhaarlyTypography, shapes = AhaarlyShapes) {
            Surface(Modifier.fillMaxSize(), color = c.background, contentColor = c.ink, content = content)
        }
    }
}
