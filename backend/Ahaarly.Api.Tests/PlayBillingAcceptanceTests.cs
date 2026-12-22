using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using Ahaarly.Api.Credits;

namespace Ahaarly.Api.Tests;

/// <summary>
/// Tester's black-box acceptance tests for spec 43 (Play Billing credit packs), written from the
/// spec, its test vectors and tables, and the declarations only.
/// </summary>
public sealed class PlayBillingAcceptanceTests
{
    private const long Micro = 1_000_000;
    private static readonly TimeSpan Ist = TimeSpan.FromHours(5.5);

    // ---------- BL-05 effective state ----------

    [Theory]
    [InlineData("off", false, false, "Off")]
    [InlineData("off", true, true, "Off")]
    [InlineData("off", true, false, "Off")]
    [InlineData("testers", true, true, "Testers")]
    [InlineData("testers", false, true, "NotConfigured")]
    [InlineData("testers", true, false, "NotConfigured")]
    [InlineData("testers", false, false, "NotConfigured")]
    [InlineData("on", true, true, "On")]
    [InlineData("on", false, true, "NotConfigured")]
    [InlineData("on", true, false, "NotConfigured")]
    [InlineData("on", false, false, "NotConfigured")]
    public void BL_05_effective_state(string setting, bool serviceAccountReadable, bool secretValid, string expected)
    {
        var state = PlayBillingState.Effective(setting, serviceAccountReadable, secretValid);
        Assert.Equal(Enum.Parse<PlayBillingEffectiveState>(expected), state);
    }

    // ---------- BL-05a who is offered packs ----------

    private static bool Offered(string state, string? email, string[] testers, bool blocked) =>
        PlayBillingState.IsOffered(Enum.Parse<PlayBillingEffectiveState>(state), email, testers, blocked);

    [Fact]
    public void BL_05a_on_offers_everyone_not_blocked()
    {
        Assert.True(Offered("On", "someone@example.com", [], false));
        Assert.True(Offered("On", "someone@example.com", ["other@example.com"], false));
        Assert.False(Offered("On", "someone@example.com", [], true));
    }

    [Fact]
    public void BL_05a_testers_offers_only_listed_emails()
    {
        Assert.True(Offered("Testers", "tester@example.com", ["tester@example.com"], false));
        Assert.False(Offered("Testers", "someone@example.com", ["tester@example.com"], false));
        Assert.False(Offered("Testers", "tester@example.com", [], false));
        Assert.False(Offered("Testers", null, ["tester@example.com"], false));
        Assert.False(Offered("Testers", "tester@example.com", ["tester@example.com"], true));
    }

    [Fact]
    public void BL_05a_tester_match_ignores_case_and_spaces()
    {
        Assert.True(Offered("Testers", "  Tester@Example.COM ", ["tester@example.com"], false));
        Assert.True(Offered("Testers", "tester@example.com", [" TESTER@EXAMPLE.com  "], false));
        // HA-45: no Gmail dot or plus folding.
        Assert.False(Offered("Testers", "te.ster@example.com", ["tester@example.com"], false));
        Assert.False(Offered("Testers", "tester+x@example.com", ["tester@example.com"], false));
    }

    [Fact]
    public void BL_05a_off_and_not_configured_offer_nobody()
    {
        foreach (var state in new[] { "Off", "NotConfigured" })
        {
            Assert.False(Offered(state, "tester@example.com", ["tester@example.com"], false));
            Assert.False(Offered(state, "someone@example.com", [], false));
        }
    }

    // ---------- BL-06 pack table ----------

    private static PlayPackTableSnapshot Version(int number, params PlayPackSnapshot[] packs) =>
        new(number, new DateTimeOffset(2026, 12, number, 0, 0, 0, TimeSpan.Zero), "operator", "reason", packs);

    [Fact]
    public void BL_06_version_1_is_HA_51_and_valid()
    {
        var initial = PlayPackCatalog.Initial;
        Assert.Equal(3, initial.Length);
        Assert.Equal(new PlayPackSnapshot("credits_trial_30", 30, 30, true), initial[0]);
        Assert.Equal(new PlayPackSnapshot("credits_200", 200, 60, true), initial[1]);
        Assert.Equal(new PlayPackSnapshot("credits_500", 500, 90, true), initial[2]);
        Assert.Empty(PlayPackCatalog.Validate(initial));
    }

    [Theory]
    [InlineData("credits_200", 200, 60, true)]
    [InlineData("a", 1, 30, true)]
    [InlineData("0pack.v2_x", 10000, 90, true)]
    [InlineData("credits_200", 0, 60, false)]
    [InlineData("credits_200", -1, 60, false)]
    [InlineData("credits_200", 10001, 60, false)]
    [InlineData("credits_200", 200, 45, false)]
    [InlineData("credits_200", 200, 0, false)]
    [InlineData("credits_200", 200, 365, false)]
    [InlineData("Credits_200", 200, 60, false)]
    [InlineData("_credits", 200, 60, false)]
    [InlineData(".credits", 200, 60, false)]
    [InlineData("credits-200", 200, 60, false)]
    [InlineData("credits 200", 200, 60, false)]
    [InlineData("", 200, 60, false)]
    public void BL_06_validation_of_each_field(string productId, int credits, int validityDays, bool valid)
    {
        var errors = PlayPackCatalog.Validate([new PlayPackSnapshot(productId, credits, validityDays, true)]);
        Assert.Equal(valid, errors.Count == 0);
    }

    [Fact]
    public void BL_06_product_id_length_edge()
    {
        Assert.Empty(PlayPackCatalog.Validate([new PlayPackSnapshot("a" + new string('b', 63), 10, 30, true)]));
        Assert.NotEmpty(PlayPackCatalog.Validate([new PlayPackSnapshot("a" + new string('b', 64), 10, 30, true)]));
    }

    [Fact]
    public void BL_06_a_product_id_appears_once_per_version()
    {
        var errors = PlayPackCatalog.Validate(
        [
            new PlayPackSnapshot("credits_200", 200, 60, true),
            new PlayPackSnapshot("credits_200", 300, 90, false),
        ]);
        Assert.NotEmpty(errors);
    }

