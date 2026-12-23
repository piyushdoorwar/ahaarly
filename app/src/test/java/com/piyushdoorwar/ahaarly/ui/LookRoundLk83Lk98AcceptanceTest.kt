package com.piyushdoorwar.ahaarly.ui

import com.piyushdoorwar.ahaarly.core.format.Spoken
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import com.piyushdoorwar.ahaarly.core.model.nutrientRangeError
import com.piyushdoorwar.ahaarly.ui.day.composerTextEditable
import com.piyushdoorwar.ahaarly.ui.foods.noFoodMatch
import com.piyushdoorwar.ahaarly.ui.plan.removedNotice
import com.piyushdoorwar.ahaarly.ui.settings.CALORIES_TARGET_ERROR
import com.piyushdoorwar.ahaarly.ui.settings.FLUIDS_TARGET_ERROR
import com.piyushdoorwar.ahaarly.ui.settings.PROTEIN_TARGET_ERROR
import com.piyushdoorwar.ahaarly.ui.settings.STEPS_TARGET_ERROR
import com.piyushdoorwar.ahaarly.ui.settings.USAGE_EMPTY_HINT
import com.piyushdoorwar.ahaarly.ui.settings.profileBlockReason
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Black-box acceptance tests for spec/30-app-look.md LK-83..LK-98 (tester, from the spec only). */
class LookRoundLk83Lk98AcceptanceTest {

    // LK-88
    @Test fun `LK-88 full macros are spoken in words`() {
        assertEquals(
            "Protein 12 grams, carbohydrate 30 grams, fat 9 grams, fibre 4 grams",
            Spoken.macros(12.0, 30.0, 9.0, 4.0),
        )
    }

    @Test fun `LK-88 without fibre the fibre part is left out`() {
        val spoken = Spoken.macros(12.0, 30.0, 9.0)
        assertEquals("Protein 12 grams, carbohydrate 30 grams, fat 9 grams", spoken)
        assertFalse(spoken.contains("fibre", ignoreCase = true))
    }

    @Test fun `LK-88 a missing nutrient is read as not logged, never empty`() {
        val spoken = Spoken.macros(12.0, null, 9.0)
        assertTrue(spoken, spoken.contains("carbohydrate not logged", ignoreCase = true))
        assertTrue(spoken, spoken.contains("Protein 12 grams"))
        assertTrue(spoken, spoken.contains("fat 9 grams"))
        assertFalse(spoken, spoken.contains("\u2014"))
        assertFalse(spoken, spoken.contains("null"))
    }

    @Test fun `LK-88 all macros missing reads every name as not logged`() {
        val spoken = Spoken.macros(null, null, null, null, showFiber = true)
        listOf("protein", "carbohydrate", "fat", "fibre").forEach {
            assertTrue(spoken, spoken.contains("$it not logged", ignoreCase = true))
        }
        assertFalse(spoken, spoken.contains("gram"))
        assertFalse(spoken, spoken.contains("\u2014"))
    }

    @Test fun `LK-88 shown fibre with no value is not logged`() {
        val spoken = Spoken.macros(12.0, 30.0, 9.0, null, showFiber = true)
        assertTrue(spoken, spoken.contains("fibre not logged", ignoreCase = true))
    }

    @Test fun `LK-88 one gram is singular`() {
        val spoken = Spoken.macros(1.0, 30.0, 9.0)
        assertTrue(spoken, spoken.startsWith("Protein 1 gram,"))
        assertFalse(spoken, spoken.startsWith("Protein 1 grams"))
    }

    @Test fun `LK-88 zero is a value, not missing`() {
        val spoken = Spoken.macros(0.0, 30.0, 9.0)
        assertTrue(spoken, spoken.startsWith("Protein 0 grams"))
        assertFalse(spoken, spoken.contains("not logged"))
    }

    @Test fun `LK-88 notLogged names the nutrient`() {
        assertEquals("Sodium not logged", Spoken.notLogged("Sodium"))
        assertTrue(Spoken.MISSING_VALUE.isNotBlank())
        assertEquals("\u2014", Spoken.MISSING_VALUE)
    }

    // LK-89
    @Test fun `LK-89 every nutrient field error names the range and unit`() {
        assertTrue(NutrientCatalog.all.isNotEmpty())
        NutrientCatalog.all.forEach { nutrient ->
            val error = nutrientRangeError(nutrient)
            val plain = error.replace(",", "")
            val max = if (nutrient.max % 1.0 == 0.0) nutrient.max.toLong().toString() else nutrient.max.toString()
            assertTrue(error, error.startsWith("Enter "))
            assertTrue(error, plain.contains("0 to $max"))
            assertTrue(error, error.contains(nutrient.unit.symbol))
            assertFalse(error, error.contains("Invalid", ignoreCase = true))
        }
    }

    @Test fun `LK-89 energy error is in the UC-13 form`() {
        val energy = NutrientCatalog.all.first { it.unit.symbol == "kcal" }
        val error = nutrientRangeError(energy)
        assertTrue(error, Regex("""^Enter 0 to [0-9,.]+ kcal$""").matches(error))
    }

