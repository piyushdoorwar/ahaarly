using System.Collections.Concurrent;
using Ahaarly.Api.Catalog;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Credits;

internal enum PlayPurchaseOutcomeKind
{
    Granted,
    OtherAccount,
    Pending,
    Cancelled,
    Rejected,
    Unclaimed,
    /// <summary>BL-32: Google failed or did not answer; retried by the job (503 <c>play_unavailable</c>).</summary>
    PlayUnavailable,
}

/// <summary>BL-37: what processing one purchase came to.</summary>
internal sealed record PlayPurchaseOutcome(
    PlayPurchaseOutcomeKind Kind,
    Guid PurchaseId,
    string? ProductId = null,
    long CreditsMicro = 0,
    DateTimeOffset? ExpiresAt = null,
    string? Reason = null);

/// <summary>BL-31: one in-process lock per token hash, so the app, a notification and the retry job never process the
/// same purchase at the same time. The grant itself is also guarded by the purchase row lock and the account lock.</summary>
internal sealed class PlayPurchaseLocks
{
    private readonly ConcurrentDictionary<string, SemaphoreSlim> _locks = new(StringComparer.Ordinal);

    internal async Task<IDisposable> AcquireAsync(string tokenHash, CancellationToken cancellation)
    {
        var gate = _locks.GetOrAdd(tokenHash, _ => new SemaphoreSlim(1, 1));
        await gate.WaitAsync(cancellation);
        return new Releaser(gate);
    }

    private sealed class Releaser(SemaphoreSlim gate) : IDisposable
    {
        private int _released;

        public void Dispose()
        {
            if (Interlocked.Exchange(ref _released, 1) == 0)
                gate.Release();
        }
    }
}