    [Fact]
    public void BL_06_an_inactive_pack_is_not_offered_and_order_is_kept()
    {
        var v1 = Version(1, PlayPackCatalog.Initial);
        var v2 = Version(2,
            new PlayPackSnapshot("credits_500", 500, 90, true),
            new PlayPackSnapshot("credits_200", 200, 60, false),
            new PlayPackSnapshot("credits_trial_30", 30, 30, true));
        var offered = PlayPackCatalog.Offered([v1, v2]);
        Assert.Equal(new[] { "credits_500", "credits_trial_30" }, offered.Select(p => p.ProductId).ToArray());
        Assert.Equal(2, PlayPackCatalog.Active([v1, v2])?.Version);
        Assert.Equal(2, PlayPackCatalog.Active([v2, v1])?.Version);
    }

    [Fact]
    public void BL_06_grant_lookup_for_an_active_product_uses_the_active_version()
    {
        var v1 = Version(1, PlayPackCatalog.Initial);
        var v2 = Version(2, new PlayPackSnapshot("credits_200", 250, 90, true));
        var pack = PlayPackCatalog.ForGrant([v1, v2], "credits_200");
        Assert.NotNull(pack);
        Assert.Equal(250, pack.Credits);
        Assert.Equal(90, pack.ValidityDays);
    }

    [Fact]
    public void BL_06_grant_lookup_for_a_withdrawn_product_uses_the_newest_version_defining_it()
    {
        var v1 = Version(1, PlayPackCatalog.Initial);
        var v2 = Version(2,
            new PlayPackSnapshot("credits_trial_30", 30, 30, true),
            new PlayPackSnapshot("credits_200", 220, 60, true));
        var v3 = Version(3, new PlayPackSnapshot("credits_trial_30", 30, 30, true));
        var pack = PlayPackCatalog.ForGrant([v1, v2, v3], "credits_200");
        Assert.NotNull(pack);
        Assert.Equal(220, pack.Credits);
        var old500 = PlayPackCatalog.ForGrant([v1, v2, v3], "credits_500");
        Assert.NotNull(old500);
        Assert.Equal(500, old500.Credits);
        Assert.Equal(90, old500.ValidityDays);
    }

    [Fact]
    public void BL_06_grant_lookup_for_a_product_inactive_in_the_active_version_still_grants()
    {
        var v1 = Version(1, PlayPackCatalog.Initial);
        var v2 = Version(2, new PlayPackSnapshot("credits_200", 200, 60, false));
        var pack = PlayPackCatalog.ForGrant([v1, v2], "credits_200");
        Assert.NotNull(pack);
        Assert.Equal(200, pack.Credits);
        Assert.Equal(60, pack.ValidityDays);
    }

    [Fact]
    public void BL_06_grant_lookup_for_an_unknown_product_is_null()
    {
        var v1 = Version(1, PlayPackCatalog.Initial);
        Assert.Null(PlayPackCatalog.ForGrant([v1], "credits_9999"));
        Assert.Null(PlayPackCatalog.ForGrant([], "credits_200"));
    }

    [Fact]
    public void BL_33_known_product_ids_cover_every_version()
    {
        var v1 = Version(1, PlayPackCatalog.Initial);
        var v2 = Version(2, new PlayPackSnapshot("credits_1000", 1000, 90, true));
        var known = PlayPackCatalog.KnownProductIds([v1, v2]);
        Assert.Equal(4, known.Count);
        Assert.Contains("credits_trial_30", known);
        Assert.Contains("credits_200", known);
        Assert.Contains("credits_500", known);
        Assert.Contains("credits_1000", known);
    }

    // ---------- BL-08 account reference ----------

    private static byte[] VectorSecret() => Convert.FromBase64String("AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=");

    [Fact]
    public void BL_08_vector_secret_is_bytes_0_to_31()
    {
        Assert.Equal(Enumerable.Range(0, 32).Select(i => (byte)i).ToArray(), VectorSecret());
    }

    [Fact]
    public void BL_08_ref_key_vector()
    {
        Assert.Equal(
            "b7e5cb549851295d2f03bdbdb91b2d4b44a5de72341cec1dce4d9d8f47a59a3c",
            Convert.ToHexStringLower(PlayBillingKeys.RefKey(VectorSecret())));
    }

    [Theory]
    [InlineData("0192f3a4-5b6c-7d8e-9f01-23456789abcd", "kyuXtJ0Gg8pCS-4lemn_jUY3NlHbdL84CQJMDiD4vIY")]
    [InlineData("0192F3A4-5B6C-7D8E-9F01-23456789ABCD", "kyuXtJ0Gg8pCS-4lemn_jUY3NlHbdL84CQJMDiD4vIY")]
    [InlineData("00000000-0000-0000-0000-000000000001", "jPSiCdlJoz6rOIadloKmT2jB70QFU2DQhym4bNp8oMQ")]
    public void BL_08_account_ref_vectors(string accountId, string expected)
    {
        var refKey = PlayBillingKeys.RefKey(VectorSecret());
        var accountRef = PlayBillingKeys.AccountRef(refKey, Guid.Parse(accountId));
        Assert.Equal(expected, accountRef);
        Assert.Equal(43, accountRef.Length);
        Assert.Matches("^[A-Za-z0-9_-]{43}$", accountRef);
    }

    [Fact]
    public void BL_38_token_key_is_hkdf_with_its_own_info()
    {
        var expected = HKDF.DeriveKey(HashAlgorithmName.SHA256, VectorSecret(), 32, Array.Empty<byte>(), Encoding.UTF8.GetBytes("ahaarly-play-token-v1"));
        var tokenKey = PlayBillingKeys.TokenKey(VectorSecret());
        Assert.Equal(expected, tokenKey);
        Assert.NotEqual(PlayBillingKeys.RefKey(VectorSecret()), tokenKey);
    }

    // ---------- BL-30 body checks ----------

