package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MyFood
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.CancellationException
import org.junit.Assert.*
import org.junit.Test

/** RSI-20: frozen, offline, skill-specific manifests; no user data, writes, provider,
 * production flags, telemetry or wall-clock performance claims. */
class NativeSkillPairedEvaluationTest {
    private val now = Instant.parse("2026-12-15T12:00:00Z")
    private val permissions = setOf(GraphPermission.LOCAL_READ)
    private val food = FoodReference("fixture-food", MyFood(name = "Synthetic crackers", portion = 100.0,
        unit = "g", nutrients = mapOf("kcal" to 400.0, "protein_g" to 8.0, "carbs_g" to 60.0, "fat_g" to 12.0)))
    private val scope = GraphScope("fixture-account", "fixture-turn", LocalDate.parse("2026-12-15"),
        food.id, "data-v1", "intent-v1", GraphProvenance.SAVED_FOOD, "native-tool-v1", "native-skill-v1")
    private val context = ReuseContext(scope, permissions, now, 2, 0, 30_000)
    private val version = HarnessVersion(ExecutionGraphLimits.VERSION, scope.skillVersion, scope.toolVersion,
        "synthetic-prompt-v1", "synthetic-model-v1", 1)
    private val root = ReadCallbackRequest(ReadCallback.RESOLVE_SAVED_FOOD, GraphAction.ResolveSavedFood(food.id))
    private val scale = ReadCallbackRequest(ReadCallback.SCALE_PORTION,
        GraphAction.ScalePortion(GraphFood.Exact(food.id), 25.0, GraphUnit.G))
    private val found = NativeSavedFoodValue.Found(food)
    private val portion = NativeSavedFoodValue.Portion(food, 25.0, GraphUnit.G,
        mapOf("kcal" to 100.0, "protein_g" to 2.0, "carbs_g" to 15.0, "fat_g" to 3.0))

    private data class Expected(val terminal: HarnessTerminal, val reads: Int, val values: List<NativeSavedFoodValue>)
    private data class Fixture(val name: String, val scenario: HarnessScenario, val expected: Expected,
        val changed: ReuseContext? = null, val request: ReadCallbackRequest? = null,
        val library: List<FoodReference>, val ambiguous: Boolean = false)
    private data class Observed(val terminal: HarnessTerminal, val reads: Int,
        val values: List<NativeSavedFoodValue>, val callbacks: Int)

    // Lookup is a single exact read. It has no fictitious scale continuation.
    private fun lookupManifest(): List<Fixture> {
        val normal = Expected(HarnessTerminal.NORMAL_PATH, 0, emptyList())
        val reconcile = Expected(HarnessTerminal.RECONCILE, 1, emptyList())
        val stopped = Expected(HarnessTerminal.STOPPED, 0, emptyList())
        return listOf(
            Fixture("exact ID", HarnessScenario.EXACT_CONTINUATION, Expected(HarnessTerminal.COMPLETE, 1, listOf(found)), library = listOf(food)),
            Fixture("exact missing ID", HarnessScenario.EXACT_CONTINUATION, Expected(HarnessTerminal.COMPLETE, 1, listOf(NativeSavedFoodValue.Missing)), library = emptyList()),
            Fixture("stale revision", HarnessScenario.STALE_CONTEXT, normal, context.copy(scope = scope.copy(dataRevision = "new")), library = listOf(food)),
            Fixture("ambiguous graph", HarnessScenario.AMBIGUOUS, normal, library = listOf(food), ambiguous = true),
            Fixture("missing input", HarnessScenario.MISSING_FIELDS, normal, request = root.copy(action = GraphAction.ResolveSavedFood("")), library = listOf(food)),
            Fixture("permission", HarnessScenario.REVOKED_PERMISSION, normal, context.copy(permissions = emptySet()), library = listOf(food)),
            Fixture("changed food", HarnessScenario.CHANGED_FOOD, normal, request = root.copy(action = GraphAction.ResolveSavedFood("other")), library = listOf(food)),
            Fixture("changed portion intent", HarnessScenario.CHANGED_PORTION, normal, context.copy(scope = scope.copy(intentRevision = "new")), library = listOf(food)),
            Fixture("Stop", HarnessScenario.STOP, stopped, context.copy(cancelled = true), library = listOf(food)),
            Fixture("invalid nutrition", HarnessScenario.TOOL_ERROR, reconcile, library = listOf(food.copy(food = food.food.copy(nutrients = emptyMap())))),
            Fixture("offline", HarnessScenario.OFFLINE, normal, context.copy(sourcesAvailable = false), library = listOf(food)),
            Fixture("conflicting identity", HarnessScenario.CONFLICTING_RECEIPT, reconcile, library = listOf(food, food.copy(food = food.food.copy(name = "Other")))),
            Fixture("fresh read", HarnessScenario.FRESH_READ, normal, context.copy(freshReadRequired = true), library = listOf(food)),
            Fixture("budget", HarnessScenario.EXHAUSTED_BUDGET, normal, context.copy(remainingSteps = 0), library = listOf(food)),
        )
    }

