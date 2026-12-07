using System.Net;
using System.Text;
using Ahaarly.Api.Catalog;
using Microsoft.Data.Sqlite;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Tests;

public sealed class ProductCatalogTests : IAsyncLifetime
{
    private readonly SqliteConnection connection = new("Data Source=:memory:");
    private readonly ManualTimeProvider clock = new(new DateTimeOffset(2026, 12, 7, 10, 0, 0, TimeSpan.Zero));
    private readonly LookupLocks locks = new();
    private readonly UpstreamBudget budget = new();

    public async Task InitializeAsync()
    {
        await connection.OpenAsync();
        await using var db = CreateDb();
        await db.Database.EnsureCreatedAsync();
    }

    public async Task DisposeAsync()
    {
        budget.Dispose();
        locks.Dispose();
        await connection.DisposeAsync();
    }

    [Fact]
    public async Task PB_03_caches_product_for_30_days_then_refreshes_on_next_request()
    {
        var version = 1;
        var handler = new RecordingHttpHandler(_ => JsonProduct($"Oats v{version}"));
        using var http = CreateHttp(handler);
        var upstream = new OpenFoodFacts(http, budget);
        var barcode = new ProductLookupRequest("1234567890128").CanonicalBarcode()!;

        await using (var db = CreateDb())
        {
            var first = await new ProductCatalog(db, upstream, locks, clock).LookupAsync(barcode, CancellationToken.None);
            Assert.Equal(LookupOutcome.Refreshed, first.Outcome);
            Assert.Equal("Oats v1", first.Product!.Product.Name);
            Assert.False(first.Product.Stale);
            Assert.Equal(1, handler.Calls);
        }

        clock.Advance(TimeSpan.FromDays(30) - TimeSpan.FromSeconds(1));
        version = 2;
        await using (var db = CreateDb())
        {
            var cached = await new ProductCatalog(db, upstream, locks, clock).LookupAsync(barcode, CancellationToken.None);
            Assert.Equal(LookupOutcome.Cached, cached.Outcome);
            Assert.Equal("Oats v1", cached.Product!.Product.Name);
            Assert.False(cached.Product.Stale);
            Assert.Equal(1, handler.Calls);
        }

        clock.Advance(TimeSpan.FromSeconds(2));
        await using (var db = CreateDb())
        {
            var refreshed = await new ProductCatalog(db, upstream, locks, clock).LookupAsync(barcode, CancellationToken.None);
            Assert.Equal(LookupOutcome.Refreshed, refreshed.Outcome);
            Assert.Equal("Oats v2", refreshed.Product!.Product.Name);
            Assert.False(refreshed.Product.Stale);
            Assert.Equal(2, handler.Calls);
        }
    }

    [Fact]
    public async Task PB_03_preserves_stale_product_and_backs_off_30_minutes_on_refresh_failure()
    {
        var fail = false;
        var handler = new RecordingHttpHandler(_ => fail
            ? new HttpResponseMessage(HttpStatusCode.ServiceUnavailable)
            : JsonProduct("Roasted Almonds"));
        using var http = CreateHttp(handler);
        var upstream = new OpenFoodFacts(http, budget);
        var barcode = new ProductLookupRequest("4006381333931").CanonicalBarcode()!;

        await using (var db = CreateDb())
        {
            var initial = await new ProductCatalog(db, upstream, locks, clock).LookupAsync(barcode, CancellationToken.None);
            Assert.Equal(LookupOutcome.Refreshed, initial.Outcome);
        }

        fail = true;
        clock.Advance(TimeSpan.FromDays(31));
        await using (var db = CreateDb())
        {
            var stale = await new ProductCatalog(db, upstream, locks, clock).LookupAsync(barcode, CancellationToken.None);
            Assert.Equal(LookupOutcome.Stale, stale.Outcome);
            Assert.True(stale.Product!.Stale);
            Assert.Equal("Roasted Almonds", stale.Product.Product.Name);
            Assert.Equal(2, handler.Calls);
        }

        clock.Advance(TimeSpan.FromMinutes(29));
        await using (var db = CreateDb())
        {
            var backedOff = await new ProductCatalog(db, upstream, locks, clock).LookupAsync(barcode, CancellationToken.None);
            Assert.Equal(LookupOutcome.Stale, backedOff.Outcome);
            Assert.True(backedOff.Product!.Stale);
            Assert.Equal(2, handler.Calls);
        }

        fail = false;
        clock.Advance(TimeSpan.FromMinutes(2));
        await using (var db = CreateDb())
        {
            var recovered = await new ProductCatalog(db, upstream, locks, clock).LookupAsync(barcode, CancellationToken.None);
            Assert.Equal(LookupOutcome.Refreshed, recovered.Outcome);
            Assert.False(recovered.Product!.Stale);
            Assert.Equal(3, handler.Calls);
        }
    }

