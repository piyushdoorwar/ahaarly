using System.Data;
using System.Security.Cryptography;
using System.Text;
using Ahaarly.Api.Catalog;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Identity;

internal static class AccountDeletionEndpoints
{
    internal static string HashSubject(string sub) => Convert.ToHexStringLower(SHA256.HashData(Encoding.UTF8.GetBytes(sub)));

    internal static IResult Pending(AccountDeletion row) => Results.Json(new
    {
        error = "deletion_pending", reference = row.Id, requestedAt = row.RequestedAt,
    }, statusCode: StatusCodes.Status403Forbidden);

    private static IResult Receipt(AccountDeletion row) => Results.Ok(new { reference = row.Id, requestedAt = row.RequestedAt });

    internal static void MapAccountDeletion(this WebApplication app)
    {
        // GA-L2: special narrow endpoint permits a retry using a session revoked by this same
        // deletion request. It never grants a session or exposes any account/profile data.
        app.MapPost("/api/v1/me/deletion-request", async (CatalogDb db, HttpContext http, CancellationToken ct) =>
        {
            http.Response.Headers.CacheControl = "no-store";
            var header = http.Request.Headers.Authorization.ToString();
            var hash = header.StartsWith("Bearer ", StringComparison.OrdinalIgnoreCase)
                ? SessionTokens.Hash(header[7..].Trim()) : null;
            if (hash is null) return Results.Unauthorized();
            await using var tx = await db.Database.BeginTransactionAsync(IsolationLevel.Serializable, ct);
            var now = db.Now();
            var session = await db.Sessions.Include(s => s.User).SingleOrDefaultAsync(s => s.TokenHash == hash, ct);
            if (session is null || session.ExpiresAt <= now) return Results.Unauthorized();
            var existing = await db.Deletions.SingleOrDefaultAsync(d => d.UserId == session.UserId, ct);
            if (existing is { DeletedAt: null } && session.RevokedAt == existing.RequestedAt)
                return Receipt(existing);
            if (session.RevokedAt is not null) return Results.Unauthorized();
            var result = await Request(db, session.User, now, ct);
            await tx.CommitAsync(ct);
            return result;
        }).RequireRateLimiting("public-auth");

        // GA-L5: browser identity verification does not issue a session or create an account.
        app.MapPost("/api/v1/account/deletion-request", async (GoogleSignInRequest? request,
            GoogleTokenVerifier verifier, CatalogDb db, HttpContext http, CancellationToken ct) =>
        {
            http.Response.Headers.CacheControl = "no-store";
            if (request is null || string.IsNullOrWhiteSpace(request.IdToken)) return Results.BadRequest(new { error = "missing_id_token" });
            GoogleIdentity? identity;
            try { identity = await verifier.VerifyAsync(request.IdToken, ct); }
            catch (HttpRequestException) { return Results.Json(new { error = "auth_provider_unavailable" }, statusCode: 503); }
            if (identity is null) return Results.Json(new { error = "invalid_google_token" }, statusCode: 401);
            await using var tx = await db.Database.BeginTransactionAsync(IsolationLevel.Serializable, ct);
            var user = await db.Users.SingleOrDefaultAsync(u => u.GoogleSub == identity.Sub, ct);
            if (user is null) return Results.NotFound(new { error = "account_not_found" });
            var result = await Request(db, user, db.Now(), ct);
            await tx.CommitAsync(ct);
            return result;
        }).RequireRateLimiting("public-auth");
    }

    private static async Task<IResult> Request(CatalogDb db, UserAccount user, DateTimeOffset now, CancellationToken ct)
    {
        var existing = await db.Deletions.SingleOrDefaultAsync(d => d.UserId == user.Id, ct);
        if (existing is not null) return Receipt(existing);
        // Do not change an independently disabled account's status or permit it to be reinstated.
        if (user.DisabledAt is not null) return Results.Json(new { error = "account_disabled" }, statusCode: 403);
        var row = new AccountDeletion { UserId = user.Id, SubjectHash = HashSubject(user.GoogleSub), RequestedAt = now };
        db.Deletions.Add(row);
        user.DisabledAt = now;
        var sessions = await db.Sessions.Where(s => s.UserId == user.Id && s.RevokedAt == null).ToListAsync(ct);
        foreach (var session in sessions) session.RevokedAt = now;
        await db.SaveChangesAsync(ct);
        return Receipt(row);
    }

    // GA-L3: invoked exclusively by the allowlisted operator's confirmed POST.
    internal static async Task<string?> Complete(CatalogDb db, Guid reference, CancellationToken ct)
    {
        await using var tx = await db.Database.BeginTransactionAsync(IsolationLevel.Serializable, ct);
        var row = await db.Deletions.SingleOrDefaultAsync(d => d.Id == reference && d.DeletedAt == null, ct);
        if (row?.UserId is not { } userId) return null;
        var user = await db.Users.SingleOrDefaultAsync(u => u.Id == userId, ct);
        if (user is null || user.DisabledAt != row.RequestedAt) return null;
        var email = user.Email;
        var now = db.Now();
        row.UserId = null;
        row.ReviewedAt = now;
        row.DeletedAt = now;
        // FK cascade removes sessions and draft quotas, SetNull unlinks catalog drafts.
        db.Users.Remove(user);
        await db.SaveChangesAsync(ct);
        await tx.CommitAsync(ct);
        return email;
    }
}

/** GA-L7: purge expired minimal deletion records even when a user never signs in again. */
internal sealed class DeletionRetention(IServiceScopeFactory scopes, ILogger<DeletionRetention> logger) : BackgroundService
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
                var cutoff = db.Now().AddDays(-90);
                await db.Deletions.Where(d => d.DeletedAt != null && d.DeletedAt <= cutoff)
                    .ExecuteDeleteAsync(stoppingToken);
            }
            catch (OperationCanceledException) when (stoppingToken.IsCancellationRequested) { return; }
            catch (Exception) { logger.LogWarning("Account deletion retention cleanup failed."); }
        } while (await timer.WaitForNextTickAsync(stoppingToken));
    }
}