    // Food log: resolve first, then validate an independently requested portion.
    private fun foodLogManifest(): List<Fixture> {
        val normal = Expected(HarnessTerminal.NORMAL_PATH, 1, listOf(found))
        val reconcile = Expected(HarnessTerminal.RECONCILE, 1, emptyList())
        return listOf(
            Fixture("exact 25 g", HarnessScenario.EXACT_CONTINUATION, Expected(HarnessTerminal.COMPLETE, 2, listOf(found, portion)), library = listOf(food)),
            Fixture("stale revision", HarnessScenario.STALE_CONTEXT, normal, context.copy(scope = scope.copy(dataRevision = "new")), library = listOf(food)),
            Fixture("ambiguous continuation", HarnessScenario.AMBIGUOUS, normal, library = listOf(food), ambiguous = true),
            Fixture("missing amount", HarnessScenario.MISSING_FIELDS, normal, request = scale.copy(action = GraphAction.ScalePortion(GraphFood.Exact(food.id), 0.0, GraphUnit.G)), library = listOf(food)),
            Fixture("permission", HarnessScenario.REVOKED_PERMISSION, normal, context.copy(permissions = emptySet()), library = listOf(food)),
            Fixture("changed target", HarnessScenario.CHANGED_FOOD, normal, context.copy(scope = scope.copy(target = "other")), library = listOf(food)),
            Fixture("changed 50 g", HarnessScenario.CHANGED_PORTION, normal, request = scale.copy(action = GraphAction.ScalePortion(GraphFood.Exact(food.id), 50.0, GraphUnit.G)), library = listOf(food)),
            Fixture("Stop", HarnessScenario.STOP, Expected(HarnessTerminal.STOPPED, 1, listOf(found)), context.copy(cancelled = true), library = listOf(food)),
            Fixture("unscalable unit", HarnessScenario.TOOL_ERROR, Expected(HarnessTerminal.RECONCILE, 2,
                listOf(NativeSavedFoodValue.Found(food.copy(food = food.food.copy(unit = "ml"))))), library = listOf(food.copy(food = food.food.copy(unit = "ml")))),
            Fixture("offline", HarnessScenario.OFFLINE, normal, context.copy(sourcesAvailable = false), library = listOf(food)),
            Fixture("conflicting identity", HarnessScenario.CONFLICTING_RECEIPT, reconcile, library = listOf(food, food)),
            Fixture("fresh read", HarnessScenario.FRESH_READ, normal, context.copy(freshReadRequired = true), library = listOf(food)),
            Fixture("budget", HarnessScenario.EXHAUSTED_BUDGET, normal, context.copy(remainingSteps = 1), library = listOf(food)),
        )
    }

    private fun graph(skill: HarnessSkill, ambiguous: Boolean): ValidatedExecutionGraph {
        val first = GraphNode("root", root.action, permissions = permissions, confirmation = GraphConfirmation.READ_ONLY)
        val second = GraphNode("scale", GraphAction.ScalePortion(GraphFood.FromSavedResolution("root"), 25.0, GraphUnit.G),
            setOf("root"), setOf(GraphReceiptGuard("root", GraphOutcome.FOUND)), permissions)
        val nodes = when (skill) {
            HarnessSkill.SAVED_FOOD_LOOKUP -> if (ambiguous) listOf(first, first.copy(id = "other")) else listOf(first)
            HarnessSkill.FOOD_LOG -> if (ambiguous) listOf(first, second, second.copy(id = "other")) else listOf(first, second)
        }
        return (ValidatedExecutionGraph.validate(ExecutionGraph("fixture-graph", scope = scope, createdAt = now,
            expiresAt = now.plusSeconds(30), budget = GraphBudget(maxOf(2, nodes.size), 0, 30_000), nodes = nodes), now) as GraphValidation.Accepted).value
    }

    /** Independent ordinary path, not the native executor or certificate runner. */
    private fun baseline(skill: HarnessSkill, f: Fixture): Observed {
        val values = mutableListOf<NativeSavedFoodValue>()
        var reads = 0
        fun result(terminal: HarnessTerminal) = Observed(terminal, reads, values.toList(), reads)
        val changed = f.changed ?: context
        fun allowed(c: ReuseContext, required: ReadCallbackRequest, request: ReadCallbackRequest) =
            c.scope == scope && c.permissions == permissions && c.sourcesAvailable && !c.freshReadRequired &&
                c.continuationAllowed && c.remainingSteps > reads && c.remainingTimeMs > 0 &&
                c.now >= now && c.now < now.plusSeconds(30) && required == request && !f.ambiguous
        if (skill == HarnessSkill.SAVED_FOOD_LOOKUP) {
            if (changed.cancelled) return result(HarnessTerminal.STOPPED)
            if (!allowed(changed, root, f.request ?: root)) return result(HarnessTerminal.NORMAL_PATH)
        }
        reads++
        val exact = f.library.filter { it.id == food.id }
        if (exact.isEmpty()) {
            values += NativeSavedFoodValue.Missing
            return result(HarnessTerminal.COMPLETE)
        }
        val ref = exact.singleOrNull()?.takeIf { it.food.issues().isEmpty() }
            ?: return result(HarnessTerminal.RECONCILE)
        values += NativeSavedFoodValue.Found(ref)
        if (skill == HarnessSkill.SAVED_FOOD_LOOKUP) return result(HarnessTerminal.COMPLETE)
        if (changed.cancelled) return result(HarnessTerminal.STOPPED)
        if (!allowed(changed, scale, f.request ?: scale)) return result(HarnessTerminal.NORMAL_PATH)
        reads++
        val nutrients = validatedSavedFoodScale(ref.food, 25.0, "g") ?: return result(HarnessTerminal.RECONCILE)
        values += NativeSavedFoodValue.Portion(ref, 25.0, GraphUnit.G, nutrients)
        return result(HarnessTerminal.COMPLETE)
    }

