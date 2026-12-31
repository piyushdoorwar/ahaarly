package com.piyushdoorwar.ahaarly.core.dashboard

import com.piyushdoorwar.ahaarly.core.proposal.ProposalParser
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import com.piyushdoorwar.ahaarly.data.db.DrinkEntry
import com.piyushdoorwar.ahaarly.data.db.FoodEntry
import com.piyushdoorwar.ahaarly.data.db.isLoggedDrink
import com.piyushdoorwar.ahaarly.data.db.withFoodEdit
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DashboardTest {
    private val today = LocalDate.parse("2026-12-07")

    @Test fun `DH-07b no Connect action before settings and permissions are checked`() {
        val steps = DashboardSource.STEPS
        val connected = DashboardConnection(available = true, granted = setOf(steps))
        assertNull(dashboardSourceStatus(steps, null, connected).connectionAction)
        assertNull(dashboardSourceStatus(steps, emptySet(), null).connectionAction)
        assertNull(dashboardSourceStatus(steps, setOf(steps), connected).connectionAction)
        assertEquals("Connect", dashboardSourceStatus(steps, emptySet(), connected).connectionAction)
        assertEquals("Reconnect", dashboardSourceStatus(steps, setOf(steps), connected.copy(granted = emptySet())).connectionAction)
    }

    @Test fun `DH-17 source state maps to a single header action`() {
        assertEquals(SourceHeaderAction.CONNECT, SourceStatus.DISABLED.headerAction)
        assertEquals(SourceHeaderAction.CONNECT, SourceStatus.REVOKED.headerAction)
        assertEquals(SourceHeaderAction.RETRY, SourceStatus.FAILED.headerAction)
        assertEquals(SourceHeaderAction.UNAVAILABLE, SourceStatus.UNAVAILABLE.headerAction)
        listOf(null, SourceStatus.UNCHECKED, SourceStatus.LOADING, SourceStatus.READY).forEach {
            assertNull(it.headerAction)
        }
    }

    @Test fun `DH-18 disconnected steps use dash but local data remains visible`() {
        for (status in SourceStatus.entries) {
            assertFalse(usesMetricPlaceholder(DashboardSource.NUTRITION, status, 0.0))
            assertFalse(usesMetricPlaceholder(DashboardSource.HYDRATION, status, 1450.4))
            assertFalse(usesMetricPlaceholder(DashboardSource.STEPS, status, 2000.0))
            assertEquals(status != SourceStatus.READY, usesMetricPlaceholder(DashboardSource.STEPS, status, null))
        }
        assertTrue(usesMetricPlaceholder(DashboardSource.NUTRITION, SourceStatus.UNCHECKED, null))
        assertTrue(usesMetricPlaceholder(DashboardSource.HYDRATION, SourceStatus.LOADING, null))
        assertFalse(usesMetricPlaceholder(DashboardSource.HYDRATION, SourceStatus.READY, null))
    }

    @Test fun `DH-04 uses seven dates and excludes today and gaps from weekly denominators`() {
        val dates = dashboardDates(today)
        assertEquals((1..7).toList(), dates.map { it.dayOfMonth })
        val points = dates.mapIndexed { index, date ->
            when (index) {
                0 -> MetricDay(date, 0.0, 500)
                1 -> MetricDay(date, 500.0, 500)
                2 -> MetricDay(date, 800.0, null)
                6 -> MetricDay(date, 1000.0, 500)
                else -> MetricDay(date, null, 500)
            }
        }
        val insight = weeklyInsight(points, today)
        assertEquals(3, insight.dataDays)
        assertEquals(2, insight.targetDays)
        assertEquals(1, insight.reachedDays)
        assertEquals(1300.0 / 3, requireNotNull(insight.average), 1e-9)
        assertNull(weeklyInsight(listOf(points.last()), today).average)
    }

    @Test fun `DH-05 hydration uses the same midnight as nutrition and steps`() {
        val zone = ZoneId.of("Asia/Kolkata")
        assertEquals(today.minusDays(1), DayBoundary.dayOf(ZonedDateTime.of(today.minusDays(1).atTime(23, 59), zone).toInstant(), zone))
        assertEquals(today, DayBoundary.dayOf(DayBoundary.startOf(today, zone).toInstant(), zone))
    }

    @Test fun `DH-06 skips own records and duplicate deliveries while preserving external sources and explicit zero`() {
        val own = "example.ahaarly"
        val local = mapOf("kcal" to 0.0, "protein_g" to 0.0)
        val external = ExternalRecord("example.importer", "1", mapOf("kcal" to 100.0, "sodium" to 300.0))
        val records = listOf(ExternalRecord(own, "1", local), external, external,
            ExternalRecord("example.other", "1", mapOf("kcal" to 25.0)))
        val totals = sumNutrients(listOf(local) + otherRecords(records, own))
        assertEquals(ReportedNutrient(125.0, false), totals["kcal"])
        assertEquals(ReportedNutrient(0.0, true), totals["protein_g"])
        assertEquals(ReportedNutrient(300.0, true), totals["sodium"])
        assertFalse(totals.containsKey("fiber_g"))
    }

    @Test fun `DH-06 counts locally saved water and coffee once when their Health Connect copies exist`() {
        val water = drink(500.0, water = true)
        val coffee = drink(200.0)
        val pendingDelete = drink(400.0, status = "pending_delete")
        val proposed = drink(250.0, status = "proposed")
        val local = listOf(water, coffee, pendingDelete, proposed).filter(DrinkEntry::isLoggedDrink)
        val other = ExternalRecord("example.watch", "third", 100.0)
        val external = otherRecords(listOf(ExternalRecord("example.ahaarly", "water", 500.0),
            ExternalRecord("example.ahaarly", "coffee", 200.0), other, other), "example.ahaarly")
        assertEquals(800.0, local.sumOf { it.volumeMl } + external.sum(), 0.0)
        assertEquals(500.0, local.filter { it.plainWater }.sumOf { it.volumeMl }, 0.0)
    }

    @Test fun `DH-09 target changes same day overwrite but historical targets and clears survive`() {
        val yesterday = today.minusDays(1)
        val initial = DashboardPreferences().withTargets(yesterday, DailyTargets(fluids = 1800))
        val edited = initial.withTargets(today, DailyTargets(fluids = 2000))
            .withTargets(today, DailyTargets(fluids = 2200))
            .withTargets(today.plusDays(1), DailyTargets())
        assertEquals(1800, edited.targetsOn(yesterday).fluids)
        assertEquals(2200, edited.targetsOn(today).fluids)
        assertNull(edited.targetsOn(yesterday.minusDays(1)).fluids)
        assertNull(edited.targetsOn(today.plusDays(2)).fluids)
    }

    @Test fun `DH-12 parses a hydration-only proposal and resolves only supported bottle amounts`() {
        val drinks = ProposalParser.drinks("""{"items":[],"drinks":[
            {"name":"Black coffee","plain_water":false,"volume_ml":200},
            {"name":"Water","plain_water":true,"my_bottle_fraction":1},
            {"name":"Water","plain_water":true,"my_bottle_fraction":0.5},
            {"name":"Coffee","plain_water":false},
            {"name":"Water","plain_water":true,"my_bottle_fraction":1.5},
            {"name":"Water","plain_water":true,"volume_ml":500,"my_bottle_fraction":1}
        ]}""")
        assertEquals(listOf(200.0, 500.0, 250.0, null, null, null), drinks.map { it.volume(500.0) })
        assertNull(drinks[1].volume(null))
        assertFalse(validDrinkMl(Double.NaN))
        assertFalse(validDrinkMl(MAX_DRINK_ML + 1))
        assertTrue(validDrinkMl(MAX_DRINK_ML))
    }

    @Test fun `DH-14 linked food time and serving updates keep the drink identifier and adjust actual volume`() {
        val original = FoodEntry(
            id = "food", date = today.toString(), eaten_at = 1L, eaten_at_offset = 0,
            meal_type = "snack", name = "Milk coffee", brand = null, quantity = 200.0, unit = "mL",
            kcal = 100.0, protein_g = 3.0, carbs_g = 9.0, fat_g = 4.0, fiber_g = null, nutrients = "{}",
            confidence = "high", note = null, proposal_message_id = null, created_at = 1L, updated_at = 1L,
        )
        val row = drink(200.0).copy(foodEntryId = original.id)
        val edited = original.copy(date = today.minusDays(1).toString(), eaten_at = 5, quantity = 0.3, unit = "litre")
        val result = row.withFoodEdit(original, edited)
        assertEquals(row.id, result.id)
        assertEquals(edited.date, result.date)
        assertEquals(5L, result.consumedAt)
        assertEquals(300.0, result.volumeMl, 1e-9)
        assertEquals(200.0, row.withFoodEdit(original, edited.copy(unit = "cup")).volumeMl, 0.0)
    }

    private fun drink(ml: Double, water: Boolean = false, status: String = "local") =
        DrinkEntry("drink", today.toString(), 1, 0, if (water) "Water" else "Coffee", water, ml, status = status)
}
