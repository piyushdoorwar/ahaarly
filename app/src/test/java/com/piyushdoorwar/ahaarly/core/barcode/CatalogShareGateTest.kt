package com.piyushdoorwar.ahaarly.core.barcode

import org.junit.Assert.assertEquals
import org.junit.Test

class CatalogShareGateTest {
    @Test fun `PK-18 first save is ready with sharing on, with no note to answer`() {
        assertEquals(CatalogShareDecision.READY, catalogShareDecision(true, "account-a", "account-a"))
    }

    @Test fun `PK-18 disabled sharing and changed accounts cannot upload queued drafts`() {
        assertEquals(CatalogShareDecision.BLOCKED, catalogShareDecision(false, "account-a", "account-a"))
        assertEquals(CatalogShareDecision.BLOCKED, catalogShareDecision(true, "account-a", "account-b"))
        assertEquals(CatalogShareDecision.BLOCKED, catalogShareDecision(true, null, null))
        assertEquals(CatalogShareDecision.BLOCKED, catalogShareDecision(true, "account-a", null))
    }
}
