package com.piyushdoorwar.ahaarly.core.model

internal data class SavedFoodEvidence(val text: String, val selectedRefs: List<String> = emptyList())

/** SK-26: validate Claude's selection against the user turns without choosing a ref for it. */
internal fun savedFoodSelectionProblem(
    name: String, requestedRef: String?, library: List<FoodReference>, evidence: List<SavedFoodEvidence>,
): String? {
    val proposed = MyFoodMatcher.resolve(library, requestedRef)
    val key = foodWords(proposed?.food?.name ?: name)
    val candidates = library.filter {
        foodWords(it.food.name.orEmpty()) == key || (proposed == null && it.food.aliases.any { alias -> foodWords(alias) == key })
    }.sortedBy(FoodReference::id)
    if (candidates.size < 2) return null
    if (requestedRef == null && FRESH_ESTIMATE.containsMatchIn(foodWords(evidence.lastOrNull()?.text.orEmpty()))) return null

    val choice = identifiedVariant(candidates, library, evidence)
    if (choice != null) {
        return if (choice.id == proposed?.id) null else
            "use ${shortRef(choice, library)} for ${choice.food.label}; the user identified this saved food"
    }
    return "ambiguous; ask which saved food with ask_choice. Candidates: " + candidates.joinToString("; ") {
        "${shortRef(it, library)} | ${it.food.label} | saved per ${it.food.claudeServing}"
    }
}

/** Keep a relevant prior choice available after it leaves the replay window. */
internal fun rememberedSavedFoodContext(
    library: List<FoodReference>, earlier: List<SavedFoodEvidence>, recent: List<SavedFoodEvidence>,
): List<String> {
    val current = foodWords(recent.lastOrNull()?.text.orEmpty())
    if (earlier.isEmpty() || current.isBlank() || FRESH_ESTIMATE.containsMatchIn(current)) return emptyList()
    return library.groupBy { foodWords(it.food.name.orEmpty()) }.values.mapNotNull { candidates ->
        if (candidates.size < 2 || candidates.none { ref ->
                (listOfNotNull(ref.food.name) + ref.food.aliases).any { current.containsPhrase(foodWords(it)) }
            }) return@mapNotNull null
        if (identifiedVariant(candidates, library, recent) != null) return@mapNotNull null
        identifiedVariant(candidates, library, earlier + recent)?.let { choice ->
            "${shortRef(choice, library)} | ${choice.food.label} | saved per ${choice.food.claudeServing}"
        }
    }
}

private fun shortRef(ref: FoodReference, library: List<FoodReference>): String = MyFoodMatcher.ref(ref.id).takeIf {
    MyFoodMatcher.resolve(library, it)?.id == ref.id
} ?: ref.id

private fun identifiedVariant(
    candidates: List<FoodReference>, library: List<FoodReference>, evidence: List<SavedFoodEvidence>,
): FoodReference? {
    val names = candidates.flatMap { listOfNotNull(it.food.name) + it.food.aliases }.map(::foodWords).toSet()
    for ((index, turn) in evidence.asReversed().withIndex()) {
        val chosen = turn.selectedRefs.mapNotNull { MyFoodMatcher.resolve(library, it) }.distinct()
            .filter { it in candidates }
        if (chosen.isNotEmpty()) return chosen.singleOrNull()
        val text = foodWords(turn.text)
        val namesFood = names.any(text::containsPhrase)
        if (index > 0 && !namesFood) continue
        if (index == 0 && CHANGE_VARIANT.containsMatchIn(text)) return null
        val brands = matchingLabels(candidates, text, { it.brand }, String::containsPhrase)
        val sizes = matchingLabels(candidates, text, { it.size }, ::sizeMentioned)
        val aliases = candidates.filter { ref -> ref.food.aliases.any { text.containsPhrase(foodWords(it)) } }
        val matches = listOf(brands, sizes, aliases).filter(List<FoodReference>::isNotEmpty)
        if (matches.isEmpty()) continue
        val answeringAboutFood = index == 0 && text.split(' ').size <= 9 && evidence.getOrNull(evidence.lastIndex - 1)
            ?.let { prior -> names.any(foodWords(prior.text)::containsPhrase) } == true
        if (!namesFood && !shortVariantReply(text, candidates) && !answeringAboutFood) continue
        return candidates.singleOrNull { candidate -> matches.all { candidate in it } }
    }
    return null
}

private fun matchingLabels(
    candidates: List<FoodReference>, text: String, label: (MyFood) -> String?, mentions: (String, String) -> Boolean,
): List<FoodReference> {
    val labels = candidates.mapNotNull { ref -> label(ref.food)?.let { ref to foodWords(it) } }
        .filter { (_, word) -> mentions(text, word) }
    return labels.mapNotNull { (ref, word) ->
        val longer = labels.map { it.second }.distinct().filter { it.length > word.length && it.containsPhrase(word) }
        val remaining = longer.fold(" $text ") { rest, match -> rest.replace(" $match ", " ") }
        ref.takeIf { remaining.containsPhrase(word) }
    }
}

private fun shortVariantReply(text: String, candidates: List<FoodReference>): Boolean {
    val answer = text.removePrefix("the ").removeSuffix(" please").removeSuffix(" one")
    return candidates.any { ref -> listOfNotNull(ref.food.brand, ref.food.size).any { foodWords(it) == answer } }
}

/** An amount drunk can equal a product's pack size without identifying that pack. */
private fun sizeMentioned(text: String, size: String): Boolean {
    if (!text.containsPhrase(size)) return false
    if (!BARE_MEASURE.matches(size)) return true
    return text == size || text == "the $size" || PACK_LABELS.any { label ->
        text.containsPhrase("$label $size") || text.containsPhrase("$size $label")
    }
}

private fun String.containsPhrase(phrase: String): Boolean = phrase.isNotBlank() && " $phrase " in " $this "

private fun foodWords(text: String): String = folded(text.replace(NUMBER_WITH_UNIT, " "))

private val NUMBER_WITH_UNIT = Regex("(?<=\\d)(?=\\p{L})")
private val BARE_MEASURE = Regex("[0-9]+(?: [0-9]+)? (?:mg|g|kg|ml|l|oz|grams?|lit[er]{2}s?)")
private val PACK_LABELS = listOf("pack", "packet", "can", "bottle", "size", "one", "container", "version")
private val CHANGE_VARIANT = Regex("\\b(?:the other one|a different size|a different brand|switch brands|switch sizes)\\b")
private val FRESH_ESTIMATE = Regex("\\b(?:fresh estimate|estimate from scratch|estimate it from scratch|without my foods|do not use my foods|dont use my foods|don t use my foods)\\b")
