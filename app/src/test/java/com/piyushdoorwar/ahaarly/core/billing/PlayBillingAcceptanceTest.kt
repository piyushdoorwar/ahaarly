package com.piyushdoorwar.ahaarly.core.billing

import com.piyushdoorwar.ahaarly.core.integrity.IntegrityAction
import com.piyushdoorwar.ahaarly.core.integrity.IntegrityConfig
import com.piyushdoorwar.ahaarly.core.integrity.IntegrityRequestHash
import java.time.Duration
import java.time.Instant
import kotlinx.serialization.json.JsonNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tester's black-box acceptance tests for spec 43 (Play Billing credit packs), written from the
 * spec, its acceptance criteria and the public entry points only.
 */
class PlayBillingAcceptanceTest {

    // ---------- BL-09 configuration parsing ----------

    private val ref43 = "kyuXtJ0Gg8pCS-4lemn_jUY3NlHbdL84CQJMDiD4vIY"

    private fun summary(playBilling: String?): String =
        if (playBilling == null) """{"balanceMicro":0}""" else """{"balanceMicro":0,"playBilling":$playBilling}"""

    private fun pb(ref: String = ref43, packs: String): String = """{"accountRef":"$ref","packs":[$packs]}"""

    private fun pack(id: String, credits: Any = 200, days: Any = 60): String =
        """{"productId":"$id","credits":$credits,"validityDays":$days}"""

    private val threePacks = listOf(
        pack("credits_trial_30", 30, 30),
        pack("credits_200", 200, 60),
        pack("credits_500", 500, 90),
    ).joinToString(",")

    @Test
    fun `BL-09 missing playBilling is Unavailable`() {
        assertEquals(PlayBillingConfig.Unavailable, PlayBillingConfig.fromSummary(summary(null)))
    }

    @Test
    fun `BL-09 null playBilling is Unavailable`() {
        assertEquals(PlayBillingConfig.Unavailable, PlayBillingConfig.fromSummary(summary("null")))
        assertEquals(PlayBillingConfig.Unavailable, PlayBillingConfig.fromPlayBilling(null))
        assertEquals(PlayBillingConfig.Unavailable, PlayBillingConfig.fromPlayBilling(JsonNull))
    }

    @Test
    fun `BL-09 a summary that is not JSON is Unavailable, not a crash`() {
        assertEquals(PlayBillingConfig.Unavailable, PlayBillingConfig.fromSummary("not json"))
        assertEquals(PlayBillingConfig.Unavailable, PlayBillingConfig.fromSummary(""))
        assertEquals(PlayBillingConfig.Unavailable, PlayBillingConfig.fromSummary("[]"))
    }

    @Test
    fun `BL-09 playBilling that is not an object is Unavailable`() {
        assertEquals(PlayBillingConfig.Unavailable, PlayBillingConfig.fromSummary(summary("\"on\"")))
        assertEquals(PlayBillingConfig.Unavailable, PlayBillingConfig.fromSummary(summary("[]")))
        assertEquals(PlayBillingConfig.Unavailable, PlayBillingConfig.fromSummary(summary("42")))
    }

    @Test
    fun `BL-09 the HA-51 table parses in table order`() {
        val config = PlayBillingConfig.fromSummary(summary(pb(packs = threePacks)))
        assertEquals(
            PlayBillingConfig.Available(
                ref43,
                listOf(
                    CreditPack("credits_trial_30", 30, 30),
                    CreditPack("credits_200", 200, 60),
                    CreditPack("credits_500", 500, 90),
                ),
            ),
            config,
        )
    }

    @Test
    fun `BL-09 bad account references are Unavailable`() {
        for (bad in listOf("", "abc+def", "abc/def", "abc=", "has space", "a.b", "é")) {
            assertEquals(
                "ref '$bad'",
                PlayBillingConfig.Unavailable,
                PlayBillingConfig.fromSummary(summary(pb(ref = bad, packs = threePacks))),
            )
        }
    }

    @Test
    fun `BL-09 a 65-character reference is Unavailable and 64 is accepted`() {
        val r64 = "A".repeat(32) + "_-" + "z9".repeat(15)
        assertEquals(64, r64.length)
        assertTrue(PlayBillingConfig.fromSummary(summary(pb(ref = r64, packs = threePacks))) is PlayBillingConfig.Available)
        assertEquals(
            PlayBillingConfig.Unavailable,
            PlayBillingConfig.fromSummary(summary(pb(ref = r64 + "x", packs = threePacks))),
        )
        assertTrue(PlayBillingConfig.fromSummary(summary(pb(ref = "a", packs = threePacks))) is PlayBillingConfig.Available)
    }

    @Test
    fun `BL-09 a missing or non-string account reference is Unavailable`() {
        assertEquals(PlayBillingConfig.Unavailable, PlayBillingConfig.fromSummary(summary("""{"packs":[$threePacks]}""")))
        assertEquals(
            PlayBillingConfig.Unavailable,
            PlayBillingConfig.fromSummary(summary("""{"accountRef":123,"packs":[$threePacks]}""")),
        )
        assertEquals(
            PlayBillingConfig.Unavailable,
            PlayBillingConfig.fromSummary(summary("""{"accountRef":null,"packs":[$threePacks]}""")),
        )
    }

