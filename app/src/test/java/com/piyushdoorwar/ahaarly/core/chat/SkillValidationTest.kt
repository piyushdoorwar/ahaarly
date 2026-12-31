package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.savedFoodSelectionProblem
import com.piyushdoorwar.ahaarly.core.proposal.DrinkProposal
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.jsonArray
import org.junit.Assert.*
import org.junit.Test

class SkillValidationTest {
    private val water = DrinkProposal("Invented water", true)
    private fun errors(result: SkillValidation<*>) = (result as SkillValidation.Invalid).errors

    @Test fun `SK-13 SK-30 missing volume and conflicting bottle fraction rejected with field paths`() {
        val missing = errors(validateDrink(water, 0, null, emptyList(), null)).single()
        assertEquals("missing_volume", missing.code)
        assertEquals("drinks[0].volume_ml", missing.path)
        val both = errors(validateDrink(water.copy(volume_ml = 200.0, my_bottle_fraction = .5),
            0, null, emptyList(), null)).single()
        assertEquals("exclusive_volume", both.code)
        assertEquals("missing_bottle_size", errors(validateDrink(water.copy(my_bottle_fraction = .5),
            0, null, emptyList(), null)).single().code)
        assertEquals("invalid_fraction", errors(validateDrink(water.copy(my_bottle_fraction = 0.0),
            0, 500.0, emptyList(), null)).single().code)
        assertEquals(SkillValidation.Valid(ValidatedDrink(250.0, null)),
            validateDrink(water.copy(my_bottle_fraction = .5), 0, 500.0, emptyList(), null))
        assertTrue(validateDrink(water.copy(volume_ml = Double.POSITIVE_INFINITY), 0, null,
            emptyList(), null) is SkillValidation.Invalid)
    }

    @Test fun `SK-13 invalid or duplicate food links reject entire drink`() {
        val drink = water.copy(volume_ml = 200.0, food_item_index = 0)
        val linked = DrinkLink("food")
        assertEquals("unknown_food_index", errors(validateDrink(drink, 0, null, emptyList(), null)).single().code)
        assertEquals("duplicate_drink_link", errors(validateDrink(drink, 0, null,
            listOf(linked.copy(hasDrink = true)), null)).single().code)
        assertEquals("edited_food_link", errors(validateDrink(drink, 0, null,
            listOf(linked.copy(edited = true)), null)).single().code)
        assertEquals("exclusive_link", errors(validateDrink(drink.copy(existing_food_id = "food"), 0, null,
            listOf(linked), linked)).single().code)
        assertEquals(SkillValidation.Valid(ValidatedDrink(200.0, linked)), validateDrink(drink, 0, null,
            listOf(linked), null))
    }

    @Test fun `SK-18 SK-30 update cannot silently remove a known zero or positive nutrient`() {
        val original = MyFood(name = "Invented oats", brand = "Fixture", portion = 1.0, unit = "cup",
            nutrients = mapOf("kcal" to 120.0, "fiber_g" to 0.0, "sodium" to 3.0))
        val changed = original.copy(brand = null, nutrients = original.nutrients - "fiber_g")
        assertEquals("draft_my_food.values.fiber_g", errors(validateSavedUpdate(original, changed,
            "change calories", "")).single().path)
        assertTrue(validateSavedUpdate(original, changed, "remove fibre", "") is SkillValidation.Invalid)
        assertEquals(SkillValidation.Valid(changed.copy(brand = "Fixture")),
            validateSavedUpdate(original, changed, "remove fibre", "Removed fibre"))
        assertNull(original.scale(100.0, "g"))
        val library = listOf(FoodReference("one", original), FoodReference("two", original.copy(brand = "Other")))
        assertTrue(savedFoodSelectionProblem("Invented oats", "one", library, emptyList())?.contains("ambiguous") == true)
    }

    @Test fun `SK-59a unsaved estimate may adopt an independent label without stale values`() {
        val estimate = MyFood("Fixture", portion = 1.0, unit = "tbsp",
            equivalent_amount = 15.0, equivalent_unit = "g", nutrients = mapOf("fiber_g" to 0.0),
            source = com.piyushdoorwar.ahaarly.core.model.MyFoodSource.AI_ESTIMATE)
        val label = estimate.copy(portion = 100.0, unit = "g", equivalent_amount = null, equivalent_unit = null,
            nutrients = mapOf("kcal" to 196.0), source = com.piyushdoorwar.ahaarly.core.model.MyFoodSource.LABEL_PHOTO)
        assertTrue(validateSavedUpdate(estimate, label, "", "") is SkillValidation.Invalid)
        assertEquals(SkillValidation.Valid(label), validateSavedUpdate(estimate, label, "", "From label", true))
        assertTrue(validateSavedUpdate(estimate.copy(source = label.source), label, "", "From label", true) is SkillValidation.Invalid)
    }

