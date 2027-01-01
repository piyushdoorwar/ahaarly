package com.piyushdoorwar.ahaarly.core.plan

import com.piyushdoorwar.ahaarly.core.chat.PlannedItem
import com.piyushdoorwar.ahaarly.core.chat.PlannedMeal
import com.piyushdoorwar.ahaarly.core.model.FoodPreferences
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** MP-80..86: invented foods and a scripted planner. */
class PlanTargetsTest {
    private val today = LocalDate.parse("2027-01-04")
    private val day = today.toString()
    private val all = MealSlots.all

    private fun item(kcal: Double, protein: Double, name: String = "Invented bowl") =
        PlannedItem(name, "1 bowl", kcal, protein, 10.0, 5.0, 2.0, emptyList(), emptyList())
    private fun meal(slot: String, kcal: Double, protein: Double, name: String = "Invented bowl") =
        PlannedMeal(slot, "Invented $slot", listOf(item(kcal, protein, name)))
    private fun empty(slot: String) = PlannedMeal(slot, "", emptyList())
    /** A full day of [kcal] and [protein], split over the four meals. */
    private fun dayOf(kcal: Int, protein: Int) =
        listOf(meal("breakfast", kcal - 1200.0, protein - 60.0), meal("lunch", 500.0, 25.0), meal("snack", 200.0, 10.0),
            meal("dinner", 500.0, 25.0))
    private fun plan(meals: List<PlannedMeal>) = FixedMealPlan(meals.associateBy { it.slot })

    private fun check(kcal: Int, protein: Int, targets: DayTargets) =
        PlanTargets.check(plan(dayOf(kcal, protein)), all, emptySet(), LoggedToday(), targets)!!

    @Test fun `MP-82 the calorie and protein bands`() {
        val targets = DayTargets(2_000, 90)
        for (kcal in listOf(1_900, 2_100)) assertTrue(check(kcal, 90, targets).calories!!.passes)
        for (kcal in listOf(1_899, 2_101)) assertFalse(check(kcal, 90, targets).calories!!.passes)
        for (protein in listOf(90, 103)) assertTrue(check(2_000, protein, targets).protein!!.passes)
        for (protein in listOf(89, 104)) assertFalse(check(2_000, protein, targets).protein!!.passes)
        assertEquals(1_200L..1_350L, PlanTargets.calorieBand(1_250, "female", false))
        assertEquals(1_200L..1_300L, PlanTargets.calorieBand(1_000, "female", false))
        assertEquals(1_700L..2_100L, PlanTargets.calorieBand(2_000, null, true))
    }

    @Test fun `MP-82 no target means no rule`() {
        assertNull(check(2_000, 90, DayTargets(null, 90)).calories)
        assertNull(check(2_000, 90, DayTargets(2_000, null)).protein)
        assertNull(PlanTargets.check(plan(dayOf(2_000, 90)), all, emptySet(), LoggedToday(), DayTargets(null, null)))
    }

    @Test fun `MP-83 when the plan is checked`() {
        val targets = DayTargets(2_000, 90)
        val three = plan(dayOf(2_000, 90).drop(1))
        assertNull("incomplete", PlanTargets.check(three, all, emptySet(), LoggedToday(), targets))
        assertTrue("skipped", PlanTargets.check(three, all, setOf("breakfast"), LoggedToday(), targets) != null)
        assertNull("one meal", PlanTargets.check(three, listOf("lunch"), emptySet(), LoggedToday(), targets))
        assertNull("all logged", PlanTargets.check(three, all, emptySet(), LoggedToday(all.toSet()), targets))
        val unknown = PlanTargets.check(plan(dayOf(2_000, 90)), all, emptySet(), LoggedToday(protein = null), targets)!!
        assertNull(unknown.protein)
    }

