using System.Collections.Concurrent;
using System.Globalization;
using System.Text.Json;
using Ahaarly.Api.Catalog;
using Ahaarly.Api.Identity;
using Microsoft.AspNetCore.Http.Features;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Credits;

internal sealed record RedeemVoucherRequest(string? Code, string? AcceptedTermsVersion = null, string? RequestId = null, Guid? VoucherId = null);

/// <summary>X-9: replays successful voucher redemption receipts on lost-response retries with the same Idempotency-Key.</summary>
internal sealed class VoucherRedeemIdempotencyCache(TimeProvider time)
{
    private static readonly TimeSpan Ttl = TimeSpan.FromHours(24);
    private readonly ConcurrentDictionary<string, (object Receipt, string CodeDigest, DateTimeOffset ExpiresAt)> _entries = new(StringComparer.Ordinal);

    // The receipt replays only for the same code; a reused key with another code is a new redemption.
    private static string Digest(string? code) =>
        Convert.ToHexString(System.Security.Cryptography.SHA256.HashData(
            System.Text.Encoding.UTF8.GetBytes((code ?? string.Empty).Trim().ToUpperInvariant())));

    internal object? TryGet(Guid userId, string? key, string? code)
    {
        if (string.IsNullOrWhiteSpace(key) || key.Length > 128) return null;
        if (_entries.TryGetValue($"{userId:N}:{key}", out var entry) && entry.ExpiresAt >= time.GetUtcNow() &&
            entry.CodeDigest == Digest(code))
            return entry.Receipt;
        return null;
    }

    internal void Remember(Guid userId, string? key, string? code, object receipt)
    {
        if (string.IsNullOrWhiteSpace(key) || key.Length > 128) return;
        var now = time.GetUtcNow();
        if (_entries.Count > 10_000)
        {
            foreach (var (k, v) in _entries)
                if (v.ExpiresAt < now) _entries.TryRemove(k, out _);
        }
        _entries[$"{userId:N}:{key}"] = (receipt, Digest(code), now + Ttl);
    }
}

/// <summary>BE-3: caches the global 30-day approximate action costs in memory for 10 minutes.</summary>
internal sealed class ApproximateActionCostsCache
{
    private static readonly TimeSpan Ttl = TimeSpan.FromMinutes(10);
    private readonly Lock _gate = new();
    private (int RateCardVersion, DateTimeOffset ComputedAt, object Payload)? _entry;

    internal bool TryGet(int rateCardVersion, DateTimeOffset now, out object payload)
    {
        lock (_gate)
        {
            if (_entry is { } e && e.RateCardVersion == rateCardVersion && now >= e.ComputedAt && now - e.ComputedAt < Ttl)
            {
                payload = e.Payload;
                return true;
            }
        }
        payload = null!;
        return false;
    }

    internal void Set(int rateCardVersion, DateTimeOffset now, object payload)
    {
        lock (_gate)
        {
            _entry = (rateCardVersion, now, payload);
        }
    }
}

internal static class CreditsEndpoints
{
    internal const string ApproximateFallbackNote = "Costs depend on use";

    internal static void MapCreditsEndpoints(this WebApplication app)
    {
        var group = app.MapGroup("/api/credits").AddEndpointFilter<SessionAuthFilter>();
        group.MapGet("", GetSummaryAsync);
        group.MapPost("/vouchers/redeem", RedeemVoucherAsync);
        group.MapPost("/terms", AcceptTermsAsync);
        // BL-30: Google Play purchases (play build).
        group.MapPost("/play/purchases", PlayBillingEndpoints.SubmitPurchaseAsync);
    }

