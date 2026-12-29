package com.piyushdoorwar.ahaarly.core.export

import com.piyushdoorwar.ahaarly.core.export.FoodLogCsv.Line
import com.piyushdoorwar.ahaarly.core.export.FoodLogCsv.Range
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FoodLogCsvTest {
    private val noon = 1_798_353_300_000L // 27 Dec 2026, 12:05 in India
    private val line = Line("2026-12-27", noon, 19_800, "Lunch", false, "Idli", amount = 2.0, unit = "piece", nutrients = mapOf("kcal" to 116.25, "sugar" to 0.0), source = "My Foods")

    private fun rows(vararg lines: Line) = FoodLogCsv.write(lines.toList()).removePrefix("\uFEFF").split("\r\n").dropLast(1)

    @Test fun `BK-29 the columns match the catalog, each nutrient with its unit`() {
        val head = rows()[0].split(",")
        assertEquals(9 + NutrientCatalog.all.size + 2, head.size)
        assertEquals(listOf("Food day", "Time", "Meal", "Kind", "Name", "Brand", "Amount", "Unit", "Volume (mL)"), head.take(9))
        assertEquals(NutrientCatalog.all.map { "${it.label} (${it.unit.symbol})" }, head.drop(9).dropLast(2))
        assertEquals(listOf("Source", "Note"), head.takeLast(2))
        assertEquals(head.size, rows(line)[1].split(",").size)
    }

    @Test fun `BK-29 unknown is empty and never 0, a stated zero is 0, and nothing is rounded`() {
        val cells = rows(line)[1].split(",")
        fun cell(key: String) = cells[9 + NutrientCatalog.all.indexOfFirst { it.key == key }]
        assertEquals("116.25", cell("kcal"))
        assertEquals("0", cell("sugar"))
        assertEquals("", cell("iron"))
        assertEquals(listOf("2026-12-27", "12:05", "Lunch", "food", "Idli", "", "2", "piece", ""), cells.take(9))
    }

    @Test fun `BK-29 a name can never run as a formula, and commas, quotes and line breaks stay in their cell`() {
        for (start in listOf("=", "+", "-", "@", "\t")) assertTrue(rows(line.copy(name = start + "SUM(A1)"))[1].contains(",'" + start + "SUM(A1),"))
        val odd = FoodLogCsv.write(listOf(line.copy(name = "Dal, \"tadka\"\nhome", note = "पनीर")))
        assertTrue(odd.contains(",\"Dal, \"\"tadka\"\"\nhome\","))
        assertTrue(odd.contains(",पनीर\r\n"))
    }

    @Test fun `BK-29 oldest first by food day, so a meal at half past midnight follows its evening`() {
        val late = line.copy(name = "Late snack", at = noon + 12 * 3_600_000L + 1_500_000L)
        val drink = Line("2026-12-28", noon + 20 * 3_600_000L, 19_800, "", true, "Water", volumeMl = 250.0)
        val names = rows(drink, late, line).drop(1).map { it.split(",").let { c -> c[0] + " " + c[1] + " " + c[4] } }
        assertEquals(listOf("2026-12-27 12:05 Idli", "2026-12-27 00:30 Late snack", "2026-12-28 08:05 Water"), names)
    }

    @Test fun `BK-29 the three ranges and the file name`() {
        val today = LocalDate.parse("2026-12-25")
        val logged = listOf(LocalDate.parse("2025-03-01"), LocalDate.parse("2026-12-24"))
        assertEquals("ahaarly-food-log-2026-11-26-to-2026-12-25.csv", FoodLogCsv.fileName(FoodLogCsv.days(Range.LAST_30_DAYS, today, logged)))
        assertEquals("ahaarly-food-log-2026-01-01-to-2026-12-25.csv", FoodLogCsv.fileName(FoodLogCsv.days(Range.THIS_YEAR, today, logged)))
        assertEquals("ahaarly-food-log-2025-03-01-to-2026-12-24.csv", FoodLogCsv.fileName(FoodLogCsv.days(Range.EVERYTHING, today, logged)))
    }
}
