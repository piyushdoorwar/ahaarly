package com.piyushdoorwar.ahaarly.core.dashboard

import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

/** Tester's black-box checks for DH-54..58 (spec 17): the W table and DH-57. */
class WeeklyBalanceAcceptanceTest {
    private val today = LocalDate.parse("2027-01-08")
    /** Six completed days then today; each pair is eaten to target. */
    private fun week(vararg days: Pair<Double?, Int?>, todayPair: Pair<Double?, Int?> = 5000.0 to 2000): List<MetricDay> =
        (0 until 6).map { i -> val d = days.getOrNull(i) ?: (null to 2400)
            MetricDay(today.minusDays(6L - i), d.first, d.second) } + MetricDay(today, todayPair.first, todayPair.second)
    private fun result(points: List<MetricDay>) = weeklyBalance(points, today) as WeeklyBalance.Result
    private fun four(total: Double) = week(2400.0 to 2400, 2400.0 to 2400, 2400.0 to 2400, (total - 7200) to 2400)
    private fun check(p: List<MetricDay>, headline: String, amounts: String, days: Int) {
        val r = result(p)
        assertEquals(headline, r.headline(Locale.US))
        assertEquals(amounts, r.amounts(Locale.US))
        assertEquals(days, r.days)
        assertEquals(6, r.completed)
    }

    @Test fun `DH-55 DH-56 W1 to W6`() {
        check(week(2100.0 to 2400, 2600.0 to 2400, 1900.0 to 2400, 2300.0 to 2400), "700 under", "8,900 of 9,600 kcal", 4)
        check(four(10400.0), "800 over", "10,400 of 9,600 kcal", 4)
        check(four(9120.0), "On track", "9,120 of 9,600 kcal", 4)
        check(four(9119.0), "481 under", "9,119 of 9,600 kcal", 4)
        check(four(10080.0), "On track", "10,080 of 9,600 kcal", 4)
        check(four(10081.0), "481 over", "10,081 of 9,600 kcal", 4)
    }

    @Test fun `DH-55 DH-56 W7 different targets and W8 one day`() {
        check(week(2100.0 to 2000, 2100.0 to 2240), "On track", "4,200 of 4,240 kcal", 2)
        check(week(1500.0 to 2000), "500 under", "1,500 of 2,000 kcal", 1)
    }

    @Test fun `DH-55 zero counts, today never, sum before rounding, halves up`() {
        check(week(0.0 to 2000), "2,000 under", "0 of 2,000 kcal", 1)
        check(week(1000.4 to 2000, 1000.4 to 2000), "1,999 under", "2,001 of 4,000 kcal", 2)
        check(week(1000.5 to 2000), "999 under", "1,001 of 2,000 kcal", 1)
        // A day with food but no target is left out of both totals (DH-57).
        check(week(3000.0 to null, 1500.0 to 2000), "500 under", "1,500 of 2,000 kcal", 1)
    }

    @Test fun `DH-56 five percent is compared without rounding`() {
        assertEquals("On track", result(week(2100.0 to 2001)).headline(Locale.US)) // 99 <= 100.05
        assertEquals("101 over", result(week(2102.0 to 2001)).headline(Locale.US))
    }

    @Test fun `DH-56 DH-58 six digit totals`() {
        val big = week(*Array(6) { 40000.0 to 20000 })
        assertEquals("120,000 over", result(big).headline(Locale.US))
        assertEquals("240,000 of 120,000 kcal", result(big).amounts(Locale.US))
    }

    @Test fun `DH-57 no data, then the average stays`() {
        assertEquals(WeeklyBalance.NoData, weeklyBalance(week(), today))
        assertEquals(WeeklyBalance.NoData, weeklyBalance(emptyList(), today))
        assertEquals(WeeklyBalance.Average, weeklyBalance(week(1500.0 to null), today))
        assertEquals(WeeklyBalance.Average, weeklyBalance(week(1500.0 to null, null to 2000), today))
    }

    @Test fun `DH-58 TalkBack reads one sentence`() {
        val w1 = result(week(2100.0 to 2400, 2600.0 to 2400, 1900.0 to 2400, 2300.0 to 2400))
        assertEquals("Weekly balance, 700 kilocalories under, 8,900 of 9,600 kilocalories, 4 of 6 days", w1.spoken(Locale.US))
        assertEquals("Weekly balance, on track, 9,120 of 9,600 kilocalories, 4 of 6 days", result(four(9120.0)).spoken(Locale.US))
    }
}
