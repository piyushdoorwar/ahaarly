package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MyFood
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.CancellationException
import org.junit.Assert.*
import org.junit.Test

class NativeSavedFoodShadowTest {
    private val now = Instant.parse("2026-12-15T12:00:00Z")
    private val scope = GraphScope("account", "turn", LocalDate.parse("2026-12-15"),
        "food-123", "revision", "intent", GraphProvenance.SAVED_FOOD, "tool-v1", "skill-v1")
    private val permissions = setOf(GraphPermission.LOCAL_READ)
    private val context = ReuseContext(scope, permissions, now, 2, 0, 30_000)
    private val version = HarnessVersion(1, "skill-v1", "tool-v1", "fixture-prompt", "fixture-model", 1)
    private val food = FoodReference(scope.target, MyFood(name = "Synthetic crackers", portion = 100.0,
        unit = "g", nutrients = mapOf("kcal" to 400.0, "protein_g" to 8.0, "carbs_g" to 60.0, "fat_g" to 12.0)))
    private val root = ReadCallbackRequest(ReadCallback.RESOLVE_SAVED_FOOD, GraphAction.ResolveSavedFood(food.id))
    private val scale = ReadCallbackRequest(ReadCallback.SCALE_PORTION,
        GraphAction.ScalePortion(GraphFood.Exact(food.id), 25.0, GraphUnit.G))

    private fun graph(lookupOnly: Boolean = false): ValidatedExecutionGraph {
        val first = GraphNode("root", root.action, permissions = permissions, confirmation = GraphConfirmation.READ_ONLY)
        val next = GraphNode("scale", GraphAction.ScalePortion(GraphFood.FromSavedResolution("root"), 25.0, GraphUnit.G),
            setOf("root"), setOf(GraphReceiptGuard("root", GraphOutcome.FOUND)), permissions)
        return (ValidatedExecutionGraph.validate(ExecutionGraph("graph", scope = scope, createdAt = now,
            expiresAt = now.plusSeconds(30), budget = GraphBudget(2, 0, 30_000),
            nodes = if (lookupOnly) listOf(first) else listOf(first, next)), now) as GraphValidation.Accepted).value
    }

    private fun controls(skill: HarnessSkill = HarnessSkill.FOOD_LOG) =
        HarnessShadowControls().also { assertTrue(it.enableForSyntheticEvaluation(skill, version)) }

    private fun shadow(controls: HarnessShadowControls = controls(), library: List<FoodReference> = listOf(food),
        initial: ReuseContext = context, skill: HarnessSkill = HarnessSkill.FOOD_LOG) =
        NativeSavedFoodShadow(controls, skill, version, graph(skill == HarnessSkill.SAVED_FOOD_LOOKUP), initial, library)

    @Test fun `RSI-17 19 paired native portion execution returns exact ordinary values`() {
        val library = listOf(food)
        val normalRoot = NativeSavedFoodRead.execute(root, library)
        val normalScale = NativeSavedFoodRead.execute(scale, library)
        val runner = shadow(library = library)
        assertEquals(normalRoot.value, runner.attempt(root).value)
        val result = runner.attempt(scale)
        assertTrue(result.substitution is CallbackSubstitution.Certified)
        assertEquals(normalScale.value, result.value)
        val portion = result.value as NativeSavedFoodValue.Portion
        assertEquals(mapOf("kcal" to 100.0, "protein_g" to 2.0, "carbs_g" to 15.0, "fat_g" to 3.0), portion.nutrients)
        assertEquals(validatedSavedFoodScale(food.food, 25.0, "g"), portion.nutrients)
        assertEquals(2, runner.attempts())
        assertNull(runner.attempt(scale).value)
        assertEquals(2, runner.attempts())
    }

