package com.piyushdoorwar.ahaarly.core.auth

import org.junit.Assert.*
import org.junit.Test

class AiSetupPolicyTest {
    private fun account(id: String, notices: Set<String> = emptySet()) =
        SignedInAccount(id = id, email = "fixture@example.com", displayName = "Fixture", seenNotices = notices)

    @Test fun `ST-16 notice is account specific and survives pending offline sync`() {
        assertFalse(AiSetupPolicy.seen(account("one"), emptySet()))
        assertTrue(AiSetupPolicy.seen(account("one"), setOf("one")))
        assertFalse(AiSetupPolicy.seen(account("two"), setOf("one")))
        assertTrue(AiSetupPolicy.seen(account("two", setOf(AuthConfig.NOTICE_AI_SETUP)), emptySet()))
    }

    @Test fun `ST-17 only a stored and verified key resumes a staged send`() {
        assertFalse(AiSetupPolicy.resumeAfterSave(null, null))
        assertFalse(AiSetupPolicy.resumeAfterSave("requested", null))
        assertFalse(AiSetupPolicy.resumeAfterSave(null, "verified"))
        assertFalse(AiSetupPolicy.resumeAfterSave("requested", "earlier-save"))
        assertTrue(AiSetupPolicy.resumeAfterSave("requested", "requested"))
    }
}