    @Test
    fun `BL-09 one bad pack among good ones is dropped`() {
        val packs = listOf(
            pack("credits_200", 200, 60),
            pack("Credits_BAD", 100, 30), // uppercase id
            pack("credits_500", 500, 90),
        ).joinToString(",")
        val config = PlayBillingConfig.fromSummary(summary(pb(packs = packs))) as PlayBillingConfig.Available
        assertEquals(listOf("credits_200", "credits_500"), config.packs.map { it.productId })
    }

    @Test
    fun `BL-09 each pack field boundary`() {
        fun kept(p: String): Boolean {
            val c = PlayBillingConfig.fromSummary(summary(pb(packs = pack("credits_200") + "," + p)))
            return (c as PlayBillingConfig.Available).packs.size == 2
        }
        // credits 1..10,000
        assertTrue(kept(pack("p1", 1, 30)))
        assertTrue(kept(pack("p1", 10_000, 30)))
        assertFalse(kept(pack("p1", 0, 30)))
        assertFalse(kept(pack("p1", -5, 30)))
        assertFalse(kept(pack("p1", 10_001, 30)))
        // validity 1..365
        assertTrue(kept(pack("p1", 10, 1)))
        assertTrue(kept(pack("p1", 10, 365)))
        assertFalse(kept(pack("p1", 10, 0)))
        assertFalse(kept(pack("p1", 10, 366)))
        // product id pattern [a-z0-9][a-z0-9_.]{0,63}
        assertTrue(kept(pack("a", 10, 30)))
        assertTrue(kept(pack("0abc.def_1", 10, 30)))
        assertTrue(kept(pack("a" + "b".repeat(63), 10, 30)))
        assertFalse(kept(pack("a" + "b".repeat(64), 10, 30)))
        assertFalse(kept(pack("_abc", 10, 30)))
        assertFalse(kept(pack(".abc", 10, 30)))
        assertFalse(kept(pack("abc-def", 10, 30)))
        assertFalse(kept(pack("abc def", 10, 30)))
        assertFalse(kept(pack("", 10, 30)))
        // missing fields and wrong types
        assertFalse(kept("""{"productId":"p1","validityDays":30}"""))
        assertFalse(kept("""{"productId":"p1","credits":10}"""))
        assertFalse(kept("""{"credits":10,"validityDays":30}"""))
        assertFalse(kept("null"))
        assertFalse(kept("\"credits_9\""))
    }

    @Test
    fun `BL-09 all packs bad is Unavailable`() {
        val packs = listOf(pack("BAD", 10, 30), pack("credits_0", 0, 30)).joinToString(",")
        assertEquals(PlayBillingConfig.Unavailable, PlayBillingConfig.fromSummary(summary(pb(packs = packs))))
        assertEquals(PlayBillingConfig.Unavailable, PlayBillingConfig.fromSummary(summary(pb(packs = ""))))
        assertEquals(PlayBillingConfig.Unavailable, PlayBillingConfig.fromSummary(summary("""{"accountRef":"$ref43"}""")))
    }

    @Test
    fun `BL-09 a duplicate product id keeps the first`() {
        val packs = listOf(pack("credits_200", 200, 60), pack("credits_200", 999, 90)).joinToString(",")
        val config = PlayBillingConfig.fromSummary(summary(pb(packs = packs))) as PlayBillingConfig.Available
        assertEquals(listOf(CreditPack("credits_200", 200, 60)), config.packs)
    }

    @Test
    fun `BL-09 unknown extra fields are ignored`() {
        val config = PlayBillingConfig.fromSummary(
            """{"balanceMicro":0,"x":1,"playBilling":{"accountRef":"$ref43","new":true,"packs":[{"productId":"credits_200","credits":200,"validityDays":60,"extra":"y"}]}}""",
        )
        assertEquals(PlayBillingConfig.Available(ref43, listOf(CreditPack("credits_200", 200, 60))), config)
    }

    // ---------- BL-07 / BL-09 pending purchases ----------

    @Test
    fun `BL-09 pendingPurchases missing or null is empty`() {
        assertEquals(emptyList<PendingPurchase>(), PendingPurchases.fromSummary("""{"balanceMicro":0}"""))
        assertEquals(emptyList<PendingPurchase>(), PendingPurchases.fromSummary("""{"pendingPurchases":null}"""))
        assertEquals(emptyList<PendingPurchase>(), PendingPurchases.fromSummary("""{"pendingPurchases":[]}"""))
        assertEquals(emptyList<PendingPurchase>(), PendingPurchases.fromElement(null))
        assertEquals(emptyList<PendingPurchase>(), PendingPurchases.fromSummary("garbage"))
    }

