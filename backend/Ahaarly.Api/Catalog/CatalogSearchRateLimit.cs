using System.Threading.RateLimiting;
using Ahaarly.Api.Identity;

namespace Ahaarly.Api.Catalog;

/// <summary>SC-29: catalog search per account, so search is not a way to copy the catalog. The day count is kept
/// in PostgreSQL beside the barcode lookup count.</summary>
internal sealed class CatalogSearchRateLimit : IDisposable
{
    private readonly PartitionedRateLimiter<Guid> _minute;

    public CatalogSearchRateLimit(IConfiguration configuration)
    {
        var perMinute = AccountRateLimit.ReadLimit(configuration, "CatalogSearchPerMinute", 10);
        PerDay = AccountRateLimit.ReadLimit(configuration, "CatalogSearchPerDay", 60);
        _minute = PartitionedRateLimiter.Create<Guid, Guid>(id =>
            RateLimitPartition.GetFixedWindowLimiter(id, _ => new FixedWindowRateLimiterOptions
            {
                PermitLimit = perMinute,
                Window = TimeSpan.FromMinutes(1),
                QueueLimit = 0,
                AutoReplenishment = true,
            }));
    }

    internal int PerDay { get; }

    internal RateLimitLease AcquireMinute(Guid accountId) => _minute.AttemptAcquire(accountId);

    public void Dispose() => _minute.Dispose();
}
