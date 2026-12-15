package com.piyushdoorwar.ahaarly.core.telemetry

import kotlinx.serialization.Serializable

/** RSI-01..03: one bounded summary per execution, never a prompt, ID or tool argument. */
@Serializable
data class LearningSummary(
    val skill: String = "unknown",
    val outcome: String = "unresolved",
    val promptVersion: String = "",
    val tier: String = "",
    val attempts: Int = 0,
    val lookups: Int = 0,
    val corrections: Int = 0,
    val escalations: Int = 0,
    val inputTokens: Long = 0,
    val outputTokens: Long = 0,
    val cacheWriteTokens: Long = 0,
    val cacheReadTokens: Long = 0,
    val error: String = "",
    val retry: Boolean = false,
    val modelVersion: String = "",
    val knownCostMicros: Long = 0,
    val pricedCalls: Int = 0,
    val unknownCostCalls: Int = 0,
    val syncPending: Boolean = false,
    val costMatched: Boolean = false,
    val validationFailures: Int = 0,
    // Review-only observed execution chain; zero means no chain information.
    val taskExecutions: Int = 0,
    val taskComplete: Boolean = false,
    // Only new, instrumented execution samples have a known quality observation.
    val qualityObserved: Boolean = false,
    // OB-L2: initial request reason and monotonic first nonblank streamed text, per execution.
    val initialRouteReason: String = "",
    val firstTextMs: Long? = null,
    val photoCount: Int? = null,
    val activeMs: Long? = null,
    val editBucket: String = "",
) {
    fun sanitized(): LearningSummary? {
        if (initialRouteReason !in setOf("", "text", "photo", "escalation") ||
            (initialRouteReason.isNotEmpty() && attempts == 0) ||
            (firstTextMs != null && (initialRouteReason.isEmpty() || firstTextMs !in 0L..3_600_000L)) ||
            (outcome in setOf("confirmed", "discarded", "superseded") && initialRouteReason.isNotEmpty() && !costMatched) ||
            (outcome in setOf("user_edited", "review_blocked") && initialRouteReason.isNotEmpty())) return null
        if (photoCount != null && photoCount !in 0..32 || activeMs != null && activeMs !in 0L..3_600_000L ||
            firstTextMs != null && activeMs != null && firstTextMs > activeMs ||
            editBucket !in setOf("", "0", "<10%", "10-30%", ">30%") ||
            editBucket.isNotEmpty() && outcome != "user_edited") return null
        if (skill !in skills || outcome !in outcomes || error !in errors) return null
        if (promptVersion.isNotEmpty() && !version.matches(promptVersion)) return null
        if (tier.isNotEmpty() && tier !in ClaudeErrorReason.tiers) return null
        if (attempts !in 0..32 || lookups !in 0..32 || corrections !in 0..32 || escalations !in 0..32 ||
            listOf(inputTokens, outputTokens, cacheWriteTokens, cacheReadTokens).any { it !in 0L..100_000_000L }) return null
        if (modelVersion !in models || knownCostMicros !in 0L..1_000_000_000L || pricedCalls !in 0..32 || unknownCostCalls !in 0..32) return null
        if (validationFailures !in 0..32) return null
        if (costMatched && outcome !in setOf("confirmed", "discarded", "superseded")) return null
        if (outcome == "superseded" && (!costMatched || skill != "my_food_draft")) return null
        // A persisted action transition is a separate zero-cost observation, not a new logical message.
        if (outcome == "action_executed" && this != LearningSummary(skill = "app_action", outcome = "action_executed")) return null
        if (qualityObserved && outcome in setOf("confirmed", "user_edited", "discarded", "superseded", "action_executed", "review_blocked")) return null
        if (taskExecutions !in 0..32 || (taskComplete && taskExecutions == 0)) return null
        if (taskExecutions > 0 && outcome !in setOf("proposal_ready", "confirmed", "discarded", "superseded", "reply_ready")) return null
        if (outcome in setOf("confirmed", "discarded", "superseded") && taskExecutions > 0 && !costMatched) return null
        return this
    }

    companion object {
        val skills = setOf("unknown", "reply", "food_proposal", "meal_plan", "app_action", "choice", "my_food_draft", "my_food_reply", "my_food_choice", "my_food_editor")
        val outcomes = setOf("proposal_ready", "reply_ready", "unresolved", "invalid", "denied", "cancelled", "provider_failure", "local_failure", "confirmed", "user_edited", "discarded", "superseded", "action_executed", "review_blocked")
        val models = setOf("", "unknown", "mixed", "claude-haiku-5-5", "claude-haiku-4-5", "claude-haiku-4-5-20251001", "claude-sonnet-4-5", "claude-sonnet-4-5-20250929", "claude-sonnet-4-6", "claude-sonnet-5", "claude-sonnet-5-5")
        fun model(value: String?): String = value?.takeIf { it in models && it !in setOf("", "mixed", "unknown") } ?: "unknown"
        val errors = setOf("", "correction_limit", "lookup_limit", "plan_meal_obsolete", "refused", "cut_off", "stopped",
            "local_failure") + ClaudeErrorReason.all
        private val version = Regex("20[0-9]{2}-[0-9]{2}-[0-9]{2}\\.[0-9]{1,3}")
    }
}

