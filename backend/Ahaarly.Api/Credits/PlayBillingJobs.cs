using System.Globalization;
using Ahaarly.Api.Catalog;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Credits;

/// <summary>BL-44: what one voided poll did.</summary>
internal sealed record PlayVoidedPollResult(bool Succeeded, int Entries, string? Error);

/// <summary>BL-42: wakes the notification worker as soon as a notification is queued.</summary>
internal sealed class PlayBillingSignal
{
    private readonly SemaphoreSlim _signal = new(0, 1);

    internal void Notify()
    {
        try
        {
            if (_signal.CurrentCount == 0)
                _signal.Release();
        }
        catch (SemaphoreFullException)
        {
            // Already signalled.
        }
    }

    internal Task<bool> WaitAsync(TimeSpan timeout, CancellationToken cancellation) => _signal.WaitAsync(timeout, cancellation);
}

/// <summary>BL-42..BL-44, BL-53: the notification queue, the retry job, the daily voided poll and retention.</summary>
internal sealed class PlayBillingJobs(
    PlayBillingServiceConfig config,
    PlayPurchaseProcessor processor,
    IPlayDeveloperApi google,
    PlayBillingMonitor monitor,
    ILogger<PlayBillingJobs> logger)
{
    internal const int EventBatch = 50;
    internal const int RetryBatch = 100;
    internal const int MaxPollPages = 100;
    /// <summary>BL-42: while the service is not configured, queued notifications are tried again every 10 minutes.</summary>
    internal static readonly TimeSpan EventRetry = TimeSpan.FromMinutes(10);
    /// <summary>BL-44: Google lists voided purchases only for the past 30 days; stay just inside that.</summary>
    internal static readonly TimeSpan PollFloor = TimeSpan.FromDays(30) - TimeSpan.FromMinutes(5);
    internal static readonly TimeSpan PollOverlap = TimeSpan.FromDays(2);

    /// <summary>BL-42: processes queued notifications that are due, oldest first.</summary>
    internal async Task<int> ProcessDueEventsAsync(CatalogDb db, CancellationToken cancellation)
    {
        var now = db.Now();
        var due = (await db.PlayEvents.AsNoTracking().Where(row => row.ProcessedAt == null)
                .Select(row => new { row.Id, row.ReceivedAt, row.NextAttemptAt }).ToListAsync(cancellation))
            .Where(row => row.NextAttemptAt is null || row.NextAttemptAt <= now)
            .OrderBy(row => row.ReceivedAt).ThenBy(row => row.Id)
            .Take(EventBatch).Select(row => row.Id).ToList();
        var processed = 0;
        foreach (var id in due)
        {
            try
            {
                var row = await db.PlayEvents.SingleOrDefaultAsync(e => e.Id == id && e.ProcessedAt == null, cancellation);
                if (row is not null && await ProcessEventAsync(db, row, cancellation))
                    processed++;
            }
            catch (OperationCanceledException) when (cancellation.IsCancellationRequested)
            {
                throw;
            }
            catch (Exception error)
            {
                // The notification stays queued; only the error type is logged (BL-39).
                logger.LogWarning("A Play notification could not be processed ({ErrorType}).", error.GetType().Name);
                db.ChangeTracker.Clear();
                var again = await db.PlayEvents.SingleOrDefaultAsync(e => e.Id == id, cancellation);
                if (again is not null)
                {
                    again.Attempts += 1;
                    again.NextAttemptAt = db.Now() + EventRetry;
                    await db.SaveChangesAsync(cancellation);
                }
            }
        }
        return processed;
    }

    private async Task<bool> ProcessEventAsync(CatalogDb db, PlayEvent row, CancellationToken cancellation)
    {
        var now = db.Now();
        if (row.Kind is not (PlayEventKinds.OneTime or PlayEventKinds.Voided))
        {
            row.ProcessedAt = now;
            await db.SaveChangesAsync(cancellation);
            return true;
        }
        if (!config.Status.Configured || config.TokenKey is not { } tokenKey)
        {
            row.Attempts += 1;
            row.NextAttemptAt = now + EventRetry;
            await db.SaveChangesAsync(cancellation);
            return false;
        }
        var token = row.TokenHash is { } hash ? PlayBillingKeys.Decrypt(tokenKey, hash, row.TokenCiphertext) : null;
        if (token is null)
        {
            row.Detail = "token_unreadable";
            row.TokenCiphertext = null;
            row.ProcessedAt = now;
            await db.SaveChangesAsync(cancellation);
            return true;
        }

        if (row.Kind == PlayEventKinds.OneTime)
        {
            var done = true;
            if (row.NotificationType == 2)
                done = await processor.HandleCanceledNotificationAsync(db, token, row.ProductId ?? "unknown", cancellation);
            else
                await processor.ProcessAsync(db, token, row.ProductId ?? "unknown", null, cancellation);
            if (!done)
            {
                row.Attempts += 1;
                row.NextAttemptAt = db.Now() + EventRetry;
                await db.SaveChangesAsync(cancellation);
                return false;
            }
        }
        else if (row.RefundType == 2)
        {
            // A quantity-based partial refund names no quantity here; it is shown in admin for the operator
            // (spec question in the build report) instead of taking back the whole pack.
            row.Detail = "partial_refund";
        }
        else
        {
            await VoidMatchingAsync(db, token, row.OrderId, row.ReceivedAt, null, null, null, cancellation);
        }
        row.TokenCiphertext = null;
        row.ProcessedAt = db.Now();
        await db.SaveChangesAsync(cancellation);
        return true;
    }

    /// <summary>BL-44, BL-45: matches a void by token hash, else by order id, and voids it; an unmatched void is
    /// recorded once for admin.</summary>
    internal async Task VoidMatchingAsync(CatalogDb db, string token, string? orderId, DateTimeOffset? voidedAt,
        int? source, int? reason, int? voidedQuantity, CancellationToken cancellation)
    {
        var tokenHash = PlayBillingKeys.TokenHash(token);
        var row = await db.PlayPurchases.SingleOrDefaultAsync(p => p.TokenHash == tokenHash, cancellation);
        if (row is null && orderId is not null)
            row = (await db.PlayPurchases.Where(p => p.OrderId == orderId).ToListAsync(cancellation))
                .OrderBy(p => p.FirstSeenAt).FirstOrDefault();
        if (row is not null)
        {
            await processor.VoidAsync(db, row, voidedAt, source, reason, voidedQuantity, cancellation);
            return;
        }
        var key = "void_unmatched:" + tokenHash;
        if (await db.PlayEvents.AnyAsync(e => e.MessageId == key, cancellation))
            return;
        var now = db.Now();
        db.PlayEvents.Add(new PlayEvent
        {
            MessageId = key,
            Kind = PlayEventKinds.VoidUnmatched,
            TokenHash = tokenHash,
            OrderId = orderId,
            Detail = $"source {Show(source)} reason {Show(reason)}",
            ReceivedAt = voidedAt ?? now,
            ProcessedAt = now,
        });
        await db.SaveChangesAsync(cancellation);
    }

    private static string Show(int? value) => value?.ToString(CultureInfo.InvariantCulture) ?? "-";

    /// <summary>BL-43: every 10 minutes, the purchases whose next attempt is due.</summary>
    internal async Task<int> RunRetryJobAsync(CatalogDb db, CancellationToken cancellation)
    {
        if (!config.Status.Configured || config.TokenKey is not { } tokenKey)
            return 0;
        var now = db.Now();
        var due = (await db.PlayPurchases.AsNoTracking().Where(p => p.NextAttemptAt != null)
                .Select(p => new { p.Id, p.NextAttemptAt }).ToListAsync(cancellation))
            .Where(p => p.NextAttemptAt <= now)
            .OrderBy(p => p.NextAttemptAt).ThenBy(p => p.Id)
            .Take(RetryBatch).Select(p => p.Id).ToList();
        var handled = 0;
        foreach (var id in due)
        {
            if (monitor.IsPaused(db.Now()))
                break;
            try
            {
                var row = await db.PlayPurchases.SingleOrDefaultAsync(p => p.Id == id, cancellation);
                if (row is null || row.NextAttemptAt is null)
                    continue;
                await RetryOneAsync(db, row, tokenKey, cancellation);
                handled++;
            }
            catch (OperationCanceledException) when (cancellation.IsCancellationRequested)
            {
                throw;
            }
            catch (Exception error)
            {
                logger.LogWarning("Play purchase {PurchaseId} retry failed ({ErrorType}).", id, error.GetType().Name);
                db.ChangeTracker.Clear();
            }
        }
        return handled;
    }

    private async Task RetryOneAsync(CatalogDb db, PlayPurchase row, byte[] tokenKey, CancellationToken cancellation)
    {
        switch (row.State)
        {
            case PlayPurchaseStates.Received or PlayPurchaseStates.VerifyFailed or PlayPurchaseStates.Pending:
            case PlayPurchaseStates.Granted when row.ConsumedAt is null:
                var token = PlayBillingKeys.Decrypt(tokenKey, row.TokenHash, row.TokenCiphertext);
                if (token is null)
                {
                    row.NextAttemptAt = null;
                    await db.SaveChangesAsync(cancellation);
                    return;
                }
                if (row.State == PlayPurchaseStates.Granted)
                    await processor.TryConsumeAsync(db, row, token, cancellation);
                else
                    await processor.ProcessAsync(db, token, row.ProductId, null, cancellation);
                return;
            case PlayPurchaseStates.Granted or PlayPurchaseStates.Voided when row.ConsumedAt is not null:
                await processor.TryReadPriceAsync(db, row, cancellation);
                return;
            default:
                row.NextAttemptAt = null;
                await db.SaveChangesAsync(cancellation);
                return;
        }
    }

    /// <summary>BL-44: lists voided one-time purchases since the end of the last successful poll minus 2 days (never
    /// earlier than 30 days ago), follows every page, voids each match, and saves the end time only when every page
    /// succeeded.</summary>
    internal async Task<PlayVoidedPollResult> RunVoidedPollAsync(CatalogDb db, CancellationToken cancellation)
    {
        var end = db.Now();
        if (!config.Status.Configured)
            return await RecordPollFailureAsync(db, end, 0, "not_configured", cancellation);
        if (monitor.IsPaused(end))
            return await RecordPollFailureAsync(db, end, 0, "google_paused", cancellation);
        var lastEnds = await db.PlayEvents.AsNoTracking().Where(e => e.Kind == PlayEventKinds.VoidedPoll)
            .Select(e => e.ReceivedAt).ToListAsync(cancellation);
        var floor = end - PollFloor;
        var start = lastEnds.Count > 0 ? lastEnds.Max() - PollOverlap : floor;
        if (start < floor)
            start = floor;

        string? pageToken = null;
        var entries = 0;
        var pages = 0;
        do
        {
            var answer = await PlayPurchaseProcessor.CallGoogleAsync(c => google.ListVoidedAsync(PlayPurchaseRules.PackageName,
                start.ToUnixTimeMilliseconds(), end.ToUnixTimeMilliseconds(), pageToken, c), cancellation);
            monitor.Record(answer.HttpStatus, db.Now());
            if (!answer.IsSuccess || answer.Body is not { } body)
                return await RecordPollFailureAsync(db, end, entries,
                    "http_" + answer.HttpStatus.ToString(CultureInfo.InvariantCulture), cancellation);
            var (list, next) = PlayGoogleAnswers.VoidedPage(body);
            foreach (var entry in list)
            {
                entries++;
                await VoidMatchingAsync(db, entry.Token, entry.OrderId, entry.VoidedAt, entry.VoidedSource,
                    entry.VoidedReason, entry.VoidedQuantity, cancellation);
            }
            pageToken = next;
            pages++;
        } while (pageToken is not null && pages < MaxPollPages);
        if (pageToken is not null)
            return await RecordPollFailureAsync(db, end, entries, "too_many_pages", cancellation);

        db.PlayEvents.Add(new PlayEvent
        {
            MessageId = "voided_poll:" + end.UtcTicks.ToString(CultureInfo.InvariantCulture),
            Kind = PlayEventKinds.VoidedPoll,
            Detail = entries.ToString(CultureInfo.InvariantCulture),
            ReceivedAt = end,
            ProcessedAt = db.Now(),
        });
        await db.SaveChangesAsync(cancellation);
        logger.LogInformation("Play voided purchases poll finished with {Entries} entries.", entries);
        return new PlayVoidedPollResult(true, entries, null);
    }

    private async Task<PlayVoidedPollResult> RecordPollFailureAsync(CatalogDb db, DateTimeOffset end, int entries,
        string error, CancellationToken cancellation)
    {
        db.PlayEvents.Add(new PlayEvent
        {
            MessageId = "voided_poll_failed:" + end.UtcTicks.ToString(CultureInfo.InvariantCulture),
            Kind = PlayEventKinds.VoidedPollFailed,
            Detail = error,
            ReceivedAt = end,
            ProcessedAt = db.Now(),
        });
        await db.SaveChangesAsync(cancellation);
        logger.LogWarning("Play voided purchases poll failed ({Error}).", error);
        return new PlayVoidedPollResult(false, entries, error);
    }

    /// <summary>BL-38, BL-53: notification rows after 30 days, the token of an unclaimed purchase after 3 days, and
    /// purchase rows with their play lots' ledger entries 8 years after the end of their financial year.</summary>
    internal static async Task PurgeAsync(CatalogDb db, DateTimeOffset now, CancellationToken cancellation)
    {
        var eventCutoff = now - PlayRetention.EventsKeep;
        await db.PlayEvents.Where(e => e.ReceivedAt < eventCutoff).ExecuteDeleteAsync(cancellation);

        var unclaimedCutoff = now - PlayRetention.UnclaimedTokenKeep;
        var unclaimed = await db.PlayPurchases
            .Where(p => p.State == PlayPurchaseStates.Unclaimed && p.TokenCiphertext != null && p.FirstSeenAt < unclaimedCutoff)
            .ToListAsync(cancellation);
        foreach (var row in unclaimed)
            row.TokenCiphertext = null;
        await db.SaveChangesAsync(cancellation);

        var cutoff = PlayRetention.PurgeCutoff(now);
        var expired = await db.PlayPurchases.Where(p => p.FirstSeenAt < cutoff).ToListAsync(cancellation);
        foreach (var row in expired)
        {
            if (row.LotId is { } lotId)
                await db.CreditLedgerEntries.Where(entry => entry.LotId == lotId).ExecuteDeleteAsync(cancellation);
            db.PlayPurchases.Remove(row);
        }
        await db.SaveChangesAsync(cancellation);
    }
}

