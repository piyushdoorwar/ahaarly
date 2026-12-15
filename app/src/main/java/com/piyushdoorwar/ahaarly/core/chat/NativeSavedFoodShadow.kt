package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import com.piyushdoorwar.ahaarly.core.model.folded
import java.util.Collections
import java.util.concurrent.CancellationException

/** Shared ordinary quick-entry scaling and nutrient bounds; no rounding or writes. */
internal fun validatedSavedFoodScale(food: MyFood, amount: Double, unit: String): Map<String, Double>? {
    val values = food.scale(amount, unit) ?: return null
    return values.takeIf { it.all { (key, value) ->
        NutrientCatalog[key]?.let { nutrient -> value.isFinite() && value in 0.0..nutrient.max } == true
    } }
}

/** Local results exist only within the inactive shadow boundary. Never log or serialize. */
internal sealed interface NativeSavedFoodValue {
    data class Found(val ref: FoodReference) : NativeSavedFoodValue
    data object Missing : NativeSavedFoodValue
    data class Portion(val ref: FoodReference, val amount: Double, val unit: GraphUnit,
        val nutrients: Map<String, Double>) : NativeSavedFoodValue
}

internal data class NativeSavedFoodResult(val observed: ObservedGraphResult, val value: NativeSavedFoodValue? = null)

/** Native, non-mutating execution over a detached, authoritative synthetic library.
 * Only exact full IDs are allowed; never resolve a prefix or silently select an ambiguous ID.
 * The production quick-entry path shares the actual scaler and bounds above. */
internal object NativeSavedFoodRead {
    fun execute(request: ReadCallbackRequest, library: List<FoodReference>): NativeSavedFoodResult {
        fun unavailable() = NativeSavedFoodResult(ObservedGraphResult.Unavailable)
        fun exact(id: String) = library.filter { it.id == id }.singleOrNull()
        if (!request.callback.accepts(request.action)) return unavailable()
        return when (val action = request.action) {
            is GraphAction.ResolveSavedFood -> {
                val matches = library.filter { it.id == action.exactId }
                if (matches.isEmpty()) NativeSavedFoodResult(ObservedGraphResult.SavedFoodMissing, NativeSavedFoodValue.Missing)
                else {
                    val ref = matches.singleOrNull() ?: return unavailable()
                    if (ref.food.issues().isNotEmpty()) return unavailable()
                    NativeSavedFoodResult(ObservedGraphResult.SavedFoodFound(ref.id), NativeSavedFoodValue.Found(ref))
                }
            }
            is GraphAction.ScalePortion -> {
                val id = (action.food as? GraphFood.Exact)?.id ?: return unavailable()
                val ref = exact(id) ?: return unavailable()
                if (ref.food.issues().isNotEmpty()) return unavailable()
                val unit = when (action.unit) {
                    GraphUnit.G -> "g"
                    GraphUnit.ML -> "ml"
                    GraphUnit.SERVING -> "serving"
                }
                // Do not interpret an unspecified named serving as a piece or other measure.
                if (action.unit == GraphUnit.SERVING && folded(ref.food.unit.orEmpty()).removeSuffix("s") != unit)
                    return unavailable()
                val values = validatedSavedFoodScale(ref.food, action.amount, unit) ?: return unavailable()
                NativeSavedFoodResult(ObservedGraphResult.Scaled,
                    NativeSavedFoodValue.Portion(ref, action.amount, action.unit, Collections.unmodifiableMap(values.toMap())))
            }
            else -> unavailable()
        }
    }
}

internal data class NativeShadowResult(
    val substitution: CallbackSubstitution,
    val value: NativeSavedFoodValue? = null,
)

/**
 * RSI-17..20: inactive, turn-owned native shadow adapter. The owner supplies synthetic
 * context and library updates through the same monitor as claim/dispatch/receipt.
 * The detached snapshot is not a live Room/session integration. No production caller,
 * provider callback omission, network tool, persistence or write is registered.
 */
