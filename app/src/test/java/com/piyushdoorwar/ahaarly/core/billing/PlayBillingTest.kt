package com.piyushdoorwar.ahaarly.core.billing

import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayBillingConfigTest {
    private val ref = "kyuXtJ0Gg8pCS-4lemn_jUY3NlHbdL84CQJMDiD4vIY"
    private fun summary(playBilling: String?, pending: String? = null) = """{"balanceCredits":1,"lots":[],
        "today":{"usedMicro":0,"dailyCapMicro":10000000,"remainingCapMicro":10000000,"resetsAt":"2026-12-21T18:30:00Z"},
        "approximateCosts":{"available":false},"currentTermsVersion":"2026-12-22","termsAccepted":true""" +
        (if (playBilling == null) "" else ""","playBilling":$playBilling""") +
        (if (pending == null) "" else ""","pendingPurchases":$pending""") + "}"

    private fun billing(ref: String, packs: String) = """{"accountRef":"$ref","packs":$packs}"""
    private val goodPacks = """[{"productId":"credits_200","credits":200,"validityDays":60},
        {"productId":"credits_500","credits":500,"validityDays":90}]"""

    @Test fun `BL-09 a valid playBilling is Available with its reference and packs in order`() {
        assertEquals(
            PlayBillingConfig.Available(ref, listOf(CreditPack("credits_200", 200, 60), CreditPack("credits_500", 500, 90))),
            PlayBillingConfig.fromSummary(summary(billing(ref, goodPacks))),
        )
    }

    @Test fun `BL-09 missing or null playBilling is Unavailable`() {
        assertEquals(PlayBillingConfig.Unavailable, PlayBillingConfig.fromSummary(summary(null)))
        assertEquals(PlayBillingConfig.Unavailable, PlayBillingConfig.fromSummary(summary("null")))
        assertEquals(PlayBillingConfig.Unavailable, PlayBillingConfig.fromSummary("{"))
        assertEquals(PlayBillingConfig.Unavailable, PlayBillingConfig.fromSummary(summary("\"on\"")))
    }

    @Test fun `BL-09 a bad or 65-character reference is Unavailable, 64 characters is kept`() {
        listOf("", "has space", "plus+sign", "slash/", "a".repeat(65)).forEach {
            assertEquals(it, PlayBillingConfig.Unavailable, PlayBillingConfig.fromSummary(summary(billing(it, goodPacks))))
        }
        assertEquals(PlayBillingConfig.Unavailable,
            PlayBillingConfig.fromSummary(summary("""{"accountRef":42,"packs":$goodPacks}""")))
        val sixtyFour = "a".repeat(64)
        assertEquals(sixtyFour, (PlayBillingConfig.fromSummary(summary(billing(sixtyFour, goodPacks))) as PlayBillingConfig.Available).accountRef)
    }

    @Test fun `BL-09 one bad pack among good ones is dropped`() {
        val packs = """[{"productId":"credits_200","credits":200,"validityDays":60},
            {"productId":"Credits_X","credits":10,"validityDays":30},
            {"productId":"credits_0","credits":0,"validityDays":30},
            {"productId":"credits_big","credits":10001,"validityDays":30},
            {"productId":"credits_days","credits":5,"validityDays":366},
            {"productId":"credits_zero_days","credits":5,"validityDays":0},
            {"productId":"credits_str","credits":"5","validityDays":30},
            {"productId":"credits_frac","credits":2.5,"validityDays":30},
            "not an object",
            {"productId":"credits_10000","credits":10000,"validityDays":365}]"""
        assertEquals(
            PlayBillingConfig.Available(ref, listOf(CreditPack("credits_200", 200, 60), CreditPack("credits_10000", 10_000, 365))),
            PlayBillingConfig.fromSummary(summary(billing(ref, packs))),
        )
    }

    @Test fun `BL-09 all packs bad, or none, is Unavailable`() {
        assertEquals(PlayBillingConfig.Unavailable, PlayBillingConfig.fromSummary(summary(billing(ref,
            """[{"productId":"-bad","credits":200,"validityDays":60}]"""))))
        assertEquals(PlayBillingConfig.Unavailable, PlayBillingConfig.fromSummary(summary(billing(ref, "[]"))))
        assertEquals(PlayBillingConfig.Unavailable, PlayBillingConfig.fromSummary(summary("""{"accountRef":"$ref"}""")))
    }

    @Test fun `BL-09 a repeated product id keeps the first`() {
        val packs = """[{"productId":"credits_200","credits":200,"validityDays":60},
            {"productId":"credits_200","credits":999,"validityDays":90}]"""
        assertEquals(PlayBillingConfig.Available(ref, listOf(CreditPack("credits_200", 200, 60))),
            PlayBillingConfig.fromSummary(summary(billing(ref, packs))))
    }

    @Test fun `BL-09 the pending list is parsed separately and an invalid entry is dropped`() {
        val pending = """[{"productId":"credits_200","since":"2026-12-21T05:00:00Z"},
            {"productId":"credits_500"},
            {"productId":"BAD ID","since":"2026-12-21T05:00:00Z"},
            {"productId":"credits_500","since":"yesterday"},
            {"productId":"credits_trial_30","since":"2026-12-21T06:00:00Z"}]"""
        assertEquals(
            listOf(PendingPurchase("credits_200", Instant.parse("2026-12-21T05:00:00Z")),
                PendingPurchase("credits_trial_30", Instant.parse("2026-12-21T06:00:00Z"))),
            PendingPurchases.fromSummary(summary(null, pending)),
        )
        assertEquals(emptyList<PendingPurchase>(), PendingPurchases.fromSummary(summary(null)))
        assertEquals(emptyList<PendingPurchase>(), PendingPurchases.fromSummary(summary(null, "{}")))
        // The pending list does not depend on playBilling being offered.
        assertEquals(PlayBillingConfig.Unavailable, PlayBillingConfig.fromSummary(summary("null", pending)))
    }
}

