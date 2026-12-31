using System.Net;
using System.Net.Http.Headers;
using System.Net.Http.Json;
using System.Text.Json;
using System.Text.RegularExpressions;
using Ahaarly.Api.Catalog;
using Ahaarly.Api.Credits;
using Ahaarly.Api.Operations;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.DependencyInjection;

namespace Ahaarly.Api.Tests;

public sealed partial class VoucherAndCreditsEndpointsTests
{
    private static readonly string EncryptionKey =
        Convert.ToBase64String(Enumerable.Range(31, 32).Select(i => (byte)i).ToArray());
    private static readonly string PepperValue =
        Convert.ToBase64String(Enumerable.Range(61, 32).Select(i => (byte)i).ToArray());

    [GeneratedRegex(@"\AAHRL-[0-9A-HJ-NP-TV-Z]{4}-[0-9A-HJ-NP-TV-Z]{4}-[0-9A-HJ-NP-TV-Z]{4}\z")]
    private static partial Regex VoucherFormatRegex();

    private sealed class MutableClock(DateTimeOffset start) : TimeProvider
    {
        public DateTimeOffset Current { get; set; } = start;
        public override DateTimeOffset GetUtcNow() => Current;
    }

    private static async Task<(TestOrigin Origin, TestGoogleIssuer Issuer, MutableClock Clock)> CreateHarnessAsync()
    {
        var clock = new MutableClock(DateTimeOffset.UtcNow);
        var issuer = new TestGoogleIssuer();
        var origin = await TestOrigin.CreateAsync(
            extraConfig: new Dictionary<string, string?>
            {
                ["HostedAi:KeyEncryptionKey"] = EncryptionKey,
                ["HostedAi:VoucherPepper"] = PepperValue,
                ["HostedAi:TermsVersion"] = "2026-12-16",
                ["RateLimits:AccountPerMinute"] = "500",
            },
            googleIssuer: issuer,
            timeProvider: clock);
        return (origin, issuer, clock);
    }

    private static HttpClient AuthenticatedClient(TestOrigin origin, string bearer, string ip = "203.0.113.10")
    {
        var client = origin.Factory.CreateClient();
        client.DefaultRequestHeaders.Authorization = new AuthenticationHeaderValue("Bearer", bearer);
        client.DefaultRequestHeaders.TryAddWithoutValidation("CF-Connecting-IP", ip);
        return client;
    }

    [Fact]
    public async Task HA_40_voucher_code_has_ahrl_12_crockford_chars_normalizes_input_and_stores_only_hmac_and_last4()
    {
        var (origin, _, _) = await CreateHarnessAsync();
        await using var disposeOrigin = origin;

        using var scope = origin.Factory.Services.CreateScope();
        var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
        var vouchers = scope.ServiceProvider.GetRequiredService<VoucherService>();

        var created = await vouchers.CreateAsync(
            db, "op@example.com", credits: 25, validityDays: 30,
            redeemBy: null, maxRedemptions: 2, note: "Tester batch", cancellation: default);

        Assert.Equal(VoucherCreateOutcome.Created, created.Outcome);
        Assert.NotNull(created.FormattedCode);
        Assert.Matches(VoucherFormatRegex(), created.FormattedCode!);

        var lowerSpaced = created.FormattedCode!.ToLowerInvariant().Replace("-", " - ");
        var normalized = VoucherService.NormalizeCode(lowerSpaced);
        Assert.NotNull(normalized);
        Assert.Equal(16, normalized!.Length);
        Assert.StartsWith("AHRL", normalized, StringComparison.Ordinal);
        Assert.Equal(normalized[^4..], created.Voucher!.CodeLast4);

        var vouchersDump = JsonSerializer.Serialize(await db.CreditVouchers.AsNoTracking().ToListAsync());
        var auditDump = JsonSerializer.Serialize(await db.Audit.AsNoTracking().ToListAsync());
        Assert.DoesNotContain(normalized, vouchersDump, StringComparison.OrdinalIgnoreCase);
        Assert.DoesNotContain(created.FormattedCode, vouchersDump, StringComparison.OrdinalIgnoreCase);
        Assert.DoesNotContain(normalized, auditDump, StringComparison.OrdinalIgnoreCase);
    }