/** Mutable, turn-local only; the local proposal key is never serialized or uploaded. */
internal class LearningExecution(private val startNanos: Long = System.nanoTime()) {
    var skill = "unknown"
    var attempts = 0
    var lookups = 0
    var corrections = 0
    var validationFailures = 0
    var committedProposalId: String? = null
    var escalations = 0
    var tier = ""
    var promptVersion = ""
    var input = 0L
    var output = 0L
    var cacheWrite = 0L
    var cacheRead = 0L
    var retry = false
    var photoCount: Int? = null
    private var initialRouteReason = ""
    private var firstTextMs: Long? = null
    fun recordRoute(reason: com.piyushdoorwar.ahaarly.core.chat.RouteReason) {
        if (initialRouteReason.isEmpty() && reason != com.piyushdoorwar.ahaarly.core.chat.RouteReason.TITLE) initialRouteReason = reason.key
    }
    fun observeText(chunk: String, nowNanos: Long = System.nanoTime()) {
        if (initialRouteReason.isNotEmpty() && firstTextMs == null && chunk.isNotBlank()) {
            val elapsed = (nowNanos - startNanos) / 1_000_000L
            if (nowNanos >= startNanos && elapsed in 0L..3_600_000L) firstTextMs = elapsed
        }
    }
    private var modelVersion = ""
    private var knownCost = java.math.BigDecimal.ZERO
    private var priced = 0
    private var unknown = 0
    fun recordCost(model: String, input: Long, output: Long, cacheWrite: Long, cacheRead: Long) {
        val safeModel = LearningSummary.model(model)
        modelVersion = if (modelVersion.isEmpty() || modelVersion == safeModel) safeModel else "mixed"
        val cost = com.piyushdoorwar.ahaarly.core.usage.UsagePricing.cost(
            com.piyushdoorwar.ahaarly.core.usage.UsageCall(0, "chat", model, input, output, cacheWrite, cacheRead))
        if (cost == null) unknown++ else { priced++; knownCost += cost }
    }
    fun event(outcome: String, error: String = "", endNanos: Long = System.nanoTime()): TelemetryEvent =
        TelemetryEvent("learning", "turn_execution", screen = "day_chat",
            durationMs = ((endNanos - startNanos) / 1_000_000.0).coerceAtLeast(0.0),
            learning = LearningSummary(skill, outcome, promptVersion, tier, attempts, lookups, corrections, escalations,
                input, output, cacheWrite, cacheRead, error, retry, modelVersion,
                knownCost.movePointRight(6).setScale(0, java.math.RoundingMode.HALF_UP).toLong(),
                priced, unknown + (attempts - priced - unknown).coerceAtLeast(0),
                validationFailures = validationFailures, qualityObserved = true,
                initialRouteReason = initialRouteReason, firstTextMs = firstTextMs,
                photoCount = photoCount?.takeIf { it in 0..32 },
                activeMs = ((endNanos - startNanos) / 1_000_000L).takeIf { it in 0L..3_600_000L }))
}

