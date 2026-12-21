using System.Collections.Concurrent;
using System.Data;
using Ahaarly.Api.Catalog;
using Ahaarly.Api.Operations;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Credits;

internal enum HoldRejectionKind
{
    None,
    AiBlocked,
    GlobalCapReached,
    DuplicateRequest,
    TooManyRequests,
    DailyLimitReached,
    InsufficientCredits,
}

internal sealed record HoldAttemptResult(
    HoldRejectionKind Rejection,
    HostedAiRequest? Request = null,
    long BalanceMicro = 0,
    int? RetryAfterSeconds = null)
{
    internal bool Succeeded => Rejection == HoldRejectionKind.None && Request is not null;
}

internal sealed record LedgerDiscrepancy(
    Guid UserId,
    long StoredBalanceMicro,
    long LotComputedBalanceMicro,
    long LedgerComputedBalanceMicro);

/// <summary>HA-12, HA-14, HA-20, HA-25..HA-28, HA-33, HA-81: transactional integer micro-credit ledger.</summary>
internal sealed class CreditsLedger(TimeProvider time)
{
    private readonly ConcurrentDictionary<Guid, SemaphoreSlim> _accountLocks = new();
    private readonly SemaphoreSlim _globalGate = new(1, 1);

    internal async Task<T> RunWithAccountLockAsync<T>(
        CatalogDb db,
        Guid userId,
        Func<AccountCredit, DateTimeOffset, Task<T>> action,
        CancellationToken cancellation)
    {
        var gate = _accountLocks.GetOrAdd(userId, _ => new SemaphoreSlim(1, 1));
        await gate.WaitAsync(cancellation);
        try
        {
            var ownsTx = db.Database.CurrentTransaction is null;
            await using var tx = ownsTx
                ? await db.Database.BeginTransactionAsync(IsolationLevel.ReadCommitted, cancellation)
                : null;

            var now = db.Now();
            var account = await AcquireAccountRowAsync(db, userId, now, cancellation);
            await WriteOffAccountExpiredLotsInTxAsync(db, account, now, cancellation);

            var result = await action(account, now);
            await db.SaveChangesAsync(cancellation);
            if (tx is not null)
                await tx.CommitAsync(cancellation);
            return result;
        }
        finally
        {
            gate.Release();
        }
    }

    private static async Task<AccountCredit> AcquireAccountRowAsync(
        CatalogDb db, Guid userId, DateTimeOffset now, CancellationToken cancellation)
    {
        if (db.Database.IsNpgsql())
        {
            var actor = db.Actor;
            await db.Database.ExecuteSqlInterpolatedAsync($"""
                INSERT INTO credits.accounts_credit
                    ("UserId", "BalanceMicro", "OpenHoldsMicro", "DebtMicro", "AiBlocked", "DailyCapHits",
                     "CreatedAt", "CreatedBy", "UpdatedAt", "UpdatedBy")
                VALUES ({userId}, 0, 0, 0, FALSE, 0, {now}, {actor}, {now}, {actor})
                ON CONFLICT ("UserId") DO NOTHING
                """, cancellation);

            return await db.AccountCredits
                .FromSqlInterpolated($"SELECT * FROM credits.accounts_credit WHERE \"UserId\" = {userId} FOR UPDATE")
                .SingleAsync(cancellation);
        }

        var existing = await db.AccountCredits.SingleOrDefaultAsync(a => a.UserId == userId, cancellation);
        if (existing is not null)
            return existing;

        var created = new AccountCredit { UserId = userId };
        db.AccountCredits.Add(created);
        await db.SaveChangesAsync(cancellation);
        return created;
    }

    /// <summary>HA-25, HA-26, HA-27, HA-33: grants a new lot, repaying any debt first.</summary>
    internal Task<(CreditLot Lot, long DebtRepaidMicro)> GrantCreditsAsync(
        CatalogDb db,
        Guid userId,
        long amountMicro,
        int validityDays,
        string source,
        string? sourceId,
        string? operatorEmail,
        string? reason,
        string ledgerKind,
        CancellationToken cancellation)
    {
        ArgumentOutOfRangeException.ThrowIfLessThanOrEqual(amountMicro, 0);
        return RunWithAccountLockAsync(db, userId,
            (account, now) => GrantCreditsInTxAsync(
                db, account, now, amountMicro, validityDays, source, sourceId, operatorEmail, reason, ledgerKind, cancellation),
            cancellation);
    }

