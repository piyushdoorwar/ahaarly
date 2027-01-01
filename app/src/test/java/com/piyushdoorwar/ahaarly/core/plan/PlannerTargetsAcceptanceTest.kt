package com.piyushdoorwar.ahaarly.core.plan

import com.piyushdoorwar.ahaarly.core.chat.PlannedItem
import com.piyushdoorwar.ahaarly.core.chat.PlannedMeal
import com.piyushdoorwar.ahaarly.core.model.FoodPreferences
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tester's black-box checks for MP-80..86, MP-91 and the MP-76 amounts (spec 25). Invented foods. */
class PlannerTargetsAcceptanceTest {
    private val today = LocalDate.parse("2027-01-02")
    private val day = today.toString()
    private val all = listOf("breakfast", "lunch", "snack", "dinner")
    private fun item(kcal: Double, protein: Double, name: String = "Test item") =
        PlannedItem(name, "1 bowl", kcal, protein, 10.0, 5.0, 2.0, emptyList(), emptyList())
    private fun meal(slot: String, kcal: Double, protein: Double) = PlannedMeal(slot, "Test $slot", listOf(item(kcal, protein)))
    private fun plan(vararg meals: PlannedMeal) = FixedMealPlan(slots = meals.associateBy { it.slot })
    private fun even(kcal: Double, protein: Double) = plan(*all.map { meal(it, kcal / 4, protein / 4) }.toTypedArray())
    private val targets = DayTargets(2000, 90)
    private fun check(p: FixedMealPlan, chosen: List<String> = all, skipped: Set<String> = emptySet(),
        logged: LoggedToday = LoggedToday(), t: DayTargets = targets) = PlanTargets.check(p, chosen, skipped, logged, t)

    @Test fun `MP-82 bands from the table`() {
        assertEquals(1900L..2100L, PlanTargets.calorieBand(2000, null, false))
        assertEquals(1200L..1350L, PlanTargets.calorieBand(1250, "female", false))
        assertEquals(1200L..1300L, PlanTargets.calorieBand(1000, "female", false))
        assertEquals(1700L..2100L, PlanTargets.calorieBand(2000, null, true))
        assertEquals(1500L..1600L, PlanTargets.calorieBand(1000, "male", false))
    }

    @Test fun `MP-82 calorie and protein edges`() {
        for ((k, ok) in listOf(1899.0 to false, 1899.5 to true, 1900.0 to true, 2100.0 to true, 2100.5 to false, 2101.0 to false))
            assertEquals("$k", ok, check(even(k, 90.0))!!.calories!!.passes)
        for ((p, ok) in listOf(89.0 to false, 89.5 to true, 90.0 to true, 103.0 to true, 104.0 to false))
            assertEquals("$p", ok, check(even(2000.0, p))!!.protein!!.passes)
    }

    @Test fun `MP-82 no target, no rule`() {
        val c = check(even(500.0, 10.0), t = DayTargets(null, 90))
        assertEquals(null, c?.calories)
        assertEquals(null, check(even(500.0, 10.0), t = DayTargets(2000, null))?.protein)
        val none = check(even(500.0, 10.0), t = DayTargets(null, null))
        assertTrue(none == null || none.passes)
    }

    @Test fun `MP-83 one meal, incomplete plan and skipped meal`() {
        assertEquals(null, check(plan(meal("dinner", 100.0, 1.0)), chosen = listOf("dinner")))
        val three = plan(meal("lunch", 700.0, 30.0), meal("snack", 300.0, 20.0), meal("dinner", 1000.0, 40.0))
        assertEquals(null, check(three))
        assertTrue(check(three, skipped = setOf("breakfast"))!!.passes)
    }

    @Test fun `MP-83 logged food counts and a heavy morning leaves room`() {
        val logged = LoggedToday(setOf("breakfast", "lunch"), 1500.0, 70.0)
        fun rest(k: Double) = plan(meal("snack", k / 2, 10.0), meal("dinner", k / 2, 10.0))
        assertTrue(check(rest(400.0), logged = logged)!!.calories!!.passes)
        assertTrue(check(rest(600.0), logged = logged)!!.calories!!.passes)
        assertTrue(!check(rest(398.0), logged = logged)!!.calories!!.passes)
        assertTrue(!check(rest(602.0), logged = logged)!!.calories!!.passes)
        // 2,100 logged at breakfast; lunch and dinner still to come: upper edge 2,700.
        val heavy = LoggedToday(setOf("breakfast"), 2100.0, 70.0)
        fun three(k: Double) = plan(meal("lunch", k, 10.0), meal("snack", 0.0, 5.0), meal("dinner", 0.0, 5.0))
        assertTrue(check(three(600.0), logged = heavy)!!.calories!!.passes)
        assertTrue(!check(three(601.0), logged = heavy)!!.calories!!.passes)
        assertEquals(null, check(FixedMealPlan(), logged = LoggedToday(all.toSet(), 900.0, 20.0)))
    }

