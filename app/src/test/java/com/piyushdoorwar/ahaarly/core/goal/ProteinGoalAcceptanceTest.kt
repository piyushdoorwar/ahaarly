package com.piyushdoorwar.ahaarly.core.goal

import com.piyushdoorwar.ahaarly.core.auth.AuthPolicy
import com.piyushdoorwar.ahaarly.core.dashboard.DailyTargets
import com.piyushdoorwar.ahaarly.core.dashboard.DashboardPreferences
import com.piyushdoorwar.ahaarly.core.lookup.HealthKind
import com.piyushdoorwar.ahaarly.core.model.AboutMe
import com.piyushdoorwar.ahaarly.data.goal.GoalReadings
import com.piyushdoorwar.ahaarly.data.goal.proteinOutcome
import com.piyushdoorwar.ahaarly.data.prefs.Settings
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Black-box acceptance tests for spec 44 (automatic daily protein target), written by the tester from
 * the spec and the public signatures only. Expected numbers are worked out from the spec.
 */
class ProteinGoalAcceptanceTest {
    private val today: LocalDate = LocalDate.of(2026, 12, 22)
    private val zone: ZoneId = ZoneId.of("Asia/Kolkata")
    private val none = ProteinGoal.STRENGTH_NONE
    private val one = ProteinGoal.STRENGTH_ONE
    private val two = ProteinGoal.STRENGTH_TWO_PLUS

    private fun ms(date: LocalDate) = date.atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    private fun hc(v: Double, date: LocalDate = today.minusDays(4)) = MeasureChoice(v, MeasureSource.HEALTH_CONNECT, ms(date))
    private fun prof(v: Double, date: LocalDate = today.minusDays(20)) = MeasureChoice(v, MeasureSource.PROFILE, ms(date))
    private fun days(n: Int, active: Double? = null, steps: Long? = null) =
        (1..n).map { ActivityDay(today.minusDays(it.toLong()), active, steps) }

    private fun inputs(
        age: Int? = 30, kg: Double? = 75.0, cm: Double? = 175.0, goal: String? = null,
        activity: List<ActivityDay> = emptyList(), sex: String? = null,
    ) = GoalInputs(age?.let { today.year - it }, sex, goal, kg?.let { hc(it) }, cm?.let { prof(it) }, activity)

    private fun ready(i: GoalInputs, s: String? = null): AutomaticProtein {
        val out = ProteinGoal.compute(i, s, today)
        assertTrue("expected Ready, got $out", out is ProteinOutcome.Ready)
        return (out as ProteinOutcome.Ready).target
    }

    private fun unavailable(i: GoalInputs): ProteinOutcome.Unavailable {
        val out = ProteinGoal.compute(i, null, today)
        assertTrue("expected Unavailable, got $out", out is ProteinOutcome.Unavailable)
        return out as ProteinOutcome.Unavailable
    }

    private data class Row(val id: String, val i: GoalInputs, val s: String?, val column: ProteinColumn, val g: Int, val up: Int?)

    private fun rows() = listOf(
        Row("P1", inputs(goal = "gain"), two, ProteinColumn.STRENGTH, 120, 165),
        Row("P2", inputs(age = 40, kg = 90.0, cm = 160.0, goal = "maintain"), none, ProteinColumn.SEDENTARY, 65, null),
        Row("P3", inputs(kg = 90.0, cm = 160.0, goal = "lose"), two, ProteinColumn.STRENGTH, 100, 155),
        Row("P4", inputs(kg = 90.0, cm = 160.0, goal = "lose"), none, ProteinColumn.SEDENTARY, 75, null),
        Row("P5", inputs(goal = "lose", activity = days(7, 400.0)), none, ProteinColumn.ACTIVE, 105, null),
        Row("P6", inputs(goal = "lose", activity = days(2, 600.0)), none, ProteinColumn.SEDENTARY, 90, null),
        Row("P7", inputs(goal = "maintain"), one, ProteinColumn.ACTIVE, 90, null),
        Row("P8", inputs(goal = "maintain", activity = days(7, 299.0)), none, ProteinColumn.SEDENTARY, 75, null),
        Row("P9", inputs(goal = "maintain", activity = days(7, 300.0)), none, ProteinColumn.ACTIVE, 90, null),
        Row("P10", inputs(goal = "maintain", activity = days(7, steps = 12000)), none, ProteinColumn.ACTIVE, 90, null),
        Row("P11", inputs(goal = "maintain", activity = days(7, steps = 11999)), none, ProteinColumn.SEDENTARY, 75, null),
        Row("P12", inputs(age = 70, kg = 55.0, cm = 155.0, goal = "maintain"), none, ProteinColumn.SEDENTARY, 65, null),
        Row("P13", inputs(age = 64, kg = 55.0, cm = 155.0, goal = "maintain"), none, ProteinColumn.SEDENTARY, 55, null),
        Row("P14", inputs(kg = 62.5, cm = 170.0, goal = "maintain"), two, ProteinColumn.STRENGTH, 90, 100),
        Row("P15", inputs(kg = 80.0, cm = 180.0, goal = "lose"), two, ProteinColumn.STRENGTH, 130, 190),
        Row("P16", inputs(), null, ProteinColumn.SEDENTARY, 75, null),
    )