    internal static async Task<(CreditLot Lot, long DebtRepaidMicro)> GrantCreditsInTxAsync(
        CatalogDb db,
        AccountCredit account,
        DateTimeOffset now,
        long amountMicro,
        int validityDays,
        string source,
        string? sourceId,
        string? operatorEmail,
        string? reason,
        string ledgerKind,
        CancellationToken cancellation)
    {
        ArgumentOutOfRangeException.ThrowIfLessThanOrEqual(amountMicro, 0);
        await WriteOffAccountExpiredLotsInTxAsync(db, account, now, cancellation);

        var repaid = Math.Min(amountMicro, account.DebtMicro);
        account.DebtMicro -= repaid;

        var expiresAt = CreditsUnits.LotExpiry(now, validityDays);
        var lot = new CreditLot
        {
            UserId = account.UserId,
            InitialMicro = amountMicro,
            RemainingMicro = amountMicro - repaid,
            Source = source,
            SourceId = sourceId,
            GrantedAt = now,
            ExpiresAt = expiresAt,
        };
        db.CreditLots.Add(lot);

        db.CreditLedgerEntries.Add(new CreditLedgerEntry
        {
            UserId = account.UserId,
            Kind = ledgerKind,
            Direction = ledgerKind == "adjustment" ? "credit" : null,
            AmountMicro = amountMicro,
            LotId = lot.Id,
            SourceId = sourceId,
            Operator = operatorEmail,
            Reason = reason,
        });

        if (repaid > 0)
        {
            db.CreditLedgerEntries.Add(new CreditLedgerEntry
            {
                UserId = account.UserId,
                Kind = "debt_repaid",
                AmountMicro = repaid,
                LotId = lot.Id,
                SourceId = sourceId,
                Operator = operatorEmail,
                Reason = "Repaid prior credit debt (HA-33).",
            });
        }

        await RecomputeAccountBalanceInTxAsync(db, account, now, cancellation);
        return (lot, repaid);
    }

    /// <summary>BL-45, HA-56: takes back a voided Play purchase's credits inside the caller's account-lock
    /// transaction: the lot's unused credits go (<c>refund_clawback</c> on the lot), and credits already spent
    /// become debt (<c>refund_clawback</c> with no lot, HA-33). Credits that expired unused are never debt.</summary>
    internal static async Task<(long ClawbackMicro, long DebtMicro)> ClawBackPlayLotInTxAsync(
        CatalogDb db,
        AccountCredit account,
        DateTimeOffset now,
        Guid lotId,
        int grantedQuantity,
        int? voidedQuantity,
        string sourceId,
        CancellationToken cancellation)
    {
        await WriteOffAccountExpiredLotsInTxAsync(db, account, now, cancellation);
        // The write-off adds its ledger entries to the change tracker; save them so the sum below sees them.
        await db.SaveChangesAsync(cancellation);
        var lot = await db.CreditLots.SingleOrDefaultAsync(l => l.Id == lotId && l.UserId == account.UserId, cancellation);
        if (lot is null)
            return (0, 0);
        var expiredMicro = await db.CreditLedgerEntries.AsNoTracking()
            .Where(entry => entry.LotId == lotId && entry.Kind == "expired")
            .SumAsync(entry => entry.AmountMicro, cancellation);
        var (clawback, debt) = PlayClawback.Compute(lot.InitialMicro, lot.RemainingMicro, expiredMicro,
            grantedQuantity, voidedQuantity);
        const string reason = "Google Play refund, reversal or chargeback (BL-45).";
        if (clawback > 0)
        {
            lot.RemainingMicro -= clawback;
            db.CreditLedgerEntries.Add(new CreditLedgerEntry
            {
                UserId = account.UserId,
                Kind = "refund_clawback",
                AmountMicro = clawback,
                LotId = lot.Id,
                SourceId = sourceId,
                Reason = reason,
            });
        }
        if (debt > 0)
        {
            account.DebtMicro += debt;
            db.CreditLedgerEntries.Add(new CreditLedgerEntry
            {
                UserId = account.UserId,
                Kind = "refund_clawback",
                AmountMicro = debt,
                LotId = null,
                SourceId = sourceId,
                Reason = reason,
            });
        }
        await RecomputeAccountBalanceInTxAsync(db, account, now, cancellation);
        return (clawback, debt);
    }

