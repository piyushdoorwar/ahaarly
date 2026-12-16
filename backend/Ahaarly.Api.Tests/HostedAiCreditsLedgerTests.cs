using Ahaarly.Api.Admin;
using Ahaarly.Api.Catalog;
using Ahaarly.Api.Credits;
using Ahaarly.Api.Identity;
using Microsoft.Data.Sqlite;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.Configuration;

namespace Ahaarly.Api.Tests;

public sealed class HostedAiCreditsLedgerTests
{
    private static readonly string SampleEncryptionKey =
        Convert.ToBase64String(Enumerable.Range(11, 32).Select(i => (byte)i).ToArray());

    private sealed class MutableClock(DateTimeOffset initial) : TimeProvider
    {
        public DateTimeOffset Current { get; set; } = initial;
        public override DateTimeOffset GetUtcNow() => Current;
    }

    private sealed class SqliteDbFixture : IAsyncDisposable
    {
        public SqliteConnection Connection { get; }
        public MutableClock Clock { get; }

        public SqliteDbFixture(DateTimeOffset startUtc)
        {
            Clock = new MutableClock(startUtc);
            Connection = new SqliteConnection("Data Source=:memory:");
            Connection.Open();
            using var db = CreateDb();
            db.Database.EnsureCreated();
        }

        public CatalogDb CreateDb(string actor = RowActor.App)
        {
            var options = new DbContextOptionsBuilder<CatalogDb>()
                .UseSqlite(Connection)
                .Options;
            return new CatalogDb(options, Clock, new RowActor { Name = actor });
        }

        public ValueTask DisposeAsync() => Connection.DisposeAsync();
    }

    [Fact]
    public void HA_21_HA_23_rate_card_worked_example_long_context_web_search_and_micro_credit_ceiling()
    {
        var now = new DateTimeOffset(2026, 12, 16, 4, 0, 0, TimeSpan.Zero);
        var card = RateCardSnapshot.FromEntity(RateCardSnapshot.CreateInitialEntity(now));

        // HA-23 worked example: Haiku 5.5 with 2,000 input, 15,000 cache read and 1,500 output = 110,000 micro-credits (0.11 credits).
        var worked = card.PriceMicro("claude-haiku-5-5", new TokenUsageCounts(
            InputTokens: 2_000,
            CacheWrite5mTokens: 0,
            CacheWrite1hTokens: 0,
            CacheReadTokens: 15_000,
            OutputTokens: 1_500));
        Assert.Equal(110_000L, worked);
        Assert.Equal("0.11", CreditsUnits.FormatTwoDecimals(worked));

        // Odd 5m cache-write token (12.5 micro-credits) rounds up to 13 whole micro-credits.
        var ceiling = card.PriceMicro("claude-haiku-5-5", new TokenUsageCounts(
            InputTokens: 0,
            CacheWrite5mTokens: 1,
            CacheWrite1hTokens: 0,
            CacheReadTokens: 0,
            OutputTokens: 0));
        Assert.Equal(13L, ceiling);

        // Prompt up to 100,000 stays on standard Haiku tier; prompt over 100,000 uses long-context tier.
        var atThreshold = card.PriceMicro("claude-haiku-5-5", new TokenUsageCounts(
            InputTokens: 20_000,
            CacheWrite5mTokens: 30_000,
            CacheWrite1hTokens: 0,
            CacheReadTokens: 50_000,
            OutputTokens: 1_000));
        Assert.Equal(20_000L * 10 + 30_000L * 125 / 10 + 50_000L * 1 + 1_000L * 50, atThreshold);

        var overThreshold = card.PriceMicro("claude-haiku-5-5", new TokenUsageCounts(
            InputTokens: 20_001,
            CacheWrite5mTokens: 30_000,
            CacheWrite1hTokens: 0,
            CacheReadTokens: 50_000,
            OutputTokens: 1_000));
        // Over 100,000 prompt tokens: 5x rates (50, 62.5, 5, 250).
        Assert.Equal(20_001L * 50 + 30_000L * 625 / 10 + 50_000L * 5 + 1_000L * 250, overThreshold);

        // Sonnet 5.5 + 2 web searches ($0.01 = 1 credit = 1,000,000 micro-credits each).
        var sonnetSearch = card.PriceMicro("claude-sonnet-5-5", new TokenUsageCounts(
            InputTokens: 1_000,
            CacheWrite5mTokens: 0,
            CacheWrite1hTokens: 0,
            CacheReadTokens: 0,
            OutputTokens: 500,
            WebSearchRequests: 2));
        Assert.Equal(1_000L * 200 + 500L * 1_000 + 2 * 1_000_000L, sonnetSearch);

        // HA-28 whole-credit floor display.
        Assert.Equal(0L, CreditsUnits.DisplayWholeCredits(999_999));
        Assert.Equal(1L, CreditsUnits.DisplayWholeCredits(1_999_999));
        Assert.Equal(-1L, CreditsUnits.DisplayWholeCredits(-1));
    }