    @Test fun `PT-02 to PT-09 worked examples P1 to P16`() {
        val wrong = rows().mapNotNull { r ->
            val t = ready(r.i, r.s)
            val got = Triple(t.column, t.grams, t.upperGrams)
            val want = Triple(r.column, r.g, r.up)
            if (got == want) null else "${r.id}: expected $want got $got"
        }
        assertEquals(emptyList<String>(), wrong)
    }

    @Test fun `PT-09 range text only in the strength column`() {
        assertEquals("Range 120 to 165 g", ProteinGoal.rangeText(ready(inputs(goal = "gain"), two)))
        assertNull(ProteinGoal.rangeText(ready(inputs(goal = "gain"), one)))
    }

    @Test fun `PT-01 unanswered gives the same number as None`() {
        for (g in listOf(null, "lose", "maintain", "gain")) for (a in listOf(emptyList(), days(7, 500.0))) {
            val x = ready(inputs(goal = g, activity = a), null)
            val y = ready(inputs(goal = g, activity = a), none)
            assertEquals(y.grams to y.column, x.grams to x.column)
        }
    }

    @Test fun `PT-02 sex is not an input`() {
        for (sex in listOf(null, "female", "male", "other")) assertEquals(120, ready(inputs(goal = "gain", sex = sex), two).grams)
    }

    @Test fun `PT-03 missing inputs give no target and sex is never listed`() {
        assertEquals(listOf(MissingInput.BIRTH_YEAR), unavailable(inputs(age = null)).missing)
        assertEquals(listOf(MissingInput.WEIGHT), unavailable(inputs(kg = null)).missing)
        assertEquals(listOf(MissingInput.HEIGHT), unavailable(inputs(cm = null)).missing)
        assertEquals(
            setOf(MissingInput.BIRTH_YEAR, MissingInput.WEIGHT, MissingInput.HEIGHT),
            unavailable(inputs(age = null, kg = null, cm = null)).missing.toSet(),
        )
    }

    @Test fun `PT-03 age bounds and messages`() {
        assertEquals("Automatic targets are for adults 18 and over.", unavailable(inputs(age = 17)).ageMessage)
        assertEquals("Check your birth year in Personal information.", unavailable(inputs(age = 101)).ageMessage)
        ready(inputs(age = 18))
        ready(inputs(age = 100))
    }

    @Test fun `PT-04 weight cap is exact and has no lower bound`() {
        assertEquals(64.0, ready(inputs(kg = 90.0, cm = 160.0)).weightUsedKg, 1e-9)
        assertEquals(30.0, ready(inputs(kg = 30.0, cm = 230.0)).weightUsedKg, 1e-9)
        assertEquals(30, ready(inputs(kg = 30.0, cm = 230.0)).grams)
        // Extremes: 250 kg at 120 cm uses 36 kg.
        assertEquals(35, ready(inputs(kg = 250.0, cm = 120.0)).grams)
        assertEquals(36.0, ready(inputs(kg = 250.0, cm = 120.0)).weightUsedKg, 1e-9)
    }

