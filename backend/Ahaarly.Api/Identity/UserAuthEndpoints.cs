using Ahaarly.Api.Catalog;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Identity;

internal static class UserAuthEndpoints
{
    internal static void MapUserAuth(this WebApplication app)
    {
        app.MapPost("/api/v1/auth/google", async (
            GoogleSignInRequest? request,
            GoogleTokenVerifier verifier,
            CatalogDb database,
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

            if (identity is null)
                return Results.Json(new { error = "invalid_google_token" },
                    statusCode: StatusCodes.Status401Unauthorized);

            var now = TruncateToMicroseconds(time.GetUtcNow());
            var user = await database.Users
                .FirstOrDefaultAsync(entry => entry.GoogleSub == identity.Sub, cancellation);

            var isNewUser = false;
            if (user is null)
            {
                isNewUser = true;
                user = new UserAccount
                {
                    Id = Guid.NewGuid(),
                    GoogleSub = identity.Sub,
                    Email = identity.Email,
                    DisplayName = identity.DisplayName,
                    PictureUrl = identity.PictureUrl,
                    SignInCount = 1,
                    CreatedAt = now,
                    LastSeenAt = now,
                };
                database.Users.Add(user);
            }
            else
            {
                if (user.DisabledAt is not null)
                    return Results.Json(new { error = "account_disabled" },
                        statusCode: StatusCodes.Status403Forbidden);

                user.Email = identity.Email;
                if (string.IsNullOrWhiteSpace(user.DisplayName))
                    user.DisplayName = identity.DisplayName;
                user.PictureUrl = identity.PictureUrl ?? user.PictureUrl;
                user.SignInCount += 1;
                user.LastSeenAt = now;
            }

            var rawToken = SessionTokens.Create();
            var expiresAt = now + SessionAuthFilter.SessionLifetime;
            database.Sessions.Add(new UserSession
            {
                Id = Guid.NewGuid(),
                UserId = user.Id,
                TokenHash = SessionTokens.Hash(rawToken)!,
                CreatedAt = now,
                LastSeenAt = now,
                ExpiresAt = expiresAt,
            });
            await database.SaveChangesAsync(cancellation);

            return Results.Ok(new GoogleSignInResponse(
                rawToken,
                expiresAt,
                isNewUser,
                UserSerialization.ToSummary(user)));
        }).RequireRateLimiting("public-auth");

        var authenticated = app.MapGroup("/api/v1")
            .AddEndpointFilter<SessionAuthFilter>();

        authenticated.MapGet("/me", (HttpContext http) =>
        {
            http.Response.Headers.CacheControl = "no-store";
            var auth = SessionAuthFilter.Require(http);
            return Results.Ok(UserSerialization.ToSummary(auth.User));
        });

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
        });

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
    }

    private static DateTimeOffset TruncateToMicroseconds(DateTimeOffset value) =>
        new(value.Ticks - value.Ticks % 10, TimeSpan.Zero);
}