    /// <summary>HA-63: applies a manual positive or negative adjustment with required reason.</summary>
    internal async Task<AdminAdjustment> ApplyAdminAdjustmentAsync(
        CatalogDb db,
        Guid userId,
        long signedAmountMicro,
        int? validityDays,
        string operatorEmail,
        string reason,
        CancellationToken cancellation)
    {
        if (signedAmountMicro == 0)
            throw new ArgumentOutOfRangeException(nameof(signedAmountMicro), "Adjustment must be non-zero.");
        if (string.IsNullOrWhiteSpace(reason))
            throw new ArgumentException("Reason is required.", nameof(reason));

        return await RunWithAccountLockAsync(db, userId, async (account, now) =>
        {
            Guid? lotId = null;
            if (signedAmountMicro > 0)
            {
                var days = validityDays ?? 30;
                var (lot, _) = await GrantCreditsInTxAsync(
                    db, account, now, signedAmountMicro, days,
                    source: "admin", sourceId: null, operatorEmail: operatorEmail, reason: reason,
                    ledgerKind: "adjustment", cancellation: cancellation);
                lotId = lot.Id;
            }
            else
            {
                await DebitAcrossLotsInTxAsync(
                    db, account, now, -signedAmountMicro,
                    ledgerKind: "adjustment", requestId: null, sourceId: null,
                    operatorEmail: operatorEmail, reason: reason, cancellation: cancellation);
            }

            var adjustment = new AdminAdjustment
            {
                UserId = userId,
                SignedAmountMicro = signedAmountMicro,
                ValidityDays = signedAmountMicro > 0 ? (validityDays ?? 30) : null,
                LotId = lotId,
                Reason = reason,
                Operator = operatorEmail,
            };
            db.AdminAdjustments.Add(adjustment);
            db.Audit.Add(new CatalogAudit
            {
                Action = "credit_adjustment",
                Channel = "admin",
                Reason = reason,
                After = System.Text.Json.JsonSerializer.Serialize(new
                {
                    signedAmountMicro,
                    validityDays = adjustment.ValidityDays,
                    lotId,
                }),
            });
            return adjustment;
        }, cancellation);
    }

