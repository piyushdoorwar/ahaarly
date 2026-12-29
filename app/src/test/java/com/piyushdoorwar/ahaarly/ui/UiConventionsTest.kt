package com.piyushdoorwar.ahaarly.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** Spec 37 UC-33: the shared rules a scan of the sources can hold. */
class UiConventionsTest {
    private val root = "src/main/java/com/piyushdoorwar/ahaarly/ui".let { relative ->
        listOf(File(relative), File("app", relative)).first { it.isDirectory }
    }
    private val sources = root.walkTopDown().filter { it.extension == "kt" }.associate { it.name to it.readText() }
    private fun filesWith(text: String) = sources.filterValues { text in it }.keys.sorted()

    @Test fun `UC-31 every amount is typed in the one number field`() {
        assertEquals(listOf("NumberField.kt"), filesWith("KeyboardType.Decimal"))
        // Digits that are not amounts: a barcode and a birth year.
        assertEquals(listOf("BarcodeLookup.kt", "BarcodeNudge.kt", "ProfileScreen.kt"), filesWith("KeyboardType.Number"))
        val amounts = Regex("OutlinedTextField\\((quantity|amount|portion|equivalent|bottle|glass|calories|protein|fluids|steps),")
        // A meal plan item's portion is words such as "2 small bowls".
        assertEquals(listOf("PlanItemEditor.kt"), sources.filterValues { amounts.containsMatchIn(it) }.keys.sorted())
    }
}
