package com.piyushdoorwar.ahaarly.core.barcode

import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.MyFoodSource
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogShareLineTest {
    private val food = MyFood(name = "Invented crackers", barcode = "01234567890128", portion = 100.0, unit = "g",
        nutrients = mapOf("kcal" to 400.0, "protein_g" to 8.0, "carbs_g" to 56.0, "fat_g" to 16.0),
        source = MyFoodSource.LABEL_PHOTO)

    @Test fun `PK-17b one short status and at most one small action`() {
        assertEquals(CatalogLine("Shared with Ahaarly", null), savedCatalogLine(food, "submitted", true))
        assertEquals(CatalogLine("Sending to Ahaarly", null), savedCatalogLine(food, "pending", true))
        assertEquals(CatalogLine("Not sent yet", "Try again"), savedCatalogLine(food, "expired", true))
        assertEquals(CatalogLine("Not sent yet", "Send now"), savedCatalogLine(food, null, true))
        assertEquals("Not shared: typed or estimated nutrition", savedCatalogLine(food.copy(source = MyFoodSource.MANUAL), null, false).text)
        assertEquals("Not shared: needs energy, protein, carbs and fat", savedCatalogLine(food, null, false).text)
        assertEquals(null, savedCatalogLine(food, "invalid", true).action)
    }

    @Test fun `PK-17b the food detail shows the status as one line after the nutrition label`() {
        val source = File("src/main/java/com/piyushdoorwar/ahaarly/ui/foods/FoodDetail.kt").readText()
        assertFalse(source.contains("\"Shared catalog\""))
        assertTrue(source.indexOf("SavedCatalogContribution(food,") > source.indexOf("NutritionFactsLabel(food)\n"))
        assertTrue(source.contains("MaterialTheme.typography.labelMedium"))
        val sweep = File("src/main/java/com/piyushdoorwar/ahaarly/ui/foods/MyFoodsViewModel.kt").readText()
        assertTrue(sweep.contains("owner + WIDER_SHARING_SWEEP") && sweep.contains("markCatalogBackfillDone(marker)"))
    }
}
