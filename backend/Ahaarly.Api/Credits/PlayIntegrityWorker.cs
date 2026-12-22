using System.Diagnostics;
using System.Net.Http.Headers;
using System.Net.Http.Json;
using System.Text.Json;
using System.Threading.Channels;
using Ahaarly.Api.Catalog;
using Google.Apis.Auth.OAuth2;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Credits;

/// <summary>PI-20: one capture handed from the request path to the decode worker. Its
/// <see cref="object.ToString"/> never prints the integrity token or the bound value, which for
/// <c>play_purchase</c> is the purchase token (BL-61).</summary>
internal sealed record PlayIntegrityCaptureItem(
    Guid UserId,
    IntegrityAction Action,
    IntegrityHeaderResult Header,
    string? RequestIdCandidate,
    DateTimeOffset ReceivedAt)
{
    public override string ToString() => $"PlayIntegrityCaptureItem({IntegrityActions.Wire(Action)})";
}

/// <summary>PI-22: the bounded in-process queue (capacity 1,000, Default). A full queue drops the item
/// and counts it; nothing else happens.</summary>
internal sealed class PlayIntegrityQueue
{
    internal const int Capacity = 1_000;
    private readonly Channel<PlayIntegrityCaptureItem> _channel = Channel.CreateBounded<PlayIntegrityCaptureItem>(
        new BoundedChannelOptions(Capacity)
        {
            FullMode = BoundedChannelFullMode.Wait,
            SingleReader = false,
            SingleWriter = false,
        });
    private long _dropped;

    /// <summary>Items dropped because the queue was full, since the API started (PI-30).</summary>
    internal long Dropped => Interlocked.Read(ref _dropped);

    internal ChannelReader<PlayIntegrityCaptureItem> Reader => _channel.Reader;

    internal bool TryEnqueue(PlayIntegrityCaptureItem item)
    {
        if (_channel.Writer.TryWrite(item))
            return true;
        Interlocked.Increment(ref _dropped);
        return false;
    }
}

/// <summary>PI-20: headers read on the request path; the item is queued once the request id is known.</summary>
internal sealed class PendingIntegrityCapture(
    PlayIntegrityQueue queue, Guid userId, IntegrityAction action, IntegrityHeaderResult header, DateTimeOffset receivedAt)
{
    private int _submitted;

    /// <summary>Queues the capture once; later calls do nothing. Never waits.</summary>
    internal void Submit(string? requestIdCandidate)
    {
        if (Interlocked.Exchange(ref _submitted, 1) != 0)
            return;
        queue.TryEnqueue(new PlayIntegrityCaptureItem(userId, action, header, requestIdCandidate, receivedAt));
    }
}

/// <summary>PI-20: capture on the request path. Adds no database or network call; with the mode
/// <c>off</c> the headers are ignored.</summary>
internal sealed class PlayIntegrityCollector(PlayIntegrityQueue queue, PlayIntegritySettingsCache settings, TimeProvider time)
{
    internal PendingIntegrityCapture? Begin(IHeaderDictionary headers, Guid userId, IntegrityAction action)
    {
        if (!settings.CaptureEnabled)
            return null;
        var now = time.GetUtcNow();
        now = now.AddTicks(-(now.Ticks % 10));
        return new PendingIntegrityCapture(queue, userId, action, PlayIntegrityCapture.Read(headers), now);
    }

    internal void Capture(IHeaderDictionary headers, Guid userId, IntegrityAction action, string? requestIdCandidate) =>
        Begin(headers, userId, action)?.Submit(requestIdCandidate);
}

/// <summary>PI-22, PI-30: in-process decode state shown in admin.</summary>
internal sealed class PlayIntegrityMonitor
{
    private readonly Lock _gate = new();
    private DateTimeOffset? _lastSuccessAt;
    private int? _lastErrorStatus;
    private DateTimeOffset? _lastErrorAt;
    private DateTimeOffset? _pausedUntil;

    internal (DateTimeOffset? LastSuccessAt, int? LastErrorStatus, DateTimeOffset? LastErrorAt, DateTimeOffset? PausedUntil) Snapshot
    {
        get
        {
            lock (_gate)
                return (_lastSuccessAt, _lastErrorStatus, _lastErrorAt, _pausedUntil);
        }
    }

    internal bool IsPaused(DateTimeOffset now)
    {
        lock (_gate)
            return _pausedUntil is { } until && now < until;
    }

    internal DateTimeOffset? PausedUntil(DateTimeOffset now)
    {
        lock (_gate)
            return _pausedUntil is { } until && now < until ? until : null;
    }

    internal void RecordSuccess(DateTimeOffset at)
    {
        lock (_gate)
            _lastSuccessAt = at;
    }

