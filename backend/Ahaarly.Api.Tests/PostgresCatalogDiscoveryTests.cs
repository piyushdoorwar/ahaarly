using System.Data.Common;
using System.Diagnostics;
using Ahaarly.Api.Catalog;
using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Diagnostics;
using Npgsql;
using Xunit.Abstractions;

namespace Ahaarly.Api.Tests;

// LI-27a: isolated synthetic data only. Never accept a production connection string.
public sealed class PostgresCatalogDiscoveryTests(ITestOutputHelper output)
{
    private sealed class Commands : DbCommandInterceptor
    {
        public int Count { get; private set; }
        public override ValueTask<InterceptionResult<DbDataReader>> ReaderExecutingAsync(
            DbCommand command, CommandEventData eventData, InterceptionResult<DbDataReader> result,
            CancellationToken cancellationToken = default)
        { Count++; return base.ReaderExecutingAsync(command, eventData, result, cancellationToken); }
        public override ValueTask<InterceptionResult<int>> NonQueryExecutingAsync(
            DbCommand command, CommandEventData eventData, InterceptionResult<int> result,
            CancellationToken cancellationToken = default)
        { Count++; return base.NonQueryExecutingAsync(command, eventData, result, cancellationToken); }
    }
    private sealed record Sample(double Milliseconds, int Commands, CatalogDiscoveryPage Page);
    private static readonly HashSet<string> NoLabels = [];
    private static readonly HashSet<string> Strong = ["high_protein", "low_sodium"];

    [IsolatedPostgresFact]
    public async Task LI_27a_postgres_discovery_benchmark_and_revision_consistency()
    {
        var port = int.Parse(Environment.GetEnvironmentVariable("AHAARLY_TEST_POSTGRES_PORT")!);
        var name = "ahaarly_li_" + Guid.NewGuid().ToString("N");
        var builder = new NpgsqlConnectionStringBuilder
        {
            Host = "127.0.0.1", Port = port, Username = "postgres", Database = "postgres",
            Pooling = false, Timeout = 5, CommandTimeout = 30,
        };
        await using var admin = new NpgsqlConnection(builder.ConnectionString);
        await admin.OpenAsync();
        await using (var create = new NpgsqlCommand($"CREATE DATABASE {name}", admin))
            await create.ExecuteNonQueryAsync();
        builder.Database = name;
        builder.Pooling = true;
        var connection = builder.ConnectionString;
        try
        {
            await using (var db = NewDb(connection))
                await db.Database.EnsureCreatedAsync();
            await Seed(connection, 1, 10_000);
            await Measure(connection, 10_000);
            await Seed(connection, 10_001, 40_000);
            await Measure(connection, 40_000);
            await RevisionAndPaging(connection);
        }
        finally
        {
            await using var pool = new NpgsqlConnection(connection);
            NpgsqlConnection.ClearPool(pool);
            await using var drop = new NpgsqlCommand($"DROP DATABASE {name} WITH (FORCE)", admin);
            await drop.ExecuteNonQueryAsync();
        }
    }

    private static CatalogDb NewDb(string connection, Commands? commands = null)
    {
        var options = new DbContextOptionsBuilder<CatalogDb>().UseNpgsql(connection);
        if (commands is not null) options.AddInterceptors(commands);
        return new CatalogDb(options.Options);
    }

    internal static async Task Seed(string connection, int from, int to)
    {
        var template = CatalogFixtures.Product with
        {
            NutritionClassification = "food",
            NutritionClassificationEvidence = "Synthetic fixture classification",
            ServingSize = "30 g",
        };
        await using var db = new NpgsqlConnection(connection);
        await db.OpenAsync();
        await using var seed = new NpgsqlCommand("""
            INSERT INTO catalog.products
            ("Id","Barcode","Document","SearchName","SearchBrand","Version","Retired","Served",
             "CreatedAt","UpdatedAt","CreatedBy","UpdatedBy")
            SELECT gen_random_uuid(), code,
              CAST(@template AS jsonb) || jsonb_build_object(
                'barcode', code, 'name', title, 'brand', 'Fixture Brand',
                'nutrients', jsonb_build_object('kcal',350,'fat_g',6,'carbs_g',56,
                  'protein_g', CASE WHEN n % 137 = 0 THEN 18 ELSE 4 END,
                  'sodium', CASE WHEN n % 137 = 0 THEN 100 ELSE 250 END)),
              lower(title), 'fixture brand', 1, false, false, now(), now(), 'fixture', 'fixture'
            FROM generate_series(@first,@last) AS g(n)
            CROSS JOIN LATERAL (SELECT lpad(n::text,13,'0') AS prefix) p
            CROSS JOIN LATERAL (SELECT prefix || ((10 - (SELECT sum(
              substring(prefix,i,1)::integer * CASE WHEN i % 2 = 1 THEN 3 ELSE 1 END
              ) FROM generate_series(1,13) AS pos(i)) % 10) % 10)::text AS code) b
            CROSS JOIN LATERAL (SELECT CASE WHEN n % 250 = 0 THEN 'Fixture rare match'
                ELSE 'Fixture staple' END AS title) t
            """, db);
        seed.Parameters.AddWithValue("template", ProductRules.Encode(template));
        seed.Parameters.AddWithValue("first", from);
        seed.Parameters.AddWithValue("last", to);
        Assert.Equal(to - from + 1, await seed.ExecuteNonQueryAsync());
        await using var analyze = new NpgsqlCommand("ANALYZE catalog.products", db);
        await analyze.ExecuteNonQueryAsync();
    }

