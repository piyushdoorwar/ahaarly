package com.piyushdoorwar.ahaarly.core.barcode

import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.MyFoodSource
import com.piyushdoorwar.ahaarly.core.model.folded
import java.security.MessageDigest

/** SC-19: local product identity, independent of portion, nutrients or record ID. */
internal object BarcodeNudges {
    fun key(food: MyFood): String? {
        val name = folded(food.name.orEmpty())
        if (name.isBlank()) return null
        val identity = listOf(name, folded(food.brand.orEmpty()), folded(food.size.orEmpty().replace(Regex("(?<=\\d)(?=\\p{L})"), " ")))
            .joinToString("\u0000")
        return MessageDigest.getInstance("SHA-256").digest(identity.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    /** A code belongs to one saved product. Preserve every other field. */
    fun attach(food: MyFood, code: String, alreadyUsed: Boolean): MyFood? =
        if (food.barcode != null || alreadyUsed || canonicalBarcode(code) != code) null
        else food.copy(barcode = code)

    /** MF-23: another code for a food that has one. Every other field stays. */
    fun change(food: MyFood, code: String): MyFood? =
        if (food.barcode == null || canonicalBarcode(code) != code) null else food.copy(barcode = code)

    fun eligible(food: MyFood, fromDayChat: Boolean, dismissed: Set<String>, saved: List<MyFood>): Boolean {
        if (food.barcode != null || (if (fromDayChat)
                food.brand.isNullOrBlank() || food.size.isNullOrBlank()
            else food.source != MyFoodSource.LABEL_PHOTO)) return false
        val id = key(food) ?: return false
        return id !in dismissed && saved.none { it.barcode != null && key(it) == id }
    }
}
