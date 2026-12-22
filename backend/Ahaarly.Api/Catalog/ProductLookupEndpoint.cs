using System.Diagnostics;
using System.Collections.Concurrent;
using System.Text.Json;
using Ahaarly.Api.Credits;
using Ahaarly.Api.Identity;
using Ahaarly.Api.Operations;
using Microsoft.EntityFrameworkCore;
using Npgsql;

namespace Ahaarly.Api.Catalog;

/// <summary>X-8: remembers recently accepted (UserId, Idempotency-Key) draft IDs for 24 h so lost-response retries never duplicate or double-count quota.</summary>
internal sealed class CatalogDraftIdempotencyCache(TimeProvider time)
{
    private static readonly TimeSpan Ttl = TimeSpan.FromHours(24);
    private readonly ConcurrentDictionary<string, (Guid DraftId, DateTimeOffset ExpiresAt)> _entries = new(StringComparer.Ordinal);

    internal Guid? TryGet(Guid userId, string? key)
    {
        if (string.IsNullOrWhiteSpace(key) || key.Length > 128) return null;
        if (_entries.TryGetValue($"{userId:N}:{key}", out var entry) && entry.ExpiresAt >= time.GetUtcNow())
            return entry.DraftId;
        return null;
    }

    internal void Remember(Guid userId, string? key, Guid draftId)
    {
        if (string.IsNullOrWhiteSpace(key) || key.Length > 128) return;
        var now = time.GetUtcNow();
        if (_entries.Count > 10_000)
        {
            foreach (var (k, v) in _entries)
                if (v.ExpiresAt < now) _entries.TryRemove(k, out _);
        }
        _entries[$"{userId:N}:{key}"] = (draftId, now + Ttl);
    }
}

internal static class ProductLookupEndpoint
{
    private sealed record DiscoveryRequest(string? Query = null, string[]? LabelIds = null, int Offset = 0);

    // One code-owned error contract shared by the real endpoint and the offline reproduction probe.
    internal static IResult LookupFailure(int status) => status switch
    {
        400 => Results.BadRequest(new { error = "invalid_barcode" }),
        404 => Results.NotFound(new { error = "product_not_found" }),
        503 => Results.Json(new { error = "product_lookup_unavailable" }, statusCode: 503),
        _ => throw new ArgumentOutOfRangeException(nameof(status))
    };

    /// <summary>A per-account daily limit resets at the next IST midnight.</summary>
    private static IResult DailyLimit(HttpContext http, TimeProvider time, string error)
    {
        var now = time.GetUtcNow();
        http.Response.Headers.RetryAfter = Math.Max(1, (int)Math.Ceiling((CreditsUnits.IstNextMidnight(now) - now).TotalSeconds))
            .ToString(System.Globalization.CultureInfo.InvariantCulture);
        return Results.Json(new { error }, statusCode: StatusCodes.Status429TooManyRequests);
    }