    @Test
    fun `BL-09 pending list parses and drops an invalid entry`() {
        val json = """{"pendingPurchases":[
            {"productId":"credits_200","since":"2026-12-21T05:00:00Z"},
            {"productId":"credits_500"},
            {"productId":"BAD ID","since":"2026-12-21T06:00:00Z"},
            {"productId":"credits_500","since":"not a date"},
            {"since":"2026-12-21T07:00:00Z"},
            42,
            {"productId":"credits_500","since":"2026-12-21T08:00:00Z"}
        ]}"""
        assertEquals(
            listOf(
                PendingPurchase("credits_200", Instant.parse("2026-12-21T05:00:00Z")),
                PendingPurchase("credits_500", Instant.parse("2026-12-21T08:00:00Z")),
            ),
            PendingPurchases.fromSummary(json),
        )
    }

    // ---------- BL-13 pack rows ----------

    private val p30 = CreditPack("credits_trial_30", 30, 30)
    private val p200 = CreditPack("credits_200", 200, 60)
    private val p500 = CreditPack("credits_500", 500, 90)

    @Test
    fun `BL-13 matching products give rows with Play's price as given`() {
        val rows = PackRows.build(
            listOf(p200),
            listOf(PlayOffer("credits_200", "₹500.00", "tok-200")),
        )
        assertEquals(1, rows.size)
        val r = rows[0]
        assertEquals("credits_200", r.productId)
        assertEquals(200, r.credits)
        assertEquals("200 credits", r.title)
        assertEquals("Use within 60 days", r.validityLine)
        assertEquals("₹500.00", r.formattedPrice)
        assertEquals("tok-200", r.offerToken)
    }

    @Test
    fun `BL-13 a product missing on either side is left out`() {
        val rows = PackRows.build(
            listOf(p30, p200),
            listOf(PlayOffer("credits_200", "₹500.00", "t2"), PlayOffer("credits_999", "₹9.00", "t9")),
        )
        assertEquals(listOf("credits_200"), rows.map { it.productId })
        assertEquals(emptyList<PackRow>(), PackRows.build(listOf(p200), emptyList()))
        assertEquals(emptyList<PackRow>(), PackRows.build(emptyList(), listOf(PlayOffer("credits_200", "₹1", "t"))))
    }

    @Test
    fun `BL-13 a blank price or offer token is left out`() {
        val rows = PackRows.build(
            listOf(p30, p200, p500),
            listOf(
                PlayOffer("credits_trial_30", "", "t1"),
                PlayOffer("credits_200", "   ", "t2"),
                PlayOffer("credits_500", "₹1,000.00", " "),
            ),
        )
        assertEquals(emptyList<PackRow>(), rows)
    }

    @Test
    fun `BL-13 rows are ordered by credits then product id`() {
        val a = CreditPack("b_pack", 100, 30)
        val b = CreditPack("a_pack", 100, 30)
        val rows = PackRows.build(
            listOf(p500, a, p200, b, p30),
            listOf(
                PlayOffer("credits_500", "₹3", "t5"),
                PlayOffer("b_pack", "₹1", "tb"),
                PlayOffer("credits_200", "₹2", "t2"),
                PlayOffer("a_pack", "₹1", "ta"),
                PlayOffer("credits_trial_30", "₹0.5", "t3"),
            ),
        )
        assertEquals(listOf("credits_trial_30", "a_pack", "b_pack", "credits_200", "credits_500"), rows.map { it.productId })
    }

    @Test
    fun `BL-13 one and thousands of credits, one day of validity`() {
        val rows = PackRows.build(
            listOf(CreditPack("one", 1, 1), CreditPack("thousand", 1_000, 30), CreditPack("max", 10_000, 365)),
            listOf(PlayOffer("one", "₹1", "a"), PlayOffer("thousand", "₹2", "b"), PlayOffer("max", "₹3", "c")),
        )
        assertEquals(listOf("1 credit", "1,000 credits", "10,000 credits"), rows.map { it.title })
        assertEquals(listOf("Use within 1 day", "Use within 30 days", "Use within 365 days"), rows.map { it.validityLine })
    }

    @Test
    fun `BL-12 the row's TalkBack label`() {
        val row = PackRows.build(listOf(p200), listOf(PlayOffer("credits_200", "₹500.00", "t")))[0]
        assertEquals("200 credits, use within 60 days, ₹500.00. Buy.", row.accessibilityLabel)
        val one = PackRows.build(listOf(CreditPack("one", 1, 1)), listOf(PlayOffer("one", "₹10.00", "t")))[0]
        assertEquals("1 credit, use within 1 day, ₹10.00. Buy.", one.accessibilityLabel)
    }

    @Test
    fun `BL-12 a price string with unusual characters is passed through unchanged`() {
        val price = "US\$4.99 (incl. tax)"
        val row = PackRows.build(listOf(p200), listOf(PlayOffer("credits_200", price, "t")))[0]
        assertEquals(price, row.formattedPrice)
        assertTrue(row.accessibilityLabel.contains(price))
    }

