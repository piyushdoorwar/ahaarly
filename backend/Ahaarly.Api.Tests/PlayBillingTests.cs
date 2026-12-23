using System.Collections.Concurrent;
using System.Net;
using System.Net.Http.Headers;
using System.Net.Http.Json;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.Json.Nodes;
using Ahaarly.Api.Catalog;
using Ahaarly.Api.Credits;
using Ahaarly.Api.Identity;
using Microsoft.Data.Sqlite;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.Configuration;
using Microsoft.Extensions.DependencyInjection;
using Microsoft.Extensions.DependencyInjection.Extensions;
using Microsoft.Extensions.Hosting;
using Microsoft.Extensions.Logging.Abstractions;

namespace Ahaarly.Api.Tests;

/// <summary>Spec 43, server side (BL-04..BL-61). A fake Google client and a fake push-token verifier: CI never
/// calls Google. Every purchase token and account here is invented.</summary>
public sealed class PlayBillingTests
{
    private const string Package = PlayPurchaseRules.PackageName;
    private const string ServiceAccountName = "billing-verifier";
    private const string PushEmail = "rtdn-push@fixture-project.iam.gserviceaccount.com";
    private const string Audience = PlayBillingServiceConfig.DefaultRtdnAudience;
    private const string BillingPath = "/admin/settings/hosted-ai/billing";
    private static readonly DateTimeOffset Start = new(2026, 12, 21, 6, 0, 0, TimeSpan.Zero); // 11:30 IST
    private static readonly byte[] SpecSecret = Enumerable.Range(0, 32).Select(i => (byte)i).ToArray();
    private static readonly string SpecSecretBase64 = Convert.ToBase64String(SpecSecret);
    private static readonly Lazy<string> FakeKey = new(CreateFakeServiceAccountJson);

    // A throwaway key generated at run time: valid JSON and PKCS#8, never a real credential.
    private static string CreateFakeServiceAccountJson()
    {
        using var rsa = RSA.Create(2048);
        return JsonSerializer.Serialize(new Dictionary<string, string>
        {
            ["type"] = "service_account",
            ["project_id"] = "fixture-project",
            ["private_key_id"] = "fixture-key-id",
            ["private_key"] = rsa.ExportPkcs8PrivateKeyPem(),
            ["client_email"] = ServiceAccountName + "@fixture-project.iam.gserviceaccount.com",
            ["client_id"] = "1",
            ["token_uri"] = "https://oauth2.googleapis.com/token",
        });
    }

    private static Dictionary<string, string?> Configured(bool notifications = true)
    {
        var values = new Dictionary<string, string?>
        {
            [PlayBillingServiceConfig.KeySetting] = FakeKey.Value,
            [PlayBillingServiceConfig.SecretSetting] = SpecSecretBase64,
        };
        if (notifications)
            values[PlayBillingServiceConfig.RtdnEmailSetting] = PushEmail;
        return values;
    }

    private static PlayBillingServiceConfig ServiceConfig(IReadOnlyDictionary<string, string?> values) =>
        new(new ConfigurationBuilder().AddInMemoryCollection(values).Build());

    internal static JsonElement PurchaseBody(string state = "PURCHASED", string productId = "credits_200", int? quantity = 1,
        string? accountRef = null, string? orderId = "GPA.0000-0000-0000-00001", bool test = false, int lines = 1)
    {
        var items = new JsonArray();
        for (var i = 0; i < lines; i++)
        {
            var offer = new JsonObject();
            if (quantity is { } q)
                offer["quantity"] = q;
            items.Add((JsonNode?)new JsonObject { ["productId"] = productId, ["productOfferDetails"] = offer });
        }
        var root = new JsonObject
        {
            ["kind"] = "androidpublisher#productPurchaseV2",
            ["productLineItem"] = items,
            ["purchaseStateContext"] = new JsonObject { ["purchaseState"] = state },
            ["regionCode"] = "IN",
            ["purchaseCompletionTime"] = "2026-12-21T06:00:00Z",
            ["acknowledgementState"] = "ACKNOWLEDGEMENT_STATE_PENDING",
            ["someFutureField"] = new JsonObject { ["x"] = 1 },
        };
        if (accountRef is not null)
            root["obfuscatedExternalAccountId"] = accountRef;
        if (orderId is not null)
            root["orderId"] = orderId;
        if (test)
            root["testPurchaseContext"] = new JsonObject { ["fopType"] = "TEST" };
        return JsonSerializer.SerializeToElement(root);
    }

    private static JsonElement Json(string text) => JsonDocument.Parse(text).RootElement.Clone();

    private static JsonElement OrderBody(string units, int nanos = 0, string currency = "INR") =>
        Json($$$"""{"orderId":"GPA.x","total":{"currencyCode":"{{{currency}}}","units":"{{{units}}}","nanos":{{{nanos}}}}}""");

    /// <summary>The Google Play Developer API, faked. Answers come from the tables below; nothing leaves the process.</summary>
    private sealed class FakePlayApi : IPlayDeveloperApi
    {
        private int _getCalls;
        private int _consumeCalls;
        private int _orderCalls;
        public ConcurrentDictionary<string, PlayGoogleAnswer> Purchases { get; } = new(StringComparer.Ordinal);
        public Func<PlayGoogleAnswer> Consume { get; set; } = () => new PlayGoogleAnswer(204, null);
        public Func<string, PlayGoogleAnswer> Order { get; set; } = _ => new PlayGoogleAnswer(200, OrderBody("500"));
        public Func<string?, PlayGoogleAnswer> Voided { get; set; } = _ => new PlayGoogleAnswer(200, Json("{}"));
        public ConcurrentQueue<(long Start, long End, string? Page)> VoidedRequests { get; } = new();
        public TimeSpan Delay { get; set; } = TimeSpan.Zero;
        public int GetCalls => Volatile.Read(ref _getCalls);
        public int ConsumeCalls => Volatile.Read(ref _consumeCalls);
        public int OrderCalls => Volatile.Read(ref _orderCalls);

        public void Answer(string token, JsonElement body) => Purchases[token] = new PlayGoogleAnswer(200, body);

        public async Task<PlayGoogleAnswer> GetProductPurchaseAsync(string packageName, string token, CancellationToken cancellation)
        {
            Assert.Equal(Package, packageName);
            Interlocked.Increment(ref _getCalls);
            if (Delay > TimeSpan.Zero)
                await Task.Delay(Delay, cancellation);
            return Purchases.TryGetValue(token, out var answer) ? answer : new PlayGoogleAnswer(404, null);
        }

        public Task<PlayGoogleAnswer> ConsumeAsync(string packageName, string productId, string token, CancellationToken cancellation)
        {
            Assert.Equal(Package, packageName);
            Interlocked.Increment(ref _consumeCalls);
            return Task.FromResult(Consume());
        }

        public Task<PlayGoogleAnswer> GetOrderAsync(string packageName, string orderId, CancellationToken cancellation)
        {
            Interlocked.Increment(ref _orderCalls);
            return Task.FromResult(Order(orderId));
        }

        public Task<PlayGoogleAnswer> ListVoidedAsync(string packageName, long startTimeMillis, long endTimeMillis,
            string? pageToken, CancellationToken cancellation)
        {
            VoidedRequests.Enqueue((startTimeMillis, endTimeMillis, pageToken));
            return Task.FromResult(Voided(pageToken));
        }
    }

    /// <summary>The Google push-token signature check, faked; the claim checks of BL-40 still run.</summary>
    private sealed class FakeVerifier : IRtdnSignatureVerifier
    {
        public Func<string, RtdnClaims?> Handler { get; set; } = _ => Claims();

        public Task<RtdnClaims?> VerifyAsync(string jwt, string audience, CancellationToken cancellation) =>
            Task.FromResult(Handler(jwt));
    }

    private static RtdnClaims Claims(string audience = Audience, string? issuer = "https://accounts.google.com",
        string? email = PushEmail, bool? verified = true, long? exp = null) =>
        new([audience], issuer, email, verified, exp ?? DateTimeOffset.UtcNow.AddMinutes(5).ToUnixTimeSeconds());

    /// <summary>A private in-memory database (shared cache, one connection per context) with the billing services
    /// wired by hand and a manual clock.</summary>
    private sealed class BillingFixture : IAsyncDisposable
    {
        private readonly SqliteConnection _keeper;
        private readonly string _connection;

        private BillingFixture(SqliteConnection keeper, string connection, bool configured)
        {
            _keeper = keeper;
            _connection = connection;
            Config = ServiceConfig(configured ? Configured() : new Dictionary<string, string?>());
            Settings = new PlayBillingSettingsCache(Clock);
            Ledger = new CreditsLedger(Clock);
            Processor = new PlayPurchaseProcessor(Config, Settings, Google, Monitor, Locks, Ledger,
                NullLogger<PlayPurchaseProcessor>.Instance);
            Jobs = new PlayBillingJobs(Config, Processor, Google, Monitor, NullLogger<PlayBillingJobs>.Instance);
        }

        public ManualTimeProvider Clock { get; } = new(Start);
        public FakePlayApi Google { get; } = new();
        public PlayBillingMonitor Monitor { get; } = new();
        public PlayPurchaseLocks Locks { get; } = new();
        public PlayBillingServiceConfig Config { get; }
        public PlayBillingSettingsCache Settings { get; }
        public CreditsLedger Ledger { get; }
        public PlayPurchaseProcessor Processor { get; }
        public PlayBillingJobs Jobs { get; }

        public static async Task<BillingFixture> CreateAsync(bool configured = true)
        {
            var connection = new SqliteConnectionStringBuilder
            {
                DataSource = $"billing-{Guid.NewGuid():N}",
                Mode = SqliteOpenMode.Memory,
                Cache = SqliteCacheMode.Shared,
                Pooling = false,
            }.ToString();
            var keeper = new SqliteConnection(connection);
            await keeper.OpenAsync();
            var fixture = new BillingFixture(keeper, connection, configured);
            await using var db = fixture.Db();
            await db.Database.EnsureCreatedAsync();
            return fixture;
        }

        public CatalogDb Db() => new(new DbContextOptionsBuilder<CatalogDb>().UseSqlite(_connection).Options, Clock);

        public async Task<Guid> AddUserAsync(string email = "buyer@example.com")
        {
            await using var db = Db();
            var user = new UserAccount { GoogleSub = "sub-" + Guid.NewGuid().ToString("N"), Email = email, DisplayName = "Buyer" };
            db.Users.Add(user);
            await db.SaveChangesAsync();
            return user.Id;
        }

        public async Task<string> RefAsync(Guid userId)
        {
            await using var db = Db();
            return await PlayBillingEndpoints.AccountRefAsync(db, Config.RefKey!, userId, default);
        }

        public async Task<PlayPurchaseOutcome> SendAsync(string token, Guid? submitter, string productId = "credits_200")
        {
            await using var db = Db();
            return await Processor.ProcessAsync(db, token, productId, submitter, default);
        }

        public async Task<PlayPurchase> PurchaseAsync(string token)
        {
            await using var db = Db();
            var hash = PlayBillingKeys.TokenHash(token);
            return await db.PlayPurchases.AsNoTracking().SingleAsync(p => p.TokenHash == hash);
        }

        public async Task<AccountCredit> AccountAsync(Guid userId)
        {
            await using var db = Db();
            return await db.AccountCredits.AsNoTracking().SingleAsync(a => a.UserId == userId);
        }

        public async Task<List<CreditLot>> LotsAsync(Guid userId)
        {
            await using var db = Db();
            return await db.CreditLots.AsNoTracking().Where(l => l.UserId == userId).ToListAsync();
        }

        public async ValueTask DisposeAsync() => await _keeper.DisposeAsync();
    }

    // ---------- BL-05, BL-05a, BL-46: configuration ----------

    [Fact]
    public void BL_05_effective_state_for_each_setting_and_configuration()
    {
        foreach (var key in new[] { false, true })
            foreach (var secret in new[] { false, true })
                Assert.Equal(PlayBillingEffectiveState.Off, PlayBillingState.Effective("off", key, secret));
        foreach (var (setting, expected) in new[] { ("testers", PlayBillingEffectiveState.Testers), ("on", PlayBillingEffectiveState.On) })
        {
            Assert.Equal(expected, PlayBillingState.Effective(setting, true, true));
            Assert.Equal(PlayBillingEffectiveState.NotConfigured, PlayBillingState.Effective(setting, false, true));
            Assert.Equal(PlayBillingEffectiveState.NotConfigured, PlayBillingState.Effective(setting, true, false));
            Assert.Equal(PlayBillingEffectiveState.NotConfigured, PlayBillingState.Effective(setting, false, false));
        }
    }

    [Fact]
    public void BL_05a_is_offered_only_on_or_to_listed_testers_and_never_to_a_blocked_account()
    {
        string[] testers = ["  Tester@Example.com ", "other@example.com"];
        Assert.True(PlayBillingState.IsOffered(PlayBillingEffectiveState.On, "anyone@example.com", [], false));
        Assert.False(PlayBillingState.IsOffered(PlayBillingEffectiveState.On, "anyone@example.com", [], true));
        Assert.True(PlayBillingState.IsOffered(PlayBillingEffectiveState.Testers, "tester@example.com", testers, false));
        Assert.True(PlayBillingState.IsOffered(PlayBillingEffectiveState.Testers, " TESTER@example.COM ", testers, false));
        Assert.False(PlayBillingState.IsOffered(PlayBillingEffectiveState.Testers, "tester@example.com", testers, true));
        Assert.False(PlayBillingState.IsOffered(PlayBillingEffectiveState.Testers, "stranger@example.com", testers, false));
        Assert.False(PlayBillingState.IsOffered(PlayBillingEffectiveState.Off, "tester@example.com", testers, false));
        Assert.False(PlayBillingState.IsOffered(PlayBillingEffectiveState.NotConfigured, "tester@example.com", testers, false));
        Assert.False(PlayBillingState.IsOffered(PlayBillingEffectiveState.NotConfigured, "anyone@example.com", [], false));
    }