    @Test fun `SK-20 SK-21 SK-30 reject ambiguous delete missing target and unknown screen`() {
        val candidates = listOf(EntryTarget("a", "Invented chai · 2026-12-09"), EntryTarget("b", "Invented chai · 2026-12-09"))
        assertEquals("ambiguous_target", errors(validateDeleteTarget(candidates, candidates)).single().code)
        assertEquals("missing_target", errors(validateDeleteTarget(emptyList(), candidates)).single().code)
        assertEquals(SkillValidation.Valid(candidates.first()), validateDeleteTarget(candidates.take(1), candidates))
        assertEquals("unknown_screen", errors(validateScreen("not_a_screen")).single().code)
        assertEquals(SkillValidation.Valid("Dashboard"), validateScreen("dashboard"))
    }

    @Test fun `SK-02 SK-03 multiple calls are rejected before execution and each gets a result`() {
        val calls = listOf("one", "two").map { id ->
            Json.decodeFromString<JsonObject>("""{"type":"tool_use","id":"$id","name":"propose_food_entries","input":{}}""")
        }
        val issues = errors(validateTerminalCalls(calls, setOf(RequestPlan.PROPOSAL_TOOL)))
        assertEquals("multiple_calls", issues.single().code)
        val content = SkillLimits.errorResult(issues.map { it.readable() }, false, issues)
        val parsed = Json.parseToJsonElement(content).jsonObject
        assertEquals("multiple_calls", parsed.getValue("issues").jsonArray.single().jsonObject.getValue("code").jsonPrimitive.content)
        val results = SkillLimits.results(calls, content, true)
        assertEquals(listOf("one", "two"), results.map { it.jsonObject.getValue("tool_use_id").jsonPrimitive.content })
    }

    @Test fun `RSI-06 engineering fixture rejects wrong surface tool and malformed editor input`() {
        val cases = listOf(
            """{"type":"tool_use","id":"fixture","name":"propose_food_entries","input":{}}""" to
                ("unknown_tool" to "tool_use[0].name"),
            """{"type":"tool_use","id":"fixture","name":"draft_my_food","input":[]}""" to
                ("invalid_input" to "tool_use[0].input")
        )
        for ((payload, expected) in cases) {
            val call = Json.decodeFromString<JsonObject>(payload)
            try {
                ChatPayload.editorReply(listOf(call))
                fail("Expected typed contract rejection")
            } catch (e: SkillRejected) {
                val issue = e.issues.single()
                assertEquals(expected.first, issue.code)
                assertEquals(expected.second, issue.path)
            }
        }
    }

    @Test fun `RSI-04 typed recovery uses stable codes and never infers a defect from free text`() {
        assertEquals(RecoveryCategory.MISSING_INPUT, recoveryCategory("missing_volume"))
        assertEquals(RecoveryCategory.AMBIGUITY, recoveryCategory("ambiguous_target"))
        assertEquals(RecoveryCategory.UNAVAILABLE_CAPABILITY, recoveryCategory("label_photo_unavailable"))
        assertEquals(RecoveryCategory.UNCERTAIN_MUTATION, recoveryCategory("uncertain_mutation"))
        assertEquals(RecoveryCategory.TRANSIENT_FAILURE, recoveryCategory("network_failure"))
        assertEquals(RecoveryCategory.UNSAFE_ACTION, recoveryCategory("definitive_denial"))
        assertEquals(RecoveryCategory.SUSPECTED_DEFECT, recoveryCategory("contract_defect"))
        assertEquals(RecoveryCategory.UNCLASSIFIED, recoveryCategory("arbitrary text"))
        val issue = SkillIssue("invalid_label", "items[0].values", "keep verified nutrition")
        val result = Json.parseToJsonElement(SkillLimits.errorResult(listOf(issue.readable()), false, listOf(issue))).jsonObject
        assertEquals("invalid_input", result.getValue("recovery_categories").jsonArray.single().jsonPrimitive.content)
        assertTrue(result.getValue("next").jsonPrimitive.content.contains("verified label values"))
    }

    @Test fun `RSI-04 RSI-06 editor validation emits classified recovery for missing and invalid fields`() {
        val input = """{"name":null,"brand":null,"size":null,"aliases":[],"portion":0,"unit":null,
            "equivalent_amount":null,"equivalent_unit":null,"values":[
            {"nutrient":"fixture_unknown","amount":1},{"nutrient":"fixture_unknown","amount":2},
            {"nutrient":"kcal","amount":-1}],"packaged":true}"""
        val rejected = try {
            ChatPayload.editorDraft(input)
            throw AssertionError("Invalid packaged food was accepted")
        } catch (error: SkillRejected) {
            error
        }
        val missing = setOf("missing_name", "missing_unit", "missing_nutrient", "missing_brand", "missing_size")
        val invalid = setOf("invalid_portion", "unknown_nutrient", "invalid_nutrient", "duplicate_nutrient")
        assertEquals(missing + invalid, rejected.issues.map { it.code }.toSet())
        rejected.issues.forEach {
            assertEquals(it.code, if (it.code in missing) RecoveryCategory.MISSING_INPUT else RecoveryCategory.INVALID_INPUT,
                recoveryCategory(it.code))
        }
        val result = Json.parseToJsonElement(SkillLimits.errorResult(
            rejected.issues.map { it.readable() }, false, rejected.issues)).jsonObject
        assertEquals(setOf("missing_input", "invalid_input"),
            result.getValue("recovery_categories").jsonArray.map { it.jsonPrimitive.content }.toSet())
        assertTrue(result.getValue("next").jsonPrimitive.content.contains("verified label values"))
    }