    /// <summary>HA-15, HA-24, HA-28, HA-82, UL-07: returns balance, unexpired lots, today's cap usage,
    /// 30-day measured approximate costs, active rate-card model ids, Terms state, and recent settled charges.</summary>
    private static async Task<IResult> GetSummaryAsync(
        HttpContext http,
        CatalogDb db,
        HostedAiConfigCache configCache,
        ApproximateActionCostsCache approximateCache,
        HostedAiKeyStore keyStore,
        VoucherService vouchers,
        PlayIntegritySettingsCache integritySettings,
        PlayIntegrityServiceConfig integrityConfig,
        PlayBillingSettingsCache billingSettings,
        PlayBillingServiceConfig billingConfig,
        CancellationToken cancellation)
    {
        http.Response.Headers.CacheControl = "no-store";
        var user = SessionAuthFilter.Require(http).User;
        var now = db.Now();
        var (rateCard, settings) = await configCache.GetActiveAsync(db, cancellation);
        var activeKey = await keyStore.ReadActiveKeyAsync(db, cancellation);

        var account = await db.AccountCredits.AsNoTracking()
            .SingleOrDefaultAsync(a => a.UserId == user.Id, cancellation);
        var openHoldsMicro = account?.OpenHoldsMicro ?? 0L;
        var debtMicro = account?.DebtMicro ?? 0L;
        var aiBlocked = account?.AiBlocked ?? false;

        var userLots = (await db.CreditLots.AsNoTracking()
                .Where(l => l.UserId == user.Id && l.RemainingMicro > 0)
                .ToListAsync(cancellation))
            .Where(l => l.ExpiresAt > now)
            .OrderBy(l => l.ExpiresAt)
            .ThenBy(l => l.GrantedAt)
            .ThenBy(l => l.Id)
            .ToList();

        var unexpiredSum = userLots.Sum(l => l.RemainingMicro);
        var liveBalanceMicro = unexpiredSum - openHoldsMicro - debtMicro;

        var istToday = CreditsUnits.IstDay(now);
        var istDayStartUtc = CreditsUnits.IstDayStart(istToday);
        var istNextMidnightUtc = CreditsUnits.IstNextMidnight(now);

        // BE-3 / HA-12: sum today's usage in SQL rather than loading every request row into memory.
        var userTodayUsedMicro = await db.HostedAiRequests.AsNoTracking()
            .Where(r => r.UserId == user.Id && r.StartedAt >= istDayStartUtc)
            .SumAsync(r => r.Status == "held" ? r.HeldMicro : r.ChargedMicro, cancellation);
        var globalTodayUsedMicro = await db.HostedAiRequests.AsNoTracking()
            .Where(r => r.StartedAt >= istDayStartUtc)
            .SumAsync(r => r.Status == "held" ? r.HeldMicro : r.ChargedMicro, cancellation);

        var effectiveDailyCapMicro = account?.DailyCapOverrideMicro ?? settings.PerUserDailyCapMicro;
        var remainingDailyCapMicro = Math.Max(0L, effectiveDailyCapMicro - userTodayUsedMicro);

        var approximate = await ComputeApproximateActionCostsAsync(db, rateCard, approximateCache, now, cancellation);
        // HA-48: vouchers assigned to this account's email; never the code or the address.
        var waiting = await VoucherService.ListWaitingAsync(db, user.Id, now, cancellation);

        // Every summary refresh runs this, so take the latest 50 in SQL on PostgreSQL; SQLite (tests)
        // cannot order a DateTimeOffset, so it orders in memory.
        var settledRequests = db.HostedAiRequests.AsNoTracking()
            .Where(r => r.UserId == user.Id && r.Status != "held");
        var latestRequests = db.Database.IsNpgsql()
            ? await settledRequests.OrderByDescending(r => r.StartedAt).Take(50).ToListAsync(cancellation)
            : (await settledRequests.ToListAsync(cancellation)).OrderByDescending(r => r.StartedAt).Take(50).ToList();
        var recentRequests = latestRequests
            .Select(r => new
            {
                requestId = r.ClientRequestId,
                anthropicRequestId = r.AnthropicRequestId,
                chargedMicro = r.ChargedMicro,
                status = r.Status,
                startedAt = r.StartedAt,
            })
            .ToArray();

        var currentTerms = vouchers.CurrentTermsVersion;
        var termsAccepted = string.Equals(account?.AcceptedTermsVersion, currentTerms, StringComparison.Ordinal);
        // BL-07: what to sell (or null), the account's pending purchases, and the purchase token wait (BL-60).
        var billing = await billingSettings.GetAsync(db, cancellation);
        var playBilling = await PlayBillingEndpoints.SummaryAsync(db, billing, billingConfig, user, aiBlocked, cancellation);
        var pendingPurchases = await PlayBillingEndpoints.PendingPurchasesAsync(db, user.Id, cancellation);
        var hostedAiAvailable = settings.HostedAiOn &&
            !string.IsNullOrEmpty(activeKey) &&
            !aiBlocked &&
            globalTodayUsedMicro < settings.GlobalDailyCapMicro;

        return Results.Ok(new
        {
            balanceMicro = liveBalanceMicro,
            balanceCredits = CreditsUnits.DisplayWholeCredits(liveBalanceMicro),
            openHoldsMicro,
            debtMicro,
            minBalanceToStartMicro = settings.MinBalanceToStartMicro,
            aiBlocked,
            hostedAiAvailable,
            currentTermsVersion = currentTerms,
            termsAccepted,
            activeModels = rateCard.Models.Keys.Order(StringComparer.Ordinal).ToArray(),
            rateCardVersion = rateCard.Version,
            lots = userLots.Select(l => new
            {
                id = l.Id,
                source = l.Source,
                initialMicro = l.InitialMicro,
                remainingMicro = l.RemainingMicro,
                remainingCredits = CreditsUnits.DisplayWholeCredits(l.RemainingMicro),
                grantedAt = l.GrantedAt,
                expiresAt = l.ExpiresAt,
            }).ToArray(),
            today = new
            {
                usedMicro = userTodayUsedMicro,
                dailyCapMicro = effectiveDailyCapMicro,
                remainingCapMicro = remainingDailyCapMicro,
                resetsAt = istNextMidnightUtc,
            },
            approximateCosts = approximate,
            waitingVouchers = waiting.Select(v => new
            {
                id = v.Id,
                credits = v.Credits,
                validityDays = v.ValidityDays,
                redeemBy = v.RedeemBy,
                codeLast4 = v.CodeLast4,
            }).ToArray(),
            recentRequests,
            integrity = await IntegritySummaryAsync(db, integritySettings, integrityConfig,
                billing.Settings.PurchaseWaitMs, cancellation),
            playBilling,
            pendingPurchases,
        });
    }