    @Test fun `MP-83 unknown logged values are not checked`() {
        val c = check(plan(meal("lunch", 1.0, 1.0), meal("snack", 1.0, 1.0), meal("dinner", 1.0, 1.0)),
            logged = LoggedToday(setOf("breakfast"), null, 20.0))!!
        assertEquals(null, c.calories)
        assertTrue(c.protein != null)
    }

    @Test fun `MP-86 fill the gap only when short on a complete plan with targets`() {
        fun can(p: FixedMealPlan, t: DayTargets = targets) = PlanTargets.canFill(p, all, emptySet(), LoggedToday(), t)
        assertTrue(can(even(1500.0, 95.0)))
        assertTrue(can(even(2000.0, 50.0)))
        assertTrue(!can(even(2000.0, 95.0)))
        assertTrue(!can(even(2600.0, 95.0)))
        assertTrue(!can(even(1500.0, 50.0), DayTargets(null, null)))
        assertTrue(!can(plan(meal("lunch", 100.0, 1.0))))
        assertEquals("Fill the gap", PlanTargets.FILL_GAP)
    }

    private fun reply(meals: List<PlannedMeal>, skipped: List<String> = emptyList(), off: Boolean = false, text: String = "Done.") =
        PlannerReply(buildJsonArray {
            addJsonObject { put("type", "text"); put("text", text) }
            addJsonObject {
                put("type", "tool_use"); put("id", "t1"); put("name", "propose_meal_plan")
                putJsonObject("input") {
                    put("note", "Test note")
                    putJsonArray("meals") {
                        meals.forEach { m -> addJsonObject {
                            put("slot", m.slot); put("title", m.title)
                            putJsonArray("items") { m.items.forEach { i -> addJsonObject {
                                put("name", i.name); put("portion", i.portion); put("calories_kcal", i.calories)
                                put("protein_g", i.protein); put("carbohydrate_g", i.carbohydrate); put("fat_g", i.fat)
                                put("fiber_g", i.fiber); putJsonArray("animal_products") {}
                                putJsonArray("allergens") { i.allergens.forEach { add(it) } }
                            } } }
                        } }
                    }
                    putJsonArray("skipped_meals") { skipped.forEach { add(it) } }
                    put("asked_off_target", off)
                }
            }
        })
    private fun full(k: Double, p: Double) = all.map { meal(it, k / 4, p / 4) }
    private val talk = PlannerReply(buildJsonArray { addJsonObject { put("type", "text"); put("text", "Sorry.") } })
    private fun context(plan: FixedMealPlan = FixedMealPlan(), chosen: List<String> = all, logged: LoggedToday = LoggedToday(),
        locked: Set<String> = emptySet(), send: Boolean = true, t: DayTargets = targets) =
        PlannerContext(plan, chosen, today, FoodPreferences(), t, logged, locked, send, send)
    private val asks = mutableListOf<List<String>>()
    private fun run(context: PlannerContext, vararg replies: () -> PlannerReply) = runBlocking {
        asks.clear()
        PlannerRound.run(context) { f -> asks.add(f); replies[asks.size - 1]() }
    }
    private fun PlannerOutcome.applied() = this as? PlannerOutcome.Applied ?: error("$this")
    private fun PlannerOutcome.kcal() = applied().plan.kcal(all)

    @Test fun `MP-84 a good plan makes one request`() {
        assertEquals(2000.0, run(context(), { reply(full(2000.0, 95.0)) }).kcal(), 0.01)
        assertEquals(1, asks.size)
    }

    @Test fun `MP-84 short then good makes two and keeps the fix`() {
        assertEquals(2000.0, run(context(), { reply(full(1700.0, 95.0)) }, { reply(full(2000.0, 95.0)) }).kcal(), 0.01)
        assertEquals(2, asks.size)
    }

    @Test fun `MP-84 short twice is applied as it is with two requests only`() {
        assertEquals(1750.0, run(context(), { reply(full(1700.0, 95.0)) }, { reply(full(1750.0, 95.0)) }).kcal(), 0.01)
        assertEquals(2, asks.size)
    }

    @Test fun `MP-84 the plan meeting more targets wins`() {
        // First meets protein only, the fix meets neither.
        assertEquals(1700.0, run(context(), { reply(full(1700.0, 95.0)) }, { reply(full(1800.0, 60.0)) }).kcal(), 0.01)
        // Same count: nearer the band wins.
        assertEquals(1850.0, run(context(), { reply(full(1850.0, 95.0)) }, { reply(full(1700.0, 95.0)) }).kcal(), 0.01)
    }

    @Test fun `MP-84 second request with no plan applies the first`() {
        assertEquals(1700.0, run(context(), { reply(full(1700.0, 95.0)) }, { talk }).kcal(), 0.01)
    }

    @Test fun `MP-84 second request offline applies the first`() {
        assertEquals(1700.0, run(context(), { reply(full(1700.0, 95.0)) }, { throw IOException("offline") }).kcal(), 0.01)
    }

    @Test fun `MP-84 both under the floor leaves the table`() {
        val out = run(context(), { reply(full(800.0, 95.0)) }, { reply(full(900.0, 95.0)) })
        assertTrue(out.toString(), out is PlannerOutcome.Rejected)
        assertEquals(2, asks.size)
    }