    private static async Task<Sample> Search(string connection, string query, IReadOnlySet<string> ids, int offset)
    {
        var commands = new Commands();
        await using var db = NewDb(connection, commands);
        var catalog = new ProductCatalog(db, TimeProvider.System);
        var start = Stopwatch.GetTimestamp();
        var page = await catalog.DiscoverAsync(query, ids, offset, default);
        var elapsed = Stopwatch.GetElapsedTime(start).TotalMilliseconds;
        Assert.InRange(page.Examined, 0, ProductCatalog.DiscoveryScanLimit);
        Assert.InRange(page.Products.Count, 0, ProductCatalog.DiscoveryResultLimit);
        Assert.All(page.Products, hit => Assert.All(ids, id => Assert.Contains(id, hit.LabelIds)));
        Assert.InRange(commands.Count, 1, 1 + 2 * ProductCatalog.DiscoveryResultLimit);
        return new(elapsed, commands.Count, page);
    }

    private async Task Measure(string connection, int cardinality)
    {
        await using (var db = NewDb(connection))
            Assert.Equal(cardinality, await db.Products.CountAsync());
        // JIT/model/connection warm-up is outside timings. "Cold" below means
        // fresh app-cache keys, not an emptied PostgreSQL buffer cache.
        await Search(connection, "no fixture matches", NoLabels, 0);
        foreach (var (phase, query, ids, offset) in new (string, string, HashSet<string>, int)[]
        {
            ("browse", "", NoLabels, cardinality / 2),
            ("deep-offset", "", NoLabels, cardinality - 600),
            ("selective-text", "rare match", NoLabels, 0),
            ("sparse-and", "", Strong, cardinality / 2),
            ("no-match-text", "absent token", NoLabels, 0),
        })
        {
            var fresh = new List<Sample>();
            var warm = new List<Sample>();
            for (var i = 0; i < 20; i++)
            {
                var step = phase is "selective-text" or "no-match-text" ? 0 : i * 21;
                var first = await Search(connection, query, ids, offset + step);
                fresh.Add(first);
                warm.Add(await Search(connection, query, ids, offset + step));
            }
            Report(cardinality, phase, "first-of-pair", fresh);
            Report(cardinality, phase, "repeat", warm);
        }
    }

    private void Report(int rows, string phase, string temperature, IReadOnlyList<Sample> samples)
    {
        static double Percentile(IEnumerable<double> values, double p)
        {
            var sorted = values.Order().ToArray();
            return sorted[(int)Math.Ceiling(sorted.Length * p) - 1];
        }
        output.WriteLine($"LI-27a rows={rows} scenario={phase} cache={temperature} n={samples.Count} " +
            $"p50_ms={Percentile(samples.Select(x => x.Milliseconds), .50):F2} " +
            $"p95_ms={Percentile(samples.Select(x => x.Milliseconds), .95):F2} " +
            $"commands_min={samples.Min(x => x.Commands)} commands_max={samples.Max(x => x.Commands)} " +
            $"examined_max={samples.Max(x => x.Page.Examined)} hits_max={samples.Max(x => x.Page.Products.Count)}");
    }

    private async Task RevisionAndPaging(string connection)
    {
        // Stable dataset: traverse sparse first three batches; no lost/duplicate matches.
        var cursor = 0;
        var collected = new HashSet<string>();
        for (var i = 0; i < 3; i++)
        {
            var sample = await Search(connection, "", Strong, cursor);
            Assert.All(sample.Page.Products, hit => Assert.True(collected.Add(hit.Barcode)));
            Assert.Equal(cursor + sample.Page.Examined, sample.Page.NextOffset);
            cursor = sample.Page.NextOffset!.Value;
        }
        Assert.Equal(2, collected.Count); // 137 and 274 in first 300 candidates

        var first = (await Search(connection, "", NoLabels, 0)).Page;
        var hit = first.Products[0];
        await using (var db = NewDb(connection))
        {
            var catalog = new ProductCatalog(db, TimeProvider.System);
            var current = (await catalog.GetAsync(hit.Barcode, default))!;
            var changed = current.Product with { Nutrients = new(current.Product.Nutrients!) { ["protein_g"] = 20, ["sodium"] = 100 } };
            // Exercise actual revision write and overlapping read traffic on independent contexts.
            var overlapping = Enumerable.Range(0, 4).Select(_ => Search(connection, "", NoLabels, 0)).ToArray();
            await catalog.PublishAsync(new("update", changed, current.Version, "Synthetic benchmark revision"), "fixture", default);
            await Task.WhenAll(overlapping);
        }
        var refreshed = (await Search(connection, hit.Barcode, Strong, 0)).Page;
        var updated = Assert.Single(refreshed.Products);
        Assert.Equal(hit.Version + 1, updated.Version);
        Assert.Contains("high_protein", updated.LabelIds);

        // Offset is deliberately not a snapshot; retirement changes candidate positions.
        // A refreshed query must not return the retired row; do not claim snapshot paging.
        await using (var db = NewDb(connection))
        {
            var catalog = new ProductCatalog(db, TimeProvider.System);
            var current = (await catalog.GetAsync(hit.Barcode, default))!;
            await catalog.PublishAsync(new("retire", current.Product, current.Version, "Synthetic retirement"), "fixture", default);
        }
        Assert.Empty((await Search(connection, hit.Barcode, NoLabels, 0)).Page.Products);
        var restarted = (await Search(connection, "", NoLabels, 0)).Page;
        Assert.DoesNotContain(restarted.Products, x => x.Barcode == hit.Barcode);
        output.WriteLine("LI-27a sparse continuation, overlapping revision, cache invalidation and retirement checks passed; paging is not snapshot-isolated.");
    }
}
