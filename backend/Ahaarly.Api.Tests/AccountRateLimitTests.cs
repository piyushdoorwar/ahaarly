using System.Net;
using System.Net.Http.Headers;
using System.Net.Http.Json;
using System.Text.Json;
using Ahaarly.Api.Catalog;
using Ahaarly.Api.Identity;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.Configuration;
using Microsoft.Extensions.DependencyInjection;

namespace Ahaarly.Api.Tests;

public sealed class AccountRateLimitTests
{
    [Fact]
    public async Task PB_10_every_signed_in_endpoint_shares_account_bucket_across_sessions_and_ips()
    {
        using var issuer = new TestGoogleIssuer();
        await using var origin = await TestOrigin.CreateAsync(googleIssuer: issuer,
            extraConfig: new Dictionary<string, string?> { ["RateLimits:AccountPerMinute"] = "3" });
        using var first = origin.Factory.CreateClient();
        using var second = origin.Factory.CreateClient();
        using var other = origin.Factory.CreateClient();
        using var anonymous = origin.Factory.CreateClient();

        async Task Login(HttpClient client, string subject, string ip)
        {
            client.DefaultRequestHeaders.Add("CF-Connecting-IP", ip);
            using var login = await client.PostAsJsonAsync("/api/v1/auth/google",
                new { idToken = issuer.MintIdToken(subject, subject + "@example.com") });
            Assert.Equal(HttpStatusCode.OK, login.StatusCode);
            var result = await login.Content.ReadFromJsonAsync<JsonElement>();
            client.DefaultRequestHeaders.Authorization = new AuthenticationHeaderValue("Bearer", result.GetProperty("sessionToken").GetString());
        }

        await Login(first, "fixture-one", "198.51.100.10");
        await Login(second, "fixture-one", "198.51.100.11");
        await Login(other, "fixture-two", "198.51.100.10");

        for (var i = 0; i < 4; i++)
            Assert.Equal(HttpStatusCode.Unauthorized, (await anonymous.GetAsync("/api/v1/me")).StatusCode);

        Assert.Equal(HttpStatusCode.OK, (await first.GetAsync("/api/v1/me")).StatusCode);
        Assert.Equal(HttpStatusCode.OK, (await second.PutAsJsonAsync("/api/v1/me/profile", new { displayName = "Before limit" })).StatusCode);
        Assert.Equal(HttpStatusCode.NotFound, (await first.GetAsync("/api/v1/catalog/products/1234567890128")).StatusCode);

        foreach (var (method, path) in new[]
        {
            (HttpMethod.Get, "/api/v1/me"),
            (HttpMethod.Put, "/api/v1/me/profile"),
            (HttpMethod.Get, "/api/v1/products/1234567890128"),
            (HttpMethod.Get, "/api/v1/catalog/products/1234567890128"),
            (HttpMethod.Get, "/api/v1/catalog/capabilities"),
            (HttpMethod.Post, "/api/v1/catalog/local-match"),
            (HttpMethod.Post, "/api/v1/catalog/drafts"),
            (HttpMethod.Post, "/api/v1/auth/logout"),
            (HttpMethod.Post, "/api/v1/auth/logout-all"),
        })
        {
            using var request = new HttpRequestMessage(method, path);
            if (method == HttpMethod.Put) request.Content = JsonContent.Create(new { displayName = "Must not save" });
            if (path.EndsWith("/drafts")) request.Content = JsonContent.Create(new { });
            using var response = await second.SendAsync(request);
            Assert.Equal(HttpStatusCode.TooManyRequests, response.StatusCode);
            Assert.Equal("no-store", response.Headers.CacheControl?.ToString());
            Assert.InRange(response.Headers.RetryAfter!.Delta!.Value.TotalSeconds, 1, 60);
            Assert.Equal("rate_limited", (await response.Content.ReadFromJsonAsync<JsonElement>()).GetProperty("error").GetString());
        }

        // Independent account, same network.
        Assert.Equal(HttpStatusCode.OK, (await other.GetAsync("/api/v1/me")).StatusCode);
        using var scope = origin.Factory.Services.CreateScope();
        var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
        Assert.Equal("Before limit", (await db.Users.SingleAsync(row => row.GoogleSub == "fixture-one")).DisplayName);
        Assert.Empty(await db.Drafts.ToListAsync());
        Assert.All(await db.Sessions.ToListAsync(), row => Assert.Null(row.RevokedAt));
    }

