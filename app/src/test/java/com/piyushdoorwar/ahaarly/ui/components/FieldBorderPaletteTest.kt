package com.piyushdoorwar.ahaarly.ui.components

import com.piyushdoorwar.ahaarly.ui.theme.DarkAhaarlyColors
import com.piyushdoorwar.ahaarly.ui.theme.LightAhaarlyColors
import org.junit.Assert.assertEquals
import org.junit.Test

class FieldBorderPaletteTest {
    @Test
    fun `LK-35 editable field state uses approved theme tokens in both themes`() {
        for (theme in listOf(LightAhaarlyColors, DarkAhaarlyColors)) {
            val borders = fieldBorderPalette(theme)
            assertEquals(theme.fieldBorder, borders.resting)
            assertEquals(theme.accent, borders.focused)
            assertEquals(theme.danger, borders.invalid)
            assertEquals(theme.border, borders.disabled)
        }
    }
}