    [Theory]
    [InlineData("credits_200", true)]
    [InlineData("a", true)]
    [InlineData("Credits_200", false)]
    [InlineData("credits-200", false)]
    [InlineData("", false)]
    [InlineData(null, false)]
    public void BL_30_product_id_check(string? productId, bool valid)
    {
        Assert.Equal(valid, PlayPurchaseRules.IsValidProductId(productId));
    }

    [Fact]
    public void BL_30_purchase_token_check()
    {
        Assert.True(PlayPurchaseRules.IsValidToken("opaque-test-token-0001"));
        Assert.True(PlayPurchaseRules.IsValidToken("!"));
        Assert.True(PlayPurchaseRules.IsValidToken("~"));
        Assert.True(PlayPurchaseRules.IsValidToken(new string('x', 4_096)));
        Assert.False(PlayPurchaseRules.IsValidToken(new string('x', 4_097)));
        Assert.False(PlayPurchaseRules.IsValidToken(""));
        Assert.False(PlayPurchaseRules.IsValidToken(null));
        Assert.False(PlayPurchaseRules.IsValidToken("has space"));
        Assert.False(PlayPurchaseRules.IsValidToken("tab\there"));
        Assert.False(PlayPurchaseRules.IsValidToken("line\nbreak"));
        Assert.False(PlayPurchaseRules.IsValidToken("caf\u00e9"));
        Assert.False(PlayPurchaseRules.IsValidToken("del\u007f"));
        Assert.Equal(4_096, PlayPurchaseRules.MaxTokenLength);
    }

    // ---------- BL-31 token hash, BL-38 token cipher ----------

    [Theory]
    [InlineData("opaque-test-token-0001", "ef9335818bf0cb8a3da1945429e9f8ce91ef2085cbcc56f905f56e021d43f50a")]
    [InlineData("opaque-test-token-0002", "6d9cef1a567d1461ea19b4737f837a1ed2c50ca1e0f57407d4a8456a58af6fa9")]
    public void BL_31_token_hash_vectors(string token, string expected)
    {
        Assert.Equal(expected, PlayBillingKeys.TokenHash(token));
    }

    [Fact]
    public void BL_38_round_trip()
    {
        var key = PlayBillingKeys.TokenKey(VectorSecret());
        const string token = "opaque-test-token-0001";
        var hash = PlayBillingKeys.TokenHash(token);
        var sealedToken = PlayBillingKeys.Encrypt(key, hash, token);
        Assert.DoesNotContain(token, Encoding.UTF8.GetString(sealedToken), StringComparison.Ordinal);
        Assert.Equal(token, PlayBillingKeys.Decrypt(key, hash, sealedToken));
    }

    [Fact]
    public void BL_38_a_fresh_nonce_each_time()
    {
        var key = PlayBillingKeys.TokenKey(VectorSecret());
        var hash = PlayBillingKeys.TokenHash("t");
        Assert.NotEqual(PlayBillingKeys.Encrypt(key, hash, "t"), PlayBillingKeys.Encrypt(key, hash, "t"));
    }

    [Fact]
    public void BL_38_wrong_hash_as_associated_data_fails()
    {
        var key = PlayBillingKeys.TokenKey(VectorSecret());
        var sealedToken = PlayBillingKeys.Encrypt(key, PlayBillingKeys.TokenHash("opaque-test-token-0001"), "opaque-test-token-0001");
        Assert.Null(PlayBillingKeys.Decrypt(key, PlayBillingKeys.TokenHash("opaque-test-token-0002"), sealedToken));
    }

    [Fact]
    public void BL_38_wrong_key_or_damaged_ciphertext_fails()
    {
        var key = PlayBillingKeys.TokenKey(VectorSecret());
        var hash = PlayBillingKeys.TokenHash("opaque-test-token-0001");
        var sealedToken = PlayBillingKeys.Encrypt(key, hash, "opaque-test-token-0001");
        var otherKey = PlayBillingKeys.TokenKey(Enumerable.Repeat((byte)7, 32).ToArray());
        Assert.Null(PlayBillingKeys.Decrypt(otherKey, hash, sealedToken));
        var damaged = (byte[])sealedToken.Clone();
        damaged[^1] ^= 0x01;
        Assert.Null(PlayBillingKeys.Decrypt(key, hash, damaged));
        Assert.Null(PlayBillingKeys.Decrypt(key, hash, null));
        Assert.Null(PlayBillingKeys.Decrypt(key, hash, Array.Empty<byte>()));
    }

    // ---------- BL-32 reading Google's answer ----------

    [Fact]
    public void BL_32_reads_the_listed_fields()
    {
        const string json = """
            {
              "kind": "androidpublisher#productPurchaseV2",
              "productLineItem": [{"productId": "credits_200", "productOfferDetails": {"quantity": 2, "offerId": "x"}}],
              "purchaseStateContext": {"purchaseState": "PURCHASED"},
              "testPurchaseContext": {"fopType": "TEST"},
              "orderId": "GPA.0000-0000-0000-00000",
              "obfuscatedExternalAccountId": "kyuXtJ0Gg8pCS-4lemn_jUY3NlHbdL84CQJMDiD4vIY",
              "regionCode": "IN",
              "purchaseCompletionTime": "2026-12-21T05:00:00Z",
              "acknowledgementState": "ACKNOWLEDGEMENT_STATE_PENDING",
              "unknownField": {"a": 1}
            }
            """;
        using var doc = JsonDocument.Parse(json);
        var view = PlayPurchaseView.Parse(doc.RootElement);
        Assert.NotNull(view);
        Assert.Equal("PURCHASED", view.PurchaseState);
        var item = Assert.Single(view.LineItems);
        Assert.Equal("credits_200", item.ProductId);
        Assert.Equal(2, item.Quantity);
        Assert.Equal("kyuXtJ0Gg8pCS-4lemn_jUY3NlHbdL84CQJMDiD4vIY", view.ObfuscatedAccountId);
        Assert.Equal("GPA.0000-0000-0000-00000", view.OrderId);
        Assert.Equal("IN", view.RegionCode);
        Assert.Equal(new DateTimeOffset(2026, 12, 21, 5, 0, 0, TimeSpan.Zero), view.PurchaseCompletedAt);
        Assert.True(view.IsTestPurchase);
        Assert.Equal("ACKNOWLEDGEMENT_STATE_PENDING", view.AcknowledgementState);
    }

