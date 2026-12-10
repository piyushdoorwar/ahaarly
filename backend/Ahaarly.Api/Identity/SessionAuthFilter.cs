using Ahaarly.Api.Catalog;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Identity;

internal sealed record AuthenticatedContext(UserAccount User, UserSession Session);

internal sealed class SessionAuthFilter(CatalogDb database, TimeProvider time, AccountRateLimit limits) : IEndpointFilter
{
    internal static readonly TimeSpan SessionLifetime = TimeSpan.FromDays(90);
    private static readonly TimeSpan SlidingRefreshThreshold = TimeSpan.FromDays(60);
    private static readonly TimeSpan ActivityTouchInterval = TimeSpan.FromMinutes(5);
    private const string ContextKey = "ahaarly.authenticated";

    public async ValueTask<object?> InvokeAsync(EndpointFilterInvocationContext context, EndpointFilterDelegate next)
    {
        var http = context.HttpContext;
        var token = ExtractBearer(http.Request.Headers.Authorization.ToString());
        var hash = SessionTokens.Hash(token);
        if (hash is null)
            return Unauthorized(http);

        var now = time.GetUtcNow();
        var session = await database.Sessions
            .Include(entry => entry.User)
            .FirstOrDefaultAsync(entry => entry.TokenHash == hash, http.RequestAborted);
        if (session is null || session.RevokedAt is not null || session.ExpiresAt <= now)
            return Unauthorized(http);

        if (session.User.WaitlistedAt is not null)
            return Unauthorized(http);

        if (session.User.DisabledAt is not null)
        {
            http.Response.Headers.CacheControl = "no-store";
            return Results.Json(new { error = "account_disabled" }, statusCode: StatusCodes.Status403Forbidden);
        }

        // PB-10: reject before activity writes or endpoint execution.
        using var lease = limits.Acquire(session.UserId);
        if (!lease.IsAcquired)
            return AccountRateLimit.Rejected(http.Response, lease);

        var shouldExtend = session.ExpiresAt - now < SlidingRefreshThreshold;
        var shouldTouch = now - session.LastSeenAt >= ActivityTouchInterval;
        if (shouldExtend || shouldTouch)
        {
            session.LastSeenAt = now;
            session.User.LastSeenAt = now;
            if (shouldExtend)
                session.ExpiresAt = now + SessionLifetime;
            await database.SaveChangesAsync(http.RequestAborted);
        }

        http.Items[ContextKey] = new AuthenticatedContext(session.User, session);
        return await next(context);
    }

    internal static AuthenticatedContext Require(HttpContext http) =>
        http.Items.TryGetValue(ContextKey, out var value) && value is AuthenticatedContext auth
            ? auth
            : throw new InvalidOperationException("Missing authenticated session context.");

    private static string? ExtractBearer(string header)
    {
        const string prefix = "Bearer ";
        return header.StartsWith(prefix, StringComparison.OrdinalIgnoreCase)
            ? header[prefix.Length..].Trim()
            : null;
    }

    private static IResult Unauthorized(HttpContext http)
    {
        http.Response.Headers.CacheControl = "no-store";
        return Results.Json(new { error = "unauthorized" }, statusCode: StatusCodes.Status401Unauthorized);
    }
}
