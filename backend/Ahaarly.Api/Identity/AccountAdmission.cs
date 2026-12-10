using Ahaarly.Api.Catalog;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Identity;

internal sealed record AccountCapacity(int Cap, int Active, int Waiting);

/// <summary>GA-09–11: serialize capacity decisions before counting or inserting users.</summary>
internal sealed class AccountAdmission(IConfiguration configuration)
{
    private readonly SemaphoreSlim gate = new(1, 1);
    internal int Cap => configuration.GetValue("Accounts:Cap", 500) is var cap && cap >= 0 && cap <= 100_000
        ? cap : throw new InvalidOperationException("Invalid Accounts:Cap");

    internal async Task<T> RunAsync<T>(CatalogDb db, Func<Task<T>> operation, CancellationToken cancellation)
    {
        await gate.WaitAsync(cancellation);
        try
        {
            await using var tx = await db.Database.BeginTransactionAsync(cancellation);
            // PostgreSQL serializes writes to users even across API replicas; SQLite tests
            // use the process gate. Readers remain available.
            if (db.Database.IsNpgsql())
                await db.Database.ExecuteSqlRawAsync("LOCK TABLE identity.users IN SHARE ROW EXCLUSIVE MODE", cancellation);
            var result = await operation();
            await tx.CommitAsync(cancellation);
            return result;
        }
        finally { gate.Release(); }
    }

    internal static IOrderedQueryable<UserAccount> Queue(CatalogDb db) =>
        db.Users.Where(row => row.DisabledAt == null && row.WaitlistedAt != null)
            .OrderBy(row => row.WaitlistedAt).ThenBy(row => row.Id);

    internal async Task<AccountCapacity> ReadAsync(CatalogDb db, CancellationToken cancellation) =>
        new(Cap, await db.Users.CountAsync(row => row.DisabledAt == null && row.WaitlistedAt == null, cancellation),
            await Queue(db).CountAsync(cancellation));

    // Caller holds admission transaction.
    internal async Task<int> AdmitAvailableAsync(CatalogDb db, int requested, CancellationToken cancellation)
    {
        var active = await db.Users.CountAsync(row => row.DisabledAt == null && row.WaitlistedAt == null, cancellation);
        var slots = Math.Min(requested, Math.Max(0, Cap - active));
        if (slots == 0) return 0;
        var next = await Queue(db).Take(slots).ToListAsync(cancellation);
        foreach (var user in next)
            user.WaitlistedAt = null;
        if (next.Count > 0)
            await db.SaveChangesAsync(cancellation);
        return next.Count;
    }
}

internal sealed class AccountAdmissionReconciliation(IServiceScopeFactory scopes, ILogger<AccountAdmissionReconciliation> log)
    : BackgroundService
{
    protected override async Task ExecuteAsync(CancellationToken stoppingToken)
    {
        // Deployment applies migrations before origin starts. Delay first check to
        // avoid competing with readiness/test database initialization.
        using var timer = new PeriodicTimer(TimeSpan.FromMinutes(1));
        while (await timer.WaitForNextTickAsync(stoppingToken))
        {
            try
            {
                using var scope = scopes.CreateScope();
                var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
                var admission = scope.ServiceProvider.GetRequiredService<AccountAdmission>();
                await admission.RunAsync(db, () => admission.AdmitAvailableAsync(db, int.MaxValue, stoppingToken), stoppingToken);
            }
            catch (OperationCanceledException) when (stoppingToken.IsCancellationRequested) { break; }
            catch (Exception) { log.LogWarning("Account admission reconciliation could not complete."); }
        }
    }
}