    [Fact]
    public void BL_32_no_purchase_state_is_no_view()
    {
        using var doc = JsonDocument.Parse("""{"productLineItem": [{"productId": "credits_200", "productOfferDetails": {"quantity": 1}}]}""");
        Assert.Null(PlayPurchaseView.Parse(doc.RootElement));
    }

    [Fact]
    public void BL_32_a_real_purchase_without_test_context_is_not_a_test()
    {
        using var doc = JsonDocument.Parse("""
            {"productLineItem": [{"productId": "credits_200", "productOfferDetails": {"quantity": 1}}],
             "purchaseStateContext": {"purchaseState": "PENDING"}}
            """);
        var view = PlayPurchaseView.Parse(doc.RootElement);
        Assert.NotNull(view);
        Assert.Equal("PENDING", view.PurchaseState);
        Assert.False(view.IsTestPurchase);
        Assert.Null(view.ObfuscatedAccountId);
        Assert.Null(view.OrderId);
    }

    // ---------- BL-33 decision ----------

    private static readonly Guid Submitter = Guid.Parse("0192f3a4-5b6c-7d8e-9f01-23456789abcd");
    private static readonly Guid Owner = Guid.Parse("00000000-0000-0000-0000-000000000001");
    private static readonly IReadOnlySet<string> Known = new HashSet<string>(StringComparer.Ordinal) { "credits_trial_30", "credits_200", "credits_500" };
    private const string Ref = "kyuXtJ0Gg8pCS-4lemn_jUY3NlHbdL84CQJMDiD4vIY";

    private static PlayPurchaseView View(string state, string? accountRef = Ref, params PlayLineItem[] items) =>
        new(state, items.Length == 0 ? new[] { new PlayLineItem("credits_200", 1) } : items, accountRef, "GPA.1", "IN",
            new DateTimeOffset(2026, 12, 21, 5, 0, 0, TimeSpan.Zero), false, "ACKNOWLEDGEMENT_STATE_PENDING");

    [Fact]
    public void BL_33_rule_1_pending()
    {
        Assert.IsType<PlayDecision.Pending>(PlayPurchaseDecision.Decide(View("PENDING"), Submitter, Owner, Known));
        // Before the line item checks.
        Assert.IsType<PlayDecision.Pending>(PlayPurchaseDecision.Decide(
            View("PENDING", Ref, new PlayLineItem("x", 1), new PlayLineItem("y", 1)), Submitter, Owner, Known));
    }

    [Fact]
    public void BL_33_rule_2_cancelled()
    {
        Assert.IsType<PlayDecision.Cancelled>(PlayPurchaseDecision.Decide(View("CANCELLED"), Submitter, Owner, Known));
        Assert.IsType<PlayDecision.Cancelled>(PlayPurchaseDecision.Decide(
            View("CANCELLED", null, new PlayLineItem("unknown_x", 0)), null, null, Known));
    }

    [Theory]
    [InlineData("PURCHASE_STATE_UNSPECIFIED")]
    [InlineData("")]
    [InlineData("purchased")]
    public void BL_33_rule_3_other_state_is_verify_failed(string state)
    {
        Assert.IsType<PlayDecision.VerifyFailed>(PlayPurchaseDecision.Decide(
            View(state, Ref, new PlayLineItem("credits_200", 1), new PlayLineItem("credits_500", 1)), Submitter, Owner, Known));
    }

    [Fact]
    public void BL_33_rule_4_not_exactly_one_line_item()
    {
        var two = View("PURCHASED", Ref, new PlayLineItem("credits_200", 1), new PlayLineItem("credits_500", 1));
        Assert.Equal(new PlayDecision.Reject("multiple_line_items"), PlayPurchaseDecision.Decide(two, Submitter, Owner, Known));
        var none = new PlayPurchaseView("PURCHASED", [], Ref, null, null, null, false, null);
        Assert.Equal(new PlayDecision.Reject("multiple_line_items"), PlayPurchaseDecision.Decide(none, Submitter, Owner, Known));
    }

    [Fact]
    public void BL_33_rule_5_unknown_product_before_quantity()
    {
        Assert.Equal(new PlayDecision.Reject("unknown_product"), PlayPurchaseDecision.Decide(
            View("PURCHASED", Ref, new PlayLineItem("credits_9999", 1)), Submitter, Owner, Known));
        Assert.Equal(new PlayDecision.Reject("unknown_product"), PlayPurchaseDecision.Decide(
            View("PURCHASED", Ref, new PlayLineItem("credits_9999", 0)), Submitter, Owner, Known));
        Assert.Equal(new PlayDecision.Reject("unknown_product"), PlayPurchaseDecision.Decide(
            View("PURCHASED", Ref, new PlayLineItem(null, 1)), Submitter, Owner, Known));
    }

    [Theory]
    [InlineData(0)]
    [InlineData(-1)]
    public void BL_33_rule_6_quantity_below_one(int quantity)
    {
        Assert.Equal(new PlayDecision.Reject("invalid_quantity"), PlayPurchaseDecision.Decide(
            View("PURCHASED", Ref, new PlayLineItem("credits_200", quantity)), Submitter, Owner, Known));
        // Before the account rules.
        Assert.Equal(new PlayDecision.Reject("invalid_quantity"), PlayPurchaseDecision.Decide(
            View("PURCHASED", Ref, new PlayLineItem("credits_200", quantity)), null, null, Known));
    }

    [Fact]
    public void BL_33_rule_7_reference_owner_gets_the_grant()
    {
        PlayDecision same = new PlayDecision.Grant(Owner, "credits_200", 1, false);
        Assert.Equal(same, PlayPurchaseDecision.Decide(View("PURCHASED"), Owner, Owner, Known));
        PlayDecision other = new PlayDecision.Grant(Owner, "credits_200", 1, true);
        Assert.Equal(other, PlayPurchaseDecision.Decide(View("PURCHASED"), Submitter, Owner, Known));
        PlayDecision notification = new PlayDecision.Grant(Owner, "credits_200", 1, false);
        Assert.Equal(notification, PlayPurchaseDecision.Decide(View("PURCHASED"), null, Owner, Known));
        PlayDecision two = new PlayDecision.Grant(Owner, "credits_500", 2, false);
        Assert.Equal(two, PlayPurchaseDecision.Decide(View("PURCHASED", Ref, new PlayLineItem("credits_500", 2)), Owner, Owner, Known));
    }