    @Test fun `PT-05 strength answer beats activity`() {
        assertEquals(ProteinColumn.STRENGTH, ready(inputs(activity = emptyList()), two).column)
        assertEquals(ProteinColumn.ACTIVE, ready(inputs(activity = days(7, 1500.0)), one).column)
        assertEquals(ProteinColumn.ACTIVE, ready(inputs(activity = days(7, 10.0)), one).column)
        assertEquals(ProteinColumn.STRENGTH, ready(inputs(activity = days(7, 1500.0)), two).column)
    }

    @Test fun `PT-06 active needs three days with data and a mean of 300`() {
        fun col(a: List<ActivityDay>, kg: Double = 75.0) = ready(inputs(kg = kg, activity = a)).column
        assertEquals(ProteinColumn.SEDENTARY, col(days(2, 2000.0)))
        assertEquals(ProteinColumn.ACTIVE, col(days(3, 300.0)))
        // Zero days are no data, not days that pull the mean down or count toward 3.
        assertEquals(ProteinColumn.ACTIVE, col(days(3, 300.0) + (4..7).map { ActivityDay(today.minusDays(it.toLong()), 0.0, 0) }))
        assertEquals(ProteinColumn.SEDENTARY, col(days(2, 600.0) + ActivityDay(today.minusDays(3), 0.0, 0)))
        // Active calories win over steps and are never added to them.
        assertEquals(ProteinColumn.SEDENTARY, col(days(7, 200.0, 20000)))
        // Steps use the actual weight, not the capped one: 90 kg needs 10,000 steps.
        assertEquals(ProteinColumn.ACTIVE, ready(inputs(kg = 90.0, cm = 160.0, activity = days(7, steps = 10000))).column)
        assertEquals(ProteinColumn.SEDENTARY, ready(inputs(kg = 90.0, cm = 160.0, activity = days(7, steps = 9999))).column)
        // Today and days older than 7 completed days are not counted.
        val outside = listOf(0L, 8L, 9L, 10L).map { ActivityDay(today.minusDays(it), 2000.0) }
        assertEquals(ProteinColumn.SEDENTARY, col(outside))
    }

    @Test fun `PT-07 age 65 floor changes only sedentary maintain`() {
        assertEquals(1.2, ready(inputs(age = 65)).gramsPerKg, 1e-9)
        assertTrue(ready(inputs(age = 65)).ageRaised)
        assertEquals(1.0, ready(inputs(age = 64)).gramsPerKg, 1e-9)
        assertFalse(ready(inputs(age = 65, goal = "lose")).ageRaised)
        assertFalse(ready(inputs(age = 80), one).ageRaised)
        assertFalse(ready(inputs(age = 80), two).ageRaised)
    }

    @Test fun `PT-07 PT-08 PT-09 every weight in range matches exact decimal arithmetic`() {
        val table = mapOf(
            "maintain" to Triple("1.0" to "1.2", "1.4", "1.6"),
            "lose" to Triple("1.2" to "1.4", "1.6", "2.4"),
            "gain" to Triple("1.2" to "1.4", "1.6", "2.2"),
        )
        fun r5(v: BigDecimal) = v.divide(BigDecimal(5)).setScale(0, RoundingMode.HALF_UP).toInt() * 5
        val wrong = mutableListOf<String>()
        for (tenth in 300..2500) for (cm in listOf("120", "152.5", "160", "170", "175", "230")) for ((goal, c) in table) {
            val w = BigDecimal(tenth).movePointLeft(1)
            val h = BigDecimal(cm).movePointLeft(2)
            val used = w.min(BigDecimal(25) * h * h)
            for ((s, rate) in listOf(none to c.first.first, one to c.first.second, two to c.second)) {
                val t = ready(inputs(kg = w.toDouble(), cm = cm.toDouble(), goal = goal), s)
                val want = r5(BigDecimal(rate) * used) to (if (s == two) r5(BigDecimal(c.third) * used) else null)
                if ((t.grams to t.upperGrams) != want) wrong += "$w kg $cm cm $goal $s expected $want got ${t.grams to t.upperGrams}"
            }
        }
        assertEquals("first of ${wrong.size}", emptyList<String>(), wrong.take(10))
    }

