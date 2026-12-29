using System.IdentityModel.Tokens.Jwt;
using System.Net;
using System.Net.Http.Headers;
using System.Net.Http.Json;
using System.Security.Claims;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using Ahaarly.Api.Catalog;
using Ahaarly.Api.Identity;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.DependencyInjection;
using Microsoft.IdentityModel.Protocols;
using Microsoft.IdentityModel.Tokens;

namespace Ahaarly.Api.Tests;

public sealed class GoogleAuthTests
{
    internal const string WebClientId =
        "362336860135-t916ki1gq06j0uqjff09rs9fj1gvlcp0.apps.googleusercontent.com";

    [Fact]
    public async Task GA_01_verifies_google_id_token_and_rejects_unverified_invalid_or_rate_limited_requests()
    {
        using var googleKeys = new TestGoogleIssuer();
        await using var harness = await TestOrigin.CreateAsync(googleIssuer: googleKeys);
        using var client = harness.Factory.CreateClient();

        var missing = await client.PostAsJsonAsync("/api/v1/auth/google", new { idToken = "" });
        Assert.Equal(HttpStatusCode.BadRequest, missing.StatusCode);

        var unverified = await client.PostAsJsonAsync("/api/v1/auth/google",
            new { idToken = googleKeys.MintIdToken("sub-1", "a@example.com", emailVerified: false) });
        Assert.Equal(HttpStatusCode.Unauthorized, unverified.StatusCode);

        var wrongAud = await client.PostAsJsonAsync("/api/v1/auth/google",
            new { idToken = googleKeys.MintIdToken("sub-1", "a@example.com", audience: "other-client.apps.googleusercontent.com") });
        Assert.Equal(HttpStatusCode.Unauthorized, wrongAud.StatusCode);

        var wrongIssuer = await client.PostAsJsonAsync("/api/v1/auth/google",
            new { idToken = googleKeys.MintIdToken("sub-1", "a@example.com", issuer: "https://evil.example.com") });
        Assert.Equal(HttpStatusCode.Unauthorized, wrongIssuer.StatusCode);

        var expired = await client.PostAsJsonAsync("/api/v1/auth/google",
            new { idToken = googleKeys.MintIdToken("sub-1", "a@example.com", expiresOffset: TimeSpan.FromMinutes(-10)) });
        Assert.Equal(HttpStatusCode.Unauthorized, expired.StatusCode);

        var symmetricKey = new SymmetricSecurityKey(Encoding.UTF8.GetBytes("0123456789abcdef0123456789abcdef"));
        var hsToken = new JwtSecurityTokenHandler().WriteToken(new JwtSecurityToken(
            issuer: "https://accounts.google.com",
            audience: WebClientId,
            claims: [new Claim("sub", "sub-1"), new Claim("email", "a@example.com"), new Claim("email_verified", "true")],
            notBefore: DateTime.UtcNow.AddMinutes(-1),
            expires: DateTime.UtcNow.AddMinutes(10),
            signingCredentials: new SigningCredentials(symmetricKey, SecurityAlgorithms.HmacSha256)));
        var hsRes = await client.PostAsJsonAsync("/api/v1/auth/google", new { idToken = hsToken });
        Assert.Equal(HttpStatusCode.Unauthorized, hsRes.StatusCode);

        var ok = await client.PostAsJsonAsync("/api/v1/auth/google",
            new { idToken = googleKeys.MintIdToken("sub-valid", "user@example.com", issuer: "accounts.google.com") });
        Assert.Equal(HttpStatusCode.OK, ok.StatusCode);
        Assert.Equal("no-store", ok.Headers.CacheControl?.ToString());

        for (var i = 0; i < 20; i++)
        {
            using var req = new HttpRequestMessage(HttpMethod.Post, "/api/v1/auth/google")
            {
                Content = JsonContent.Create(new { idToken = "" }),
            };
            req.Headers.Add("CF-Connecting-IP", "203.0.113.77");
            using var res = await client.SendAsync(req);
            Assert.Equal(HttpStatusCode.BadRequest, res.StatusCode);
        }

        using var throttled = new HttpRequestMessage(HttpMethod.Post, "/api/v1/auth/google")
        {
            Content = JsonContent.Create(new { idToken = "" }),
        };
        throttled.Headers.Add("CF-Connecting-IP", "203.0.113.77");
        using var rejection = await client.SendAsync(throttled);
        Assert.Equal(HttpStatusCode.TooManyRequests, rejection.StatusCode);
        Assert.Equal("rate_limited", (await rejection.Content.ReadFromJsonAsync<JsonElement>()).GetProperty("error").GetString());
        Assert.InRange(rejection.Headers.RetryAfter!.Delta!.Value.TotalSeconds, 1, 60);
        Assert.Equal("no-store", rejection.Headers.CacheControl?.ToString());
    }