/// <summary>BL-42..BL-44, BL-53: processes notifications within seconds, runs the retry job every 10 minutes, the
/// voided poll daily at 04:30 IST and retention daily. Never logs a token, a hash or an exception message.</summary>
internal sealed class PlayBillingWorker(
    IServiceScopeFactory scopes,
    PlayBillingJobs jobs,
    PlayBillingServiceConfig config,
    PlayBillingSignal signal,
    TimeProvider time,
    ILogger<PlayBillingWorker> logger) : BackgroundService
{
    internal static readonly TimeSpan PollTimeIst = new(4, 30, 0);
    internal static readonly TimeSpan RetryEvery = TimeSpan.FromMinutes(10);

    protected override async Task ExecuteAsync(CancellationToken stoppingToken)
    {
        await Task.Yield();
        var lastRetry = DateTimeOffset.MinValue;
        DateOnly? lastPollDay = null;
        DateOnly? lastPurgeDay = null;
        while (!stoppingToken.IsCancellationRequested)
        {
            try
            {
                await signal.WaitAsync(TimeSpan.FromSeconds(10), stoppingToken);
                using var scope = scopes.CreateScope();
                var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
                await jobs.ProcessDueEventsAsync(db, stoppingToken);

                var now = time.GetUtcNow();
                if (now - lastRetry >= RetryEvery)
                {
                    lastRetry = now;
                    await jobs.RunRetryJobAsync(db, stoppingToken);
                }
                var istNow = now.ToOffset(CreditsUnits.IstOffset);
                var today = DateOnly.FromDateTime(istNow.DateTime);
                if (istNow.TimeOfDay >= PollTimeIst && lastPollDay != today && config.Status.Configured)
                {
                    lastPollDay = today;
                    await jobs.RunVoidedPollAsync(db, stoppingToken);
                }
                if (lastPurgeDay != today)
                {
                    lastPurgeDay = today;
                    await PlayBillingJobs.PurgeAsync(db, now, stoppingToken);
                }
            }
            catch (OperationCanceledException) when (stoppingToken.IsCancellationRequested)
            {
                return;
            }
            catch (Exception error)
            {
                logger.LogWarning("Play Billing background work failed ({ErrorType}).", error.GetType().Name);
            }
        }
    }
}
