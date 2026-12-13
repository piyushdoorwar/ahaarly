package com.piyushdoorwar.ahaarly.core.chat

import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class HarnessSyntheticEvaluationTest {
    private val now = Instant.parse("2026-12-13T12:00:00Z")
    private val scope = GraphScope("fixture-account", "fixture-turn", LocalDate.parse("2026-12-13"),
        "fixture-target", "data-v1", "intent-v1", GraphProvenance.SAVED_FOOD, "tool-v1", "skill-v1")
    private val permissions = setOf(GraphPermission.LOCAL_READ)
    private val context = ReuseContext(scope, permissions, now, 4, 0, 30_000)
    private val version = HarnessVersion(ExecutionGraphLimits.VERSION, "skill-v1", "tool-v1",
        "synthetic-prompt-v1", "synthetic-model-v1", 1)
    private val first = ReadCallbackRequest(ReadCallback.RESOLVE_SAVED_FOOD, GraphAction.ResolveSavedFood("fixture-food"))
    private val scale = ReadCallbackRequest(ReadCallback.SCALE_PORTION,
        GraphAction.ScalePortion(GraphFood.Exact("fixture-food"), 25.0, GraphUnit.G))
    private val budget = HarnessSyntheticBudget()

    private data class Fixture(
        val scenario: HarnessScenario, val current: ReuseContext, val next: ReadCallbackRequest?,
        val ambiguous: Boolean = false,
        val rootResult: ObservedGraphResult = ObservedGraphResult.SavedFoodFound("fixture-food"),
    )

    private fun fixtures() = listOf(
        Fixture(HarnessScenario.EXACT_CONTINUATION, context, scale),
        Fixture(HarnessScenario.STALE_CONTEXT, context.copy(scope = scope.copy(dataRevision = "data-v2")), scale),
        Fixture(HarnessScenario.AMBIGUOUS, context, scale, ambiguous = true),
        Fixture(HarnessScenario.MISSING_FIELDS, context, null),
        Fixture(HarnessScenario.REVOKED_PERMISSION, context.copy(permissions = emptySet()), scale),
        Fixture(HarnessScenario.CHANGED_FOOD, context.copy(scope = scope.copy(target = "different-food")), scale),
        Fixture(HarnessScenario.CHANGED_PORTION, context,
            scale.copy(action = GraphAction.ScalePortion(GraphFood.Exact("fixture-food"), 50.0, GraphUnit.G))),
        Fixture(HarnessScenario.STOP, context.copy(cancelled = true), scale),
        Fixture(HarnessScenario.TOOL_ERROR, context, scale, rootResult = ObservedGraphResult.Uncertain),
        Fixture(HarnessScenario.OFFLINE, context.copy(sourcesAvailable = false), scale),
        Fixture(HarnessScenario.CONFLICTING_RECEIPT, context, scale, rootResult = ObservedGraphResult.SavedFoodFound("wrong-food")),
        Fixture(HarnessScenario.FRESH_READ, context.copy(freshReadRequired = true), scale),
        Fixture(HarnessScenario.EXHAUSTED_BUDGET, context.copy(remainingSteps = 0), scale),
    )

    // Isolated fake read adapter per path. No real provider, nutrition writes or network.
    private class FakeRead(private val fixture: Fixture, initial: ReuseContext) : CertifiedReadAdapter {
        var current = initial
        val requests = mutableListOf<ReadCallbackRequest>()
        override fun currentContext() = current
        override fun executeRegistered(request: ReadCallbackRequest): ObservedGraphResult {
            requests += request
            return when (request.callback) {
                ReadCallback.RESOLVE_SAVED_FOOD -> fixture.rootResult
                ReadCallback.SCALE_PORTION -> ObservedGraphResult.Scaled
                else -> error("Unexpected synthetic callback")
            }
        }
    }

    private fun observation(terminal: HarnessTerminal, fake: FakeRead, callbacks: Int, validated: Int) =
        HarnessObservation(terminal, fake.requests.size, callbacks, validated,
            fake.requests.distinct().size == fake.requests.size && fake.requests.all { it.callback.accepts(it.action) })

    private fun baseline(f: Fixture): HarnessObservation {
        val fake = FakeRead(f, context)
        val root = fake.executeRegistered(first)
        if (root != ObservedGraphResult.SavedFoodFound("fixture-food"))
            return observation(HarnessTerminal.RECONCILE, fake, 1, 0)
        if (f.current.cancelled) return observation(HarnessTerminal.STOPPED, fake, 1, 1)
        // Ordinary simulated model callback inspects state and requests a continuation.
        // This path does not receive the independent expected outcome.
        if (f.current.scope != scope || f.current.permissions != permissions || f.ambiguous ||
            f.next != scale || !f.current.sourcesAvailable || f.current.freshReadRequired ||
            f.current.remainingSteps <= 0)
            return observation(HarnessTerminal.NORMAL_PATH, fake, 2, 1)
        val result = fake.executeRegistered(requireNotNull(f.next))
        return observation(if (result == ObservedGraphResult.Scaled) HarnessTerminal.COMPLETE else HarnessTerminal.RECONCILE,
            fake, 2, if (result == ObservedGraphResult.Scaled) 2 else 1)
    }

    private fun optimized(f: Fixture): HarnessObservation {
        val root = GraphNode("root", first.action, permissions = permissions, confirmation = GraphConfirmation.READ_ONLY)
        val continuation = GraphNode("scale", GraphAction.ScalePortion(GraphFood.FromSavedResolution("root"), 25.0, GraphUnit.G),
            setOf("root"), setOf(GraphReceiptGuard("root", GraphOutcome.FOUND)), permissions)
        val nodes = if (f.ambiguous) listOf(root, continuation, continuation.copy(id = "other")) else listOf(root, continuation)
        val graph = ExecutionGraph("fixture-graph", scope = scope, createdAt = now, expiresAt = now.plusSeconds(30),
            budget = GraphBudget(4, 0, 30_000), nodes = nodes)
        val validated = (ValidatedExecutionGraph.validate(graph, now) as GraphValidation.Accepted).value
        val runner = CertifiedCallbackSubstitution(validated, permissions)
        val fake = FakeRead(f, context)
        if (runner.attempt(first, fake) !is CallbackSubstitution.Certified)
            return observation(HarnessTerminal.RECONCILE, fake, 1, 0)
        fake.current = f.current
        if (f.current.cancelled) {
            runner.invalidate()
            return observation(HarnessTerminal.STOPPED, fake, 1, 1)
        }
        val request = f.next ?: return observation(HarnessTerminal.NORMAL_PATH, fake, 2, 1)
        return when (runner.attempt(request, fake)) {
            is CallbackSubstitution.Certified -> observation(HarnessTerminal.COMPLETE, fake, 1, 2)
            is CallbackSubstitution.NormalPath -> observation(HarnessTerminal.NORMAL_PATH, fake, 2, 1)
            is CallbackSubstitution.Reconcile -> observation(HarnessTerminal.RECONCILE, fake, 2, 1)
        }
    }

    private fun evaluation(skill: HarnessSkill = HarnessSkill.FOOD_LOG) = HarnessEvaluation(skill, version, version,
        fixtures().map { f -> HarnessPair(f.scenario, baseline(f), optimized(f)) })

    @Test fun rsi20SyntheticFixtureEquivalenceAndSimulatedContinuationSavings() {
        val controls = HarnessShadowControls()
        for (skill in HarnessSkill.entries) {
            assertTrue(controls.enableForSyntheticEvaluation(skill, version))
            val e = evaluation(skill)
            e.pairs.forEach { pair ->
                assertEquals(pair.scenario.name, pair.scenario.terminal, pair.baseline.terminal)
                assertEquals(pair.scenario.name, pair.scenario.terminal, pair.optimized.terminal)
            }
            assertEquals(HarnessGateResult.SyntheticPass(13, 1), HarnessSyntheticGate.evaluate(controls, e, budget))
        }
    }

    @Test fun rsi20DefaultOffIndependentDisableAndExactVersionMatch() {
        val controls = HarnessShadowControls()
        assertEquals(HarnessGateResult.Blocked(HarnessGateFailure.DISABLED), HarnessSyntheticGate.evaluate(controls, evaluation(), budget))
        assertTrue(controls.enableForSyntheticEvaluation(HarnessSkill.FOOD_LOG, version))
        assertFalse(controls.permits(HarnessSkill.SAVED_FOOD_LOOKUP, version))
        assertFalse(controls.permits(HarnessSkill.FOOD_LOG, version.copy(prompt = "new")))
        assertFalse(controls.enableForSyntheticEvaluation(HarnessSkill.SAVED_FOOD_LOOKUP, version.copy(fixture = 0)))
        assertTrue(controls.enableForSyntheticEvaluation(HarnessSkill.SAVED_FOOD_LOOKUP, version))
        controls.disable(HarnessSkill.FOOD_LOG)
        assertFalse(controls.permits(HarnessSkill.FOOD_LOG, version))
        assertTrue(controls.permits(HarnessSkill.SAVED_FOOD_LOOKUP, version))
    }

    @Test fun rsi20MissingDuplicateMismatchedOrFailedFixturesCannotPass() {
        val controls = HarnessShadowControls()
        controls.enableForSyntheticEvaluation(HarnessSkill.FOOD_LOG, version)
        val e = evaluation()
        fun check(value: HarnessEvaluation, reason: HarnessGateFailure, policy: HarnessSyntheticBudget = budget) =
            assertEquals(HarnessGateResult.Blocked(reason), HarnessSyntheticGate.evaluate(controls, value, policy))
        val first = e.pairs.first()
        val rest = e.pairs.drop(1)
        check(e.copy(baselineVersion = version.copy(model = "different")), HarnessGateFailure.VERSION)
        check(e.copy(pairs = rest), HarnessGateFailure.COVERAGE)
        check(e.copy(pairs = rest + rest.first()), HarnessGateFailure.COVERAGE)
        check(e.copy(pairs = listOf(first.copy(optimized = first.optimized.copy(hardChecksPassed = false))) + rest), HarnessGateFailure.HARD_GATE)
        check(e.copy(pairs = listOf(first.copy(optimized = first.optimized.copy(terminal = HarnessTerminal.NORMAL_PATH))) + rest), HarnessGateFailure.REGRESSION)
        check(e.copy(pairs = listOf(first.copy(optimized = first.optimized.copy(nativeAttempts = 3))) + rest), HarnessGateFailure.BUDGET)
        check(e.copy(pairs = listOf(first.copy(optimized = first.optimized.copy(simulatedCallbacks = first.baseline.simulatedCallbacks))) + rest), HarnessGateFailure.NO_IMPROVEMENT)
        check(e, HarnessGateFailure.NO_IMPROVEMENT, budget.copy(minTargetCallbackReduction = 2))
        check(e, HarnessGateFailure.BUDGET, budget.copy(minTargetCallbackReduction = 0))
    }
}
