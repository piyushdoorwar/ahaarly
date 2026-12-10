using System.Net;
using System.Net.Http.Headers;
using System.Net.Http.Json;
using System.Text.Json;
using Ahaarly.Api.Catalog;
using Ahaarly.Api.Identity;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.DependencyInjection;
using Npgsql;

namespace Ahaarly.Api.Tests;

public sealed class AccountDeletionTests
{
    [Fact]
    public async Task GA_L2_database_retry_discards_state_from_a_failed_transaction()
    {
        await using var harness = await TestOrigin.CreateAsync();
        using var scope = harness.Factory.Services.CreateScope();
        var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
        var attempts = 0;
        var result = await AccountDeletionEndpoints.RunSerializable(db, () =>
        {
            if (++attempts == 1)
            {
                db.Deletions.Add(new AccountDeletion { SubjectHash = "from-rolled-back-attempt" });
                throw new InvalidOperationException("Execution failed", new DbUpdateException("Update failed",
                    new PostgresException("Serialization failure", "ERROR", "ERROR", PostgresErrorCodes.SerializationFailure)));
            }
            Assert.Empty(db.ChangeTracker.Entries());
            return Task.FromResult(attempts);
        }, CancellationToken.None);
        Assert.Equal(2, result);
    }

    [Fact]
    public async Task GA_L2_GA_L5_GA_L6_request_suspends_revokes_is_idempotent_and_cancellation_restores_account()
    {
        using var issuer = new TestGoogleIssuer();
        await using var harness = await TestOrigin.CreateAsync(googleIssuer: issuer);
        using var client = harness.Factory.CreateClient();
        var idToken = issuer.MintIdToken("deletion-test-sub", "deletion@example.com");
        var login = await (await client.PostAsJsonAsync("/api/v1/auth/google", new { idToken })).Content.ReadFromJsonAsync<JsonElement>();
        var originalId = login.GetProperty("user").GetProperty("id").GetGuid();
        client.DefaultRequestHeaders.Authorization = new AuthenticationHeaderValue("Bearer", login.GetProperty("sessionToken").GetString());
        var first = await client.PostAsync("/api/v1/me/deletion-request", null);
        Assert.Equal(HttpStatusCode.OK, first.StatusCode);
        var reference = (await first.Content.ReadFromJsonAsync<JsonElement>()).GetProperty("reference").GetGuid();
        var retry = await client.PostAsync("/api/v1/me/deletion-request", null);
        Assert.Equal(reference, (await retry.Content.ReadFromJsonAsync<JsonElement>()).GetProperty("reference").GetGuid());
        Assert.Equal(HttpStatusCode.Unauthorized, (await client.GetAsync("/api/v1/me")).StatusCode);
        var web = await client.PostAsJsonAsync("/api/v1/account/deletion-request", new { idToken });
        Assert.Equal(reference, (await web.Content.ReadFromJsonAsync<JsonElement>()).GetProperty("reference").GetGuid());
        var pending = await client.PostAsJsonAsync("/api/v1/auth/google", new { idToken });
        Assert.Equal(HttpStatusCode.Forbidden, pending.StatusCode);
        Assert.Equal("deletion_pending", (await pending.Content.ReadFromJsonAsync<JsonElement>()).GetProperty("error").GetString());
        var cancel = await client.PostAsJsonAsync("/api/v1/auth/google", new { idToken, cancelDeletion = true, deletionReference = reference });
        Assert.Equal(HttpStatusCode.OK, cancel.StatusCode);
        Assert.Equal(originalId, (await cancel.Content.ReadFromJsonAsync<JsonElement>()).GetProperty("user").GetProperty("id").GetGuid());
    }