    @Test fun `MP-83 logged food counts and a heavy morning leaves room for dinner`() {
        val logged = LoggedToday(setOf("breakfast", "lunch"), 1_500.0, 70.0)
        fun rest(snack: Double, dinner: Double) = PlanTargets.check(plan(listOf(meal("breakfast", 900.0, 5.0),
            meal("snack", snack, 10.0), meal("dinner", dinner, 15.0))), all, emptySet(), logged, DayTargets(2_000, 90))!!.calories!!
        assertTrue(rest(100.0, 300.0).passes)
        assertTrue(rest(200.0, 400.0).passes)
        assertFalse(rest(100.0, 299.0).passes)
        assertFalse(rest(201.0, 400.0).passes)
        // 2,200 already logged: 300 more for the one main meal to come is still allowed.
        val heavy = PlanTargets.check(plan(listOf(meal("dinner", 300.0, 20.0))), listOf("lunch", "dinner"), emptySet(),
            LoggedToday(setOf("lunch"), 2_200.0, 80.0), DayTargets(2_000, 90))!!.calories!!
        assertTrue(heavy.passes)
    }

    @Test fun `MP-80 a skipped meal is remembered for its food day only`() {
        val skipped = plan(dayOf(2_000, 90)).merge(listOf(empty("breakfast")), day, listOf("breakfast"))
        assertEquals(setOf("breakfast"), skipped.skippedFor(day))
        assertEquals(emptySet<String>(), skipped.skippedFor(today.plusDays(1).toString()))
        assertEquals(emptySet<String>(), skipped.cleared().skippedFor(day))
        val back = skipped.merge(listOf(meal("breakfast", 300.0, 15.0)), day)
        assertEquals(emptySet<String>(), back.skippedFor(day))
        assertEquals(setOf("breakfast"), back.undone().skippedFor(day))
        assertEquals(emptySet<String>(), skipped.undone().skippedFor(day))
    }

    @Test fun `MP-81 one offer per meal, gone after an answer or a restore`() {
        val offered = FixedMealPlan().withReply("ok", listOf("breakfast"), day).withReply("again", listOf("breakfast"), day)
        assertEquals(listOf(emptyList(), listOf("breakfast")), offered.chat.map { it.offer })
        val today = offered.answered("breakfast", day, justToday = true)
        assertTrue(today.chat.all { it.offer.isEmpty() })
        assertTrue(today.withReply("later", listOf("breakfast"), day).chat.last().offer.isEmpty())
        assertEquals(listOf("breakfast"), today.withReply("next", listOf("breakfast"), "2027-01-05").chat.last().offer)
        assertTrue(offered.withoutOffers().chat.all { it.offer.isEmpty() })
    }

    @Test fun `MP-86 Fill the gap leads only for a complete plan that is short`() {
        val targets = DayTargets(2_000, 90)
        fun chips(meals: List<PlannedMeal>, t: DayTargets = targets): String {
            val plan = plan(meals)
            return PlanGlance.prompts(plan, all, "lunch", today,
                PlanTargets.canFill(plan, all, emptySet(), LoggedToday(), t)).first()
        }
        assertEquals("Fill the gap", chips(dayOf(1_700, 90)))
        assertEquals("Fill the gap", chips(dayOf(2_000, 80)))
        for (meals in listOf(dayOf(2_000, 90), dayOf(2_300, 80), dayOf(1_700, 120), dayOf(1_700, 90).drop(1)))
            assertFalse(chips(meals) == "Fill the gap")
        assertFalse(chips(dayOf(1_700, 90), DayTargets(null, null)) == "Fill the gap")
    }

    private fun reply(meals: List<PlannedMeal>, text: String = "Updated.", skipped: List<String> = emptyList(),
        offTarget: Boolean = false): PlannerReply {
        val input = Json.encodeToString(PlannerChange.serializer(), PlannerChange(meals, "", skipped, offTarget))
        return PlannerReply(Json.parseToJsonElement("""[{"type":"text","text":"$text"},
            {"type":"tool_use","id":"toolu_1","name":"propose_meal_plan","input":$input}]""") as JsonArray)
    }

