package com.piyushdoorwar.ahaarly.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ThemeContrastTest {
    @Test
    fun `DC-15 text and primary controls stay legible in light and dark`() {
        for ((name, colors) in listOf("Light" to LightAhaarlyColors, "Dark" to DarkAhaarlyColors)) {
            contrast(name, "primary button", colors.onPrimary, colors.primary, 4.5)
            contrast(name, "selected control", colors.onAccent, colors.accent, 4.5)
            contrast(name, "composer text", colors.ink, colors.surface, 4.5)
            contrast(name, "quiet controls", colors.muted, colors.surfaceRaised, 4.5)
            contrast(name, "links", colors.accent, colors.surfaceSubtle, 4.5)
            contrast(name, "selected chip text", colors.accent, colors.primaryTint, 4.5)
            contrast(name, "send button boundary", colors.primary, colors.surface, 3.0)
            contrast(name, "field boundary on surface", colors.fieldBorder, colors.surface, 3.0)
            contrast(name, "field boundary on background", colors.fieldBorder, colors.background, 3.0)
        }
    }

    @Test
    fun `LK-56 neutral glyphs and the lettered tile stay legible and leave green to meaning`() {
        for ((name, colors) in listOf("Light" to LightAhaarlyColors, "Dark" to DarkAhaarlyColors)) {
            contrast(name, "lettered tile", colors.body, colors.surfaceRaised, 4.5)
            contrast(name, "row glyph", colors.ink, colors.background, 4.5)
        }
        val relative = "src/main/java/com/piyushdoorwar/ahaarly/ui/components"
        val root = listOf(File(relative), File("app", relative)).first { it.isDirectory }
        val tile = File(root, "IconLabels.kt").readText().substringAfter("fun FoodInitialTile(").substringBefore("\n}\n")
        assertTrue("the lettered tile is neutral", "accent" !in tile && "primaryTint" !in tile)
        val row = File(root, "AppNavigationRow.kt").readText()
        assertTrue("navigation row glyphs use ink", "tint = if (enabled) colors.ink" in row)
    }

    private fun contrast(theme: String, purpose: String, first: Color, second: Color, minimum: Double) {
        val a = first.luminance()
        val b = second.luminance()
        val ratio = (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)
        assertTrue("$theme $purpose has a contrast ratio of $ratio", ratio >= minimum)
    }
}