/// <summary>BL-31..BL-36, BL-45: verifies a purchase with Google, decides, grants exactly once, consumes, reads the
/// price, and voids. Logs only the purchase id, state, product id and Google's HTTP status (BL-39).</summary>
internal sealed class PlayPurchaseProcessor(
    PlayBillingServiceConfig config,
    PlayBillingSettingsCache settings,
    IPlayDeveloperApi google,
    PlayBillingMonitor monitor,
    PlayPurchaseLocks locks,
    CreditsLedger ledger,
    ILogger<PlayPurchaseProcessor> logger)
{
    internal const string PackageName = PlayPurchaseRules.PackageName;
    internal static readonly TimeSpan GoogleTimeout = TimeSpan.FromSeconds(10);
    /// <summary>A new row is picked up by the retry job if its first verification never finishes.</summary>
    internal static readonly TimeSpan FirstRetryDelay = TimeSpan.FromMinutes(1);

    /// <summary>BL-31..BL-37 for one token. <paramref name="submitterId"/> is the app's account, or null for a
    /// notification or the retry job. The caller has checked that the service is configured.</summary>
    internal async Task<PlayPurchaseOutcome> ProcessAsync(CatalogDb db, string token, string productIdHint,
        Guid? submitterId, CancellationToken cancellation)
    {
        var tokenKey = config.TokenKey ?? throw new InvalidOperationException("Play Billing is not configured.");
        // Loaded (and seeded if needed) before the purchase row is tracked, so seeding never saves or drops it.
        var active = await settings.GetAsync(db, cancellation);
        var tokenHash = PlayBillingKeys.TokenHash(token);
        using var held = await locks.AcquireAsync(tokenHash, cancellation);
        var row = await LoadOrCreateAsync(db, tokenHash, token, tokenKey, productIdHint, cancellation);
        if (PlayPurchaseStates.AnswersFromRow(row.State))
            return await AnswerFromRowAsync(db, row, token, submitterId, cancellation);
        return await VerifyAndDecideAsync(db, row, token, tokenKey, submitterId, active, cancellation);
    }

    private static async Task<PlayPurchase> LoadOrCreateAsync(CatalogDb db, string tokenHash, string token, byte[] tokenKey,
        string productIdHint, CancellationToken cancellation)
    {
        var existing = await db.PlayPurchases.SingleOrDefaultAsync(row => row.TokenHash == tokenHash, cancellation);
        if (existing is not null)
            return existing;
        var now = db.Now();
        var created = new PlayPurchase
        {
            TokenHash = tokenHash,
            ProductId = productIdHint,
            State = PlayPurchaseStates.Received,
            FirstSeenAt = now,
            TokenCiphertext = PlayBillingKeys.Encrypt(tokenKey, tokenHash, token),
            NextAttemptAt = now + FirstRetryDelay,
        };
        db.PlayPurchases.Add(created);
        try
        {
            await db.SaveChangesAsync(cancellation);
            return created;
        }
        catch (DbUpdateException)
        {
            // Another process inserted the same token first (unique token hash).
            db.Entry(created).State = EntityState.Detached;
            return await db.PlayPurchases.SingleAsync(row => row.TokenHash == tokenHash, cancellation);
        }
    }

    /// <summary>BL-31: a final row answers without calling Google (a granted one starts a consume if needed).</summary>
    private async Task<PlayPurchaseOutcome> AnswerFromRowAsync(CatalogDb db, PlayPurchase row, string token,
        Guid? submitterId, CancellationToken cancellation)
    {
        switch (row.State)
        {
            case PlayPurchaseStates.Granted:
                if (row.ConsumedAt is null)
                    await TryConsumeAsync(db, row, token, cancellation);
                if (submitterId is { } submitter && row.UserId != submitter)
                    return new PlayPurchaseOutcome(PlayPurchaseOutcomeKind.OtherAccount, row.Id);
                return await GrantedAnswerAsync(db, row, cancellation);
            case PlayPurchaseStates.Rejected:
                return new PlayPurchaseOutcome(PlayPurchaseOutcomeKind.Rejected, row.Id,
                    Reason: row.RejectReason ?? PlayRejectReasons.InvalidToken);
            default:
                // Cancelled, and voided answered as cancelled.
                return new PlayPurchaseOutcome(PlayPurchaseOutcomeKind.Cancelled, row.Id);
        }
    }

    private static async Task<PlayPurchaseOutcome> GrantedAnswerAsync(CatalogDb db, PlayPurchase row, CancellationToken cancellation)
    {
        DateTimeOffset? expiresAt = null;
        if (row.LotId is { } lotId)
            expiresAt = await db.CreditLots.AsNoTracking().Where(lot => lot.Id == lotId)
                .Select(lot => (DateTimeOffset?)lot.ExpiresAt).SingleOrDefaultAsync(cancellation);
        return new PlayPurchaseOutcome(PlayPurchaseOutcomeKind.Granted, row.Id, row.ProductId,
            row.CreditsGrantedMicro ?? 0, expiresAt);
    }

    private async Task<PlayPurchaseOutcome> VerifyAndDecideAsync(CatalogDb db, PlayPurchase row, string token,
        byte[] tokenKey, Guid? submitterId, PlayBillingActive active, CancellationToken cancellation)
    {
        // BL-38: keep the ciphertext while Google still has to be called (it may have been deleted earlier).
        row.TokenCiphertext ??= PlayBillingKeys.Encrypt(tokenKey, row.TokenHash, token);
        var now = db.Now();
        if (monitor.IsPaused(now))
            return await VerifyFailedAsync(db, row, now, cancellation);

        var answer = await CallGoogleAsync(c => google.GetProductPurchaseAsync(PackageName, token, c), cancellation);
        now = db.Now();
        RecordGoogle(row, answer.HttpStatus, now);
        row.Attempts += 1;
        if (answer.HttpStatus is 404 or 410)
            return await RejectAsync(db, row, PlayRejectReasons.InvalidToken, null, cancellation);
        if (!answer.IsSuccess)
            return await VerifyFailedAsync(db, row, now, cancellation);
        if (answer.Body is not { } body || PlayPurchaseView.Parse(body) is not { } view)
            return await RejectAsync(db, row, PlayRejectReasons.InvalidToken, null, cancellation);

        row.OrderId = view.OrderId ?? row.OrderId;
        row.RegionCode = view.RegionCode ?? row.RegionCode;
        row.IsTestPurchase = view.IsTestPurchase;
        row.PurchaseCompletedAt = view.PurchaseCompletedAt ?? row.PurchaseCompletedAt;
        if (view.LineItems is [{ ProductId: { } lineProduct } line] && PlayPurchaseRules.IsValidProductId(lineProduct))
        {
            row.ProductId = lineProduct;
            row.Quantity = line.Quantity;
        }

        Guid? refOwner = null;
        if (view.ObfuscatedAccountId is { } reference)
            refOwner = await db.PlayAccountRefs.AsNoTracking().Where(r => r.Reference == reference)
                .Select(r => (Guid?)r.UserId).SingleOrDefaultAsync(cancellation);
        // The account a non-granted row belongs to, for the pending list and admin (BL-07, BL-56).
        var claimedBy = view.ObfuscatedAccountId is null ? submitterId : refOwner;
        var decision = PlayPurchaseDecision.Decide(view, submitterId, refOwner, active.KnownProductIds);
        switch (decision)
        {
            case PlayDecision.Pending:
                row.State = PlayPurchaseStates.Pending;
                row.UserId = claimedBy;
                row.NextAttemptAt = PlayRetrySchedule.Next(PlayRetryKind.Pending, row.Attempts, row.FirstSeenAt, now);
                if (row.NextAttemptAt is null)
                    Abandon(row);
                await SaveAndLogAsync(db, row, answer.HttpStatus, cancellation);
                return row.State == PlayPurchaseStates.Pending
                    ? new PlayPurchaseOutcome(PlayPurchaseOutcomeKind.Pending, row.Id, row.ProductId)
                    : new PlayPurchaseOutcome(PlayPurchaseOutcomeKind.PlayUnavailable, row.Id);
            case PlayDecision.Cancelled:
                row.State = PlayPurchaseStates.Cancelled;
                row.UserId = claimedBy;
                row.TokenCiphertext = null;
                row.NextAttemptAt = null;
                await SaveAndLogAsync(db, row, answer.HttpStatus, cancellation);
                return new PlayPurchaseOutcome(PlayPurchaseOutcomeKind.Cancelled, row.Id);
            case PlayDecision.Reject reject:
                return await RejectAsync(db, row, reject.Reason,
                    reject.Reason == PlayRejectReasons.NoAccount ? null : claimedBy, cancellation);
            case PlayDecision.Unclaimed:
                // BL-34: never consumed, so Google Play refunds it after 3 days; the ciphertext goes after 3 days.
                row.State = PlayPurchaseStates.Unclaimed;
                row.NextAttemptAt = null;
                await SaveAndLogAsync(db, row, answer.HttpStatus, cancellation);
                return new PlayPurchaseOutcome(PlayPurchaseOutcomeKind.Unclaimed, row.Id);
            case PlayDecision.Grant grant:
                return await GrantAsync(db, row, grant, active, token, cancellation);
            default:
                return await VerifyFailedAsync(db, row, now, cancellation);
        }
    }

    /// <summary>BL-34: one transaction under the account lock; the purchase row is locked and read again inside it,
    /// so a second grant is impossible even across processes.</summary>
    private async Task<PlayPurchaseOutcome> GrantAsync(CatalogDb db, PlayPurchase row, PlayDecision.Grant grant,
        PlayBillingActive active, string token, CancellationToken cancellation)
    {
        if (active.ForGrant(grant.ProductId) is not { } pack)
            return await RejectAsync(db, row, PlayRejectReasons.UnknownProduct, null, cancellation);
        var amountMicro = checked(pack.Credits * CreditsUnits.MicroPerCredit * grant.Quantity);
        await db.SaveChangesAsync(cancellation);

        await ledger.RunWithAccountLockAsync(db, grant.AccountId, async (account, now) =>
        {
            if (db.Database.IsNpgsql())
                await db.Database.ExecuteSqlInterpolatedAsync(
                    $"SELECT 1 FROM credits.play_purchases WHERE \"Id\" = {row.Id} FOR UPDATE", cancellation);
            await db.Entry(row).ReloadAsync(cancellation);
            if (row.State is PlayPurchaseStates.Granted or PlayPurchaseStates.Voided)
                return false;
            var (lot, _) = await CreditsLedger.GrantCreditsInTxAsync(db, account, now, amountMicro, pack.ValidityDays,
                source: "play", sourceId: row.Id.ToString("D"), operatorEmail: null, reason: null, ledgerKind: "grant",
                cancellation: cancellation);
            row.State = PlayPurchaseStates.Granted;
            row.RejectReason = null;
            row.UserId = grant.AccountId;
            row.ProductId = grant.ProductId;
            row.Quantity = grant.Quantity;
            row.CreditsGrantedMicro = amountMicro;
            row.LotId = lot.Id;
            row.GrantedAt = now;
            row.Attempts = 0;
            row.NextAttemptAt = now + FirstRetryDelay;
            return true;
        }, cancellation);
        logger.LogInformation("Play purchase {PurchaseId} is {State} for product {ProductId}.", row.Id, row.State, row.ProductId);

        if (row.State != PlayPurchaseStates.Granted)
            return new PlayPurchaseOutcome(PlayPurchaseOutcomeKind.Cancelled, row.Id);
        // BL-35: never before the grant committed; a failure leaves the row for the retry job.
        await TryConsumeAsync(db, row, token, cancellation);
        if (row.UserId != grant.AccountId || grant.OtherAccount)
            return new PlayPurchaseOutcome(PlayPurchaseOutcomeKind.OtherAccount, row.Id);
        return await GrantedAnswerAsync(db, row, cancellation);
    }

    /// <summary>BL-35: consume after the grant; success (or "already consumed") deletes the ciphertext and reads
    /// the price (BL-36).</summary>
    internal async Task TryConsumeAsync(CatalogDb db, PlayPurchase row, string token, CancellationToken cancellation)
    {
        if (row.State != PlayPurchaseStates.Granted || row.ConsumedAt is not null)
            return;
        var now = db.Now();
        if (monitor.IsPaused(now))
        {
            row.NextAttemptAt ??= now + FirstRetryDelay;
            await db.SaveChangesAsync(cancellation);
            return;
        }
        var answer = await CallGoogleAsync(c => google.ConsumeAsync(PackageName, row.ProductId, token, c), cancellation);
        now = db.Now();
        RecordGoogle(row, answer.HttpStatus, now);
        if (PlayGoogleAnswers.IsConsumed(answer.HttpStatus, answer.Body))
        {
            row.ConsumedAt = now;
            row.TokenCiphertext = null;
            row.Attempts = 0;
            row.NextAttemptAt = null;
            await SaveAndLogAsync(db, row, answer.HttpStatus, cancellation);
            await TryReadPriceAsync(db, row, cancellation);
            return;
        }
        row.Attempts += 1;
        row.NextAttemptAt = PlayRetrySchedule.Next(PlayRetryKind.Consume, row.Attempts, row.GrantedAt ?? now, now);
        await SaveAndLogAsync(db, row, answer.HttpStatus, cancellation);
    }

    /// <summary>BL-36: <c>orders.get</c> once; a failure is retried daily for up to 7 days.</summary>
    internal async Task TryReadPriceAsync(CatalogDb db, PlayPurchase row, CancellationToken cancellation)
    {
        if (row.OrderId is not { } orderId || row.PriceAmount is not null || row.ConsumedAt is not { } consumedAt)
        {
            if (row.ConsumedAt is not null && row.NextAttemptAt is not null)
            {
                row.NextAttemptAt = null;
                await db.SaveChangesAsync(cancellation);
            }
            return;
        }
        var now = db.Now();
        PlayGoogleAnswer answer;
        if (monitor.IsPaused(now))
            answer = new PlayGoogleAnswer(0, null);
        else
        {
            answer = await CallGoogleAsync(c => google.GetOrderAsync(PackageName, orderId, c), cancellation);
            now = db.Now();
            RecordGoogle(row, answer.HttpStatus, now);
        }
        if (answer.IsSuccess && answer.Body is { } body && PlayGoogleAnswers.OrderTotal(body) is { } total)
        {
            row.PriceAmount = total.Amount;
            row.Currency = total.Currency;
            row.Attempts = 0;
            row.NextAttemptAt = null;
        }
        else
        {
            row.Attempts += 1;
            row.NextAttemptAt = PlayRetrySchedule.Next(PlayRetryKind.Price, row.Attempts, consumedAt, now);
        }
        await db.SaveChangesAsync(cancellation);
    }

    /// <summary>BL-42: a canceled notification for a granted (or voided) row asks Google again, and a purchase Google
    /// now reports <c>CANCELLED</c> is voided (BL-45). Anything else is processed as usual. False when Google could
    /// not be reached, so the notification is tried again later.</summary>
    internal async Task<bool> HandleCanceledNotificationAsync(CatalogDb db, string token, string sku, CancellationToken cancellation)
    {
        var tokenHash = PlayBillingKeys.TokenHash(token);
        var row = await db.PlayPurchases.SingleOrDefaultAsync(p => p.TokenHash == tokenHash, cancellation);
        if (row is null || row.State is not (PlayPurchaseStates.Granted or PlayPurchaseStates.Voided))
        {
            await ProcessAsync(db, token, sku, null, cancellation);
            return true;
        }
        if (row.State == PlayPurchaseStates.Voided)
            return true;
        var now = db.Now();
        if (monitor.IsPaused(now))
            return false;
        var answer = await CallGoogleAsync(c => google.GetProductPurchaseAsync(PackageName, token, c), cancellation);
        now = db.Now();
        RecordGoogle(row, answer.HttpStatus, now);
        await db.SaveChangesAsync(cancellation);
        if (!answer.IsSuccess)
            return false;
        if (answer.Body is { } body && PlayPurchaseView.Parse(body) is { PurchaseState: PlayPurchaseView.CancelledState })
            await VoidAsync(db, row, now, null, null, null, cancellation);
        return true;
    }

    /// <summary>BL-45: voids a purchase once. A granted purchase loses its lot's unused credits and spent credits
    /// become debt; a purchase that was never granted only records the void; a second void does nothing.</summary>
    internal async Task<bool> VoidAsync(CatalogDb db, PlayPurchase row, DateTimeOffset? voidedAt, int? source, int? reason,
        int? voidedQuantity, CancellationToken cancellation)
    {
        using var held = await locks.AcquireAsync(row.TokenHash, cancellation);
        await db.Entry(row).ReloadAsync(cancellation);
        if (row.VoidedAt is not null)
            return false;
        var at = voidedAt ?? db.Now();
        if (row.State != PlayPurchaseStates.Granted || row.UserId is not { } userId || row.LotId is not { } lotId)
        {
            RecordVoid(row, at, source, reason, voidedQuantity);
            if (row.State is not (PlayPurchaseStates.Cancelled or PlayPurchaseStates.Rejected))
            {
                row.State = PlayPurchaseStates.Voided;
                row.TokenCiphertext = null;
                row.NextAttemptAt = row.ConsumedAt is not null && row.PriceAmount is null && row.OrderId is not null
                    ? row.NextAttemptAt : null;
            }
            await SaveAndLogAsync(db, row, row.LastGoogleStatus, cancellation);
            return true;
        }

        var applied = await ledger.RunWithAccountLockAsync(db, userId, async (account, now) =>
        {
            if (db.Database.IsNpgsql())
                await db.Database.ExecuteSqlInterpolatedAsync(
                    $"SELECT 1 FROM credits.play_purchases WHERE \"Id\" = {row.Id} FOR UPDATE", cancellation);
            await db.Entry(row).ReloadAsync(cancellation);
            if (row.VoidedAt is not null)
                return false;
            var (clawback, debt) = await CreditsLedger.ClawBackPlayLotInTxAsync(db, account, now, lotId,
                Math.Max(1, row.Quantity), voidedQuantity, row.Id.ToString("D"), cancellation);
            RecordVoid(row, at, source, reason, voidedQuantity);
            row.ClawedBackMicro = clawback;
            row.DebtAddedMicro = debt;
            row.State = PlayPurchaseStates.Voided;
            row.TokenCiphertext = null;
            // A voided purchase is never consumed; a missing price may still be read (BL-36).
            row.NextAttemptAt = row.ConsumedAt is not null && row.PriceAmount is null && row.OrderId is not null
                ? row.NextAttemptAt : null;
            return true;
        }, cancellation);
        logger.LogInformation("Play purchase {PurchaseId} is {State} for product {ProductId}.", row.Id, row.State, row.ProductId);
        return applied;
    }

    private static void RecordVoid(PlayPurchase row, DateTimeOffset at, int? source, int? reason, int? voidedQuantity)
    {
        row.VoidedAt = at;
        row.VoidedSource = source;
        row.VoidedReason = reason;
        row.VoidedQuantity = voidedQuantity;
    }

    private async Task<PlayPurchaseOutcome> RejectAsync(CatalogDb db, PlayPurchase row, string reason, Guid? claimedBy,
        CancellationToken cancellation)
    {
        row.State = PlayPurchaseStates.Rejected;
        row.RejectReason = reason;
        row.UserId = claimedBy;
        row.TokenCiphertext = null;
        row.NextAttemptAt = null;
        await SaveAndLogAsync(db, row, row.LastGoogleStatus, cancellation);
        return new PlayPurchaseOutcome(PlayPurchaseOutcomeKind.Rejected, row.Id, Reason: reason);
    }

    /// <summary>BL-32: the row is left <c>verify_failed</c> with a retry and the ciphertext kept, or <c>abandoned</c>
    /// once the 3-day window has passed (BL-38: the ciphertext goes in the same write).</summary>
    private async Task<PlayPurchaseOutcome> VerifyFailedAsync(CatalogDb db, PlayPurchase row, DateTimeOffset now,
        CancellationToken cancellation)
    {
        row.State = PlayPurchaseStates.VerifyFailed;
        row.NextAttemptAt = PlayRetrySchedule.Next(PlayRetryKind.Verify, Math.Max(1, row.Attempts), row.FirstSeenAt, now);
        if (row.NextAttemptAt is null)
            Abandon(row);
        await SaveAndLogAsync(db, row, row.LastGoogleStatus, cancellation);
        return new PlayPurchaseOutcome(PlayPurchaseOutcomeKind.PlayUnavailable, row.Id);
    }

    /// <summary>BL-38, BL-51: an abandoned row is never called again unless the app or a notification sends the
    /// token, and both carry it, so the ciphertext is dropped with the state change.</summary>
    private static void Abandon(PlayPurchase row)
    {
        row.State = PlayPurchaseStates.Abandoned;
        row.NextAttemptAt = null;
        row.TokenCiphertext = null;
    }

    private void RecordGoogle(PlayPurchase row, int status, DateTimeOffset at)
    {
        row.LastGoogleStatus = status;
        row.LastGoogleAt = at;
        monitor.Record(status, at);
    }

    private async Task SaveAndLogAsync(CatalogDb db, PlayPurchase row, int? googleStatus, CancellationToken cancellation)
    {
        await db.SaveChangesAsync(cancellation);
        logger.LogInformation("Play purchase {PurchaseId} is {State} for product {ProductId} (Google HTTP {GoogleStatus}).",
            row.Id, row.State, row.ProductId, googleStatus);
    }

    /// <summary>One Google call with a 10-second timeout; no answer, a timeout or a connection failure is status 0.</summary>
    internal static async Task<PlayGoogleAnswer> CallGoogleAsync(
        Func<CancellationToken, Task<PlayGoogleAnswer>> call, CancellationToken cancellation)
    {
        using var timeout = CancellationTokenSource.CreateLinkedTokenSource(cancellation);
        timeout.CancelAfter(GoogleTimeout);
        try
        {
            return await call(timeout.Token);
        }
        catch (Exception) when (!cancellation.IsCancellationRequested)
        {
            return new PlayGoogleAnswer(0, null);
        }
    }
}
