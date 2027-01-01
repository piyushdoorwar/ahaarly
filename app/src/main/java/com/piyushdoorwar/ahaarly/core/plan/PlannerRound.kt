package com.piyushdoorwar.ahaarly.core.plan

import com.piyushdoorwar.ahaarly.core.chat.MealPlanning
import com.piyushdoorwar.ahaarly.core.chat.SkillValidation
import com.piyushdoorwar.ahaarly.core.model.FoodPreferences
import java.time.LocalDate
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/** One answer of the planner request; [blocks] are its content blocks as received. */
internal data class PlannerReply(val blocks: JsonArray, val stopReason: String? = null) {
    private fun type(block: JsonObject) = (block["type"] as? JsonPrimitive)?.contentOrNull
    val text: String get() = blocks.map { it.jsonObject }.filter { type(it) == "text" }
        .joinToString(" ") { (it["text"] as? JsonPrimitive)?.contentOrNull.orEmpty() }.trim()
    val calls: List<JsonObject> get() = blocks.map { it.jsonObject }.filter { type(it) == "tool_use" }
    val change: JsonObject? get() = calls.firstOrNull { (it["name"] as? JsonPrimitive)?.contentOrNull == MealPlanning.PLAN_TOOL }
}

internal data class PlannerContext(
    val plan: FixedMealPlan,
    val chosen: List<String>,
    val today: LocalDate,
    val preferences: FoodPreferences,
    val targets: DayTargets,
    val logged: LoggedToday = LoggedToday(),
    /** MP-85: meals Logged or Review pending today, which a fix never changes. */
    val locked: Set<String> = emptySet(),
)

internal sealed interface PlannerOutcome {
    /** The plan to keep. [changed] are the slots that take the Updated mark, [skipped] the meals to offer buttons for. */
    data class Applied(val plan: FixedMealPlan, val changed: Set<String>, val text: String, val skipped: List<String>) : PlannerOutcome
    /** A question, or a sentence with no plan. */
    data class Said(val text: String) : PlannerOutcome
    /** No plan passed the hard rules; [reason] is null when the input could not be read. */
    data class Rejected(val reason: String?, val overLimit: List<String> = emptyList()) : PlannerOutcome {
        /** MP-84a: what the planner chat says. */
        val message: String get() = when {
            overLimit.isNotEmpty() -> "Too many items for " + overLimit.joinToString(" and ") { MealSlots.label(it).lowercase() } +
                " in that plan. Try asking for a simpler meal."
            reason != null -> "That plan didn't fit your profile: $reason. Try asking differently."
            else -> "Couldn't apply that plan. Try asking again."
        }
    }
    data class NoReply(val stopReason: String?) : PlannerOutcome
}

/** MP-84: ask once, and send one fix when the plan breaks a target or a hard rule. Never a second fix. */
internal object PlannerRound {
    private val json = Json { ignoreUnknownKeys = true }

    private data class Attempt(
        val change: PlannerChange?, val plan: FixedMealPlan?, val check: TargetCheck?, val reasons: List<String>,
    )

    private fun attempt(change: PlannerChange?, context: PlannerContext): Attempt {
        if (change == null) return Attempt(null, null, null, emptyList())
        return when (val applied = FixedMealPlanning.apply(change, context.plan, context.chosen, context.today,
            context.preferences, context.targets.calories, context.targets.sex)) {
            is SkillValidation.Invalid -> Attempt(change, null, null, applied.errors.map { it.reason }.distinct())
            is SkillValidation.Valid -> Attempt(change, applied.payload, PlanTargets.check(applied.payload, context.chosen,
                applied.payload.skippedFor(context.today.toString()), context.logged, context.targets), emptyList())
        }
    }

    private fun overLimit(change: PlannerChange?) =
        change?.meals.orEmpty().filter { it.items.size > MealPlanning.MAX_ITEMS }

    private fun parse(call: JsonObject, context: PlannerContext): PlannerChange? =
        (FixedMealPlanning.parse((call["input"] ?: JsonObject(emptyMap())).toString()) as? SkillValidation.Valid)?.payload
            ?.let { FixedMealPlanning.agreed(it, context.chosen) }

