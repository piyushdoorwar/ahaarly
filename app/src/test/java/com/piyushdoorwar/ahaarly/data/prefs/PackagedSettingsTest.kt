package com.piyushdoorwar.ahaarly.data.prefs

import org.junit.Assert.*
import org.junit.Test

class PackagedSettingsTest {
    @Test fun `PK-19 packaged saving and sharing default on with no first-share note`() {
        val settings = Settings(photoDays = 7)
        assertTrue(settings.showLabelInsights)
        assertFalse(settings.copy(showLabelInsights = false).showLabelInsights)
        assertTrue(settings.copy(showLabelInsights = false).savePackagedFoods)
        assertTrue(settings.copy(showLabelInsights = false).shareCatalogProducts)
        assertTrue(settings.savePackagedFoods)
        assertTrue(settings.shareCatalogProducts)
        assertTrue(settings.copy(savePackagedFoods = false).shareCatalogProducts)
        assertTrue(settings.copy(shareCatalogProducts = false).savePackagedFoods)
    }
}
