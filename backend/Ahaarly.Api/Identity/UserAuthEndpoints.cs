using Ahaarly.Api.Catalog;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Identity;

internal static class UserAuthEndpoints
{
    internal static void MapUserAuth(this WebApplication app)
    {
        app.MapPost("/api/v1/auth/nonce", (AuthNonceStore nonces, HttpContext http) =>
        {
            http.Response.Headers.CacheControl = "no-store";
            return Results.Ok(new { nonce = nonces.Issue() });
        }).RequireRateLimiting("public-auth")
          .WithMetadata(new Microsoft.AspNetCore.Mvc.RequestSizeLimitAttribute(16 * 1024));

        app.MapPost("/api/v1/auth/google", async (
            GoogleSignInRequest? request,
            GoogleTokenVerifier verifier,
            AuthNonceStore nonces,
            CatalogDb database,
            AccountAdmission admission,
            TimeProvider time,
            HttpContext http,
            CancellationToken cancellation) =>
        {
            http.Response.Headers.CacheControl = "no-store";
            if (request is null || string.IsNullOrWhiteSpace(request.IdToken))
                return Results.BadRequest(new { error = "missing_id_token" });

            GoogleIdentity? identity;
            try
            {
                identity = await verifier.VerifyAsync(request.IdToken, cancellation);
            }
            catch (HttpRequestException)
            {
                return Results.Json(new { error = "auth_provider_unavailable" },
                    statusCode: StatusCodes.Status503ServiceUnavailable);
            }

            if (identity is null || (identity.Nonce is not null && !nonces.TryConsume(identity.Nonce)))
                return Results.Json(new { error = "invalid_google_token" },
                    statusCode: StatusCodes.Status401Unauthorized);

            return await admission.RunAsync<IResult>(database, async () =>
            {
                var now = TruncateToMicroseconds(time.GetUtcNow());
                var subjectHash = AccountDeletionEndpoints.HashSubject(identity.Sub);
                var deletion = await database.Deletions.SingleOrDefaultAsync(row => row.SubjectHash == subjectHash, cancellation);
                if (deletion?.DeletedAt is { } deletedAt && deletedAt <= now.AddDays(-90))
                {
                    database.Deletions.Remove(deletion);
                    deletion = null;
                }
                var user = await database.Users
                    .FirstOrDefaultAsync(entry => entry.GoogleSub == identity.Sub, cancellation);
                // A waitlist check must not silently select a different Google account.
                if (request.ExpectedAccountId is { } expected && user?.Id != expected)
                    return Results.Json(new { error = "waitlist_account_mismatch" }, statusCode: 403);

                if (deletion is { DeletedAt: null })
                {
                    if (user is null || deletion.UserId != user.Id || user.DisabledAt != deletion.RequestedAt)
                        return Results.Conflict(new { error = "deletion_state_conflict" });
                    if (!request.CancelDeletion || request.DeletionReference != deletion.Id)
                        return AccountDeletionEndpoints.Pending(deletion);
                    user.DisabledAt = null;
                    database.Deletions.Remove(deletion);
                    // Capacity and queue queries must see the restored account within this transaction.
                    await database.SaveChangesAsync(cancellation);
                }
                else if (deletion?.DeletedAt is { } completed)
                {
                    if (!request.StartNew || request.DeletionReference != deletion.Id)
                        return Results.Json(new { error = "account_deleted", reference = deletion.Id,
                            deletedAt = completed }, statusCode: 409);
                    if (user is not null)
                        return Results.Conflict(new { error = "deletion_state_conflict" });
                    database.Deletions.Remove(deletion);
                }
                else if (request.CancelDeletion || request.StartNew)
                {
                    return Results.Conflict(new { error = "deletion_state_changed" });
                }

                if (user is null)
                {
                    user = new UserAccount
                    {
                        GoogleSub = identity.Sub,
                        Email = identity.Email,
                        DisplayName = identity.DisplayName,
                        PictureUrl = identity.PictureUrl,
                        LastSeenAt = now,
                        WaitlistedAt = now,
                    };
                    database.Users.Add(user);
                    await database.SaveChangesAsync(cancellation);
                }
                if (user.DisabledAt is not null)
                    return Results.Json(new { error = "account_disabled" }, statusCode: 403);

                await admission.AdmitAvailableAsync(database, int.MaxValue, cancellation);
                if (user.WaitlistedAt is not null)
                {
                    var queue = await AccountAdmission.Queue(database).Select(row => row.Id).ToListAsync(cancellation);
                    return Results.Json(new { error = "waitlisted", accountId = user.Id,
                        position = queue.IndexOf(user.Id) + 1 }, statusCode: 403);
                }

                var isNewUser = user.SignInCount == 0;
                user.Email = identity.Email;
                if (string.IsNullOrWhiteSpace(user.DisplayName))
                    user.DisplayName = identity.DisplayName;
                user.PictureUrl = identity.PictureUrl ?? user.PictureUrl;
                user.SignInCount += 1;
                user.LastSeenAt = now;
                var rawToken = SessionTokens.Create();
                var expiresAt = now + SessionAuthFilter.SessionLifetime;
                database.Sessions.Add(new UserSession
                {
                    UserId = user.Id,
                    TokenHash = SessionTokens.Hash(rawToken)!,
                    LastSeenAt = now,
                    ExpiresAt = expiresAt,
                });
                await database.SaveChangesAsync(cancellation);
                return Results.Ok(new GoogleSignInResponse(rawToken, expiresAt, isNewUser,
                    UserSerialization.ToSummary(user)));
            }, cancellation);
        }).RequireRateLimiting("public-auth")
          .WithMetadata(new Microsoft.AspNetCore.Mvc.RequestSizeLimitAttribute(16 * 1024));

        var authenticated = app.MapGroup("/api/v1")
            .AddEndpointFilter<SessionAuthFilter>();

        authenticated.MapGet("/me", (HttpContext http) =>
        {
            http.Response.Headers.CacheControl = "no-store";
            var auth = SessionAuthFilter.Require(http);
            return Results.Ok(UserSerialization.ToSummary(auth.User));
        }).WithMetadata(new Microsoft.AspNetCore.Mvc.RequestSizeLimitAttribute(16 * 1024));

        authenticated.MapPut("/me/profile", async (
            UpdateProfileRequest? request,
            CatalogDb database,
            TimeProvider time,
            HttpContext http,
            CancellationToken cancellation) =>
        {
            http.Response.Headers.CacheControl = "no-store";
            if (request is null)
                return Results.BadRequest(new { error = "invalid_profile" });

            var auth = SessionAuthFilter.Require(http);
            var now = TruncateToMicroseconds(time.GetUtcNow());

            if (request.DisplayName is not null)
            {
                var trimmed = request.DisplayName.Trim();
                if (trimmed.Length > 200)
                    return Results.BadRequest(new { error = "invalid_display_name" });
                if (trimmed.Length > 0)
                    auth.User.DisplayName = trimmed;
            }

            if (request.Profile is not null)
            {
                if (!request.Profile.IsValid(now.Year))
                    return Results.BadRequest(new { error = "invalid_profile" });
                auth.User.ProfileJson = UserSerialization.SerializeProfile(request.Profile);
            }

            var existingNotices = UserSerialization.DeserializeNotices(auth.User.SeenNoticesJson);
            if (!UserSerialization.TryMergeNotices(existingNotices, request.SeenNotices, out var merged))
                return Results.BadRequest(new { error = "invalid_notices" });

            auth.User.SeenNoticesJson = UserSerialization.SerializeNotices(merged);
            auth.User.LastSeenAt = now;
            await database.SaveChangesAsync(cancellation);

            return Results.Ok(UserSerialization.ToSummary(auth.User));
        }).WithMetadata(new Microsoft.AspNetCore.Mvc.RequestSizeLimitAttribute(16 * 1024));

        authenticated.MapPost("/auth/logout", async (
            CatalogDb database,
            TimeProvider time,
            HttpContext http,
            CancellationToken cancellation) =>
        {
            http.Response.Headers.CacheControl = "no-store";
            var auth = SessionAuthFilter.Require(http);
            auth.Session.RevokedAt = TruncateToMicroseconds(time.GetUtcNow());
            await database.SaveChangesAsync(cancellation);
            return Results.NoContent();
        });

        // GA-13: every session of this account, this phone's included. One UPDATE, so all or none.
        authenticated.MapPost("/auth/logout-all", async (
            CatalogDb database,
            TimeProvider time,
            HttpContext http,
            CancellationToken cancellation) =>
        {
            http.Response.Headers.CacheControl = "no-store";
            var userId = SessionAuthFilter.Require(http).User.Id;
            var now = TruncateToMicroseconds(time.GetUtcNow());
            await database.Sessions.Where(row => row.UserId == userId && row.RevokedAt == null)
                .ExecuteUpdateAsync(update => update.SetProperty(row => row.RevokedAt, now), cancellation);
            return Results.NoContent();
        });
    }

    private static DateTimeOffset TruncateToMicroseconds(DateTimeOffset value) =>
        new(value.Ticks - value.Ticks % 10, TimeSpan.Zero);
}