internal class NativeSavedFoodShadow(
    private val controls: HarnessShadowControls,
    private val skill: HarnessSkill,
    private val version: HarnessVersion,
    validated: ValidatedExecutionGraph,
    initial: ReuseContext,
    library: List<FoodReference>,
) {
    private val graph = validated.graph
    private val scope = graph.scope
    private val initialPermissions = initial.permissions.toSet()
    private val permitEpoch = controls.permitEpoch(skill, version)
    private val substitution = CertifiedCallbackSubstitution(validated, initial.permissions)
    private var current = initial.copy(permissions = initial.permissions.toSet())
    private var foods = detach(library)
    private var invalid: ReuseFailure? = null
    private var stopped = false
    private var nativeAttempts = 0
    // Owner supplies a ceiling inclusive of this turn's native dispatches.
    // Never replenish that ceiling (or external remaining time) on update.
    private var stepCeiling = initial.remainingSteps
    private var timeCeiling = initial.remainingTimeMs
    private val supported = scope.provenance == GraphProvenance.SAVED_FOOD &&
        version.graph == validated.graph.version && version.skill == scope.skillVersion &&
        version.tool == scope.toolVersion &&
        validated.graph.nodes.all { node ->
            when (val action = node.action) {
                is GraphAction.ResolveSavedFood -> action.exactId == scope.target
                is GraphAction.ScalePortion -> when (val food = action.food) {
                    is GraphFood.Exact -> food.id == scope.target
                    is GraphFood.FromSavedResolution -> true
                }
                else -> false
            }
        }

    private fun detach(library: List<FoodReference>) = library.map { ref ->
        ref.copy(food = ref.food.copy(aliases = Collections.unmodifiableList(ref.food.aliases.toList()),
            nutrients = Collections.unmodifiableMap(ref.food.nutrients.toMap())))
    }

    private fun invalidate(reason: ReuseFailure) {
        if (invalid == null) invalid = reason
        substitution.invalidate(reason)
    }

    @Synchronized
    fun update(context: ReuseContext, library: List<FoodReference>) {
        val next = detach(library)
        stepCeiling = minOf(stepCeiling, context.remainingSteps)
        timeCeiling = minOf(timeCeiling, context.remainingTimeMs)
        val reason = when {
            context.cancelled -> ReuseFailure.CANCELLED
            next != foods || context.scope != scope -> ReuseFailure.CONTEXT_CHANGED
            context.permissions != initialPermissions -> ReuseFailure.PERMISSION_CHANGED
            !context.sourcesAvailable -> ReuseFailure.UNAVAILABLE
            context.freshReadRequired -> ReuseFailure.FRESH_READ_REQUIRED
            context.now < current.now || context.now >= graph.expiresAt ||
                java.time.Duration.between(graph.createdAt, context.now) >=
                    java.time.Duration.ofMillis(graph.budget.elapsedMs) -> ReuseFailure.EXPIRED
            !context.continuationAllowed || stepCeiling <= nativeAttempts || timeCeiling <= 0 ||
                context.remainingLookups < 0 -> ReuseFailure.BUDGET
            else -> null
        }
        if (context.cancelled) stopped = true
        if (reason != null) invalidate(reason)
        current = context.copy(permissions = context.permissions.toSet())
        foods = next
    }

    @Synchronized
    fun stop() {
        stopped = true
        invalidate(ReuseFailure.CANCELLED)
    }

    @Synchronized
    fun attempts(): Int = nativeAttempts

    @Synchronized
    fun attempt(request: ReadCallbackRequest): NativeShadowResult {
        fun reject(reason: ReuseFailure): NativeShadowResult {
            invalidate(reason)
            return NativeShadowResult(substitution.rejectBeforeDispatch(reason))
        }
        if (Thread.currentThread().isInterrupted || current.cancelled || stopped) {
            stop()
            throw CancellationException("Native shadow stopped")
        }
        invalid?.let { return reject(it) }
        if (!supported) return reject(ReuseFailure.UNAVAILABLE)
        if (skill == HarnessSkill.SAVED_FOOD_LOOKUP && request.callback != ReadCallback.RESOLVE_SAVED_FOOD)
            return reject(ReuseFailure.INVALID_RECEIPT)
        var value: NativeSavedFoodValue? = null
        val adapter = object : CertifiedReadAdapter {
            override fun currentContext() = current.copy(
                remainingSteps = (stepCeiling - nativeAttempts).coerceAtLeast(0),
                remainingTimeMs = timeCeiling,
            )
            override fun executeRegistered(request: ReadCallbackRequest): ObservedGraphResult {
                if (Thread.currentThread().isInterrupted) throw CancellationException("Native shadow stopped")
                nativeAttempts++
                val result = NativeSavedFoodRead.execute(request, foods)
                value = result.value
                return result.observed
            }
        }
        val result = controls.withPermit(skill, version, permitEpoch) {
            substitution.attempt(request, adapter)
        } ?: return reject(ReuseFailure.UNAVAILABLE)
        return NativeShadowResult(result, value.takeIf { result is CallbackSubstitution.Certified })
    }
}