    private fun context(current: FixedMealPlan = FixedMealPlan(), logged: LoggedToday = LoggedToday(),
        locked: Set<String> = emptySet(), targets: DayTargets = DayTargets(2_000, 90)) =
        PlannerContext(current, all, today, FoodPreferences(), targets, logged, locked)

    private class Script(vararg val answers: () -> PlannerReply) {
        val sent = mutableListOf<List<String>>()
        suspend fun ask(followUp: List<String>): PlannerReply { sent += followUp; return answers[sent.size - 1]() }
    }

    private fun run(script: Script, context: PlannerContext = context()) = runBlocking { PlannerRound.run(context, script::ask) }
    private fun PlannerOutcome.total() = (this as PlannerOutcome.Applied).plan.kcal(all).toInt()
    private fun content(followUp: List<String>) = Json.parseToJsonElement(followUp.last()).jsonObject
        .getValue("content").jsonArray.single().jsonObject.getValue("content").jsonPrimitive.content

    @Test fun `MP-84 a short plan is sent back once and the good fix is applied`() {
        val script = Script({ reply(dayOf(1_700, 90)) }, { reply(listOf(meal("snack", 500.0, 10.0)), "Added to the snack.") })
        val outcome = run(script) as PlannerOutcome.Applied
        assertEquals(2, script.sent.size)
        assertTrue(script.sent.first().isEmpty())
        assertEquals(2_000, outcome.total())
        assertEquals("Added to the snack.", outcome.text)
        assertTrue("Calories for the day is 1700 kcal; it should be from 1900 to 2100 kcal" in content(script.sent[1]))
        // One change: a single Undo goes back to the plan before the message.
        assertTrue(outcome.plan.undone().slots.isEmpty())
    }

    @Test fun `MP-84 a plan still short after the fix is shown as it is after two requests`() {
        val script = Script({ reply(dayOf(1_600, 90)) },
            { reply(listOf(meal("snack", 300.0, 10.0)), "Your diet limits what fits.") })
        val outcome = run(script) as PlannerOutcome.Applied
        assertEquals(2, script.sent.size)
        assertEquals(1_700, outcome.total())
        assertEquals("Your diet limits what fits.", outcome.text)
    }

    @Test fun `MP-84 the first plan stays when the second request fails or has no plan`() {
        for (second in listOf<() -> PlannerReply>({ error("offline") },
            { PlannerReply(Json.parseToJsonElement("""[{"type":"text","text":"Cannot add more."}]""") as JsonArray) })) {
            assertEquals(1_700, run(Script({ reply(dayOf(1_700, 90)) }, second)).total())
        }
    }

    @Test fun `MP-84 a hard rule is never relaxed`() {
        val tiny = all.map { meal(it, 100.0, 5.0) }
        val rejected = run(Script({ reply(tiny) }, { reply(tiny) })) as PlannerOutcome.Rejected
        assertTrue(rejected.reason!!.contains("calorie floor"))
        val failed = runCatching { run(Script({ reply(tiny) }, { error("offline") })) }
        assertEquals("offline", failed.exceptionOrNull()?.message)
    }

    @Test fun `MP-10b the fix names both targets`() {
        val script = Script({ reply(dayOf(1_700, 120)) }, { reply(listOf(meal("snack", 400.0, 10.0))) })
        run(script)
        val sent = content(script.sent[1])
        for (number in listOf("1700", "1900", "2100", "103")) assertTrue(number, number in sent)
    }

    @Test fun `MP-84a a long meal is named in the fix and a six item answer is applied`() {
        val long = dayOf(2_000, 90).map {
            if (it.slot == "lunch") it.copy(items = List(7) { i -> item(70.0, 3.0, "Invented part $i") }) else it
        }
        val script = Script({ reply(long) }, { reply(dayOf(2_000, 90).filter { it.slot == "lunch" }) })
        assertTrue(run(script) is PlannerOutcome.Applied)
        assertTrue("lunch has 7 items" in content(script.sent[1]))
    }