    // ---------- BL-17 purchase outcome ----------

    private fun ok(body: String?) = PurchaseOutcome.fromResponse(200, body)

    @Test
    fun `BL-17 200 granted is Granted and final`() {
        val o = ok("""{"status":"granted","productId":"credits_200","credits":200,"expiresAt":"2027-02-19T18:29:59Z"}""")
        assertEquals(PurchaseOutcome.Granted(200, "2027-02-19T18:29:59Z"), o)
        assertTrue(o.final)
    }

    @Test
    fun `BL-17 200 pending is Pending and kept`() {
        val o = ok("""{"status":"pending","productId":"credits_200"}""")
        assertEquals(PurchaseOutcome.Pending, o)
        assertFalse(o.final)
    }

    @Test
    fun `BL-17 200 cancelled is Cancelled and final`() {
        val o = ok("""{"status":"cancelled"}""")
        assertEquals(PurchaseOutcome.Cancelled, o)
        assertTrue(o.final)
    }

    @Test
    fun `BL-17 200 other_account is OtherAccount and final`() {
        val o = ok("""{"status":"other_account"}""")
        assertEquals(PurchaseOutcome.OtherAccount, o)
        assertTrue(o.final)
    }

    @Test
    fun `BL-17 200 rejected carries the reason and is final`() {
        for (reason in listOf("no_account", "unknown_product", "multiple_line_items", "invalid_quantity", "invalid_token")) {
            val o = ok("""{"status":"rejected","reason":"$reason"}""")
            assertEquals(PurchaseOutcome.Rejected(reason), o)
            assertTrue(o.final)
        }
    }

    @Test
    fun `BL-17 200 with another status or an unparsable body is RetryLater and kept`() {
        for (body in listOf(
            """{"status":"granted_later"}""",
            """{"status":"GRANTED","credits":200,"expiresAt":"x"}""",
            """{"credits":200}""",
            """{"status":null}""",
            """{"status":1}""",
            "not json",
            "",
            "[]",
            null,
        )) {
            val o = ok(body)
            assertTrue("body $body gave $o", o is PurchaseOutcome.RetryLater)
            assertFalse(o.final)
        }
    }

    @Test
    fun `BL-17 200 granted without credits or expiry does not parse as Granted`() {
        // A granted answer is defined with credits and expiresAt (BL-37); without them the body
        // does not parse as that answer, so the row "body that does not parse" applies.
        for (body in listOf("""{"status":"granted"}""", """{"status":"granted","credits":200}""")) {
            val o = ok(body)
            assertTrue("body $body gave $o", o is PurchaseOutcome.RetryLater)
        }
    }

    @Test
    fun `BL-17 400 is Rejected invalid_request and final`() {
        val o = PurchaseOutcome.fromResponse(400, """{"error":"invalid_request"}""")
        assertEquals(PurchaseOutcome.Rejected("invalid_request"), o)
        assertTrue(o.final)
        assertEquals(PurchaseOutcome.Rejected("invalid_request"), PurchaseOutcome.fromResponse(400, null))
    }

    @Test
    fun `BL-17 401 is SignInNeeded and kept`() {
        val o = PurchaseOutcome.fromResponse(401, null)
        assertEquals(PurchaseOutcome.SignInNeeded, o)
        assertFalse(o.final)
    }

    @Test
    fun `BL-17 403 is NotAvailableForAccount and kept`() {
        val o = PurchaseOutcome.fromResponse(403, """{"error":"forbidden"}""")
        assertEquals(PurchaseOutcome.NotAvailableForAccount, o)
        assertFalse(o.final)
    }

    @Test
    fun `BL-17 429 reads Retry-After seconds, else 60`() {
        assertEquals(PurchaseOutcome.RetryLater(120), PurchaseOutcome.fromResponse(429, null, "120"))
        assertEquals(PurchaseOutcome.RetryLater(60), PurchaseOutcome.fromResponse(429, null, null))
        assertEquals(PurchaseOutcome.RetryLater(60), PurchaseOutcome.fromResponse(429, null, "soon"))
        assertEquals(PurchaseOutcome.RetryLater(60), PurchaseOutcome.fromResponse(429, null, "Wed, 21 Oct 2026 07:28:00 GMT"))
        assertFalse(PurchaseOutcome.fromResponse(429, null, "120").final)
    }

    @Test
    fun `BL-17 503, other 5xx and no answer are RetryLater and kept`() {
        for (status in listOf(503, 500, 502, 504, 599, null)) {
            val o = PurchaseOutcome.fromResponse(status, """{"error":"purchases_unavailable"}""", "3600")
            assertTrue("status $status gave $o", o is PurchaseOutcome.RetryLater)
            assertFalse(o.final)
        }
        assertTrue(PurchaseOutcome.fromResponse(null, null) is PurchaseOutcome.RetryLater)
    }

    // ---------- BL-16 outbox codec ----------

