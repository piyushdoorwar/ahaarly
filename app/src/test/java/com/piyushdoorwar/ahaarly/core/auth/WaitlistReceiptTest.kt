package com.piyushdoorwar.ahaarly.core.auth

import org.junit.Assert.*
import org.junit.Test

class WaitlistReceiptTest {
    @Test fun `GA-10 waitlist response has a valid receipt but no session`() {
        val id = "11111111-2222-4333-8444-555555555555"
        val body = """{"error":"waitlisted","accountId":"$id","position":2}"""
        assertEquals(WaitlistReceipt(id, 2), AuthCodec.decodeWaitlist(body))
        assertNull(AuthCodec.decodeWaitlist(body.replace("2}", "0}")))
        assertNull(AuthCodec.decodeWaitlist(body.replace(id, "invalid")))
        assertNull(AuthCodec.decodeWaitlist(body.replace("waitlisted", "account_disabled")))
        assertNull(AuthCodec.decodeWaitlist(null))
        assertTrue(AuthCodec.encodeGoogleSignIn("fixture", expectedAccountId = id).contains(id))
        assertFalse(AuthCodec.encodeGoogleSignIn("fixture").contains("expectedAccountId"))
    }
}