    /// <summary>HA-11, HA-12: checks account block, global daily cap, duplicate request id, per-user concurrency,
    /// per-user daily cap and available balance under the account's row lock, then places the hold.</summary>
    internal async Task<HoldAttemptResult> TryPlaceHoldAsync(
        CatalogDb db,
        Guid userId,
        Guid clientRequestId,
        string purpose,
        string model,
        long estimatedHoldMicro,
        RateCardSnapshot rateCard,
        HostedAiSettingsSnapshot settings,
        CancellationToken cancellation)
    {
        await _globalGate.WaitAsync(cancellation);
        try
        {
            return await RunWithAccountLockAsync(db, userId, async (account, now) =>
            {
                if (account.AiBlocked)
                    return new HoldAttemptResult(HoldRejectionKind.AiBlocked, BalanceMicro: account.BalanceMicro);

                var istToday = CreditsUnits.IstDay(now);
                var dayStart = CreditsUnits.IstDayStart(istToday);
                var nextMidnight = CreditsUnits.IstNextMidnight(now);

                // HA-11.2: global daily cap in IST day (settled charges + active holds), summed in SQL.
                var globalUsedMicro = await db.HostedAiRequests.AsNoTracking()
                    .Where(r => r.StartedAt >= dayStart)
                    .SumAsync(r => r.Status == "held" ? r.HeldMicro : r.ChargedMicro, cancellation);
                if (globalUsedMicro >= settings.GlobalDailyCapMicro)
                    return new HoldAttemptResult(HoldRejectionKind.GlobalCapReached, BalanceMicro: account.BalanceMicro);

                // HA-11.3: request id not seen before for this account.
                var duplicate = await db.HostedAiRequests.AsNoTracking()
                    .AnyAsync(r => r.UserId == userId && r.ClientRequestId == clientRequestId, cancellation);
                if (duplicate)
                    return new HoldAttemptResult(HoldRejectionKind.DuplicateRequest, BalanceMicro: account.BalanceMicro);

                // HA-11.5: per-user concurrency limit in flight.
                var inFlight = await db.HostedAiRequests.AsNoTracking()
                    .CountAsync(r => r.UserId == userId && r.Status == "held", cancellation);
                if (inFlight >= settings.PerUserConcurrentRequests)
                    return new HoldAttemptResult(HoldRejectionKind.TooManyRequests, BalanceMicro: account.BalanceMicro);

                // HA-11.6: user's daily credit cap in IST day.
                var userCapMicro = account.DailyCapOverrideMicro ?? settings.PerUserDailyCapMicro;
                var userTodayMicro = await db.HostedAiRequests.AsNoTracking()
                    .Where(r => r.UserId == userId && r.StartedAt >= dayStart)
                    .SumAsync(r => r.Status == "held" ? r.HeldMicro : r.ChargedMicro, cancellation);
                if (userTodayMicro >= userCapMicro)
                {
                    account.DailyCapHits += 1;
                    account.LastCapHitAt = now;
                    var retrySeconds = Math.Max(1, (int)Math.Ceiling((nextMidnight - now).TotalSeconds));
                    return new HoldAttemptResult(HoldRejectionKind.DailyLimitReached,
                        BalanceMicro: account.BalanceMicro, RetryAfterSeconds: retrySeconds);
                }

                // HA-11.7, HA-33: with debt or below minimum balance, the user cannot start a request.
                if (account.DebtMicro > 0 || account.BalanceMicro < settings.MinBalanceToStartMicro)
                    return new HoldAttemptResult(HoldRejectionKind.InsufficientCredits, BalanceMicro: account.BalanceMicro);

                // HA-12: hold estimated cost capped at available balance.
                var heldMicro = Math.Clamp(estimatedHoldMicro, 0L, account.BalanceMicro);
                account.OpenHoldsMicro += heldMicro;
                account.BalanceMicro -= heldMicro;

                var requestRow = new HostedAiRequest
                {
                    UserId = userId,
                    ClientRequestId = clientRequestId,
                    Purpose = purpose,
                    Model = model,
                    Status = "held",
                    RateCardVersion = rateCard.Version,
                    HeldMicro = heldMicro,
                    ChargedMicro = 0,
                    StartedAt = now,
                };
                db.HostedAiRequests.Add(requestRow);

                if (heldMicro > 0)
                {
                    db.CreditLedgerEntries.Add(new CreditLedgerEntry
                    {
                        UserId = userId,
                        Kind = "hold",
                        AmountMicro = heldMicro,
                        RequestId = requestRow.Id,
                    });
                }

                return new HoldAttemptResult(HoldRejectionKind.None, requestRow, account.BalanceMicro);
            }, cancellation);
        }
        finally
        {
            _globalGate.Release();
        }
    }

