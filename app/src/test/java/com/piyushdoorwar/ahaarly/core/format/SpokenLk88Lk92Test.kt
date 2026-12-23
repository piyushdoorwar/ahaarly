package com.piyushdoorwar.ahaarly.core.format

import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import com.piyushdoorwar.ahaarly.core.model.nutrientRangeError
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpokenLk88Lk92Test {
    @Test fun `LK-88 macros are read in words with fibre when the row shows it`() {
        assertEquals("Protein 12 grams, carbohydrate 30 grams, fat 9 grams, fibre 4 grams",
            Spoken.macros(12.0, 30.0, 9.0, 4.0))
    }

    @Test fun `LK-88 fibre is left out when the row does not show it`() {
        assertEquals("Protein 12 grams, carbohydrate 30 grams, fat 9 grams", Spoken.macros(12.0, 30.0, 9.0, showFiber = false))
        assertEquals("Protein 12 grams, carbohydrate 30 grams, fat 9 grams", Spoken.macros(12.0, 30.0, 9.0))
    }

    @Test fun `LK-88 a missing value is read as not logged, never as empty`() {
        assertEquals("Protein not logged, carbohydrate 30 grams, fat not logged, fibre not logged",
            Spoken.macros(null, 30.0, Double.NaN, null, showFiber = true))
        assertEquals("Carbs not logged", Spoken.notLogged("Carbs"))
        assertEquals("\u2014", Spoken.MISSING_VALUE)
    }

    @Test fun `LK-88 one gram is singular`() {
        assertEquals("Protein 1 gram, carbohydrate 0 grams, fat 2 grams", Spoken.macros(1.0, 0.0, 2.0))
    }

    @Test fun `LK-92 clock times follow the 12 or 24-hour setting`() {
        assertEquals("HH:mm", Spoken.clockPattern(true))
        assertEquals("h:mm a", Spoken.clockPattern(false))
        assertEquals("14:05", Spoken.clock(LocalTime.of(14, 5), true))
        assertTrue(Spoken.clock(LocalTime.of(14, 5), false).startsWith("2:05"))
    }

    @Test fun `LK-92 a food day is shown in the Dashboard format, not as an ISO date`() {
        val date = LocalDate.of(2026, 12, 23)
        assertEquals(date.format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.getDefault())), Spoken.day(date))
        assertFalse(Spoken.day(date).contains("2026-12-23"))
    }

    @Test fun `LK-89 a nutrient field error names the range and the unit`() {
        NutrientCatalog.all.forEach { nutrient ->
            val text = nutrientRangeError(nutrient)
            assertTrue(text, text.startsWith("Enter ${nutrient.label.lowercase()} from 0 to "))
            assertTrue(text, text.endsWith(" ${nutrient.unit.symbol}"))
        }
    }
}