    @Test
    fun `BL-16 outbox entries round trip with every field`() {
        val t0 = Instant.parse("2026-12-21T05:00:00Z")
        val a = OutboxEntry("token-a", "credits_200", t0)
        val b = OutboxEntry("token-b", "credits_500", t0.plusSeconds(10)).sent(t0.plusSeconds(20), PurchaseOutcome.Pending)
        val decoded = PurchaseOutboxCodec.decode(PurchaseOutboxCodec.encode(listOf(a, b)))
        assertEquals(2, decoded.size)
        assertEquals("token-a", decoded[0].purchaseToken)
        assertEquals("credits_200", decoded[0].productId)
        assertEquals(t0, decoded[0].firstSeen)
        assertNull(decoded[0].lastSent)
        assertNull(decoded[0].lastOutcome)
        assertEquals("token-b", decoded[1].purchaseToken)
        assertEquals(t0.plusSeconds(10), decoded[1].firstSeen)
        assertEquals(t0.plusSeconds(20), decoded[1].lastSent)
        assertEquals(PurchaseOutcome.Pending.kind, decoded[1].lastOutcome)
    }

    @Test
    fun `BL-16 decoding nothing or garbage gives an empty outbox`() {
        assertEquals(0, PurchaseOutboxCodec.decode(null).size)
        assertEquals(0, PurchaseOutboxCodec.decode("").size)
        assertEquals(0, PurchaseOutboxCodec.decode("{oops").size)
        assertEquals(0, PurchaseOutboxCodec.decode(PurchaseOutboxCodec.encode(emptyList())).size)
    }

    // ---------- BL-19 sync plan ----------

    private val now = Instant.parse("2026-12-21T12:00:00Z")

    private fun play(token: String, state: PlayPurchaseState = PlayPurchaseState.PURCHASED, product: String = "credits_200") =
        PlayPurchase(token, product, state)

    private fun entry(token: String, firstSeenAgo: Duration, lastSentAgo: Duration? = null, outcome: PurchaseOutcome? = null): OutboxEntry {
        val e = OutboxEntry(token, "credits_200", now.minus(firstSeenAgo))
        return if (lastSentAgo == null) e else e.sent(now.minus(lastSentAgo), outcome ?: PurchaseOutcome.RetryLater())
    }

    private fun tokens(list: List<OutboxEntry>) = list.map { it.purchaseToken }

    @Test
    fun `BL-19 rule 1 a new PURCHASED or PENDING Play purchase is added and sent`() {
        val plan = PurchaseSyncPlan.plan(
            now,
            listOf(play("p1"), play("p2", PlayPurchaseState.PENDING), play("p3", PlayPurchaseState.OTHER)),
            emptyList(),
        )
        assertEquals(setOf("p1", "p2"), tokens(plan.add).toSet())
        assertEquals(setOf("p1", "p2"), tokens(plan.send).toSet())
        assertEquals(emptyList<OutboxEntry>(), plan.drop)
        plan.add.forEach { assertEquals(now, it.firstSeen) }
        assertEquals("credits_200", plan.add.first().productId)
    }

    @Test
    fun `BL-19 rule 1 a Play purchase already in the outbox is not added again`() {
        val plan = PurchaseSyncPlan.plan(now, listOf(play("p1")), listOf(entry("p1", Duration.ofHours(1))))
        assertEquals(emptyList<OutboxEntry>(), plan.add)
        assertEquals(listOf("p1"), tokens(plan.send))
    }

    @Test
    fun `BL-19 rule 1 an outbox entry Google no longer lists is still a candidate`() {
        val plan = PurchaseSyncPlan.plan(now, emptyList(), listOf(entry("gone", Duration.ofHours(2))))
        assertEquals(listOf("gone"), tokens(plan.send))
    }

    @Test
    fun `BL-19 rule 2 the 14-day drop edge`() {
        val plan = PurchaseSyncPlan.plan(
            now,
            emptyList(),
            listOf(
                entry("old", Duration.ofDays(14)),
                entry("older", Duration.ofDays(20)),
                entry("young", Duration.ofDays(14).minusSeconds(1)),
            ),
        )
        assertEquals(setOf("old", "older"), tokens(plan.drop).toSet())
        assertEquals(listOf("young"), tokens(plan.send))
    }

    @Test
    fun `BL-19 rule 3 the 60-second resend edge`() {
        val plan = PurchaseSyncPlan.plan(
            now,
            emptyList(),
            listOf(
                entry("recent", Duration.ofHours(1), Duration.ofSeconds(59)),
                entry("edge", Duration.ofHours(1), Duration.ofSeconds(60)),
                entry("never", Duration.ofHours(1)),
            ),
        )
        assertEquals(setOf("edge", "never"), tokens(plan.send).toSet())
        assertEquals(emptyList<OutboxEntry>(), plan.drop)
    }

