package com.piyushdoorwar.ahaarly.core.allergen

import com.piyushdoorwar.ahaarly.core.model.FoodPreferences
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.MyFoodSource
import com.piyushdoorwar.ahaarly.core.model.PreferenceCatalog
import java.text.Normalizer

/** AW-03, AW-05: what is known about one food. Brand, aliases, notes and chat text are never passed in. */
data class AllergenFood(
    val name: String,
    /** The names of its listed items, when it has any. */
    val itemNames: List<String> = emptyList(),
    /** Every ingredient text for this food: stored, catalog, label read, or photo OCR blocks. */
    val ingredients: List<String> = emptyList(),
    /** AW-04: barcode, catalog, label read, web search, or both a brand and a pack size. */
    val packaged: Boolean = false,
)

/** AW-04: a saved, catalog or captured product is packaged when it has a barcode, a label or web source, or brand and size. */
val MyFood.isPackaged: Boolean get() = barcode != null || source == MyFoodSource.LABEL_PHOTO ||
    source == MyFoodSource.WEB_SEARCH || (!brand.isNullOrBlank() && !size.isNullOrBlank())

fun MyFood.asAllergenFood() = AllergenFood(name.orEmpty(), ingredients = listOfNotNull(ingredients), packaged = isPackaged)

/**
 * A pending review row as one listed item. A packaged row with no ingredient text carries "" (set when it is
 * made), so it reads as "not checked" rather than as a dish.
 */
fun allergenFood(name: String, brand: String?, size: String?, source: String, ingredients: String?) = AllergenFood(
    name, ingredients = listOfNotNull(ingredients),
    packaged = ingredients != null || source == "barcode" || (!brand.isNullOrBlank() && !size.isNullOrBlank()),
)

/** AW-17: a match line carries the warning icon; a note the info icon. */
data class AllergenLine(val text: String, val warning: Boolean) {
    /** AW-17: TalkBack's prefix; the caller adds the food's name. */
    val spokenPrefix: String get() = if (warning) "Allergy warning" else "Allergy note"
}

data class AllergenReport(
    val lines: List<AllergenLine> = emptyList(),
    /** AW-15: a dish with no match; the surface shows [AllergenCheck.DISH_NOTE] once. */
    val dishUnmatched: Boolean = false,
) {
    val warns: Boolean get() = lines.any { it.warning }
}

/**
 * Spec 45: allergen warnings from fixed word lists, on the phone. Pure Kotlin. Nothing here ever says or implies
 * that a food is safe or free of an allergen (AW-14). Only text goes in; no verdict is stored (AW-13).
 */
object AllergenCheck {
    const val DISH_NOTE = "Dishes and typed foods are checked for allergies by name only, not by ingredients."
    /** AW-10a: never "contains"; only the name was read. */
    const val WHEAT_BREAD = "Usually made with wheat. Check."
    const val NONE_FOUND = "None of your allergies found in the ingredients we read. Check the pack."
    const val NOT_CHECKED = "Allergens not checked. Check the pack."
    const val PARTLY_CHECKED = "Ingredients not fully checked. Check the pack."
    const val OTHER_NOT_CHECKED = "Allergens not checked for your Other allergy. Describe it in Food preferences."
    const val UNKNOWN_NOT_CHECKED = "Allergens not checked for your Other allergy."
    const val OTHER_HELPER = "Ahaarly looks for these exact words only."
    const val PREFERENCES_TEXT = "Warnings can miss things. Check the pack."

    /** AW-16: null when no row warns. */
    fun summary(itemsWarned: Int): String? = when {
        itemsWarned <= 0 -> null
        itemsWarned == 1 -> "1 item may have one of your allergies"
        else -> "$itemsWarned items may have your allergies"
    }

    private const val OTHER = "other"
    private const val MAX_TERMS = 10
    private const val SHOWN_WORDS = 3

    /** AW-11: the free text's terms. */
    fun otherTerms(text: String): List<String> = text.split(Regex("[,;&]|\\band\\b", RegexOption.IGNORE_CASE))
        .map(String::trim).filter { it.length >= 3 }.distinctBy { it.lowercase() }.take(MAX_TERMS)