    @Test fun `PT-10 the target does not depend on a calorie target`() {
        val a = proteinOutcome(AboutMe(birthYear = 1996, weightKg = 75.0, weightSavedAt = ms(today), heightCm = 175.0,
            heightSavedAt = ms(today), calorieMode = "fixed", calorieTarget = 500), null, today)
        assertEquals(75, (a as ProteinOutcome.Ready).target.grams)
    }

    @Test fun `PT-11 PT-22 profile values alone when reads are absent or activity failed`() {
        val about = AboutMe(birthYear = 1996, goal = "maintain", weightKg = 75.0, weightSavedAt = ms(today), heightCm = 175.0,
            heightSavedAt = ms(today))
        val refused = proteinOutcome(about, GoalReadings(today, granted = emptySet()), today) as ProteinOutcome.Ready
        assertEquals(75, refused.target.grams)
        val failed = proteinOutcome(about, GoalReadings(today, failed = true, activityFailed = true), today) as ProteinOutcome.Ready
        assertEquals(ProteinColumn.SEDENTARY, failed.target.column)
        val unavailable = proteinOutcome(about, GoalReadings(today, available = false), today) as ProteinOutcome.Ready
        assertEquals(75, unavailable.target.grams)
    }

    @Test fun `PT-13 defaults and upgrade, one mode for both`() {
        fun modes(a: AboutMe) = a.mode to a.proteinModeInEffect
        val automatic = "automatic" to "automatic"
        val fixed = "fixed" to "fixed"
        assertEquals(automatic, modes(AboutMe()))
        assertEquals(fixed, modes(AboutMe(proteinTarget = 90)))
        assertEquals(fixed, modes(AboutMe(calorieTarget = 2000)))
        assertEquals(automatic, modes(AboutMe(calorieTarget = 2000, proteinTarget = 90,
            calorieMode = "automatic", proteinMode = "automatic")))
        assertEquals(fixed, modes(AboutMe(calorieMode = "fixed", proteinMode = "fixed")))
        // Two different stored modes are not a choice: the typed number decides.
        assertEquals(fixed, modes(AboutMe(calorieTarget = 2000, calorieMode = "fixed", proteinMode = "automatic")))
    }

    @Test fun `PT-13 PT-21 an older backup without mode or strength restores by the target`() {
        val json = Json { ignoreUnknownKeys = true }
        val old = json.decodeFromString<AboutMe>("""{"birthYear":1996,"proteinTarget":90}""")
        assertNull(old.strength)
        assertEquals("fixed", old.proteinModeInEffect)
        assertEquals(90, old.proteinTarget)
        assertEquals("fixed", json.decodeFromString<AboutMe>("""{"calorieTarget":2000}""").proteinModeInEffect)
        val new = AboutMe(strength = two, proteinMode = "automatic", proteinTarget = 90)
        assertEquals(new, json.decodeFromString<AboutMe>(json.encodeToString(new)))
    }

    @Test fun `PT-21 profile sync carries only the last Fixed protein number`() {
        val about = AboutMe(strength = two, proteinMode = "automatic", proteinTarget = 90, birthYear = 1996)
        val payload = AuthPolicy.toUpdatePayload("Demo", about, null, null, emptySet())
        assertEquals(90, payload.profile?.proteinTarget)
        val text = Json.encodeToString(payload)
        assertFalse(text, listOf("two_plus", "strength", "proteinMode", "automatic").any { it in text })
    }

    @Test fun `PT-18 history keeps a protein marker separate from the calorie marker and no range`() {
        val d = LocalDate.of(2026, 12, 20)
        val h = DashboardPreferences()
            .withTargets(d, DailyTargets(calories = 2000, protein = 120, proteinAutomatic = true))
            .withTargets(d.plusDays(1), DailyTargets(calories = 2000, protein = 105, proteinAutomatic = true))
        assertEquals(120, h.targetsOn(d).protein)
        assertTrue(h.targetsOn(d).proteinAutomatic)
        assertFalse(h.targetsOn(d).caloriesAutomatic)
        assertEquals(105, h.targetsOn(d.plusDays(5)).protein)
        assertEquals(h, Json.decodeFromString<DashboardPreferences>(Json.encodeToString(h)))
    }