class PackRowsTest {
    private fun offer(id: String, price: String = "₹500.00", token: String = "offer-$id") = PlayOffer(id, price, token)

    @Test fun `BL-13 a row for each product in both lists, with title, validity, price and token`() {
        val rows = PackRows.build(
            listOf(CreditPack("credits_200", 200, 60)),
            listOf(offer("credits_200")),
        )
        assertEquals(listOf(PackRow("credits_200", 200, "200 credits", "Use within 60 days", "₹500.00", "offer-credits_200")), rows)
        assertEquals("200 credits, use within 60 days, ₹500.00. Buy.", rows.single().accessibilityLabel)
    }

    @Test fun `BL-13 a product missing on either side is left out`() {
        val rows = PackRows.build(
            listOf(CreditPack("credits_200", 200, 60), CreditPack("credits_500", 500, 90)),
            listOf(offer("credits_200"), offer("credits_unknown")),
        )
        assertEquals(listOf("credits_200"), rows.map { it.productId })
        assertEquals(emptyList<PackRow>(), PackRows.build(emptyList(), listOf(offer("credits_200"))))
        assertEquals(emptyList<PackRow>(), PackRows.build(listOf(CreditPack("credits_200", 200, 60)), emptyList()))
    }

    @Test fun `BL-13 a blank price or offer token is left out`() {
        val packs = listOf(CreditPack("credits_200", 200, 60), CreditPack("credits_500", 500, 90))
        assertEquals(emptyList<PackRow>(), PackRows.build(packs, listOf(offer("credits_200", price = " "), offer("credits_500", token = ""))))
    }

    @Test fun `BL-13 rows are ordered by credits, then product id`() {
        val rows = PackRows.build(
            listOf(CreditPack("credits_500", 500, 90), CreditPack("b_200", 200, 60), CreditPack("a_200", 200, 60),
                CreditPack("credits_trial_30", 30, 30)),
            listOf(offer("credits_500"), offer("b_200"), offer("a_200"), offer("credits_trial_30")),
        )
        assertEquals(listOf("credits_trial_30", "a_200", "b_200", "credits_500"), rows.map { it.productId })
    }

    @Test fun `BL-13 1 credit, 1 day, and 1,000 credits`() {
        val rows = PackRows.build(
            listOf(CreditPack("one", 1, 1), CreditPack("thousand", 1_000, 30)),
            listOf(offer("one", "₹10.00"), offer("thousand")),
        )
        assertEquals(listOf("1 credit", "1,000 credits"), rows.map { it.title })
        assertEquals(listOf("Use within 1 day", "Use within 30 days"), rows.map { it.validityLine })
        assertEquals("1 credit, use within 1 day, ₹10.00. Buy.", rows.first().accessibilityLabel)
    }

    @Test fun `BL-13 the first offer Google returned for a product is used`() {
        val rows = PackRows.build(listOf(CreditPack("credits_200", 200, 60)),
            listOf(offer("credits_200", "₹500.00", "first"), offer("credits_200", "₹1.00", "second")))
        assertEquals("first", rows.single().offerToken)
    }
}