    private static readonly JsonElement JsonNull = JsonDocument.Parse("null").RootElement.Clone();

    /// <summary>PI-06, BL-60: <c>{cloudProjectNumber, aiWaitMs, voucherWaitMs, purchaseWaitMs}</c> while the effective
    /// state is <c>logging</c>, otherwise an explicit JSON <c>null</c> (a null property would be omitted).</summary>
    internal static async Task<JsonElement> IntegritySummaryAsync(
        CatalogDb db, PlayIntegritySettingsCache settings, PlayIntegrityServiceConfig config, int purchaseWaitMs,
        CancellationToken cancellation)
    {
        var active = await settings.GetAsync(db, cancellation);
        var status = config.Status;
        if (PlayIntegrityServiceConfig.Effective(active.Mode, status.Configured) != PlayIntegrityEffectiveState.Logging ||
            status.CloudProjectNumber is not { } project)
            return JsonNull;
        return JsonSerializer.SerializeToElement(new
        {
            cloudProjectNumber = project,
            aiWaitMs = active.AiWaitMs,
            voucherWaitMs = active.VoucherWaitMs,
            purchaseWaitMs,
        });
    }

    private static async Task<IResult> RedeemVoucherAsync(
        HttpContext http,
        CatalogDb db,
        VoucherService vouchers,
        VoucherRedeemIdempotencyCache redeemIdempotency,
        PlayIntegrityCollector integrity,
        CancellationToken cancellation)
    {
        http.Response.Headers.CacheControl = "no-store";
        // PI-20: read the integrity headers after the session check of HA-41 and before any other check.
        // The item is queued once the request id is known (Idempotency-Key, else the body's requestId),
        // and on every early return, without waiting and without changing the answer.
        var user = SessionAuthFilter.Require(http).User;
        var headerKey = http.Request.Headers["Idempotency-Key"].FirstOrDefault()?.Trim();
        var pendingIntegrity = integrity.Begin(http.Request.Headers, user.Id, IntegrityAction.VoucherRedeem);
        try
        {
            return await RedeemVoucherCoreAsync(http, db, vouchers, redeemIdempotency, user, headerKey,
                pendingIntegrity, cancellation);
        }
        finally
        {
            pendingIntegrity?.Submit(string.IsNullOrWhiteSpace(headerKey) ? null : headerKey);
        }
    }