    @Test fun `MP-84a a meal still too long says so, not the profile`() {
        val long = listOf(PlannedMeal("lunch", "Invented lunch", List(7) { item(70.0, 3.0) }))
        val rejected = run(Script({ reply(long) }, { reply(long) })) as PlannerOutcome.Rejected
        assertEquals("Too many items for lunch in that plan. Try asking for a simpler meal.", rejected.message)
    }

    @Test fun `MP-83 a light day asked for is not checked`() {
        val script = Script({ reply(dayOf(1_500, 90), offTarget = true) })
        assertEquals(1_500, run(script).total())
        assertEquals(1, script.sent.size)
    }

    @Test fun `MP-85 the fix changes only the changed meals and the snack, never a logged one`() {
        val current = plan(dayOf(1_700, 90))
        val script = Script({ reply(listOf(meal("dinner", 400.0, 25.0))) },
            { reply(listOf(meal("lunch", 900.0, 25.0, "Rewritten"), meal("snack", 500.0, 10.0), meal("dinner", 700.0, 25.0))) })
        val outcome = run(script, context(current, locked = setOf("dinner"))) as PlannerOutcome.Applied
        assertEquals("Invented bowl", outcome.plan.meal("lunch")!!.items.single().name)
        assertEquals(500.0, outcome.plan.meal("snack")!!.items.single().calories, 0.0)
        assertEquals(400.0, outcome.plan.meal("dinner")!!.items.single().calories, 0.0)
        assertEquals(setOf("dinner", "snack"), outcome.changed)
    }

    @Test fun `MP-80 a skipped meal is offered and does not count as missing`() {
        val current = plan(dayOf(2_000, 90))
        val meals = listOf(empty("breakfast"), meal("lunch", 800.0, 40.0), meal("dinner", 900.0, 40.0))
        val script = Script({ reply(meals, skipped = listOf("breakfast")) })
        val outcome = run(script, context(current)) as PlannerOutcome.Applied
        assertEquals(1, script.sent.size)
        assertEquals(listOf("breakfast"), outcome.skipped)
        assertEquals(setOf("breakfast"), outcome.plan.skippedFor(day))
    }

    @Test fun `MP-80 a meal marked skipped and left filled is emptied, and one given items is not skipped`() {
        val current = plan(dayOf(2_000, 90))
        val others = listOf(meal("lunch", 800.0, 40.0), meal("dinner", 900.0, 40.0))
        for (meals in listOf(others, others + empty("breakfast"))) {
            val outcome = run(Script({ reply(meals, skipped = listOf("breakfast", "brunch")) }), context(current))
                as PlannerOutcome.Applied
            assertNull(outcome.plan.meal("breakfast"))
            assertEquals(listOf("breakfast"), outcome.skipped)
            assertTrue("breakfast" in outcome.changed)
        }
        // Nothing to empty: no Updated mark, still offered.
        val empty = run(Script({ reply(others, skipped = listOf("breakfast")) }),
            context(plan(dayOf(2_000, 90).drop(1)))) as PlannerOutcome.Applied
        assertFalse("breakfast" in empty.changed)
        assertEquals(listOf("breakfast"), empty.skipped)
        val kept = run(Script({ reply(dayOf(2_000, 90), skipped = listOf("breakfast")) }), context(current))
            as PlannerOutcome.Applied
        assertTrue(kept.plan.meal("breakfast") != null)
        assertTrue(kept.skipped.isEmpty())
    }

    @Test fun `MP-80 MP-83 MP-87 the planner schema and instructions`() {
        val file = listOf("src/main/assets/planner_meal_plan.json", "app/src/main/assets/planner_meal_plan.json").map(::File).first { it.exists() }
        val schema = Json.parseToJsonElement(file.readText()).jsonObject.getValue("input_schema").jsonObject
        val required = schema.getValue("required").jsonArray.map { it.jsonPrimitive.content }
        assertTrue(required.containsAll(listOf("skipped_meals", "asked_off_target")))
        for (part in listOf("no sweets, desserts or sugary drinks", "skipped_meals", "asked_off_target", "snack first"))
            assertTrue(part, part in PlannerPrompt.system.replace("\n", " "))
    }
}