    [Fact]
    public void BL_46_missing_values_unreadable_json_and_a_valid_fake_key()
    {
        PlayBillingServiceStatus Status(string? key, string? secret) => ServiceConfig(new Dictionary<string, string?>
        {
            [PlayBillingServiceConfig.KeySetting] = key,
            [PlayBillingServiceConfig.SecretSetting] = secret,
        }).Status;

        var missing = Status(null, null);
        Assert.False(missing.Configured);
        Assert.Equal(["Service account key", "Billing secret"], missing.Missing);
        Assert.Equal(PlayBillingEffectiveState.NotConfigured,
            PlayBillingState.Effective("on", missing.KeyReadable, missing.SecretValid));

        var unreadable = Status("{not json", SpecSecretBase64);
        Assert.True(unreadable.KeySet);
        Assert.False(unreadable.KeyReadable);
        Assert.Equal(["Key unreadable"], unreadable.Missing);
        Assert.False(Status("{\"type\":\"service_account\",\"client_email\":\"a@b.example\"}", SpecSecretBase64).KeyReadable);

        // The secret must decode to at least 32 bytes.
        Assert.Equal(["Billing secret"], Status(FakeKey.Value, Convert.ToBase64String(new byte[31])).Missing);
        Assert.Equal(["Billing secret"], Status(FakeKey.Value, "not base64!").Missing);

        var valid = Status(FakeKey.Value, SpecSecretBase64);
        Assert.True(valid.Configured);
        Assert.Empty(valid.Missing);
        Assert.Equal(ServiceAccountName, valid.ServiceAccountName);
        Assert.False(valid.NotificationsConfigured);
        Assert.Equal("https://ahaarly.com/api/play/rtdn", valid.RtdnAudience);
        Assert.Equal(PlayBillingEffectiveState.On, PlayBillingState.Effective("on", valid.KeyReadable, valid.SecretValid));
    }

    // ---------- BL-06: pack table ----------

    [Fact]
    public void BL_06_pack_fields_are_validated()
    {
        Assert.Empty(PlayPackCatalog.Validate(PlayPackCatalog.Initial));
        Assert.Empty(PlayPackCatalog.Validate([new("a", 1, 30, true), new("b.c_9", 10_000, 90, false)]));
        Assert.Single(PlayPackCatalog.Validate([new("Credits_200", 200, 60, true)]));
        Assert.Single(PlayPackCatalog.Validate([new("_credits", 200, 60, true)]));
        Assert.Single(PlayPackCatalog.Validate([new("a" + new string('b', 64), 200, 60, true)]));
        Assert.Empty(PlayPackCatalog.Validate([new("a" + new string('b', 63), 200, 60, true)]));
        Assert.Single(PlayPackCatalog.Validate([new("credits_200", 0, 60, true)]));
        Assert.Single(PlayPackCatalog.Validate([new("credits_200", 10_001, 60, true)]));
        Assert.Single(PlayPackCatalog.Validate([new("credits_200", 200, 45, true)]));
        Assert.Single(PlayPackCatalog.Validate([new("credits_200", 200, 60, true), new("credits_200", 300, 90, true)]));
    }

    [Fact]
    public void BL_06_grant_lookup_for_an_active_an_inactive_and_an_unknown_product()
    {
        PlayPackTableSnapshot V(int version, params PlayPackSnapshot[] packs) =>
            new(version, Start, "op@example.com", "Test", packs);
        IReadOnlyList<PlayPackTableSnapshot> versions =
        [
            V(1, PlayPackCatalog.Initial),
            V(2, new PlayPackSnapshot("credits_200", 250, 60, true), new PlayPackSnapshot("credits_500", 500, 90, false)),
            V(3, new PlayPackSnapshot("credits_200", 300, 90, true)),
        ];
        Assert.Equal(new PlayPackSnapshot("credits_200", 300, 90, true), PlayPackCatalog.ForGrant(versions, "credits_200"));
        // Inactive in version 2, absent from the active version 3: the newest definition still grants.
        Assert.Equal(new PlayPackSnapshot("credits_500", 500, 90, false), PlayPackCatalog.ForGrant(versions, "credits_500"));
        Assert.Equal(new PlayPackSnapshot("credits_trial_30", 30, 30, true), PlayPackCatalog.ForGrant(versions, "credits_trial_30"));
        Assert.Null(PlayPackCatalog.ForGrant(versions, "credits_1000"));
        Assert.Equal(["credits_200"], PlayPackCatalog.Offered(versions).Select(p => p.ProductId));
        // Listed but marked inactive in the active version: its values there apply, though it is not offered.
        IReadOnlyList<PlayPackTableSnapshot> withdrawn = [.. versions, V(4, new PlayPackSnapshot("credits_200", 350, 60, false))];
        Assert.Equal(new PlayPackSnapshot("credits_200", 350, 60, false), PlayPackCatalog.ForGrant(withdrawn, "credits_200"));
        Assert.Empty(PlayPackCatalog.Offered(withdrawn));
        Assert.Equal(["credits_200", "credits_500", "credits_trial_30"],
            PlayPackCatalog.KnownProductIds(versions).Order(StringComparer.Ordinal));
    }

    // ---------- BL-08, BL-31, BL-38, BL-61: vectors and the cipher ----------

    [Theory]
    [InlineData("0192f3a4-5b6c-7d8e-9f01-23456789abcd", "kyuXtJ0Gg8pCS-4lemn_jUY3NlHbdL84CQJMDiD4vIY")]
    [InlineData("0192F3A4-5B6C-7D8E-9F01-23456789ABCD", "kyuXtJ0Gg8pCS-4lemn_jUY3NlHbdL84CQJMDiD4vIY")]
    [InlineData("00000000-0000-0000-0000-000000000001", "jPSiCdlJoz6rOIadloKmT2jB70QFU2DQhym4bNp8oMQ")]
    public void BL_08_account_reference_matches_the_shared_vectors(string accountId, string expected)
    {
        Assert.Equal("AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=", SpecSecretBase64);
        Assert.Equal("b7e5cb549851295d2f03bdbdb91b2d4b44a5de72341cec1dce4d9d8f47a59a3c",
            Convert.ToHexStringLower(PlayBillingKeys.RefKey(SpecSecret)));
        var reference = PlayAccountRef.Derive(SpecSecret, Guid.Parse(accountId));
        Assert.Equal(expected, reference);
        Assert.Equal(43, reference.Length);
    }

    [Theory]
    [InlineData("opaque-test-token-0001", "ba51ea2f784d3e82b5905303721d8197be6b519349900865402bd373b33409d6",
        "ef9335818bf0cb8a3da1945429e9f8ce91ef2085cbcc56f905f56e021d43f50a")]
    [InlineData("opaque-test-token-0002", "5edcb85cb32e2f94cf7d7471c8e0942ebd048b53ae42e32db3e4046d8d3ee13b",
        "6d9cef1a567d1461ea19b4737f837a1ed2c50ca1e0f57407d4a8456a58af6fa9")]
    public void BL_61_BL_31_request_hash_and_token_hash_match_the_shared_vectors(string token, string requestHash, string tokenHash)
    {
        Assert.Equal(requestHash, PlayIntegrityRequestHash.ComputeForPurchase(token));
        Assert.Equal(tokenHash, PlayBillingKeys.TokenHash(token));
    }

    [Fact]
    public void BL_61_empty_token_has_no_request_hash_and_the_action_wire_value()
    {
        Assert.Null(PlayIntegrityRequestHash.ComputeForPurchase(""));
        Assert.Null(PlayIntegrityRequestHash.ComputeForPurchase(null));
        Assert.Equal("play_purchase", IntegrityActions.Wire(IntegrityAction.PlayPurchase));
    }

    [Fact]
    public void BL_38_token_cipher_round_trip_and_the_token_hash_is_associated_data()
    {
        var key = PlayBillingKeys.TokenKey(SpecSecret);
        const string token = "opaque-test-token-0001";
        var hash = PlayBillingKeys.TokenHash(token);
        var sealedToken = PlayBillingKeys.Encrypt(key, hash, token);
        Assert.DoesNotContain(token, Encoding.UTF8.GetString(sealedToken), StringComparison.Ordinal);
        Assert.Equal(token, PlayBillingKeys.Decrypt(key, hash, sealedToken));
        Assert.Null(PlayBillingKeys.Decrypt(key, PlayBillingKeys.TokenHash("opaque-test-token-0002"), sealedToken));
        Assert.Null(PlayBillingKeys.Decrypt(PlayBillingKeys.TokenKey(new byte[32]), hash, sealedToken));
        Assert.NotEqual(sealedToken, PlayBillingKeys.Encrypt(key, hash, token));
        Assert.NotEqual(Convert.ToHexString(PlayBillingKeys.RefKey(SpecSecret)), Convert.ToHexString(key));
    }

    // ---------- BL-30: request shape ----------

    [Fact]
    public void BL_30_token_and_product_id_shapes()
    {
        Assert.True(PlayPurchaseRules.IsValidToken("a"));
        Assert.True(PlayPurchaseRules.IsValidToken(new string('x', 4_096)));
        Assert.True(PlayPurchaseRules.IsValidToken("!~.-_"));
        Assert.False(PlayPurchaseRules.IsValidToken(new string('x', 4_097)));
        Assert.False(PlayPurchaseRules.IsValidToken(""));
        Assert.False(PlayPurchaseRules.IsValidToken(null));
        Assert.False(PlayPurchaseRules.IsValidToken("has space"));
        Assert.False(PlayPurchaseRules.IsValidToken("tab\t"));
        Assert.False(PlayPurchaseRules.IsValidToken("caf\u00e9"));
        Assert.True(PlayPurchaseRules.IsValidProductId("credits_200"));
        Assert.False(PlayPurchaseRules.IsValidProductId("Credits_200"));
        Assert.False(PlayPurchaseRules.IsValidProductId(null));
    }

    // ---------- BL-33: the decision ----------

    [Fact]
    public void BL_33_one_case_per_rule_and_the_order_between_them()
    {
        var known = PlayPackCatalog.KnownProductIds([new(1, Start, "op", "r", PlayPackCatalog.Initial)]);
        var owner = Guid.NewGuid();
        var submitter = Guid.NewGuid();
        PlayPurchaseView View(string state = "PURCHASED", int lines = 1, string product = "credits_200", int quantity = 1,
            string? reference = "ref") => new(state,
            Enumerable.Range(0, lines).Select(_ => new PlayLineItem(product, quantity)).ToArray(),
            reference, null, null, null, false, null);

        // 1, 2, 3: the state first, whatever else is wrong.
        Assert.IsType<PlayDecision.Pending>(PlayPurchaseDecision.Decide(View("PENDING", lines: 2), submitter, null, known));
        Assert.IsType<PlayDecision.Cancelled>(PlayPurchaseDecision.Decide(View("CANCELLED", product: "nope"), submitter, null, known));
        Assert.IsType<PlayDecision.VerifyFailed>(PlayPurchaseDecision.Decide(View("PURCHASE_STATE_UNSPECIFIED"), submitter, owner, known));
        // 4 before 5 and 6.
        Assert.Equal(new PlayDecision.Reject("multiple_line_items"),
            PlayPurchaseDecision.Decide(View(lines: 2, product: "nope", quantity: 0), submitter, owner, known));
        Assert.Equal(new PlayDecision.Reject("multiple_line_items"), PlayPurchaseDecision.Decide(View(lines: 0), submitter, owner, known));
        // 5 before 6.
        Assert.Equal(new PlayDecision.Reject("unknown_product"),
            PlayPurchaseDecision.Decide(View(product: "credits_9999", quantity: 0), submitter, owner, known));
        // 6 before 7 and 8.
        Assert.Equal(new PlayDecision.Reject("invalid_quantity"), PlayPurchaseDecision.Decide(View(quantity: 0), submitter, null, known));
        // 7: the reference decides the account.
        Assert.Equal(new PlayDecision.Grant(owner, "credits_200", 1, false), PlayPurchaseDecision.Decide(View(), owner, owner, known));
        Assert.Equal(new PlayDecision.Grant(owner, "credits_200", 2, true),
            PlayPurchaseDecision.Decide(View(quantity: 2), submitter, owner, known));
        Assert.Equal(new PlayDecision.Grant(owner, "credits_200", 1, false), PlayPurchaseDecision.Decide(View(), null, owner, known));
        // 8: a reference with no owner.
        Assert.Equal(new PlayDecision.Reject("no_account"), PlayPurchaseDecision.Decide(View(), submitter, null, known));
        // 9: a promo code redeemed in the Play Store has no reference.
        Assert.Equal(new PlayDecision.Grant(submitter, "credits_200", 1, false),
            PlayPurchaseDecision.Decide(View(reference: null), submitter, null, known));
        // 10: no reference and no submitter.
        Assert.IsType<PlayDecision.Unclaimed>(PlayPurchaseDecision.Decide(View(reference: null), null, null, known));
        // An empty or blank reference counts as absent (rules 9 and 10, never 8).
        Assert.Equal(new PlayDecision.Grant(submitter, "credits_200", 1, false),
            PlayPurchaseDecision.Decide(View(reference: ""), submitter, null, known));
        Assert.IsType<PlayDecision.Unclaimed>(PlayPurchaseDecision.Decide(View(reference: "  "), null, null, known));
    }

    [Fact]
    public void BL_32_parses_the_fields_it_reads_and_ignores_the_rest()
    {
        var view = PlayPurchaseView.Parse(PurchaseBody(accountRef: "ref-1", test: true, quantity: 2));
        Assert.NotNull(view);
        Assert.Equal("PURCHASED", view.PurchaseState);
        Assert.Equal([new PlayLineItem("credits_200", 2)], view.LineItems);
        Assert.Equal("ref-1", view.ObfuscatedAccountId);
        Assert.Equal("GPA.0000-0000-0000-00001", view.OrderId);
        Assert.Equal("IN", view.RegionCode);
        Assert.True(view.IsTestPurchase);
        Assert.Equal(new DateTimeOffset(2026, 12, 21, 6, 0, 0, TimeSpan.Zero), view.PurchaseCompletedAt);
        Assert.Null(PlayPurchaseView.Parse(Json("""{"productLineItem":[]}""")));
        Assert.Null(PlayPurchaseView.Parse(Json("""{"purchaseStateContext":{"purchaseState":1}}""")));
        Assert.False(PlayPurchaseView.Parse(PurchaseBody())!.IsTestPurchase);
        // BL-32: a missing, null, empty or blank obfuscatedExternalAccountId is absent.
        Assert.Null(PlayPurchaseView.Parse(PurchaseBody())!.ObfuscatedAccountId);
        Assert.Null(PlayPurchaseView.Parse(PurchaseBody(accountRef: ""))!.ObfuscatedAccountId);
        Assert.Null(PlayPurchaseView.Parse(PurchaseBody(accountRef: "   "))!.ObfuscatedAccountId);
        Assert.Null(PlayPurchaseView.Parse(Json(
            """{"purchaseStateContext":{"purchaseState":"PURCHASED"},"obfuscatedExternalAccountId":null}"""))!.ObfuscatedAccountId);
    }

