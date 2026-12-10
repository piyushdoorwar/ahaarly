using System.Globalization;
using System.Threading.RateLimiting;

namespace Ahaarly.Api.Identity;

internal sealed class AccountRateLimit : IDisposable
{
    private readonly PartitionedRateLimiter<Guid> limiter;

    public AccountRateLimit(IConfiguration configuration)
    {
        var permits = ReadLimit(configuration, "AccountPerMinute", 60);
        limiter = PartitionedRateLimiter.Create<Guid, Guid>(id =>
            RateLimitPartition.GetFixedWindowLimiter(id, _ => new FixedWindowRateLimiterOptions
            {
                PermitLimit = permits,
                Window = TimeSpan.FromMinutes(1),
                QueueLimit = 0,
                AutoReplenishment = true,
            }));
    }

    internal RateLimitLease Acquire(Guid accountId) => limiter.AttemptAcquire(accountId);

    internal static int ReadLimit(IConfiguration configuration, string name, int fallback)
    {
        var limit = configuration.GetValue("RateLimits:" + name, fallback);
        return limit is >= 1 and <= 10000 ? limit
            : throw new InvalidOperationException("Invalid configured rate limit: " + name);
    }

    internal static void SetRetryHeaders(HttpResponse response, RateLimitLease lease)
    {
        var seconds = lease.TryGetMetadata(MetadataName.RetryAfter, out var delay)
            ? Math.Max(1, (int)Math.Ceiling(delay.TotalSeconds)) : 60;
        response.Headers.RetryAfter = seconds.ToString(CultureInfo.InvariantCulture);
        response.Headers.CacheControl = "no-store";
    }

    internal static IResult Rejected(HttpResponse response, RateLimitLease lease)
    {
        SetRetryHeaders(response, lease);
        return Results.Json(new { error = "rate_limited" }, statusCode: StatusCodes.Status429TooManyRequests);
    }

    public void Dispose() => limiter.Dispose();
}