    [Fact]
    public async Task HA_41_HA_43_HA_82_terms_gate_double_parallel_redemption_grants_once_and_errors_are_generic()
    {
        var (origin, issuer, clock) = await CreateHarnessAsync();
        await using var disposeOrigin = origin;

        using var signInClient = origin.Factory.CreateClient();
        var bearerA = await origin.SignInAsync(signInClient, issuer, "redeem-a", "a@example.com");
        var bearerB = await origin.SignInAsync(signInClient, issuer, "redeem-b", "b@example.com");

        string multiCode, singleCode, expiredCode, revokedCode;
        Guid revokedVoucherId;
        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var vouchers = scope.ServiceProvider.GetRequiredService<VoucherService>();

            multiCode = (await vouchers.CreateAsync(db, "op@example.com", 20, 30, null, maxRedemptions: 5, "Multi", default)).FormattedCode!;
            singleCode = (await vouchers.CreateAsync(db, "op@example.com", 15, 60, null, maxRedemptions: 1, "Single", default)).FormattedCode!;
            expiredCode = (await vouchers.CreateAsync(db, "op@example.com", 10, 30, clock.Current.AddMinutes(5), 2, "Expiring", default)).FormattedCode!;
            var rev = await vouchers.CreateAsync(db, "op@example.com", 10, 30, null, 3, "Revocable", default);
            revokedCode = rev.FormattedCode!;
            revokedVoucherId = rev.Voucher!.Id;
        }

        using var clientA = AuthenticatedClient(origin, bearerA, "198.51.100.1");
        using var clientB = AuthenticatedClient(origin, bearerB, "198.51.100.2");

        // 1. HA-82: first redemption without acceptedTermsVersion returns 409 terms_required.
        using (var noTerms = await clientA.PostAsJsonAsync("/api/credits/vouchers/redeem", new { code = multiCode }))
        {
            Assert.Equal(HttpStatusCode.Conflict, noTerms.StatusCode);
            var json = await noTerms.Content.ReadFromJsonAsync<JsonElement>();
            Assert.Equal("terms_required", json.GetProperty("error").GetString());
            Assert.Equal("2026-12-16", json.GetProperty("currentTermsVersion").GetString());
        }

        // 2. HA-41: double parallel redemption from the same account on a multi-use voucher grants ONCE!
        var lowerSpacedMulti = multiCode.ToLowerInvariant().Replace("-", " ");
        var barrier1 = new TaskCompletionSource(TaskCreationOptions.RunContinuationsAsynchronously);
        async Task<HttpResponseMessage> ParallelSameUserAsync()
        {
            await barrier1.Task;
            return await clientA.PostAsJsonAsync("/api/credits/vouchers/redeem",
                new { code = lowerSpacedMulti, acceptedTermsVersion = "2026-12-16" });
        }
        var p1 = ParallelSameUserAsync();
        var p2 = ParallelSameUserAsync();
        barrier1.SetResult();
        var sameUserResponses = await Task.WhenAll(p1, p2);

        Assert.Single(sameUserResponses, r => r.StatusCode == HttpStatusCode.OK);
        var failedSame = Assert.Single(sameUserResponses, r => r.StatusCode == HttpStatusCode.BadRequest);
        var failedSameJson = await failedSame.Content.ReadFromJsonAsync<JsonElement>();
        Assert.Equal("This code can't be used", failedSameJson.GetProperty("message").GetString());

        // 3. HA-41: double parallel redemption from TWO DIFFERENT accounts on a single-use voucher grants ONCE!
        // First accept terms on B so both enter redemption simultaneously.
        using (var acceptB = await clientB.PostAsJsonAsync("/api/credits/terms", new { acceptedTermsVersion = "2026-12-16" }))
            Assert.Equal(HttpStatusCode.OK, acceptB.StatusCode);