/** Only bounded, sanitized cost attribution is checkpointed. No raw IDs, chat data or tool arguments. */
@Serializable
internal data class LearningReceiptEntry(val key: String, val savedAt: Long, val summary: LearningSummary)

@Serializable
internal data class LearningCompletionClaim(val key: String, val savedAt: Long)

internal data class LearningTurnObservation(val accepted: Boolean, val completed: LearningSummary? = null,
    val superseded: LearningSummary? = null)

@Serializable
internal data class LearningReceiptSnapshot(
    val version: Int = 1,
    val pending: List<LearningReceiptEntry> = emptyList(),
    val retries: List<LearningReceiptEntry> = emptyList(),
    val completed: List<LearningCompletionClaim> = emptyList(),
)

internal interface LearningReceiptPersistence {
    fun load(): LearningReceiptSnapshot?
    fun save(snapshot: LearningReceiptSnapshot): Boolean
    fun clear(): Boolean
}

/** RSI-03: bounded local correlation across process restarts. The checkpoint contains
 * opaque local digests and cost totals only; no digest is ever sent in a TelemetryEvent.
 * A missing, expired, invalid or evicted prefix is unknown, not zero-cost success.
 * The caller serializes durable operations with consent changes, on IO.
 */
internal class LearningReceiptStore(
    private val capacity: Int = 128,
    private val persistence: LearningReceiptPersistence? = null,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val pending = linkedMapOf<String, LearningReceiptEntry>()
    private val retryChains = linkedMapOf<String, LearningReceiptEntry>()
    private val completed = linkedMapOf<String, LearningCompletionClaim>()
    // Failed disk persistence cannot authorize repeated logical claims in this process.
    private var claimsWritable = true
    private var loaded = false
    private var epoch = 0L

    private fun digest(kind: String, key: String): String =
        java.security.MessageDigest.getInstance("SHA-256")
            .digest(("ahaarly-local-learning-v1:" + kind + ":" + key).encodeToByteArray())
            .joinToString("") { "%02x".format(it.toInt() and 255) }

    // Keep only fields that the review attribution actually reads, and use a valid
    // receipt outcome even for a failed prefix (the execution outcome is recorded separately).
    private fun receipt(summary: LearningSummary): LearningSummary = LearningSummary(
        skill = summary.skill, outcome = "proposal_ready",
        promptVersion = summary.promptVersion, tier = summary.tier, modelVersion = summary.modelVersion,
        attempts = summary.attempts, lookups = summary.lookups, corrections = summary.corrections,
        escalations = summary.escalations, inputTokens = summary.inputTokens, outputTokens = summary.outputTokens,
        cacheWriteTokens = summary.cacheWriteTokens, cacheReadTokens = summary.cacheReadTokens,
        initialRouteReason = summary.initialRouteReason, firstTextMs = summary.firstTextMs,
        photoCount = summary.photoCount, activeMs = summary.activeMs,
        knownCostMicros = summary.knownCostMicros, pricedCalls = summary.pricedCalls,
        unknownCostCalls = summary.unknownCostCalls, taskExecutions = summary.taskExecutions,
        taskComplete = summary.taskComplete,
    )

    private fun valid(row: LearningReceiptEntry, time: Long): Boolean =
        DIGEST.matches(row.key) && row.savedAt > 0 && row.savedAt <= time &&
            time - row.savedAt <= MAX_AGE_MS && row.summary.sanitized() != null &&
            row.summary == receipt(row.summary)

    private fun validClaim(row: LearningCompletionClaim, time: Long): Boolean =
        DIGEST.matches(row.key) && row.savedAt > 0 && row.savedAt <= time &&
            time - row.savedAt <= MAX_AGE_MS

    private fun putClaim(row: LearningCompletionClaim) {
        completed.remove(row.key)
        completed[row.key] = row
        while (completed.size > capacity.coerceIn(0, 128)) completed.remove(completed.keys.first())
    }

    private fun loadAndPrune() {
        val time = now()
        if (!loaded) {
            loaded = true
            val snapshot = persistence?.load()
            if (snapshot?.version == 1 && snapshot.pending.size <= 128 && snapshot.retries.size <= 128 &&
                snapshot.completed.size <= 128) {
                for (row in snapshot.pending) if (valid(row, time)) put(pending, row)
                for (row in snapshot.retries) if (valid(row, time)) put(retryChains, row)
                for (row in snapshot.completed) if (validClaim(row, time)) putClaim(row)
            }
        }
        pending.values.removeAll { !valid(it, time) }
        retryChains.values.removeAll { !valid(it, time) }
        completed.values.removeAll { !validClaim(it, time) }
    }

    private fun put(map: LinkedHashMap<String, LearningReceiptEntry>, row: LearningReceiptEntry) {
        map.remove(row.key)
        map[row.key] = row
        while (map.size > capacity.coerceIn(0, 128)) map.remove(map.keys.first())
    }

    private fun checkpoint(): Boolean {
        if (!claimsWritable) return false
        val disk = persistence ?: return true
        val saved = if (pending.isEmpty() && retryChains.isEmpty() && completed.isEmpty()) disk.clear()
            else disk.save(LearningReceiptSnapshot(pending = pending.values.toList(), retries = retryChains.values.toList(),
                completed = completed.values.toList()))
        if (!saved) {
            // Prefer missing attribution to a stale checkpoint that could be matched twice.
            pending.clear()
            retryChains.clear()
            // Do not destroy an older durable claim ledger just because the latest checkpoint failed.
            // Stop cost attribution until a new consent epoch rather than replay from a stale prefix.
            claimsWritable = false
        }
        return saved
    }

    @Synchronized fun pruneOnStartup() {
        if (!loaded) {
            loadAndPrune()
            checkpoint()
        }
    }

    @Synchronized fun generation(): Long = epoch

    @Synchronized fun isCurrent(generation: Long): Boolean = generation == epoch

    @Synchronized fun remember(key: String, summary: LearningSummary, generation: Long) {
        if (generation != epoch || summary.outcome != "proposal_ready" || summary.sanitized() == null) return
        loadAndPrune()
        put(pending, LearningReceiptEntry(digest("proposal", key), now(), receipt(summary)))
        checkpoint()
    }

    /** Same local unanswered message across explicit retries. Only a digest is checkpointed. */
    @Synchronized fun recordTurn(turnKey: String, proposalKey: String?, summary: LearningSummary, generation: Long): LearningSummary? =
        recordTurnObserved(turnKey, proposalKey, summary, generation).completed

    /** Mark completed turns at the same durable boundary as the draft or reply receipt.
     * A repeated terminal delivery must not recreate a consumed receipt. */
    @Synchronized fun recordTurnObserved(turnKey: String, proposalKey: String?, summary: LearningSummary,
        generation: Long): LearningTurnObservation {
        if (generation != epoch || summary.sanitized() == null) return LearningTurnObservation(false)
        loadAndPrune()
        val key = digest("turn", turnKey)
        if (key in completed || (!summary.retry && key in retryChains)) return LearningTurnObservation(false)
        val previous = retryChains.remove(key)?.summary.takeIf { summary.retry }
        val count = (previous?.taskExecutions ?: 0) + 1
        val priced = (previous?.pricedCalls ?: 0) + summary.pricedCalls
        val unknown = (previous?.unknownCostCalls ?: 0) + summary.unknownCostCalls
        val micros = (previous?.knownCostMicros ?: 0L) + summary.knownCostMicros
        val attempts = (previous?.attempts ?: 0) + summary.attempts
        val lookups = (previous?.lookups ?: 0) + summary.lookups
        val corrections = (previous?.corrections ?: 0) + summary.corrections
        val escalations = (previous?.escalations ?: 0) + summary.escalations
        val input = (previous?.inputTokens ?: 0) + summary.inputTokens
        val output = (previous?.outputTokens ?: 0) + summary.outputTokens
        val cacheWrite = (previous?.cacheWriteTokens ?: 0) + summary.cacheWriteTokens
        val cacheRead = (previous?.cacheReadTokens ?: 0) + summary.cacheReadTokens
        val withinBounds = count <= 32 && priced <= 32 && unknown <= 32 && micros <= 1_000_000_000L &&
            listOf(attempts, lookups, corrections, escalations).all { it <= 32 } &&
            listOf(input, output, cacheWrite, cacheRead).all { it <= 100_000_000L }
        val completePrefix = withinBounds && (!summary.retry || previous?.taskComplete == true)
        val active = if (!completePrefix || summary.activeMs == null) null
            else if (previous == null) summary.activeMs
            else previous.activeMs?.let { (it + summary.activeMs).takeIf { total -> total <= 3_600_000L } }
        val route = if (!completePrefix) "" else previous?.initialRouteReason ?: summary.initialRouteReason
        val firstText = if (active == null || route.isEmpty()) null
            else if (previous == null) summary.firstTextMs
            else previous.firstTextMs ?: summary.firstTextMs?.let { previous.activeMs!! + it }
        val combined = receipt(summary.copy(
            attempts = if (withinBounds) attempts else summary.attempts,
            lookups = if (withinBounds) lookups else summary.lookups,
            corrections = if (withinBounds) corrections else summary.corrections,
            escalations = if (withinBounds) escalations else summary.escalations,
            inputTokens = if (withinBounds) input else summary.inputTokens,
            outputTokens = if (withinBounds) output else summary.outputTokens,
            cacheWriteTokens = if (withinBounds) cacheWrite else summary.cacheWriteTokens,
            cacheReadTokens = if (withinBounds) cacheRead else summary.cacheReadTokens,
            photoCount = if (completePrefix && (previous == null || previous.photoCount == summary.photoCount)) summary.photoCount else null,
            initialRouteReason = route, firstTextMs = firstText, activeMs = active,
            taskExecutions = if (withinBounds) count else 1,
            taskComplete = withinBounds && (!summary.retry || previous?.taskComplete == true),
            pricedCalls = if (withinBounds) priced else summary.pricedCalls,
            unknownCostCalls = if (withinBounds) unknown else summary.unknownCostCalls,
            knownCostMicros = if (withinBounds) micros else summary.knownCostMicros,
            modelVersion = if (previous != null && previous.modelVersion != summary.modelVersion) "mixed" else summary.modelVersion,
            promptVersion = if (previous != null && previous.promptVersion != summary.promptVersion) "" else summary.promptVersion,
            tier = if (previous != null && previous.tier != summary.tier) "" else summary.tier,
        ))
        var superseded: LearningSummary? = null
        when (summary.outcome) {
            "proposal_ready", "reply_ready" -> {
                putClaim(LearningCompletionClaim(key, now()))
                if (summary.outcome == "proposal_ready" && proposalKey != null) {
                    val proposal = digest("proposal", proposalKey)
                    val prior = pending[proposal]?.summary
                    // Only the current My Foods draft slot has explicit replacement semantics.
                    if (combined.skill == "my_food_draft" && prior?.skill == "my_food_draft")
                        superseded = learningReviewSummary("superseded", null, null, false, prior)
                    put(pending, LearningReceiptEntry(proposal, now(), combined))
                }
            }
            else -> put(retryChains, LearningReceiptEntry(key, now(), combined))
        }
        val saved = checkpoint()
        return LearningTurnObservation(true,
            completed = if (saved && summary.outcome == "reply_ready") combined.copy(outcome = "reply_ready") else null,
            superseded = superseded.takeIf { saved })
    }

    /** A separate local claim for one actually observed action transition. */
    @Synchronized fun claimAction(actionKey: String, generation: Long): Boolean {
        if (generation != epoch) return false
        loadAndPrune()
        val key = digest("action", actionKey)
        if (key in completed || capacity <= 0) return false
        putClaim(LearningCompletionClaim(key, now()))
        return checkpoint()
    }

    @Synchronized fun take(key: String): LearningSummary? {
        loadAndPrune()
        val found = pending.remove(digest("proposal", key))?.summary
        // Claim durably before returning the costs; a restart cannot count them again.
        return if (checkpoint()) found else null
    }

    @Synchronized fun clear(): Boolean {
        pending.clear()
        retryChains.clear()
        completed.clear()
        loaded = true
        epoch++
        val cleared = persistence?.clear() ?: true
        claimsWritable = cleared
        return cleared
    }

    companion object {
        private val DIGEST = Regex("[0-9a-f]{64}")
        internal const val MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000
    }
}