    internal void RecordFailure(int status, DateTimeOffset at, DateTimeOffset? pauseUntil)
    {
        lock (_gate)
        {
            _lastErrorStatus = status;
            _lastErrorAt = at;
            if (pauseUntil is { } until)
                _pausedUntil = until;
        }
    }
}

/// <summary>PI-22: Google's answer to one decode. <see cref="Payload"/> is the decoded
/// <c>tokenPayloadExternal</c> on success, else null with Google's HTTP status (0 for none).</summary>
internal sealed record PlayIntegrityDecodeResult(int HttpStatus, JsonElement? Payload);

/// <summary>PI-26: Google's <c>decodeIntegrityToken</c>, behind an interface so tests use a fake and CI
/// never calls Google.</summary>
internal interface IPlayIntegrityDecoder
{
    Task<PlayIntegrityDecodeResult> DecodeAsync(string packageName, string token, CancellationToken cancellation);
}

/// <summary>PI-26: decodes with an access token from Google's official .NET auth library, built from
/// <c>PlayIntegrity:ServiceAccountJson</c> with the <c>playintegrity</c> scope.</summary>
internal sealed class GooglePlayIntegrityDecoder(PlayIntegrityServiceConfig config, IHttpClientFactory clients)
    : IPlayIntegrityDecoder
{
    internal const string Scope = "https://www.googleapis.com/auth/playintegrity";
    internal const string HttpClientName = "play-integrity";
    private const string Endpoint = "https://playintegrity.googleapis.com/v1/";

    public async Task<PlayIntegrityDecodeResult> DecodeAsync(string packageName, string token, CancellationToken cancellation)
    {
        if (config.Credential is not ITokenAccess credential)
            return new PlayIntegrityDecodeResult(0, null);
        string accessToken;
        try
        {
            accessToken = await credential.GetAccessTokenForRequestAsync(cancellationToken: cancellation);
        }
        catch (Exception) when (!cancellation.IsCancellationRequested)
        {
            return new PlayIntegrityDecodeResult(0, null);
        }

        using var request = new HttpRequestMessage(HttpMethod.Post,
            Endpoint + Uri.EscapeDataString(packageName) + ":decodeIntegrityToken")
        {
            Content = JsonContent.Create(new { integrityToken = token }),
        };
        request.Headers.Authorization = new AuthenticationHeaderValue("Bearer", accessToken);
        using var response = await clients.CreateClient(HttpClientName)
            .SendAsync(request, HttpCompletionOption.ResponseHeadersRead, cancellation);
        var status = (int)response.StatusCode;
        if (!response.IsSuccessStatusCode)
            return new PlayIntegrityDecodeResult(status, null);
        try
        {
            await using var body = await response.Content.ReadAsStreamAsync(cancellation);
            using var document = await JsonDocument.ParseAsync(body, cancellationToken: cancellation);
            return document.RootElement.ValueKind == JsonValueKind.Object &&
                   document.RootElement.TryGetProperty("tokenPayloadExternal", out var payload) &&
                   payload.ValueKind == JsonValueKind.Object
                ? new PlayIntegrityDecodeResult(status, payload.Clone())
                : new PlayIntegrityDecodeResult(status, null);
        }
        catch (JsonException)
        {
            return new PlayIntegrityDecodeResult(status, null);
        }
    }
}