    @Test fun `RSI-20 lookup skill is independently gated and only exact IDs resolve`() {
        val flags = HarnessShadowControls()
        val blocked = shadow(flags, skill = HarnessSkill.SAVED_FOOD_LOOKUP)
        assertTrue(blocked.attempt(root).substitution is CallbackSubstitution.NormalPath)
        assertEquals(0, blocked.attempts())
        flags.enableForSyntheticEvaluation(HarnessSkill.SAVED_FOOD_LOOKUP, version)
        val active = shadow(flags, skill = HarnessSkill.SAVED_FOOD_LOOKUP)
        assertEquals(NativeSavedFoodValue.Found(food), active.attempt(root).value)
        assertNull(active.attempt(scale).value)
        assertEquals(1, active.attempts())
        assertFalse(flags.permits(HarnessSkill.FOOD_LOG, version))
        val prefix = root.copy(action = GraphAction.ResolveSavedFood("food"))
        assertEquals(NativeSavedFoodValue.Missing, NativeSavedFoodRead.execute(prefix, listOf(food)).value)
        assertNull(NativeSavedFoodRead.execute(root, listOf(food, food)).value)
        assertEquals(NativeSavedFoodValue.Missing, shadow(library = emptyList()).attempt(root).value)
    }

    @Test fun `RSI-18 stale data permission intent budget and fresh read block continuation`() {
        val cases = listOf(
            context.copy(scope = scope.copy(dataRevision = "new")),
            context.copy(scope = scope.copy(intentRevision = "new")),
            context.copy(scope = scope.copy(account = "other")),
            context.copy(permissions = emptySet()),
            context.copy(sourcesAvailable = false),
            context.copy(freshReadRequired = true),
            context.copy(remainingSteps = 1),
            context.copy(now = now.plusSeconds(30)),
        )
        for (changed in cases) {
            val runner = shadow()
            assertNotNull(runner.attempt(root).value)
            runner.update(changed, listOf(food))
            // Reverting before the next attempt must not revive a stale certificate.
            runner.update(context, listOf(food))
            assertTrue(runner.attempt(scale).substitution is CallbackSubstitution.NormalPath)
            assertEquals(1, runner.attempts())
        }
        val runner = shadow()
        assertNotNull(runner.attempt(root).value)
        runner.update(context, listOf(food.copy(food = food.food.copy(name = "Changed"))))
        assertNull(runner.attempt(scale).value)
        runner.update(context, listOf(food))
        assertNull(runner.attempt(scale).value)
        assertEquals(1, runner.attempts())
    }

    @Test fun `RSI-19 invalid nutrition and units do not create certified scaled receipts`() {
        val runner = shadow(library = listOf(food.copy(food = food.food.copy(unit = "ml"))))
        assertNotNull(runner.attempt(root).value)
        val result = runner.attempt(scale)
        assertTrue(result.substitution is CallbackSubstitution.Reconcile)
        assertNull(result.value)
        assertTrue(runner.attempt(scale).substitution is CallbackSubstitution.Reconcile)
        runner.update(context.copy(permissions = emptySet()), listOf(food))
        assertTrue(runner.attempt(scale).substitution is CallbackSubstitution.Reconcile)
        assertEquals(2, runner.attempts())
        val invalid = food.copy(food = food.food.copy(nutrients = emptyMap()))
        assertNull(shadow(library = listOf(invalid)).attempt(root).value)
        assertNull(NativeSavedFoodRead.execute(scale.copy(action = GraphAction.ScalePortion(
            GraphFood.Exact(food.id), Double.MAX_VALUE, GraphUnit.G)), listOf(food)).value)
    }

    @Test fun `RSI-18 stop disable and wrong arguments never dispatch again`() {
        val flags = controls()
        val runner = shadow(flags)
        assertNotNull(runner.attempt(root).value)
        flags.disable(HarnessSkill.FOOD_LOG)
        flags.enableForSyntheticEvaluation(HarnessSkill.FOOD_LOG, version)
        assertNull(runner.attempt(scale).value)
        assertEquals(1, runner.attempts())
        val stopped = shadow()
        stopped.update(context.copy(cancelled = true), listOf(food))
        stopped.update(context, listOf(food))
        try { stopped.attempt(root); fail("Expected cancellation") } catch (_: CancellationException) { }
        assertEquals(0, stopped.attempts())
        val changed = shadow()
        assertNotNull(changed.attempt(root).value)
        val wrong = scale.copy(action = GraphAction.ScalePortion(GraphFood.Exact(food.id), 50.0, GraphUnit.G))
        assertTrue(changed.attempt(wrong).substitution is CallbackSubstitution.NormalPath)
        assertEquals(1, changed.attempts())
    }
}
