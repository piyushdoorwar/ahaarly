using System.Text.Json;
using System.Threading.RateLimiting;
using Ahaarly.Api.Catalog;
using Ahaarly.Api.Identity;
using Microsoft.AspNetCore.Http.Features;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Credits;

internal sealed record PlayPurchaseRequest(string? ProductId, string? PurchaseToken);

/// <summary>BL-30 step 5: at most 30 purchase requests per account per hour, in addition to PB-10.</summary>
internal sealed class PlayPurchaseRateLimit : IDisposable
{
    internal const int PerHour = 30;
    private readonly PartitionedRateLimiter<Guid> _limiter = PartitionedRateLimiter.Create<Guid, Guid>(id =>
        RateLimitPartition.GetFixedWindowLimiter(id, _ => new FixedWindowRateLimiterOptions
        {
            PermitLimit = PerHour,
            Window = TimeSpan.FromHours(1),
            QueueLimit = 0,
            AutoReplenishment = true,
        }));

    internal RateLimitLease Acquire(Guid accountId) => _limiter.AttemptAcquire(accountId);

    public void Dispose() => _limiter.Dispose();
}

/// <summary>BL-30..BL-37 (purchase endpoint) and BL-40..BL-42 (notification endpoint).</summary>
internal static class PlayBillingEndpoints
{
    internal const string RtdnPath = "/api/play/rtdn";
    internal const int MaxPurchaseBodyBytes = 8_192;
    internal const int MaxRtdnBodyBytes = 64 * 1024;
    internal const int MaxJwtLength = 16_384;
    private static readonly JsonSerializerOptions RequestJson = new() { PropertyNameCaseInsensitive = true };
    private static readonly JsonElement JsonNull = JsonDocument.Parse("null").RootElement.Clone();

    internal static void MapPlayBillingNotifications(this WebApplication app) =>
        app.MapPost(RtdnPath, ReceiveNotificationAsync);

    /// <summary>BL-30: <c>POST /api/credits/play/purchases</c>, session-authenticated by the credits group (check 1).
    /// Every check returns before any Google call; the integrity headers never change the answer.</summary>
    internal static async Task<IResult> SubmitPurchaseAsync(
        HttpContext http,
        CatalogDb db,
        PlayBillingServiceConfig config,
        PlayPurchaseProcessor processor,
        PlayPurchaseRateLimit limits,
        PlayIntegrityCollector integrity,
        CancellationToken cancellation)
    {
        http.Response.Headers.CacheControl = "no-store";
        var user = SessionAuthFilter.Require(http).User;
        // Check 2 (BL-61): captured without waiting; bound to the purchase token once it is read.
        var pendingIntegrity = integrity.Begin(http.Request.Headers, user.Id, IntegrityAction.PlayPurchase);
        string? boundToken = null;
        try
        {
            var body = await ReadPurchaseAsync(http, cancellation);
            if (PlayPurchaseRules.IsValidToken(body?.PurchaseToken))
                boundToken = body!.PurchaseToken;

            // Check 3: whatever the selling switch says; a configured service always finishes a paid purchase.
            if (!config.Status.Configured)
            {
                http.Response.Headers.RetryAfter = "3600";
                return Results.Json(new { error = "purchases_unavailable" }, statusCode: StatusCodes.Status503ServiceUnavailable);
            }
            // Check 4.
            if (body is null || !PlayPurchaseRules.IsValidProductId(body.ProductId) || boundToken is null)
                return Results.Json(new { error = "invalid_request" }, statusCode: StatusCodes.Status400BadRequest);
            // Check 5.
            using (var lease = limits.Acquire(user.Id))
            {
                if (!lease.IsAcquired)
                {
                    AccountRateLimit.SetRetryHeaders(http.Response, lease);
                    return Results.Json(new { error = "too_many_requests" }, statusCode: StatusCodes.Status429TooManyRequests);
                }
            }

            var outcome = await processor.ProcessAsync(db, boundToken, body.ProductId!, user.Id, cancellation);
            return Answer(http, outcome);
        }
        finally
        {
            pendingIntegrity?.Submit(boundToken);
        }
    }

    private static async Task<PlayPurchaseRequest?> ReadPurchaseAsync(HttpContext http, CancellationToken cancellation)
    {
        if (!http.Request.HasJsonContentType())
            return null;
        if (http.Features.Get<IHttpMaxRequestBodySizeFeature>() is { IsReadOnly: false } bodyLimit)
            bodyLimit.MaxRequestBodySize = MaxPurchaseBodyBytes;
        try
        {
            return await JsonSerializer.DeserializeAsync<PlayPurchaseRequest>(http.Request.Body, RequestJson, cancellation);
        }
        catch (JsonException)
        {
            return null;
        }
    }