/// <summary>PI-22..PI-25: handles one capture item off the request path.</summary>
internal sealed class PlayIntegrityProcessor(
    PlayIntegritySettingsCache settings,
    PlayIntegrityServiceConfig config,
    IPlayIntegrityDecoder decoder,
    PlayIntegrityMonitor monitor,
    TimeProvider time)
{
    internal const string PackageName = "com.piyushdoorwar.ahaarly";
    internal static readonly TimeSpan DecodeTimeout = TimeSpan.FromSeconds(10);
    /// <summary>PI-22 Default: a 401, 403 or 429 from Google pauses decoding this long.</summary>
    internal static readonly TimeSpan PauseAfterGoogleError = TimeSpan.FromMinutes(15);

    /// <summary>Stores one record and returns its outcome, or returns null when the item is discarded
    /// (mode <c>off</c>, or the account no longer exists, PI-25).</summary>
    internal async Task<string?> HandleAsync(CatalogDb db, PlayIntegrityCaptureItem item, CancellationToken cancellation)
    {
        var active = await settings.GetAsync(db, cancellation);
        if (!active.IsLogging)
            return null;
        if (!await db.Users.AsNoTracking().AnyAsync(user => user.Id == item.UserId, cancellation))
            return null;

        var action = IntegrityActions.Wire(item.Action);
        // BL-61: a purchase binds the purchase token; the record keeps its token hash, never a request id.
        var purchase = item.Action == IntegrityAction.PlayPurchase;
        Guid? requestId = !purchase && PlayIntegrityRequestHash.TryParseRequestId(item.RequestIdCandidate, out var parsed)
            ? parsed : null;
        var purchaseTokenHash = purchase && !string.IsNullOrEmpty(item.RequestIdCandidate)
            ? PlayBillingKeys.TokenHash(item.RequestIdCandidate) : null;
        string outcome;
        string? clientError = null, malformedReason = null;
        int? appWait = null, latency = null, googleStatus = null;
        PlayIntegrityVerdictSummary? verdict = null;

        switch (item.Header)
        {
            case IntegrityHeaderResult.ClientError error:
                outcome = PlayIntegrityOutcomes.ClientError;
                clientError = error.Code;
                appWait = error.WaitedMs;
                break;
            case IntegrityHeaderResult.Malformed malformed:
                outcome = PlayIntegrityOutcomes.Malformed;
                malformedReason = malformed.Reason;
                break;
            case IntegrityHeaderResult.Token token:
                appWait = token.WaitedMs;
                var expectedHash = purchase
                    ? PlayIntegrityRequestHash.ComputeForPurchase(item.RequestIdCandidate)
                    : requestId is { } id ? PlayIntegrityRequestHash.Compute(action, id.ToString("D")) : null;
                (outcome, latency, googleStatus, verdict) =
                    await DecideAndDecodeAsync(db, item, expectedHash, token, active, cancellation);
                break;
            default:
                outcome = PlayIntegrityOutcomes.Absent;
                break;
        }

        var row = new PlayIntegrityCheck
        {
            UserId = item.UserId,
            Action = action,
            RequestId = requestId,
            PurchaseTokenHash = purchaseTokenHash,
            ReceivedAt = item.ReceivedAt,
            Outcome = outcome,
            ClientErrorCode = clientError,
            MalformedReason = malformedReason,
            AppWaitMs = appWait,
            DecodeLatencyMs = latency,
            GoogleHttpStatus = googleStatus,
            AppRecognitionVerdict = verdict?.AppRecognitionVerdict,
            AppVersionCode = verdict?.AppVersionCode,
            DeviceRecognitionLabels = verdict is { DeviceLabels.Count: > 0 } ? string.Join(',', verdict.DeviceLabels) : null,
            DeviceActivityLevel = verdict?.DeviceActivityLevel,
            AppLicensingVerdict = verdict?.AppLicensingVerdict,
            TokenAgeMs = verdict?.TokenAgeMs,
            IsTestingResponse = verdict?.IsTestingResponse ?? false,
        };
        db.PlayIntegrityChecks.Add(row);
        try
        {
            await db.SaveChangesAsync(cancellation);
        }
        catch (DbUpdateException)
        {
            // PI-25: the account was deleted while the item waited; nothing is kept.
            db.ChangeTracker.Clear();
            return null;
        }
        return outcome;
    }

    private async Task<(string Outcome, int? Latency, int? Status, PlayIntegrityVerdictSummary? Verdict)> DecideAndDecodeAsync(
        CatalogDb db, PlayIntegrityCaptureItem item, string? expectedHash, IntegrityHeaderResult.Token token,
        PlayIntegritySettingsSnapshot active, CancellationToken cancellation)
    {
        if (expectedHash is null)
            return (PlayIntegrityOutcomes.NoRequestId, null, null, null);
        if (!config.Status.Configured)
            return (PlayIntegrityOutcomes.NotConfigured, null, null, null);
        var now = time.GetUtcNow();
        if (monitor.IsPaused(now))
            return (PlayIntegrityOutcomes.DecodePaused, null, null, null);

        // PI-23: SQL counts of today's (IST) decodes, never loaded rows.
        var dayStart = CreditsUnits.IstDayStart(CreditsUnits.IstDay(now));
        var decoded = PlayIntegrityOutcomes.Decoded;
        var serviceToday = await db.PlayIntegrityChecks.AsNoTracking()
            .CountAsync(row => row.ReceivedAt >= dayStart && decoded.Contains(row.Outcome), cancellation);
        var accountToday = await db.PlayIntegrityChecks.AsNoTracking()
            .CountAsync(row => row.UserId == item.UserId && row.ReceivedAt >= dayStart && decoded.Contains(row.Outcome), cancellation);
        switch (PlayIntegrityBudget.Decide(accountToday, serviceToday, active.PerAccountDailyDecodes, active.ServiceDailyDecodes))
        {
            case PlayIntegrityBudgetDecision.SkipService:
                return (PlayIntegrityOutcomes.BudgetGlobal, null, null, null);
            case PlayIntegrityBudgetDecision.SkipAccount:
                return (PlayIntegrityOutcomes.BudgetAccount, null, null, null);
        }

        // PI-22 step 6: one call, never retried (a second decode returns blanked verdicts).
        var started = Stopwatch.GetTimestamp();
        PlayIntegrityDecodeResult result;
        using (var timeout = CancellationTokenSource.CreateLinkedTokenSource(cancellation))
        {
            timeout.CancelAfter(DecodeTimeout);
            try
            {
                result = await decoder.DecodeAsync(PackageName, token.Value, timeout.Token);
            }
            catch (Exception) when (!cancellation.IsCancellationRequested)
            {
                result = new PlayIntegrityDecodeResult(0, null);
            }
        }
        var latency = (int)Math.Min(int.MaxValue, Stopwatch.GetElapsedTime(started).TotalMilliseconds);
        var answeredAt = time.GetUtcNow();
        if (result is { HttpStatus: >= 200 and < 300, Payload: { } payload })
        {
            monitor.RecordSuccess(answeredAt);
            var summary = PlayIntegrityVerdict.Summarise(payload, PackageName, expectedHash, item.ReceivedAt);
            return (summary.Outcome, latency, null, summary);
        }

        var pause = result.HttpStatus is 401 or 403 or 429 ? answeredAt + PauseAfterGoogleError : (DateTimeOffset?)null;
        monitor.RecordFailure(result.HttpStatus, answeredAt, pause);
        return (PlayIntegrityOutcomes.DecodeFailed, latency, result.HttpStatus, null);
    }
}