    @Test fun `PT-17 PT-20 the target in effect for a day`() {
        val t = ready(inputs(goal = "gain"), two).copy(date = today.toString())
        val auto = Settings(photoDays = 30, aboutMe = AboutMe(calorieMode = "automatic", proteinMode = "automatic", proteinTarget = 90), automaticProtein = t,
            dashboard = DashboardPreferences().withTargets(today.minusDays(3), DailyTargets(protein = 105, proteinAutomatic = true)))
        assertEquals(120, auto.proteinTargetOn(today))
        assertEquals(105, auto.proteinTargetOn(today.minusDays(2)))
        assertEquals(90, auto.copy(aboutMe = AboutMe(proteinMode = "fixed", proteinTarget = 90)).proteinTargetOn(today))
    }

    private fun lines(t: AutomaticProtein) = ProteinGoal.breakdown(t, zone)
    private fun texts(t: AutomaticProtein) = lines(t).flatMap { listOf(it.text) + it.details }

    private fun assertLines(t: AutomaticProtein, vararg want: String) {
        val got = texts(t)
        val missing = want.filter { it !in got }
        assertTrue("missing $missing in $got", missing.isEmpty())
        val all = got.joinToString(" ").lowercase()
        for (bad in listOf("bmi", "overweight", "ideal")) assertFalse("$bad in $all", bad in all)
    }

    @Test fun `PT-15 lines for P1, P2, P12, P8 and P6`() {
        val r = rows().associateBy { it.id }
        fun t(id: String) = ready(r.getValue(id).i, r.getValue(id).s)
        assertLines(t("P1"), "Weight used 75.0 kg",
            "1.6 g for each kg: strength training 2 or more days, gaining weight",
            "Today's target 120 g (rounded to 5 g)",
            "Range 120 to 165 g. The target is the low end; more, up to the top, is also reasonable with strength training.")
        assertLines(t("P2"), "Weight used 64.0 kg", "Your weight is 90.0 kg. For 160 cm, protein is worked out on 64.0 kg.",
            "1.0 g for each kg: mostly sitting, maintaining weight",
            "Not enough activity data in the last 7 days (0 of 7 days), so counted as not active.",
            "Today's target 65 g (rounded to 5 g)")
        assertLines(t("P12"), "Weight used 55.0 kg", "At least 1.2 g for each kg from age 65", "Today's target 65 g (rounded to 5 g)")
        assertTrue(texts(t("P12")).any { it.startsWith("1.2 g for each kg: mostly sitting") })
        assertLines(t("P8"), "Recent activity: 299 kcal a day on average. 300 or more counts as active.")
        assertLines(t("P6"), "Not enough activity data in the last 7 days (2 of 7 days), so counted as not active.")
    }

    @Test fun `PT-15 rate reasons, goal not set and no activity line when strength decides`() {
        assertLines(ready(inputs(goal = "maintain"), one), "1.2 g for each kg: strength training 1 day, maintaining weight")
        assertLines(ready(inputs(goal = "lose", activity = days(7, 420.0))), "1.4 g for each kg: active, losing weight",
            "Recent activity: 420 kcal a day on average. 300 or more counts as active.")
        assertTrue(texts(ready(inputs())).any { "goal not set, so maintaining" in it })
        for (s in listOf(one, two)) assertFalse(texts(ready(inputs(activity = days(7, 420.0)), s)).any { "activity" in it.lowercase() })
    }

    @Test fun `PT-15 a mean just under 300 does not read as 300`() {
        // P11: mean 299.975 is not active, so the line must not say the average is 300.
        val got = texts(ready(inputs(goal = "maintain", activity = days(7, steps = 11999))))
        assertFalse(got.toString(), got.any { it.startsWith("Recent activity: 300 kcal") })
    }

    @Test fun `PT-15 TalkBack reads g as grams`() {
        for (l in lines(ready(inputs(age = 70, kg = 90.0, cm = 160.0), two))) {
            assertFalse(l.spoken, Regex("\\d g\\b").containsMatchIn(l.spoken))
        }
    }

