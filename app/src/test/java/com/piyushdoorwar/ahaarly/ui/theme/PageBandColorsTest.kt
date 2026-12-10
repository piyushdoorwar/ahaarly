package com.piyushdoorwar.ahaarly.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageBandColorsTest {
    @Test fun `LK-03 and LK-13 band tokens match between modes and text passes contrast`() {
        val light = LightAhaarlyColors
        val dark = DarkAhaarlyColors
        assertEquals(light.bandStart, dark.bandStart)
        assertEquals(light.bandEnd, dark.bandEnd)
        assertEquals(light.onBand, dark.onBand)
        assertEquals(light.bandHighlight, dark.bandHighlight)
        for (background in listOf(light.bandStart, light.bandEnd)) {
            val text = listOf(light.onBand, light.bandHighlight, light.onBand.copy(alpha = .85f))
            text.forEach { foreground -> assertTrue(contrast(foreground.compositeOver(background), background) >= 4.5f) }
        }
    }

    private fun contrast(foreground: Color, background: Color) =
        (foreground.luminance() + .05f) / (background.luminance() + .05f)
}