/// <summary>PI-24a, PI-25: deletes integrity records by age or with their account.</summary>
internal static class PlayIntegrityRetention
{
    internal static readonly TimeSpan Keep = TimeSpan.FromDays(90);

    internal static Task<int> PurgeExpiredAsync(CatalogDb db, DateTimeOffset now, CancellationToken cancellation)
    {
        var cutoff = now - Keep;
        return db.PlayIntegrityChecks.Where(row => row.ReceivedAt < cutoff).ExecuteDeleteAsync(cancellation);
    }

    /// <summary>PI-25: called inside the account deletion transaction (GA-L3).</summary>
    internal static Task<int> DeleteForAccountInTxAsync(CatalogDb db, Guid userId, CancellationToken cancellation) =>
        db.PlayIntegrityChecks.Where(row => row.UserId == userId).ExecuteDeleteAsync(cancellation);
}

/// <summary>PI-22, PI-24a: at most two decodes at a time, a one-minute settings refresh and a daily
/// retention purge. Never logs a token, a hash or an exception message.</summary>
internal sealed class PlayIntegrityWorker(
    IServiceScopeFactory scopes,
    PlayIntegrityQueue queue,
    PlayIntegrityProcessor processor,
    PlayIntegritySettingsCache settings,
    TimeProvider time,
    ILogger<PlayIntegrityWorker> logger) : BackgroundService
{
    internal const int Concurrency = 2;

    protected override Task ExecuteAsync(CancellationToken stoppingToken) =>
        Task.WhenAll(Enumerable.Range(0, Concurrency).Select(_ => ConsumeAsync(stoppingToken))
            .Append(MaintainAsync(stoppingToken)));

    private async Task ConsumeAsync(CancellationToken stoppingToken)
    {
        await Task.Yield();
        try
        {
            await foreach (var item in queue.Reader.ReadAllAsync(stoppingToken))
            {
                try
                {
                    using var scope = scopes.CreateScope();
                    var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
                    await processor.HandleAsync(db, item, stoppingToken);
                }
                catch (OperationCanceledException) when (stoppingToken.IsCancellationRequested)
                {
                    return;
                }
                catch (Exception error)
                {
                    logger.LogWarning("A Play Integrity check was not stored ({ErrorType}).", error.GetType().Name);
                }
            }
        }
        catch (OperationCanceledException) when (stoppingToken.IsCancellationRequested)
        {
        }
    }

    private async Task MaintainAsync(CancellationToken stoppingToken)
    {
        await Task.Yield();
        var lastPurge = DateTimeOffset.MinValue;
        try
        {
            using var timer = new PeriodicTimer(TimeSpan.FromMinutes(1));
            do
            {
                try
                {
                    using var scope = scopes.CreateScope();
                    var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
                    await settings.GetAsync(db, stoppingToken);
                    var now = time.GetUtcNow();
                    if (now - lastPurge >= TimeSpan.FromDays(1))
                    {
                        await PlayIntegrityRetention.PurgeExpiredAsync(db, now, stoppingToken);
                        lastPurge = now;
                    }
                }
                catch (OperationCanceledException) when (stoppingToken.IsCancellationRequested)
                {
                    return;
                }
                catch (Exception error)
                {
                    logger.LogWarning("Play Integrity maintenance failed ({ErrorType}).", error.GetType().Name);
                }
            } while (await timer.WaitForNextTickAsync(stoppingToken));
        }
        catch (OperationCanceledException) when (stoppingToken.IsCancellationRequested)
        {
        }
    }
}
