package com.piyushdoorwar.ahaarly.core.barcode

import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.MyFoodSource
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogDraftSubmissionTest {
    private val code = "01234567890128"
    private val food = MyFood(
        name = "Test crackers", barcode = code, portion = 25.0, unit = "g",
        nutrients = mapOf("kcal" to 100.0, "protein_g" to 2.0, "carbs_g" to 14.0, "fat_g" to 4.0),
        aliases = listOf("private alias"), source = MyFoodSource.LABEL_PHOTO,
    )

    @Test fun `SC-07 uploads only product fields with per-100 amounts`() {
        val draft = requireNotNull(CatalogDraftSubmission.fromLabel(food, code, LabelBarcodeMatch.NOT_SEEN, "0.3.0"))
        assertEquals("g", draft.basis)
        assertEquals(400.0, draft.nutrients["kcal"]!!, 0.0)
        assertEquals(16.0, draft.nutrients["fat_g"]!!, 0.0)
        val fields = Json.parseToJsonElement(Json.encodeToString(draft)).jsonObject
        assertTrue(setOf("aliases", "photo", "portion", "notes").none(fields::containsKey))
        assertNull(CatalogDraftSubmission.fromLabel(food.copy(unit = "piece"), code, LabelBarcodeMatch.MATCHED, "0.3.0"))
        assertNull(CatalogDraftSubmission.fromLabel(food.copy(source = MyFoodSource.UNKNOWN), code, LabelBarcodeMatch.MATCHED, "0.3.0"))
    }

    @Test fun `SC-18 differing or ambiguous photo barcodes block sharing`() {
        assertEquals(LabelBarcodeMatch.MATCHED, LabelBarcodeMatch.check(code, setOf(code)))
        assertEquals(LabelBarcodeMatch.NOT_SEEN, LabelBarcodeMatch.check(code, emptySet()))
        val other = "00000096385074"
        assertEquals(LabelBarcodeMatch.MISMATCH, LabelBarcodeMatch.check(code, setOf(other)))
        assertEquals(LabelBarcodeMatch.MISMATCH, LabelBarcodeMatch.check(code, setOf(other, code)))
        assertNull(CatalogDraftSubmission.fromLabel(food, code, LabelBarcodeMatch.MISMATCH, "0.3.0"))
    }
}