    [Fact]
    public async Task HA_25_debits_take_earliest_expiring_lot_first_and_oldest_on_equal_expiry()
    {
        await using var fixture = new SqliteDbFixture(new DateTimeOffset(2026, 12, 16, 5, 0, 0, TimeSpan.Zero));
        var ledger = new CreditsLedger(fixture.Clock);
        Guid userId;
        using (var db = fixture.CreateDb())
        {
            var user = new UserAccount { GoogleSub = "sub-ha25", Email = "ha25@example.com", DisplayName = "HA 25" };
            db.Users.Add(user);
            await db.SaveChangesAsync();
            userId = user.Id;
        }

        Guid lot60First, lot30Older, lot30Newer;
        using (var db = fixture.CreateDb())
        {
            (var l1, _) = await ledger.GrantCreditsAsync(db, userId, 5_000_000, 60, "voucher", "v1", null, null, "grant", default);
            lot60First = l1.Id;
            (var l2, _) = await ledger.GrantCreditsAsync(db, userId, 3_000_000, 30, "voucher", "v2", null, null, "grant", default);
            lot30Older = l2.Id;
            fixture.Clock.Current = fixture.Clock.Current.AddMinutes(10);
            (var l3, _) = await ledger.GrantCreditsAsync(db, userId, 4_000_000, 30, "voucher", "v3", null, null, "grant", default);
            lot30Newer = l3.Id;
        }

        // Debit 5 credits (5,000,000 micro-credits): should exhaust lot30Older (3M), take 2M from lot30Newer, and leave lot60First untouched.
        using (var db = fixture.CreateDb(RowActor.System))
        {
            await ledger.ApplyAdminAdjustmentAsync(db, userId, -5_000_000, null, "op@example.com", "Test debit order", default);

            var lots = await db.CreditLots.AsNoTracking().ToDictionaryAsync(l => l.Id);
            Assert.Equal(0L, lots[lot30Older].RemainingMicro);
            Assert.Equal(2_000_000L, lots[lot30Newer].RemainingMicro);
            Assert.Equal(5_000_000L, lots[lot60First].RemainingMicro);
            Assert.Empty(await ledger.VerifyLedgerConsistencyAsync(db, default));
        }
    }

    [Fact]
    public async Task HA_26_lots_expire_at_23_59_59_IST_stop_counting_at_expiry_instant_and_write_off_cleanly()
    {
        // 2026-12-16 10:00:00 IST == 2026-12-16 04:30:00 UTC.
        var startUtc = new DateTimeOffset(2026, 12, 16, 4, 30, 0, TimeSpan.Zero);
        await using var fixture = new SqliteDbFixture(startUtc);
        var ledger = new CreditsLedger(fixture.Clock);
        var configCache = new HostedAiConfigCache(fixture.Clock);
        Guid userId;
        CreditLot lot;

        using (var db = fixture.CreateDb())
        {
            var user = new UserAccount { GoogleSub = "sub-ha26", Email = "ha26@example.com", DisplayName = "HA 26" };
            db.Users.Add(user);
            await db.SaveChangesAsync();
            userId = user.Id;
            (lot, _) = await ledger.GrantCreditsAsync(db, userId, 10_000_000, 30, "voucher", "v30", null, null, "grant", default);
        }

        // 2026-12-16 + 30 days = 2027-01-15 23:59:59 IST == 2027-01-15 18:29:59 UTC.
        var expectedExpiryUtc = new DateTimeOffset(2027, 1, 15, 23, 59, 59, CreditsUnits.IstOffset).ToUniversalTime();
        Assert.Equal(expectedExpiryUtc, lot.ExpiresAt);

        // One second before expiry: still usable.
        fixture.Clock.Current = expectedExpiryUtc.AddSeconds(-1);
        using (var db = fixture.CreateDb())
        {
            var (card, settings) = await configCache.GetActiveAsync(db, default);
            var hold = await ledger.TryPlaceHoldAsync(db, userId, Guid.NewGuid(), "chat", "claude-haiku-5-5", 100_000, card, settings, default);
            Assert.True(hold.Succeeded);
            await ledger.SettleRequestAsync(db, hold.Request!.Id, "upstream_error", default, null, 10, default);
        }

        // Exact expiry instant: stops counting immediately, even before daily write-off runs.
        fixture.Clock.Current = expectedExpiryUtc;
        using (var db = fixture.CreateDb())
        {
            var (card, settings) = await configCache.GetActiveAsync(db, default);
            Assert.Empty(await ledger.VerifyLedgerConsistencyAsync(db, default));

            var hold = await ledger.TryPlaceHoldAsync(db, userId, Guid.NewGuid(), "chat", "claude-haiku-5-5", 100_000, card, settings, default);
            Assert.Equal(HoldRejectionKind.InsufficientCredits, hold.Rejection);
            Assert.Equal(0L, hold.BalanceMicro);

            var expiredEntry = await db.CreditLedgerEntries.AsNoTracking().SingleAsync(e => e.Kind == "expired");
            Assert.Equal(10_000_000L, expiredEntry.AmountMicro);
            Assert.Empty(await ledger.VerifyLedgerConsistencyAsync(db, default));
        }
    }