    [Fact]
    public async Task PB_03_caches_upstream_miss_for_six_hours()
    {
        var exists = false;
        var handler = new RecordingHttpHandler(_ => exists
            ? JsonProduct("New Bar")
            : new HttpResponseMessage(HttpStatusCode.NotFound));
        using var http = CreateHttp(handler);
        var upstream = new OpenFoodFacts(http, budget);
        var barcode = new ProductLookupRequest("96385074").CanonicalBarcode()!;

        await using (var db = CreateDb())
        {
            var miss = await new ProductCatalog(db, upstream, locks, clock).LookupAsync(barcode, CancellationToken.None);
            Assert.Equal(LookupOutcome.Missing, miss.Outcome);
            Assert.Equal(1, handler.Calls);
        }

        exists = true;
        clock.Advance(TimeSpan.FromHours(6) - TimeSpan.FromSeconds(1));
        await using (var db = CreateDb())
        {
            var cachedMiss = await new ProductCatalog(db, upstream, locks, clock).LookupAsync(barcode, CancellationToken.None);
            Assert.Equal(LookupOutcome.Missing, cachedMiss.Outcome);
            Assert.Equal(1, handler.Calls);
        }

        clock.Advance(TimeSpan.FromSeconds(2));
        await using (var db = CreateDb())
        {
            var found = await new ProductCatalog(db, upstream, locks, clock).LookupAsync(barcode, CancellationToken.None);
            Assert.Equal(LookupOutcome.Refreshed, found.Outcome);
            Assert.Equal("New Bar", found.Product!.Product.Name);
            Assert.Equal(2, handler.Calls);
        }
    }

    [Fact]
    public async Task PB_01_returns_unavailable_without_caching_miss_when_upstream_fails_initially()
    {
        var fail = true;
        var handler = new RecordingHttpHandler(_ => fail
            ? new HttpResponseMessage(HttpStatusCode.BadGateway)
            : JsonProduct("Recovered Item"));
        using var http = CreateHttp(handler);
        var upstream = new OpenFoodFacts(http, budget);
        var barcode = new ProductLookupRequest("036000291452").CanonicalBarcode()!;

        await using (var db = CreateDb())
        {
            var unavailable = await new ProductCatalog(db, upstream, locks, clock).LookupAsync(barcode, CancellationToken.None);
            Assert.Equal(LookupOutcome.Unavailable, unavailable.Outcome);
            Assert.Null(unavailable.Product);
        }

        fail = false;
        await using (var db = CreateDb())
        {
            var immediateRetry = await new ProductCatalog(db, upstream, locks, clock).LookupAsync(barcode, CancellationToken.None);
            Assert.Equal(LookupOutcome.Refreshed, immediateRetry.Outcome);
            Assert.Equal("Recovered Item", immediateRetry.Product!.Product.Name);
            Assert.Equal(2, handler.Calls);
        }
    }

    [Fact]
    public async Task PB_03_coalesces_concurrent_requests_for_the_same_barcode()
    {
        var tempDbFile = Path.Combine(Path.GetTempPath(), $"ahaarly-coalesce-{Guid.NewGuid():N}.db");
        try
        {
            var connString = $"Data Source={tempDbFile}";
            DbContextOptions<CatalogDb> Options() =>
                new DbContextOptionsBuilder<CatalogDb>().UseSqlite(connString).Options;
            await using (var setup = new CatalogDb(Options()))
                await setup.Database.EnsureCreatedAsync();

            var release = new TaskCompletionSource(TaskCreationOptions.RunContinuationsAsynchronously);
            var entered = new TaskCompletionSource(TaskCreationOptions.RunContinuationsAsynchronously);
            var handler = new RecordingHttpHandler(async _ =>
            {
                entered.TrySetResult();
                await release.Task;
                return JsonProduct("Coalesced Masala Oats");
            });
            using var http = CreateHttp(handler);
            var upstream = new OpenFoodFacts(http, budget);
            var barcode = new ProductLookupRequest("1234567890128").CanonicalBarcode()!;

            var tasks = Enumerable.Range(0, 12).Select(async _ =>
            {
                await using var scopedDb = new CatalogDb(Options());
                var catalog = new ProductCatalog(scopedDb, upstream, locks, clock);
                return await catalog.LookupAsync(barcode, CancellationToken.None);
            }).ToArray();

            await entered.Task.WaitAsync(TimeSpan.FromSeconds(5));
            release.SetResult();
            var results = await Task.WhenAll(tasks);

            Assert.Equal(1, handler.Calls);
            Assert.All(results, result =>
            {
                Assert.NotNull(result.Product);
                Assert.Equal("Coalesced Masala Oats", result.Product.Product.Name);
            });
        }
        finally
        {
            SqliteConnection.ClearAllPools();
            if (File.Exists(tempDbFile))
                File.Delete(tempDbFile);
        }
    }

    private CatalogDb CreateDb() =>
        new(new DbContextOptionsBuilder<CatalogDb>().UseSqlite(connection).Options);

    private static HttpClient CreateHttp(HttpMessageHandler handler)
    {
        var client = new HttpClient(handler)
        {
            BaseAddress = new Uri("https://world.openfoodfacts.org/"),
        };
        client.DefaultRequestHeaders.UserAgent.ParseAdd("Ahaarly/1.0 (https://ahaarly.piyushdoorwar.com)");
        return client;
    }

    private static HttpResponseMessage JsonProduct(string name) =>
        new(HttpStatusCode.OK)
        {
            Content = new StringContent($$"""
                {
                  "product": {
                    "product_name": "{{name}}",
                    "brands": "Ahaarly Test",
                    "nutrition_data_per": "100g",
                    "nutriments": { "energy-kcal_100g": 350, "proteins_100g": 12 }
                  }
                }
                """, Encoding.UTF8, "application/json"),
        };
}

internal sealed class ManualTimeProvider(DateTimeOffset initial) : TimeProvider
{
    private long utcTicks = initial.UtcTicks;

    public override DateTimeOffset GetUtcNow() => new(Interlocked.Read(ref utcTicks), TimeSpan.Zero);

    internal void Advance(TimeSpan delta) => Interlocked.Add(ref utcTicks, delta.Ticks);
}