    [Fact]
    public void BL_33_rule_8_reference_without_owner_is_no_account()
    {
        Assert.Equal(new PlayDecision.Reject("no_account"), PlayPurchaseDecision.Decide(View("PURCHASED"), Submitter, null, Known));
        Assert.Equal(new PlayDecision.Reject("no_account"), PlayPurchaseDecision.Decide(View("PURCHASED"), null, null, Known));
    }

    [Fact]
    public void BL_33_rule_9_no_reference_grants_the_submitter()
    {
        PlayDecision expected = new PlayDecision.Grant(Submitter, "credits_200", 1, false);
        Assert.Equal(expected, PlayPurchaseDecision.Decide(View("PURCHASED", null), Submitter, null, Known));
    }

    [Fact]
    public void BL_33_rule_10_no_reference_and_no_submitter_is_unclaimed()
    {
        Assert.IsType<PlayDecision.Unclaimed>(PlayPurchaseDecision.Decide(View("PURCHASED", null), null, null, Known));
    }

    [Fact]
    public void BL_33_reject_reasons_are_the_BL_37_words()
    {
        Assert.Equal("no_account", PlayRejectReasons.NoAccount);
        Assert.Equal("unknown_product", PlayRejectReasons.UnknownProduct);
        Assert.Equal("multiple_line_items", PlayRejectReasons.MultipleLineItems);
        Assert.Equal("invalid_quantity", PlayRejectReasons.InvalidQuantity);
        Assert.Equal("invalid_token", PlayRejectReasons.InvalidToken);
    }

    // ---------- BL-40 push token claims ----------

    private const string Audience = "https://ahaarly.com/api/play/rtdn";
    private const string PushEmail = "rtdn-push@ahaarly-billing.iam.gserviceaccount.com";
    private static readonly DateTimeOffset Now = new(2026, 12, 21, 10, 0, 0, TimeSpan.Zero);

    private static RtdnClaims Claims(
        string[]? audiences = null,
        string? issuer = "https://accounts.google.com",
        string? email = PushEmail,
        bool? emailVerified = true,
        long? exp = null) =>
        new(audiences ?? new[] { Audience }, issuer, email, emailVerified, exp ?? Now.AddMinutes(30).ToUnixTimeSeconds());

    [Fact]
    public void BL_40_valid_claims_pass()
    {
        Assert.True(RtdnTokenCheck.Validate(Claims(), Audience, PushEmail, Now));
        Assert.True(RtdnTokenCheck.Validate(Claims(issuer: "accounts.google.com"), Audience, PushEmail, Now));
        Assert.True(RtdnTokenCheck.Validate(Claims(email: "RTDN-Push@Ahaarly-Billing.iam.gserviceaccount.com"), Audience, PushEmail, Now));
    }

    [Fact]
    public void BL_40_wrong_or_missing_audience_fails()
    {
        Assert.False(RtdnTokenCheck.Validate(Claims(audiences: ["https://ahaarly.com/api/other"]), Audience, PushEmail, Now));
        Assert.False(RtdnTokenCheck.Validate(Claims(audiences: []), Audience, PushEmail, Now));
        Assert.False(RtdnTokenCheck.Validate(Claims(audiences: ["https://ahaarly.com/api/play/rtdn/"]), Audience, PushEmail, Now));
    }

    [Theory]
    [InlineData("http://accounts.google.com")]
    [InlineData("https://accounts.google.com/")]
    [InlineData("https://evil.example.com")]
    [InlineData("accounts.google.com.evil.example")]
    [InlineData("")]
    public void BL_40_wrong_issuer_fails(string issuer)
    {
        Assert.False(RtdnTokenCheck.Validate(Claims(issuer: issuer), Audience, PushEmail, Now));
    }

    [Fact]
    public void BL_40_missing_issuer_fails()
    {
        Assert.False(RtdnTokenCheck.Validate(Claims(issuer: null), Audience, PushEmail, Now));
    }

    [Fact]
    public void BL_40_wrong_or_missing_email_fails()
    {
        Assert.False(RtdnTokenCheck.Validate(Claims(email: "other@ahaarly-billing.iam.gserviceaccount.com"), Audience, PushEmail, Now));
        Assert.False(RtdnTokenCheck.Validate(Claims(email: null), Audience, PushEmail, Now));
        Assert.False(RtdnTokenCheck.Validate(Claims(email: ""), Audience, PushEmail, Now));
    }

    [Fact]
    public void BL_40_a_missing_configured_push_email_fails()
    {
        Assert.False(RtdnTokenCheck.Validate(Claims(), Audience, null, Now));
        Assert.False(RtdnTokenCheck.Validate(Claims(email: ""), Audience, "", Now));
    }

    [Fact]
    public void BL_40_unverified_email_fails()
    {
        Assert.False(RtdnTokenCheck.Validate(Claims(emailVerified: false), Audience, PushEmail, Now));
        Assert.False(RtdnTokenCheck.Validate(Claims(emailVerified: null), Audience, PushEmail, Now));
    }

    [Fact]
    public void BL_40_expiry_at_the_60_second_edge()
    {
        var nowSeconds = Now.ToUnixTimeSeconds();
        Assert.True(RtdnTokenCheck.Validate(Claims(exp: nowSeconds), Audience, PushEmail, Now));
        Assert.True(RtdnTokenCheck.Validate(Claims(exp: nowSeconds - 59), Audience, PushEmail, Now));
        Assert.False(RtdnTokenCheck.Validate(Claims(exp: nowSeconds - 60), Audience, PushEmail, Now));
        Assert.False(RtdnTokenCheck.Validate(Claims(exp: nowSeconds - 3600), Audience, PushEmail, Now));
        Assert.False(RtdnTokenCheck.Validate(new RtdnClaims([Audience], "https://accounts.google.com", PushEmail, true, null), Audience, PushEmail, Now));
    }

