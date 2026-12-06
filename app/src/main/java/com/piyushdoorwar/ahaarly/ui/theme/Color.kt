package com.piyushdoorwar.ahaarly.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Colour tokens from DESIGN.md. Composables read these, never raw colours. */
@Immutable
data class AhaarlyColors(
    val primary: Color,
    val onPrimary: Color,
    val accent: Color,
    val onAccent: Color,
    val primaryTint: Color,
    val background: Color,
    val surface: Color,
    val surfaceSubtle: Color,
    val surfaceRaised: Color,
    val ink: Color,
    val body: Color,
    val muted: Color,
    val border: Color,
    val borderStrong: Color,
    val danger: Color,
    val warning: Color,
    val scrim: Color,
    val onScrim: Color,
    val series1: Color,
    val series2: Color,
    val series3: Color,
    val series4: Color,
)

val LightAhaarlyColors = AhaarlyColors(
    primary = Color(0xFF0E7A43),
    onPrimary = Color(0xFFFFFFFF),
    accent = Color(0xFF0E7A43),
    onAccent = Color(0xFFFFFFFF),
    primaryTint = Color(0xFFEEF7F1),
    background = Color(0xFFFCFCFC),
    surface = Color(0xFFFFFFFF),
    surfaceSubtle = Color(0xFFFAFBFA),
    surfaceRaised = Color(0xFFF3F6F4),
    ink = Color(0xFF0F1A14),
    body = Color(0xFF253029),
    muted = Color(0xFF65736B),
    border = Color(0xFFDDE5E0),
    borderStrong = Color(0xFFC5D0C9),
    danger = Color(0xFFBA0724),
    warning = Color(0xFF805000),
    scrim = Color(0xFF000000),
    onScrim = Color(0xFFFFFFFF),
    series1 = Color(0xFF2A78D6),
    series2 = Color(0xFFEB6834),
    series3 = Color(0xFF1BAF7A),
    series4 = Color(0xFFEDA100),
)

val DarkAhaarlyColors = AhaarlyColors(
    primary = Color(0xFF0E7A43),
    onPrimary = Color(0xFFFFFFFF),
    accent = Color(0xFF3CC27A),
    onAccent = Color(0xFF071C12),
    primaryTint = Color(0xFF1B2A21),
    background = Color(0xFF141414),
    surface = Color(0xFF1E1E1E),
    surfaceSubtle = Color(0xFF232323),
    surfaceRaised = Color(0xFF262727),
    ink = Color(0xFFF2F3F2),
    body = Color(0xFFD7D9D8),
    muted = Color(0xFFA1A7A3),
    border = Color(0xFF303131),
    borderStrong = Color(0xFF424443),
    danger = Color(0xFFED7181),
    warning = Color(0xFFE3A443),
    scrim = Color(0xFF000000),
    onScrim = Color(0xFFFFFFFF),
    series1 = Color(0xFF3987E5),
    series2 = Color(0xFFD95926),
    series3 = Color(0xFF199E70),
    series4 = Color(0xFFC98500),
)

val LocalAhaarlyColors = staticCompositionLocalOf { LightAhaarlyColors }
