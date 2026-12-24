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

    @Test fun `SC-12b saved label recovery preserves facts without inventing provenance`() {
        val saved = food.copy(brand = "Fixture brand", size = "100 g")
        val draft = requireNotNull(CatalogDraftSubmission.fromSavedLabel(saved, "0.15.0"))
        assertNull(draft.labelReader)
        assertNull(draft.capture)
        assertEquals("not_seen", draft.barcodeMatch)
        assertTrue(draft.matchesSavedFood(saved.copy(aliases = listOf("another private alias"))))
        assertTrue(!draft.matchesSavedFood(saved.copy(name = "Different product")))
        assertNull(CatalogDraftSubmission.fromSavedLabel(saved.copy(source = MyFoodSource.AI_ESTIMATE), "0.15.0"))
        // PK-17b: brand and pack size are sent when known, never required.
        assertNull(requireNotNull(CatalogDraftSubmission.fromSavedLabel(saved.copy(brand = null, size = null), "0.15.0")).brand)
        assertNull(CatalogDraftSubmission.fromSavedLabel(saved.copy(barcode = null), "0.15.0"))
        assertNull(CatalogDraftSubmission.fromSavedLabel(saved.copy(nutrients = saved.nutrients - "protein_g"), "0.15.0"))
    }

    @Test fun `SC-18 differing or ambiguous photo barcodes block sharing`() {
        assertEquals(LabelBarcodeMatch.MATCHED, LabelBarcodeMatch.check(code, setOf(code)))
        assertEquals(LabelBarcodeMatch.NOT_SEEN, LabelBarcodeMatch.check(code, emptySet()))
        val other = "00000096385074"
        assertEquals(LabelBarcodeMatch.MISMATCH, LabelBarcodeMatch.check(code, setOf(other)))
        assertEquals(LabelBarcodeMatch.MISMATCH, LabelBarcodeMatch.check(code, setOf(other, code)))
        assertNull(CatalogDraftSubmission.fromLabel(food, code, LabelBarcodeMatch.MISMATCH, "0.3.0"))
    }

    @Test fun `PK-17 complete automatic label contributions contain product data and capture channel only`() {
        val complete = food.copy(brand = "Invented brand", size = "100 g")
        val draft = requireNotNull(CatalogDraftSubmission.automaticLabel(complete, code,
            LabelBarcodeMatch.MATCHED, "0.3.0", "claude_image", "chat"))
        assertEquals("chat", draft.capture)
        assertEquals(400.0, requireNotNull(draft.nutrients["kcal"]), 1e-9)
        val fields = Json.parseToJsonElement(Json.encodeToString(draft)).jsonObject.keys
        assertTrue(fields.all { it in setOf("barcode", "name", "brand", "quantity", "basis", "nutrients",
            "source", "barcodeMatch", "labelReader", "appVersion", "capture") })
        assertEquals("my_foods", CatalogDraftSubmission.automaticLabel(complete, code,
            LabelBarcodeMatch.NOT_SEEN, "0.3.0", "claude_text", "my_foods")?.capture)
    }

    @Test fun `PK-17 edited incomplete ambiguous and uncalibrated label products never automatically share`() {
        val complete = food.copy(brand = "Invented brand", size = "100 g")
        fun draft(candidate: MyFood, match: LabelBarcodeMatch = LabelBarcodeMatch.MATCHED,
            reader: String = "claude_image", channel: String = "chat") =
            CatalogDraftSubmission.automaticLabel(candidate, code, match, "0.3.0", reader, channel)
        assertNull(draft(complete.copy(source = MyFoodSource.MANUAL)))
        // PK-17b: a missing brand or pack size no longer blocks a chat or My Foods share; seeding still needs both.
        assertEquals(null, requireNotNull(draft(complete.copy(brand = null))).brand)
        assertEquals(null, requireNotNull(draft(complete.copy(size = null), channel = "my_foods")).quantity)
        assertNull(draft(complete.copy(brand = null), channel = "seeding"))
        assertNull(draft(complete.copy(size = null), channel = "seeding"))
        assertNull(draft(complete.copy(barcode = null)))
        assertNull(draft(complete.copy(nutrients = complete.nutrients - "fat_g")))
        assertNull(draft(complete, LabelBarcodeMatch.MISMATCH))
        // PK-17a: local OCR reads are eligible and recorded as such.
        assertEquals("ocr_rules", requireNotNull(draft(complete, reader = "ocr_rules")).labelReader)
        assertNull(draft(complete, reader = "other"))
        assertNull(draft(complete, channel = "other"))
    }

    @Test fun `SC-09 sugar-free names allow low energy and macros cannot outweigh the food`() {
        fun draft(name: String, kcal: Double, carbs: Double, protein: Double = 0.3) = CatalogDraftSubmission.fromLabel(
            food.copy(name = name, portion = 100.0,
                nutrients = mapOf("kcal" to kcal, "protein_g" to protein, "carbs_g" to carbs, "fat_g" to 0.6)),
            code, LabelBarcodeMatch.MATCHED, "0.3.0")
        assertTrue(draft("Test mints sugar free", 241.0, 97.0) != null)
        assertTrue(draft("Test Sugarfree mints", 241.0, 97.0) != null)
        assertNull(draft("Test mints", 241.0, 97.0))
        assertNull(draft("Test mints sugar free", 700.0, 97.0))
        assertNull(draft("Test mints sugar free", 400.0, 104.5, protein = 2.5))
    }
}