    // ---------- BL-41 notification parsing ----------

    private const string Package = "com.piyushdoorwar.ahaarly";

    private static byte[] Push(string developerNotification, string messageId = "136969346945", string? extraWrapper = null)
    {
        var data = Convert.ToBase64String(Encoding.UTF8.GetBytes(developerNotification));
        var extra = extraWrapper is null ? "" : "," + extraWrapper;
        var body = "{\"message\":{\"data\":\"" + data + "\",\"messageId\":\"" + messageId + "\",\"publishTime\":\"2026-12-21T05:00:00Z\"}," +
                   "\"subscription\":\"projects/p/subscriptions/s\"" + extra + "}";
        return Encoding.UTF8.GetBytes(body);
    }

    private static string Notification(string inner, string package = Package) =>
        "{\"version\":\"1.0\",\"packageName\":\"" + package + "\",\"eventTimeMillis\":\"1766293200000\"," + inner + "}";

    private static RtdnNotification ParseBody(byte[] body) => RtdnParser.Parse(body);

    [Theory]
    [InlineData(1, "Purchased")]
    [InlineData(2, "Canceled")]
    public void BL_41_one_time_purchased_and_canceled(int type, string kind)
    {
        var parsed = ParseBody(Push(Notification(
            "\"oneTimeProductNotification\":{\"version\":\"1.0\",\"notificationType\":" + type +
            ",\"purchaseToken\":\"opaque-test-token-0001\",\"sku\":\"credits_200\"}")));
        var oneTime = Assert.IsType<RtdnNotification.OneTime>(parsed);
        Assert.Equal("136969346945", oneTime.MessageId);
        Assert.Equal(Enum.Parse<RtdnOneTimeKind>(kind), oneTime.Type);
        Assert.Equal(type, oneTime.RawType);
        Assert.Equal("opaque-test-token-0001", oneTime.Token);
        Assert.Equal("credits_200", oneTime.Sku);
    }

    [Fact]
    public void BL_41_one_time_other_number_is_kept()
    {
        var parsed = ParseBody(Push(Notification(
            "\"oneTimeProductNotification\":{\"version\":\"1.0\",\"notificationType\":7,\"purchaseToken\":\"t\",\"sku\":\"credits_200\"}")));
        var oneTime = Assert.IsType<RtdnNotification.OneTime>(parsed);
        Assert.Equal(RtdnOneTimeKind.Other, oneTime.Type);
        Assert.Equal(7, oneTime.RawType);
    }

    [Fact]
    public void BL_41_voided_one_time_purchase()
    {
        var parsed = ParseBody(Push(Notification(
            "\"voidedPurchaseNotification\":{\"purchaseToken\":\"opaque-test-token-0002\",\"orderId\":\"GPA.3333-4444-5555-66666\",\"productType\":2,\"refundType\":1}")));
        var voided = Assert.IsType<RtdnNotification.Voided>(parsed);
        Assert.Equal("136969346945", voided.MessageId);
        Assert.Equal("opaque-test-token-0002", voided.Token);
        Assert.Equal("GPA.3333-4444-5555-66666", voided.OrderId);
        Assert.Equal(2, voided.ProductType);
        Assert.Equal(1, voided.RefundType);
    }

    [Fact]
    public void BL_41_test_notification()
    {
        var parsed = ParseBody(Push(Notification("\"testNotification\":{\"version\":\"1.0\"}"), "42"));
        var test = Assert.IsType<RtdnNotification.Test>(parsed);
        Assert.Equal("42", test.MessageId);
    }

    [Fact]
    public void BL_41_unknown_extra_fields_are_ignored()
    {
        var parsed = ParseBody(Push(
            "{\"version\":\"1.0\",\"packageName\":\"" + Package + "\",\"eventTimeMillis\":\"1\",\"futureField\":{\"x\":[1,2]}," +
            "\"oneTimeProductNotification\":{\"version\":\"1.0\",\"notificationType\":1,\"purchaseToken\":\"t\",\"sku\":\"credits_200\",\"newThing\":true}}",
            "99",
            "\"deliveryAttempt\":3"));
        Assert.IsType<RtdnNotification.OneTime>(parsed);
    }

    [Fact]
    public void BL_41_wrong_package_is_ignored()
    {
        var parsed = ParseBody(Push(Notification(
            "\"oneTimeProductNotification\":{\"version\":\"1.0\",\"notificationType\":1,\"purchaseToken\":\"t\",\"sku\":\"credits_200\"}",
            "com.example.other")));
        var ignored = Assert.IsType<RtdnNotification.Ignored>(parsed);
        Assert.Equal("136969346945", ignored.MessageId);
    }

    [Fact]
    public void BL_41_subscription_notifications_are_ignored()
    {
        var sub = ParseBody(Push(Notification(
            "\"subscriptionNotification\":{\"version\":\"1.0\",\"notificationType\":4,\"purchaseToken\":\"t\",\"subscriptionId\":\"s\"}")));
        Assert.IsType<RtdnNotification.Ignored>(sub);
        var voidedSub = ParseBody(Push(Notification(
            "\"voidedPurchaseNotification\":{\"purchaseToken\":\"t\",\"orderId\":\"GPA.1\",\"productType\":1,\"refundType\":1}")));
        Assert.IsType<RtdnNotification.Ignored>(voidedSub);
    }

    [Fact]
    public void BL_41_bad_base64_is_invalid()
    {
        var body = Encoding.UTF8.GetBytes("{\"message\":{\"data\":\"%%%not-base64%%%\",\"messageId\":\"1\"},\"subscription\":\"s\"}");
        Assert.IsType<RtdnNotification.Invalid>(ParseBody(body));
    }