    [Fact]
    public async Task GA_L3_GA_L7_completed_deletion_removes_account_and_requires_explicit_restart()
    {
        using var issuer = new TestGoogleIssuer();
        await using var harness = await TestOrigin.CreateAsync(googleIssuer: issuer);
        using var client = harness.Factory.CreateClient();
        var idToken = issuer.MintIdToken("deleted-test-sub", "deleted@example.com");
        var login = await (await client.PostAsJsonAsync("/api/v1/auth/google", new { idToken })).Content.ReadFromJsonAsync<JsonElement>();
        var originalId = login.GetProperty("user").GetProperty("id").GetGuid();
        var request = await client.PostAsJsonAsync("/api/v1/account/deletion-request", new { idToken });
        var reference = (await request.Content.ReadFromJsonAsync<JsonElement>()).GetProperty("reference").GetGuid();
        using (var scope = harness.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            Assert.Equal("deleted@example.com", await AccountDeletionEndpoints.Complete(db, reference, CancellationToken.None));
            Assert.Empty(await db.Users.ToListAsync());
            Assert.Empty(await db.Sessions.ToListAsync());
            var tombstone = await db.Deletions.SingleAsync();
            Assert.Null(tombstone.UserId);
            Assert.Equal(AccountDeletionEndpoints.HashSubject("deleted-test-sub"), tombstone.SubjectHash);
            Assert.NotNull(tombstone.DeletedAt);
        }
        var blocked = await client.PostAsJsonAsync("/api/v1/auth/google", new { idToken });
        Assert.Equal(HttpStatusCode.Conflict, blocked.StatusCode);
        var restart = await client.PostAsJsonAsync("/api/v1/auth/google", new { idToken, startNew = true, deletionReference = reference });
        Assert.Equal(HttpStatusCode.OK, restart.StatusCode);
        var result = await restart.Content.ReadFromJsonAsync<JsonElement>();
        Assert.True(result.GetProperty("isNewUser").GetBoolean());
        Assert.NotEqual(originalId, result.GetProperty("user").GetProperty("id").GetGuid());
    }

    [Fact]
    public async Task GA_L5_invalid_token_and_rate_limit_do_not_create_account()
    {
        using var issuer = new TestGoogleIssuer();
        await using var harness = await TestOrigin.CreateAsync(googleIssuer: issuer);
        using var client = harness.Factory.CreateClient();
        var invalid = await client.PostAsJsonAsync("/api/v1/account/deletion-request",
            new { idToken = issuer.MintIdToken("invalid-deletion-sub", "invalid@example.com", emailVerified: false) });
        Assert.Equal(HttpStatusCode.Unauthorized, invalid.StatusCode);
        for (var i = 0; i < 20; i++)
        {
            using var req = new HttpRequestMessage(HttpMethod.Post, "/api/v1/account/deletion-request")
                { Content = JsonContent.Create(new { idToken = "" }) };
            req.Headers.Add("CF-Connecting-IP", "203.0.113.77");
            Assert.Equal(HttpStatusCode.BadRequest, (await client.SendAsync(req)).StatusCode);
        }
        using var throttled = new HttpRequestMessage(HttpMethod.Post, "/api/v1/account/deletion-request")
            { Content = JsonContent.Create(new { idToken = "" }) };
        throttled.Headers.Add("CF-Connecting-IP", "203.0.113.77");
        Assert.Equal(HttpStatusCode.TooManyRequests, (await client.SendAsync(throttled)).StatusCode);
    }

    [Fact]
    public async Task GA_L5_unknown_google_identity_does_not_create_account_or_session()
    {
        using var issuer = new TestGoogleIssuer();
        await using var harness = await TestOrigin.CreateAsync(googleIssuer: issuer);
        using var client = harness.Factory.CreateClient();
        var response = await client.PostAsJsonAsync("/api/v1/account/deletion-request",
            new { idToken = issuer.MintIdToken("unknown-deletion-sub", "unknown@example.com") });
        Assert.Equal(HttpStatusCode.NotFound, response.StatusCode);
        using var scope = harness.Factory.Services.CreateScope();
        var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
        Assert.Empty(await db.Users.ToListAsync());
        Assert.Empty(await db.Sessions.ToListAsync());
        Assert.Empty(await db.Deletions.ToListAsync());
    }
}