    // ---------- BL-40, BL-41: notifications ----------

    [Fact]
    public void BL_40_each_claim_wrong_or_missing_and_the_expiry_edge()
    {
        var now = Start;
        RtdnClaims Good() => new([Audience], "https://accounts.google.com", PushEmail, true, now.ToUnixTimeSeconds() + 300);
        Assert.True(RtdnTokenCheck.Validate(Good(), Audience, PushEmail, now));
        Assert.True(RtdnTokenCheck.Validate(Good() with { Issuer = "accounts.google.com" }, Audience, PushEmail, now));
        Assert.True(RtdnTokenCheck.Validate(Good() with { Email = PushEmail.ToUpperInvariant() }, Audience, PushEmail, now));

        Assert.False(RtdnTokenCheck.Validate(Good() with { Audiences = ["https://ahaarly.com/other"] }, Audience, PushEmail, now));
        Assert.False(RtdnTokenCheck.Validate(Good() with { Audiences = [] }, Audience, PushEmail, now));
        // An audience list passes when it contains the configured value exactly (case and trailing slash matter).
        Assert.True(RtdnTokenCheck.Validate(Good() with { Audiences = [Audience, "extra"] }, Audience, PushEmail, now));
        Assert.True(RtdnTokenCheck.Validate(Good() with { Audiences = ["extra", Audience] }, Audience, PushEmail, now));
        Assert.False(RtdnTokenCheck.Validate(Good() with { Audiences = ["extra", "other"] }, Audience, PushEmail, now));
        Assert.False(RtdnTokenCheck.Validate(Good() with { Audiences = [Audience + "/"] }, Audience, PushEmail, now));
        Assert.False(RtdnTokenCheck.Validate(Good() with { Audiences = [Audience.ToUpperInvariant()] }, Audience, PushEmail, now));
        Assert.False(RtdnTokenCheck.Validate(Good() with { Issuer = "https://evil.example.com" }, Audience, PushEmail, now));
        Assert.False(RtdnTokenCheck.Validate(Good() with { Issuer = null }, Audience, PushEmail, now));
        Assert.False(RtdnTokenCheck.Validate(Good() with { Email = "other@fixture-project.iam.gserviceaccount.com" }, Audience, PushEmail, now));
        Assert.False(RtdnTokenCheck.Validate(Good() with { Email = null }, Audience, PushEmail, now));
        Assert.False(RtdnTokenCheck.Validate(Good() with { EmailVerified = false }, Audience, PushEmail, now));
        Assert.False(RtdnTokenCheck.Validate(Good() with { EmailVerified = null }, Audience, PushEmail, now));
        Assert.False(RtdnTokenCheck.Validate(Good() with { ExpiresAtUnixSeconds = null }, Audience, PushEmail, now));
        Assert.False(RtdnTokenCheck.Validate(Good(), Audience, null, now));
        Assert.False(RtdnTokenCheck.Validate(Good(), Audience, " ", now));

        // exp must be after now minus 60 seconds.
        Assert.True(RtdnTokenCheck.Validate(Good() with { ExpiresAtUnixSeconds = now.ToUnixTimeSeconds() - 59 }, Audience, PushEmail, now));
        Assert.False(RtdnTokenCheck.Validate(Good() with { ExpiresAtUnixSeconds = now.ToUnixTimeSeconds() - 60 }, Audience, PushEmail, now));
        Assert.False(RtdnTokenCheck.Validate(Good() with { ExpiresAtUnixSeconds = now.ToUnixTimeSeconds() - 61 }, Audience, PushEmail, now));
    }

    private static byte[] Push(string developerNotification, string messageId = "m-1", bool extra = false)
    {
        var data = Convert.ToBase64String(Encoding.UTF8.GetBytes(developerNotification));
        var wrapper = extra
            ? $$$"""{"message":{"data":"{{{data}}}","messageId":"{{{messageId}}}","message_id":"{{{messageId}}}","publishTime":"2026-12-21T06:00:00Z","attributes":{}},"subscription":"projects/fixture/subscriptions/play"}"""
            : $$"""{"message":{"data":"{{data}}","messageId":"{{messageId}}"},"subscription":"projects/fixture/subscriptions/play"}""";
        return Encoding.UTF8.GetBytes(wrapper);
    }

    private static string OneTimeNotification(int type, string token = "opaque-test-token-0001", string sku = "credits_200",
        string package = Package) =>
        $$$"""{"version":"1.0","packageName":"{{{package}}}","eventTimeMillis":"1766296800000","oneTimeProductNotification":{"version":"1.0","notificationType":{{{type}}},"purchaseToken":"{{{token}}}","sku":"{{{sku}}}"}}""";

    [Fact]
    public void BL_41_one_sample_per_kind()
    {
        var purchased = Assert.IsType<RtdnNotification.OneTime>(RtdnParser.Parse(Push(OneTimeNotification(1), extra: true)));
        Assert.Equal(("m-1", RtdnOneTimeKind.Purchased, 1, "opaque-test-token-0001", "credits_200"),
            (purchased.MessageId, purchased.Type, purchased.RawType, purchased.Token, purchased.Sku));
        Assert.DoesNotContain("opaque-test-token", purchased.ToString(), StringComparison.Ordinal);
        Assert.Equal(RtdnOneTimeKind.Canceled, Assert.IsType<RtdnNotification.OneTime>(RtdnParser.Parse(Push(OneTimeNotification(2)))).Type);
        var other = Assert.IsType<RtdnNotification.OneTime>(RtdnParser.Parse(Push(OneTimeNotification(7))));
        Assert.Equal((RtdnOneTimeKind.Other, 7), (other.Type, other.RawType));

        var voided = Assert.IsType<RtdnNotification.Voided>(RtdnParser.Parse(Push(
            $$$"""{"version":"1.0","packageName":"{{{Package}}}","voidedPurchaseNotification":{"purchaseToken":"opaque-test-token-0002","orderId":"GPA.1","productType":2,"refundType":1,"unknown":true}}""")));
        Assert.Equal(("opaque-test-token-0002", "GPA.1", 2, 1), (voided.Token, voided.OrderId, voided.ProductType, voided.RefundType));
        Assert.DoesNotContain("opaque-test-token", voided.ToString(), StringComparison.Ordinal);

        Assert.Equal(new RtdnNotification.Test("m-1"), RtdnParser.Parse(Push(
            $$$"""{"version":"1.0","packageName":"{{{Package}}}","eventTimeMillis":"1","testNotification":{"version":"1.0"}}""")));
        Assert.Equal(new RtdnNotification.Ignored("m-1", "package"),
            RtdnParser.Parse(Push(OneTimeNotification(1, package: "com.example.other"))));
        Assert.Equal(new RtdnNotification.Ignored("m-1", "subscription"), RtdnParser.Parse(Push(
            $$$"""{"version":"1.0","packageName":"{{{Package}}}","subscriptionNotification":{"version":"1.0","notificationType":4,"purchaseToken":"t"}}""")));
        Assert.Equal(new RtdnNotification.Ignored("m-1", "subscription"), RtdnParser.Parse(Push(
            $$$"""{"packageName":"{{{Package}}}","voidedPurchaseNotification":{"purchaseToken":"t","productType":1,"refundType":1}}""")));

        Assert.Equal(new RtdnNotification.Invalid("data"), RtdnParser.Parse(Encoding.UTF8.GetBytes(
            """{"message":{"data":"%%%not base64%%%","messageId":"m-1"}}""")));
        Assert.Equal(new RtdnNotification.Invalid("data"), RtdnParser.Parse(Encoding.UTF8.GetBytes(
            $$$"""{"message":{"data":"{{{Convert.ToBase64String(Encoding.UTF8.GetBytes("not json"))}}}","messageId":"m-1"}}""")));
        Assert.Equal(new RtdnNotification.Invalid("wrapper"), RtdnParser.Parse(Encoding.UTF8.GetBytes("not json")));
        Assert.Equal(new RtdnNotification.Invalid("wrapper"), RtdnParser.Parse(Encoding.UTF8.GetBytes("""{"subscription":"x"}""")));
        Assert.Equal(new RtdnNotification.Invalid("message_id"), RtdnParser.Parse(Encoding.UTF8.GetBytes(
            """{"message":{"data":"e30="}}""")));
        Assert.Equal(new RtdnNotification.Invalid("one_time"), RtdnParser.Parse(Push(OneTimeNotification(1, token: "bad token"))));
    }

    // ---------- BL-43: retry schedule ----------

    [Fact]
    public void BL_43_each_kind_sequence_and_stop_point()
    {
        var t0 = Start;
        // consume: 1, 5, 15, then 30 minutes, until 3 days after the grant.
        Assert.Equal(t0 + TimeSpan.FromMinutes(1), PlayRetrySchedule.Next(PlayRetryKind.Consume, 1, t0, t0));
        Assert.Equal(t0 + TimeSpan.FromMinutes(6), PlayRetrySchedule.Next(PlayRetryKind.Consume, 2, t0, t0 + TimeSpan.FromMinutes(1)));
        Assert.Equal(t0 + TimeSpan.FromMinutes(21), PlayRetrySchedule.Next(PlayRetryKind.Consume, 3, t0, t0 + TimeSpan.FromMinutes(6)));
        Assert.Equal(t0 + TimeSpan.FromMinutes(51), PlayRetrySchedule.Next(PlayRetryKind.Consume, 4, t0, t0 + TimeSpan.FromMinutes(21)));
        Assert.Equal(t0 + TimeSpan.FromMinutes(81), PlayRetrySchedule.Next(PlayRetryKind.Consume, 9, t0, t0 + TimeSpan.FromMinutes(51)));
        Assert.Equal(t0 + TimeSpan.FromDays(3), PlayRetrySchedule.Next(PlayRetryKind.Consume, 9, t0, t0 + TimeSpan.FromDays(3) - TimeSpan.FromMinutes(30)));
        Assert.Null(PlayRetrySchedule.Next(PlayRetryKind.Consume, 9, t0, t0 + TimeSpan.FromDays(3) - TimeSpan.FromMinutes(29)));

        // verify: 1, 5, 15, 60, then hourly, until 3 days after first seen.
        Assert.Equal(t0 + TimeSpan.FromMinutes(1), PlayRetrySchedule.Next(PlayRetryKind.Verify, 1, t0, t0));
        Assert.Equal(t0 + TimeSpan.FromMinutes(5), PlayRetrySchedule.Next(PlayRetryKind.Verify, 2, t0, t0));
        Assert.Equal(t0 + TimeSpan.FromMinutes(15), PlayRetrySchedule.Next(PlayRetryKind.Verify, 3, t0, t0));
        Assert.Equal(t0 + TimeSpan.FromMinutes(60), PlayRetrySchedule.Next(PlayRetryKind.Verify, 4, t0, t0));
        Assert.Equal(t0 + TimeSpan.FromMinutes(60), PlayRetrySchedule.Next(PlayRetryKind.Verify, 12, t0, t0));
        Assert.Null(PlayRetrySchedule.Next(PlayRetryKind.Verify, 12, t0, t0 + TimeSpan.FromDays(3) - TimeSpan.FromMinutes(59)));

        // pending: hourly for 3 days, then every 6 hours until 14 days.
        Assert.Equal(t0 + TimeSpan.FromHours(1), PlayRetrySchedule.Next(PlayRetryKind.Pending, 1, t0, t0));
        Assert.Equal(t0 + TimeSpan.FromDays(3), PlayRetrySchedule.Next(PlayRetryKind.Pending, 70, t0, t0 + TimeSpan.FromDays(3) - TimeSpan.FromHours(1)));
        Assert.Equal(t0 + TimeSpan.FromDays(3) + TimeSpan.FromHours(6), PlayRetrySchedule.Next(PlayRetryKind.Pending, 71, t0, t0 + TimeSpan.FromDays(3)));
        Assert.Equal(t0 + TimeSpan.FromDays(14), PlayRetrySchedule.Next(PlayRetryKind.Pending, 99, t0, t0 + TimeSpan.FromDays(14) - TimeSpan.FromHours(6)));
        Assert.Null(PlayRetrySchedule.Next(PlayRetryKind.Pending, 99, t0, t0 + TimeSpan.FromDays(14) - TimeSpan.FromHours(5)));

        // price: daily for 7 days after the consume.
        Assert.Equal(t0 + TimeSpan.FromDays(1), PlayRetrySchedule.Next(PlayRetryKind.Price, 1, t0, t0));
        Assert.Equal(t0 + TimeSpan.FromDays(7), PlayRetrySchedule.Next(PlayRetryKind.Price, 7, t0, t0 + TimeSpan.FromDays(6)));
        Assert.Null(PlayRetrySchedule.Next(PlayRetryKind.Price, 8, t0, t0 + TimeSpan.FromDays(7)));
    }

    // ---------- BL-45: clawback ----------

    [Theory]
    [InlineData(200, 200, 0, 1, null, 200, 0)]
    [InlineData(200, 50, 0, 1, null, 50, 150)]
    [InlineData(200, 0, 120, 1, null, 0, 80)]
    [InlineData(400, 300, 0, 2, 1, 200, 0)]
    [InlineData(400, 50, 0, 2, 1, 50, 150)]
    [InlineData(400, 0, 0, 2, 3, 0, 400)]
    public void BL_45_clawback_and_debt_in_credits(int initial, int remaining, int expired, int quantity, int? voidedQuantity,
        int clawback, int debt)
    {
        const long m = CreditsUnits.MicroPerCredit;
        Assert.Equal((clawback * m, debt * m),
            PlayClawback.Compute(initial * m, remaining * m, expired * m, quantity, voidedQuantity));
    }

