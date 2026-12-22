package com.piyushdoorwar.ahaarly.core.integrity

import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** BL-60, BL-61: integrity on Play Billing purchase sends. */
class PurchaseIntegrityTest {
    @Test fun `BL-61 the purchase request hash binds the token exactly as given`() {
        assertEquals("ba51ea2f784d3e82b5905303721d8197be6b519349900865402bd373b33409d6",
            IntegrityRequestHash.computeForPurchase("opaque-test-token-0001"))
        assertEquals("5edcb85cb32e2f94cf7d7471c8e0942ebd048b53ae42e32db3e4046d8d3ee13b",
            IntegrityRequestHash.computeForPurchase("opaque-test-token-0002"))
        assertNull(IntegrityRequestHash.computeForPurchase(""))
        assertNull(IntegrityRequestHash.computeForPurchase(null))
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val hashes = CopyOnWriteArrayList<String>()
    private val source = object : IntegrityProviderSource {
        override suspend fun prepare(cloudProjectNumber: Long) = object : IntegrityTokenProvider {
            override suspend fun request(requestHash: String): String {
                hashes += requestHash
                return "purchase-token-answer"
            }
        }
    }
    private val tokens = IntegrityTokens(source, scope, clock = { Instant.parse("2026-12-21T06:00:00Z") })

    @After fun stop() = scope.cancel()

    @Test fun `BL-61 a purchase send asks for a token bound to its purchase token`() = runBlocking {
        tokens.configure(IntegrityConfig.On(123456789012, aiWaitMs = 300, voucherWaitMs = 600, purchaseWaitMs = 2_000))
        withTimeout(2_000) { while (!tokens.enabled) delay(5) }
        val headers = tokens.beginPurchase("opaque-test-token-0001").headers()
        assertEquals("purchase-token-answer", headers[IntegrityHeaders.TOKEN])
        assertEquals(listOf("ba51ea2f784d3e82b5905303721d8197be6b519349900865402bd373b33409d6"), hashes)
    }

    @Test fun `BL-61 an empty token sends UNKNOWN with no wait, and Off sends nothing`() = runBlocking {
        assertEquals(emptyMap<String, String>(), tokens.beginPurchase("opaque-test-token-0001").headers())
        tokens.configure(IntegrityConfig.On(123456789012, aiWaitMs = 300, voucherWaitMs = 600))
        assertEquals(mapOf(IntegrityHeaders.ERROR to "UNKNOWN", IntegrityHeaders.MS to "0"), tokens.beginPurchase("").headers())
        assertEquals(emptyMap<String, String>(), IntegrityGate.None.beginPurchase("opaque-test-token-0001").headers())
    }
}