    [Fact]
    public void BL_41_wrapper_that_does_not_parse_is_invalid()
    {
        Assert.IsType<RtdnNotification.Invalid>(ParseBody(Encoding.UTF8.GetBytes("not json")));
        Assert.IsType<RtdnNotification.Invalid>(ParseBody(Encoding.UTF8.GetBytes("{}")));
        Assert.IsType<RtdnNotification.Invalid>(ParseBody(Encoding.UTF8.GetBytes("{\"message\":{\"messageId\":\"1\"}}")));
        Assert.IsType<RtdnNotification.Invalid>(ParseBody(Array.Empty<byte>()));
    }

    [Fact]
    public void BL_41_decoded_data_that_does_not_parse_is_invalid()
    {
        Assert.IsType<RtdnNotification.Invalid>(ParseBody(Push("this is not json")));
    }

    [Fact]
    public void BL_41_to_string_never_prints_the_token()
    {
        var parsed = ParseBody(Push(Notification(
            "\"oneTimeProductNotification\":{\"version\":\"1.0\",\"notificationType\":1,\"purchaseToken\":\"secret-token-xyz\",\"sku\":\"credits_200\"}")));
        Assert.DoesNotContain("secret-token-xyz", parsed.ToString(), StringComparison.Ordinal);
        var voided = ParseBody(Push(Notification(
            "\"voidedPurchaseNotification\":{\"purchaseToken\":\"secret-token-xyz\",\"orderId\":\"GPA.9\",\"productType\":2,\"refundType\":1}")));
        Assert.DoesNotContain("secret-token-xyz", voided.ToString(), StringComparison.Ordinal);
        Assert.DoesNotContain("GPA.9", voided.ToString(), StringComparison.Ordinal);
    }

    // ---------- BL-43 retry schedule ----------

    private static readonly DateTimeOffset T0 = new(2026, 12, 21, 0, 0, 0, TimeSpan.Zero);

    private static TimeSpan?[] Gaps(PlayRetryKind kind, int fromAttempts, int count)
    {
        var gaps = new TimeSpan?[count];
        for (var i = 0; i < count; i++)
        {
            var next = PlayRetrySchedule.Next(kind, fromAttempts + i, T0, T0);
            gaps[i] = next - T0;
        }
        return gaps;
    }

    // Whether attempts counts the first (inline) attempt is not fixed by the spec, so the sequence may start at
    // attempts 0 or 1; either way the gaps must run in the spec's order.
    private static void AssertSequence(PlayRetryKind kind, TimeSpan[] expected)
    {
        var from0 = Gaps(kind, 0, expected.Length);
        var from1 = Gaps(kind, 1, expected.Length);
        var expectedNullable = expected.Select(e => (TimeSpan?)e).ToArray();
        Assert.True(
            from0.SequenceEqual(expectedNullable) || from1.SequenceEqual(expectedNullable),
            $"{kind}: from 0 [{string.Join(", ", from0)}], from 1 [{string.Join(", ", from1)}]");
    }

    [Fact]
    public void BL_43_consume_sequence()
    {
        AssertSequence(PlayRetryKind.Consume,
        [
            TimeSpan.FromMinutes(1), TimeSpan.FromMinutes(5), TimeSpan.FromMinutes(15),
            TimeSpan.FromMinutes(30), TimeSpan.FromMinutes(30), TimeSpan.FromMinutes(30),
        ]);
    }

    [Fact]
    public void BL_43_consume_stops_three_days_after_the_grant()
    {
        var late = T0.AddDays(3).AddMinutes(1);
        Assert.Null(PlayRetrySchedule.Next(PlayRetryKind.Consume, 50, T0, late));
        var midway = T0.AddDays(1);
        Assert.Equal(midway.AddMinutes(30), PlayRetrySchedule.Next(PlayRetryKind.Consume, 50, T0, midway));
    }

    [Fact]
    public void BL_43_verify_sequence()
    {
        AssertSequence(PlayRetryKind.Verify,
        [
            TimeSpan.FromMinutes(1), TimeSpan.FromMinutes(5), TimeSpan.FromMinutes(15),
            TimeSpan.FromMinutes(60), TimeSpan.FromHours(1), TimeSpan.FromHours(1),
        ]);
    }

    [Fact]
    public void BL_43_verify_stops_three_days_after_first_seen()
    {
        Assert.Null(PlayRetrySchedule.Next(PlayRetryKind.Verify, 50, T0, T0.AddDays(3).AddMinutes(1)));
        var midway = T0.AddDays(2);
        Assert.Equal(midway.AddHours(1), PlayRetrySchedule.Next(PlayRetryKind.Verify, 50, T0, midway));
    }

    [Fact]
    public void BL_43_pending_hourly_then_six_hourly_then_stop()
    {
        var day1 = T0.AddDays(1);
        Assert.Equal(day1.AddHours(1), PlayRetrySchedule.Next(PlayRetryKind.Pending, 24, T0, day1));
        var day4 = T0.AddDays(4);
        Assert.Equal(day4.AddHours(6), PlayRetrySchedule.Next(PlayRetryKind.Pending, 80, T0, day4));
        var day10 = T0.AddDays(10);
        Assert.Equal(day10.AddHours(6), PlayRetrySchedule.Next(PlayRetryKind.Pending, 100, T0, day10));
        Assert.Null(PlayRetrySchedule.Next(PlayRetryKind.Pending, 120, T0, T0.AddDays(14).AddMinutes(1)));
    }

    [Fact]
    public void BL_43_price_daily_for_seven_days()
    {
        var day1 = T0.AddDays(1);
        Assert.Equal(day1.AddDays(1), PlayRetrySchedule.Next(PlayRetryKind.Price, 1, T0, day1));
        var day3 = T0.AddDays(3);
        Assert.Equal(day3.AddDays(1), PlayRetrySchedule.Next(PlayRetryKind.Price, 3, T0, day3));
        Assert.Null(PlayRetrySchedule.Next(PlayRetryKind.Price, 8, T0, T0.AddDays(7).AddMinutes(1)));
    }

    // ---------- BL-45 clawback ----------