    /// <summary>BL-37.</summary>
    private static IResult Answer(HttpContext http, PlayPurchaseOutcome outcome)
    {
        switch (outcome.Kind)
        {
            case PlayPurchaseOutcomeKind.Granted:
                return Results.Ok(new
                {
                    status = "granted",
                    productId = outcome.ProductId,
                    credits = outcome.CreditsMicro / CreditsUnits.MicroPerCredit,
                    expiresAt = outcome.ExpiresAt,
                });
            case PlayPurchaseOutcomeKind.Pending:
                return Results.Ok(new { status = "pending", productId = outcome.ProductId });
            case PlayPurchaseOutcomeKind.Cancelled:
                return Results.Ok(new { status = "cancelled" });
            case PlayPurchaseOutcomeKind.OtherAccount:
                return Results.Ok(new { status = "other_account" });
            case PlayPurchaseOutcomeKind.Rejected:
                return Results.Ok(new { status = "rejected", reason = outcome.Reason ?? PlayRejectReasons.InvalidToken });
            default:
                // PlayUnavailable (BL-32); Unclaimed cannot happen for an app request.
                http.Response.Headers.RetryAfter = "60";
                return Results.Json(new { error = "play_unavailable" }, statusCode: StatusCodes.Status503ServiceUnavailable);
        }
    }

    /// <summary>BL-07: <c>playBilling</c> for the credits summary: the account reference (created and stored the
    /// first time) and the active packs in table order while <see cref="PlayBillingState.IsOffered"/> is true;
    /// otherwise an explicit JSON <c>null</c>.</summary>
    internal static async Task<JsonElement> SummaryAsync(CatalogDb db, PlayBillingActive active,
        PlayBillingServiceConfig config, UserAccount user, bool aiBlocked, CancellationToken cancellation)
    {
        var status = config.Status;
        var effective = PlayBillingState.Effective(active.Settings.SellMode, status.KeyReadable, status.SecretValid);
        if (!PlayBillingState.IsOffered(effective, user.Email, active.Settings.TesterEmails, aiBlocked) ||
            config.RefKey is not { } refKey)
            return JsonNull;
        var reference = await AccountRefAsync(db, refKey, user.Id, cancellation);
        return JsonSerializer.SerializeToElement(new
        {
            accountRef = reference,
            packs = active.OfferedPacks.Select(pack => new
            {
                productId = pack.ProductId,
                credits = pack.Credits,
                validityDays = pack.ValidityDays,
            }).ToArray(),
        });
    }

    /// <summary>BL-08: the stored reference, or a new one derived and stored now. Never recomputed once stored.</summary>
    internal static async Task<string> AccountRefAsync(CatalogDb db, byte[] refKey, Guid userId, CancellationToken cancellation)
    {
        var stored = await db.PlayAccountRefs.AsNoTracking().Where(r => r.UserId == userId)
            .Select(r => r.Reference).SingleOrDefaultAsync(cancellation);
        if (stored is not null)
            return stored;
        var created = new PlayAccountRef { UserId = userId, Reference = PlayBillingKeys.AccountRef(refKey, userId) };
        db.PlayAccountRefs.Add(created);
        try
        {
            await db.SaveChangesAsync(cancellation);
            return created.Reference;
        }
        catch (DbUpdateException)
        {
            // A parallel summary stored it first.
            db.Entry(created).State = EntityState.Detached;
            return await db.PlayAccountRefs.AsNoTracking().Where(r => r.UserId == userId)
                .Select(r => r.Reference).SingleAsync(cancellation);
        }
    }

    /// <summary>BL-07: the account's pending purchases, oldest first, at most 10.</summary>
    internal static async Task<object[]> PendingPurchasesAsync(CatalogDb db, Guid userId, CancellationToken cancellation)
    {
        var rows = await db.PlayPurchases.AsNoTracking()
            .Where(p => p.UserId == userId && p.State == PlayPurchaseStates.Pending)
            .Select(p => new { p.ProductId, p.FirstSeenAt, p.Id })
            .ToListAsync(cancellation);
        return rows.OrderBy(p => p.FirstSeenAt).ThenBy(p => p.Id).Take(10)
            .Select(p => (object)new { productId = p.ProductId, since = p.FirstSeenAt.ToUniversalTime() })
            .ToArray();
    }