    @Test fun `MP-83 MP-31 a light day still keeps the calorie floor`() {
        val out = run(context(), { reply(full(1200.0, 95.0), off = true) }, { reply(full(1250.0, 95.0), off = true) })
        assertTrue(out.toString(), out is PlannerOutcome.Rejected)
    }

    @Test fun `MP-83 asking for a light day is not checked`() {
        assertEquals(1600.0, run(context(), { reply(full(1600.0, 40.0), off = true) }).kcal(), 0.01)
        assertEquals(1, asks.size)
    }

    @Test fun `MP-85 a fix leaves other meals alone`() {
        val start = plan(meal("breakfast", 500.0, 25.0), meal("lunch", 500.0, 25.0), meal("snack", 200.0, 10.0), meal("dinner", 800.0, 35.0))
        val out = run(context(start), { reply(listOf(meal("dinner", 300.0, 35.0))) },
            { reply(listOf(meal("lunch", 900.0, 25.0), meal("snack", 700.0, 10.0))) }).applied()
        assertEquals(500.0, out.plan.meal("lunch")!!.items.sumOf { it.calories }, 0.01)
    }

    @Test fun `MP-85 a logged meal is never changed by a fix`() {
        val start = plan(meal("breakfast", 500.0, 25.0), meal("lunch", 500.0, 25.0), meal("snack", 200.0, 10.0), meal("dinner", 800.0, 35.0))
        val out = run(context(start, logged = LoggedToday(setOf("snack"), 200.0, 10.0), locked = setOf("snack")),
            { reply(listOf(meal("dinner", 300.0, 35.0))) }, { reply(listOf(meal("snack", 700.0, 10.0), meal("dinner", 800.0, 35.0))) }).applied()
        assertEquals(200.0, out.plan.meal("snack")!!.items.sumOf { it.calories }, 0.01)
    }

    @Test fun `MP-91 no target number is sent when sharing keeps it out`() {
        run(context(send = false, t = DayTargets(2345, 91)), { reply(full(1700.0, 60.0)) }, { reply(full(1700.0, 60.0)) })
        val sent = asks[1].joinToString(" ")
        for (n in listOf("2345", "2,345", "2245", "2,245", "2445", "2,445", "91 ", "104")) assertTrue("$n in $sent", n !in sent)
    }

    @Test fun `MP-80 skipping empties the slot for today only`() {
        val start = even(2000.0, 95.0)
        val rest = listOf(PlannedMeal("breakfast", "", emptyList()), meal("lunch", 800.0, 40.0), meal("snack", 300.0, 20.0), meal("dinner", 900.0, 35.0))
        val out = run(context(start), { reply(rest, skipped = listOf("breakfast")) }).applied()
        assertEquals(listOf("breakfast"), out.skipped)
        assertEquals(null, out.plan.meal("breakfast")?.items?.takeIf { it.isNotEmpty() })
        assertEquals(1, asks.size)
        assertEquals(setOf("breakfast"), out.plan.skippedFor(day))
        assertEquals(emptySet<String>(), out.plan.skippedFor(today.plusDays(1).toString()))
        assertEquals(emptySet<String>(), out.plan.cleared().skippedFor(day))
        assertEquals(emptySet<String>(), out.plan.undone().skippedFor(day))
        assertEquals(emptySet<String>(), out.plan.merge(listOf(meal("breakfast", 100.0, 5.0)), day).skippedFor(day))
    }

    @Test fun `MP-76 amounts read in decimals and do not compound the prefix`() {
        assertEquals(listOf(0.5, 0.75, 1.0, 1.5, 2.0), PlanEdit.scales)
        assertEquals(listOf("0.5\u00d7", "0.75\u00d7", "1\u00d7", "1.5\u00d7", "2\u00d7"), PlanEdit.scales.map { PlanEdit.scaleLabel(it) })
        val half = PlanEdit.scaled(item(200.0, 10.0).copy(portion = "1 bowl, 250 g"), 0.5, "1 bowl, 250 g")
        assertEquals("0.5 \u00d7 1 bowl, 250 g", half.portion)
        assertEquals(100.0, half.calories, 0.001)
        assertEquals("2 \u00d7 1 bowl, 250 g", PlanEdit.scaled(half, 2.0, half.portion).portion)
        assertEquals("0.75 \u00d7 1 bowl, 250 g", PlanEdit.scaled(half, 0.75, half.portion).portion)
    }

    @Test fun `MP-85 a fix after an unreadable first answer leaves a logged meal alone`() {
        val unreadable = PlannerReply(buildJsonArray {
            addJsonObject {
                put("type", "tool_use"); put("id", "t0"); put("name", "propose_meal_plan")
                putJsonObject("input") { put("note", "Test note") }
            }
        })
        val kept = meal("breakfast", 500.0, 24.0)
        val out = run(context(plan = plan(kept), logged = LoggedToday(setOf("breakfast"), 500.0, 24.0), locked = setOf("breakfast")),
            { unreadable }, { reply(full(2000.0, 95.0)) }).applied()
        assertEquals(kept, out.plan.meal("breakfast"))
        assertEquals(2, asks.size)
    }
}