class PurchaseOutcomeTest {
    private val granted = """{"status":"granted","productId":"credits_200","credits":200,"expiresAt":"2027-02-19T18:29:59Z"}"""

    @Test fun `BL-17 200 granted is Granted and removes the entry`() {
        val outcome = PurchaseOutcome.fromResponse(200, granted)
        assertEquals(PurchaseOutcome.Granted(200, "2027-02-19T18:29:59Z"), outcome)
        assertTrue(outcome.final)
    }

    @Test fun `BL-17 200 pending is Pending and keeps the entry`() {
        val outcome = PurchaseOutcome.fromResponse(200, """{"status":"pending","productId":"credits_200"}""")
        assertEquals(PurchaseOutcome.Pending, outcome)
        assertFalse(outcome.final)
    }

    @Test fun `BL-17 200 cancelled is Cancelled and removes the entry`() {
        val outcome = PurchaseOutcome.fromResponse(200, """{"status":"cancelled"}""")
        assertEquals(PurchaseOutcome.Cancelled, outcome)
        assertTrue(outcome.final)
    }

    @Test fun `BL-17 200 other_account is OtherAccount and removes the entry`() {
        val outcome = PurchaseOutcome.fromResponse(200, """{"status":"other_account"}""")
        assertEquals(PurchaseOutcome.OtherAccount, outcome)
        assertTrue(outcome.final)
    }

    @Test fun `BL-17 200 rejected is Rejected with its reason and removes the entry`() {
        val outcome = PurchaseOutcome.fromResponse(200, """{"status":"rejected","reason":"unknown_product"}""")
        assertEquals(PurchaseOutcome.Rejected("unknown_product"), outcome)
        assertTrue(outcome.final)
    }

    @Test fun `BL-17 200 with another status or a body that does not parse is RetryLater and keeps the entry`() {
        listOf("""{"status":"voided"}""", """{"status":null}""", "{}", "not json", "", null, "[]",
            """{"status":"granted","credits":"200","expiresAt":"2027-02-19T18:29:59Z"}""",
            """{"status":"granted","credits":200}""",
        ).forEach {
            val outcome = PurchaseOutcome.fromResponse(200, it)
            assertEquals(it.toString(), PurchaseOutcome.RetryLater(), outcome)
            assertFalse(outcome.final)
        }
    }

    @Test fun `BL-17 400 is Rejected invalid_request and removes the entry`() {
        val outcome = PurchaseOutcome.fromResponse(400, """{"error":"invalid_request"}""")
        assertEquals(PurchaseOutcome.Rejected("invalid_request"), outcome)
        assertTrue(outcome.final)
    }

    @Test fun `BL-17 401 is SignInNeeded and keeps the entry`() {
        assertEquals(PurchaseOutcome.SignInNeeded, PurchaseOutcome.fromResponse(401, null))
        assertFalse(PurchaseOutcome.SignInNeeded.final)
    }

    @Test fun `BL-17 403 is NotAvailableForAccount and keeps the entry`() {
        assertEquals(PurchaseOutcome.NotAvailableForAccount, PurchaseOutcome.fromResponse(403, null))
        assertFalse(PurchaseOutcome.NotAvailableForAccount.final)
    }

    @Test fun `BL-17 429 is RetryLater after Retry-After seconds, else 60`() {
        assertEquals(PurchaseOutcome.RetryLater(120), PurchaseOutcome.fromResponse(429, null, "120"))
        assertEquals(PurchaseOutcome.RetryLater(60), PurchaseOutcome.fromResponse(429, null, null))
        assertEquals(PurchaseOutcome.RetryLater(60), PurchaseOutcome.fromResponse(429, null, "soon"))
        assertFalse(PurchaseOutcome.fromResponse(429, null, "120").final)
    }

    @Test fun `BL-17 503, other 5xx and no answer are RetryLater and keep the entry`() {
        listOf(503, 500, 502, null).forEach {
            val outcome = PurchaseOutcome.fromResponse(it, """{"error":"purchases_unavailable"}""")
            assertEquals(it.toString(), PurchaseOutcome.RetryLater(), outcome)
            assertFalse(outcome.final)
        }
    }
}

