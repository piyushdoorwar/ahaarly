package com.piyushdoorwar.ahaarly.core.barcode

import org.junit.Assert.assertEquals
import org.junit.Test

class CatalogShareGateTest {
    @Test fun `PK-18 first share must wait for consent even with sharing enabled`() {
        assertEquals(CatalogShareDecision.CONSENT, catalogShareDecision(true, false, "account-a", "account-a"))
        assertEquals(CatalogShareDecision.READY, catalogShareDecision(true, true, "account-a", "account-a"))
    }

    @Test fun `PK-18 disabled sharing and changed accounts cannot upload queued drafts`() {
        assertEquals(CatalogShareDecision.BLOCKED, catalogShareDecision(false, true, "account-a", "account-a"))
        assertEquals(CatalogShareDecision.BLOCKED, catalogShareDecision(true, true, "account-a", "account-b"))
        assertEquals(CatalogShareDecision.BLOCKED, catalogShareDecision(true, true, null, null))
        assertEquals(CatalogShareDecision.BLOCKED, catalogShareDecision(true, true, "account-a", null))
    }
}
