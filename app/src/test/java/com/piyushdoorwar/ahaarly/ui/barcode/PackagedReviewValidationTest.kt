package com.piyushdoorwar.ahaarly.ui.barcode

import com.piyushdoorwar.ahaarly.core.model.MyFood
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.*
import org.junit.Test

class PackagedReviewValidationTest {
    private val today = LocalDate.parse("2026-12-13")
    private val food = MyFood(name = "Snack", portion = 100.0, unit = "g",
        nutrients = mapOf("kcal" to 400.0, "protein_g" to 5.0, "carbs_g" to 50.0, "fat_g" to 20.0))
    private fun validate(amount: String = "25", time: String = "", day: LocalDate = today, product: MyFood = food) =
        validatePackagedReview(product, amount, time, day, today)

    @Test fun RSI_06_details_correction_keeps_compatible_amount_and_requires_reentry_for_new_measure() {
        assertEquals("25,5", retainPackagedAmount(food, food.copy(brand = "Example"), "25,5"))
        assertEquals("25", retainPackagedAmount(food, food.copy(portion = 50.0), "25"))
        val pack = food.copy(portion = 1.0, unit = "pack", size = "100 g",
            equivalent_amount = 100.0, equivalent_unit = "g")
        assertEquals("0.5", retainPackagedAmount(pack, pack.copy(brand = "Example"), "0.5"))
        assertEquals("", retainPackagedAmount(pack, pack.copy(equivalent_amount = 200.0), "0.5"))
        assertEquals("", retainPackagedAmount(food, food.copy(unit = "ml"), "25"))
        assertEquals(PackagedReviewIssue.AMOUNT, validate(retainPackagedAmount(food, food.copy(unit = "ml"), "25"),
            product = food.copy(unit = "ml")).issue)
        assertNull(validate("25", product = food.copy(unit = "ml")).issue)
    }

    @Test fun `BC-05 LK-27 review explains invalid inputs and accepts corrections`() {
        assertEquals(PackagedReviewIssue.DETAILS, validate(product = food.copy(nutrients = emptyMap())).issue)
        for (amount in listOf("", "0", "-1", "Infinity", "NaN"))
            assertEquals(PackagedReviewIssue.AMOUNT, validate(amount).issue)
        assertEquals("QR-07", PackagedReviewIssue.AMOUNT, validate("999999999").issue)
        assertEquals(PackagedReviewIssue.DATE, validate(day = today.plusDays(1)).issue)
        for (time in listOf("24:00", "12:60", "abc"))
            assertEquals(PackagedReviewIssue.TIME, validate(time = time).issue)
        val valid = validate("25,5", "9:05", today.minusDays(1))
        assertNull(valid.issue)
        assertEquals(25.5, valid.amount!!, 1e-9)
        assertEquals(LocalTime.of(9, 5), valid.time)
        assertNull(validate().issue)
        assertNull(validate().time)
        assertEquals(LocalTime.of(23, 59), validate(time = "23:59").time)
    }
}