    [Fact]
    public async Task GA_02_distinguishes_signup_from_returning_user_hashes_sessions_and_restores_profile_and_notices()
    {
        using var googleKeys = new TestGoogleIssuer();
        await using var harness = await TestOrigin.CreateAsync(googleIssuer: googleKeys);
        using var client = harness.Factory.CreateClient();

        var firstRes = await client.PostAsJsonAsync("/api/v1/auth/google", new
        {
            idToken = googleKeys.MintIdToken("google-sub-42", "asha@example.com", name: "Asha Rao",
                picture: "https://lh3.googleusercontent.com/a/avatar"),
        });
        Assert.Equal(HttpStatusCode.OK, firstRes.StatusCode);
        var first = await firstRes.Content.ReadFromJsonAsync<JsonElement>();
        Assert.True(first.GetProperty("isNewUser").GetBoolean());
        var token1 = first.GetProperty("sessionToken").GetString()!;
        Assert.True(token1.Length >= 42);
        Assert.Equal("Asha Rao", first.GetProperty("user").GetProperty("displayName").GetString());

        // Verify raw token is never stored in database — only SHA-256 hex digest.
        using (var scope = harness.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var stored = await db.Sessions.SingleAsync();
            Assert.NotEqual(token1, stored.TokenHash);
            Assert.Equal(SessionTokens.Hash(token1), stored.TokenHash);
        }

        client.DefaultRequestHeaders.Authorization = new AuthenticationHeaderValue("Bearer", token1);
        var updateRes = await client.PutAsJsonAsync("/api/v1/me/profile", new
        {
            displayName = "Asha",
            profile = new
            {
                birthYear = 1995,
                sex = "female",
                goal = "maintain",
                calorieTarget = 2000,
                proteinTarget = 110,
                fluidsTarget = 2500,
                stepsTarget = 9000,
                notes = "Vegetarian, home-cooked lunches",
            },
            seenNotices = new[] { "welcome_v1", "nutrition_prompt_v1" },
        });
        Assert.Equal(HttpStatusCode.OK, updateRes.StatusCode);

        // Returning sign-in (e.g. reinstall on a new phone) preserves custom DisplayName, Profile, and SeenNotices.
        using var freshDevice = harness.Factory.CreateClient();
        var secondRes = await freshDevice.PostAsJsonAsync("/api/v1/auth/google", new
        {
            idToken = googleKeys.MintIdToken("google-sub-42", "asha.new@example.com", name: "Asha Google Name"),
        });
        Assert.Equal(HttpStatusCode.OK, secondRes.StatusCode);
        var second = await secondRes.Content.ReadFromJsonAsync<JsonElement>();
        Assert.False(second.GetProperty("isNewUser").GetBoolean());
        var user = second.GetProperty("user");
        Assert.Equal("asha.new@example.com", user.GetProperty("email").GetString());
        Assert.Equal("Asha", user.GetProperty("displayName").GetString());
        Assert.Equal(2000, user.GetProperty("profile").GetProperty("calorieTarget").GetInt32());
        var notices = user.GetProperty("seenNotices").EnumerateArray().Select(x => x.GetString()!).ToArray();
        Assert.Equal(["welcome_v1", "nutrition_prompt_v1"], notices);
    }