    [Fact]
    public async Task HA_27_HA_33_ledger_append_only_consistency_check_and_debt_repayment_on_next_grant()
    {
        await using var fixture = new SqliteDbFixture(new DateTimeOffset(2026, 12, 16, 6, 0, 0, TimeSpan.Zero));
        var ledger = new CreditsLedger(fixture.Clock);
        var configCache = new HostedAiConfigCache(fixture.Clock);
        Guid userId;

        using (var db = fixture.CreateDb())
        {
            var user = new UserAccount { GoogleSub = "sub-ha33", Email = "ha33@example.com", DisplayName = "HA 33" };
            db.Users.Add(user);
            await db.SaveChangesAsync();
            userId = user.Id;
            await ledger.GrantCreditsAsync(db, userId, 1_200_000, 30, "voucher", "v-small", null, null, "grant", default);
        }

        // Start a Sonnet request whose actual settled debit (2,000,000 micro-credits) exceeds the 1,200,000 balance -> 800,000 debt.
        using (var db = fixture.CreateDb())
        {
            var (card, settings) = await configCache.GetActiveAsync(db, default);
            var hold = await ledger.TryPlaceHoldAsync(
                db, userId, Guid.NewGuid(), "chat", "claude-sonnet-5-5", 500_000, card, settings, default);
            Assert.True(hold.Succeeded);

            // 2,000 output tokens on Sonnet 5.5 = 2,000 * 1,000 = 2,000,000 micro-credits.
            await ledger.SettleRequestAsync(
                db, hold.Request!.Id, "completed",
                new TokenUsageCounts(0, 0, 0, 0, OutputTokens: 2_000),
                "req_ant_1", 250, default);

            var account = await db.AccountCredits.AsNoTracking().SingleAsync(a => a.UserId == userId);
            Assert.Equal(800_000L, account.DebtMicro);
            Assert.Equal(-800_000L, account.BalanceMicro);
            Assert.Empty(await ledger.VerifyLedgerConsistencyAsync(db, default));

            // With debt, cannot start another request.
            var blocked = await ledger.TryPlaceHoldAsync(
                db, userId, Guid.NewGuid(), "chat", "claude-haiku-5-5", 100_000, card, settings, default);
            Assert.Equal(HoldRejectionKind.InsufficientCredits, blocked.Rejection);
        }

        // Next grant of 5 credits repays the 0.8 credit debt first, leaving 4.2 credits usable.
        using (var db = fixture.CreateDb())
        {
            var (lot, repaid) = await ledger.GrantCreditsAsync(
                db, userId, 5_000_000, 30, "voucher", "v-topup", null, null, "grant", default);
            Assert.Equal(800_000L, repaid);
            Assert.Equal(4_200_000L, lot.RemainingMicro);

            var account = await db.AccountCredits.AsNoTracking().SingleAsync(a => a.UserId == userId);
            Assert.Equal(0L, account.DebtMicro);
            Assert.Equal(4_200_000L, account.BalanceMicro);
            Assert.Contains(await db.CreditLedgerEntries.AsNoTracking().ToListAsync(),
                e => e.Kind == "debt_repaid" && e.AmountMicro == 800_000L);
            Assert.Empty(await ledger.VerifyLedgerConsistencyAsync(db, default));
        }
    }

