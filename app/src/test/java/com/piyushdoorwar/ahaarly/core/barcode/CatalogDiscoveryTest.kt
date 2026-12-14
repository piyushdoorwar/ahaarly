package com.piyushdoorwar.ahaarly.core.barcode

import org.junit.Assert.*
import org.junit.Test

class CatalogDiscoveryTest {
    @Test fun LI_27a_compact_results_prioritize_concerns() {
        val compact = compactNutritionLabels(listOf("high_protein", "high_sugar", "high_saturated_fat", "high_fat", "high_fibre"))
        assertEquals(2, compact.visible.size)
        assertTrue(compact.visible.all { it.kind == "warning" })
        assertEquals(1, compact.moreConcerns)
        assertEquals(2, compact.moreStrengths)
    }

    @Test fun LI_27a_empty_partial_page_is_valid_and_preserves_continuation() {
        val request = CatalogDiscoveryRequest("snack", listOf("low_sodium"), 0)
        val page = CatalogDiscoveryPage.decode(
            """{"ruleset":"LI-2026-2","products":[],"examined":100,"incomplete":12,"nextOffset":100}""", request)
        assertTrue(page.products.isEmpty())
        assertEquals(100, page.nextOffset)
        assertEquals(12, page.incomplete)
    }

    @Test fun LI_27a_reject_mismatched_filters_or_ruleset() {
        val request = CatalogDiscoveryRequest("", listOf("low_sodium", "high_protein"))
        val wrongFilter = """{"ruleset":"LI-2026-2","products":[{"barcode":"01234567890128","name":"Snack","version":1,"labelIds":["high_protein"],"incomplete":true}],"examined":1,"incomplete":1}"""
        assertThrows(IllegalArgumentException::class.java) { CatalogDiscoveryPage.decode(wrongFilter, request) }
        val wrongVersion = """{"ruleset":"LI-2026-1","products":[],"examined":0,"incomplete":0}"""
        assertThrows(IllegalArgumentException::class.java) { CatalogDiscoveryPage.decode(wrongVersion, request) }
        val wrongOffset = """{"ruleset":"LI-2026-2","products":[],"examined":10,"incomplete":0,"nextOffset":100}"""
        assertThrows(IllegalArgumentException::class.java) { CatalogDiscoveryPage.decode(wrongOffset, request) }
    }
}