    [Fact]
    public async Task GA_13_logout_all_refuses_every_phone_of_this_account_and_no_other()
    {
        using var googleKeys = new TestGoogleIssuer();
        await using var harness = await TestOrigin.CreateAsync(googleIssuer: googleKeys);

        async Task<HttpClient> SignIn(string subject)
        {
            var client = harness.Factory.CreateClient();
            using var response = await client.PostAsJsonAsync("/api/v1/auth/google",
                new { idToken = googleKeys.MintIdToken(subject, subject + "@example.com") });
            var login = await response.Content.ReadFromJsonAsync<JsonElement>();
            client.DefaultRequestHeaders.Authorization =
                new AuthenticationHeaderValue("Bearer", login.GetProperty("sessionToken").GetString());
            return client;
        }

        using var thisPhone = await SignIn("sub-phones");
        using var lostPhone = await SignIn("sub-phones");
        using var otherAccount = await SignIn("sub-other");

        using var anonymous = harness.Factory.CreateClient();
        Assert.Equal(HttpStatusCode.Unauthorized, (await anonymous.PostAsync("/api/v1/auth/logout-all", null)).StatusCode);
        Assert.Equal(HttpStatusCode.OK, (await lostPhone.GetAsync("/api/v1/me")).StatusCode);

        using var done = await thisPhone.PostAsync("/api/v1/auth/logout-all", null);
        Assert.Equal(HttpStatusCode.NoContent, done.StatusCode);
        Assert.Equal("no-store", done.Headers.CacheControl?.ToString());
        Assert.Equal(HttpStatusCode.Unauthorized, (await thisPhone.GetAsync("/api/v1/me")).StatusCode);
        Assert.Equal(HttpStatusCode.Unauthorized, (await lostPhone.GetAsync("/api/v1/me")).StatusCode);
        Assert.Equal(HttpStatusCode.OK, (await otherAccount.GetAsync("/api/v1/me")).StatusCode);

        // Signing in again starts a new session as usual; the old ones stay refused.
        using var again = await SignIn("sub-phones");
        Assert.Equal(HttpStatusCode.OK, (await again.GetAsync("/api/v1/me")).StatusCode);
        Assert.Equal(HttpStatusCode.Unauthorized, (await lostPhone.GetAsync("/api/v1/me")).StatusCode);
    }

    [Fact]
    public async Task GA_03_handles_sliding_session_expiry_validation_logout_and_disabled_accounts()
    {
        var clock = new ManualTimeProvider(new DateTimeOffset(2026, 12, 7, 12, 0, 0, TimeSpan.Zero));
        using var googleKeys = new TestGoogleIssuer(clock);
        await using var harness = await TestOrigin.CreateAsync(googleIssuer: googleKeys, timeProvider: clock);
        using var client = harness.Factory.CreateClient();

        Assert.Equal(HttpStatusCode.Unauthorized, (await client.GetAsync("/api/v1/me")).StatusCode);

        var login = await (await client.PostAsJsonAsync("/api/v1/auth/google",
            new { idToken = googleKeys.MintIdToken("sub-slide", "slide@example.com") }))
            .Content.ReadFromJsonAsync<JsonElement>();
        var token = login.GetProperty("sessionToken").GetString()!;
        var initialExpiry = login.GetProperty("expiresAt").GetDateTimeOffset();

        client.DefaultRequestHeaders.Authorization = new AuthenticationHeaderValue("Bearer", token);
        Assert.Equal(HttpStatusCode.BadRequest, (await client.PutAsJsonAsync("/api/v1/me/profile",
            new { profile = new { birthYear = 1750 } })).StatusCode);
        Assert.Equal(HttpStatusCode.BadRequest, (await client.PutAsJsonAsync("/api/v1/me/profile",
            new { seenNotices = new[] { "INVALID SPACE!" } })).StatusCode);

        // Advance 35 days (< 60 days remaining) -> /api/v1/me slides expiry out by 90 days from current clock.
        clock.Advance(TimeSpan.FromDays(35));
        Assert.Equal(HttpStatusCode.OK, (await client.GetAsync("/api/v1/me")).StatusCode);
        using (var scope = harness.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var session = await db.Sessions.SingleAsync();
            Assert.True(session.ExpiresAt > initialExpiry.AddDays(30));
        }

        // Logout revokes the session immediately.
        Assert.Equal(HttpStatusCode.NoContent, (await client.PostAsync("/api/v1/auth/logout", null)).StatusCode);
        Assert.Equal(HttpStatusCode.Unauthorized, (await client.GetAsync("/api/v1/me")).StatusCode);

        // New login, then account disabled -> 403 on both session calls and new sign-in attempts.
        using var client2 = harness.Factory.CreateClient();
        var login2 = await (await client2.PostAsJsonAsync("/api/v1/auth/google",
            new { idToken = googleKeys.MintIdToken("sub-slide", "slide@example.com") }))
            .Content.ReadFromJsonAsync<JsonElement>();
        var token2 = login2.GetProperty("sessionToken").GetString()!;
        client2.DefaultRequestHeaders.Authorization = new AuthenticationHeaderValue("Bearer", token2);

        using (var scope = harness.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var account = await db.Users.SingleAsync();
            account.DisabledAt = clock.GetUtcNow();
            await db.SaveChangesAsync();
        }

        Assert.Equal(HttpStatusCode.Forbidden, (await client2.GetAsync("/api/v1/me")).StatusCode);
        Assert.Equal(HttpStatusCode.Forbidden, (await client2.GetAsync("/api/v1/products/1234567890128")).StatusCode);
        Assert.Equal(HttpStatusCode.Forbidden, (await client2.PostAsJsonAsync("/api/v1/auth/google",
            new { idToken = googleKeys.MintIdToken("sub-slide", "slide@example.com") })).StatusCode);
    }
}

