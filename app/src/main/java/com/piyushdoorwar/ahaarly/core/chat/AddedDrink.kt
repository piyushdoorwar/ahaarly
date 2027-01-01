package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.dashboard.validDrinkMl
import com.piyushdoorwar.ahaarly.core.model.folded
import kotlin.math.abs

/** A food of a proposal that is new (corrects nothing) or not, and has a linked drink row or not. */
internal data class ProposedFood(
    val name: String,
    val quantity: Double,
    val unit: String,
    /** DH-38: the saved food's Counts in hydration; null when Not set or not a saved food. */
    val counts: Boolean?,
    val newWithoutDrink: Boolean,
)

/** A drink row of the proposal that is not linked to a proposed food. */
internal data class UnlinkedDrink(val name: String, val plainWater: Boolean, val volumeMl: Double)

/** The linked drink to add for the food at [foodIndex]. */
internal data class MissingDrink(val foodIndex: Int, val volumeMl: Double, val plainWater: Boolean)

/** DH-35b: the drink rows the app adds to a Claude proposal that left them out. Anything unclear adds nothing. */
internal object AddedDrink {
    private val millilitre = setOf("ml", "mls", "millilitre", "millilitres", "milliliter", "milliliters")
    private val litre = setOf("l", "ls", "litre", "litres", "liter", "liters")
    private val drinkWords = setOf("water", "pani", "paani", "juice", "milk", "doodh", "buttermilk", "chaas", "chhaas",
        "lassi", "tea", "chai", "coffee", "espresso", "latte", "cappuccino", "frappe", "soda", "cola", "coke", "pepsi",
        "lemonade", "sparkling", "sherbet", "sharbat", "shikanji", "jaljeera", "thandai", "smoothie", "shake", "milkshake",
        "drink", "kombucha", "electrolyte", "ors",
        "thumsup", "limca", "sprite", "fanta", "mirinda", "maaza", "frooti", "7up")
    private val drinkPhrases = listOf("thums up", "7 up", "mountain dew", "appy fizz", "red bull")
    private val blockingWords = setOf("oil", "ghee", "syrup", "sauce", "chutney", "dressing", "vinegar", "gravy", "curry",
        "concentrate", "condensed", "evaporated", "powder")
    private val blockingPhrases = listOf("coconut milk", "lemon juice", "rose water")
    private val plainWaterNames = setOf("water", "plain water", "drinking water", "mineral water", "warm water")
    private val refusals = listOf("don't count", "dont count", "do not count", "no hydration", "not in hydration")

    fun volumeUnit(unit: String): Boolean = folded(unit).let { it in millilitre || it in litre }

    /** Point 2: the total in mL of an amount given in mL or L, within DH-10; null otherwise. */
    private fun volumeMl(quantity: Double, unit: String): Double? {
        val said = folded(unit)
        val ml = when (said) {
            in millilitre -> quantity
            in litre -> quantity * 1000
            else -> return null
        }
        return ml.takeIf(::validDrinkMl)
    }

    /** A single listed word also matches with an "s" added. */
    private fun listed(word: String, test: (String) -> Boolean) = test(word) || word.endsWith("s") && test(word.dropLast(1))

    private fun drinkName(name: String): Boolean {
        val said = folded(name)
        val words = said.split(' ')
        fun next(index: Int) = words.getOrNull(index + 1).orEmpty()
        val drink = words.any { word -> listed(word) { it in drinkWords } } || drinkPhrases.any { " $it " in " $said " }
        val blocked = words.withIndex().any { (index, word) ->
            // "Ice tea" and "ice coffee" are drinks; "tea ice cream" is not.
            val icedDrink = word == "ice" && listed(next(index)) { it == "tea" || it == "coffee" }
            // "Sweet lime juice" is mosambi.
            val limeJuice = word == "lime" && next(index) == "juice" && words.getOrNull(index - 1) != "sweet"
            limeJuice || !icedDrink && listed(word) { it in blockingWords || FluidNote.nonFluidWord(it) }
        } || blockingPhrases.any { " $it " in " $said " }
        return drink && !blocked
    }

    private fun refused(message: String): Boolean {
        val said = message.lowercase().replace('\u2019', '\'').replace('\u2018', '\'')
        return refusals.any { it in said }
    }

    private fun sameName(a: String, b: String): Boolean {
        val first = folded(a).split(' ').filter(String::isNotEmpty).toSet()
        val second = folded(b).split(' ').filter(String::isNotEmpty).toSet()
        return first.isNotEmpty() && second.isNotEmpty() && (first.containsAll(second) || second.containsAll(first))
    }

    /**
     * [message] is the one this proposal answers. [replaced] is the foods of the card this one replaces that
     * had no drink row switched On.
     */
    fun missing(foods: List<ProposedFood>, others: List<UnlinkedDrink>, message: String,
        replaced: List<ProposedFood> = emptyList()): List<MissingDrink> {
        if (refused(message)) return emptyList()
        val leftOut = replaced.filter { volumeUnit(it.unit) }.map { folded(it.name) }.toSet()
        val wanted = foods.mapIndexedNotNull { index, food ->
            val ml = volumeMl(food.quantity, food.unit) ?: return@mapIndexedNotNull null
            val drink = food.newWithoutDrink && !AlcoholWords.named(food.name) &&
                (food.counts ?: drinkName(food.name)) && folded(food.name) !in leftOut
            if (drink) MissingDrink(index, ml, folded(food.name) in plainWaterNames) else null
        }.toMutableList()
        // Point 5: each row already there covers one food. A name match is taken before a volume match.
        val free = others.toMutableList()
        fun cover(same: (MissingDrink, UnlinkedDrink) -> Boolean) = wanted.removeAll { food ->
            val row = free.indexOfFirst { same(food, it) }
            if (row >= 0) free.removeAt(row)
            row >= 0
        }
        cover { food, row -> sameName(foods[food.foodIndex].name, row.name) }
        cover { food, row -> !row.plainWater && abs(row.volumeMl - food.volumeMl) < 0.001 }
        return wanted
    }
}