    // ---------- BL-53: retention ----------

    [Fact]
    public void BL_53_purge_boundary_at_31_march()
    {
        static DateTimeOffset Ist(int y, int mo, int d, int h = 0, int mi = 0) =>
            new DateTimeOffset(y, mo, d, h, mi, 0, CreditsUnits.IstOffset).ToUniversalTime();
        var december = Ist(2026, 12, 21, 11, 30);
        var lastDay = Ist(2027, 3, 31, 23, 59);
        var april = Ist(2027, 4, 1, 0, 30);
        Assert.Equal(Ist(2035, 4, 1), PlayRetention.DeleteFrom(december));
        Assert.Equal(Ist(2035, 4, 1), PlayRetention.DeleteFrom(lastDay));
        Assert.Equal(Ist(2036, 4, 1), PlayRetention.DeleteFrom(april));

        // On 31 March 2035 (IST) everything from FY 2026-27 is kept; on 1 April 2035 it goes.
        var before = PlayRetention.PurgeCutoff(Ist(2035, 3, 31, 23, 59));
        Assert.False(december < before);
        Assert.False(lastDay < before);
        var after = PlayRetention.PurgeCutoff(Ist(2035, 4, 1, 0, 0));
        Assert.True(december < after);
        Assert.True(lastDay < after);
        Assert.False(april < after);
    }

    [Fact]
    public async Task BL_53_daily_job_purges_old_purchases_their_lot_entries_events_and_unclaimed_tokens()
    {
        await using var fixture = await BillingFixture.CreateAsync();
        var userId = await fixture.AddUserAsync();
        await using (var db = fixture.Db())
        {
            var lot = new CreditLot { UserId = userId, InitialMicro = 1, RemainingMicro = 0, Source = "play", GrantedAt = Start, ExpiresAt = Start };
            db.CreditLots.Add(lot);
            db.CreditLedgerEntries.Add(new CreditLedgerEntry { UserId = userId, Kind = "grant", AmountMicro = 1, LotId = lot.Id });
            db.CreditLedgerEntries.Add(new CreditLedgerEntry { UserId = userId, Kind = "expired", AmountMicro = 1, LotId = lot.Id });
            db.PlayPurchases.Add(new PlayPurchase { TokenHash = "old", ProductId = "credits_200", State = PlayPurchaseStates.Granted, FirstSeenAt = Start, LotId = lot.Id, UserId = userId });
            db.PlayPurchases.Add(new PlayPurchase { TokenHash = "new", ProductId = "credits_200", State = PlayPurchaseStates.Granted, FirstSeenAt = Start.AddYears(5) });
            db.PlayPurchases.Add(new PlayPurchase { TokenHash = "unclaimed", ProductId = "credits_200", State = PlayPurchaseStates.Unclaimed, FirstSeenAt = Start, TokenCiphertext = [1, 2, 3] });
            db.PlayEvents.Add(new PlayEvent { MessageId = "old-event", Kind = PlayEventKinds.Test, ReceivedAt = Start - TimeSpan.FromDays(31), ProcessedAt = Start });
            await db.SaveChangesAsync();
        }

        await using (var db = fixture.Db())
            await PlayBillingJobs.PurgeAsync(db, Start + TimeSpan.FromDays(4), default);
        await using (var db = fixture.Db())
        {
            Assert.Null(Assert.Single(db.PlayPurchases.AsNoTracking().Where(p => p.TokenHash == "unclaimed").ToList()).TokenCiphertext);
            Assert.Equal(3, await db.PlayPurchases.CountAsync());
            Assert.Empty(await db.PlayEvents.ToListAsync());
        }

        // 1 April 2035 IST: the December 2026 purchases go with their lot's ledger entries; the newer one stays.
        await using (var db = fixture.Db())
            await PlayBillingJobs.PurgeAsync(db, new DateTimeOffset(2035, 4, 1, 0, 0, 0, CreditsUnits.IstOffset), default);
        await using (var db = fixture.Db())
        {
            Assert.Equal(["new"], await db.PlayPurchases.Select(p => p.TokenHash).ToListAsync());
            Assert.Empty(await db.CreditLedgerEntries.ToListAsync());
        }
    }

    // ---------- BL-31..BL-36 with a fake Google client ----------

    [Fact]
    public async Task BL_31_BL_34_a_replayed_token_grants_once_and_answers_granted_again()
    {
        await using var fixture = await BillingFixture.CreateAsync();
        var userId = await fixture.AddUserAsync();
        const string token = "opaque-test-token-0001";
        fixture.Google.Answer(token, PurchaseBody(accountRef: await fixture.RefAsync(userId)));

        var first = await fixture.SendAsync(token, userId);
        Assert.Equal(PlayPurchaseOutcomeKind.Granted, first.Kind);
        Assert.Equal(200 * CreditsUnits.MicroPerCredit, first.CreditsMicro);
        // HA-26: end of the IST day, 60 days after the grant.
        Assert.Equal(CreditsUnits.LotExpiry(Start, 60), first.ExpiresAt);

        var again = await fixture.SendAsync(token, userId);
        Assert.Equal(first, again);
        Assert.Equal(1, fixture.Google.GetCalls);
        Assert.Equal(1, fixture.Google.ConsumeCalls);
        var lot = Assert.Single(await fixture.LotsAsync(userId));
        Assert.Equal(("play", 200 * CreditsUnits.MicroPerCredit), (lot.Source, lot.InitialMicro));

        var row = await fixture.PurchaseAsync(token);
        Assert.Equal(PlayPurchaseStates.Granted, row.State);
        Assert.Equal(lot.Id, row.LotId);
        Assert.Equal(row.Id.ToString("D"), lot.SourceId);
        Assert.NotNull(row.ConsumedAt);
        Assert.Null(row.TokenCiphertext);
        Assert.Equal((500m, "INR"), (row.PriceAmount!.Value, row.Currency!));
        Assert.Equal("ef9335818bf0cb8a3da1945429e9f8ce91ef2085cbcc56f905f56e021d43f50a", row.TokenHash);
        Assert.Equal(("GPA.0000-0000-0000-00001", "IN"), (row.OrderId!, row.RegionCode!));
        Assert.Equal(200 * CreditsUnits.MicroPerCredit, (await fixture.AccountAsync(userId)).BalanceMicro);
    }

    [Fact]
    public async Task BL_31_two_parallel_sends_of_one_new_token_make_one_Google_call_and_one_grant()
    {
        await using var fixture = await BillingFixture.CreateAsync();
        var userId = await fixture.AddUserAsync();
        const string token = "opaque-test-token-0002";
        fixture.Google.Answer(token, PurchaseBody(accountRef: await fixture.RefAsync(userId)));
        fixture.Google.Delay = TimeSpan.FromMilliseconds(200);

        var results = await Task.WhenAll(fixture.SendAsync(token, userId), fixture.SendAsync(token, userId));
        Assert.All(results, result => Assert.Equal(PlayPurchaseOutcomeKind.Granted, result.Kind));
        Assert.Equal(1, fixture.Google.GetCalls);
        Assert.Single(await fixture.LotsAsync(userId));
        await using var db = fixture.Db();
        Assert.Single(await db.PlayPurchases.ToListAsync());
    }

    [Fact]
    public async Task BL_34_quantity_two_grants_twice_the_credits_in_one_lot_and_repays_debt_first()
    {
        await using var fixture = await BillingFixture.CreateAsync();
        var userId = await fixture.AddUserAsync();
        await using (var db = fixture.Db())
        {
            db.AccountCredits.Add(new AccountCredit { UserId = userId, DebtMicro = 30 * CreditsUnits.MicroPerCredit,
                BalanceMicro = -30 * CreditsUnits.MicroPerCredit });
            await db.SaveChangesAsync();
        }
        const string token = "opaque-test-token-0003";
        fixture.Google.Answer(token, PurchaseBody(productId: "credits_500", quantity: 2, accountRef: await fixture.RefAsync(userId)));

        var outcome = await fixture.SendAsync(token, userId, "credits_500");
        Assert.Equal(1_000 * CreditsUnits.MicroPerCredit, outcome.CreditsMicro);
        var lot = Assert.Single(await fixture.LotsAsync(userId));
        Assert.Equal(1_000 * CreditsUnits.MicroPerCredit, lot.InitialMicro);
        Assert.Equal(970 * CreditsUnits.MicroPerCredit, lot.RemainingMicro);
        Assert.Equal(CreditsUnits.LotExpiry(Start, 90), lot.ExpiresAt);
        var account = await fixture.AccountAsync(userId);
        Assert.Equal((0L, 970 * CreditsUnits.MicroPerCredit), (account.DebtMicro, account.BalanceMicro));
        await using var check = fixture.Db();
        Assert.Contains(await check.CreditLedgerEntries.AsNoTracking().Select(e => e.Kind).ToListAsync(), kind => kind == "debt_repaid");
        Assert.Equal(2, (await fixture.PurchaseAsync(token)).Quantity);
    }

    [Fact]
    public async Task BL_33_BL_37_another_account_gets_the_credits_and_the_sender_hears_other_account()
    {
        await using var fixture = await BillingFixture.CreateAsync();
        var buyer = await fixture.AddUserAsync("buyer@example.com");
        var other = await fixture.AddUserAsync("second@example.com");
        const string token = "opaque-test-token-0004";
        fixture.Google.Answer(token, PurchaseBody(accountRef: await fixture.RefAsync(buyer)));

        Assert.Equal(PlayPurchaseOutcomeKind.OtherAccount, (await fixture.SendAsync(token, other)).Kind);
        Assert.Single(await fixture.LotsAsync(buyer));
        Assert.Empty(await fixture.LotsAsync(other));
        // A replay from the second account is still other_account; from the buyer it is granted.
        Assert.Equal(PlayPurchaseOutcomeKind.OtherAccount, (await fixture.SendAsync(token, other)).Kind);
        Assert.Equal(PlayPurchaseOutcomeKind.Granted, (await fixture.SendAsync(token, buyer)).Kind);
    }

    [Fact]
    public async Task BL_32_BL_33_pending_cancelled_rejected_unclaimed_and_Google_failures()
    {
        await using var fixture = await BillingFixture.CreateAsync();
        var userId = await fixture.AddUserAsync();
        var reference = await fixture.RefAsync(userId);

        fixture.Google.Answer("pending-token", PurchaseBody("PENDING", accountRef: reference));
        var pending = await fixture.SendAsync("pending-token", userId);
        Assert.Equal((PlayPurchaseOutcomeKind.Pending, "credits_200"), (pending.Kind, pending.ProductId));
        var pendingRow = await fixture.PurchaseAsync("pending-token");
        Assert.Equal((PlayPurchaseStates.Pending, userId), (pendingRow.State, pendingRow.UserId!.Value));
        Assert.Equal(Start + TimeSpan.FromHours(1), pendingRow.NextAttemptAt);
        Assert.NotNull(pendingRow.TokenCiphertext);

        fixture.Google.Answer("cancelled-token", PurchaseBody("CANCELLED", accountRef: reference));
        Assert.Equal(PlayPurchaseOutcomeKind.Cancelled, (await fixture.SendAsync("cancelled-token", userId)).Kind);
        Assert.Null((await fixture.PurchaseAsync("cancelled-token")).TokenCiphertext);

        // 404 or 410 from Google: invalid_token, final, so a replay is answered without calling Google.
        var invalid = await fixture.SendAsync("unknown-token", userId);
        Assert.Equal((PlayPurchaseOutcomeKind.Rejected, "invalid_token"), (invalid.Kind, invalid.Reason));
        fixture.Google.Purchases["gone-token"] = new PlayGoogleAnswer(410, null);
        Assert.Equal("invalid_token", (await fixture.SendAsync("gone-token", userId)).Reason);
        var callsSoFar = fixture.Google.GetCalls;
        Assert.Equal("invalid_token", (await fixture.SendAsync("unknown-token", userId)).Reason);
        Assert.Equal(callsSoFar, fixture.Google.GetCalls);

        fixture.Google.Answer("unknown-product", PurchaseBody(productId: "credits_9999", accountRef: reference));
        Assert.Equal("unknown_product", (await fixture.SendAsync("unknown-product", userId, "credits_9999")).Reason);
        fixture.Google.Answer("no-account", PurchaseBody(accountRef: "a-reference-nobody-owns"));
        Assert.Equal("no_account", (await fixture.SendAsync("no-account", userId)).Reason);
        Assert.Null((await fixture.PurchaseAsync("no-account")).UserId);

        // A notification for a purchase without a reference is unclaimed and keeps its ciphertext for now.
        fixture.Google.Answer("promo-token", PurchaseBody(accountRef: null));
        Assert.Equal(PlayPurchaseOutcomeKind.Unclaimed, (await fixture.SendAsync("promo-token", null)).Kind);
        Assert.NotNull((await fixture.PurchaseAsync("promo-token")).TokenCiphertext);
        // The app later sends it: a promo code redeemed in the Play Store goes to the sender.
        Assert.Equal(PlayPurchaseOutcomeKind.Granted, (await fixture.SendAsync("promo-token", userId)).Kind);

        // Any other failure: verify_failed, retried, ciphertext kept.
        fixture.Google.Purchases["flaky-token"] = new PlayGoogleAnswer(500, null);
        Assert.Equal(PlayPurchaseOutcomeKind.PlayUnavailable, (await fixture.SendAsync("flaky-token", userId)).Kind);
        var flaky = await fixture.PurchaseAsync("flaky-token");
        Assert.Equal((PlayPurchaseStates.VerifyFailed, 500), (flaky.State, flaky.LastGoogleStatus!.Value));
        Assert.Equal(Start + TimeSpan.FromMinutes(1), flaky.NextAttemptAt);
        Assert.NotNull(flaky.TokenCiphertext);

        // A 403 pauses every billing call for 15 minutes.
        fixture.Google.Purchases["forbidden-token"] = new PlayGoogleAnswer(403, null);
        await fixture.SendAsync("forbidden-token", userId);
        var calls = fixture.Google.GetCalls;
        fixture.Google.Answer("later-token", PurchaseBody(accountRef: reference));
        Assert.Equal(PlayPurchaseOutcomeKind.PlayUnavailable, (await fixture.SendAsync("later-token", userId)).Kind);
        Assert.Equal(calls, fixture.Google.GetCalls);
        fixture.Clock.Advance(TimeSpan.FromMinutes(15));
        Assert.Equal(PlayPurchaseOutcomeKind.Granted, (await fixture.SendAsync("later-token", userId)).Kind);
    }

