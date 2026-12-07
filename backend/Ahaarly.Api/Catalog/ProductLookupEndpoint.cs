using System.Diagnostics;
using Ahaarly.Api.Identity;
using Ahaarly.Api.Operations;

namespace Ahaarly.Api.Catalog;

internal static class ProductLookupEndpoint
{
    internal static void MapProductLookup(this WebApplication app) =>
        app.MapGet("/api/v1/products/{barcode}", async (
            string barcode, ProductCatalog catalog, LookupSnapshot metrics,
            HttpContext http, CancellationToken cancellation) =>
        {
            http.Response.Headers.CacheControl = "no-store";
            if (new ProductLookupRequest(barcode).CanonicalBarcode() is not { } canonical)
                return Results.BadRequest(new { error = "invalid_barcode" });

            var start = Stopwatch.GetTimestamp();
            var result = await catalog.LookupAsync(canonical, cancellation);
            metrics.Record(result.Outcome, Stopwatch.GetElapsedTime(start));
            return result.Outcome switch
            {
                LookupOutcome.Missing => Results.NotFound(new { error = "product_not_found" }),
                LookupOutcome.Unavailable => Results.Json(new { error = "product_lookup_unavailable" },
                    statusCode: StatusCodes.Status503ServiceUnavailable),
                _ => Results.Ok(result.Product),
            };
        })
        .AddEndpointFilter<SessionAuthFilter>()
        .RequireRateLimiting("public-lookup");
}