    private static async Task<IResult> RedeemVoucherCoreAsync(
        HttpContext http,
        CatalogDb db,
        VoucherService vouchers,
        VoucherRedeemIdempotencyCache redeemIdempotency,
        UserAccount user,
        string? headerKey,
        PendingIntegrityCapture? pendingIntegrity,
        CancellationToken cancellation)
    {
        if (!http.Request.HasJsonContentType())
            return Results.Json(new { error = "unsupported_media_type" }, statusCode: StatusCodes.Status415UnsupportedMediaType);

        if (http.Features.Get<IHttpMaxRequestBodySizeFeature>() is { IsReadOnly: false } bodyLimit)
            bodyLimit.MaxRequestBodySize = 4096;

        RedeemVoucherRequest? body;
        try
        {
            body = await JsonSerializer.DeserializeAsync<RedeemVoucherRequest>(
                http.Request.Body,
                new JsonSerializerOptions { PropertyNameCaseInsensitive = true },
                cancellation);
        }
        catch (JsonException)
        {
            return Results.BadRequest(new { error = "invalid_request", message = VoucherService.GenericRedeemErrorMessage });
        }

        var idempotencyKey = headerKey;
        if (string.IsNullOrWhiteSpace(idempotencyKey))
            idempotencyKey = body?.RequestId?.Trim();
        pendingIntegrity?.Submit(idempotencyKey);
        // HA-48: the receipt replays for the same code, or for the same waiting voucher id.
        var replayKey = body?.VoucherId is { } waitingId ? $"voucher:{waitingId:D}" : body?.Code;
        if (redeemIdempotency.TryGet(user.Id, idempotencyKey, replayKey) is { } cachedReceipt)
            return Results.Ok(cachedReceipt);

        var clientIp = ExtractClientIp(http);
        var result = await vouchers.RedeemAsync(db, user.Id, clientIp, body?.Code, body?.AcceptedTermsVersion, cancellation,
            body?.VoucherId);

        if (result.Outcome == VoucherRedeemOutcome.Redeemed)
        {
            var receipt = new
            {
                creditsAdded = result.CreditsAdded,
                creditsAddedMicro = result.CreditsAddedMicro,
                expiresAt = result.ExpiresAt,
                debtRepaidMicro = result.DebtRepaidMicro,
                balanceMicro = result.BalanceMicro,
                balanceCredits = CreditsUnits.DisplayWholeCredits(result.BalanceMicro),
                acceptedTermsVersion = result.CurrentTermsVersion,
            };
            redeemIdempotency.Remember(user.Id, idempotencyKey, replayKey, receipt);
            return Results.Ok(receipt);
        }

        return result.Outcome switch
        {
            VoucherRedeemOutcome.TermsRequired => Results.Conflict(new
            {
                error = "terms_required",
                currentTermsVersion = result.CurrentTermsVersion,
            }),
            VoucherRedeemOutcome.RateLimited => RateLimitedRedeem(http, result.RetryAfterSeconds ?? 3600),
            VoucherRedeemOutcome.ServiceUnavailable => Results.Json(new
            {
                error = "service_unavailable",
                message = "Voucher redemption is unavailable right now.",
            }, statusCode: StatusCodes.Status503ServiceUnavailable),
            _ => Results.BadRequest(new
            {
                error = "voucher_invalid",
                message = VoucherService.GenericRedeemErrorMessage,
            }),
        };
    }

    private static async Task<IResult> AcceptTermsAsync(
        HttpContext http,
        CatalogDb db,
        CreditsLedger ledger,
        VoucherService vouchers,
        CancellationToken cancellation)
    {
        http.Response.Headers.CacheControl = "no-store";
        if (!http.Request.HasJsonContentType())
            return Results.Json(new { error = "unsupported_media_type" }, statusCode: StatusCodes.Status415UnsupportedMediaType);

        if (http.Features.Get<IHttpMaxRequestBodySizeFeature>() is { IsReadOnly: false } bodyLimit)
            bodyLimit.MaxRequestBodySize = 2048;

        // BL-14: the field must be present and a string, else 400 invalid_request.
        string? accepted;
        try
        {
            using var document = await JsonDocument.ParseAsync(http.Request.Body, cancellationToken: cancellation);
            accepted = document.RootElement.ValueKind == JsonValueKind.Object &&
                       document.RootElement.TryGetProperty("acceptedTermsVersion", out var field) &&
                       field.ValueKind == JsonValueKind.String
                ? field.GetString()
                : null;
        }
        catch (JsonException)
        {
            accepted = null;
        }
        if (accepted is null)
            return Results.BadRequest(new { error = "invalid_request" });

        // BL-14: any version other than the current one is 409 terms_required with the current version.
        var current = vouchers.CurrentTermsVersion;
        if (!string.Equals(accepted, current, StringComparison.Ordinal))
            return Results.Conflict(new { error = "terms_required", currentTermsVersion = current });

        var user = SessionAuthFilter.Require(http).User;
        await ledger.RunWithAccountLockAsync(db, user.Id, (account, now) =>
        {
            // Sending the same version again answers 200 and changes nothing (the first acceptance time stays).
            if (!string.Equals(account.AcceptedTermsVersion, current, StringComparison.Ordinal))
            {
                account.AcceptedTermsVersion = current;
                account.AcceptedTermsAt = now;
            }
            return Task.FromResult(true);
        }, cancellation);

        return Results.Ok(new { acceptedTermsVersion = current, termsAccepted = true });
    }