    [Fact]
    public async Task HA_12_two_concurrent_requests_on_a_small_balance_cannot_overspend()
    {
        await using var fixture = new SqliteDbFixture(new DateTimeOffset(2026, 12, 16, 7, 0, 0, TimeSpan.Zero));
        var ledger = new CreditsLedger(fixture.Clock);
        var configCache = new HostedAiConfigCache(fixture.Clock);
        Guid userId;

        using (var db = fixture.CreateDb())
        {
            var user = new UserAccount { GoogleSub = "sub-ha12", Email = "ha12@example.com", DisplayName = "HA 12" };
            db.Users.Add(user);
            await db.SaveChangesAsync();
            userId = user.Id;
            // Grant 1.5 credits; each request wants to hold 1.0 credit and minimum balance to start is 1.0 credit.
            await ledger.GrantCreditsAsync(db, userId, 1_500_000, 30, "voucher", "v-tight", null, null, "grant", default);
        }

        RateCardSnapshot card;
        HostedAiSettingsSnapshot settings;
        using (var db = fixture.CreateDb())
            (card, settings) = await configCache.GetActiveAsync(db, default);

        var barrier = new TaskCompletionSource(TaskCreationOptions.RunContinuationsAsynchronously);
        async Task<HoldAttemptResult> AttemptAsync()
        {
            await barrier.Task;
            using var db = fixture.CreateDb();
            return await ledger.TryPlaceHoldAsync(
                db, userId, Guid.NewGuid(), "chat", "claude-haiku-5-5", 1_000_000, card, settings, default);
        }

        var t1 = AttemptAsync();
        var t2 = AttemptAsync();
        barrier.SetResult();
        var results = await Task.WhenAll(t1, t2);

        Assert.Single(results, r => r.Succeeded);
        Assert.Single(results, r => r.Rejection == HoldRejectionKind.InsufficientCredits);

        using (var db = fixture.CreateDb())
        {
            var account = await db.AccountCredits.AsNoTracking().SingleAsync(a => a.UserId == userId);
            Assert.Equal(500_000L, account.BalanceMicro);
            Assert.Equal(1_000_000L, account.OpenHoldsMicro);
            Assert.Empty(await ledger.VerifyLedgerConsistencyAsync(db, default));
        }
    }

    [Fact]
    public async Task HA_14_HA_22_settles_at_request_start_rate_card_version_and_sweeps_abandoned_holds()
    {
        await using var fixture = new SqliteDbFixture(new DateTimeOffset(2026, 12, 16, 8, 0, 0, TimeSpan.Zero));
        var ledger = new CreditsLedger(fixture.Clock);
        var configCache = new HostedAiConfigCache(fixture.Clock);
        Guid userId;

        using (var db = fixture.CreateDb())
        {
            var user = new UserAccount { GoogleSub = "sub-ha14", Email = "ha14@example.com", DisplayName = "HA 14" };
            db.Users.Add(user);
            await db.SaveChangesAsync();
            userId = user.Id;
            await ledger.GrantCreditsAsync(db, userId, 10_000_000, 30, "voucher", "v-10", null, null, "grant", default);
        }

        Guid firstHoldId, abandonedHoldId;
        using (var db = fixture.CreateDb())
        {
            var (cardV1, settings) = await configCache.GetActiveAsync(db, default);
            var h1 = await ledger.TryPlaceHoldAsync(
                db, userId, Guid.NewGuid(), "chat", "claude-haiku-5-5", 300_000, cardV1, settings, default);
            var h2 = await ledger.TryPlaceHoldAsync(
                db, userId, Guid.NewGuid(), "chat", "claude-haiku-5-5", 400_000, cardV1, settings, default);
            firstHoldId = h1.Request!.Id;
            abandonedHoldId = h2.Request!.Id;

            // Publish rate card version 2 doubling CreditsPerUsd to 200 while h1 is in flight.
            db.RateCardVersions.Add(new RateCardVersion
            {
                Version = 2,
                CreditsPerUsd = 200,
                WebSearchUsd = 0.01m,
                EffectiveAt = db.Now(),
                Operator = "op@example.com",
                Reason = "Double rate for future calls",
                Models =
                [
                    new RateCardModel
                    {
                        RateCardVersion = 2,
                        ModelId = "claude-haiku-5-5",
                        Tier = "fast",
                        InputUsdPerMillion = 0.10m,
                        CacheWrite5mUsdPerMillion = 0.125m,
                        CacheWrite1hUsdPerMillion = 0.20m,
                        CacheReadUsdPerMillion = 0.01m,
                        OutputUsdPerMillion = 0.50m,
                    }
                ],
            });
            await db.SaveChangesAsync();
            configCache.Invalidate();
        }

        // Settle h1: must use version 1 (100 credits/USD -> 1,000 output * 50 = 50,000 micro-credits), NOT version 2 (100,000).
        using (var db = fixture.CreateDb())
        {
            var settled = await ledger.SettleRequestAsync(
                db, firstHoldId, "completed",
                new TokenUsageCounts(0, 0, 0, 0, OutputTokens: 1_000),
                "req_v1", 120, default);
            Assert.Equal(1, settled!.RateCardVersion);
            Assert.Equal(50_000L, settled.ChargedMicro);
        }

        // Advance clock past 15 minutes and sweep h2 at its held estimate (400,000 micro-credits).
        fixture.Clock.Current = fixture.Clock.Current.AddMinutes(16);
        using (var db = fixture.CreateDb())
        {
            var swept = await ledger.SweepAbandonedHoldsAsync(db, default);
            Assert.Equal(1, swept);

            var abandoned = await db.HostedAiRequests.AsNoTracking().SingleAsync(r => r.Id == abandonedHoldId);
            Assert.Equal("abandoned", abandoned.Status);
            Assert.Equal(400_000L, abandoned.ChargedMicro);
            Assert.Empty(await ledger.VerifyLedgerConsistencyAsync(db, default));
        }
    }