    [Fact]
    public void PB_10_default_is_sixty_and_invalid_config_is_rejected()
    {
        var defaults = new ConfigurationBuilder().Build();
        Assert.Equal(60, AccountRateLimit.ReadLimit(defaults, "AccountPerMinute", 60));
        var invalid = new ConfigurationBuilder().AddInMemoryCollection(
            new Dictionary<string, string?> { ["RateLimits:AccountPerMinute"] = "0" }).Build();
        Assert.Throws<InvalidOperationException>(() => new AccountRateLimit(invalid));

        using var limits = new AccountRateLimit(defaults);
        var account = Guid.NewGuid();
        for (var i = 0; i < 60; i++)
        {
            using var permit = limits.Acquire(account);
            Assert.True(permit.IsAcquired);
        }
        using var denied = limits.Acquire(account);
        Assert.False(denied.IsAcquired);
        using var independent = limits.Acquire(Guid.NewGuid());
        Assert.True(independent.IsAcquired);
    }

    private static async Task<HttpClient> SignedInClient(TestOrigin origin, TestGoogleIssuer issuer, string subject)
    {
        var client = origin.Factory.CreateClient();
        using var login = await client.PostAsJsonAsync("/api/v1/auth/google",
            new { idToken = issuer.MintIdToken(subject, subject + "@example.com") });
        Assert.Equal(HttpStatusCode.OK, login.StatusCode);
        var result = await login.Content.ReadFromJsonAsync<JsonElement>();
        client.DefaultRequestHeaders.Authorization = new AuthenticationHeaderValue("Bearer", result.GetProperty("sessionToken").GetString());
        return client;
    }

    [Fact]
    public async Task SEC_01_SC_14_barcode_lookup_has_a_per_minute_limit_per_account()
    {
        using var issuer = new TestGoogleIssuer();
        await using var origin = await TestOrigin.CreateAsync(googleIssuer: issuer,
            extraConfig: new Dictionary<string, string?> { ["RateLimits:BarcodeLookupPerMinute"] = "2" });
        using var first = await SignedInClient(origin, issuer, "lookup-minute-one");
        using var other = await SignedInClient(origin, issuer, "lookup-minute-two");

        Assert.Equal(HttpStatusCode.NotFound, (await first.GetAsync("/api/v1/catalog/products/1234567890128")).StatusCode);
        Assert.Equal(HttpStatusCode.NotFound, (await first.GetAsync("/api/v1/catalog/products/4006381333931")).StatusCode);
        using var limited = await first.GetAsync("/api/v1/catalog/products/1234567890128");
        Assert.Equal(HttpStatusCode.TooManyRequests, limited.StatusCode);
        Assert.InRange(limited.Headers.RetryAfter!.Delta!.Value.TotalSeconds, 1, 60);
        Assert.Equal("no-store", limited.Headers.CacheControl?.ToString());
        Assert.Equal("rate_limited", (await limited.Content.ReadFromJsonAsync<JsonElement>()).GetProperty("error").GetString());
        // An invalid barcode is a 400 and never consumes the lookup limit.
        Assert.Equal(HttpStatusCode.BadRequest, (await other.GetAsync("/api/v1/catalog/products/1234567890123")).StatusCode);
        Assert.Equal(HttpStatusCode.NotFound, (await other.GetAsync("/api/v1/catalog/products/1234567890128")).StatusCode);
        Assert.Equal(HttpStatusCode.NotFound, (await other.GetAsync("/api/v1/catalog/products/1234567890128")).StatusCode);
    }

