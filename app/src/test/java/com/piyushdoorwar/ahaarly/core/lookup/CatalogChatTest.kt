package com.piyushdoorwar.ahaarly.core.lookup

import com.piyushdoorwar.ahaarly.core.barcode.BarcodeProduct
import com.piyushdoorwar.ahaarly.core.barcode.CatalogDiscoveryHit
import com.piyushdoorwar.ahaarly.core.proposal.ProposalParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogChatTest {
    private fun hit(n: Int, name: String) = CatalogDiscoveryHit(
        "89000000000${10 + n}", name, "Example", "200 g", "g", 1, emptyList(), false, kcal = 400.0, proteinG = 8.0)

    private val product = BarcodeProduct("8900000000011", BarcodeProduct.Facts(
        name = "Test crisps", quantity = "150 g", basis = "g", servingSize = "30 g",
        nutrients = mapOf("kcal" to 500.0, "protein_g" to 6.0, "carbs_g" to 50.0, "fat_g" to 30.0, "sodium" to 600.0)), 3)

    @Test fun `SC-28 a short or very long query makes no request`() {
        assertNull(CatalogChat.query(" ab "))
        assertNull(CatalogChat.query("%%__"))
        assertNull(CatalogChat.query("a".repeat(81)))
        assertEquals("oat", CatalogChat.query(" oat "))
    }

    @Test fun `SC-28 LT-08 at most ten results, names starting with a query word first`() {
        val hits = (0..11).map { hit(it, "Plain thing $it") } + hit(20, "Oats rolled")
        val lines = CatalogChat.result(hits, "oats").lines().drop(1)
        assertEquals(10, lines.size)
        assertTrue(lines.first().contains("Oats rolled"))
        assertTrue(lines.first().contains("400 kcal P8 C? F?"))
        assertEquals(10, CatalogChat.returnedBarcodes(CatalogChat.result(hits, "oats")).size)
        assertTrue(CatalogChat.returnedBarcodes("barcode 8900000000011 | typed by me").isEmpty())
    }

    @Test fun `LT-09 LT-18 the catalog's values are scaled from grams, the serving or the pack`() {
        assertEquals(250.0, CatalogChat.scale(product, 50.0, "g")!!.getValue("kcal"), 0.001)
        assertEquals(300.0, CatalogChat.scale(product, 2.0, "serving")!!.getValue("kcal"), 0.001)
        assertEquals(750.0, CatalogChat.scale(product, 1.0, "pack")!!.getValue("kcal"), 0.001)
        assertEquals(900.0, CatalogChat.scale(product, 1.0, "serving")!!.getValue("sodium") * 5, 0.001)
        assertNull(CatalogChat.scale(product, 1.0, "bowl"))
        assertNull(CatalogChat.scale(product, 100.0, "ml"))
    }

    @Test fun `LT-09 a catalog item needs no numbers from Claude`() {
        val item = ProposalParser.parse("""{"items":[{"name":"Test crisps","quantity":30,"unit":"g","meal_type":"snack",
            "kcal":null,"protein_g":null,"carbs_g":null,"fat_g":null,"extra_nutrients":[],"confidence":"high",
            "basis":"catalog","catalog_barcode":"8900000000011","source_url":""}]}""").single()
        assertEquals("catalog" to "8900000000011", item.basis to item.catalogBarcode)
    }
}

class SourceBadgeTest {
    @Test fun `LT-10 every basis has its badge`() {
        assertEquals(listOf("Ahaarly catalog v3", "My Foods", "Estimated from memory", "Read from label", "Your numbers"),
            listOf("catalog", "my_food", "knowledge", "label", "user").map { sourceBadge(it, 3, null) })
        assertEquals("My Foods", sourceBadge(null, null, "id"))
        assertNull(sourceBadge(null, null, null))
    }
}