    /// <summary>HA-14: settles an open request by releasing its hold and debiting actual usage
    /// at the rate card version recorded when the request started.</summary>
    internal async Task<HostedAiRequest?> SettleRequestAsync(
        CatalogDb db,
        Guid requestRowId,
        string terminalStatus,
        TokenUsageCounts usage,
        string? anthropicRequestId,
        int? durationMs,
        CancellationToken cancellation)
    {
        var target = await db.HostedAiRequests.AsNoTracking()
            .SingleOrDefaultAsync(r => r.Id == requestRowId, cancellation);
        if (target is null)
            return null;
        if (target.Status != "held")
            return target;

        var cardRow = await db.RateCardVersions.AsNoTracking()
            .Include(r => r.Models)
            .SingleAsync(r => r.Version == target.RateCardVersion, cancellation);
        var rateCard = RateCardSnapshot.FromEntity(cardRow);

        return await RunWithAccountLockAsync(db, target.UserId, async (account, now) =>
        {
            var req = await db.HostedAiRequests.SingleOrDefaultAsync(r => r.Id == requestRowId, cancellation);
            if (req is null)
                return null;
            if (req.Status != "held")
                return req;

            // Release the hold first.
            if (req.HeldMicro > 0)
            {
                account.OpenHoldsMicro = Math.Max(0, account.OpenHoldsMicro - req.HeldMicro);
                db.CreditLedgerEntries.Add(new CreditLedgerEntry
                {
                    UserId = account.UserId,
                    Kind = "release",
                    AmountMicro = req.HeldMicro,
                    RequestId = req.Id,
                });
            }

            long chargedMicro = terminalStatus switch
            {
                "upstream_error" => 0L,
                "abandoned" => req.HeldMicro,
                // HA-14: cancelled/timed-out non-streaming calls and streams cancelled before message_start
                // have unmeasured upstream work, so settle them at the hold estimate rather than zero.
                "cancelled" or "timeout" => rateCard.PriceMicro(req.Model, usage) is > 0 and var priced
                    ? priced
                    : req.HeldMicro,
                _ => rateCard.PriceMicro(req.Model, usage),
            };

            req.Status = terminalStatus;
            req.InputTokens = usage.InputTokens;
            req.CacheWrite5mTokens = usage.CacheWrite5mTokens;
            req.CacheWrite1hTokens = usage.CacheWrite1hTokens;
            req.CacheReadTokens = usage.CacheReadTokens;
            req.OutputTokens = usage.OutputTokens;
            req.WebSearchRequests = usage.WebSearchRequests;
            req.ChargedMicro = chargedMicro;
            req.AnthropicRequestId = anthropicRequestId;
            req.DurationMs = durationMs;

            if (chargedMicro > 0)
            {
                await DebitAcrossLotsInTxAsync(
                    db, account, now, chargedMicro,
                    ledgerKind: "debit", requestId: req.Id, sourceId: null,
                    operatorEmail: null, reason: null, cancellation: cancellation);
            }
            else
            {
                await RecomputeAccountBalanceInTxAsync(db, account, now, cancellation);
            }

            return req;
        }, cancellation);
    }

    /// <summary>HA-14: holds older than 15 minutes are settled at their estimate and marked abandoned.</summary>
    internal async Task<int> SweepAbandonedHoldsAsync(CatalogDb db, CancellationToken cancellation)
    {
        var cutoff = time.GetUtcNow() - TimeSpan.FromMinutes(15);
        var candidates = await db.HostedAiRequests
            .AsNoTracking()
            .Where(r => r.Status == "held")
            .ToListAsync(cancellation);

        var stale = candidates.Where(r => r.StartedAt <= cutoff).ToList();
        var settled = 0;
        foreach (var req in stale)
        {
            var durationMs = (int)Math.Clamp((time.GetUtcNow() - req.StartedAt).TotalMilliseconds, 0, int.MaxValue);
            var updated = await SettleRequestAsync(
                db, req.Id, "abandoned", default, null, durationMs, cancellation);
            if (updated is { Status: "abandoned" })
                settled++;
        }
        return settled;
    }

    /// <summary>HA-26, BE-11: daily job writes off expired lot remainders with an <c>expired</c> ledger entry.</summary>
    internal async Task<int> WriteOffAllExpiredLotsAsync(CatalogDb db, CancellationToken cancellation)
    {
        var now = db.Now();
        var expiredUserIds = await db.CreditLots.AsNoTracking()
            .Where(l => l.RemainingMicro > 0 && l.UserId != null && l.ExpiresAt <= now)
            .Select(l => l.UserId!.Value)
            .Distinct()
            .ToListAsync(cancellation);

        var count = 0;
        foreach (var userId in expiredUserIds)
        {
            count += await RunWithAccountLockAsync(db, userId,
                (account, txNow) => WriteOffAccountExpiredLotsInTxAsync(db, account, txNow, cancellation),
                cancellation);
        }
        return count;
    }

