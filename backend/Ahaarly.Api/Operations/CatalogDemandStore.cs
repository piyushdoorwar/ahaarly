using Ahaarly.Api.Catalog;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Operations;

/// <summary>OB-L5: one bounded, durable anonymous demand window shared by origin instances.</summary>
internal sealed class CatalogDemandStore(TimeProvider time, int capacity = 4096)
{
    private readonly SemaphoreSlim gate = new(1, 1);
    private readonly int limit = Math.Clamp(capacity, 1, 4096);
    // Seven aligned UTC dates, not a rolling per-request history.
    private int WindowDay() => DateOnly.FromDateTime(time.GetUtcNow().UtcDateTime).DayNumber / 7 * 7;

    private async Task MutateAsync(CatalogDb db, Func<int, Task> change, CancellationToken ct)
    {
        await gate.WaitAsync(ct);
        try
        {
            await using var tx = await db.Database.BeginTransactionAsync(ct);
            // Serialize capacity/rollover decisions even across overlapping origins.
            if (db.Database.IsNpgsql())
                await db.Database.ExecuteSqlRawAsync("LOCK TABLE catalog.demand_counters IN SHARE ROW EXCLUSIVE MODE", ct);
            var day = WindowDay();
            await db.DemandCounters.Where(row => row.WindowDay != day).ExecuteDeleteAsync(ct);
            await change(day);
            await tx.CommitAsync(ct);
        }
        finally { gate.Release(); }
    }

    internal async Task RecordAsync(CatalogDb db, string barcode, CancellationToken ct)
    {
        if (new ProductLookupRequest(barcode).CanonicalBarcode() is not { } canonical) return;
        await MutateAsync(db, async day =>
        {
            // Saturate counters. A tracked barcode does not consume a new slot.
            var count = await db.DemandCounters.Where(row => row.Barcode == canonical)
                .ExecuteUpdateAsync(set => set.SetProperty(row => row.Requests,
                    row => row.Requests == long.MaxValue ? row.Requests : row.Requests + 1), ct);
            if (count != 0) return;
            var full = await db.DemandCounters.CountAsync(row => row.Barcode != "", ct) >= limit;
            var key = full ? "" : canonical;
            if (full && await db.DemandCounters.Where(row => row.Barcode == key)
                .ExecuteUpdateAsync(set => set.SetProperty(row => row.Requests,
                    row => row.Requests == long.MaxValue ? row.Requests : row.Requests + 1), ct) != 0) return;
            var added = new CatalogDemandCounter { Barcode = key, WindowDay = day, Requests = 1 };
            db.DemandCounters.Add(added);
            try { await db.SaveChangesAsync(ct); }
            finally { db.Entry(added).State = EntityState.Detached; }
        }, ct);
    }

    internal Task PruneAsync(CatalogDb db, CancellationToken ct) =>
        MutateAsync(db, _ => Task.CompletedTask, ct);

    internal async Task<BarcodeMissRanking> ReadAsync(CatalogDb db, CancellationToken ct)
    {
        var day = WindowDay();
        var rows = await db.DemandCounters.AsNoTracking().Where(row => row.WindowDay == day).ToArrayAsync(ct);
        var start = new DateTimeOffset(DateOnly.FromDayNumber(day).ToDateTime(TimeOnly.MinValue, DateTimeKind.Utc));
        return new(start, rows.SingleOrDefault(row => row.Barcode == "")?.Requests ?? 0,
            rows.Where(row => row.Barcode != "").OrderByDescending(row => row.Requests)
                .ThenBy(row => row.Barcode, StringComparer.Ordinal)
                .Select(row => new BarcodeMissCount(row.Barcode, row.Requests)).ToArray());
    }
}

internal sealed class CatalogDemandRetention(IServiceScopeFactory scopes, CatalogDemandStore demand,
    ILogger<CatalogDemandRetention> log) : BackgroundService
{
    protected override async Task ExecuteAsync(CancellationToken stoppingToken)
    {
        using var timer = new PeriodicTimer(TimeSpan.FromMinutes(15));
        while (await timer.WaitForNextTickAsync(stoppingToken))
        {
            try
            {
                using var scope = scopes.CreateScope();
                await demand.PruneAsync(scope.ServiceProvider.GetRequiredService<CatalogDb>(), stoppingToken);
            }
            catch (OperationCanceledException) when (stoppingToken.IsCancellationRequested) { break; }
            catch (Exception) { log.LogWarning("Catalog demand retention could not complete."); }
        }
    }
}
