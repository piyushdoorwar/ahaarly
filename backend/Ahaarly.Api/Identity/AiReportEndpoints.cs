using System.Threading.RateLimiting;
using Ahaarly.Api.Catalog;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Identity;

internal sealed record ReplyReportRequest(Guid Id, string? Reply, string? Reason, string? Comment,
    string? Model, string? PromptVersion, string? AppVersion);

internal static class ReportRules
{
    private static readonly HashSet<string> Reasons = ["offensive", "unsafe_health", "misleading", "other"];
    internal static bool HasCredential(string? value) => value?.Contains("sk-ant-", StringComparison.OrdinalIgnoreCase) == true;
    internal static bool Valid(ReplyReportRequest request) =>
        request.Id != Guid.Empty && request.Reply is { Length: > 0 and <= 65536 } &&
        !string.IsNullOrWhiteSpace(request.Reply) && request.Reason is not null && Reasons.Contains(request.Reason) &&
        request.Comment?.Length is not > 500 && request.Model?.Length is not > 200 &&
        request.PromptVersion?.Length is not > 100 && request.AppVersion is { Length: > 0 and <= 100 } &&
        !new[] { request.Reply, request.Comment, request.Model, request.PromptVersion, request.AppVersion }.Any(HasCredential);
}

// RP-03: authenticated account partition, never IP or session token. In-memory windows expire;
// this is abuse throttling, not a durable usage quota.
internal sealed class ReportRateLimit : IDisposable
{
    private readonly PartitionedRateLimiter<Guid> limiter = PartitionedRateLimiter.Create<Guid, Guid>(id =>
        RateLimitPartition.GetFixedWindowLimiter(id, _ => new FixedWindowRateLimiterOptions
        {
            PermitLimit = 5, Window = TimeSpan.FromMinutes(1), QueueLimit = 0, AutoReplenishment = true,
        }));
    internal RateLimitLease Acquire(Guid id) => limiter.AttemptAcquire(id);
    public void Dispose() => limiter.Dispose();
}

internal static class AiReportEndpoints
{
    internal static void MapAiReports(this WebApplication app)
    {
        app.MapPost("/api/v1/reports", async (ReplyReportRequest request, HttpContext http, CatalogDb db,
            ReportRateLimit limit, CancellationToken ct) =>
        {
            http.Response.Headers.CacheControl = "no-store";
            var user = SessionAuthFilter.Require(http).User.Id;
            if (!ReportRules.Valid(request)) return Results.BadRequest(new { error = "invalid_report" });
            using var lease = limit.Acquire(user);
            if (!lease.IsAcquired)
            {
                // PB-10: every limit says when to retry.
                AccountRateLimit.SetRetryHeaders(http.Response, lease);
                return Results.Json(new { error = "report_rate_limit" }, statusCode: StatusCodes.Status429TooManyRequests);
            }
            // Repeated request IDs return no report data, including after moderation.
            if (await db.Reports.AnyAsync(row => row.Id == request.Id, ct)) return Results.NoContent();
            db.Reports.Add(new AiReplyReport
            {
                Id = request.Id, ReporterId = user, Reply = request.Reply!, Reason = request.Reason!,
                Comment = request.Comment, Model = request.Model, PromptVersion = request.PromptVersion,
                AppVersion = request.AppVersion!,
            });
            try { await db.SaveChangesAsync(ct); }
            catch (DbUpdateException)
            {
                // Concurrent retry: only accept a confirmed duplicate, not arbitrary database errors.
                if (!await db.Reports.AsNoTracking().AnyAsync(row => row.Id == request.Id, ct)) throw;
            }
            return Results.NoContent();
        }).AddEndpointFilter<SessionAuthFilter>()
          .WithMetadata(new Microsoft.AspNetCore.Mvc.RequestSizeLimitAttribute(16 * 1024)); // Account limits only; sign-in keeps its own IP bucket.
    }
}

internal sealed class ReportRetention(IServiceScopeFactory scopes, ILogger<ReportRetention> logger) : BackgroundService
{
    protected override async Task ExecuteAsync(CancellationToken stoppingToken)
    {
        using var timer = new PeriodicTimer(TimeSpan.FromDays(1));
        do
        {
            try
            {
                using var scope = scopes.CreateScope();
                var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
                var cutoff = db.Now().AddDays(-180);
                await db.Reports.Where(row => row.ReviewedAt != null && row.ReviewedAt <= cutoff)
                    .ExecuteDeleteAsync(stoppingToken);
            }
            catch (OperationCanceledException) when (stoppingToken.IsCancellationRequested) { return; }
            catch (Exception) { logger.LogWarning("AI report retention cleanup failed."); }
        } while (await timer.WaitForNextTickAsync(stoppingToken));
    }
}