    fun check(preferences: FoodPreferences, food: AllergenFood): AllergenReport =
        check(preferences.allergies, preferences.otherAllergy, food)

    fun check(allergies: Set<String>, other: String, food: AllergenFood): AllergenReport {
        if (allergies.isEmpty()) return AllergenReport()
        val targets = mutableListOf<Target>()
        PreferenceCatalog.allergies.keys.filter { it in allergies && it != OTHER }.forEach { id ->
            val list = AllergenWords.byAllergy[id] ?: return@forEach
            targets += Target(id, PreferenceCatalog.allergies.getValue(id).lowercase(), list)
        }
        val terms = if (OTHER in allergies) otherTerms(other) else emptyList()
        terms.forEach { targets += Target("$OTHER:$it", it.lowercase(), AllergenList(listOf(it))) }
        val unusableOther = OTHER in allergies && terms.isEmpty()
        val unknown = allergies.any { it != OTHER && it !in AllergenWords.byAllergy }

        val texts = food.ingredients.map(String::trim).filter(String::isNotEmpty).distinct().map(::parse)
        val names = (listOf(food.name) + food.itemNames).filter(String::isNotBlank).distinct().map(::parse)
        // AW-15: a dish with typed ingredients is treated as packaged.
        val packaged = food.packaged || texts.isNotEmpty()
        val lines = targets.mapNotNull { target ->
            line(target, texts, names) ?: WHEAT_BREAD.takeIf { target.id == "gluten" && !packaged && names.any(::wheatBread) }
        }
        val checked = texts.any { it.hasList && it.readable } && texts.none { it.translated }
        val notes = mutableListOf<String>()
        var dishUnmatched = false
        when {
            !packaged -> if (lines.isEmpty()) dishUnmatched = true
            lines.isNotEmpty() -> if (!checked) notes += PARTLY_CHECKED
            !checked -> notes += NOT_CHECKED
            unusableOther -> notes += OTHER_NOT_CHECKED
            unknown -> notes += UNKNOWN_NOT_CHECKED
            else -> notes += NONE_FOUND
        }
        return AllergenReport(lines.map { AllergenLine(it, true) } + notes.map { AllergenLine(it, false) }, dishUnmatched)
    }

    private class Target(val id: String, val label: String, val list: AllergenList)

    /** Where a list word was found; the order is the strength (AW-03). */
    private enum class Kind { LIST, STATEMENT, MAY, NAME }

    private data class Match(val kind: Kind, val written: String, val generic: Boolean)

    private fun line(target: Target, texts: List<Parsed>, names: List<Parsed>): String? {
        val inText = texts.flatMap { matches(target, it, name = false) + wrapped(target, it) }
        val contains = inText.filter { it.kind == Kind.LIST || it.kind == Kind.STATEMENT }
        val a = target.label
        if (contains.isNotEmpty()) {
            val specific = contains.filterNot { it.generic }
            if (specific.isEmpty()) return "Contains nuts. ${a.replaceFirstChar(Char::uppercase)} is one of your allergies; check which nut."
            val listed = specific.filter { it.kind == Kind.LIST }
            return if (listed.isNotEmpty()) "Contains $a, one of your allergies (ingredients: ${words(listed)})"
            else "Contains $a, one of your allergies (the pack says Contains: ${words(specific)})"
        }
        val may = inText.filter { it.kind == Kind.MAY }
        if (may.isNotEmpty()) return "The pack says it may contain ${words(may)}. ${a.replaceFirstChar(Char::uppercase)} is one of your allergies."
        val named = names.flatMap { matches(target, it, name = true) }
        if (named.isNotEmpty()) return "Looks like $a, one of your allergies (name: ${words(named)})"
        return null
    }