    @Test
    fun `BL-19 rule 3 a just-sent Play purchase is skipped too`() {
        val plan = PurchaseSyncPlan.plan(now, listOf(play("p1")), listOf(entry("p1", Duration.ofMinutes(5), Duration.ofSeconds(10))))
        assertEquals(emptyList<OutboxEntry>(), plan.send)
    }

    @Test
    fun `BL-19 rule 4 the 15-minute pending edge`() {
        val plan = PurchaseSyncPlan.plan(
            now,
            emptyList(),
            listOf(
                entry("pending-early", Duration.ofHours(1), Duration.ofMinutes(15).minusSeconds(1), PurchaseOutcome.Pending),
                entry("pending-edge", Duration.ofHours(1), Duration.ofMinutes(15), PurchaseOutcome.Pending),
                entry("retry-2min", Duration.ofHours(1), Duration.ofMinutes(2), PurchaseOutcome.RetryLater()),
            ),
        )
        assertEquals(setOf("pending-edge", "retry-2min"), tokens(plan.send).toSet())
    }

    @Test
    fun `BL-19 rule 5 at most ten, oldest first seen first`() {
        val outbox = (1..12).map { i -> entry("e$i", Duration.ofMinutes(i.toLong())) } // e12 is oldest
        val plan = PurchaseSyncPlan.plan(now, emptyList(), outbox.shuffled(java.util.Random(7)))
        assertEquals((12 downTo 3).map { "e$it" }, tokens(plan.send))
    }

    @Test
    fun `BL-19 rule 5 new Play purchases count as newest`() {
        val outbox = (1..10).map { i -> entry("e$i", Duration.ofMinutes(i.toLong())) }
        val plan = PurchaseSyncPlan.plan(now, listOf(play("fresh")), outbox)
        assertEquals(10, plan.send.size)
        assertFalse(tokens(plan.send).contains("fresh"))
        assertEquals(listOf("fresh"), tokens(plan.add))
    }

    @Test
    fun `BL-19 an empty sync plans nothing`() {
        val plan = PurchaseSyncPlan.plan(now, emptyList(), emptyList())
        assertEquals(PurchaseSyncPlan(emptyList(), emptyList(), emptyList()), plan)
    }

    // ---------- BL-20 Google Play response codes ----------

    @Test
    fun `BL-20 one case per response name and an unknown name`() {
        val expected = mapOf(
            "OK" to BillingOutcome.Ok,
            "USER_CANCELED" to BillingOutcome.Silent,
            "ITEM_ALREADY_OWNED" to BillingOutcome.RecoverOwned,
            "BILLING_UNAVAILABLE" to BillingOutcome.PlayUnavailable,
            "FEATURE_NOT_SUPPORTED" to BillingOutcome.PlayUnavailable,
            "SERVICE_UNAVAILABLE" to BillingOutcome.RetryShortly,
            "SERVICE_DISCONNECTED" to BillingOutcome.RetryShortly,
            "NETWORK_ERROR" to BillingOutcome.RetryShortly,
            "ERROR" to BillingOutcome.RetryShortly,
            "SERVICE_TIMEOUT" to BillingOutcome.RetryShortly,
            "ITEM_UNAVAILABLE" to BillingOutcome.ProductUnavailable,
            "DEVELOPER_ERROR" to BillingOutcome.Failed,
            "ITEM_NOT_OWNED" to BillingOutcome.Failed,
            "SOMETHING_NEW" to BillingOutcome.Failed,
            "ok" to BillingOutcome.Failed,
            "" to BillingOutcome.Failed,
        )
        for ((name, outcome) in expected) assertEquals("name '$name'", outcome, BillingOutcome.forLaunch(name))
    }

    @Test
    fun `BL-20 no name at all is Failed`() {
        assertEquals(BillingOutcome.Failed, BillingOutcome.forLaunch(null))
    }

    @Test
    fun `BL-20 library response codes map to their constant names`() {
        // BillingClient.BillingResponseCode values as published in the Play Billing Library reference.
        val codes = mapOf(
            0 to "OK", 1 to "USER_CANCELED", 2 to "SERVICE_UNAVAILABLE", 3 to "BILLING_UNAVAILABLE",
            4 to "ITEM_UNAVAILABLE", 5 to "DEVELOPER_ERROR", 6 to "ERROR", 7 to "ITEM_ALREADY_OWNED",
            8 to "ITEM_NOT_OWNED", 12 to "NETWORK_ERROR", -1 to "SERVICE_DISCONNECTED",
            -2 to "FEATURE_NOT_SUPPORTED", -3 to "SERVICE_TIMEOUT",
        )
        for ((code, name) in codes) assertEquals("code $code", name, BillingResponseNames.of(code))
        assertNull(BillingResponseNames.of(99))
        assertEquals(BillingOutcome.Failed, BillingOutcome.forLaunch(BillingResponseNames.of(99)))
    }

    // ---------- BL-12, BL-14, BL-18 strings ----------