    internal static void MapProductLookup(this WebApplication app)
    {
        app.MapGet("/api/v1/products/{barcode}", (string barcode, HttpContext http) =>
            {
                http.Response.Headers.CacheControl = "no-store";
                return new ProductLookupRequest(barcode).CanonicalBarcode() is null
                    ? LookupFailure(400)
                    : LookupFailure(404);
            })
            .AddEndpointFilter<SessionAuthFilter>();

        app.MapGet("/api/v1/catalog/products/{barcode}", async (
            string barcode, ProductCatalog catalog, LookupSnapshot metrics, CatalogDemandStore demand,
            BarcodeLookupRateLimit limits, IServiceScopeFactory scopes, TimeProvider time,
            ILogger<CatalogDemandStore> log, HttpContext http, CancellationToken cancellation) =>
        {
            http.Response.Headers.CacheControl = "no-store";
            if (new ProductLookupRequest(barcode).CanonicalBarcode() is not { } canonical)
                return LookupFailure(400);

            // SEC-01 / SC-14: 30 a minute and 600 an IST day per account; every valid-barcode
            // lookup counts, including 404s. A 400 never counts.
            var userId = SessionAuthFilter.Require(http).User.Id;
            using (var minute = limits.AcquireMinute(userId))
            {
                if (!minute.IsAcquired) return AccountRateLimit.Rejected(http.Response, minute);
            }
            if (!await CountAccountLookupAsync(scopes, time, userId, limits.PerDay, log, cancellation))
                return DailyLimit(http, time, "daily_lookup_limit");

            var start = Stopwatch.GetTimestamp();
            ProductVersion? result;
            try
            {
                result = await catalog.LookupAsync(canonical, cancellation);
            }
            catch (Exception failure) when (failure is NpgsqlException or DbUpdateException or TimeoutException)
            {
                metrics.Record(LookupOutcome.Unavailable, Stopwatch.GetElapsedTime(start));
                return LookupFailure(503);
            }

            metrics.Record(result is null ? LookupOutcome.Missing : LookupOutcome.Catalog,
                Stopwatch.GetElapsedTime(start));
            if (result is null)
            {
                // Demand is best-effort and must not turn a known catalog miss into an outage.
                // Dedicated scope and short budget isolate the write from the lookup context.
                using var budget = CancellationTokenSource.CreateLinkedTokenSource(cancellation);
                budget.CancelAfter(TimeSpan.FromMilliseconds(300));
                try
                {
                    using var scope = scopes.CreateScope();
                    await demand.RecordAsync(scope.ServiceProvider.GetRequiredService<CatalogDb>(), canonical, budget.Token);
                }
                catch (OperationCanceledException) when (cancellation.IsCancellationRequested) { throw; }
                catch (Exception) { log.LogWarning("Catalog demand observation could not be stored."); }
            }
            return result is null
                ? LookupFailure(404)
                : Results.Ok(new
                {
                    barcode = canonical,
                    result.Product,
                    result.Product.Source,
                    result.Product.SourceUrl,
                    result.Version,
                    result.UpdatedAt,
                    insights = LabelInsights.ForProduct(result),
                    nutritionInsights = LabelInsightsV2.ForProduct(result),
                });
        }).AddEndpointFilter<SessionAuthFilter>();

        app.MapPost("/api/v1/catalog/search", async (HttpContext http, ProductCatalog catalog, CatalogSearchRateLimit limits,
            IServiceScopeFactory scopes, TimeProvider time, ILogger<CatalogDemandStore> log, CancellationToken cancellation) =>
        {
            http.Response.Headers.CacheControl = "no-store";
            if (!http.Request.HasJsonContentType())
                return Results.Json(new { error = "unsupported_media_type" }, statusCode: StatusCodes.Status415UnsupportedMediaType);
            if (http.Features.Get<Microsoft.AspNetCore.Http.Features.IHttpMaxRequestBodySizeFeature>()
                is { IsReadOnly: false } limit) limit.MaxRequestBodySize = 4096;
            DiscoveryRequest? input;
            try
            {
                input = await JsonSerializer.DeserializeAsync<DiscoveryRequest>(http.Request.Body, ProductRules.Json, cancellation);
            }
            catch (JsonException) { return Results.BadRequest(new { error = "invalid_catalog_search" }); }
            var query = input?.Query?.Trim() ?? "";
            var ids = input?.LabelIds ?? [];
            if (input is null || query.Length > 200 || input.Offset is < 0 or > 1_000_000 ||
                ids.Length > LabelInsightsV2.SearchableIds.Count ||
                ids.Any(id => id is null || !LabelInsightsV2.SearchableIds.Contains(id)))
                return Results.BadRequest(new { error = "invalid_catalog_search" });

            // SC-29: only an accepted search counts.
            var userId = SessionAuthFilter.Require(http).User.Id;
            using (var minute = limits.AcquireMinute(userId))
            {
                if (!minute.IsAcquired) return AccountRateLimit.Rejected(http.Response, minute);
            }
            if (!await CountAccountSearchAsync(scopes, time, userId, limits.PerDay, log, cancellation))
                return DailyLimit(http, time, "daily_search_limit");
            try
            {
                return Results.Ok(await catalog.DiscoverAsync(query, ids.ToHashSet(StringComparer.Ordinal),
                    input.Offset, cancellation));
            }
            catch (Exception failure) when (failure is NpgsqlException or DbUpdateException or TimeoutException)
            {
                return Results.Json(new { error = "catalog_search_unavailable" }, statusCode: 503);
            }
        }).AddEndpointFilter<SessionAuthFilter>();

        app.MapGet("/api/v1/catalog/capabilities", (HttpContext http, IConfiguration configuration) =>
        {
            http.Response.Headers.CacheControl = "no-store";
            return Results.Ok(new { canSeed = CanSeed(configuration, SessionAuthFilter.Require(http).User.Email) });
        }).AddEndpointFilter<SessionAuthFilter>();

        app.MapPost("/api/v1/catalog/drafts", async (HttpContext http, ProductCatalog catalog,
            CatalogDraftIdempotencyCache draftIdempotency,
            IConfiguration configuration, TimeProvider time, CancellationToken cancellation) =>
        {
            http.Response.Headers.CacheControl = "no-store";
            if (!http.Request.HasJsonContentType())
                return Results.Json(new { error = "unsupported_media_type" }, statusCode: StatusCodes.Status415UnsupportedMediaType);
            // The draft contract only accepts product data, and never accepts label images.
            if (http.Features.Get<Microsoft.AspNetCore.Http.Features.IHttpMaxRequestBodySizeFeature>()
                is { IsReadOnly: false } bodyLimit)
                bodyLimit.MaxRequestBodySize = 32 * 1024;
            ProductData? input;
            try
            {
                input = await JsonSerializer.DeserializeAsync<ProductData>(http.Request.Body, ProductRules.Json, cancellation);
            }
            catch (JsonException)
            {
                return Results.BadRequest(new { error = "invalid_product_fields" });
            }
            if (input is null)
                return Results.BadRequest(new { error = "invalid_product_fields" });
            var errors = new Dictionary<string, string>();
            var product = ProductRules.Validate(input, errors);
            if (product.Source == "label_photo")
            {
                if (product.BarcodeMatch is null)
                    errors["barcodeMatch"] = "Supply the label photo barcode check result.";
                // SC-12b: an explicitly reviewed saved label may have no historical reader.
                // Fresh captures still require provenance; never invent a photo match or reader.
                if (product.LabelReader is null &&
                    (product.Capture is not null || product.BarcodeMatch != "not_seen"))
                    errors["labelReader"] = "Supply the label reading method.";
            }
            // Spec 15 LT-12a: a chat web result says whether its page showed the barcode.
            if (product.Source == "web_search" && product.Capture == "chat" && product.BarcodeOnPage is null)
                errors["barcodeOnPage"] = "Supply whether the barcode was on the cited page.";
            if (product.AppVersion is null)
                errors["appVersion"] = "Supply the app version.";
            if (errors.Count != 0)
            {
                // Log only code-owned field identifiers, never product data, account or request body.
                app.Logger.LogWarning("Catalog draft validation rejected fields {ValidationFields}; trace {TraceId}",
                    string.Join(",", errors.Keys.Order(StringComparer.Ordinal)), http.TraceIdentifier);
                return Results.BadRequest(new { error = "invalid_product_fields", fields = errors });
            }

            var user = SessionAuthFilter.Require(http).User;
            var idempotencyKey = http.Request.Headers["Idempotency-Key"].FirstOrDefault()?.Trim();
            if (draftIdempotency.TryGet(user.Id, idempotencyKey) is { } existingDraftId)
                return Results.Json(new { Id = existingDraftId }, statusCode: 202);
            var admin = AdminAccess.IsAllowed(configuration, "Admin:AllowedEmails", user.Email);
            var seeder = CanSeed(configuration, user.Email);
            var seedingHeader = http.Request.Headers["X-Ahaarly-Catalog-Seeding"];
            if (seedingHeader.Count != 0 && (seedingHeader.Count != 1 || seedingHeader[0] != "1" || !seeder) ||
                product.Capture == "seeding" && seedingHeader.Count == 0)
                return Results.Json(new { error = "catalog_seeding_forbidden" }, statusCode: 403);
            if (seedingHeader.Count != 0 && product.Capture is not (null or "seeding"))
                return Results.BadRequest(new { error = "invalid_product_fields" });
            var limit = Math.Clamp(configuration.GetValue("Catalog:DailyDraftLimit", 20), 1, 500);
            try
            {
                var draft = await catalog.SubmitAsync(product, user, seeder,
                    admin ? user.Email.ToLowerInvariant() : null, limit, cancellation);
                if (draft is not null)
                {
                    draftIdempotency.Remember(user.Id, idempotencyKey, draft.Id);
                    return Results.Json(new { draft.Id }, statusCode: 202);
                }
                // SC-09 / BE-22 / X-8: daily quota resets at IST midnight, matching credits.
                var now = time.GetUtcNow();
                var nextMidnight = Ahaarly.Api.Credits.CreditsUnits.IstNextMidnight(now);
                http.Response.Headers.RetryAfter = Math.Max(1, (int)Math.Ceiling((nextMidnight - now).TotalSeconds))
                    .ToString(System.Globalization.CultureInfo.InvariantCulture);
                return Results.Json(new { error = "daily_draft_limit" }, statusCode: 429);
            }
            catch (CatalogConflict)
            {
                return Results.Conflict(new { error = "catalog_product_exists" });
            }
        }).AddEndpointFilter<SessionAuthFilter>();

        app.MapPost("/api/v1/catalog/local-match", (HttpContext http, LookupSnapshot metrics) =>
        {
            http.Response.Headers.CacheControl = "no-store";
            metrics.Record(LookupOutcome.MyFoods, TimeSpan.Zero);
            return Results.NoContent();
        }).AddEndpointFilter<SessionAuthFilter>();
    }
    private static bool CanSeed(IConfiguration configuration, string email) =>
        AdminAccess.IsAllowed(configuration, "Admin:AllowedEmails", email) ||
        AdminAccess.IsAllowed(configuration, "Catalog:SeederEmails", email);