    /** AW-10a: foods named side by side are read one by one, so "2 rotis and rice" is a roti and "rice roti" is not. */
    private fun wheatBread(name: Parsed): Boolean = name.sentences.any { sentence ->
        val parts = mutableListOf(mutableListOf<Token>())
        sentence.forEachIndexed { i, token ->
            val joined = i > 0 && name.original.substring(sentence[i - 1].end, token.start).any { it in "&+" }
            if (token.word in AllergenWords.foodJoiners) parts += mutableListOf<Token>()
            else {
                if (token.phraseBreakBefore || joined) parts += mutableListOf<Token>()
                parts.last() += token
            }
        }
        parts.any { part -> AllergenWords.wheatBreads.any { find(part, it) >= 0 } && AllergenWords.otherGrains.none { find(part, it) >= 0 } }
    }

    /** MP-21a: the name gives the grain of every bread the portion counts, and nothing else matches. */
    fun grainCovers(name: String, portion: String): Boolean {
        val named = parse(name)
        val breads = { text: Parsed -> AllergenWords.wheatBreads.filter { bread -> text.sentences.any { find(it, bread) >= 0 } } }
        val inName = breads(named)
        return inName.isNotEmpty() && !wheatBread(named) && inName.containsAll(breads(parse(portion))) &&
            !check(setOf("gluten"), "", AllergenFood(name, listOf(portion))).lines
                .any { it.warning && it.text != WHEAT_BREAD }
    }

    /** AW-07: a listed phrase split over two lines, such as "sulphur\ndioxide". Only ever adds a match. */
    private fun wrapped(target: Target, text: Parsed): List<Match> = if ('\n' !in text.original) emptyList()
        else matches(target, parse(text.original.replace('\n', ' ')), name = false).filter { match ->
            ' ' in match.written && match.written !in text.original
        }

    private fun words(matches: List<Match>): String {
        val distinct = matches.map { it.written }.distinctBy { it.lowercase() }
        val shown = distinct.take(SHOWN_WORDS).joinToString(", ")
        return if (distinct.size > SHOWN_WORDS) "$shown and ${distinct.size - SHOWN_WORDS} more" else shown
    }

    // ---- reading text ----

    /** One word: folded for matching, with its place in the original for quoting. */
    private data class Token(val word: String, val start: Int, val end: Int, val phraseBreakBefore: Boolean)

    private class Parsed(val original: String, val sentences: List<List<Token>>, val hasList: Boolean, val readable: Boolean,
        val translated: Boolean)

    private val WORD = Regex("""[\p{L}\p{M}\p{N}]+""")
    private val LATIN_ACCENTS = Regex("[\u0300-\u036f]")

    /** AW-07: Latin accents go; Devanagari vowel signs and marks stay. */
    private fun fold(word: String): String =
        Normalizer.normalize(word.lowercase(), Normalizer.Form.NFD).replace(LATIN_ACCENTS, "")
            .let { Normalizer.normalize(it, Normalizer.Form.NFC) }

    private fun tokens(text: String): List<List<Token>> {
        val sentences = mutableListOf<MutableList<Token>>(mutableListOf())
        var last = 0
        WORD.findAll(text).forEach { found ->
            val gap = text.substring(last, found.range.first)
            // A full stop, semicolon or new line ends a sentence; a decimal point does not.
            val decimal = gap == "." && last > 0 && text[last - 1].isDigit() && found.value.first().isDigit()
            if (!decimal && gap.any { it in ".;\n!?\u0964" } && sentences.last().isNotEmpty()) sentences += mutableListOf<Token>()
            // A phrase such as "coconut milk" does not reach across a comma or bracket.
            val broken = gap.any { it in ",()[]{}:/|" }
            sentences.last() += Token(fold(found.value), found.range.first, found.range.last + 1, broken)
            last = found.range.last + 1
        }
        return sentences.filter { it.isNotEmpty() }
    }

    private fun parse(text: String): Parsed {
        val sentences = tokens(text)
        // AW-06: a "Contains" statement or precaution alone is not a list. One that follows list items is.
        val hasList = sentences.any { sentence ->
            val qualifier = listOf(precautionStart(sentence), negationStart(sentence)).filter { it >= 0 }.minOrNull()
            !startsStatement(sentence) && (qualifier == null || sentence.take(qualifier + 1).any { it.phraseBreakBefore })
        }
        return Parsed(text, sentences, hasList, readable(text), TRANSLATED.containsMatchIn(text))
    }