    /// <summary>BL-40..BL-42: Pub/Sub push. Not session-authenticated: a Google-signed OpenID Connect token whose
    /// claims match the configuration. Any failure is 401 with no body and only a counter; 413 over 64 KB; 400 for
    /// a body that does not parse (so Pub/Sub retries); 204 once queued or already queued.</summary>
    private static async Task<IResult> ReceiveNotificationAsync(
        HttpContext http,
        CatalogDb db,
        RowActor actor,
        PlayBillingServiceConfig config,
        IRtdnSignatureVerifier verifier,
        PlayBillingMonitor monitor,
        PlayBillingSignal signal,
        TimeProvider time,
        CancellationToken cancellation)
    {
        http.Response.Headers.CacheControl = "no-store";
        actor.Name = RowActor.System;
        var status = config.Status;
        var header = http.Request.Headers.Authorization.ToString();
        var jwt = header.StartsWith("Bearer ", StringComparison.OrdinalIgnoreCase) ? header["Bearer ".Length..].Trim() : null;
        if (status.RtdnPushEmail is null || string.IsNullOrEmpty(jwt) || jwt.Length > MaxJwtLength)
            return Refused(monitor);
        var claims = await verifier.VerifyAsync(jwt, status.RtdnAudience, cancellation);
        if (claims is null || !RtdnTokenCheck.Validate(claims, status.RtdnAudience, status.RtdnPushEmail, time.GetUtcNow()))
            return Refused(monitor);

        if (http.Request.ContentLength > MaxRtdnBodyBytes)
            return Results.StatusCode(StatusCodes.Status413PayloadTooLarge);
        var body = await ReadLimitedAsync(http.Request.Body, MaxRtdnBodyBytes, cancellation);
        if (body is null)
            return Results.StatusCode(StatusCodes.Status413PayloadTooLarge);

        var parsed = RtdnParser.Parse(body);
        var now = db.Now();
        PlayEvent row;
        switch (parsed)
        {
            case RtdnNotification.Invalid:
                return Results.StatusCode(StatusCodes.Status400BadRequest);
            case RtdnNotification.OneTime oneTime:
                if (config.TokenKey is not { } oneTimeKey)
                    return Unavailable(http);
                var oneTimeHash = PlayBillingKeys.TokenHash(oneTime.Token);
                row = new PlayEvent
                {
                    MessageId = oneTime.MessageId,
                    Kind = PlayEventKinds.OneTime,
                    NotificationType = oneTime.RawType,
                    ProductId = oneTime.Sku,
                    TokenHash = oneTimeHash,
                    TokenCiphertext = PlayBillingKeys.Encrypt(oneTimeKey, oneTimeHash, oneTime.Token),
                    ReceivedAt = now,
                    // Types other than purchased and canceled carry nothing to act on.
                    ProcessedAt = oneTime.Type == RtdnOneTimeKind.Other ? now : null,
                    Detail = oneTime.Type == RtdnOneTimeKind.Other ? "other_type" : null,
                };
                break;
            case RtdnNotification.Voided voided:
                if (config.TokenKey is not { } voidedKey)
                    return Unavailable(http);
                var voidedHash = PlayBillingKeys.TokenHash(voided.Token);
                row = new PlayEvent
                {
                    MessageId = voided.MessageId,
                    Kind = PlayEventKinds.Voided,
                    TokenHash = voidedHash,
                    TokenCiphertext = PlayBillingKeys.Encrypt(voidedKey, voidedHash, voided.Token),
                    OrderId = voided.OrderId,
                    ProductType = voided.ProductType,
                    RefundType = voided.RefundType,
                    ReceivedAt = now,
                };
                break;
            case RtdnNotification.Test test:
                row = new PlayEvent { MessageId = test.MessageId, Kind = PlayEventKinds.Test, ReceivedAt = now, ProcessedAt = now };
                break;
            case RtdnNotification.Ignored ignored:
                row = new PlayEvent
                {
                    MessageId = ignored.MessageId,
                    Kind = PlayEventKinds.Ignored,
                    Detail = ignored.Reason,
                    ReceivedAt = now,
                    ProcessedAt = now,
                };
                break;
            default:
                return Results.StatusCode(StatusCodes.Status400BadRequest);
        }

        if (!await db.PlayEvents.AnyAsync(e => e.MessageId == row.MessageId, cancellation))
        {
            db.PlayEvents.Add(row);
            try
            {
                await db.SaveChangesAsync(cancellation);
            }
            catch (DbUpdateException)
            {
                // The same message arrived twice at once; one row is enough.
                db.Entry(row).State = EntityState.Detached;
            }
            signal.Notify();
        }
        return Results.NoContent();
    }

    private static IResult Refused(PlayBillingMonitor monitor)
    {
        monitor.CountRejectedNotification();
        return Results.StatusCode(StatusCodes.Status401Unauthorized);
    }

    /// <summary>Without the billing secret a token cannot be stored encrypted (BL-38); Pub/Sub delivers it again.</summary>
    private static IResult Unavailable(HttpContext http)
    {
        http.Response.Headers.RetryAfter = "600";
        return Results.StatusCode(StatusCodes.Status503ServiceUnavailable);
    }

    private static async Task<byte[]?> ReadLimitedAsync(Stream body, int limit, CancellationToken cancellation)
    {
        using var buffer = new MemoryStream();
        var chunk = new byte[8_192];
        while (true)
        {
            var read = await body.ReadAsync(chunk, cancellation);
            if (read == 0)
                return buffer.ToArray();
            if (buffer.Length + read > limit)
                return null;
            buffer.Write(chunk, 0, read);
        }
    }
}
