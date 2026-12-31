package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class ChatStartersTest {
    private val now = ZonedDateTime.parse("2026-12-10T08:00:00+05:30[Asia/Kolkata]")
    private fun food(id: String, name: String, unit: String = "piece") = FoodReference(id,
        MyFood(name = name, portion = 1.0, unit = unit,
            nutrients = mapOf("kcal" to 100.0, "protein_g" to 3.0, "carbs_g" to 18.0, "fat_g" to 2.0)))
    private val roti = food("roti", "Roti")
    private val oats = food("oats", "Oats", "g")
    private fun row(id: String?, daysAgo: Long, hour: Int, amount: Double, unit: String = "piece"): StarterHistory {
        val at = now.minusDays(daysAgo).withHour(hour)
        return StarterHistory(DayBoundary.dayOf(at.toInstant(), at.zone).toString(),
            at.toInstant().toEpochMilli(), at.offset.totalSeconds, id, amount, unit)
    }
    private fun build(history: List<StarterHistory>, hasKey: Boolean = true,
        library: List<FoodReference> = listOf(roti, oats), clock: ZonedDateTime = now) =
        ChatStarters.build(library, 300.0, null, history, clock, hasKey)

    @Test fun `EC-01 new users get fixed examples and no-key suggestions are parseable`() {
        assertEquals(listOf("250 ml water", "2 roti and dal for lunch", "Lunch 600 kcal"), build(emptyList()))
        val local = build(emptyList(), false)
        assertEquals(listOf("250 ml water", "Lunch 600 kcal"), local)
        assertTrue(local.all { QuickEntry.read(it, listOf(roti, oats), 300.0, null).complete })
    }

    @Test fun `EC-01 frequency and usual portion in current time band determine starter`() {
        val history = listOf(row("roti", 1, 8, 2.0), row("roti", 2, 8, 2.0), row("roti", 3, 9, 1.0),
            row("oats", 1, 8, 40.0, "g")) + (1L..6L).map { row("oats", it, 20, 50.0, "g") }
        assertEquals(listOf("2 Roti", "300 ml water", "What did I eat yesterday?"), build(history))
        assertEquals(listOf("2 Roti", "300 ml water"), build(history, false))
        assertEquals("50 g Oats", build(history, clock = now.withHour(20)).first())
    }

    @Test fun `EC-01 recent amount breaks ties and stale or future rows are ignored`() {
        val history = listOf(row("roti", 1, 8, 3.0), row("roti", 2, 8, 2.0),
            row("roti", 31, 8, 9.0), row("roti", -1, 8, 9.0))
        assertEquals("3 Roti", build(history).first())
    }

    @Test fun `EC-02 ambiguous deleted and incompatible foods never become starters`() {
        val history = listOf(row("roti", 1, 8, 2.0), row("deleted", 1, 8, 1.0))
        assertEquals(listOf("300 ml water", "What did I eat yesterday?"),
            build(history, library = listOf(roti, roti.copy(id = "other"))))
        assertEquals(listOf("300 ml water"), build(history, false, emptyList()))
        assertEquals(listOf("300 ml water", "What did I eat yesterday?"),
            build(listOf(row("roti", 1, 8, 50.0, "g"))))
    }

    @Test fun `EC-01 yesterday changes at midnight and no-key hides question`() {
        val early = now.withHour(0)
        val prior = row(null, 1, 12, 1.0)
        assertEquals(listOf("300 ml water", "What did I eat yesterday?"), build(listOf(prior), clock = early))
        assertEquals(listOf("300 ml water"), build(listOf(prior), false, clock = early))
        assertEquals(listOf("300 ml water"), build(listOf(prior), clock = now.minusDays(1).withHour(23)))
    }
}