        var barrier2 = new TaskCompletionSource(TaskCreationOptions.RunContinuationsAsynchronously);
        async Task<HttpResponseMessage> ParallelSingleAsync(HttpClient c)
        {
            await barrier2.Task;
            return await c.PostAsJsonAsync("/api/credits/vouchers/redeem", new { code = singleCode });
        }
        var s1 = ParallelSingleAsync(clientA);
        var s2 = ParallelSingleAsync(clientB);
        barrier2.SetResult();
        var singleResponses = await Task.WhenAll(s1, s2);

        Assert.Single(singleResponses, r => r.StatusCode == HttpStatusCode.OK);
        Assert.Single(singleResponses, r => r.StatusCode == HttpStatusCode.BadRequest);

        // 4. HA-43: partly redeem revocable voucher with A, then revoke in admin; A keeps credits, B gets generic error.
        using (var partRedeem = await clientA.PostAsJsonAsync("/api/credits/vouchers/redeem", new { code = revokedCode }))
            Assert.Equal(HttpStatusCode.OK, partRedeem.StatusCode);

        var balanceABeforeRevoke = (await clientA.GetFromJsonAsync<JsonElement>("/api/credits"))
            .GetProperty("balanceMicro").GetInt64();

        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var vouchers = scope.ServiceProvider.GetRequiredService<VoucherService>();
            var outcome = await vouchers.RevokeAsync(db, revokedVoucherId, "op@example.com", "End review round", default);
            Assert.Equal(VoucherRevokeOutcome.Revoked, outcome);
        }

        var balanceAAfterRevoke = (await clientA.GetFromJsonAsync<JsonElement>("/api/credits"))
            .GetProperty("balanceMicro").GetInt64();
        Assert.Equal(balanceABeforeRevoke, balanceAAfterRevoke);

        using (var revokedAttempt = await clientB.PostAsJsonAsync("/api/credits/vouchers/redeem", new { code = revokedCode }))
        {
            Assert.Equal(HttpStatusCode.BadRequest, revokedAttempt.StatusCode);
            var json = await revokedAttempt.Content.ReadFromJsonAsync<JsonElement>();
            Assert.Equal("This code can't be used", json.GetProperty("message").GetString());
        }

        // 5. Expired voucher and unknown voucher also give exact same generic message, while admin sees specific reasons.
        clock.Current = clock.Current.AddMinutes(10);
        using (var expAttempt = await clientB.PostAsJsonAsync("/api/credits/vouchers/redeem", new { code = expiredCode }))
        {
            Assert.Equal(HttpStatusCode.BadRequest, expAttempt.StatusCode);
            var json = await expAttempt.Content.ReadFromJsonAsync<JsonElement>();
            Assert.Equal("This code can't be used", json.GetProperty("message").GetString());
        }

        using (var scope = origin.Factory.Services.CreateScope())
        {
            var tracker = scope.ServiceProvider.GetRequiredService<VoucherAbuseTracker>();
            var stats = tracker.GetPrefixStats();
            Assert.Contains(stats, s => s.LastReason == "revoked");
            Assert.Contains(stats, s => s.LastReason == "expired");
        }
    }

    [Fact]
    public async Task HA_42_abuse_limits_enforce_5_per_account_and_20_per_ip_per_hour_and_alert_on_spike()
    {
        var (origin, issuer, clock) = await CreateHarnessAsync();
        await using var disposeOrigin = origin;
        using var authClient = origin.Factory.CreateClient();

        // 1. Account limit: 5 failures allowed, 6th returns 429.
        var bearer1 = await origin.SignInAsync(authClient, issuer, "abuse-1", "abuse1@example.com");
        using var client1 = AuthenticatedClient(origin, bearer1, "192.0.2.50");
        using (await client1.PostAsJsonAsync("/api/credits/terms", new { acceptedTermsVersion = "2026-12-16" })) { }

        for (var i = 0; i < 5; i++)
        {
            using var fail = await client1.PostAsJsonAsync("/api/credits/vouchers/redeem", new { code = "AHRL-0000-0000-0000" });
            Assert.Equal(HttpStatusCode.BadRequest, fail.StatusCode);
        }

        using (var sixth = await client1.PostAsJsonAsync("/api/credits/vouchers/redeem", new { code = "AHRL-0000-0000-0000" }))
        {
            Assert.Equal(HttpStatusCode.TooManyRequests, sixth.StatusCode);
            Assert.NotNull(sixth.Headers.RetryAfter);
        }

        // 2. Shared IP limit across multiple accounts: 15 more failures from same IP reaches 20 total -> 21st returns 429 + spike alert!
        for (var u = 2; u <= 5; u++)
        {
            var b = await origin.SignInAsync(authClient, issuer, $"abuse-{u}", $"abuse{u}@example.com");
            using var c = AuthenticatedClient(origin, b, "192.0.2.50");
            using (await c.PostAsJsonAsync("/api/credits/terms", new { acceptedTermsVersion = "2026-12-16" })) { }

            for (var attempt = 0; attempt < 4; attempt++)
            {
                using var r = await c.PostAsJsonAsync("/api/credits/vouchers/redeem", new { code = "AHRL-1111-2222-3333" });
                if (u == 5 && attempt == 3)
                    Assert.Equal(HttpStatusCode.TooManyRequests, r.StatusCode);
                else
                    Assert.Equal(HttpStatusCode.BadRequest, r.StatusCode);
            }
        }

        var telemetry = origin.Factory.Services.GetRequiredService<TelemetryReporter>();
        Assert.True(telemetry.VoucherSpikeAlertsObserved >= 1);

        // Advancing clock past 1 hour clears the rate limit window.
        clock.Current = clock.Current.AddMinutes(61);
        using (var afterWindow = await client1.PostAsJsonAsync("/api/credits/vouchers/redeem", new { code = "AHRL-0000-0000-0000" }))
            Assert.Equal(HttpStatusCode.BadRequest, afterWindow.StatusCode);
    }

    [Fact]
    public async Task BL_14_terms_acceptance_current_version_200_twice_old_version_409_missing_field_400()
    {
        var (origin, issuer, clock) = await CreateHarnessAsync();
        await using var disposeOrigin = origin;
        using var authClient = origin.Factory.CreateClient();
        var bearer = await origin.SignInAsync(authClient, issuer, "terms-u", "terms@example.com");
        using var client = AuthenticatedClient(origin, bearer);

        // Missing field, a field that is not a string, and a body that is not an object: 400 invalid_request.
        foreach (var body in new object[] { new { }, new { acceptedTermsVersion = 20261216 }, new { acceptedTermsVersion = (string?)null }, new[] { "2026-12-16" } })
        {
            using var bad = await client.PostAsJsonAsync("/api/credits/terms", body);
            Assert.Equal(HttpStatusCode.BadRequest, bad.StatusCode);
            Assert.Equal("invalid_request", (await bad.Content.ReadFromJsonAsync<JsonElement>()).GetProperty("error").GetString());
        }

        // Another version: 409 terms_required with the current one; nothing is recorded.
        using (var old = await client.PostAsJsonAsync("/api/credits/terms", new { acceptedTermsVersion = "2026-12-01" }))
        {
            Assert.Equal(HttpStatusCode.Conflict, old.StatusCode);
            var json = await old.Content.ReadFromJsonAsync<JsonElement>();
            Assert.Equal("terms_required", json.GetProperty("error").GetString());
            Assert.Equal("2026-12-16", json.GetProperty("currentTermsVersion").GetString());
        }
        Assert.False((await client.GetFromJsonAsync<JsonElement>("/api/credits")).GetProperty("termsAccepted").GetBoolean());

        // The current version: 200, recorded; sent again later: 200 and the first acceptance time stays.
        using (var first = await client.PostAsJsonAsync("/api/credits/terms", new { acceptedTermsVersion = "2026-12-16" }))
            Assert.Equal(HttpStatusCode.OK, first.StatusCode);
        DateTimeOffset? acceptedAt;
        using (var scope = origin.Factory.Services.CreateScope())
            acceptedAt = (await scope.ServiceProvider.GetRequiredService<CatalogDb>().AccountCredits.AsNoTracking().SingleAsync()).AcceptedTermsAt;
        Assert.NotNull(acceptedAt);
        clock.Current = clock.Current.AddMinutes(5);
        using (var again = await client.PostAsJsonAsync("/api/credits/terms", new { acceptedTermsVersion = "2026-12-16" }))
            Assert.Equal(HttpStatusCode.OK, again.StatusCode);
        using (var scope = origin.Factory.Services.CreateScope())
        {
            var account = await scope.ServiceProvider.GetRequiredService<CatalogDb>().AccountCredits.AsNoTracking().SingleAsync();
            Assert.Equal(("2026-12-16", acceptedAt), (account.AcceptedTermsVersion, account.AcceptedTermsAt));
        }
        Assert.True((await client.GetFromJsonAsync<JsonElement>("/api/credits")).GetProperty("termsAccepted").GetBoolean());
    }

    [Fact]
    public async Task HA_15_HA_24_UL_07_credits_summary_returns_lots_models_30_day_averages_and_recent_charges()
    {
        var (origin, issuer, clock) = await CreateHarnessAsync();
        await using var disposeOrigin = origin;
        using var authClient = origin.Factory.CreateClient();
        var bearer = await origin.SignInAsync(authClient, issuer, "summary-u", "summary@example.com");
        using var client = AuthenticatedClient(origin, bearer);

        // Initially: 0 credits, < 30 days of data -> "Costs depend on use".
        var initial = await client.GetFromJsonAsync<JsonElement>("/api/credits");
        Assert.Equal(0L, initial.GetProperty("balanceMicro").GetInt64());
        Assert.Equal(0L, initial.GetProperty("balanceCredits").GetInt64());
        Assert.False(initial.GetProperty("approximateCosts").GetProperty("available").GetBoolean());
        Assert.Equal("Costs depend on use", initial.GetProperty("approximateCosts").GetProperty("note").GetString());
        var models = initial.GetProperty("activeModels").EnumerateArray().Select(e => e.GetString()!).ToArray();
        Assert.Equal(["claude-haiku-5-5", "claude-sonnet-5-5"], models);

        // Redeem a 10-credit voucher and add >= 30 days of request history + a recent settled request.
        var settledClientReqId = Guid.NewGuid();
        string code;
        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var vouchers = scope.ServiceProvider.GetRequiredService<VoucherService>();
            code = (await vouchers.CreateAsync(db, "op@example.com", 10, 30, null, 1, null, default)).FormattedCode!;
        }

        using (var redeemed = await client.PostAsJsonAsync("/api/credits/vouchers/redeem",
            new { code, acceptedTermsVersion = "2026-12-16" }))
        {
            Assert.Equal(HttpStatusCode.OK, redeemed.StatusCode);
        }

        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var userId = (await db.Users.SingleAsync()).Id;
            db.HostedAiRequests.AddRange(
                new HostedAiRequest
                {
                    UserId = userId,
                    ClientRequestId = Guid.NewGuid(),
                    Purpose = "chat",
                    Model = "claude-haiku-5-5",
                    Status = "completed",
                    RateCardVersion = 1,
                    ChargedMicro = 120_000,
                    StartedAt = clock.Current.AddDays(-31),
                },
                new HostedAiRequest
                {
                    UserId = userId,
                    ClientRequestId = settledClientReqId,
                    AnthropicRequestId = "req_fixture_settled_01",
                    Purpose = "chat",
                    Model = "claude-haiku-5-5",
                    Status = "completed",
                    RateCardVersion = 1,
                    ChargedMicro = 110_000,
                    StartedAt = clock.Current.AddMinutes(-5),
                },
                new HostedAiRequest
                {
                    UserId = userId,
                    ClientRequestId = Guid.NewGuid(),
                    Purpose = "chat_photo",
                    Model = "claude-sonnet-5-5",
                    Status = "completed",
                    RateCardVersion = 1,
                    ChargedMicro = 850_000,
                    StartedAt = clock.Current.AddMinutes(-3),
                },
                new HostedAiRequest
                {
                    UserId = userId,
                    ClientRequestId = Guid.NewGuid(),
                    Purpose = "barcode_web_search",
                    Model = "claude-sonnet-5-5",
                    Status = "completed",
                    RateCardVersion = 1,
                    ChargedMicro = 1_700_000,
                    StartedAt = clock.Current.AddMinutes(-1),
                });
            await db.SaveChangesAsync();
        }

        var updated = await client.GetFromJsonAsync<JsonElement>("/api/credits");
        Assert.Equal(10_000_000L, updated.GetProperty("balanceMicro").GetInt64());
        Assert.Equal(10L, updated.GetProperty("balanceCredits").GetInt64());
        Assert.True(updated.GetProperty("termsAccepted").GetBoolean());
        Assert.Single(updated.GetProperty("lots").EnumerateArray());

        var approx = updated.GetProperty("approximateCosts");
        Assert.True(approx.GetProperty("available").GetBoolean());
        Assert.Equal(110_000L, approx.GetProperty("typedMealMicro").GetInt64());
        Assert.Equal(850_000L, approx.GetProperty("mealPhotoMicro").GetInt64());
        Assert.Equal(1_700_000L, approx.GetProperty("barcodeWebSearchMicro").GetInt64());

        var recent = updated.GetProperty("recentRequests").EnumerateArray().ToList();
        Assert.Contains(recent, r =>
            r.GetProperty("requestId").GetGuid() == settledClientReqId &&
            r.GetProperty("anthropicRequestId").GetString() == "req_fixture_settled_01" &&
            r.GetProperty("chargedMicro").GetInt64() == 110_000L);
    }

    [Fact]
    public async Task HA_24a_meal_photo_averages_recorded_photos_and_typed_meal_averages_chat_on_fast()
    {
        const string fast = "claude-haiku-5-5", deep = "claude-sonnet-5-5";
        var (origin, issuer, clock) = await CreateHarnessAsync();
        await using var disposeOrigin = origin;
        using var authClient = origin.Factory.CreateClient();
        var bearer = await origin.SignInAsync(authClient, issuer, "photo-costs", "photo-costs@example.com");
        using var client = AuthenticatedClient(origin, bearer);

        async Task Add(params (string Purpose, string Model, long Charged, int DaysAgo)[] rows)
        {
            using var scope = origin.Factory.Services.CreateScope();
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var userId = (await db.Users.SingleAsync()).Id;
            db.HostedAiRequests.AddRange(rows.Select(row => new HostedAiRequest
            {
                UserId = userId,
                ClientRequestId = Guid.NewGuid(),
                Purpose = row.Purpose,
                Model = row.Model,
                Status = "completed",
                RateCardVersion = 1,
                ChargedMicro = row.Charged,
                StartedAt = clock.Current.AddDays(-row.DaysAgo),
            }));
            await db.SaveChangesAsync();
        }
        async Task<JsonElement> Costs() =>
            (await client.GetFromJsonAsync<JsonElement>("/api/credits")).GetProperty("approximateCosts");

        // Old rows and a typed escalation on deep count in neither figure, so there is no photo figure yet.
        await Add(("chat", fast, 1, 31), ("chat", fast, 100_000, 1), ("chat", deep, 900_000, 1));
        var before = await Costs();
        Assert.True(before.GetProperty("available").GetBoolean());
        Assert.Equal(100_000L, before.GetProperty("typedMealMicro").GetInt64());
        Assert.False(before.TryGetProperty("mealPhotoMicro", out _));

        await Add(("chat_photo", fast, 200_000, 1), ("chat_photo", deep, 600_000, 1),
            ("chat_label_image", fast, 300_000, 1), ("my_food_label_image", fast, 500_000, 1));
        clock.Current = clock.Current.AddMinutes(11);
        var after = await Costs();
        Assert.Equal(100_000L, after.GetProperty("typedMealMicro").GetInt64());
        Assert.Equal(400_000L, after.GetProperty("mealPhotoMicro").GetInt64());
    }
}
