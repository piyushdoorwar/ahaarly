using System.Text.Json;

namespace Ahaarly.Api.Catalog;

internal enum LookupOutcome { Cached, Refreshed, Missing, Stale, Unavailable }

internal sealed record CatalogResult(LookupOutcome Outcome, ProductLookupResponse? Product = null);

internal sealed class LookupLocks : IDisposable
{
    private readonly SemaphoreSlim[] gates = Enumerable.Range(0, 128)
        .Select(_ => new SemaphoreSlim(1, 1)).ToArray();

    internal SemaphoreSlim For(string barcode) => gates[(uint)barcode.GetHashCode() % gates.Length];

    public void Dispose()
    {
        foreach (var gate in gates)
            gate.Dispose();
    }
}

internal sealed class ProductCatalog(
    CatalogDb database, OpenFoodFacts upstream, LookupLocks locks, TimeProvider time)
{
    private static readonly TimeSpan ProductAge = TimeSpan.FromDays(30);
    private static readonly TimeSpan MissingAge = TimeSpan.FromHours(6);
    private static readonly TimeSpan RetryDelay = TimeSpan.FromMinutes(30);
    private static readonly JsonSerializerOptions Json = new(JsonSerializerDefaults.Web);

    internal async Task<CatalogResult> LookupAsync(string barcode, CancellationToken cancellation)
    {
        var gate = locks.For(barcode);
        await gate.WaitAsync(cancellation);
        try
        {
            var now = time.GetUtcNow();
            var product = await database.Products.FindAsync([barcode], cancellation);
            var code = ProductLookupRequest.UpstreamBarcode(barcode);
            if (product is not null && product.NextCheckAt > now)
                return Read(product, code, now, LookupOutcome.Cached);

            ProductFacts? facts;
            try
            {
                facts = await upstream.FetchAsync(code, cancellation);
            }
            catch (Exception failure) when (failure is HttpRequestException or JsonException ||
                failure is TaskCanceledException && !cancellation.IsCancellationRequested)
            {
                if (product is null || product.Document is null)
                    return new(LookupOutcome.Unavailable);

                product.NextCheckAt = time.GetUtcNow() + RetryDelay;
                await database.SaveChangesAsync(cancellation);
                return Read(product, code, now, LookupOutcome.Stale);
            }

            if (product is null)
            {
                product = new ProductEntry { Barcode = barcode };
                database.Products.Add(product);
            }
            now = time.GetUtcNow();
            if (facts is null)
            {
                product.Document = null;
                product.CheckedAt = null;
                product.NextCheckAt = now + MissingAge;
            }
            else
            {
                product.Document = JsonSerializer.Serialize(facts, Json);
                // PostgreSQL timestamps round to microseconds. Return the stored precision on the first lookup too.
                product.CheckedAt = new DateTimeOffset(now.Ticks - now.Ticks % 10, TimeSpan.Zero);
                product.NextCheckAt = now + ProductAge;
            }
            await database.SaveChangesAsync(cancellation);
            return Read(product, code, now, LookupOutcome.Refreshed);
        }
        finally
        {
            gate.Release();
        }
    }

    private static CatalogResult Read(ProductEntry item, string code, DateTimeOffset now, LookupOutcome outcome)
    {
        if (item.Document is null || item.CheckedAt is not { } checkedAt)
            return new(LookupOutcome.Missing);

        var stale = checkedAt + ProductAge <= now;
        var product = JsonSerializer.Deserialize<ProductFacts>(item.Document, Json)
            ?? throw new JsonException("The saved product was empty.");
        return new(stale ? LookupOutcome.Stale : outcome,
            new ProductLookupResponse(item.Barcode, product, "Open Food Facts",
                $"https://world.openfoodfacts.org/product/{code}",
                "https://opendatacommons.org/licenses/odbl/1-0/", checkedAt, stale));
    }
}
