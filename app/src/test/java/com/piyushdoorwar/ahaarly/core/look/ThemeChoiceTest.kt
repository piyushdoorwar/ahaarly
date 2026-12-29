package com.piyushdoorwar.ahaarly.core.look

import org.junit.Assert.assertEquals
import org.junit.Test

class ThemeChoiceTest {
    @Test fun `DX-40 each choice against each device theme`() {
        fun shown(choice: ThemeChoice, deviceDark: Boolean) = choice.dark ?: deviceDark
        for (device in listOf(false, true)) {
            assertEquals(device, shown(ThemeChoice.DEVICE, device))
            assertEquals(false, shown(ThemeChoice.LIGHT, device))
            assertEquals(true, shown(ThemeChoice.DARK, device))
        }
        assertEquals(listOf("Device setting", "Light", "Dark"), ThemeChoice.entries.map { it.label })
    }

    @Test fun `DX-40 a missing or unknown stored value follows the device`() {
        assertEquals(ThemeChoice.DARK, ThemeChoice.of("dark"))
        for (stored in listOf(null, "", "sepia")) assertEquals(ThemeChoice.DEVICE, ThemeChoice.of(stored))
    }
}
