using System.Globalization;
using System.Text.Json;
using Ahaarly.Api.Catalog;
using Ahaarly.Api.Identity;
using Microsoft.AspNetCore.Http.Features;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Credits;

internal sealed record RedeemVoucherRequest(string? Code, string? AcceptedTermsVersion = null);
internal sealed record AcceptTermsRequest(string? AcceptedTermsVersion);

internal static class CreditsEndpoints
{
    internal const string ApproximateFallbackNote = "Costs depend on use";

    internal static void MapCreditsEndpoints(this WebApplication app)
    {
        var group = app.MapGroup("/api/credits").AddEndpointFilter<SessionAuthFilter>();
        group.MapGet("", GetSummaryAsync);
        group.MapPost("/vouchers/redeem", RedeemVoucherAsync);
        group.MapPost("/terms", AcceptTermsAsync);
    }

    /// <summary>HA-15, HA-24, HA-28, HA-82, UL-07: returns balance, unexpired lots, today's cap usage,
    /// 30-day measured approximate costs, active rate-card model ids, Terms state, and recent settled charges.</summary>
    private static async Task<IResult> GetSummaryAsync(
        HttpContext http,
        CatalogDb db,
        HostedAiConfigCache configCache,
        HostedAiKeyStore keyStore,
        VoucherService vouchers,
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

        var todayRequests = await db.HostedAiRequests.AsNoTracking()
            .Where(r => r.StartedAt >= istDayStartUtc)
            .Select(r => new { r.UserId, r.Status, r.HeldMicro, r.ChargedMicro })
            .ToListAsync(cancellation);

        var userTodayUsedMicro = todayRequests
            .Where(r => r.UserId == user.Id)
            .Sum(r => r.Status == "held" ? r.HeldMicro : r.ChargedMicro);
        var globalTodayUsedMicro = todayRequests
            .Sum(r => r.Status == "held" ? r.HeldMicro : r.ChargedMicro);

        var effectiveDailyCapMicro = account?.DailyCapOverrideMicro ?? settings.PerUserDailyCapMicro;
        var remainingDailyCapMicro = Math.Max(0L, effectiveDailyCapMicro - userTodayUsedMicro);

        var approximate = await ComputeApproximateActionCostsAsync(db, rateCard, now, cancellation);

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
            recentRequests,
        });
    }

    private static async Task<IResult> RedeemVoucherAsync(
        HttpContext http,
        CatalogDb db,
        VoucherService vouchers,
        CancellationToken cancellation)
    {
        http.Response.Headers.CacheControl = "no-store";
        if (!http.Request.HasJsonContentType())
            return Results.StatusCode(StatusCodes.Status415UnsupportedMediaType);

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

        var user = SessionAuthFilter.Require(http).User;
        var clientIp = ExtractClientIp(http);
        var result = await vouchers.RedeemAsync(db, user.Id, clientIp, body?.Code, body?.AcceptedTermsVersion, cancellation);

        return result.Outcome switch
        {
            VoucherRedeemOutcome.Redeemed => Results.Ok(new
            {
                creditsAdded = result.CreditsAdded,
                creditsAddedMicro = result.CreditsAddedMicro,
                expiresAt = result.ExpiresAt,
                debtRepaidMicro = result.DebtRepaidMicro,
                balanceMicro = result.BalanceMicro,
                balanceCredits = CreditsUnits.DisplayWholeCredits(result.BalanceMicro),
                acceptedTermsVersion = result.CurrentTermsVersion,
            }),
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
            return Results.StatusCode(StatusCodes.Status415UnsupportedMediaType);

        if (http.Features.Get<IHttpMaxRequestBodySizeFeature>() is { IsReadOnly: false } bodyLimit)
            bodyLimit.MaxRequestBodySize = 2048;

        AcceptTermsRequest? body;
        try
        {
            body = await JsonSerializer.DeserializeAsync<AcceptTermsRequest>(
                http.Request.Body,
                new JsonSerializerOptions { PropertyNameCaseInsensitive = true },
                cancellation);
        }
        catch (JsonException)
        {
            return Results.BadRequest(new { error = "invalid_terms_version" });
        }

        var current = vouchers.CurrentTermsVersion;
        if (!string.Equals(body?.AcceptedTermsVersion?.Trim(), current, StringComparison.Ordinal))
            return Results.BadRequest(new { error = "invalid_terms_version", currentTermsVersion = current });

        var user = SessionAuthFilter.Require(http).User;
        await ledger.RunWithAccountLockAsync(db, user.Id, (account, now) =>
        {
            account.AcceptedTermsVersion = current;
            account.AcceptedTermsAt = now;
            return Task.FromResult(true);
        }, cancellation);

        return Results.Ok(new { acceptedTermsVersion = current, termsAccepted = true });
    }

    /// <summary>HA-24: computes measured averages over the last 30 days only once at least 30 days of data exist.</summary>
    private static async Task<object> ComputeApproximateActionCostsAsync(
        CatalogDb db,
        RateCardSnapshot rateCard,
        DateTimeOffset now,
        CancellationToken cancellation)
    {
        var windowStart = now - TimeSpan.FromDays(30);
        var completed = await db.HostedAiRequests.AsNoTracking()
            .Where(r => r.Status == "completed" && r.ChargedMicro > 0)
            .Select(r => new { r.StartedAt, r.Purpose, r.Model, r.ChargedMicro })
            .ToListAsync(cancellation);

        var hasThirtyDays = completed.Any(r => r.StartedAt <= windowStart);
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

        var recent = completed.Where(r => r.StartedAt >= windowStart).ToList();
        var deepModels = rateCard.Models.Values
            .Where(m => string.Equals(m.Tier, "deep", StringComparison.OrdinalIgnoreCase))
            .Select(m => m.ModelId)
            .ToHashSet(StringComparer.Ordinal);

        long? AverageOrNull(IEnumerable<long> values)
        {
            var list = values.ToList();
            return list.Count == 0 ? null : (long)Math.Round(list.Average(), MidpointRounding.AwayFromZero);
        }

        var typedMeal = AverageOrNull(recent
            .Where(r => r.Purpose == "chat" && !deepModels.Contains(r.Model))
            .Select(r => r.ChargedMicro));
        var mealPhoto = AverageOrNull(recent
            .Where(r => (r.Purpose == "chat" && deepModels.Contains(r.Model)) ||
                        r.Purpose is "chat_label_image" or "my_food_label_image")
            .Select(r => r.ChargedMicro));
        var barcodeSearch = AverageOrNull(recent
            .Where(r => r.Purpose == "barcode_web_search")
            .Select(r => r.ChargedMicro));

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

        return new
        {
            available = true,
            note = (string?)null,
            typedMealMicro = typedMeal,
            mealPhotoMicro = mealPhoto,
            barcodeWebSearchMicro = barcodeSearch,
        };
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