    [Fact]
    public async Task SC_29_catalog_search_is_limited_per_account_by_minute_and_IST_day()
    {
        // 20:00 IST; the next IST day starts four hours later.
        var clock = new ManualTimeProvider(new DateTimeOffset(2026, 12, 20, 14, 30, 0, TimeSpan.Zero));
        using var issuer = new TestGoogleIssuer(clock);
        await using var origin = await TestOrigin.CreateAsync(googleIssuer: issuer, timeProvider: clock,
            extraConfig: new Dictionary<string, string?> { ["RateLimits:CatalogSearchPerDay"] = "3" });
        using var first = await SignedInClient(origin, issuer, "search-one");
        using var other = await SignedInClient(origin, issuer, "search-two");
        const string path = "/api/v1/catalog/search";

        // A 400 never counts.
        Assert.Equal(HttpStatusCode.BadRequest, (await first.PostAsJsonAsync(path, new { offset = -1 })).StatusCode);
        for (var i = 0; i < 3; i++)
            Assert.Equal(HttpStatusCode.OK, (await first.PostAsJsonAsync(path, new { query = "oats" })).StatusCode);
        using var limited = await first.PostAsJsonAsync(path, new { query = "oats" });
        Assert.Equal(HttpStatusCode.TooManyRequests, limited.StatusCode);
        Assert.Equal("daily_search_limit", (await limited.Content.ReadFromJsonAsync<JsonElement>()).GetProperty("error").GetString());
        Assert.InRange(limited.Headers.RetryAfter!.Delta!.Value.TotalSeconds, 4 * 3600 - 60, 4 * 3600);
        Assert.Equal(HttpStatusCode.OK, (await other.PostAsJsonAsync(path, new { query = "oats" })).StatusCode);

        using (var scope = origin.Factory.Services.CreateScope())
        {
            var counters = await scope.ServiceProvider.GetRequiredService<CatalogDb>().AccountLookupCounts.ToListAsync();
            Assert.Equal([1, 3], counters.Select(row => row.SearchCount).Order());
            Assert.All(counters, row => Assert.Equal(0, row.Count));
        }

        clock.Advance(TimeSpan.FromHours(4));
        Assert.Equal(HttpStatusCode.OK, (await first.PostAsJsonAsync(path, new { query = "oats" })).StatusCode);
    }

    [Fact]
    public async Task SC_29_catalog_search_has_a_per_minute_limit()
    {
        using var issuer = new TestGoogleIssuer();
        await using var origin = await TestOrigin.CreateAsync(googleIssuer: issuer,
            extraConfig: new Dictionary<string, string?> { ["RateLimits:CatalogSearchPerMinute"] = "2" });
        using var client = await SignedInClient(origin, issuer, "search-minute");
        const string path = "/api/v1/catalog/search";

        for (var i = 0; i < 2; i++)
            Assert.Equal(HttpStatusCode.OK, (await client.PostAsJsonAsync(path, new { query = "oats" })).StatusCode);
        using var limited = await client.PostAsJsonAsync(path, new { query = "oats" });
        Assert.Equal(HttpStatusCode.TooManyRequests, limited.StatusCode);
        Assert.Equal("rate_limited", (await limited.Content.ReadFromJsonAsync<JsonElement>()).GetProperty("error").GetString());
    }

    [Fact]
    public async Task SEC_01_SC_14_barcode_lookup_has_an_ist_day_limit_counting_misses_and_no_barcode()
    {
        // 20:00 IST; the next IST day starts four hours later.
        var clock = new ManualTimeProvider(new DateTimeOffset(2026, 12, 20, 14, 30, 0, TimeSpan.Zero));
        using var issuer = new TestGoogleIssuer(clock);
        await using var origin = await TestOrigin.CreateAsync(googleIssuer: issuer, timeProvider: clock,
            extraConfig: new Dictionary<string, string?>
            {
                ["RateLimits:BarcodeLookupPerDay"] = "3",
                ["RateLimits:BarcodeLookupPerMinute"] = "100",
            });
        using var client = await SignedInClient(origin, issuer, "lookup-day");

        for (var i = 0; i < 3; i++)
            Assert.Equal(HttpStatusCode.NotFound, (await client.GetAsync("/api/v1/catalog/products/1234567890128")).StatusCode);
        Assert.Equal(HttpStatusCode.BadRequest, (await client.GetAsync("/api/v1/catalog/products/0000")).StatusCode);
        using var limited = await client.GetAsync("/api/v1/catalog/products/4006381333931");
        Assert.Equal(HttpStatusCode.TooManyRequests, limited.StatusCode);
        Assert.Equal("daily_lookup_limit", (await limited.Content.ReadFromJsonAsync<JsonElement>()).GetProperty("error").GetString());
        Assert.InRange(limited.Headers.RetryAfter!.Delta!.Value.TotalSeconds, 4 * 3600 - 60, 4 * 3600);

        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var counter = Assert.Single(await db.AccountLookupCounts.ToListAsync());
            Assert.Equal(3, counter.Count);
        }

        clock.Advance(TimeSpan.FromHours(4));
        Assert.Equal(HttpStatusCode.NotFound, (await client.GetAsync("/api/v1/catalog/products/1234567890128")).StatusCode);
    }
}