    @Test
    fun `BL-18 every string appears exactly as the spec writes it`() {
        assertEquals("Buy credits", PlayBillingText.PAGE_TITLE)
        assertEquals("Paid through Google Play. Credits have no cash value and can't be refunded except as Google Play or the law requires.", PlayBillingText.PAID_THROUGH)
        assertEquals("How credits work", PlayBillingText.HOW_CREDITS_WORK)
        assertEquals("Accept the updated Terms of Service to buy credits.", PlayBillingText.TERMS_REASON)
        assertEquals("Loading prices from Google Play", PlayBillingText.LOADING_PRICES)
        assertEquals("Couldn't load prices from Google Play.", PlayBillingText.PRICES_TIMED_OUT)
        assertEquals("Can't reach Ahaarly right now. Check your connection and try again.", PlayBillingText.SUMMARY_FAILED)
        assertEquals("Buying credits isn't available right now. You can still redeem a voucher.", PlayBillingText.NOT_OFFERED)
        assertEquals("Google Play can't take payments on this phone right now. Check that you're signed in to Google Play and it's up to date.", PlayBillingText.PLAY_UNAVAILABLE)
        assertEquals("No credit packs are available right now.", PlayBillingText.NO_PACKS)
        assertEquals("Confirming your purchase", PlayBillingText.CONFIRMING)
        assertEquals("Payment pending. Credits are added when Google Play confirms the payment. You can leave this screen.", PlayBillingText.PENDING)
        assertEquals("Google Play took your payment. Ahaarly will add your credits as soon as it can be reached, usually within a few minutes.", PlayBillingText.PAID_NOT_ADDED)
        assertEquals("This purchase was made on another Ahaarly account, and its credits were added there.", PlayBillingText.OTHER_ACCOUNT)
        assertEquals("These credits couldn't be added. If you were charged, Google Play refunds a purchase that isn't completed after 3 days.", PlayBillingText.REJECTED)
        assertEquals("Google Play cancelled this payment, so no credits were added.", PlayBillingText.CANCELLED)
        assertEquals("Purchases aren't available for this account.", PlayBillingText.NOT_AVAILABLE_FOR_ACCOUNT)
        assertEquals("Finishing an earlier purchase", PlayBillingText.FINISHING_EARLIER)
        assertEquals("Something went wrong with Google Play. Try again.", PlayBillingText.PLAY_FAILED)
        assertEquals("Try again", PlayBillingText.TRY_AGAIN)
        assertEquals("Check now", PlayBillingText.CHECK_NOW)
        assertEquals("Redeem voucher", PlayBillingText.REDEEM_VOUCHER)
        assertEquals("Payment pending", PlayBillingText.PAYMENT_PENDING_SECTION)
    }

    @Test
    fun `BL-18 the receipt uses the expiry date in IST`() {
        assertEquals("200 credits added. Use by 19 Feb 2027.", PlayBillingText.receipt(200, "2027-02-19T18:29:59.999Z"))
        // End of the IST day 19 Feb is 18:29:59 UTC; one second later is 20 Feb in IST.
        assertEquals("200 credits added. Use by 20 Feb 2027.", PlayBillingText.receipt(200, "2027-02-19T18:30:00Z"))
        assertEquals("200 credits added. Use by 19 Feb 2027.", PlayBillingText.receipt(200, "2027-02-19T23:59:59+05:30"))
    }

    @Test
    fun `BL-18 the receipt for one and for thousands of credits`() {
        assertEquals("1 credit added. Use by 19 Feb 2027.", PlayBillingText.receipt(1, "2027-02-19T10:00:00Z"))
        assertEquals("1,000 credits added. Use by 19 Feb 2027.", PlayBillingText.receipt(1_000, "2027-02-19T10:00:00Z"))
    }

    // ---------- BL-21 pending section ----------

    @Test
    fun `BL-21 pending row title from the pack table or the product id`() {
        val packs = listOf(p30, p200, p500)
        assertEquals("200 credits", PlayBillingText.pendingTitle("credits_200", packs))
        assertEquals("30 credits", PlayBillingText.pendingTitle("credits_trial_30", packs))
        assertEquals("credits_old_99", PlayBillingText.pendingTitle("credits_old_99", packs))
        assertEquals("credits_200", PlayBillingText.pendingTitle("credits_200", emptyList()))
    }

    @Test
    fun `BL-21 pending since line uses the IST day`() {
        assertEquals(
            "Waiting for Google Play to confirm the payment since 21 Dec",
            PlayBillingText.pendingSince(Instant.parse("2026-12-21T05:00:00Z")),
        )
        assertEquals(
            "Waiting for Google Play to confirm the payment since 21 Dec",
            PlayBillingText.pendingSince(Instant.parse("2026-12-20T18:30:00Z")),
        )
        assertEquals(
            "Waiting for Google Play to confirm the payment since 20 Dec",
            PlayBillingText.pendingSince(Instant.parse("2026-12-20T18:29:59Z")),
        )
        assertEquals(
            "Waiting for Google Play to confirm the payment since 1 Jan",
            PlayBillingText.pendingSince(Instant.parse("2026-12-31T20:00:00Z")),
        )
    }

