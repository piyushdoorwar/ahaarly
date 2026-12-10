package com.piyushdoorwar.ahaarly.core.model

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class MyFoodProvenanceTest {
    @Test fun `SC-16 old library documents default to unknown and cited sources round trip`() {
        val legacy = Json.decodeFromString<MyFood>(
            """{"name":"Test oats","portion":100.0,"unit":"g","nutrients":{}}""",
        )
        assertEquals(MyFoodSource.UNKNOWN, legacy.source)
        val cited = legacy.copy(source = MyFoodSource.WEB_SEARCH, sourceUrl = "https://brand.example/product")
        val restored = Json.decodeFromString<MyFood>(Json.encodeToString(cited))
        assertEquals(cited, restored)
        assertFalse(restored.copy(sourceUrl = "http://brand.example/product").hasValidProvenance())
    }

    @Test fun `SC-16 manual nutrition edits revoke label provenance and alias edits preserve it`() {
        val saved = MyFood(name = "Test oats", source = MyFoodSource.LABEL_PHOTO,
            portion = 100.0, unit = "g", nutrients = mapOf("kcal" to 300.0))
        assertEquals(MyFoodSource.LABEL_PHOTO, saved.copy(aliases = listOf("Oats")).afterManualEdit(saved).source)
        val manuallyEdited = saved.copy(nutrients = mapOf("kcal" to 350.0)).afterManualEdit(saved)
        assertEquals(MyFoodSource.MANUAL, manuallyEdited.source)
        assertNull(manuallyEdited.sourceUrl)
    }
}
