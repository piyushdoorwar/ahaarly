using System.Data;
using System.Security.Cryptography;
using System.Text;
using Ahaarly.Api.Catalog;
using Ahaarly.Api.Credits;
using Microsoft.EntityFrameworkCore;
using Npgsql;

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
            if (hash is null) return Results.Json(new { error = "unauthorized" }, statusCode: StatusCodes.Status401Unauthorized);
            return await RunSerializable<IResult>(db, async () =>
            {
                var now = db.Now();
                var session = await db.Sessions.Include(s => s.User).SingleOrDefaultAsync(s => s.TokenHash == hash, ct);
                if (session is null || session.ExpiresAt <= now)
                    return Results.Json(new { error = "unauthorized" }, statusCode: StatusCodes.Status401Unauthorized);
                var existing = await db.Deletions.SingleOrDefaultAsync(d => d.UserId == session.UserId, ct);
                if (existing is { DeletedAt: null } && session.RevokedAt == existing.RequestedAt)
                    return Receipt(existing);
                if (session.RevokedAt is not null)
                    return Results.Json(new { error = "unauthorized" }, statusCode: StatusCodes.Status401Unauthorized);
                return await Request(db, session.User, now, ct);
            }, ct);
        }).RequireRateLimiting("public-auth");

        // GA-L5: browser identity verification does not issue a session or create an account.
        app.MapPost("/api/v1/account/deletion-request", async (GoogleSignInRequest? request,
            GoogleTokenVerifier verifier, AuthNonceStore nonces, CatalogDb db, HttpContext http, CancellationToken ct) =>
        {
            http.Response.Headers.CacheControl = "no-store";
            if (request is null || string.IsNullOrWhiteSpace(request.IdToken)) return Results.BadRequest(new { error = "missing_id_token" });
            GoogleIdentity? identity;
            try { identity = await verifier.VerifyAsync(request.IdToken, ct); }
            catch (HttpRequestException) { return Results.Json(new { error = "auth_provider_unavailable" }, statusCode: 503); }
            if (identity is null || (identity.Nonce is not null && !nonces.TryConsume(identity.Nonce)))
                return Results.Json(new { error = "invalid_google_token" }, statusCode: 401);
            return await RunSerializable<IResult>(db, async () =>
            {
                var user = await db.Users.SingleOrDefaultAsync(u => u.GoogleSub == identity.Sub, ct);
                if (user is null) return Results.NotFound(new { error = "account_not_found" });
                return await Request(db, user, db.Now(), ct);
            }, ct);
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
    internal static Task<string?> Complete(CatalogDb db, Guid reference, CancellationToken ct) =>
        RunSerializable<string?>(db, async () =>
        {
            var row = await db.Deletions.SingleOrDefaultAsync(d => d.Id == reference && d.DeletedAt == null, ct);
            if (row?.UserId is not { } userId) return null;
            var user = await db.Users.SingleOrDefaultAsync(u => u.Id == userId, ct);
            if (user is null || user.DisabledAt != row.RequestedAt) return null;
            var email = user.Email;
            var now = db.Now();
            row.UserId = null;
            row.ReviewedAt = now;
            row.DeletedAt = now;
            // HA-81: forfeit remaining credits, delete AI request records, and unlink accounting/ledger rows.
            await CreditsLedger.ForfeitOnAccountDeletionInTxAsync(db, userId, now, ct);
            // HA-49: vouchers assigned to the address lose it; an unredeemed one is revoked.
            await VoucherService.ReleaseAssignedOnAccountDeletionInTxAsync(db, email, now, ct);
            // PI-25: integrity records go with the account, in the same transaction.
            await PlayIntegrityRetention.DeleteForAccountInTxAsync(db, userId, ct);
            // BL-52: the Play Billing account reference goes; purchase rows stay without the account link.
            await db.PlayAccountRefs.Where(reference => reference.UserId == userId).ExecuteDeleteAsync(ct);
            // FK cascade removes sessions and draft quotas, SetNull unlinks catalog drafts.
            db.Users.Remove(user);
            await db.SaveChangesAsync(ct);
            return email;
        }, ct);

    internal static async Task<T> RunSerializable<T>(CatalogDb db, Func<Task<T>> change, CancellationToken ct)
    {
        for (var attempt = 0; ; attempt++)
        {
            try
            {
                await using var transaction = await db.Database.BeginTransactionAsync(IsolationLevel.Serializable, ct);
                var result = await change();
                await transaction.CommitAsync(ct);
                return result;
            }
            catch (Exception error) when (attempt < 3 && IsAccountWriteConflict(error))
            {
                // Roll back and re-read the winning state before returning a receipt or creating a session.
                db.ChangeTracker.Clear();
                await Task.Delay(TimeSpan.FromMilliseconds(20 << attempt), ct);
            }
        }
    }

    private static bool IsAccountWriteConflict(Exception error)
    {
        // The provider can wrap PostgreSQL failures in EF update and execution exceptions.
        var postgres = error.GetBaseException() as PostgresException;
        return postgres?.SqlState is PostgresErrorCodes.SerializationFailure or PostgresErrorCodes.DeadlockDetected ||
            postgres is { SqlState: PostgresErrorCodes.UniqueViolation,
                ConstraintName: "IX_users_GoogleSub" or "IX_account_deletions_UserId" or "IX_account_deletions_SubjectHash" };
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