    [Fact]
    public async Task HA_30_HA_31_hosted_key_seals_with_aes_gcm_rejects_401_and_invalidates_cache_immediately()
    {
        await using var fixture = new SqliteDbFixture(new DateTimeOffset(2026, 12, 16, 9, 0, 0, TimeSpan.Zero));
        var configuration = new ConfigurationBuilder()
            .AddInMemoryCollection(new Dictionary<string, string?>
            {
                ["HostedAi:KeyEncryptionKey"] = SampleEncryptionKey,
            })
            .Build();
        var store = new HostedAiKeyStore(configuration, fixture.Clock);

        var rejectingGateway = new StubGateway(KeyCheck.Rejected);
        using (var db = fixture.CreateDb("op@example.com"))
        {
            var rejected = await store.SaveKeyAsync(db, rejectingGateway, "op@example.com", "candidate-invalid", "Test 401", default);
            Assert.Equal(HostedKeySaveOutcome.Rejected, rejected);
            Assert.Empty(await db.HostedAiKeys.ToListAsync());
        }

        var okGateway = new StubGateway(KeyCheck.Ok);
        HostedAiCredential firstCredential;
        const string firstCandidate = "hosted-prod-candidate-one";
        const string secondCandidate = "hosted-prod-candidate-two";
        using (var db = fixture.CreateDb("op@example.com"))
        {
            var saved = await store.SaveKeyAsync(db, okGateway, "op@example.com", firstCandidate, "Initial key", default);
            Assert.Equal(HostedKeySaveOutcome.Saved, saved);
            firstCredential = (await store.ReadCredentialAsync(db, default))!;
            Assert.Equal(firstCandidate, firstCredential.Key);

            var auditText = System.Text.Json.JsonSerializer.Serialize(await db.Audit.AsNoTracking().ToListAsync());
            Assert.DoesNotContain(firstCandidate, auditText);
        }

        // Replace key: memory cache drops immediately without waiting 5 minutes.
        using (var db = fixture.CreateDb("op@example.com"))
        {
            await store.SaveKeyAsync(db, okGateway, "op@example.com", secondCandidate, "Rotate key", default);
            var secondCredential = (await store.ReadCredentialAsync(db, default))!;
            Assert.Equal(secondCandidate, secondCredential.Key);
            await store.MarkRejectedAsync(db, firstCredential, default);
            await store.RecordErrorAsync(db, firstCredential, "Delayed upstream error", default);
            await store.RecordUsedAsync(db, firstCredential, default);
            var rotatedStatus = await store.GetStatusAsync(db, default);
            Assert.Null(rotatedStatus.RejectedAt);
            Assert.Null(rotatedStatus.LastUsedAt);
            Assert.Null(rotatedStatus.LastError);
            Assert.Equal(secondCandidate, await store.ReadActiveKeyAsync(db, default));

            // Simulate Anthropic returning 401/403 in production: key stops being used immediately.
            await store.MarkRejectedAsync(db, secondCredential, default);
            Assert.Null(await store.ReadActiveKeyAsync(db, default));

            var status = await store.GetStatusAsync(db, default);
            Assert.Equal("Key rejected", status.LastError);
            Assert.NotNull(status.RejectedAt);
        }
    }

