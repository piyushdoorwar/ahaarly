package com.piyushdoorwar.ahaarly.core.barcode

import org.junit.Assert.*
import org.junit.Test

class PackPhotosTest {
    private val full = "Per 100 g\nEnergy 120 kcal\nProtein 10 g\nCarbohydrate 11 g\nFat 4 g"
    private val table = PackPhoto.of(full)
    private val front = PackPhoto.of("Crunchy invented snack")
    private val ingredients = PackPhoto.of("Ingredients: invented oats, salt")
    private val blank = PackPhoto.of("")
    private val allGaps = listOf("basis", "per_100.kcal", "per_100.protein_g", "per_100.carbs_g", "per_100.fat_g", "name", "brand", "pack_size")
    private val nutritionGaps = allGaps.take(5)

    @Test fun `LR-11 each photo gets one role`() {
        assertEquals(PackPhotoRole.NUTRITION_TABLE, table.role)
        assertEquals(PackPhotoRole.NUTRITION_TABLE, PackPhoto.of("$full\nIngredients: oats").role)
        assertEquals(PackPhotoRole.NUTRITION_TABLE, PackPhoto.of("प्रति 100 ग्राम\nऊर्जा १२० kcal\nप्रोटीन १० g\nवसा ४ g").role)
        assertEquals(PackPhotoRole.INGREDIENTS, ingredients.role)
        assertEquals(PackPhotoRole.OTHER_TEXT, front.role)
        assertEquals(PackPhotoRole.NOTHING_READABLE, blank.role)
    }

    @Test fun `LR-11 a number beside the name is found even when the column is unclear, but not out of range`() {
        val columns = LabelRules.coverage("Per 100 g Per serving\nEnergy 120 kcal 36 kcal\nProtein 10 3\nCarbohydrate 11 g 3 g\nFat")
        assertEquals(setOf("kcal", "protein_g", "carbs_g"), columns.found)
        assertTrue(columns.basisFound)
        assertFalse(columns.energyFails)
        assertFalse("fat_g" in LabelRules.coverage("Fat 999999999 g").found)
        assertFalse(LabelRules.coverage("Energy 120 kcal").basisFound)
    }

    @Test fun `LR-12 a table goes as a photo only when something is missing or contradicts itself`() {
        fun attached(text: String, gaps: List<String> = allGaps) = PackPhotoPlan.capture(listOf(PackPhoto.of(text)), gaps).single()
        assertFalse(attached(full))
        assertFalse(attached("Per 100 g Per serving\nEnergy 120 kcal 36 kcal\nProtein 10 g 3 g\nCarbohydrate 11 g 3 g\nFat 4 g 1 g"))
        assertTrue(attached(full.replace("\nFat 4 g", "")))
        assertTrue(attached(full.replace("Per 100 g\n", "")))
        assertTrue(attached(full.replace("120 kcal", "720 kcal")))
        assertFalse(attached(full.replace("\nFat 4 g", ""), listOf("name")))
    }

    @Test fun `LR-12 the five photos send everything but the table that was read in full`() {
        val five = listOf(table, blank, ingredients, blank, PackPhoto.of("Batch no 12"))
        assertEquals(listOf(false, true, true, true, true), PackPhotoPlan.capture(five, allGaps))
        assertEquals(List(5) { false }, PackPhotoPlan.capture(five, nutritionGaps))
    }

    @Test fun `LR-12 pack text without a table is sent while nutrition is missing`() {
        assertEquals(listOf(true, true), PackPhotoPlan.capture(listOf(front, ingredients), nutritionGaps))
        val partly = PackPhoto.of(full.replace("\nFat 4 g", ""))
        assertEquals(listOf(true, false, true), PackPhotoPlan.capture(listOf(partly, front, blank), nutritionGaps))
        assertEquals(listOf(false, false), PackPhotoPlan.capture(listOf(front, blank), emptyList()))
    }

    @Test fun `LR-12 a table in a language the phone cannot read is attached`() {
        for (text in listOf("nannsnna 1a nsn\n120\n10\n11", "Năng lượng 120 kcal\nChất đạm 3,5 g", ""))
            assertEquals(listOf(true), PackPhotoPlan.capture(listOf(PackPhoto.of(text)), nutritionGaps))
    }

    @Test fun `LR-15 outside a capture session only a full table is held back`() {
        val partly = PackPhoto.of(full.replace("\nFat 4 g", ""))
        assertEquals(listOf(false, true, true), PackPhotoPlan.chat(listOf(table, front, blank)))
        assertEquals(listOf(true), PackPhotoPlan.chat(listOf(partly)))
        assertEquals(listOf("Fat"), PackPhotoPlan.tableGaps(listOf(partly)).map { it.substringAfterLast(' ').replaceFirstChar(Char::uppercase) })
        assertEquals(listOf(false), PackPhotoPlan.chat(listOf(partly), fixedNutrition = true))
    }

    @Test fun `LR-13 labels number the sent images and never say front`() {
        val uses = listOf(PackPhotoUse("a", PackPhotoRole.NUTRITION_TABLE, false), PackPhotoUse("b", PackPhotoRole.NOTHING_READABLE, true),
            PackPhotoUse("c", PackPhotoRole.OTHER_TEXT, false), PackPhotoUse("d", PackPhotoRole.OTHER_TEXT, true))
        val text = PackPhotoLabels.message(uses, listOf("Product name"), pack = true)
        assertTrue(text, "Photo 1: nutrition table; text only" in text)
        assertTrue(text, "Photo 2: pack photo, no text read on the phone; attached as image 1" in text)
        assertTrue(text, "Photo 4: pack photo; attached as image 2" in text)
        assertTrue(text, "Still missing: Product name" in text)
        assertFalse(text, "front" in text)
        assertTrue("Photo 4: other photo; attached" in PackPhotoLabels.message(uses, emptyList(), pack = false))
        val released = PackPhotoLabels.released(uses, setOf("c"), emptyList(), pack = true)
        assertTrue(released, "Photo 1: nutrition table; no longer available" in released)
        assertTrue(released, "Photo 3: pack photo; attached as image 1" in released)
        assertFalse(released, "Photo 2" in released)
    }
}