    @Test fun `RSI-04 meal plan validation is typed invalid input`() {
        assertEquals(RecoveryCategory.INVALID_INPUT, recoveryCategory("invalid_plan"))
        assertEquals(RecoveryCategory.UNCLASSIFIED, recoveryCategory("missing_unregistered_fixture"))
    }

    @Test fun `RSI-05 unchanged invalid inputs stop even with new tool IDs and reordered fields`() {
        val route = ModelRouting.chat(newPhotos = false)
        val budget = SkillLimits.CorrectionBudget()
        val issues = listOf(SkillIssue("exclusive_volume", "drinks[0]", "choose one"))
        fun call(id: String, args: String) = listOf(Json.decodeFromString<JsonObject>(
            """{"type":"tool_use","id":"$id","name":"propose_food_entries","input":$args}"""))
        assertFalse(budget.reject(route, call("one", """{"a":1,"b":2}"""), issues).stop)
        val repeated = budget.reject(route, call("two", """{"b":2,"a":1}"""), issues)
        assertTrue(repeated.stop)
        assertFalse(repeated.escalate)
        assertTrue(budget.reject(route, call("three", """{"a":1,"b":2}"""), issues).fail)
        val fresh = SkillLimits.CorrectionBudget()
        assertFalse(fresh.reject(route, call("one", """{"a":1,"b":2}"""), issues).stop)
        assertFalse(fresh.reject(route, call("two", """{"a":1,"b":3}"""), issues).stop)
        // Label evidence/assistant explanations may change without changing tool arguments.
        val labelBudget = SkillLimits.CorrectionBudget()
        val label = listOf(SkillIssue("invalid_label", "items[0].values", "needs evidence"))
        repeat(2) { assertFalse(labelBudget.reject(route, call("same", "{}"), label).stop) }
    }

    @Test fun `RSI-05 uncertainty and denial stop without asserting an unverified write outcome`() {
        val route = ModelRouting.chat(newPhotos = false)
        for (code in listOf("uncertain_mutation", "definitive_denial", "contract_defect")) {
            val issues = listOf(SkillIssue(code, "operation", "fixture"))
            val decision = SkillLimits.CorrectionBudget().reject(route, issues = issues)
            assertTrue(decision.stop)
            assertFalse(decision.escalate)
            val next = Json.parseToJsonElement(SkillLimits.errorResult(listOf("fixture"), true, issues))
                .jsonObject.getValue("next").jsonPrimitive.content
            assertFalse(next.contains("Nothing was shown or saved"))
            assertTrue(next.contains("Do not"))
        }
    }

    @Test fun `SK-31 fake reply sequence rejects then corrects with two usage callbacks and three blocks`() {
        // Exercise the same pure validator, result builder and budget used by Day Chat.
        val replies = listOf(water, water.copy(volume_ml = 250.0)).iterator()
        val budget = SkillLimits.CorrectionBudget()
        val route = ModelRouting.chat(newPhotos = true, photos = PhotoRouting(mealOnFast = false, labelOnFast = false))
        val blocks = mutableListOf<JsonObject>()
        val proposals = mutableListOf<ValidatedDrink>()
        var usage = 0
        while (replies.hasNext()) {
            val drink = replies.next()
            usage++
            val call = Json.decodeFromString<JsonObject>("""{"type":"tool_use","id":"call-$usage","name":"propose_food_entries","input":{}}""")
            blocks += call
            when (val validation = validateDrink(drink, 0, null, emptyList(), null)) {
                is SkillValidation.Valid -> proposals += validation.payload
                is SkillValidation.Invalid -> {
                    val decision = budget.reject(route)
                    assertFalse(decision.fail)
                    blocks += SkillLimits.results(listOf(call), SkillLimits.errorResult(
                        validation.errors.map { it.readable() }, decision.stop, validation.errors), true).single().jsonObject
                }
            }
        }
        assertEquals(2, usage)
        assertEquals(3, blocks.size)
        assertEquals(listOf(ValidatedDrink(250.0, null)), proposals)
        assertEquals("true", blocks[1].getValue("is_error").jsonPrimitive.content)
        assertFalse(blocks.any { it["text"] != null })
        assertFalse(budget.reject(route).stop)
        assertTrue(budget.reject(route).stop)
        assertTrue(budget.reject(route).fail)
    }
}