internal fun learningReviewSummary(outcome: String, promptVersion: String?, model: String?,
    syncPending: Boolean, matched: LearningSummary?, editBucket: String = ""): LearningSummary {
    val receipt = matched?.takeIf { outcome in setOf("confirmed", "discarded", "superseded") }
    return LearningSummary(skill = receipt?.skill ?: "food_proposal", outcome = outcome,
        promptVersion = receipt?.promptVersion ?: promptVersion.orEmpty(),
        tier = receipt?.tier.orEmpty(),
        modelVersion = receipt?.modelVersion ?: LearningSummary.model(model),
        knownCostMicros = receipt?.knownCostMicros ?: 0,
        pricedCalls = receipt?.pricedCalls ?: 0,
        unknownCostCalls = receipt?.unknownCostCalls ?: 0,
        attempts = receipt?.attempts ?: 0, lookups = receipt?.lookups ?: 0,
        corrections = receipt?.corrections ?: 0, escalations = receipt?.escalations ?: 0,
        inputTokens = receipt?.inputTokens ?: 0, outputTokens = receipt?.outputTokens ?: 0,
        cacheWriteTokens = receipt?.cacheWriteTokens ?: 0, cacheReadTokens = receipt?.cacheReadTokens ?: 0,
        initialRouteReason = receipt?.initialRouteReason.orEmpty(), firstTextMs = receipt?.firstTextMs,
        photoCount = receipt?.photoCount, activeMs = receipt?.activeMs, editBucket = editBucket,
        syncPending = syncPending, costMatched = receipt != null,
        taskExecutions = receipt?.taskExecutions ?: 0, taskComplete = receipt?.taskComplete ?: false)
}