class BillingOutcomeTest {
    @Test fun `BL-20 each response code name maps as the spec says`() {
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
        )
        expected.forEach { (name, outcome) -> assertEquals(name, outcome, BillingOutcome.forLaunch(name)) }
    }

    @Test fun `BL-20 an unknown name, or none, is Failed`() {
        assertEquals(BillingOutcome.Failed, BillingOutcome.forLaunch("SOMETHING_NEW"))
        assertEquals(BillingOutcome.Failed, BillingOutcome.forLaunch(""))
        assertEquals(BillingOutcome.Failed, BillingOutcome.forLaunch(null))
    }

    @Test fun `BL-20 the library's codes have their reference page names`() {
        assertEquals("OK", BillingResponseNames.of(0))
        assertEquals("ITEM_ALREADY_OWNED", BillingResponseNames.of(7))
        assertEquals("NETWORK_ERROR", BillingResponseNames.of(12))
        assertEquals("FEATURE_NOT_SUPPORTED", BillingResponseNames.of(-2))
        assertEquals("SERVICE_TIMEOUT", BillingResponseNames.of(-3))
        assertNull(BillingResponseNames.of(99))
        assertEquals(BillingOutcome.Failed, BillingOutcome.forLaunch(BillingResponseNames.of(99)))
    }
}

class PurchaseSyncPlanTest {
    private val now = Instant.parse("2026-12-21T06:00:00Z")
    private fun ago(duration: Duration) = now.minus(duration)
    private fun play(token: String, state: PlayPurchaseState = PlayPurchaseState.PURCHASED, product: String = "credits_200") =
        PlayPurchase(token, product, state)
    private fun entry(token: String, firstSeen: Instant = ago(Duration.ofHours(1)), lastSent: Instant? = null,
        outcome: String? = null, product: String = "credits_200") = OutboxEntry(token, product, firstSeen, lastSent, outcome)

    @Test fun `BL-19 rule 1 Play purchases PURCHASED or PENDING are added and sent, others are not`() {
        val plan = PurchaseSyncPlan.plan(now,
            listOf(play("a"), play("b", PlayPurchaseState.PENDING), play("c", PlayPurchaseState.OTHER)), emptyList())
        assertEquals(listOf("a", "b"), plan.add.map { it.purchaseToken })
        assertTrue(plan.add.all { it.firstSeen == now && it.lastSent == null })
        assertEquals(listOf("a", "b"), plan.send.map { it.purchaseToken })
        assertEquals(emptyList<OutboxEntry>(), plan.drop)
    }

    @Test fun `BL-19 rule 1 an outbox entry Google Play no longer lists is still sent, and a listed one is not added twice`() {
        val plan = PurchaseSyncPlan.plan(now, listOf(play("listed")), listOf(entry("listed"), entry("gone")))
        assertEquals(emptyList<OutboxEntry>(), plan.add)
        assertEquals(setOf("listed", "gone"), plan.send.map { it.purchaseToken }.toSet())
    }

    @Test fun `BL-19 rule 2 entries first seen 14 days ago or more are dropped and not sent`() {
        val old = entry("old", firstSeen = ago(Duration.ofDays(14)))
        val young = entry("young", firstSeen = ago(Duration.ofDays(14).minusSeconds(1)))
        val plan = PurchaseSyncPlan.plan(now, emptyList(), listOf(old, young))
        assertEquals(listOf(old), plan.drop)
        assertEquals(listOf("young"), plan.send.map { it.purchaseToken })
    }

    @Test fun `BL-19 rule 3 a send less than 60 seconds ago is skipped, at 60 seconds it is sent`() {
        val recent = entry("recent", lastSent = ago(Duration.ofSeconds(59)), outcome = "retry_later")
        val edge = entry("edge", lastSent = ago(Duration.ofSeconds(60)), outcome = "retry_later")
        val plan = PurchaseSyncPlan.plan(now, emptyList(), listOf(recent, edge))
        assertEquals(listOf("edge"), plan.send.map { it.purchaseToken })
    }

    @Test fun `BL-19 rule 4 a Pending answer less than 15 minutes ago is skipped, at 15 minutes it is sent`() {
        val recent = entry("recent", lastSent = ago(Duration.ofMinutes(15).minusSeconds(1)), outcome = PurchaseOutcome.PENDING)
        val edge = entry("edge", lastSent = ago(Duration.ofMinutes(15)), outcome = PurchaseOutcome.PENDING)
        val notPending = entry("other", lastSent = ago(Duration.ofMinutes(2)), outcome = "retry_later")
        val plan = PurchaseSyncPlan.plan(now, emptyList(), listOf(recent, edge, notPending))
        assertEquals(setOf("edge", "other"), plan.send.map { it.purchaseToken }.toSet())
    }