    @Test fun `PT-16 PT-14 wording`() {
        assertEquals("An estimate from your weight, height, age, goal and training. It is not medical or dietary advice. " +
            "If you have kidney disease, are pregnant or breastfeeding, have another medical condition or are on a supervised " +
            "diet, use a Fixed target agreed with your doctor or dietitian.", ProteinGoal.ESTIMATE_TEXT)
        assertEquals("An estimate. With kidney disease or in pregnancy, use Fixed.", ProteinGoal.SHORT_NOTE)
        assertEquals("Exercises that work your muscles against weight or resistance, such as weights, bands or push-ups. " +
            "Used for the automatic protein target.", ProteinGoal.STRENGTH_HELPER)
        assertEquals(listOf("None", "1 day a week", "2 or more days a week"), ProteinGoal.STRENGTH.values.toList())
    }

    @Test fun `PT-19 Claude line is sent only when every used kind is shared`() {
        val line = "Daily protein target: 90 g (automatic estimate for today)"
        fun claude(t: AutomaticProtein?, kinds: Set<HealthKind>) = ProteinGoal.claudeLine("automatic", 70, t, kinds)
        val active = ready(inputs(goal = "maintain", activity = days(7, 500.0)))
        val all = setOf(HealthKind.WEIGHT, HealthKind.ACTIVE_CALORIES)
        assertEquals(line, claude(active, all))
        assertNull(claude(active, all - HealthKind.WEIGHT))
        assertNull(claude(active, all - HealthKind.ACTIVE_CALORIES))
        // Activity decided the column even though the answer was "not active".
        val idle = ready(inputs(activity = days(3, 100.0)))
        assertNull(claude(idle, setOf(HealthKind.WEIGHT)))
        // Fewer than 3 days: activity decided nothing.
        assertEquals("Daily protein target: 75 g (automatic estimate for today)",
            claude(ready(inputs(activity = days(2, 500.0))), setOf(HealthKind.WEIGHT)))
        // Strength 1 or 2+: activity is not used.
        assertEquals(line, claude(ready(inputs(activity = days(7, 500.0)), one), setOf(HealthKind.WEIGHT)))
        val steps = ready(inputs(activity = days(7, steps = 13000)))
        assertNull(claude(steps, setOf(HealthKind.WEIGHT, HealthKind.ACTIVE_CALORIES)))
        // Profile weight and height need no sharing.
        val own = ready(GoalInputs(1996, null, null, prof(75.0), prof(175.0)))
        assertEquals("Daily protein target: 75 g (automatic estimate for today)", claude(own, emptySet()))
        // Height from Health Connect needs height sharing.
        assertNull(claude(ready(GoalInputs(1996, null, null, prof(75.0), hc(175.0))), emptySet()))
        assertNull(claude(null, HealthKind.entries.toSet()))
    }

    @Test fun `PT-19 Fixed line and no strength, range or column in the request block`() {
        assertEquals("Daily protein target: 90 g", ProteinGoal.claudeLine("fixed", 90, null, emptySet()))
        assertNull(ProteinGoal.claudeLine("fixed", null, null, emptySet()))
        val t = ready(inputs(goal = "gain"), two).copy(date = today.toString())
        val s = Settings(photoDays = 30, aboutMe = AboutMe(strength = two, proteinMode = "automatic", weightKg = 75.0, heightCm = 175.0),
            automaticProtein = t, sharedKinds = setOf(HealthKind.WEIGHT))
        val block = s.aboutMe.promptText(s.claudeCalorieLine(today), s.claudeProteinLine(today))
        assertTrue(block, "Daily protein target: 120 g (automatic estimate for today)" in block)
        assertFalse(block, listOf("strength", "two_plus", "165", "2 or more", "75", "175").any { it in block.lowercase() })
        // Sharing off with a Health Connect weight: no protein line at all.
        val off = s.copy(sharedKinds = emptySet())
        assertFalse(off.aboutMe.promptText(off.claudeCalorieLine(today), off.claudeProteinLine(today)).contains("protein target"))
    }
}