    /** [ask] sends the first request when [followUp] is empty, else the fix request after the first answer. */
    suspend fun run(context: PlannerContext, ask: suspend (followUp: List<String>) -> PlannerReply): PlannerOutcome {
        val reply = ask(emptyList())
        val call = reply.change
            ?: return if (reply.text.isEmpty()) PlannerOutcome.NoReply(reply.stopReason) else PlannerOutcome.Said(reply.text)
        val first = attempt(parse(call, context), context)
        val offTarget = first.change?.askedOffTarget == true
        val misses = first.check?.takeUnless { offTarget || it.passes }
        if (first.plan != null && misses == null) return applied(first, reply.text, context)
        var failure: Exception? = null
        val second = try {
            ask(followUp(reply, reasons(first, context), context))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failure = e
            null
        }
        val fix = second?.change?.let { parse(it, context) }
        val fixed = attempt(fix?.let { combined(first.change, it, context) }, context)
        if (fixed.plan == null) {
            if (first.plan != null) return applied(first, second?.text?.takeIf { it.isNotEmpty() } ?: reply.text, context)
            failure?.let { throw it }
            val unresolved = if (fixed.change != null) fixed else first
            return PlannerOutcome.Rejected(unresolved.reasons.firstOrNull() ?: first.reasons.firstOrNull(),
                overLimit(unresolved.change).map { it.slot })
        }
        // Both pass the hard rules: more targets met, then calories nearer the band, then the fixed one.
        val keepFirst = first.plan != null && !offTarget && better(first.check, fixed.check)
        return if (keepFirst) applied(first, reply.text, context)
        else applied(fixed, second?.text?.takeIf { it.isNotEmpty() } ?: reply.text, context)
    }

    private fun better(first: TargetCheck?, fixed: TargetCheck?): Boolean {
        val a = first?.met ?: 0
        val b = fixed?.met ?: 0
        if (a != b) return a > b
        return (first?.calories?.distance ?: Long.MAX_VALUE) < (fixed?.calories?.distance ?: Long.MAX_VALUE)
    }

    private fun applied(attempt: Attempt, text: String, context: PlannerContext): PlannerOutcome.Applied {
        val change = requireNotNull(attempt.change)
        // MP-80: a skipped meal takes the Updated mark only when it had items.
        val changed = change.meals.map { it.slot }.filterNot { it in change.skippedMeals && context.plan.meal(it) == null }
        return PlannerOutcome.Applied(requireNotNull(attempt.plan), changed.toSet(), text, change.skippedMeals)
    }

    /**
     * MP-85: the fix may change only the meals Claude changed for this message, plus the snack, and never a meal that is
     * logged, pending or skipped. Slots it leaves out keep what the first answer sent, as one change.
     */
    private fun combined(first: PlannerChange?, fix: PlannerChange, context: PlannerContext): PlannerChange {
        // MP-85: a first answer that could not be read names no meals, but a locked meal stays locked.
        if (first == null) return fix.copy(meals = fix.meals.filterNot { it.slot in context.locked })
        val open = (first.meals.map { it.slot } + "snack").filter {
            it in context.chosen && it !in context.locked && it !in first.skippedMeals
        }.toSet()
        val meals = LinkedHashMap(first.meals.associateBy { it.slot })
        fix.meals.filter { it.slot in open }.forEach { meals[it.slot] = it }
        return first.copy(meals = meals.values.toList(), note = fix.note)
    }

    private fun reasons(first: Attempt, context: PlannerContext): List<String> {
        if (first.change == null) return listOf("provide meals, note, skipped_meals and asked_off_target with the documented types")
        if (first.plan == null) return overLimit(first.change).map {
            // MP-84a: name the meal, and let it drop the "keep the items" rule below.
            "${it.slot} has ${it.items.size} items and a meal can have at most ${MealPlanning.MAX_ITEMS}; send " +
                "${it.slot} again with ${MealPlanning.MAX_ITEMS} or fewer, combining or dropping items"
        } + first.reasons.filterNot { overLimit(first.change).isNotEmpty() && it == "provide 1 to 6 items" }
        // MP-10b: the targets are part of planning, so the fix names them.
        fun line(name: String, unit: String, line: TargetLine?): String? = line?.takeUnless { it.passes }?.let {
            "$name for the day is ${it.total} $unit; it should be from ${it.least} to ${it.most} $unit"
        }
        return listOfNotNull(line("Calories", "kcal", first.check?.calories),
            line("Protein", "g", first.check?.protein))
    }

    /** The first answer and its tool result, as the API's messages. */
    private fun followUp(reply: PlannerReply, reasons: List<String>, context: PlannerContext): List<String> {
        val kept = context.locked.filter { it in context.chosen }
        val content = "The table was not updated yet: " + reasons.joinToString("; ") + ". Call propose_meal_plan once with " +
            "only the slots to change; slots you leave out keep what you just sent. Change only the meals you changed and the " +
            "snack: add to or trim the snack first, then one other meal, keeping the items already there, in believable " +
            "household portions, with no meal over ${MealPlanning.MAX_ITEMS} items. Never relax an allergy, diet or avoided-food rule, and add no sweets." +
            (if (kept.isEmpty()) "" else " Do not change: ${kept.joinToString()}.") +
            " If the targets still cannot be reached, say why in one short sentence."
        val results = JsonArray(reply.calls.map { call ->
            buildJsonObject {
                put("type", "tool_result")
                put("tool_use_id", call["id"] ?: JsonPrimitive(""))
                put("is_error", true)
                put("content", content)
            }
        })
        return listOf(
            buildJsonObject { put("role", "assistant"); put("content", reply.blocks) }.toString(),
            buildJsonObject { put("role", "user"); put("content", results) }.toString(),
        )
    }
}