    /// <summary>HA-27, BE-11: recomputes every account's balance from SQL aggregates over lots and the ledger.</summary>
    internal async Task<IReadOnlyList<LedgerDiscrepancy>> VerifyLedgerConsistencyAsync(
        CatalogDb db, CancellationToken cancellation)
    {
        var now = db.Now();
        var accounts = await db.AccountCredits.AsNoTracking().ToListAsync(cancellation);

        var unexpiredByUser = await db.CreditLots.AsNoTracking()
            .Where(l => l.UserId != null && l.RemainingMicro > 0 && l.ExpiresAt > now)
            .GroupBy(l => l.UserId!.Value)
            .Select(g => new { UserId = g.Key, Total = g.Sum(l => l.RemainingMicro) })
            .ToDictionaryAsync(x => x.UserId, x => x.Total, cancellation);

        var expiredByUser = await db.CreditLots.AsNoTracking()
            .Where(l => l.UserId != null && l.RemainingMicro > 0 && l.ExpiresAt <= now)
            .GroupBy(l => l.UserId!.Value)
            .Select(g => new { UserId = g.Key, Total = g.Sum(l => l.RemainingMicro) })
            .ToDictionaryAsync(x => x.UserId, x => x.Total, cancellation);

        var ledgerBuckets = await db.CreditLedgerEntries.AsNoTracking()
            .Where(e => e.UserId != null)
            .GroupBy(e => new { UserId = e.UserId!.Value, e.Kind, e.Direction })
            .Select(g => new { g.Key.UserId, g.Key.Kind, g.Key.Direction, Total = g.Sum(e => e.AmountMicro) })
            .ToListAsync(cancellation);

        var ledgerNetByUser = new Dictionary<Guid, long>();
        foreach (var bucket in ledgerBuckets)
        {
            var delta = bucket.Kind switch
            {
                "grant" => bucket.Total,
                "adjustment" => bucket.Direction == "debit" ? -bucket.Total : bucket.Total,
                "debit" => -bucket.Total,
                "expired" => -bucket.Total,
                "refund_clawback" => -bucket.Total,
                "hold" => -bucket.Total,
                "release" => bucket.Total,
                "debt_repaid" => 0L,
                _ => 0L,
            };
            ledgerNetByUser[bucket.UserId] = ledgerNetByUser.GetValueOrDefault(bucket.UserId) + delta;
        }

        var discrepancies = new List<LedgerDiscrepancy>();
        foreach (var account in accounts)
        {
            var unexpiredLotSum = unexpiredByUser.GetValueOrDefault(account.UserId);
            var expiredUnwrittenSum = expiredByUser.GetValueOrDefault(account.UserId);
            var lotBalance = unexpiredLotSum - account.OpenHoldsMicro - account.DebtMicro;
            var ledgerNet = ledgerNetByUser.GetValueOrDefault(account.UserId);

            // Any lot that passed its expiry instant since the last write-off stops counting immediately (HA-26).
            var ledgerLiveBalance = ledgerNet - expiredUnwrittenSum;
            var storedLiveBalance = account.BalanceMicro - expiredUnwrittenSum;

            if (storedLiveBalance != lotBalance || lotBalance != ledgerLiveBalance)
            {
                discrepancies.Add(new LedgerDiscrepancy(
                    account.UserId, storedLiveBalance, lotBalance, ledgerLiveBalance));
            }
        }
        return discrepancies;
    }