    /// <summary>HA-24, BE-3: computes measured averages over the last 30 days using SQL aggregates
    /// only once at least 30 days of data exist, caching available results for 10 minutes.</summary>
    private static async Task<object> ComputeApproximateActionCostsAsync(
        CatalogDb db,
        RateCardSnapshot rateCard,
        ApproximateActionCostsCache cache,
        DateTimeOffset now,
        CancellationToken cancellation)
    {
        if (cache.TryGet(rateCard.Version, now, out var cached))
            return cached;

        var windowStart = now - TimeSpan.FromDays(30);
        var hasThirtyDays = await db.HostedAiRequests.AsNoTracking()
            .AnyAsync(r => r.Status == "completed" && r.ChargedMicro > 0 && r.StartedAt <= windowStart, cancellation);
        if (!hasThirtyDays)
        {
            return new
            {
                available = false,
                note = ApproximateFallbackNote,
                typedMealMicro = (long?)null,
                mealPhotoMicro = (long?)null,
                barcodeWebSearchMicro = (long?)null,
            };
        }

        var grouped = await db.HostedAiRequests.AsNoTracking()
            .Where(r => r.Status == "completed" && r.ChargedMicro > 0 && r.StartedAt >= windowStart)
            .GroupBy(r => new { r.Purpose, r.Model })
            .Select(g => new
            {
                g.Key.Purpose,
                g.Key.Model,
                TotalMicro = g.Sum(r => r.ChargedMicro),
                Count = g.LongCount(),
            })
            .ToListAsync(cancellation);

        var fastModels = rateCard.Models.Values
            .Where(m => string.Equals(m.Tier, "fast", StringComparison.OrdinalIgnoreCase))
            .Select(m => m.ModelId)
            .ToHashSet(StringComparer.Ordinal);

        static long? WeightedAverageOrNull(IEnumerable<(long Total, long Count)> buckets)
        {
            long total = 0;
            long count = 0;
            foreach (var (t, c) in buckets)
            {
                total += t;
                count += c;
            }
            return count == 0 ? null : (long)Math.Round((double)total / count, MidpointRounding.AwayFromZero);
        }

        // HA-24a: photos and typed meals can use the same model, so the recorded photo tells them apart. A chat on
        // the deep model without one (an old row or a typed escalation) counts in neither.
        var typedMeal = WeightedAverageOrNull(grouped
            .Where(r => r.Purpose == "chat" && fastModels.Contains(r.Model))
            .Select(r => (r.TotalMicro, r.Count)));
        var mealPhoto = WeightedAverageOrNull(grouped
            .Where(r => r.Purpose is HostedAiProxyEndpoints.ChatPhotoPurpose or "chat_label_image" or "my_food_label_image")
            .Select(r => (r.TotalMicro, r.Count)));
        var barcodeSearch = WeightedAverageOrNull(grouped
            .Where(r => r.Purpose == "barcode_web_search")
            .Select(r => (r.TotalMicro, r.Count)));

        if (typedMeal is null && mealPhoto is null && barcodeSearch is null)
        {
            return new
            {
                available = false,
                note = ApproximateFallbackNote,
                typedMealMicro = (long?)null,
                mealPhotoMicro = (long?)null,
                barcodeWebSearchMicro = (long?)null,
            };
        }

        var result = new
        {
            available = true,
            note = (string?)null,
            typedMealMicro = typedMeal,
            mealPhotoMicro = mealPhoto,
            barcodeWebSearchMicro = barcodeSearch,
        };
        cache.Set(rateCard.Version, now, result);
        return result;
    }

    private static IResult RateLimitedRedeem(HttpContext http, int retryAfterSeconds)
    {
        http.Response.Headers.RetryAfter = retryAfterSeconds.ToString(CultureInfo.InvariantCulture);
        return Results.Json(new
        {
            error = "rate_limited",
            message = "Too many failed attempts. Try again later.",
        }, statusCode: StatusCodes.Status429TooManyRequests);
    }

    private static string ExtractClientIp(HttpContext http)
    {
        var cf = http.Request.Headers["CF-Connecting-IP"].ToString();
        if (!System.Net.IPAddress.TryParse(cf, out var address))
            address = http.Connection.RemoteIpAddress;
        if (address is { IsIPv4MappedToIPv6: true })
            address = address.MapToIPv4();
        return address?.ToString() ?? "local";
    }
}
