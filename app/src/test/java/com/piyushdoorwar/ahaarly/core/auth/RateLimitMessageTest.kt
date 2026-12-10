package com.piyushdoorwar.ahaarly.core.auth

import org.junit.Assert.*
import org.junit.Test

class RateLimitMessageTest {
    @Test fun `PB-10 retry delta is validated and expressed in plain language`() {
        assertEquals(20L, RateLimitMessage.seconds(" 20 "))
        assertNull(RateLimitMessage.seconds("-1"))
        assertNull(RateLimitMessage.seconds("tomorrow"))
        assertNull(RateLimitMessage.seconds("99999999"))
        assertNull(RateLimitMessage.seconds(null))
        assertEquals("Too many requests. Try again in 1 second.", RateLimitMessage.text(1))
        assertEquals("Too many requests. Try again in 20 seconds.", RateLimitMessage.text(20))
        assertEquals("Too many requests. Try again in 1 minute.", RateLimitMessage.text(60))
        assertEquals("Too many requests. Try again in 2 minutes.", RateLimitMessage.text(61))
        assertEquals("Too many requests. Try again shortly.", RateLimitMessage.text(null))
    }
}