    /// <summary>HA-81: forfeits all credits, deletes AI request records, and unlinks accounting/ledger rows
    /// inside the caller's account-deletion transaction before removing the user row.</summary>
    internal static async Task ForfeitOnAccountDeletionInTxAsync(
        CatalogDb db, Guid userId, DateTimeOffset now, CancellationToken cancellation)
    {
        var openRequests = await db.HostedAiRequests
            .Where(r => r.UserId == userId)
            .ToListAsync(cancellation);
        foreach (var req in openRequests.Where(r => r.Status == "held" && r.HeldMicro > 0))
        {
            db.CreditLedgerEntries.Add(new CreditLedgerEntry
            {
                UserId = null,
                Kind = "release",
                AmountMicro = req.HeldMicro,
                RequestId = req.Id,
                Reason = "account_deleted",
            });
        }
        if (openRequests.Count > 0)
            db.HostedAiRequests.RemoveRange(openRequests);

        var lots = await db.CreditLots.Where(l => l.UserId == userId).ToListAsync(cancellation);
        foreach (var lot in lots)
        {
            if (lot.RemainingMicro > 0)
            {
                var forfeited = lot.RemainingMicro;
                lot.RemainingMicro = 0;
                lot.ExpiredWrittenOffAt = now;
                db.CreditLedgerEntries.Add(new CreditLedgerEntry
                {
                    UserId = null,
                    Kind = "expired",
                    AmountMicro = forfeited,
                    LotId = lot.Id,
                    Reason = "account_deleted",
                });
            }
            lot.UserId = null;
        }

        var entries = await db.CreditLedgerEntries.Where(e => e.UserId == userId).ToListAsync(cancellation);
        foreach (var entry in entries)
            entry.UserId = null;

        var redemptions = await db.VoucherRedemptions.Where(v => v.UserId == userId).ToListAsync(cancellation);
        foreach (var redemption in redemptions)
            redemption.UserId = null;

        var purchases = await db.PlayPurchases.Where(p => p.UserId == userId).ToListAsync(cancellation);
        foreach (var purchase in purchases)
            purchase.UserId = null;

        var adjustments = await db.AdminAdjustments.Where(a => a.UserId == userId).ToListAsync(cancellation);
        foreach (var adjustment in adjustments)
            adjustment.UserId = null;

        var lookups = await db.AccountLookupCounts.Where(c => c.UserId == userId).ToListAsync(cancellation);
        if (lookups.Count > 0)
            db.AccountLookupCounts.RemoveRange(lookups);

        var account = await db.AccountCredits.SingleOrDefaultAsync(a => a.UserId == userId, cancellation);
        if (account is not null)
            db.AccountCredits.Remove(account);
    }

    private static async Task<int> WriteOffAccountExpiredLotsInTxAsync(
        CatalogDb db, AccountCredit account, DateTimeOffset now, CancellationToken cancellation)
    {
        var lots = await db.CreditLots
            .Where(l => l.UserId == account.UserId && l.RemainingMicro > 0)
            .ToListAsync(cancellation);

        var writtenOff = 0;
        foreach (var lot in lots.Where(l => l.ExpiresAt <= now))
        {
            var remainder = lot.RemainingMicro;
            lot.RemainingMicro = 0;
            lot.ExpiredWrittenOffAt = now;
            db.CreditLedgerEntries.Add(new CreditLedgerEntry
            {
                UserId = account.UserId,
                Kind = "expired",
                AmountMicro = remainder,
                LotId = lot.Id,
            });
            writtenOff++;
        }

        await RecomputeAccountBalanceInTxAsync(db, account, now, cancellation);
        return writtenOff;
    }

