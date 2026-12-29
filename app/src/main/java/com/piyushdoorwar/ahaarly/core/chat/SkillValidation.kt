package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import com.piyushdoorwar.ahaarly.core.model.folded
import com.piyushdoorwar.ahaarly.core.proposal.DrinkProposal
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

@Serializable
data class SkillIssue(val code: String, val path: String, val reason: String) {
    fun readable(): String = "$path: $reason"
}

sealed interface SkillValidation<out T> {
    data class Valid<T>(val payload: T) : SkillValidation<T>
    data class Invalid(val errors: List<SkillIssue>) : SkillValidation<Nothing>
}

internal class SkillRejected(val issues: List<SkillIssue>) :
    IllegalArgumentException(issues.joinToString("; ") { it.readable() })

internal fun <T> SkillValidation<T>.requireValid(): T = when (this) {
    is SkillValidation.Valid -> payload
    is SkillValidation.Invalid -> throw SkillRejected(errors)
}

internal data class DrinkLink(val id: String, val hasDrink: Boolean = false, val edited: Boolean = false, val name: String? = null)

/** SK-66, DH-11: a small local list; a food named like this never gets an automatic drink row. */
internal object AlcoholWords {
    private val words = setOf("alcohol", "alcoholic", "beer", "beers", "wine", "wines", "rum", "vodka", "whisky", "whiskey",
        "brandy", "liqueur", "sake", "gin", "tequila", "sherry", "cider", "champagne", "prosecco", "cocktail", "cocktails",
        "mojito", "margarita", "scotch", "bourbon", "lager", "ale", "stout", "mead", "toddy", "feni", "arrack", "cognac")
    private val freeMarkers = listOf("non alcoholic", "nonalcoholic", "alcohol free", "alcoholfree", "zero alcohol", "0 0")

    fun named(text: String?): Boolean {
        val folded = " ${folded(text.orEmpty())} "
        if (freeMarkers.any { " $it " in folded }) return false
        return folded.trim().split(' ').any { it in words }
    }
}
internal data class ValidatedDrink(val volume: Double, val link: DrinkLink?)

/** SK-13: no I/O; the repository supplies current logged/proposed link facts. */
internal fun validateDrink(drink: DrinkProposal, index: Int, bottleMl: Double?,
    items: List<DrinkLink?>, existing: DrinkLink?): SkillValidation<ValidatedDrink> {
    val at = "drinks[$index]"
    val errors = mutableListOf<SkillIssue>()
    fun issue(code: String, field: String, reason: String) {
        errors += SkillIssue(code, if (field.isEmpty()) at else "$at.$field", reason)
    }
    val volume = drink.volume(bottleMl)
    if (drink.volume_ml != null && drink.my_bottle_fraction != null)
        issue("exclusive_volume", "", "send either volume_ml or my_bottle_fraction, not both")
    else if (drink.my_bottle_fraction != null) {
        if (!drink.plain_water || drink.my_bottle_fraction <= 0 || drink.my_bottle_fraction > 1 || !drink.my_bottle_fraction.isFinite())
            issue("invalid_fraction", "my_bottle_fraction", "only for plain water, above 0 and at most 1")
        else if (bottleMl == null)
            issue("missing_bottle_size", "my_bottle_fraction", "ask the user for the bottle capacity or the mL drunk")
        else if (volume == null)
            issue("invalid_volume", "my_bottle_fraction", "resolved volume must be above 0 and within a single drink")
    } else if (drink.volume_ml == null)
        issue("missing_volume", "volume_ml", "missing; give the consumed mL from the conversation or ask the user")
    else if (volume == null)
        issue("invalid_volume", "volume_ml", "must be above 0 and within a single drink")

    val link = when {
        drink.food_item_index != null && drink.existing_food_id != null -> {
            issue("exclusive_link", "", "send either food_item_index or existing_food_id, not both")
            null
        }
        drink.food_item_index != null -> items.getOrNull(drink.food_item_index).also {
            if (it == null) issue("unknown_food_index", "food_item_index", "the linked food entry was not found; check food_item_index or existing_food_id")
        }
        drink.existing_food_id != null -> existing?.takeIf { it.id == drink.existing_food_id }.also {
            if (it == null) issue("unknown_food_id", "existing_food_id", "the linked food entry was not found; check food_item_index or existing_food_id")
        }
        else -> null
    }
    if (link != null && AlcoholWords.named(link.name))
        issue("alcohol_drink", "", "alcohol does not count in hydration (DH-11)")
    if (link?.edited == true) issue("edited_food_link", "", "the edited entry keeps its linked drink; do not add a second one")
    if (link?.hasDrink == true) issue("duplicate_drink_link", "", "food already has a linked drink; do not propose it again")
    return if (errors.isEmpty()) SkillValidation.Valid(ValidatedDrink(requireNotNull(volume), link))
    else SkillValidation.Invalid(errors)
}

private val removalWord = Regex("\\b(remove|omit|clear|drop|delete|without|erase|unset)\\b")