    [Fact]
    public async Task BL_35_consume_failure_keeps_the_credits_and_the_retry_job_consumes_later()
    {
        await using var fixture = await BillingFixture.CreateAsync();
        var userId = await fixture.AddUserAsync();
        const string token = "opaque-test-token-0005";
        fixture.Google.Answer(token, PurchaseBody(accountRef: await fixture.RefAsync(userId)));
        fixture.Google.Consume = () => new PlayGoogleAnswer(503, null);

        Assert.Equal(PlayPurchaseOutcomeKind.Granted, (await fixture.SendAsync(token, userId)).Kind);
        var row = await fixture.PurchaseAsync(token);
        Assert.Null(row.ConsumedAt);
        Assert.NotNull(row.TokenCiphertext);
        Assert.Equal(Start + TimeSpan.FromMinutes(1), row.NextAttemptAt);
        Assert.Equal(0, fixture.Google.OrderCalls);
        Assert.Single(await fixture.LotsAsync(userId));

        // "Already consumed" counts as success.
        fixture.Google.Consume = () => new PlayGoogleAnswer(400,
            Json("""{"error":{"code":400,"message":"The purchase token has already been consumed.","errors":[{"reason":"purchaseTokenAlreadyConsumed"}]}}"""));
        fixture.Clock.Advance(TimeSpan.FromMinutes(1));
        await using (var db = fixture.Db())
            Assert.Equal(1, await fixture.Jobs.RunRetryJobAsync(db, default));
        row = await fixture.PurchaseAsync(token);
        Assert.NotNull(row.ConsumedAt);
        Assert.Null(row.TokenCiphertext);
        Assert.Null(row.NextAttemptAt);
        Assert.Equal(1, fixture.Google.OrderCalls);
        Assert.Single(await fixture.LotsAsync(userId));
    }

    [Fact]
    public async Task BL_36_a_price_failure_is_retried_daily()
    {
        await using var fixture = await BillingFixture.CreateAsync();
        var userId = await fixture.AddUserAsync();
        const string token = "opaque-test-token-0006";
        fixture.Google.Answer(token, PurchaseBody(accountRef: await fixture.RefAsync(userId)));
        fixture.Google.Order = _ => new PlayGoogleAnswer(500, null);
        await fixture.SendAsync(token, userId);
        var row = await fixture.PurchaseAsync(token);
        Assert.Null(row.PriceAmount);
        Assert.Equal(row.ConsumedAt!.Value + TimeSpan.FromDays(1), row.NextAttemptAt);

        fixture.Google.Order = _ => new PlayGoogleAnswer(200, OrderBody("99", 500_000_000));
        fixture.Clock.Advance(TimeSpan.FromDays(1));
        await using (var db = fixture.Db())
            await fixture.Jobs.RunRetryJobAsync(db, default);
        row = await fixture.PurchaseAsync(token);
        Assert.Equal((99.5m, "INR"), (row.PriceAmount!.Value, row.Currency!));
        Assert.Null(row.NextAttemptAt);
    }

    [Fact]
    public async Task BL_43_pending_purchase_completes_through_the_retry_job()
    {
        await using var fixture = await BillingFixture.CreateAsync();
        var userId = await fixture.AddUserAsync();
        var reference = await fixture.RefAsync(userId);
        const string token = "opaque-test-token-0007";
        fixture.Google.Answer(token, PurchaseBody("PENDING", accountRef: reference));
        Assert.Equal(PlayPurchaseOutcomeKind.Pending, (await fixture.SendAsync(token, userId)).Kind);

        fixture.Google.Answer(token, PurchaseBody(accountRef: reference));
        fixture.Clock.Advance(TimeSpan.FromHours(1));
        await using (var db = fixture.Db())
            await fixture.Jobs.RunRetryJobAsync(db, default);
        Assert.Equal(PlayPurchaseStates.Granted, (await fixture.PurchaseAsync(token)).State);
        Assert.Single(await fixture.LotsAsync(userId));
    }

    [Fact]
    public async Task BL_38_an_abandoned_row_drops_its_token_ciphertext_in_the_same_write()
    {
        await using var fixture = await BillingFixture.CreateAsync();
        var userId = await fixture.AddUserAsync();
        var reference = await fixture.RefAsync(userId);

        // Verification keeps failing: the retry after the 3-day window abandons the row and drops the token.
        const string failing = "opaque-test-token-0012";
        fixture.Google.Purchases[failing] = new PlayGoogleAnswer(500, null);
        await fixture.SendAsync(failing, userId);
        // A pending payment that never completes: the retry after the 14-day window abandons it.
        const string pending = "opaque-test-token-0013";
        fixture.Google.Answer(pending, PurchaseBody("PENDING", accountRef: reference));
        await fixture.SendAsync(pending, userId);
        Assert.NotNull((await fixture.PurchaseAsync(failing)).TokenCiphertext);
        Assert.NotNull((await fixture.PurchaseAsync(pending)).TokenCiphertext);

        fixture.Clock.Advance(TimeSpan.FromDays(3));
        await using (var db = fixture.Db())
            await fixture.Jobs.RunRetryJobAsync(db, default);
        var failed = await fixture.PurchaseAsync(failing);
        Assert.Equal(PlayPurchaseStates.Abandoned, failed.State);
        Assert.Null(failed.TokenCiphertext);
        Assert.Null(failed.NextAttemptAt);
        Assert.Equal(PlayPurchaseStates.Pending, (await fixture.PurchaseAsync(pending)).State);

        fixture.Clock.Advance(TimeSpan.FromDays(11));
        await using (var db = fixture.Db())
            await fixture.Jobs.RunRetryJobAsync(db, default);
        var gaveUp = await fixture.PurchaseAsync(pending);
        Assert.Equal(PlayPurchaseStates.Abandoned, gaveUp.State);
        Assert.Null(gaveUp.TokenCiphertext);
        Assert.Null(gaveUp.NextAttemptAt);

        // The app sends the token again: the row is processed with it and grants.
        fixture.Google.Answer(pending, PurchaseBody(accountRef: reference));
        Assert.Equal(PlayPurchaseOutcomeKind.Granted, (await fixture.SendAsync(pending, userId)).Kind);
        Assert.Single(await fixture.LotsAsync(userId));
    }

    [Fact]
    public async Task BL_38_an_unclaimed_token_is_kept_for_3_days_from_first_seen()
    {
        await using var fixture = await BillingFixture.CreateAsync();
        await using (var db = fixture.Db())
        {
            db.PlayPurchases.Add(new PlayPurchase { TokenHash = "unclaimed", ProductId = "credits_200",
                State = PlayPurchaseStates.Unclaimed, FirstSeenAt = Start, TokenCiphertext = [1, 2, 3] });
            await db.SaveChangesAsync();
        }
        await using (var db = fixture.Db())
            await PlayBillingJobs.PurgeAsync(db, Start + TimeSpan.FromDays(3), default);
        await using (var db = fixture.Db())
            Assert.NotNull((await db.PlayPurchases.AsNoTracking().SingleAsync()).TokenCiphertext);
        await using (var db = fixture.Db())
            await PlayBillingJobs.PurgeAsync(db, Start + TimeSpan.FromDays(3) + TimeSpan.FromSeconds(1), default);
        await using (var db = fixture.Db())
            Assert.Null((await db.PlayPurchases.AsNoTracking().SingleAsync()).TokenCiphertext);
    }

    // ---------- BL-45: voids ----------

    [Fact]
    public async Task BL_45_a_void_claws_back_unused_credits_turns_spent_ones_into_debt_and_runs_once()
    {
        await using var fixture = await BillingFixture.CreateAsync();
        var userId = await fixture.AddUserAsync();
        const string token = "opaque-test-token-0008";
        fixture.Google.Answer(token, PurchaseBody(accountRef: await fixture.RefAsync(userId)));
        await fixture.SendAsync(token, userId);
        // Spend 150 of the 200 credits.
        await using (var db = fixture.Db())
            await fixture.Ledger.ApplyAdminAdjustmentAsync(db, userId, -150 * CreditsUnits.MicroPerCredit, null, "op@example.com",
                "Simulated use", default);

        await using (var db = fixture.Db())
        {
            var row = await db.PlayPurchases.SingleAsync();
            Assert.True(await fixture.Processor.VoidAsync(db, row, Start, 0, 1, null, default));
        }
        var voided = await fixture.PurchaseAsync(token);
        Assert.Equal((PlayPurchaseStates.Voided, 50 * CreditsUnits.MicroPerCredit, 150 * CreditsUnits.MicroPerCredit, 0, 1),
            (voided.State, voided.ClawedBackMicro, voided.DebtAddedMicro, voided.VoidedSource!.Value, voided.VoidedReason!.Value));
        var account = await fixture.AccountAsync(userId);
        Assert.Equal((150 * CreditsUnits.MicroPerCredit, -150 * CreditsUnits.MicroPerCredit), (account.DebtMicro, account.BalanceMicro));
        Assert.Equal(0, Assert.Single(await fixture.LotsAsync(userId)).RemainingMicro);

        await using (var db = fixture.Db())
        {
            var row = await db.PlayPurchases.SingleAsync();
            Assert.False(await fixture.Processor.VoidAsync(db, row, Start, 0, 1, null, default));
            Assert.Empty(await fixture.Ledger.VerifyLedgerConsistencyAsync(db, default));
        }
        Assert.Equal(150 * CreditsUnits.MicroPerCredit, (await fixture.AccountAsync(userId)).DebtMicro);
        // A voided token answers cancelled.
        Assert.Equal(PlayPurchaseOutcomeKind.Cancelled, (await fixture.SendAsync(token, userId)).Kind);
    }

    [Fact]
    public async Task BL_45_a_void_of_a_purchase_never_granted_only_records_the_void()
    {
        await using var fixture = await BillingFixture.CreateAsync();
        var userId = await fixture.AddUserAsync();
        const string token = "opaque-test-token-0009";
        fixture.Google.Answer(token, PurchaseBody("PENDING", accountRef: await fixture.RefAsync(userId)));
        await fixture.SendAsync(token, userId);
        await using (var db = fixture.Db())
            await fixture.Jobs.VoidMatchingAsync(db, token, null, Start, 2, 7, null, default);
        var row = await fixture.PurchaseAsync(token);
        Assert.Equal((PlayPurchaseStates.Voided, 0L, 0L, 7), (row.State, row.ClawedBackMicro, row.DebtAddedMicro, row.VoidedReason!.Value));
        Assert.Null(row.NextAttemptAt);
        Assert.Empty(await fixture.LotsAsync(userId));
    }

    // ---------- BL-42: the notification queue ----------

    [Fact]
    public async Task BL_42_a_purchased_notification_for_an_app_submitted_token_grants_nothing_twice()
    {
        await using var fixture = await BillingFixture.CreateAsync();
        var userId = await fixture.AddUserAsync();
        const string token = "opaque-test-token-0010";
        fixture.Google.Answer(token, PurchaseBody(accountRef: await fixture.RefAsync(userId)));
        await fixture.SendAsync(token, userId);

        await using (var db = fixture.Db())
        {
            var hash = PlayBillingKeys.TokenHash(token);
            db.PlayEvents.Add(new PlayEvent
            {
                MessageId = "push-1", Kind = PlayEventKinds.OneTime, NotificationType = 1, ProductId = "credits_200",
                TokenHash = hash, TokenCiphertext = PlayBillingKeys.Encrypt(fixture.Config.TokenKey!, hash, token),
                ReceivedAt = Start,
            });
            await db.SaveChangesAsync();
            Assert.Equal(1, await fixture.Jobs.ProcessDueEventsAsync(db, default));
        }
        Assert.Single(await fixture.LotsAsync(userId));
        Assert.Equal(1, fixture.Google.GetCalls);
        await using (var db = fixture.Db())
        {
            var processed = await db.PlayEvents.AsNoTracking().SingleAsync();
            Assert.NotNull(processed.ProcessedAt);
            Assert.Null(processed.TokenCiphertext);
        }
    }

    [Fact]
    public async Task BL_42_a_purchased_notification_grants_with_the_app_closed_and_a_canceled_one_voids()
    {
        await using var fixture = await BillingFixture.CreateAsync();
        var userId = await fixture.AddUserAsync();
        const string token = "opaque-test-token-0011";
        fixture.Google.Answer(token, PurchaseBody(accountRef: await fixture.RefAsync(userId)));
        var hash = PlayBillingKeys.TokenHash(token);
        async Task Queue(string messageId, int type)
        {
            await using var db = fixture.Db();
            db.PlayEvents.Add(new PlayEvent
            {
                MessageId = messageId, Kind = PlayEventKinds.OneTime, NotificationType = type, ProductId = "credits_200",
                TokenHash = hash, TokenCiphertext = PlayBillingKeys.Encrypt(fixture.Config.TokenKey!, hash, token),
                ReceivedAt = fixture.Clock.GetUtcNow(),
            });
            await db.SaveChangesAsync();
            await fixture.Jobs.ProcessDueEventsAsync(db, default);
        }
        await Queue("push-purchased", 1);
        Assert.Equal(PlayPurchaseStates.Granted, (await fixture.PurchaseAsync(token)).State);

        fixture.Google.Answer(token, PurchaseBody("CANCELLED", accountRef: await fixture.RefAsync(userId)));
        await Queue("push-canceled", 2);
        var row = await fixture.PurchaseAsync(token);
        Assert.Equal((PlayPurchaseStates.Voided, 200 * CreditsUnits.MicroPerCredit), (row.State, row.ClawedBackMicro));
        Assert.Equal(0, (await fixture.AccountAsync(userId)).BalanceMicro);
    }