    private static async Task DebitAcrossLotsInTxAsync(
        CatalogDb db,
        AccountCredit account,
        DateTimeOffset now,
        long debitMicro,
        string ledgerKind,
        Guid? requestId,
        string? sourceId,
        string? operatorEmail,
        string? reason,
        CancellationToken cancellation)
    {
        ArgumentOutOfRangeException.ThrowIfLessThanOrEqual(debitMicro, 0);
        await WriteOffAccountExpiredLotsInTxAsync(db, account, now, cancellation);

        // HA-25: take from the lot that expires first; equal expiry takes oldest first.
        var activeLots = (await db.CreditLots
                .Where(l => l.UserId == account.UserId && l.RemainingMicro > 0)
                .ToListAsync(cancellation))
            .Where(l => l.ExpiresAt > now)
            .OrderBy(l => l.ExpiresAt)
            .ThenBy(l => l.GrantedAt)
            .ThenBy(l => l.Id)
            .ToList();

        var remaining = debitMicro;
        foreach (var lot in activeLots)
        {
            if (remaining == 0)
                break;
            var take = Math.Min(lot.RemainingMicro, remaining);
            lot.RemainingMicro -= take;
            remaining -= take;

            db.CreditLedgerEntries.Add(new CreditLedgerEntry
            {
                UserId = account.UserId,
                Kind = ledgerKind,
                Direction = ledgerKind == "adjustment" ? "debit" : null,
                AmountMicro = take,
                LotId = lot.Id,
                RequestId = requestId,
                SourceId = sourceId,
                Operator = operatorEmail,
                Reason = reason,
            });
        }

        if (remaining > 0)
        {
            account.DebtMicro += remaining;
            db.CreditLedgerEntries.Add(new CreditLedgerEntry
            {
                UserId = account.UserId,
                Kind = ledgerKind,
                Direction = ledgerKind == "adjustment" ? "debit" : null,
                AmountMicro = remaining,
                LotId = null,
                RequestId = requestId,
                SourceId = sourceId,
                Operator = operatorEmail,
                Reason = reason,
            });
        }

        await RecomputeAccountBalanceInTxAsync(db, account, now, cancellation);
    }

    private static async Task RecomputeAccountBalanceInTxAsync(
        CatalogDb db, AccountCredit account, DateTimeOffset now, CancellationToken cancellation)
    {
        var trackedLots = db.ChangeTracker.Entries<CreditLot>()
            .Where(e => e.State != EntityState.Deleted && e.Entity.UserId == account.UserId)
            .Select(e => e.Entity)
            .ToDictionary(l => l.Id);

        var dbLots = await db.CreditLots.AsNoTracking()
            .Where(l => l.UserId == account.UserId)
            .ToListAsync(cancellation);

        foreach (var lot in dbLots)
            trackedLots.TryAdd(lot.Id, lot);

        var unexpiredRemainder = trackedLots.Values
            .Where(l => l.ExpiresAt > now)
            .Sum(l => l.RemainingMicro);

        account.BalanceMicro = unexpiredRemainder - account.OpenHoldsMicro - account.DebtMicro;
    }
}

/// <summary>HA-14, HA-26, HA-27: sweeps abandoned holds every minute and runs lot expiry write-offs
/// and ledger consistency verification daily.</summary>
internal sealed class CreditsMaintenanceService(
    IServiceScopeFactory scopes,
    TimeProvider time,
    ILogger<CreditsMaintenanceService> logger) : BackgroundService
{
    private DateOnly _lastDailyCheck;

    protected override async Task ExecuteAsync(CancellationToken stoppingToken)
    {
        using var timer = new PeriodicTimer(TimeSpan.FromMinutes(1));
        while (await timer.WaitForNextTickAsync(stoppingToken))
        {
            try
            {
                using var scope = scopes.CreateScope();
                var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
                var ledger = scope.ServiceProvider.GetRequiredService<CreditsLedger>();
                await ledger.SweepAbandonedHoldsAsync(db, stoppingToken);

                var todayIst = CreditsUnits.IstDay(time.GetUtcNow());
                if (todayIst != _lastDailyCheck)
                {
                    await ledger.WriteOffAllExpiredLotsAsync(db, stoppingToken);
                    var discrepancies = await ledger.VerifyLedgerConsistencyAsync(db, stoppingToken);
                    if (discrepancies.Count > 0)
                    {
                        logger.LogError("Credits ledger consistency mismatch detected on {DiscrepancyCount} account(s).",
                            discrepancies.Count);
                        scope.ServiceProvider.GetRequiredService<TelemetryReporter>()
                            .RecordCreditsDiscrepancy(discrepancies.Count);
                    }
                    _lastDailyCheck = todayIst;
                }
            }
            catch (OperationCanceledException) when (stoppingToken.IsCancellationRequested)
            {
                break;
            }
            catch (Exception)
            {
                logger.LogWarning("Credits maintenance sweep could not complete.");
            }
        }
    }
}