/** SK-18, SK-46: a missing stored nutrient is not zero. Require user intent and an explanation. */
internal fun removedValueIssues(old: Map<String, Double>, proposed: Map<String, Double>,
    path: String, userText: String, explanation: String, saved: Boolean): List<SkillIssue> {
    val user = folded(userText)
    val reason = folded(explanation)
    return (old.keys - proposed.keys).sorted().mapNotNull { key ->
        val labels = listOfNotNull(NutrientCatalog[key]?.label, key,
            if (key == "fiber_g") "fibre" else null).map(::folded)
        fun mentions(text: String) = labels.any { " $it " in " $text " }
        if (removalWord.containsMatchIn(user) && mentions(user) && mentions(reason)) null
        else SkillIssue("removed_value", "$path.values.$key", if (saved)
            "removed; keep the saved value unless the user asked to remove it"
            else "removed; keep the logged value unless the user asked to remove it. Logged value: ${old.getValue(key)} ${NutrientCatalog[key]?.unit?.symbol.orEmpty()}")
    }
}

internal fun validateSavedUpdate(old: MyFood, draft: MyFood, userText: String,
    explanation: String, replacingUnsavedEstimateWithLabel: Boolean = false): SkillValidation<MyFood> {
    val independent = replacingUnsavedEstimateWithLabel &&
        old.source == com.piyushdoorwar.ahaarly.core.model.MyFoodSource.AI_ESTIMATE &&
        draft.source == com.piyushdoorwar.ahaarly.core.model.MyFoodSource.LABEL_PHOTO
    val errors = if (independent) mutableListOf() else
        removedValueIssues(old.nutrients, draft.nutrients, "draft_my_food", userText, explanation, saved = true).toMutableList()
    if ((draft.equivalent_amount == null) != (draft.equivalent_unit == null))
        errors += SkillIssue("incomplete_equivalent", "draft_my_food.equivalent_amount", "provide both equivalent amount and unit, or neither")
    if (errors.isNotEmpty()) return SkillValidation.Invalid(errors)
    fun explicitlyCleared(label: String): Boolean {
        val text = folded(userText)
        return removalWord.containsMatchIn(text) && " $label " in " $text " && " $label " in " ${folded(explanation)} "
    }
    return SkillValidation.Valid(draft.copy(
        // MF-19: the user's saved choice stays; Claude's classification only fills a Not set food.
        counts_in_hydration = old.counts_in_hydration ?: draft.counts_in_hydration,
        brand = draft.brand ?: old.brand.takeUnless { explicitlyCleared("brand") },
        size = draft.size ?: old.size.takeUnless { explicitlyCleared("size") },
        aliases = draft.aliases.ifEmpty { if (explicitlyCleared("aliases")) emptyList() else old.aliases },
        equivalent_amount = if (independent || draft.equivalent_amount != null || draft.equivalent_unit != null) draft.equivalent_amount
            else old.equivalent_amount.takeUnless { explicitlyCleared("equivalent") },
        equivalent_unit = if (independent || draft.equivalent_amount != null || draft.equivalent_unit != null) draft.equivalent_unit
            else old.equivalent_unit.takeUnless { explicitlyCleared("equivalent") },
    ))
}

internal fun validateTerminalCalls(calls: List<JsonObject>, allowed: Set<String>): SkillValidation<Unit> {
    fun JsonObject.value(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull
    val issues = buildList {
        if (calls.size > 1) add(SkillIssue("multiple_calls", "tool_use", "send one tool call in this reply"))
        calls.forEachIndexed { i, call ->
            if (call.value("name") !in allowed) add(SkillIssue("unknown_tool", "tool_use[$i].name", "use a supported tool"))
            if (call["input"] !is JsonObject) add(SkillIssue("invalid_input", "tool_use[$i].input", "provide a tool input object"))
        }
    }
    return if (issues.isEmpty()) SkillValidation.Valid(Unit) else SkillValidation.Invalid(issues)
}

/** SK-20: never turn an ambiguous deletion into a multi-entry action. */
internal fun validateDeleteTarget(matches: List<EntryTarget>, candidates: List<EntryTarget>,
    action: String = "delete_entry", kind: String = "entry"): SkillValidation<EntryTarget> {
    if (matches.size == 1) return SkillValidation.Valid(matches.single())
    val choices = (matches.ifEmpty { candidates }).take(12).joinToString("; ") { "${it.id}: ${it.label}" }
    return SkillValidation.Invalid(listOf(SkillIssue(if (matches.isEmpty()) "missing_target" else "ambiguous_target",
        "$action.entry_id", "ask which logged $kind with ask_choice" +
            if (choices.isEmpty()) "" else ". Candidates: $choices")))
}

/** SK-21: allowlisted routes only. */
internal val skillScreenLabels = mapOf(
    "dashboard" to "Dashboard", "food_log" to "Food log", "my_foods" to "My Foods",
    "barcode_scanner" to "barcode scanner", "drinks" to "Drinks", "settings" to "Settings", "profile" to "Profile",
)

internal fun validateScreen(screen: String?): SkillValidation<String> =
    skillScreenLabels[screen]?.let { SkillValidation.Valid(it) }
        ?: SkillValidation.Invalid(listOf(SkillIssue("unknown_screen", "open_screen.screen",
            "choose one of " + skillScreenLabels.keys.joinToString())))
