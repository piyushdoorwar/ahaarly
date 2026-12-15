using Ahaarly.Api.Catalog;
using Ahaarly.Api.Operations;
using Microsoft.Data.Sqlite;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Tests;

public sealed class CatalogDemandTests
{
    [Fact]
    public async Task OB_L5_aggregate_survives_store_and_context_recreation_and_prunes()
    {
        await using var connection = new SqliteConnection("Data Source=:memory:");
        await connection.OpenAsync();
        var options = new DbContextOptionsBuilder<CatalogDb>().UseSqlite(connection).Options;
        var clock = new ManualTimeProvider(new DateTimeOffset(2026, 12, 15, 0, 0, 0, TimeSpan.Zero));
        await using (var first = new CatalogDb(options))
        {
            await first.Database.EnsureCreatedAsync();
            var store = new CatalogDemandStore(clock, 2);
            await store.RecordAsync(first, "1234567890128", default);
            await store.RecordAsync(first, "01234567890128", default);
            await store.RecordAsync(first, "4006381333931", default);
            await store.RecordAsync(first, "96385074", default);
            await store.RecordAsync(first, "invalid", default);
        }
        await using (var next = new CatalogDb(options))
        {
            var store = new CatalogDemandStore(clock, 2);
            var rank = await store.ReadAsync(next, default);
            Assert.Equal(2, rank.Rows.Length);
            Assert.Equal("01234567890128", rank.Rows[0].Barcode);
            Assert.Equal(2L, rank.Rows[0].Requests);
            Assert.Equal(1L, rank.Dropped);
            Assert.Equal(3, await next.DemandCounters.CountAsync());
            await store.RecordAsync(next, "1234567890128", default);
            Assert.Equal(3L, (await store.ReadAsync(next, default)).Rows[0].Requests);
            clock.Advance(TimeSpan.FromDays(7));
            Assert.Empty((await store.ReadAsync(next, default)).Rows);
            await store.PruneAsync(next, default);
            Assert.Equal(0, await next.DemandCounters.CountAsync());
            await store.RecordAsync(next, "96385074", default);
            Assert.Equal(1L, (await store.ReadAsync(next, default)).Rows.Single().Requests);
        }
    }
}