    /** AW-06 */
    private fun readable(text: String): Boolean {
        var depth = 0
        for (c in text) {
            if (c == '(' || c == '[') depth++
            if (c == ')' || c == ']') depth--
            if (depth < 0) return false
        }
        val end = text.trim().trimEnd('.').trim().lowercase()
        if (depth != 0 || end.endsWith(",") || end.endsWith(" and") || end == "and") return false
        val letters = text.filter(Char::isLetter)
        val foreign = letters.count {
            val script = Character.UnicodeScript.of(it.code)
            script != Character.UnicodeScript.LATIN && script != Character.UnicodeScript.DEVANAGARI
        }
        return foreign * 5 <= letters.length && !vietnamese(text)
    }

    /** AW-06: the line CL-27 puts above a translated list. Nobody has checked the translation. */
    private val TRANSLATED = Regex("""^\s*translated\s+from\b""", setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE))

    /** AW-06: Vietnamese is written in Latin letters, but the word lists do not hold its words. */
    private fun vietnamese(text: String): Boolean = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFC)
        .count { it in "ăĂđĐơƠưƯ" || it in '\u1EA0'..'\u1EF9' } >= 3

    private fun phraseAt(sentence: List<Token>, at: Int, phrase: List<String>): Boolean {
        if (at < 0 || at + phrase.size > sentence.size) return false
        return phrase.indices.all { i ->
            val token = sentence[at + i]
            if (i > 0 && token.phraseBreakBefore) false
            else if (i == phrase.lastIndex) sameWord(token.word, phrase[i])
            else token.word == phrase[i]
        }
    }

    /** AW-07: simple English plurals. */
    private fun sameWord(written: String, listed: String): Boolean = written == listed || written == listed + "s" ||
        (written == listed + "es" && (listed.endsWith("s") || listed.endsWith("x") || listed.endsWith("o") ||
            listed.endsWith("ch") || listed.endsWith("sh")))

    private fun phrase(text: String): List<String> = WORD.findAll(text).map { fold(it.value) }.toList()

    private fun find(sentence: List<Token>, text: String): Int {
        val words = phrase(text)
        return sentence.indices.firstOrNull { phraseAt(sentence, it, words) } ?: -1
    }

    private val PRECAUTIONS = listOf(
        "may contain", "may also contain", "may have traces of", "traces of", "not suitable for", "not free from",
        "on a line", "shared equipment",
    )
    private val FACILITIES = listOf("facility", "factory", "plant", "unit", "premises")
    private val FACILITY_VERBS = listOf("processes", "processed", "handles", "uses")

    /** AW-08: where the precaution starts in the sentence, or -1. */
    private fun precautionStart(sentence: List<Token>): Int {
        val starts = PRECAUTIONS.map { find(sentence, it) }.filter { it >= 0 }.toMutableList()
        sentence.indices.forEach { i ->
            val facility = sentence[i].word in FACILITIES && (maxOf(0, i - 3) until i).any { sentence[it].word == "in" }
            if (facility && sentence.drop(i + 1).any { it.word in FACILITY_VERBS }) starts += i
        }
        return starts.minOrNull() ?: -1
    }

    private val SENTENCE_NEGATIONS = listOf("free from", "does not contain", "contains no")

    private fun negationStart(sentence: List<Token>): Int = SENTENCE_NEGATIONS.map { find(sentence, it) }
        .filter { at -> at >= 0 && !(at > 0 && sentence[at - 1].word == "not") }.minOrNull() ?: -1

    /** "Contains: ..." or "Allergen information: contains ...". */
    private fun startsStatement(sentence: List<Token>): Boolean {
        if (sentence.first().word in setOf("allergen", "allergens", "allergy")) return true
        val at = sentence.indexOfFirst { it.word == "contains" }
        if (at < 0 || sentence.getOrNull(at + 1)?.word == "no") return false
        val before = sentence.take(at).map { it.word }
        return before.all { it in setOf("allergen", "allergens", "allergy", "information", "advice", "info", "also") }
    }

    private val SULPHITE_CODES = (220..228).map(Int::toString)
    private val BRACKETED = Regex("""(?:preservative|antioxidant|improver|conditioner|treatment agent)s?\s*[(\[]([^)\]]*)""",
        RegexOption.IGNORE_CASE)

    private fun matches(target: Target, text: Parsed, name: Boolean): List<Match> {
        val words = target.list.words.map(::phrase).filter { it.isNotEmpty() }.sortedByDescending { it.size }
        val ignored = target.list.ignored.map(::phrase).sortedByDescending { it.size }
        val generic = if (target.id == "peanuts" || target.id == "tree_nuts")
            AllergenWords.genericNut.map(::phrase) else emptyList()
        val bracketed = if (target.id == "sulphites") BRACKETED.findAll(text.original).map { it.groups[1]!!.range }.toList()
            else emptyList()
        return text.sentences.flatMap { sentence ->
            val precaution = if (name) -1 else precautionStart(sentence)
            val negatedFrom = negationStart(sentence)
            val statement = !name && startsStatement(sentence)
            // Each position is taken by the longest phrase there, ignored ones first (AW-10).
            val found = mutableListOf<Pair<IntRange, Boolean>>()
            var i = 0
            while (i < sentence.size) {
                val skip = ignored.firstOrNull { phraseAt(sentence, i, it) }
                if (skip != null) { i += skip.size; continue }
                var size = 0
                var isGeneric = false
                words.firstOrNull { phraseAt(sentence, i, it) }?.let { size = it.size; isGeneric = it in generic }
                if (target.id == "sulphites") {
                    val word = sentence[i].word
                    val next = sentence.getOrNull(i + 1)?.word
                    when {
                        word in listOf("ins", "e") && next in SULPHITE_CODES -> size = 2
                        word.removePrefix("ins").removePrefix("e").let { it != word && it in SULPHITE_CODES } -> size = 1
                        word in SULPHITE_CODES && bracketed.any { sentence[i].start in it } -> size = 1
                    }
                }
                if (size > 0) { found += (i until i + size) to isGeneric; i += size } else i++
            }
            val negated = negatedByNo(sentence, found.map { it.first })
            found.filterIndexed { index, (range, _) ->
                index !in negated && !(negatedFrom >= 0 && range.first > negatedFrom) &&
                    // "X free" hides X only.
                    sentence.getOrNull(range.last + 1)?.let { it.word == "free" && !it.phraseBreakBefore &&
                        sentence.getOrNull(range.last + 2)?.word != "from" } != true
            }.map { (range, isGeneric) ->
                val kind = when {
                    name -> Kind.NAME
                    precaution >= 0 && range.first >= precaution -> Kind.MAY
                    statement -> Kind.STATEMENT
                    else -> Kind.LIST
                }
                Match(kind, text.original.substring(sentence[range.first].start, sentence[range.last].end), isGeneric)
            }
        }
    }

    /** AW-09: "no", "no added" and "without" hide the next list word, and others joined to it by "or" or "and". */
    private fun negatedByNo(sentence: List<Token>, found: List<IntRange>): Set<Int> {
        val negated = mutableSetOf<Int>()
        sentence.forEachIndexed { i, token ->
            val next = when {
                token.word == "no" && sentence.getOrNull(i + 1)?.word == "added" -> i + 2
                token.word == "no" || token.word == "without" -> i + 1
                else -> return@forEachIndexed
            }
            var index = found.indexOfFirst { it.first == next }
            while (index >= 0) {
                negated += index
                val after = found[index].last + 1
                val joined = sentence.getOrNull(after)?.word.let { it == "or" || it == "and" }
                index = if (joined) found.indexOfFirst { it.first == after + 1 } else -1
            }
        }
        return negated
    }
}