    @Test fun `BL-19 rule 5 at most 10 are sent, oldest first seen first`() {
        val entries = (0 until 12).map { entry("t%02d".format(it), firstSeen = ago(Duration.ofHours(12L - it))) }
        val plan = PurchaseSyncPlan.plan(now, emptyList(), entries.reversed())
        assertEquals((0 until 10).map { "t%02d".format(it) }, plan.send.map { it.purchaseToken })
    }

    @Test fun `BL-19 a new Play purchase is sent after older outbox entries`() {
        val plan = PurchaseSyncPlan.plan(now, listOf(play("new")), listOf(entry("older")))
        assertEquals(listOf("older", "new"), plan.send.map { it.purchaseToken })
    }
}

class PlayBillingTextTest {
    @Test fun `BL-18 the receipt gives the credits and the expiry date in IST`() {
        assertEquals("200 credits added. Use by 19 Feb 2027.", PlayBillingText.receipt(200, "2027-02-19T18:29:59Z"))
        // 23:59 IST on 19 Feb is still 19 Feb, though it is 18:29 UTC.
        assertEquals("1,000 credits added. Use by 20 Feb 2027.", PlayBillingText.receipt(1_000, "2027-02-19T18:30:00Z"))
    }

    @Test fun `BL-22 0,4 credits of debt shows nothing, 149,2 shows 150 credits owed`() {
        assertNull(PlayBillingText.owedLine(400_000))
        assertNull(PlayBillingText.owedLine(0))
        assertNull(PlayBillingText.owedLine(999_999))
        assertEquals("150 credits owed. New credits repay this first.", PlayBillingText.owedLine(149_200_000))
        assertEquals("150 credits owed. New credits repay this first.", PlayBillingText.owedLine(150_000_000))
        assertEquals("1 credit owed. New credits repay this first.", PlayBillingText.owedLine(1_000_000))
    }

    @Test fun `BL-21 a pending row names the pack, or the product id when unknown, and the day it started`() {
        val packs = listOf(CreditPack("credits_200", 200, 60))
        assertEquals("200 credits", PlayBillingText.pendingTitle("credits_200", packs))
        assertEquals("credits_900", PlayBillingText.pendingTitle("credits_900", packs))
        assertEquals("Waiting for Google Play to confirm the payment since 21 Dec",
            PlayBillingText.pendingSince(Instant.parse("2026-12-21T05:00:00Z")))
        // 20 Dec 19:00 UTC is 21 Dec 00:30 IST.
        assertEquals("Waiting for Google Play to confirm the payment since 21 Dec",
            PlayBillingText.pendingSince(Instant.parse("2026-12-20T19:00:00Z")))
    }

    @Test fun `BL-18 the page's words appear exactly`() {
        assertEquals("Paid through Google Play. Credits have no cash value and can't be refunded except as Google Play or the law requires.", PlayBillingText.PAID_THROUGH)
        assertEquals("Accept the updated Terms of Service to buy credits.", PlayBillingText.TERMS_REASON)
        assertEquals("Google Play took your payment. Ahaarly will add your credits as soon as it can be reached, usually within a few minutes.", PlayBillingText.PAID_NOT_ADDED)
        assertEquals("These credits couldn't be added. If you were charged, Google Play refunds a purchase that isn't completed after 3 days.", PlayBillingText.REJECTED)
    }
}

class PurchaseOutboxCodecTest {
    @Test fun `BL-16 the outbox round-trips and an unreadable one is empty`() {
        val entries = listOf(
            OutboxEntry("tok-1", "credits_200", Instant.parse("2026-12-21T05:00:00Z")),
            OutboxEntry("tok-2", "credits_500", Instant.parse("2026-12-21T05:01:00Z"), Instant.parse("2026-12-21T05:02:00Z"), "pending"),
        )
        assertEquals(entries, PurchaseOutboxCodec.decode(PurchaseOutboxCodec.encode(entries)))
        assertEquals(emptyList<OutboxEntry>(), PurchaseOutboxCodec.decode("{"))
        assertEquals(emptyList<OutboxEntry>(), PurchaseOutboxCodec.decode(null))
        assertEquals(1, PurchaseOutboxCodec.decode("""[{"purchaseToken":"t","productId":"p","firstSeen":1},{"productId":"x"}]""").size)
    }

    @Test fun `BL-24 the token never shows in toString`() {
        assertFalse(OutboxEntry("secret-token", "credits_200", Instant.EPOCH).toString().contains("secret-token"))
        assertFalse(PlayPurchase("secret-token", "credits_200", PlayPurchaseState.PURCHASED).toString().contains("secret-token"))
    }
}
