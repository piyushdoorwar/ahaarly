package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.folded

/** DH-35a: the exact line the app shows under a fluid that has no drink row. */
const val FLUID_NOTE = "Not counted in hydration: no amount given"

/**
 * DH-35a: the on-device fluid test, no AI call. A miss only means no note. The non-fluid list is the
 * same small keyword list as the SK-66 alcohol validator plus DH-34's other non-fluids.
 */
internal object FluidNote {
    private val nonFluid = setOf("soup", "soups", "broth", "dal", "daal", "dhal", "kadhi", "curd", "yogurt", "yoghurt", "dahi",
        "ice", "cream", "icecream", "kulfi", "sorbet", "sambar", "rasam", "stew", "porridge")
    private val fluidUnits = setOf("glass", "glasses", "cup", "cups", "can", "cans", "bottle", "bottles")

    fun nonFluidName(name: String): Boolean = AlcoholWords.named(name) || folded(name).split(' ').any(::nonFluidWord)

    fun nonFluidWord(word: String): Boolean = word in nonFluid

    /**
     * True when the item looks like a fluid, has no linked drink row and the user has not switched it Off.
     * [saved] is the saved food it came from, if any. An amount in mL or L was given, so it never shows (DH-35b).
     */
    fun applies(name: String, quantity: Double, unit: String, saved: MyFood?, hasDrinkRow: Boolean, switchedOff: Boolean): Boolean {
        if (hasDrinkRow || switchedOff || nonFluidName(name) || AddedDrink.volumeUnit(unit)) return false
        if (saved?.counts_in_hydration == false) return false
        val savedOnWithoutVolume = saved?.counts_in_hydration == true && saved.volumeMl(quantity, unit) == null
        return savedOnWithoutVolume || folded(unit) in fluidUnits
    }
}