    // ---------- BL-22 owed line ----------

    @Test
    fun `BL-22 less than one credit of debt shows nothing`() {
        assertNull(PlayBillingText.owedLine(0))
        assertNull(PlayBillingText.owedLine(400_000)) // 0.4 credits
        assertNull(PlayBillingText.owedLine(999_999))
        assertNull(PlayBillingText.owedLine(-5_000_000))
    }

    @Test
    fun `BL-22 debt rounds up to whole credits`() {
        assertEquals("150 credits owed. New credits repay this first.", PlayBillingText.owedLine(149_200_000))
        assertEquals("150 credits owed. New credits repay this first.", PlayBillingText.owedLine(150_000_000))
        assertEquals("2 credits owed. New credits repay this first.", PlayBillingText.owedLine(1_000_001))
    }

    @Test
    fun `BL-22 exactly one credit of debt shows the line`() {
        val line = PlayBillingText.owedLine(1_000_000)
        assertNotNull(line)
        assertTrue(line!!.endsWith(" owed. New credits repay this first."))
        assertTrue(line.startsWith("1 credit"))
    }

    @Test
    fun `BL-22 very large debt does not overflow`() {
        val line = PlayBillingText.owedLine(Long.MAX_VALUE)
        assertNotNull(line)
        assertFalse(line!!.startsWith("-"))
    }

    // ---------- BL-60 purchase wait ----------

    private fun integrity(extra: String) =
        """{"balanceMicro":0,"integrity":{"cloudProjectNumber":"123456789012","aiWaitMs":800,"voucherWaitMs":2000$extra}}"""

    private fun purchaseWait(extra: String): Long =
        (IntegrityConfig.fromSummary(integrity(extra)) as IntegrityConfig.On).purchaseWaitMs

    @Test
    fun `BL-60 purchaseWaitMs missing is 2000`() {
        assertEquals(2_000L, purchaseWait(""))
    }

    @Test
    fun `BL-60 purchaseWaitMs is clamped to 100 to 3000`() {
        assertEquals(100L, purchaseWait(""","purchaseWaitMs":0"""))
        assertEquals(3_000L, purchaseWait(""","purchaseWaitMs":10000"""))
        assertEquals(100L, purchaseWait(""","purchaseWaitMs":100"""))
        assertEquals(3_000L, purchaseWait(""","purchaseWaitMs":3000"""))
        assertEquals(1_500L, purchaseWait(""","purchaseWaitMs":1500"""))
        assertEquals(100L, purchaseWait(""","purchaseWaitMs":-50"""))
    }

    @Test
    fun `BL-60 a non-integer purchaseWaitMs becomes 2000`() {
        assertEquals(2_000L, purchaseWait(""","purchaseWaitMs":"800""""))
        assertEquals(2_000L, purchaseWait(""","purchaseWaitMs":null"""))
        assertEquals(2_000L, purchaseWait(""","purchaseWaitMs":1.5"""))
        assertEquals(2_000L, purchaseWait(""","purchaseWaitMs":true"""))
    }

    @Test
    fun `BL-60 the play_purchase action uses the purchase wait`() {
        val on = IntegrityConfig.fromSummary(integrity(""","purchaseWaitMs":1200""")) as IntegrityConfig.On
        assertEquals(1_200L, on.waitMs(IntegrityAction.PLAY_PURCHASE))
        assertEquals(800L, on.waitMs(IntegrityAction.AI_REQUEST))
        assertEquals("play_purchase", IntegrityAction.PLAY_PURCHASE.wire)
    }

    // ---------- BL-61 request hash ----------

    @Test
    fun `BL-61 request hash vectors`() {
        assertEquals(
            "ba51ea2f784d3e82b5905303721d8197be6b519349900865402bd373b33409d6",
            IntegrityRequestHash.computeForPurchase("opaque-test-token-0001"),
        )
        assertEquals(
            "5edcb85cb32e2f94cf7d7471c8e0942ebd048b53ae42e32db3e4046d8d3ee13b",
            IntegrityRequestHash.computeForPurchase("opaque-test-token-0002"),
        )
    }

    @Test
    fun `BL-61 empty or missing token gives null`() {
        assertNull(IntegrityRequestHash.computeForPurchase(""))
        assertNull(IntegrityRequestHash.computeForPurchase(null))
    }

    @Test
    fun `BL-61 the token is used exactly as given`() {
        val plain = IntegrityRequestHash.computeForPurchase("opaque-test-token-0001")
        assertTrue(plain != IntegrityRequestHash.computeForPurchase(" opaque-test-token-0001"))
        assertTrue(plain != IntegrityRequestHash.computeForPurchase("OPAQUE-TEST-TOKEN-0001"))
        val long = IntegrityRequestHash.computeForPurchase("x".repeat(4_096))
        assertNotNull(long)
        assertTrue(Regex("^[0-9a-f]{64}$").matches(long!!))
    }
}