    [Fact]
    public async Task BL_42_rows_wait_while_the_service_is_not_configured()
    {
        await using var fixture = await BillingFixture.CreateAsync(configured: false);
        await using var db = fixture.Db();
        db.PlayEvents.Add(new PlayEvent { MessageId = "waiting", Kind = PlayEventKinds.OneTime, NotificationType = 1, ProductId = "credits_200", TokenHash = "h", ReceivedAt = Start });
        await db.SaveChangesAsync();
        Assert.Equal(0, await fixture.Jobs.ProcessDueEventsAsync(db, default));
        var row = await db.PlayEvents.AsNoTracking().SingleAsync();
        Assert.Null(row.ProcessedAt);
        Assert.Equal(Start + TimeSpan.FromMinutes(10), row.NextAttemptAt);
    }

    // ---------- BL-44: voided purchases poll ----------

    private static JsonElement VoidedPage(string? next, params (string Token, string? OrderId, int Reason)[] entries)
    {
        var list = new JsonArray();
        foreach (var (token, orderId, reason) in entries)
        {
            var item = new JsonObject
            {
                ["kind"] = "androidpublisher#voidedPurchase",
                ["purchaseToken"] = token,
                ["voidedTimeMillis"] = Start.AddHours(1).ToUnixTimeMilliseconds().ToString(System.Globalization.CultureInfo.InvariantCulture),
                ["voidedSource"] = 0,
                ["voidedReason"] = reason,
            };
            if (orderId is not null)
                item["orderId"] = orderId;
            list.Add((JsonNode?)item);
        }
        var root = new JsonObject { ["voidedPurchases"] = list };
        if (next is not null)
            root["tokenPagination"] = new JsonObject { ["nextPageToken"] = next };
        return JsonSerializer.SerializeToElement(root);
    }

    [Fact]
    public async Task BL_44_two_pages_a_match_by_order_id_an_unmatched_entry_and_a_failed_page_keeps_the_old_end_time()
    {
        await using var fixture = await BillingFixture.CreateAsync();
        var userId = await fixture.AddUserAsync();
        var reference = await fixture.RefAsync(userId);
        fixture.Google.Answer("granted-a", PurchaseBody(accountRef: reference, orderId: "GPA.A"));
        fixture.Google.Answer("granted-b", PurchaseBody(accountRef: reference, orderId: "GPA.B"));
        await fixture.SendAsync("granted-a", userId);
        await fixture.SendAsync("granted-b", userId);

        fixture.Google.Voided = page => page switch
        {
            null => new PlayGoogleAnswer(200, VoidedPage("page-2", ("granted-a", "GPA.A", 1))),
            // Another token for order GPA.B (Google may list a token the server never saw): matched by order id.
            "page-2" => new PlayGoogleAnswer(200, VoidedPage(null, ("other-token-for-b", "GPA.B", 5), ("never-seen", "GPA.Z", 7))),
            _ => new PlayGoogleAnswer(500, null),
        };
        PlayVoidedPollResult result;
        await using (var db = fixture.Db())
            result = await fixture.Jobs.RunVoidedPollAsync(db, default);
        Assert.Equal(new PlayVoidedPollResult(true, 3, null), result);
        var requests = fixture.Google.VoidedRequests.ToArray();
        Assert.Equal([null, "page-2"], requests.Select(r => r.Page));
        // First poll: 30 days back (just inside Google's window).
        Assert.Equal((Start - PlayBillingJobs.PollFloor).ToUnixTimeMilliseconds(), requests[0].Start);
        Assert.Equal(Start.ToUnixTimeMilliseconds(), requests[0].End);
        Assert.Equal(PlayPurchaseStates.Voided, (await fixture.PurchaseAsync("granted-a")).State);
        var b = await fixture.PurchaseAsync("granted-b");
        Assert.Equal((PlayPurchaseStates.Voided, 5), (b.State, b.VoidedReason!.Value));
        await using (var db = fixture.Db())
        {
            var unmatched = await db.PlayEvents.AsNoTracking().Where(e => e.Kind == PlayEventKinds.VoidUnmatched).ToListAsync();
            Assert.Equal("GPA.Z", Assert.Single(unmatched).OrderId);
        }

        // The next poll starts at the last end minus 2 days; a failed page records the failure and keeps that end.
        fixture.Clock.Advance(TimeSpan.FromDays(1));
        fixture.Google.Voided = page => page is null
            ? new PlayGoogleAnswer(200, VoidedPage("page-2", ("never-seen", "GPA.Z", 7)))
            : new PlayGoogleAnswer(500, null);
        await using (var db = fixture.Db())
            result = await fixture.Jobs.RunVoidedPollAsync(db, default);
        Assert.Equal(new PlayVoidedPollResult(false, 1, "http_500"), result);
        Assert.Equal((Start - TimeSpan.FromDays(2)).ToUnixTimeMilliseconds(), fixture.Google.VoidedRequests.ToArray()[2].Start);

        fixture.Clock.Advance(TimeSpan.FromDays(1));
        fixture.Google.Voided = _ => new PlayGoogleAnswer(200, VoidedPage(null));
        await using (var db = fixture.Db())
        {
            Assert.True((await fixture.Jobs.RunVoidedPollAsync(db, default)).Succeeded);
            // Still the first poll's end minus 2 days, since the failed poll saved nothing.
            Assert.Equal((Start - TimeSpan.FromDays(2)).ToUnixTimeMilliseconds(), fixture.Google.VoidedRequests.ToArray()[^1].Start);
            // The unmatched void is recorded once.
            Assert.Single(await db.PlayEvents.AsNoTracking().Where(e => e.Kind == PlayEventKinds.VoidUnmatched).ToListAsync());
        }
    }

    // ---------- BL-52: account deletion ----------

    [Fact]
    public async Task BL_52_deletion_removes_the_reference_keeps_purchases_and_a_later_send_is_no_account()
    {
        using var issuer = new TestGoogleIssuer();
        var google = new FakePlayApi();
        await using var origin = await OriginAsync(issuer, google);
        using var client = origin.Factory.CreateClient();
        var idToken = issuer.MintIdToken("billing-deleted-sub", "billing-deleted@example.com");
        (await client.PostAsJsonAsync("/api/v1/auth/google", new { idToken })).EnsureSuccessStatusCode();

        using var scope = origin.Factory.Services.CreateScope();
        var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
        var config = scope.ServiceProvider.GetRequiredService<PlayBillingServiceConfig>();
        var processor = scope.ServiceProvider.GetRequiredService<PlayPurchaseProcessor>();
        var user = await db.Users.SingleAsync();
        var reference = await PlayBillingEndpoints.AccountRefAsync(db, config.RefKey!, user.Id, default);
        google.Answer("before-deletion", PurchaseBody(accountRef: reference));
        google.Consume = () => new PlayGoogleAnswer(503, null);
        Assert.Equal(PlayPurchaseOutcomeKind.Granted,
            (await processor.ProcessAsync(db, "before-deletion", "credits_200", user.Id, default)).Kind);

        var request = await client.PostAsJsonAsync("/api/v1/account/deletion-request", new { idToken });
        var deletion = (await request.Content.ReadFromJsonAsync<JsonElement>()).GetProperty("reference").GetGuid();
        db.ChangeTracker.Clear();
        Assert.Equal("billing-deleted@example.com", await AccountDeletionEndpoints.Complete(db, deletion, default));
        db.ChangeTracker.Clear();

        Assert.Empty(await db.PlayAccountRefs.AsNoTracking().ToListAsync());
        var kept = await db.PlayPurchases.AsNoTracking().SingleAsync();
        Assert.Null(kept.UserId);
        Assert.Equal(PlayPurchaseStates.Granted, kept.State);

        // The retry job still consumes a purchase granted before the deletion.
        google.Consume = () => new PlayGoogleAnswer(204, null);
        var jobs = scope.ServiceProvider.GetRequiredService<PlayBillingJobs>();
        var row = await db.PlayPurchases.SingleAsync();
        row.NextAttemptAt = db.Now().AddMinutes(-1);
        await db.SaveChangesAsync();
        Assert.Equal(1, await jobs.RunRetryJobAsync(db, default));
        db.ChangeTracker.Clear();
        Assert.NotNull((await db.PlayPurchases.AsNoTracking().SingleAsync()).ConsumedAt);

        // A later purchase for the deleted account's reference is no_account (never consumed: Google refunds it).
        google.Answer("after-deletion", PurchaseBody(accountRef: reference));
        var later = await processor.ProcessAsync(db, "after-deletion", "credits_200", null, default);
        Assert.Equal((PlayPurchaseOutcomeKind.Rejected, "no_account"), (later.Kind, later.Reason));
    }

    // ---------- Over HTTP: BL-07, BL-30, BL-37, BL-40..BL-42, BL-55, BL-61 ----------

    private static async Task<TestOrigin> OriginAsync(TestGoogleIssuer issuer, FakePlayApi google,
        IReadOnlyDictionary<string, string?>? config = null, FakeVerifier? verifier = null,
        Action<IServiceCollection>? services = null)
    {
        var values = new Dictionary<string, string?>(config ?? Configured());
        return await TestOrigin.CreateAsync(extraConfig: values, googleIssuer: issuer, configureServices: s =>
        {
            s.RemoveAll<IPlayDeveloperApi>();
            s.AddSingleton<IPlayDeveloperApi>(google);
            s.RemoveAll<IRtdnSignatureVerifier>();
            s.AddSingleton<IRtdnSignatureVerifier>(verifier ?? new FakeVerifier());
            // The tests run the jobs themselves.
            var worker = s.Single(d => d.ServiceType == typeof(IHostedService) && d.ImplementationType == typeof(PlayBillingWorker));
            s.Remove(worker);
            services?.Invoke(s);
        });
    }

    private static async Task SaveSettingsAsync(TestOrigin origin, string mode, params string[] testers)
    {
        using var scope = origin.Factory.Services.CreateScope();
        var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
        await PlayBillingSettingsCache.EnsureSeededAsync(db, default);
        var current = await db.PlayBillingSettingsVersions.MaxAsync(s => s.Version);
        Assert.True(await HostedAiConfigEditor.SavePlayBillingSettingsAsync(db, current, new PlayBillingSettingsVersion
        {
            Version = current + 1, SellMode = mode, TesterEmails = string.Join('\n', testers), PurchaseWaitMs = 2_000,
            EffectiveAt = db.Now(), Operator = "op@example.com", Reason = "Test",
        }, default));
        scope.ServiceProvider.GetRequiredService<PlayBillingSettingsCache>().Invalidate();
    }

    private static async Task<HttpClient> SignedInAsync(TestOrigin origin, TestGoogleIssuer issuer, string sub)
    {
        using var auth = origin.Factory.CreateClient();
        var bearer = await origin.SignInAsync(auth, issuer, sub, sub + "@example.com");
        var client = origin.Factory.CreateClient();
        client.DefaultRequestHeaders.Authorization = new AuthenticationHeaderValue("Bearer", bearer);
        return client;
    }

    [Fact]
    public async Task BL_07_summary_for_each_effective_state_testers_blocked_and_a_pending_purchase()
    {
        using var issuer = new TestGoogleIssuer();
        await using var origin = await OriginAsync(issuer, new FakePlayApi());
        using var tester = await SignedInAsync(origin, issuer, "billing-tester");
        using var stranger = await SignedInAsync(origin, issuer, "billing-stranger");

        async Task<JsonElement> Summary(HttpClient client) => await client.GetFromJsonAsync<JsonElement>("/api/credits");

        // off (the Default)
        var off = await Summary(tester);
        Assert.Equal(JsonValueKind.Null, off.GetProperty("playBilling").ValueKind);
        Assert.Equal(JsonValueKind.Array, off.GetProperty("pendingPurchases").ValueKind);
        Assert.Empty(off.GetProperty("pendingPurchases").EnumerateArray());

        // testers
        await SaveSettingsAsync(origin, "testers", "BILLING-TESTER@example.com");
        var offered = (await Summary(tester)).GetProperty("playBilling");
        Assert.Equal(JsonValueKind.Object, offered.ValueKind);
        var reference = offered.GetProperty("accountRef").GetString();
        Assert.Matches("^[A-Za-z0-9_-]{43}$", reference!);
        Assert.Equal(["credits_trial_30:30:30", "credits_200:200:60", "credits_500:500:90"],
            offered.GetProperty("packs").EnumerateArray().Select(p =>
                $"{p.GetProperty("productId").GetString()}:{p.GetProperty("credits").GetInt32()}:{p.GetProperty("validityDays").GetInt32()}"));
        Assert.Equal(JsonValueKind.Null, (await Summary(stranger)).GetProperty("playBilling").ValueKind);
        // The stored reference is returned again, never recomputed.
        Assert.Equal(reference, (await Summary(tester)).GetProperty("playBilling").GetProperty("accountRef").GetString());

        // on
        await SaveSettingsAsync(origin, "on");
        Assert.Equal(JsonValueKind.Object, (await Summary(stranger)).GetProperty("playBilling").ValueKind);

        // a blocked account and a pending purchase
        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var strangerUser = await db.Users.SingleAsync(u => u.Email == "billing-stranger@example.com");
            await scope.ServiceProvider.GetRequiredService<CreditsLedger>().RunWithAccountLockAsync(db, strangerUser.Id,
                (account, _) => { account.AiBlocked = true; return Task.FromResult(true); }, default);
            var testerUser = await db.Users.SingleAsync(u => u.Email == "billing-tester@example.com");
            db.PlayPurchases.Add(new PlayPurchase
            {
                TokenHash = "pending-hash", ProductId = "credits_200", State = PlayPurchaseStates.Pending,
                UserId = testerUser.Id, FirstSeenAt = new DateTimeOffset(2026, 12, 21, 6, 0, 0, TimeSpan.Zero),
            });
            await db.SaveChangesAsync();
        }
        Assert.Equal(JsonValueKind.Null, (await Summary(stranger)).GetProperty("playBilling").ValueKind);
        var pending = Assert.Single((await Summary(tester)).GetProperty("pendingPurchases").EnumerateArray());
        Assert.Equal("credits_200", pending.GetProperty("productId").GetString());
        Assert.Equal(new DateTimeOffset(2026, 12, 21, 6, 0, 0, TimeSpan.Zero), pending.GetProperty("since").GetDateTimeOffset());

