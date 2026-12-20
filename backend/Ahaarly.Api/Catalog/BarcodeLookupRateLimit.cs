using System.Threading.RateLimiting;
using Ahaarly.Api.Identity;

namespace Ahaarly.Api.Catalog;

/// <summary>
/// SEC-01 / SC-14: per-account limits on the exact-barcode lookup, so no signed-in account can
/// enumerate the catalog. The minute window is in memory (like the other account limiters);
/// the IST-day count is the existing per-account counter (counts only, no barcode stored).
/// </summary>
internal sealed class BarcodeLookupRateLimit : IDisposable
{
    private readonly PartitionedRateLimiter<Guid> _minute;

    public BarcodeLookupRateLimit(IConfiguration configuration)
    {
        var perMinute = AccountRateLimit.ReadLimit(configuration, "BarcodeLookupPerMinute", 30);
        PerDay = AccountRateLimit.ReadLimit(configuration, "BarcodeLookupPerDay", 600);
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