    /// <summary>
    /// HA-63, HA-83, RL-16, SEC-01: counts one barcode lookup for the account's IST day without
    /// storing any barcode value. Returns false when the day's limit is already reached (the count
    /// is then not raised). A counter failure fails open: the lookup goes ahead, as before.
    /// </summary>
    /// <summary>SC-29: counts one search for the IST day, or says the limit is reached. A count that cannot be
    /// written lets the search through, as for barcode lookups.</summary>
    private static async Task<bool> CountAccountSearchAsync(
        IServiceScopeFactory scopes, TimeProvider time, Guid userId, int perDay, ILogger log, CancellationToken cancellation)
    {
        using var budget = CancellationTokenSource.CreateLinkedTokenSource(cancellation);
        budget.CancelAfter(TimeSpan.FromMilliseconds(300));
        try
        {
            using var scope = scopes.CreateScope();
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var now = db.Now();
            var day = CreditsUnits.IstDay(time.GetUtcNow());
            if (db.Database.IsNpgsql())
            {
                var counted = await db.Database.ExecuteSqlInterpolatedAsync($"""
                    INSERT INTO credits.barcode_lookup_counts
                        ("UserId", "Day", "Count", "SearchCount", "CreatedAt", "CreatedBy", "UpdatedAt", "UpdatedBy")
                    VALUES ({userId}, {day}, 0, 1, {now}, {RowActor.App}, {now}, {RowActor.App})
                    ON CONFLICT ("UserId", "Day") DO UPDATE
                    SET "SearchCount" = credits.barcode_lookup_counts."SearchCount" + 1,
                        "UpdatedAt" = {now},
                        "UpdatedBy" = {RowActor.App}
                    WHERE credits.barcode_lookup_counts."SearchCount" < {perDay}
                    """, budget.Token);
                return counted != 0;
            }
            scope.ServiceProvider.GetRequiredService<RowActor>().Name = RowActor.App;
            var counter = await db.AccountLookupCounts
                .SingleOrDefaultAsync(c => c.UserId == userId && c.Day == day, budget.Token);
            if (counter is null)
                db.AccountLookupCounts.Add(new AccountLookupCount { UserId = userId, Day = day, SearchCount = 1 });
            else if (counter.SearchCount >= perDay)
                return false;
            else
                counter.SearchCount += 1;
            await db.SaveChangesAsync(budget.Token);
            return true;
        }
        catch (OperationCanceledException) when (cancellation.IsCancellationRequested) { throw; }
        catch (Exception) { log.LogWarning("Account search count could not be recorded."); }
        return true;
    }