/** OB-L2: one current AI draft receipt per temporary My Foods session; never uploaded. */
internal fun myFoodLearningKey(sessionId: String): String = "my-food-draft:$sessionId"

internal fun myFoodTurnLearningKey(turnId: String): String = "my-food-turn:$turnId"

/** OB-L2: only a coarse relative edit category leaves the device. Zero baseline changes are unknown. */
internal fun calorieEditBucket(before: Double, after: Double): String {
    if (!before.isFinite() || !after.isFinite() || before < 0 || after < 0) return ""
    if (before == after) return "0"
    if (before == 0.0) return ""
    val percent = kotlin.math.abs(after - before) / before * 100
    return when {
        percent < 10 -> "<10%"
        percent <= 30 -> "10-30%"
        else -> ">30%"
    }
}

/** OB-L2: compare the final review with its displayed draft, never with an older saved food.
 * A changed reference is not a comparable calorie edit. Null means no product-value edit. */
internal fun myFoodReviewEditBucket(
    draft: com.piyushdoorwar.ahaarly.core.model.MyFood,
    reviewed: com.piyushdoorwar.ahaarly.core.model.MyFood,
): String? {
    if (reviewed.sameProductValues(draft)) return null
    if (draft.portion == null || draft.portion <= 0 || draft.unit.isNullOrBlank() ||
        draft.portion != reviewed.portion || draft.unit != reviewed.unit) return ""
    val before = draft.nutrients["kcal"] ?: return ""
    val after = reviewed.nutrients["kcal"] ?: return ""
    return calorieEditBucket(before, after)
}

/** An edit is a separate non-cost observation, only after a matched AI draft commits. */
internal fun myFoodReviewEditSummary(matched: LearningSummary?, bucket: String?): LearningSummary? {
    if (matched?.skill != "my_food_draft" || bucket == null) return null
    return LearningSummary(skill = matched.skill, outcome = "user_edited",
        promptVersion = matched.promptVersion, modelVersion = matched.modelVersion,
        editBucket = bucket).sanitized()
}