internal sealed class TestGoogleIssuer : IGoogleJwksRetriever, IDisposable
{
    private readonly RSA rsa = RSA.Create(2048);
    private readonly RsaSecurityKey signingKey;
    private readonly TimeProvider clock;
    private readonly string jwksJson;

    internal TestGoogleIssuer(TimeProvider? timeProvider = null)
    {
        clock = timeProvider ?? TimeProvider.System;
        signingKey = new RsaSecurityKey(rsa) { KeyId = "google-test-kid-1" };
        var publicKey = new RsaSecurityKey(rsa.ExportParameters(includePrivateParameters: false))
        {
            KeyId = signingKey.KeyId,
        };
        var jwk = JsonWebKeyConverter.ConvertFromRSASecurityKey(publicKey);
        jwksJson = JsonSerializer.Serialize(new { keys = new[] { jwk } });
    }

    public IDocumentRetriever Retriever => new FixedRetriever(jwksJson);

    internal string MintIdToken(
        string sub = "google-user-1",
        string email = "tester@example.com",
        string name = "Test User",
        string? picture = null,
        bool emailVerified = true,
        string issuer = "https://accounts.google.com",
        string audience = GoogleAuthTests.WebClientId,
        TimeSpan? expiresOffset = null)
    {
        var now = clock.GetUtcNow().UtcDateTime;
        var expires = now + (expiresOffset ?? TimeSpan.FromHours(1));
        var notBefore = expires > now ? now.AddMinutes(-1) : expires.AddMinutes(-5);
        var claims = new List<Claim>
        {
            new("sub", sub),
            new("email", email),
            new("email_verified", emailVerified ? "true" : "false"),
            new("name", name),
        };
        if (picture is not null)
            claims.Add(new Claim("picture", picture));

        var token = new JwtSecurityToken(
            issuer: issuer,
            audience: audience,
            claims: claims,
            notBefore: notBefore,
            expires: expires,
            signingCredentials: new SigningCredentials(signingKey, SecurityAlgorithms.RsaSha256));
        return new JwtSecurityTokenHandler().WriteToken(token);
    }

    public void Dispose() => rsa.Dispose();

    private sealed class FixedRetriever(string document) : IDocumentRetriever
    {
        public Task<string> GetDocumentAsync(string address, CancellationToken cancel) =>
            Task.FromResult(document);
    }
}