    [Fact]
    public async Task HA_81_account_deletion_forfeits_credits_deletes_ai_requests_and_keeps_anonymized_ledger()
    {
        await using var fixture = new SqliteDbFixture(new DateTimeOffset(2026, 12, 16, 10, 0, 0, TimeSpan.Zero));
        var ledger = new CreditsLedger(fixture.Clock);
        var configCache = new HostedAiConfigCache(fixture.Clock);
        Guid userId, deletionId;

        using (var db = fixture.CreateDb())
        {
            var user = new UserAccount
            {
                GoogleSub = "sub-ha81",
                Email = "delete-me@example.com",
                DisplayName = "Delete Me",
            };
            db.Users.Add(user);
            await db.SaveChangesAsync();
            userId = user.Id;

            var (lot, _) = await ledger.GrantCreditsAsync(db, userId, 10_000_000, 30, "voucher", "v-del", null, null, "grant", default);
            var voucher = new CreditVoucher
            {
                CodeHash = "hash-del-1",
                CodeLast4 = "ABCD",
                Credits = 10,
                ValidityDays = 30,
                RedeemBy = fixture.Clock.Current.AddDays(30),
                MaxRedemptions = 5,
                RedemptionCount = 1,
            };
            db.CreditVouchers.Add(voucher);
            db.VoucherRedemptions.Add(new VoucherRedemption
            {
                VoucherId = voucher.Id,
                UserId = userId,
                LotId = lot.Id,
                CreditsMicro = 10_000_000,
                RedeemedAt = db.Now(),
            });
            db.AccountLookupCounts.Add(new AccountLookupCount
            {
                UserId = userId,
                Day = CreditsUnits.IstDay(fixture.Clock.Current),
                Count = 4,
            });
            await db.SaveChangesAsync();

            var (card, settings) = await configCache.GetActiveAsync(db, default);
            var hold = await ledger.TryPlaceHoldAsync(
                db, userId, Guid.NewGuid(), "chat", "claude-haiku-5-5", 100_000, card, settings, default);
            await ledger.SettleRequestAsync(
                db, hold.Request!.Id, "completed",
                new TokenUsageCounts(1_000, 0, 0, 0, 500), "req_del", 80, default);

            var now = db.Now();
            user.DisabledAt = now;
            var deletion = new AccountDeletion
            {
                UserId = userId,
                SubjectHash = AccountDeletionEndpoints.HashSubject(user.GoogleSub),
                RequestedAt = now,
            };
            db.Deletions.Add(deletion);
            await db.SaveChangesAsync();
            deletionId = deletion.Id;
        }

        using (var db = fixture.CreateDb("op@example.com"))
        {
            var deletedEmail = await AccountDeletionEndpoints.Complete(db, deletionId, default);
            Assert.Equal("delete-me@example.com", deletedEmail);

            Assert.Empty(await db.Users.ToListAsync());
            Assert.Empty(await db.AccountCredits.ToListAsync());
            Assert.Empty(await db.HostedAiRequests.ToListAsync());
            Assert.Empty(await db.AccountLookupCounts.ToListAsync());

            var lot = await db.CreditLots.AsNoTracking().SingleAsync();
            Assert.Null(lot.UserId);
            Assert.Equal(0L, lot.RemainingMicro);

            var redemption = await db.VoucherRedemptions.AsNoTracking().SingleAsync();
            Assert.Null(redemption.UserId);

            var entries = await db.CreditLedgerEntries.AsNoTracking().ToListAsync();
            Assert.All(entries, e => Assert.Null(e.UserId));
            Assert.Contains(entries, e => e.Kind == "expired" && e.Reason == "account_deleted");
        }
    }

    private sealed class StubGateway(KeyCheck outcome) : IAnthropicGateway
    {
        public Task<ModelsResult> ListModelsAsync(string apiKey, CancellationToken cancellation) =>
            Task.FromResult(new ModelsResult(outcome, []));

        public Task<AiReply> ReviewAsync(string apiKey, System.Text.Json.Nodes.JsonObject request, CancellationToken cancellation) =>
            throw new NotSupportedException();
    }
}
