package com.piyushdoorwar.ahaarly.core.auth

import org.junit.Assert.*
import org.junit.Test

class HostedAiIntroPolicyTest {
    private fun account(id: String, notices: Set<String> = emptySet()) =
        SignedInAccount(id = id, email = "fixture@example.com", displayName = "Fixture", seenNotices = notices)

    @Test fun `HA-70 hosted AI introduction is account specific and syncs as a notice`() {
        assertFalse(HostedAiIntroPolicy.seen(account("one"), emptySet()))
        assertTrue(HostedAiIntroPolicy.seen(account("one"), setOf("one")))
        assertFalse(HostedAiIntroPolicy.seen(account("two"), setOf("one")))
        assertTrue(HostedAiIntroPolicy.seen(account("two", setOf(AuthConfig.NOTICE_HOSTED_AI)), emptySet()))
    }
}
