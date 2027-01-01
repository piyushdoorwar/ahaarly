package com.piyushdoorwar.ahaarly.core.dashboard

import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class WeeklyBalanceTest {
    private val today = LocalDate.parse("2027-01-08")

    /** Six completed days, oldest first, then today. */
    private fun week(vararg days: Pair<Double?, Int?>, now: Pair<Double?, Int?> = 5_000.0 to 2_400) =
        (days.toList() + List(6 - days.size) { null to 2_400 } + now)
            .mapIndexed { i, (eaten, target) -> MetricDay(today.minusDays(6L - i), eaten, target) }

    private fun shown(vararg days: Pair<Double?, Int?>): Triple<String, String, String> {
        val result = weeklyBalance(week(*days), today) as WeeklyBalance.Result
        return Triple(result.headline(Locale.US), result.amounts(Locale.US), result.coverage)
    }

    private fun four(total: Double) = arrayOf<Pair<Double?, Int?>>(total to 2_400, 0.0 to 2_400, 0.0 to 2_400, 0.0 to 2_400)

    @Test fun `DH-55 DH-56 W1 to W6 sums, coverage and result`() {
        assertEquals(Triple("700 under", "8,900 of 9,600 kcal", "4 of 6 days"),
            shown(2_100.0 to 2_400, 2_600.0 to 2_400, 1_900.0 to 2_400, 2_300.0 to 2_400))
        assertEquals(Triple("800 over", "10,400 of 9,600 kcal", "4 of 6 days"), shown(*four(10_400.0)))
        assertEquals("On track", shown(*four(9_120.0)).first)
        assertEquals("481 under", shown(*four(9_119.0)).first)
        assertEquals("On track", shown(*four(10_080.0)).first)
        assertEquals("481 over", shown(*four(10_081.0)).first)
    }

    @Test fun `DH-55 DH-56 W7 and W8 each day keeps its own target and one day is enough`() {
        assertEquals(Triple("On track", "4,200 of 4,240 kcal", "2 of 6 days"), shown(2_100.0 to 2_000, 2_100.0 to 2_240))
        assertEquals(Triple("500 under", "1,500 of 2,000 kcal", "1 of 6 days"), shown(1_500.0 to 2_000))
        // DH-57: a day with food and no target is left out of both totals.
        assertEquals(Triple("500 under", "1,500 of 2,000 kcal", "1 of 6 days"), shown(900.0 to null, 1_500.0 to 2_000))
    }

    @Test fun `DH-55 amounts are added before rounding once, halves up`() =
        assertEquals("3 of 2,000 kcal", shown(1.25 to 1_000, 1.25 to 1_000).second)

    @Test fun `DH-57 no data, and the average stays when no day has both`() {
        assertEquals(WeeklyBalance.NoData, weeklyBalance(week(), today))
        assertEquals(WeeklyBalance.Average, weeklyBalance(week(2_100.0 to null), today))
        assertEquals(WeeklyBalance.Average, weeklyBalance(week(2_100.0 to null, null to 2_400), today))
    }

    @Test fun `DH-58 TalkBack reads the column as one item`() {
        fun spoken(total: Double) = (weeklyBalance(week(*four(total)), today) as WeeklyBalance.Result).spoken(Locale.US)
        assertEquals("Weekly balance, 700 kilocalories under, 8,900 of 9,600 kilocalories, 4 of 6 days", spoken(8_900.0))
        assertEquals("Weekly balance, on track, 9,600 of 9,600 kilocalories, 4 of 6 days", spoken(9_600.0))
    }
}