    private static async Task<bool> CountAccountLookupAsync(
        IServiceScopeFactory scopes, TimeProvider time, Guid userId, int perDay, ILogger log, CancellationToken cancellation)
    {
        using var budget = CancellationTokenSource.CreateLinkedTokenSource(cancellation);
        budget.CancelAfter(TimeSpan.FromMilliseconds(300));
        try
        {
            using var scope = scopes.CreateScope();
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var now = db.Now();
            var day = CreditsUnits.IstDay(time.GetUtcNow());
            if (db.Database.IsNpgsql())
            {
                // ON CONFLICT ... WHERE affects no row once the limit is reached, atomically.
                var counted = await db.Database.ExecuteSqlInterpolatedAsync($"""
                    INSERT INTO credits.barcode_lookup_counts
                        ("UserId", "Day", "Count", "CreatedAt", "CreatedBy", "UpdatedAt", "UpdatedBy")
                    VALUES ({userId}, {day}, 1, {now}, {RowActor.App}, {now}, {RowActor.App})
                    ON CONFLICT ("UserId", "Day") DO UPDATE
                    SET "Count" = credits.barcode_lookup_counts."Count" + 1,
                        "UpdatedAt" = {now},
                        "UpdatedBy" = {RowActor.App}
                    WHERE credits.barcode_lookup_counts."Count" < {perDay}
                    """, budget.Token);
                return counted != 0;
            }
            else
            {
                scope.ServiceProvider.GetRequiredService<RowActor>().Name = RowActor.App;
                var counter = await db.AccountLookupCounts
                    .SingleOrDefaultAsync(c => c.UserId == userId && c.Day == day, budget.Token);
                if (counter is null)
                    db.AccountLookupCounts.Add(new AccountLookupCount { UserId = userId, Day = day, Count = 1 });
                else if (counter.Count >= perDay)
                    return false;
                else
                    counter.Count += 1;
                await db.SaveChangesAsync(budget.Token);
                return true;
            }
        }
        catch (OperationCanceledException) when (cancellation.IsCancellationRequested) { throw; }
        catch (Exception) { log.LogWarning("Account lookup count could not be recorded."); }
        return true;
    }

}
