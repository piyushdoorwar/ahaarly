package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.model.MyFood
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FluidNoteTest {
    private val nutrients = mapOf("kcal" to 0.0, "protein_g" to 0.0, "carbs_g" to 0.0, "fat_g" to 0.0)
    private fun applies(name: String, qty: Double, unit: String, saved: MyFood? = null, drink: Boolean = false, off: Boolean = false) =
        FluidNote.applies(name, qty, unit, saved, drink, off)

    @Test fun `DH-35a the note text is exact`() {
        assertEquals("Not counted in hydration: no amount given", FLUID_NOTE)
    }

    @Test fun `DH-35a a fluid by unit with no drink row shows the note`() {
        assertTrue(applies("Fizzlo Zero cola", 1.0, "can"))
        assertTrue(applies("Invented juice", 1.0, "glass"))
        assertTrue(applies("Invented tea", 1.0, "cup"))
    }

    @Test fun `DH-35a DH-35b an amount in mL or L never shows the note, also for a saved food On`() {
        val on = MyFood("Invented shake", portion = 40.0, unit = "g", nutrients = nutrients, counts_in_hydration = true)
        listOf("ml", "mL", "L", "litres", "milliliter").forEach {
            assertFalse(it, applies("Invented chaas", 300.0, it))
            assertFalse(it, applies("Invented shake", 300.0, it, on))
        }
    }

    @Test fun `DH-35a alcohol and non-fluids never show the note`() {
        listOf("Brewly lager beer", "Tomato soup", "Chicken broth", "Dal tadka", "Kadhi", "Plain curd", "Yogurt", "Ice cream")
            .forEach { assertFalse(it, applies(it, 1.0, "cup")) }
    }

    @Test fun `DH-35a no note with a drink row, after switching Off, or for a food that is not a fluid by unit`() {
        assertFalse(applies("Invented cola", 1.0, "can", drink = true))
        assertFalse(applies("Invented cola", 1.0, "can", off = true))
        assertFalse(applies("Invented roti", 2.0, "roti"))
    }

    @Test fun `DH-35a a saved food On with a portion that gave no volume shows it, Off never does`() {
        val on = MyFood("Invented shake", portion = 40.0, unit = "g", nutrients = nutrients, counts_in_hydration = true)
        assertTrue(applies("Invented shake", 40.0, "g", on))
        assertFalse(applies("Invented shake", 40.0, "g", on.copy(counts_in_hydration = false)))
        assertFalse(applies("Invented shake", 40.0, "g", on.copy(counts_in_hydration = null)))
        val volume = on.copy(portion = 100.0, unit = "ml")
        assertFalse(applies("Invented shake", 250.0, "ml", volume.copy(counts_in_hydration = false)))
    }
}
