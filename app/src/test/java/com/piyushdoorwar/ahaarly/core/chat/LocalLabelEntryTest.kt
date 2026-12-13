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

    @Test fun `LR-05 catalog identity is exact and never supplies consumed quantity or nutrition`() {
        val code = "00012345678905"
        val catalog = com.piyushdoorwar.ahaarly.core.model.MyFood(name = "Example snack", barcode = code,
            portion = 100.0, unit = "g", nutrients = mapOf("kcal" to 500.0, "protein_g" to 20.0,
                "carbs_g" to 50.0, "fat_g" to 20.0, "fiber_g" to 8.0))
        val editor = LocalLabelEntry.editor("log this", label, setOf(code), catalog)!!
        assertEquals("Example snack", editor.name)
        assertEquals("", editor.amount)
        assertTrue(editor.catalogNamed)
        assertNull(LocalLabelEntry.review(editor.name, editor.amount, label))
        val food = LocalLabelEntry.review(editor.name, "25", label)!!.items.single() as QuickItem.Food
        assertEquals(25.0, food.values.getValue("kcal"), 1e-9)
        assertFalse("fiber_g" in food.values)
        assertNull(food.saved)
        assertEquals("", LocalLabelEntry.editor("log this", label, emptySet(), catalog)!!.name)
        assertEquals("", LocalLabelEntry.editor("log this", label, setOf(code), catalog.copy(barcode = null))!!.name)
        assertNull(LocalLabelEntry.editor("log this", label, setOf(code, "other"), catalog))
        assertEquals("25", LocalLabelEntry.editor("log 25 g", label, setOf(code), catalog)!!.amount)
        assertNull(LocalLabelEntry.editor("log 25 ml", label, setOf(code), catalog))
        assertNull(LocalLabelEntry.editor("Read this label", label, setOf(code), catalog))
        assertNull(LocalLabelEntry.review("Example snack", "NaN", label))
        assertNull(LocalLabelEntry.review("", "25", label))
    }

    @Test fun `LK-27 LR-05 validation explains the first blocker without relaxing the review gate`() {
        val cases = listOf(
            Triple("", "25", LocalLabelEntry.ReviewIssue.NAME_REQUIRED),
            Triple("x".repeat(121), "25", LocalLabelEntry.ReviewIssue.NAME_INVALID),
            Triple("Snack\u0000name", "25", LocalLabelEntry.ReviewIssue.NAME_INVALID),
            Triple("Snack", "", LocalLabelEntry.ReviewIssue.AMOUNT_INVALID),
            Triple("Snack", "0", LocalLabelEntry.ReviewIssue.AMOUNT_INVALID),
            Triple("Snack", "Infinity", LocalLabelEntry.ReviewIssue.AMOUNT_INVALID),
            Triple("Snack", "999999999", LocalLabelEntry.ReviewIssue.NUTRITION_RANGE),
        )
        for ((name, amount, expected) in cases) {
            val result = LocalLabelEntry.validateReview(name, amount, label)
            assertEquals(expected, result.issue)
            assertNull(result.read)
            assertNull(LocalLabelEntry.review(name, amount, label))
        }
        val corrected = LocalLabelEntry.validateReview("Snack", "25,5", label)
        assertNull(corrected.issue)
        val food = corrected.read!!.items.single() as QuickItem.Food
        assertEquals(25.5, food.values.getValue("kcal"), 1e-9)
        assertEquals(LocalLabelEntry.ReviewIssue.LABEL_UNAVAILABLE,
            LocalLabelEntry.validateReview("Snack", "25", LabelRules.read("Meal photo")).issue)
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
