package com.piyushdoorwar.ahaarly.core.barcode

import com.piyushdoorwar.ahaarly.core.barcode.MissAction.ENTER_MANUALLY
import com.piyushdoorwar.ahaarly.core.barcode.MissAction.PHOTOGRAPH_LABEL
import com.piyushdoorwar.ahaarly.core.barcode.MissAction.SEARCH_WEB
import org.junit.Assert.assertEquals
import org.junit.Test

class LookupMissActionsTest {
    private fun offered(missing: Boolean = false, unavailable: Boolean = false, updateBlocked: Boolean = false,
        seeding: Boolean = false, recheck: Boolean = false, hasCode: Boolean = true) =
        missActions(hasCode, missing, unavailable, updateBlocked, seeding, recheck)

    @Test fun `SC-04 a catalog miss and an unreachable catalog offer label, web search and manual entry`() {
        assertEquals(listOf(PHOTOGRAPH_LABEL, SEARCH_WEB, ENTER_MANUALLY), offered(missing = true))
        assertEquals(listOf(PHOTOGRAPH_LABEL, SEARCH_WEB, ENTER_MANUALLY), offered(unavailable = true))
    }

    @Test fun `SC-04 nothing is offered before the lookup answers or without a valid code`() {
        assertEquals(emptyList<MissAction>(), offered())
        assertEquals(emptyList<MissAction>(), offered(missing = true, hasCode = false))
    }

    @Test fun `SC-04 update-blocked, seeding and recheck lookups never offer web search`() {
        assertEquals(listOf(PHOTOGRAPH_LABEL, ENTER_MANUALLY), offered(updateBlocked = true))
        assertEquals(emptyList<MissAction>(), offered(missing = true, seeding = true))
        assertEquals(listOf(PHOTOGRAPH_LABEL, ENTER_MANUALLY), offered(missing = true, recheck = true))
        assertEquals(listOf(PHOTOGRAPH_LABEL, ENTER_MANUALLY), offered(unavailable = true, recheck = true))
        assertEquals(emptyList<MissAction>(), offered(updateBlocked = true, recheck = true))
    }
}
