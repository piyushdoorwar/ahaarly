using System.Net;
using System.Net.Http.Json;
using System.Text.Json;
using Ahaarly.Api.Catalog;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.Configuration;
using Microsoft.Extensions.DependencyInjection;

namespace Ahaarly.Api.Tests;

public sealed class AccountWaitlistTests
{
    [Fact]
    public async Task GA_09_10_11_waitlist_fifo_no_sessions_until_admitted_and_existing_users_keep_access()
    {
        var clock = new ManualTimeProvider(new DateTimeOffset(2026, 12, 10, 12, 0, 0, TimeSpan.Zero));
        using var issuer = new TestGoogleIssuer(clock);
        await using var origin = await TestOrigin.CreateAsync(googleIssuer: issuer, timeProvider: clock,
            extraConfig: new Dictionary<string, string?> { ["Accounts:Cap"] = "1" });
        using var client = origin.Factory.CreateClient();

        async Task<(HttpStatusCode Status, JsonElement Body)> SignIn(string subject, Guid? expected = null)
        {
            using var response = await client.PostAsJsonAsync("/api/v1/auth/google",
                new { idToken = issuer.MintIdToken(subject, subject + "@example.com"), expectedAccountId = expected });
            Assert.Equal("no-store", response.Headers.CacheControl?.ToString());
            return (response.StatusCode, await response.Content.ReadFromJsonAsync<JsonElement>());
        }

        var first = await SignIn("first");
        Assert.Equal(HttpStatusCode.OK, first.Status);
        Assert.True(first.Body.GetProperty("isNewUser").GetBoolean());
        clock.Advance(TimeSpan.FromSeconds(1));
        var second = await SignIn("second");
        Assert.Equal(HttpStatusCode.Forbidden, second.Status);
        Assert.Equal("waitlisted", second.Body.GetProperty("error").GetString());
        Assert.Equal(1, second.Body.GetProperty("position").GetInt32());
        Assert.False(second.Body.TryGetProperty("sessionToken", out _));
        var secondId = second.Body.GetProperty("accountId").GetGuid();
        clock.Advance(TimeSpan.FromSeconds(1));
        var third = await SignIn("third");
        Assert.Equal(2, third.Body.GetProperty("position").GetInt32());
        var thirdId = third.Body.GetProperty("accountId").GetGuid();
        var retry = await SignIn("second", secondId);
        Assert.Equal(secondId, retry.Body.GetProperty("accountId").GetGuid());
        Assert.Equal(1, retry.Body.GetProperty("position").GetInt32());
        Assert.Equal("waitlist_account_mismatch", (await SignIn("third", secondId)).Body.GetProperty("error").GetString());
        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            Assert.Equal(3, await db.Users.CountAsync());
            Assert.Single(await db.Sessions.ToListAsync());
        }

        var config = origin.Factory.Services.GetRequiredService<IConfiguration>();
        config["Accounts:Cap"] = "2";
        // Third checks first: older second gets the slot.
        var stillWaiting = await SignIn("third", thirdId);
        Assert.Equal(HttpStatusCode.Forbidden, stillWaiting.Status);
        Assert.Equal(1, stillWaiting.Body.GetProperty("position").GetInt32());
        var admitted = await SignIn("second", secondId);
        Assert.Equal(HttpStatusCode.OK, admitted.Status);
        Assert.True(admitted.Body.GetProperty("isNewUser").GetBoolean());
        Assert.False((await SignIn("second")).Body.GetProperty("isNewUser").GetBoolean());

        config["Accounts:Cap"] = "0";
        Assert.Equal(HttpStatusCode.OK, (await SignIn("first")).Status);
        Assert.Equal(HttpStatusCode.Forbidden, (await SignIn("third", thirdId)).Status);
        config["Accounts:Cap"] = "2";
        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var user = await db.Users.SingleAsync(row => row.GoogleSub == "first");
            user.DisabledAt = clock.GetUtcNow();
            await db.SaveChangesAsync();
        }
        var freed = await SignIn("third", thirdId);
        Assert.Equal(HttpStatusCode.OK, freed.Status);
        Assert.True(freed.Body.GetProperty("isNewUser").GetBoolean());
    }
}