        // not configured, whatever the switch says
        using var otherIssuer = new TestGoogleIssuer();
        await using var unconfigured = await OriginAsync(otherIssuer, new FakePlayApi(), new Dictionary<string, string?>());
        await SaveSettingsAsync(unconfigured, "on");
        using var anyone = await SignedInAsync(unconfigured, otherIssuer, "billing-unconfigured");
        Assert.Equal(JsonValueKind.Null, (await Summary(anyone)).GetProperty("playBilling").ValueKind);
    }

    private static HttpRequestMessage PurchasePost(string? productId, string? token, (string Name, string Value)? integrity = null)
    {
        var message = new HttpRequestMessage(HttpMethod.Post, "/api/credits/play/purchases")
        {
            Content = JsonContent.Create(new { productId, purchaseToken = token }),
        };
        if (integrity is { } header)
        {
            message.Headers.TryAddWithoutValidation(header.Name, header.Value);
            message.Headers.TryAddWithoutValidation(PlayIntegrityCapture.WaitHeader, "300");
        }
        return message;
    }

    [Fact]
    public async Task BL_30_BL_37_one_case_per_check_and_the_answers()
    {
        using var issuer = new TestGoogleIssuer();
        var google = new FakePlayApi();
        await using var origin = await OriginAsync(issuer, google);
        await SaveSettingsAsync(origin, "on");
        using var client = await SignedInAsync(origin, issuer, "billing-buyer");

        // 1: no session.
        using (var anonymous = origin.Factory.CreateClient())
        using (var response = await anonymous.SendAsync(PurchasePost("credits_200", "opaque-test-token-0001")))
            Assert.Equal(HttpStatusCode.Unauthorized, response.StatusCode);

        // 4: the body, before any Google call.
        foreach (var (product, token) in new (string?, string?)[]
                 {
                     (null, "t"), ("Credits_200", "t"), ("credits_200", null), ("credits_200", ""),
                     ("credits_200", "has space"), ("credits_200", new string('x', 4_097)),
                 })
        {
            using var response = await client.SendAsync(PurchasePost(product, token));
            Assert.Equal(HttpStatusCode.BadRequest, response.StatusCode);
            Assert.Equal("invalid_request", (await response.Content.ReadFromJsonAsync<JsonElement>()).GetProperty("error").GetString());
        }
        Assert.Equal(0, google.GetCalls);

        // Granted, with the reference from the summary.
        var summary = await client.GetFromJsonAsync<JsonElement>("/api/credits");
        var reference = summary.GetProperty("playBilling").GetProperty("accountRef").GetString();
        google.Answer("opaque-test-token-0001", PurchaseBody(accountRef: reference));
        using (var response = await client.SendAsync(PurchasePost("credits_200", "opaque-test-token-0001")))
        {
            Assert.Equal(HttpStatusCode.OK, response.StatusCode);
            var body = await response.Content.ReadFromJsonAsync<JsonElement>();
            Assert.Equal("granted", body.GetProperty("status").GetString());
            Assert.Equal("credits_200", body.GetProperty("productId").GetString());
            Assert.Equal(200, body.GetProperty("credits").GetInt32());
            Assert.True(body.TryGetProperty("expiresAt", out _));
        }
        Assert.Equal(200, (await client.GetFromJsonAsync<JsonElement>("/api/credits")).GetProperty("balanceCredits").GetInt64());

        // Pending, cancelled, rejected and Google failing.
        google.Answer("pending-token", PurchaseBody("PENDING", accountRef: reference));
        google.Answer("cancelled-token", PurchaseBody("CANCELLED", accountRef: reference));
        google.Purchases["failing-token"] = new PlayGoogleAnswer(500, null);
        async Task<(HttpStatusCode, JsonElement, string?)> Send(string token)
        {
            using var response = await client.SendAsync(PurchasePost("credits_200", token));
            return (response.StatusCode, await response.Content.ReadFromJsonAsync<JsonElement>(),
                response.Headers.RetryAfter?.Delta?.TotalSeconds.ToString(System.Globalization.CultureInfo.InvariantCulture));
        }
        var pending = await Send("pending-token");
        Assert.Equal((HttpStatusCode.OK, "pending"), (pending.Item1, pending.Item2.GetProperty("status").GetString()));
        Assert.Equal("credits_200", pending.Item2.GetProperty("productId").GetString());
        Assert.Equal("cancelled", (await Send("cancelled-token")).Item2.GetProperty("status").GetString());
        var rejected = await Send("missing-token");
        Assert.Equal(("rejected", "invalid_token"),
            (rejected.Item2.GetProperty("status").GetString(), rejected.Item2.GetProperty("reason").GetString()));
        var failing = await Send("failing-token");
        Assert.Equal((HttpStatusCode.ServiceUnavailable, "play_unavailable", "60"),
            (failing.Item1, failing.Item2.GetProperty("error").GetString(), failing.Item3));

        // 5: at most 30 requests per account per hour (5 sent above).
        for (var i = 0; i < 25; i++)
            Assert.NotEqual(HttpStatusCode.TooManyRequests, (await Send("cancelled-token")).Item1);
        var limited = await Send("cancelled-token");
        Assert.Equal((HttpStatusCode.TooManyRequests, "too_many_requests"), (limited.Item1, limited.Item2.GetProperty("error").GetString()));

        // 1: an account pending deletion is 403.
        using var disabled = await SignedInAsync(origin, issuer, "billing-disabled");
        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var user = await db.Users.SingleAsync(u => u.Email == "billing-disabled@example.com");
            user.DisabledAt = db.Now();
            await db.SaveChangesAsync();
        }
        using (var response = await disabled.SendAsync(PurchasePost("credits_200", "opaque-test-token-0002")))
            Assert.Equal(HttpStatusCode.Forbidden, response.StatusCode);

        // 3: not configured, whatever the switch says and whatever the body is.
        using var otherIssuer = new TestGoogleIssuer();
        await using var unconfigured = await OriginAsync(otherIssuer, google, new Dictionary<string, string?>());
        using var unconfiguredClient = await SignedInAsync(unconfigured, otherIssuer, "billing-unconfigured");
        foreach (var product in new[] { "credits_200", "BAD" })
        {
            using var response = await unconfiguredClient.SendAsync(PurchasePost(product, "opaque-test-token-0003"));
            Assert.Equal(HttpStatusCode.ServiceUnavailable, response.StatusCode);
            Assert.Equal(TimeSpan.FromSeconds(3600), response.Headers.RetryAfter?.Delta);
            Assert.Equal("purchases_unavailable", (await response.Content.ReadFromJsonAsync<JsonElement>()).GetProperty("error").GetString());
        }
    }

    [Fact]
    public async Task BL_30_a_configured_service_finishes_a_paid_purchase_with_selling_off()
    {
        using var issuer = new TestGoogleIssuer();
        var google = new FakePlayApi();
        await using var origin = await OriginAsync(issuer, google);
        using var client = await SignedInAsync(origin, issuer, "billing-switched-off");
        Guid userId;
        using (var scope = origin.Factory.Services.CreateScope())
            userId = (await scope.ServiceProvider.GetRequiredService<CatalogDb>().Users.SingleAsync()).Id;
        google.Answer("paid-before", PurchaseBody(accountRef: PlayAccountRef.Derive(SpecSecret, userId)));
        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            await PlayBillingEndpoints.AccountRefAsync(db, scope.ServiceProvider.GetRequiredService<PlayBillingServiceConfig>().RefKey!, userId, default);
        }
        using var response = await client.SendAsync(PurchasePost("credits_200", "paid-before"));
        Assert.Equal("granted", (await response.Content.ReadFromJsonAsync<JsonElement>()).GetProperty("status").GetString());
    }

    private static HttpRequestMessage RtdnPost(byte[] body, string? bearer = "fixture-push-token")
    {
        var message = new HttpRequestMessage(HttpMethod.Post, PlayBillingEndpoints.RtdnPath)
        {
            Content = new ByteArrayContent(body),
        };
        message.Content.Headers.ContentType = new MediaTypeHeaderValue("application/json");
        if (bearer is not null)
            message.Headers.Authorization = new AuthenticationHeaderValue("Bearer", bearer);
        return message;
    }

    [Fact]
    public async Task BL_40_BL_42_the_endpoint_authenticates_queues_once_and_refuses_bad_bodies()
    {
        using var issuer = new TestGoogleIssuer();
        var verifier = new FakeVerifier();
        await using var origin = await OriginAsync(issuer, new FakePlayApi(), verifier: verifier);
        using var client = origin.Factory.CreateClient();
        var push = Push(OneTimeNotification(1), "push-message-1");

        // Authentication: missing header, a refused signature, a wrong claim.
        using (var response = await client.SendAsync(RtdnPost(push, bearer: null)))
        {
            Assert.Equal(HttpStatusCode.Unauthorized, response.StatusCode);
            Assert.Empty(await response.Content.ReadAsByteArrayAsync());
        }
        verifier.Handler = _ => null;
        using (var response = await client.SendAsync(RtdnPost(push)))
            Assert.Equal(HttpStatusCode.Unauthorized, response.StatusCode);
        verifier.Handler = _ => Claims(email: "someone-else@fixture-project.iam.gserviceaccount.com");
        using (var response = await client.SendAsync(RtdnPost(push)))
            Assert.Equal(HttpStatusCode.Unauthorized, response.StatusCode);
        verifier.Handler = _ => Claims();

        // Queued once; a repeated message id answers 204 without a second row.
        using (var response = await client.SendAsync(RtdnPost(push)))
            Assert.Equal(HttpStatusCode.NoContent, response.StatusCode);
        using (var response = await client.SendAsync(RtdnPost(push)))
            Assert.Equal(HttpStatusCode.NoContent, response.StatusCode);
        // A body that does not parse is 400 (Pub/Sub retries); over 64 KB is 413.
        using (var response = await client.SendAsync(RtdnPost(Encoding.UTF8.GetBytes("{\"message\":{}}"))))
            Assert.Equal(HttpStatusCode.BadRequest, response.StatusCode);
        using (var response = await client.SendAsync(RtdnPost(new byte[64 * 1024 + 1])))
            Assert.Equal(HttpStatusCode.RequestEntityTooLarge, response.StatusCode);

        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var row = await db.PlayEvents.AsNoTracking().SingleAsync();
            Assert.Equal(("push-message-1", PlayEventKinds.OneTime, "credits_200"), (row.MessageId, row.Kind, row.ProductId!));
            Assert.Equal(PlayBillingKeys.TokenHash("opaque-test-token-0001"), row.TokenHash);
            Assert.DoesNotContain("opaque-test-token-0001", Encoding.UTF8.GetString(row.TokenCiphertext!), StringComparison.Ordinal);
            Assert.Equal(3, scope.ServiceProvider.GetRequiredService<PlayBillingMonitor>().RejectedNotifications);
        }

        // Without a push email nothing is accepted.
        using var otherIssuer = new TestGoogleIssuer();
        await using var noEmail = await OriginAsync(otherIssuer, new FakePlayApi(), Configured(notifications: false));
        using var noEmailClient = noEmail.Factory.CreateClient();
        using (var response = await noEmailClient.SendAsync(RtdnPost(push)))
            Assert.Equal(HttpStatusCode.Unauthorized, response.StatusCode);
    }

    private sealed class PassingDecoder : IPlayIntegrityDecoder
    {
        public ConcurrentQueue<string> Tokens { get; } = new();

        public Task<PlayIntegrityDecodeResult> DecodeAsync(string packageName, string token, CancellationToken cancellation)
        {
            Tokens.Enqueue(token);
            return Task.FromResult(new PlayIntegrityDecodeResult(200, PlayIntegrityTests.Payload(
                PlayIntegrityRequestHash.ComputeForPurchase("opaque-test-token-0001"), DateTimeOffset.UtcNow.ToUnixTimeMilliseconds())));
        }
    }

    [Fact]
    public async Task BL_60_BL_61_purchase_integrity_is_bound_to_the_token_and_never_changes_the_answer()
    {
        using var issuer = new TestGoogleIssuer();
        var google = new FakePlayApi();
        var decoder = new PassingDecoder();
        var config = Configured();
        config[PlayIntegrityServiceConfig.KeySetting] = FakeKey.Value;
        config[PlayIntegrityServiceConfig.ProjectSetting] = "123456789012";
        await using var origin = await OriginAsync(issuer, google, config, services: s =>
        {
            s.RemoveAll<IPlayIntegrityDecoder>();
            s.AddSingleton<IPlayIntegrityDecoder>(decoder);
        });
        await SaveSettingsAsync(origin, "on");
        using var client = await SignedInAsync(origin, issuer, "billing-integrity");
        var summary = await client.GetFromJsonAsync<JsonElement>("/api/credits");
        Assert.Equal(2_000, summary.GetProperty("integrity").GetProperty("purchaseWaitMs").GetInt32());
        var reference = summary.GetProperty("playBilling").GetProperty("accountRef").GetString();
        google.Answer("opaque-test-token-0001", PurchaseBody(accountRef: reference));
        google.Answer("opaque-test-token-0002", PurchaseBody(accountRef: reference));

        string[] answers =
        [
            await (await client.SendAsync(PurchasePost("credits_200", "opaque-test-token-0001",
                (PlayIntegrityCapture.TokenHeader, "integrity.fixture-TOKEN=")))).Content.ReadAsStringAsync(),
            await (await client.SendAsync(PurchasePost("credits_200", "opaque-test-token-0002",
                (PlayIntegrityCapture.ErrorHeader, "TIMEOUT")))).Content.ReadAsStringAsync(),
        ];
        Assert.All(answers, answer => Assert.Contains("\"status\":\"granted\"", answer, StringComparison.Ordinal));

        List<PlayIntegrityCheck> checks = [];
        for (var attempt = 0; attempt < 300 && checks.Count < 2; attempt++)
        {
            using var scope = origin.Factory.Services.CreateScope();
            checks = await scope.ServiceProvider.GetRequiredService<CatalogDb>().PlayIntegrityChecks.AsNoTracking().ToListAsync();
            if (checks.Count < 2)
                await Task.Delay(50);
        }
        Assert.Equal(2, checks.Count);
        Assert.All(checks, check =>
        {
            Assert.Equal("play_purchase", check.Action);
            Assert.Null(check.RequestId);
        });
        var passed = Assert.Single(checks, check => check.Outcome == "pass");
        Assert.Equal(PlayBillingKeys.TokenHash("opaque-test-token-0001"), passed.PurchaseTokenHash);
        Assert.Equal(300, passed.AppWaitMs);
        var clientError = Assert.Single(checks, check => check.Outcome == "client_error");
        Assert.Equal(PlayBillingKeys.TokenHash("opaque-test-token-0002"), clientError.PurchaseTokenHash);
        Assert.Equal(["integrity.fixture-TOKEN="], decoder.Tokens);
    }

    // ---------- BL-55, BL-56, BL-58: admin ----------

    [Fact]
    public async Task BL_55_tab_renders_each_effective_state_and_warns_about_a_25_hour_old_unconsumed_grant()
    {
        using var access = new CatalogAdminTests.AccessIssuer();
        await using var unconfigured = await AdminAiReviewTests.OriginAsync(access);
        await using var configured = await AdminAiReviewTests.OriginAsync(access, Configured());

        using var anonymous = unconfigured.Factory.CreateClient();
        Assert.Equal(HttpStatusCode.Unauthorized, (await anonymous.GetAsync(BillingPath)).StatusCode);

        using var admin = AdminAiReviewTests.Admin(unconfigured, access.Token());
        var page = await admin.GetStringAsync(BillingPath);
        Assert.Contains("Off", page);
        Assert.Contains($"<a href=\"{BillingPath}\" aria-current=\"page\">Play Billing</a>", page);
        Assert.Contains("Notifications not configured", page);
        await SaveSettingsAsync(unconfigured, "on");
        page = await admin.GetStringAsync(BillingPath);
        Assert.Contains("Not configured", page);
        Assert.Contains("Missing: Service account key, Billing secret", page);

        using var configuredAdmin = AdminAiReviewTests.Admin(configured, access.Token());
        page = await configuredAdmin.GetStringAsync(BillingPath);
        Assert.Contains("Off", page);
        Assert.Contains(ServiceAccountName, page);
        Assert.DoesNotContain("@fixture-project", page.Replace(PushEmail, "", StringComparison.Ordinal), StringComparison.Ordinal);
        Assert.DoesNotContain("PRIVATE", page, StringComparison.Ordinal);
        Assert.DoesNotContain(SpecSecretBase64, page, StringComparison.Ordinal);
        await SaveSettingsAsync(configured, "testers", "a@example.com");
        Assert.Contains("Testers only", await configuredAdmin.GetStringAsync(BillingPath));
        await SaveSettingsAsync(configured, "on");
        page = await configuredAdmin.GetStringAsync(BillingPath);
        Assert.Contains("Selling", page);
        Assert.DoesNotContain("Needs attention", page, StringComparison.Ordinal);

        using (var scope = configured.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var now = DateTimeOffset.UtcNow;
            db.PlayPurchases.Add(new PlayPurchase { TokenHash = "old-hash", ProductId = "credits_500", State = PlayPurchaseStates.Granted, FirstSeenAt = now.AddHours(-25), GrantedAt = now.AddHours(-25) });
            db.PlayPurchases.Add(new PlayPurchase { TokenHash = "new-hash", ProductId = "credits_trial_30", State = PlayPurchaseStates.Granted, FirstSeenAt = now.AddHours(-23), GrantedAt = now.AddHours(-23) });
            await db.SaveChangesAsync();
        }
        page = await configuredAdmin.GetStringAsync(BillingPath);
        Assert.Contains("Granted, not consumed 24 hours after the grant", page);
        Assert.Contains("credits_500", page[page.IndexOf("Needs attention", StringComparison.Ordinal)..]);
        Assert.DoesNotContain("credits_trial_30 ·", page, StringComparison.Ordinal);
        Assert.DoesNotContain("old-hash", page, StringComparison.Ordinal);
    }

    [Fact]
    public async Task BL_55_BL_58_editors_save_versions_and_audit_tester_emails_as_a_count()
    {
        using var access = new CatalogAdminTests.AccessIssuer();
        await using var origin = await AdminAiReviewTests.OriginAsync(access, Configured());
        using var admin = AdminAiReviewTests.Admin(origin, access.Token());
        await admin.GetStringAsync(BillingPath);

        var saved = await AdminAiReviewTests.PostForm(admin, BillingPath, new Dictionary<string, string>
        {
            ["version"] = "1", ["sellMode"] = "testers", ["testers"] = "first@example.com\nSecond@Example.com",
            ["purchaseWaitMs"] = "1500", ["reason"] = "Closed test",
        });
        Assert.Equal(HttpStatusCode.Found, saved.StatusCode);
        var refused = await AdminAiReviewTests.PostForm(admin, BillingPath, new Dictionary<string, string>
        {
            ["version"] = "2", ["sellMode"] = "testers", ["testers"] = "not an email", ["purchaseWaitMs"] = "1500", ["reason"] = "Bad",
        });
        Assert.Equal(HttpStatusCode.BadRequest, refused.StatusCode);
        var packs = await AdminAiReviewTests.PostForm(admin, AdminPlayBillingEndpointsPath("packs"), new Dictionary<string, string>
        {
            ["version"] = "1", ["count"] = "2", ["reason"] = "Withdraw the trial",
            ["productId0"] = "credits_200", ["credits0"] = "200", ["validity0"] = "60", ["active0"] = "yes",
            ["productId1"] = "credits_trial_30", ["credits1"] = "30", ["validity1"] = "30", ["active1"] = "no",
        });
        Assert.Equal(HttpStatusCode.Found, packs.StatusCode);
        var badPacks = await AdminAiReviewTests.PostForm(admin, AdminPlayBillingEndpointsPath("packs"), new Dictionary<string, string>
        {
            ["version"] = "2", ["count"] = "1", ["reason"] = "Bad", ["productId0"] = "credits_200", ["credits0"] = "200",
            ["validity0"] = "45", ["active0"] = "yes",
        });
        Assert.Equal(HttpStatusCode.BadRequest, badPacks.StatusCode);

        using var scope = origin.Factory.Services.CreateScope();
        var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
        var settings = await db.PlayBillingSettingsVersions.AsNoTracking().SingleAsync(s => s.Version == 2);
        Assert.Equal(("testers", "first@example.com\nsecond@example.com", 1_500), (settings.SellMode, settings.TesterEmails, settings.PurchaseWaitMs));
        var table = await db.PlayPackTableVersions.AsNoTracking().Include(t => t.Packs).SingleAsync(t => t.Version == 2);
        Assert.Equal(["credits_200:True", "credits_trial_30:False"], table.Packs.OrderBy(p => p.Position).Select(p => $"{p.ProductId}:{p.Active}"));
        var audit = await db.Audit.AsNoTracking().Where(a => a.Action == "play_billing_settings_version_created").ToListAsync();
        var entry = Assert.Single(audit);
        Assert.Contains("\"testerCount\":2", entry.After!, StringComparison.Ordinal);
        Assert.DoesNotContain("first@example.com", entry.After!, StringComparison.Ordinal);
        Assert.DoesNotContain("second@example.com", entry.After!, StringComparison.OrdinalIgnoreCase);
        Assert.Single(await db.Audit.AsNoTracking().Where(a => a.Action == "play_pack_table_version_created").ToListAsync());
    }

    [Fact]
    public async Task BL_05_editor_limits_refuse_a_save_outside_them_and_create_no_version()
    {
        using var access = new CatalogAdminTests.AccessIssuer();
        await using var origin = await AdminAiReviewTests.OriginAsync(access, Configured());
        using var admin = AdminAiReviewTests.Admin(origin, access.Token());
        await admin.GetStringAsync(BillingPath);
        static string Emails(int count) => string.Join('\n', Enumerable.Range(1, count).Select(i => $"tester{i}@example.com"));
        Dictionary<string, string> Settings(int version, string testers, string wait) => new()
        {
            ["version"] = version.ToString(System.Globalization.CultureInfo.InvariantCulture), ["sellMode"] = "testers",
            ["testers"] = testers, ["purchaseWaitMs"] = wait, ["reason"] = "Limits",
        };
        Dictionary<string, string> Packs(int version, int rows)
        {
            var form = new Dictionary<string, string>
            {
                ["version"] = version.ToString(System.Globalization.CultureInfo.InvariantCulture),
                ["count"] = rows.ToString(System.Globalization.CultureInfo.InvariantCulture), ["reason"] = "Limits",
            };
            for (var i = 0; i < rows; i++)
            {
                form[$"productId{i}"] = $"credits_{i + 1}";
                form[$"credits{i}"] = "10";
                form[$"validity{i}"] = "30";
                form[$"active{i}"] = "yes";
            }
            return form;
        }

        foreach (var refused in new[] { Settings(1, Emails(201), "1500"), Settings(1, "", "99"), Settings(1, "", "3001") })
            Assert.Equal(HttpStatusCode.BadRequest, (await AdminAiReviewTests.PostForm(admin, BillingPath, refused)).StatusCode);
        Assert.Equal(HttpStatusCode.BadRequest,
            (await AdminAiReviewTests.PostForm(admin, AdminPlayBillingEndpointsPath("packs"), Packs(1, 51))).StatusCode);
        await using (var scope = origin.Factory.Services.CreateAsyncScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            Assert.Equal(1, await db.PlayBillingSettingsVersions.CountAsync());
            Assert.Equal(1, await db.PlayPackTableVersions.CountAsync());
        }

        var settingsVersions = 1;
        foreach (var accepted in new[] { Settings(1, Emails(200), "1500"), Settings(2, "", "100"), Settings(3, "", "3000") })
        {
            Assert.Equal(HttpStatusCode.Found, (await AdminAiReviewTests.PostForm(admin, BillingPath, accepted)).StatusCode);
            settingsVersions++;
        }
        Assert.Equal(HttpStatusCode.Found,
            (await AdminAiReviewTests.PostForm(admin, AdminPlayBillingEndpointsPath("packs"), Packs(1, 50))).StatusCode);
        await using (var scope = origin.Factory.Services.CreateAsyncScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            Assert.Equal(settingsVersions, await db.PlayBillingSettingsVersions.CountAsync());
            Assert.Equal(50, (await db.PlayPackTableVersions.AsNoTracking().Include(t => t.Packs).SingleAsync(t => t.Version == 2)).Packs.Count);
        }
    }

    private static string AdminPlayBillingEndpointsPath(string leaf) => BillingPath + "/" + leaf;

    [Fact]
    public async Task BL_56_user_detail_lists_purchases_and_their_integrity_outcome_or_an_empty_state()
    {
        using var access = new CatalogAdminTests.AccessIssuer();
        await using var origin = await AdminAiReviewTests.OriginAsync(access, Configured());
        using var admin = AdminAiReviewTests.Admin(origin, access.Token());
        var user = new UserAccount { GoogleSub = "bl56-user", Email = "bl56@example.com", DisplayName = "Buyer", LastSeenAt = DateTimeOffset.UtcNow };
        var empty = new UserAccount { GoogleSub = "bl56-empty", Email = "bl56-empty@example.com", DisplayName = "None", LastSeenAt = DateTimeOffset.UtcNow };
        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            db.Users.AddRange(user, empty);
            var at = new DateTimeOffset(2026, 12, 20, 19, 0, 0, TimeSpan.Zero);
            db.PlayPurchases.Add(new PlayPurchase
            {
                UserId = user.Id, TokenHash = "bl56-hash", ProductId = "credits_200", State = PlayPurchaseStates.Voided,
                Quantity = 1, CreditsGrantedMicro = 200 * CreditsUnits.MicroPerCredit, FirstSeenAt = at, GrantedAt = at,
                ConsumedAt = at, VoidedAt = at.AddDays(1), VoidedReason = 7, VoidedSource = 2, PriceAmount = 500m, Currency = "INR",
                ClawedBackMicro = 50 * CreditsUnits.MicroPerCredit, DebtAddedMicro = 150 * CreditsUnits.MicroPerCredit,
            });
            db.PlayPurchases.Add(new PlayPurchase
            {
                UserId = user.Id, TokenHash = "bl56-test-hash", ProductId = "credits_trial_30", State = PlayPurchaseStates.Granted,
                IsTestPurchase = true, FirstSeenAt = at, GrantedAt = at, PriceAmount = 100m, Currency = "INR",
            });
            db.PlayIntegrityChecks.Add(new PlayIntegrityCheck
            {
                UserId = user.Id, Action = "play_purchase", Outcome = "device_basic_only", ReceivedAt = at,
                PurchaseTokenHash = "bl56-hash",
            });
            await db.SaveChangesAsync();
        }
        var page = await admin.GetStringAsync($"/admin/users/{user.Id}?tab=credits");
        Assert.Contains("<h2>Purchases</h2>", page);
        Assert.Contains("INR 500.00", page);
        Assert.Contains("Chargeback", page);
        Assert.Contains("device_basic_only", page);
        Assert.Contains("21 Dec 2026 00:30 IST", page);
        Assert.Contains("150.00", page);
        Assert.DoesNotContain("INR 600", page, StringComparison.Ordinal);
        Assert.DoesNotContain("bl56-hash", page, StringComparison.Ordinal);
        Assert.Contains("No purchases.", await admin.GetStringAsync($"/admin/users/{empty.Id}?tab=credits"));
    }

    // ---------- Migration ----------

    [Fact]
    public void BL_50_migration_snapshot_matches_the_model()
    {
        using var db = new CatalogDb(new DbContextOptionsBuilder<CatalogDb>()
            .UseNpgsql("Host=127.0.0.1;Database=ahaarly_model_check;Username=none").Options);
        Assert.False(db.Database.HasPendingModelChanges());
        Assert.Contains("20261222090000_PlayBilling", db.Database.GetMigrations());
        var purchase = db.Model.FindEntityType(typeof(PlayPurchase))!;
        Assert.True(purchase.FindProperty(nameof(PlayPurchase.OrderId))!.IsNullable);
        Assert.True(purchase.FindProperty(nameof(PlayPurchase.PriceAmount))!.IsNullable);
        Assert.False(purchase.GetIndexes().Single(i => i.Properties.Count == 1 && i.Properties[0].Name == nameof(PlayPurchase.OrderId)).IsUnique);
        Assert.True(purchase.GetIndexes().Single(i => i.Properties.Count == 1 && i.Properties[0].Name == nameof(PlayPurchase.TokenHash)).IsUnique);
    }
}
