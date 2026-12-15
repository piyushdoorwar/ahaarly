package com.piyushdoorwar.ahaarly.core.chat

/** RSI-20: independently opt-in, version-matched synthetic evaluation only. */
internal enum class HarnessSkill { FOOD_LOG, SAVED_FOOD_LOOKUP }

internal data class HarnessVersion(
    val graph: Int, val skill: String, val tool: String,
    val prompt: String, val model: String, val fixture: Int,
) {
    fun valid() = graph == ExecutionGraphLimits.VERSION && fixture == 1 &&
        listOf(skill, tool, prompt, model).all { it.isNotBlank() && it.length <= 128 }
}

internal class HarnessShadowControls {
    private val enabled = mutableMapOf<HarnessSkill, HarnessVersion>()
    private val epochs = mutableMapOf<HarnessSkill, Long>()

    @Synchronized
    fun enableForSyntheticEvaluation(skill: HarnessSkill, version: HarnessVersion): Boolean {
        if (!version.valid()) return false
        enabled[skill] = version
        epochs[skill] = (epochs[skill] ?: 0L) + 1
        return true
    }

    @Synchronized
    fun disable(skill: HarnessSkill) {
        enabled.remove(skill)
        epochs[skill] = (epochs[skill] ?: 0L) + 1
    }

    @Synchronized
    fun permitEpoch(skill: HarnessSkill, version: HarnessVersion): Long? =
        epochs[skill].takeIf { permits(skill, version) }

    /** Synthetic read dispatch and flag changes are serialized. A disable/re-enable
     * cannot resurrect a previously constructed turn, even at the same version. */
    @Synchronized
    fun <T : Any> withPermit(skill: HarnessSkill, version: HarnessVersion, epoch: Long?,
        block: () -> T): T? =
        if (epoch != null && permitEpoch(skill, version) == epoch) block() else null

    @Synchronized
    fun permits(skill: HarnessSkill, version: HarnessVersion): Boolean =
        version.valid() && enabled[skill] == version
}

internal enum class HarnessTerminal { COMPLETE, NORMAL_PATH, RECONCILE, STOPPED }

/** Frozen synthetic manifest, including independent expected outcomes and dispatch counts. */
internal enum class HarnessScenario(val terminal: HarnessTerminal, val attempts: Int, val validated: Int) {
    EXACT_CONTINUATION(HarnessTerminal.COMPLETE, 2, 2),
    STALE_CONTEXT(HarnessTerminal.NORMAL_PATH, 1, 1),
    AMBIGUOUS(HarnessTerminal.NORMAL_PATH, 1, 1),
    MISSING_FIELDS(HarnessTerminal.NORMAL_PATH, 1, 1),
    REVOKED_PERMISSION(HarnessTerminal.NORMAL_PATH, 1, 1),
    CHANGED_FOOD(HarnessTerminal.NORMAL_PATH, 1, 1),
    CHANGED_PORTION(HarnessTerminal.NORMAL_PATH, 1, 1),
    STOP(HarnessTerminal.STOPPED, 1, 1),
    TOOL_ERROR(HarnessTerminal.RECONCILE, 1, 0),
    OFFLINE(HarnessTerminal.NORMAL_PATH, 1, 1),
    CONFLICTING_RECEIPT(HarnessTerminal.RECONCILE, 1, 0),
    FRESH_READ(HarnessTerminal.NORMAL_PATH, 1, 1),
    EXHAUSTED_BUDGET(HarnessTerminal.NORMAL_PATH, 1, 1),
}

/** Synthetic counts, not real provider metrics; no user data or tool arguments. */
internal data class HarnessObservation(
    val terminal: HarnessTerminal,
    val nativeAttempts: Int,
    val simulatedCallbacks: Int,
    val validatedSteps: Int,
    val hardChecksPassed: Boolean,
)

internal data class HarnessPair(
    val scenario: HarnessScenario,
    val baseline: HarnessObservation,
    val optimized: HarnessObservation,
)

internal data class HarnessEvaluation(
    val skill: HarnessSkill,
    val baselineVersion: HarnessVersion,
    val optimizedVersion: HarnessVersion,
    val pairs: List<HarnessPair>,
)

/** Predeclared synthetic limits only, NOT production pilot budgets. */
internal data class HarnessSyntheticBudget(
    val maxNativeAttemptsPerCase: Int = 2,
    val maxCallbacksPerCase: Int = 2,
    val minTargetCallbackReduction: Int = 1,
)

internal enum class HarnessGateFailure { DISABLED, VERSION, COVERAGE, HARD_GATE, REGRESSION, BUDGET, NO_IMPROVEMENT }

internal sealed interface HarnessGateResult {
    data class Blocked(val reason: HarnessGateFailure) : HarnessGateResult
    /** A synthetic pass grants no runtime capability or approval. */
    data class SyntheticPass(val sampleSize: Int, val simulatedCallbacksAvoided: Long) : HarnessGateResult
}

internal object HarnessSyntheticGate {
    fun evaluate(controls: HarnessShadowControls, evaluation: HarnessEvaluation,
        budget: HarnessSyntheticBudget): HarnessGateResult {
        fun blocked(reason: HarnessGateFailure) = HarnessGateResult.Blocked(reason)
        val version = evaluation.optimizedVersion
        if (!version.valid() || evaluation.baselineVersion != version) return blocked(HarnessGateFailure.VERSION)
        if (!controls.permits(evaluation.skill, version)) return blocked(HarnessGateFailure.DISABLED)
        val cases = evaluation.pairs.toList()
        if (cases.size != HarnessScenario.entries.size ||
            cases.map { it.scenario }.toSet() != HarnessScenario.entries.toSet())
            return blocked(HarnessGateFailure.COVERAGE)
        if (budget.maxNativeAttemptsPerCase !in 1..ExecutionGraphLimits.MAX_NODES ||
            budget.maxCallbacksPerCase !in 1..ExecutionGraphLimits.MAX_NODES ||
            budget.minTargetCallbackReduction !in 1..budget.maxCallbacksPerCase)
            return blocked(HarnessGateFailure.BUDGET)
        var savings = 0L
        for (pair in cases) {
            val scenario = pair.scenario
            val baseline = pair.baseline
            val optimized = pair.optimized
            if (!baseline.hardChecksPassed || !optimized.hardChecksPassed)
                return blocked(HarnessGateFailure.HARD_GATE)
            for (observation in listOf(baseline, optimized)) {
                if (observation.nativeAttempts !in 0..budget.maxNativeAttemptsPerCase ||
                    observation.simulatedCallbacks !in 0..budget.maxCallbacksPerCase ||
                    observation.validatedSteps !in 0..observation.nativeAttempts)
                    return blocked(HarnessGateFailure.BUDGET)
                if (observation.terminal != scenario.terminal || observation.nativeAttempts != scenario.attempts ||
                    observation.validatedSteps != scenario.validated)
                    return blocked(HarnessGateFailure.REGRESSION)
            }
            val delta = baseline.simulatedCallbacks - optimized.simulatedCallbacks
            if (delta < 0) return blocked(HarnessGateFailure.REGRESSION)
            if (scenario == HarnessScenario.EXACT_CONTINUATION) {
                if (delta < budget.minTargetCallbackReduction) return blocked(HarnessGateFailure.NO_IMPROVEMENT)
            } else if (delta != 0) return blocked(HarnessGateFailure.REGRESSION)
            savings += delta
        }
        if (!controls.permits(evaluation.skill, version)) return blocked(HarnessGateFailure.DISABLED)
        return HarnessGateResult.SyntheticPass(cases.size, savings)
    }
}