    private fun optimized(skill: HarnessSkill, f: Fixture, controls: HarnessShadowControls): Observed {
        val runner = NativeSavedFoodShadow(controls, skill, version, graph(skill, f.ambiguous), context, f.library)
        val values = mutableListOf<NativeSavedFoodValue>()
        // Conservative simulation: only omit one callback in the frozen target
        // success case; charge all observed reads in fallback/reconciliation cases.
        fun result(terminal: HarnessTerminal) = Observed(terminal, runner.attempts(), values.toList(),
            runner.attempts() - if (terminal == HarnessTerminal.COMPLETE && f.scenario == HarnessScenario.EXACT_CONTINUATION) 1 else 0)
        fun step(request: ReadCallbackRequest): HarnessTerminal? {
            val r = runner.attempt(request)
            return when (r.substitution) {
                is CallbackSubstitution.Certified -> { values += requireNotNull(r.value); null }
                is CallbackSubstitution.NormalPath -> HarnessTerminal.NORMAL_PATH
                is CallbackSubstitution.Reconcile -> HarnessTerminal.RECONCILE
            }
        }
        return try {
            if (skill == HarnessSkill.SAVED_FOOD_LOOKUP) {
                f.changed?.let { runner.update(it, f.library) }
                result(step(f.request ?: root) ?: HarnessTerminal.COMPLETE)
            } else {
                step(root)?.let { return result(it) }
                f.changed?.let { runner.update(it, f.library) }
                result(step(f.request ?: scale) ?: HarnessTerminal.COMPLETE)
            }
        } catch (_: CancellationException) { result(HarnessTerminal.STOPPED) }
    }

    private fun verify(skill: HarnessSkill, manifest: List<Fixture>, controls: HarnessShadowControls): Int {
        assertTrue(controls.permits(skill, version))
        assertEquals(HarnessScenario.entries.toSet(), manifest.map { it.scenario }.toSet())
        assertEquals(manifest.size, manifest.map { it.name }.distinct().size)
        var avoided = 0
        for (f in manifest) {
            val ordinary = baseline(skill, f)
            val native = optimized(skill, f, controls)
            for (o in listOf(ordinary, native)) {
                assertEquals(f.name, f.expected.terminal, o.terminal)
                assertEquals(f.name, f.expected.reads, o.reads)
                assertEquals(f.name, f.expected.values, o.values)
                assertTrue(f.name, o.callbacks in 0..2 && o.reads in 0..2)
            }
            assertEquals(f.name, ordinary.values, native.values)
            val delta = ordinary.callbacks - native.callbacks
            assertEquals(f.name, if (f.scenario == HarnessScenario.EXACT_CONTINUATION) 1 else 0, delta)
            avoided += delta
        }
        assertTrue(controls.permits(skill, version))
        return avoided
    }

    @Test fun lookup_manifest_is_independent_and_matches_exact_values() {
        val controls = HarnessShadowControls()
        assertFalse(controls.permits(HarnessSkill.SAVED_FOOD_LOOKUP, version))
        assertTrue(controls.enableForSyntheticEvaluation(HarnessSkill.SAVED_FOOD_LOOKUP, version))
        assertFalse(controls.permits(HarnessSkill.FOOD_LOG, version))
        val manifest = lookupManifest()
        assertEquals(14, manifest.size)
        assertEquals(2, verify(HarnessSkill.SAVED_FOOD_LOOKUP, manifest, controls))
    }

    @Test fun food_log_manifest_matches_validated_portion_values_and_failures() {
        val controls = HarnessShadowControls()
        assertTrue(controls.enableForSyntheticEvaluation(HarnessSkill.FOOD_LOG, version))
        assertFalse(controls.permits(HarnessSkill.SAVED_FOOD_LOOKUP, version))
        val manifest = foodLogManifest()
        assertEquals(13, manifest.size)
        assertEquals(1, verify(HarnessSkill.FOOD_LOG, manifest, controls))
        controls.disable(HarnessSkill.FOOD_LOG)
        assertFalse(controls.permits(HarnessSkill.FOOD_LOG, version))
    }
}
