package com.piyushdoorwar.ahaarly.core.nutrition

import org.junit.Assert.assertEquals
import org.junit.Test

class OtherSourcesTest {
    @Test fun `HC-14 names the first app, counts the rest, and hides package names`() {
        assertEquals("165 kcal from Invented Fit", OtherSources.line("165 kcal", listOf("Invented Fit", "Invented Fit")))
        assertEquals("165 kcal from Invented Fit +1", OtherSources.line("165 kcal", listOf("com.example.tracker", "Invented Fit")))
        assertEquals("165 kcal from other apps", OtherSources.line("165 kcal", listOf("com.example.tracker")))
    }
}