    [Theory]
    [InlineData(200, 200, 0, 1, null, 200, 0)]
    [InlineData(200, 50, 0, 1, null, 50, 150)]
    [InlineData(200, 0, 120, 1, null, 0, 80)]
    [InlineData(400, 300, 0, 2, 1, 200, 0)]
    [InlineData(400, 50, 0, 2, 1, 50, 150)]
    [InlineData(400, 0, 0, 2, 3, 0, 400)]
    public void BL_45_clawback_table(int initial, int remaining, int expired, int quantity, int? voidedQuantity, int clawback, int debt)
    {
        var result = PlayClawback.Compute(initial * Micro, remaining * Micro, expired * Micro, quantity, voidedQuantity);
        Assert.Equal(clawback * Micro, result.ClawbackMicro);
        Assert.Equal(debt * Micro, result.DebtMicro);
    }

    [Fact]
    public void BL_45_expired_unused_credits_never_become_debt()
    {
        // All 200 expired unused: nothing to take back and nothing owed.
        var result = PlayClawback.Compute(200 * Micro, 0, 200 * Micro, 1, null);
        Assert.Equal(0, result.ClawbackMicro);
        Assert.Equal(0, result.DebtMicro);
    }

    [Fact]
    public void BL_45_voided_quantity_equal_to_granted_is_the_whole_pack()
    {
        var result = PlayClawback.Compute(400 * Micro, 100 * Micro, 0, 2, 2);
        Assert.Equal(100 * Micro, result.ClawbackMicro);
        Assert.Equal(300 * Micro, result.DebtMicro);
    }

    [Fact]
    public void BL_45_partial_void_with_some_expired()
    {
        // 400 for 2, half voided = 200; 100 remaining is clawed back; spent = 400-100-150 = 150; debt = min(150, 100).
        var result = PlayClawback.Compute(400 * Micro, 100 * Micro, 150 * Micro, 2, 1);
        Assert.Equal(100 * Micro, result.ClawbackMicro);
        Assert.Equal(100 * Micro, result.DebtMicro);
    }

    // ---------- BL-53 retention ----------

    private static DateTimeOffset IstAt(int y, int m, int d, int h = 0, int min = 0, int s = 0) => new(y, m, d, h, min, s, Ist);

    [Fact]
    public void BL_53_purge_boundary_at_31_march()
    {
        // FY 2026-27 runs 1 Apr 2026 to 31 Mar 2027 (IST); its rows go 8 years after its end.
        Assert.Equal(IstAt(2035, 4, 1), PlayRetention.DeleteFrom(IstAt(2027, 3, 31, 23, 59, 59)));
        Assert.Equal(IstAt(2035, 4, 1), PlayRetention.DeleteFrom(IstAt(2026, 4, 1)));
        Assert.Equal(IstAt(2035, 4, 1), PlayRetention.DeleteFrom(IstAt(2026, 12, 21, 10)));
        // 1 Apr 2027 IST starts FY 2027-28.
        Assert.Equal(IstAt(2036, 4, 1), PlayRetention.DeleteFrom(IstAt(2027, 4, 1)));
        // 31 Mar 2027 19:00 UTC is already 1 Apr 2027 in IST.
        Assert.Equal(IstAt(2036, 4, 1), PlayRetention.DeleteFrom(new DateTimeOffset(2027, 3, 31, 19, 0, 0, TimeSpan.Zero)));
    }

    [Fact]
    public void BL_53_purge_cutoff_matches_delete_from()
    {
        Assert.Equal(IstAt(2027, 4, 1), PlayRetention.PurgeCutoff(IstAt(2035, 4, 1)));
        Assert.Equal(IstAt(2026, 4, 1), PlayRetention.PurgeCutoff(IstAt(2035, 3, 31, 23, 59, 59)));

        DateTimeOffset[] purchases =
        [
            IstAt(2026, 4, 1), IstAt(2027, 3, 31, 23, 59, 59), IstAt(2027, 4, 1), IstAt(2026, 3, 31, 23, 59, 59),
        ];
        DateTimeOffset[] nows = [IstAt(2034, 3, 31, 23, 59, 59), IstAt(2034, 4, 1), IstAt(2035, 3, 31, 23, 59, 59), IstAt(2035, 4, 1), IstAt(2036, 4, 1)];
        foreach (var now in nows)
        {
            foreach (var purchase in purchases)
            {
                var purged = purchase < PlayRetention.PurgeCutoff(now);
                var due = now >= PlayRetention.DeleteFrom(purchase);
                Assert.True(purged == due, $"purchase {purchase:o} at {now:o}: purged {purged}, due {due}");
            }
        }
    }

    [Fact]
    public void BL_53_notification_rows_keep_30_days()
    {
        Assert.Equal(TimeSpan.FromDays(30), PlayRetention.EventsKeep);
        Assert.Equal(8, PlayRetention.Years);
    }

    // ---------- BL-61 request hash ----------

    [Theory]
    [InlineData("opaque-test-token-0001", "ba51ea2f784d3e82b5905303721d8197be6b519349900865402bd373b33409d6")]
    [InlineData("opaque-test-token-0002", "5edcb85cb32e2f94cf7d7471c8e0942ebd048b53ae42e32db3e4046d8d3ee13b")]
    public void BL_61_request_hash_vectors(string token, string expected)
    {
        Assert.Equal(expected, PlayIntegrityRequestHash.ComputeForPurchase(token));
    }

    [Theory]
    [InlineData("")]
    [InlineData(null)]
    public void BL_61_empty_token_is_null(string? token)
    {
        Assert.Null(PlayIntegrityRequestHash.ComputeForPurchase(token));
    }

    [Fact]
    public void BL_61_token_is_used_exactly_as_given()
    {
        var plain = PlayIntegrityRequestHash.ComputeForPurchase("opaque-test-token-0001");
        Assert.NotEqual(plain, PlayIntegrityRequestHash.ComputeForPurchase("OPAQUE-TEST-TOKEN-0001"));
        Assert.NotEqual(plain, PlayIntegrityRequestHash.ComputeForPurchase(" opaque-test-token-0001"));
        // The request hash is not the token hash (BL-31) of the same token.
        Assert.NotEqual(PlayBillingKeys.TokenHash("opaque-test-token-0001"), plain);
    }
}