    private val ok = arrayOf("1990", "2000", "60", "2000", "8000")
    private fun reason(i: Int, value: String): String? {
        val v = ok.copyOf(); v[i] = value
        return profileBlockReason(v[0], v[1], v[2], v[3], v[4], currentYear = 2026)
    }

    @Test fun `LK-89 valid Profile targets give no save reason`() {
        assertNull(profileBlockReason(ok[0], ok[1], ok[2], ok[3], ok[4], 2026))
    }

    @Test fun `LK-89 calorie target field error matches the save reason, with boundaries`() {
        assertEquals(CALORIES_TARGET_ERROR, reason(1, "499"))
        assertEquals(CALORIES_TARGET_ERROR, reason(1, "10001"))
        assertEquals(CALORIES_TARGET_ERROR, reason(1, "abc"))
        assertNull(reason(1, "500"))
        assertNull(reason(1, "10000"))
        assertTrue(CALORIES_TARGET_ERROR.startsWith("Enter "))
    }

    @Test fun `LK-89 protein target field error matches the save reason, with boundaries`() {
        assertEquals(PROTEIN_TARGET_ERROR, reason(2, "0"))
        assertEquals(PROTEIN_TARGET_ERROR, reason(2, "1001"))
        assertNull(reason(2, "1"))
        assertNull(reason(2, "1000"))
        assertTrue(PROTEIN_TARGET_ERROR.startsWith("Enter "))
    }

    @Test fun `LK-89 fluid and step target errors match the save reason`() {
        assertEquals(FLUIDS_TARGET_ERROR, reason(3, "0"))
        assertEquals(FLUIDS_TARGET_ERROR, reason(3, "-5"))
        assertEquals(FLUIDS_TARGET_ERROR, reason(3, "1.5"))
        assertEquals(STEPS_TARGET_ERROR, reason(4, "0"))
        assertEquals(STEPS_TARGET_ERROR, reason(4, "12.5"))
        assertTrue(FLUIDS_TARGET_ERROR.startsWith("Enter "))
        assertTrue(STEPS_TARGET_ERROR.startsWith("Enter "))
    }

    // LK-92
    @Test fun `LK-92 food day reads EEE, d MMM, never ISO`() {
        val day = Spoken.day(LocalDate.of(2026, 12, 23))
        assertEquals("Wed, 23 Dec", day)
        assertFalse(day.contains("2026-12-23"))
        assertEquals("Fri, 1 Jan", Spoken.day(LocalDate.of(2027, 1, 1)))
    }

    @Test fun `LK-92 clock follows the phone's 12 or 24-hour setting`() {
        assertEquals("HH:mm", Spoken.clockPattern(true))
        assertEquals("h:mm a", Spoken.clockPattern(false))
        assertEquals("13:05", Spoken.clock(LocalTime.of(13, 5), true))
        assertEquals("00:30", Spoken.clock(LocalTime.of(0, 30), true))
        val afternoon = Spoken.clock(LocalTime.of(13, 5), false)
        assertTrue(afternoon, afternoon.startsWith("1:05"))
        assertTrue(afternoon, afternoon.contains("pm", ignoreCase = true))
        val midnight = Spoken.clock(LocalTime.of(0, 30), false)
        assertTrue(midnight, midnight.startsWith("12:30"))
        assertTrue(midnight, midnight.contains("am", ignoreCase = true))
        val noon = Spoken.clock(LocalTime.of(12, 0), false)
        assertTrue(noon, noon.startsWith("12:00"))
        assertTrue(noon, noon.contains("pm", ignoreCase = true))
    }

    // LK-94
    @Test fun `LK-94 My Foods search with no match names the query`() {
        assertEquals("No saved food matches \u201cpaneer tikka\u201d. Tap + to add it.", noFoodMatch("paneer tikka"))
    }

    @Test fun `LK-94 Usage empty hint`() {
        assertEquals("They appear here after you chat.", USAGE_EMPTY_HINT)
    }

    // LK-91
    @Test fun `LK-91 removing a plan item says Removed and the item`() {
        assertEquals("Removed Sample upma", removedNotice("Sample upma"))
    }

    // LK-98
    @Test fun `LK-98 the composer text stays editable while a reply runs or a lookup runs`() {
        assertTrue(composerTextEditable(busy = false, replyRunning = false, sendPending = false))
        assertTrue(composerTextEditable(busy = false, replyRunning = true, sendPending = false))
        assertTrue(composerTextEditable(busy = true, replyRunning = true, sendPending = false))
        // Clarified after the tester's report: a lookup is part of a running reply (SR-01); other
        // busy work and the moment before my message is saved keep the field locked.
        assertFalse(composerTextEditable(busy = true, replyRunning = false, sendPending = false))
        assertFalse(composerTextEditable(busy = true, replyRunning = true, sendPending = true))
    }
}
