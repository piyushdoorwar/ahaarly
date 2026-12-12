package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.barcode.LabelRules
import org.junit.Assert.*
import org.junit.Test

class LocalLabelEntryTest {
    private val label = LabelRules.read("Per 100 g\nEnergy 100 kcal\nProtein 5 g\nCarbohydrate 11 g\nFat 4 g")

    @Test fun `LR-05 explicit consumed amount scales accepted label without guessing optional nutrients`() {
        val item = LocalLabelEntry.read("log 25 g of Example snack", label)!!.items.single() as QuickItem.Food
        assertEquals("Example snack", item.name)
        assertEquals(25.0, item.values.getValue("kcal"), 1e-9)
        assertEquals(1.25, item.values.getValue("protein_g"), 1e-9)
        assertFalse("fiber_g" in item.values)
        assertNull(item.saved)
    }

    @Test fun `LR-05 LR-09 clear label asks for identity and quantity without requiring a key`() {
        assertTrue(LocalLabelEntry.hint("", label, false)!!.contains("Log 25 g"))
        assertTrue(LocalLabelEntry.hint("log this", label, true)!!.contains("still attached"))
        assertNull(LocalLabelEntry.hint("What is in this label?", label, true))
        assertNull(LocalLabelEntry.hint("", LabelRules.read("Meal photo"), false))
    }

    @Test fun `LR-04 LR-09 unclear amount identity unit or label never creates a local review`() {
        for (text in listOf("log this", "log 25 g", "log 25 ml of Example snack",
            "log 25 g of snack and milk", "log 25 g of snack yesterday", "log 0 g of snack",
            "What is in this label?", "log 999999999 g of snack")) {
            assertNull(text, LocalLabelEntry.read(text, label))
        }
        assertNull(LocalLabelEntry.read("log 25 g of snack", LabelRules.read("Meal photo")))
        assertNull(LocalLabelEntry.read("log 25 g of snack",
            LabelRules.read("Energy 100 kcal\nProtein 5 g\nFat 4 g")))
    }
}
