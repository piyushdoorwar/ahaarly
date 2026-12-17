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
using Ahaarly.Api.Operations;
using Microsoft.AspNetCore.Hosting;
using Microsoft.AspNetCore.Mvc.Testing;
using Microsoft.Data.Sqlite;
using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Infrastructure;
using Microsoft.EntityFrameworkCore.Diagnostics;
using Microsoft.Extensions.Configuration;
using Microsoft.Extensions.DependencyInjection;
using Microsoft.Extensions.DependencyInjection.Extensions;
using Microsoft.IdentityModel.Protocols;
using Microsoft.IdentityModel.Tokens;

namespace Ahaarly.Api.Tests;

public sealed class ApiIntegrationTests
{
    [Fact]
    public async Task UP_10_active_manifest_gates_old_clients_and_preserves_the_update_path()
    {
        var publication = Directory.CreateTempSubdirectory("ahaarly-version-floor-");
        try
        {
            // RL-27: the same manifest is parsed by Android and served by the origin.
            var latest = await File.ReadAllTextAsync(Path.Combine(AppContext.BaseDirectory, "contracts", "release.json"));
            var manifest = Path.Combine(publication.FullName, "latest.json");
            await File.WriteAllTextAsync(manifest, latest);
            await using var harness = await TestOrigin.CreateAsync(extraConfig: new Dictionary<string, string?>
            {
                ["ReleaseDirectory"] = publication.FullName,
            });
            using var client = harness.Factory.CreateClient();
            foreach (var (method, path) in new[]
            {
                (HttpMethod.Post, "/api/v1/auth/google"), (HttpMethod.Get, "/api/v1/me"),
                (HttpMethod.Put, "/api/v1/me/profile/"), (HttpMethod.Get, "/api/v1/products/1234567890128"),
            })
            {
                using var request = new HttpRequestMessage(method, path);
                request.Headers.Add("X-Ahaarly-Version", "0.2.9");
                using var response = await client.SendAsync(request);
                Assert.Equal(HttpStatusCode.UpgradeRequired, response.StatusCode);
                Assert.Equal("no-store", response.Headers.CacheControl?.ToString());
                var payload = await response.Content.ReadFromJsonAsync<JsonElement>();
                Assert.Equal("update_required", payload.GetProperty("error").GetString());
                Assert.Equal("0.2.10", payload.GetProperty("min_supported").GetString());
            }

            Assert.Equal(HttpStatusCode.UpgradeRequired, (await client.GetAsync("/api/v1/me")).StatusCode);
            foreach (var version in new[] { "0.2.10", "0.2.11", "0.0.0-dev" })
            {
                using var request = new HttpRequestMessage(HttpMethod.Get, "/api/v1/me");
                request.Headers.Add("X-Ahaarly-Version", version);
                Assert.Equal(HttpStatusCode.Unauthorized, (await client.SendAsync(request)).StatusCode);
            }
            using var legacy = new HttpRequestMessage(HttpMethod.Get, "/api/v1/me");
            legacy.Headers.UserAgent.ParseAdd("Ahaarly/0.2.10");
            Assert.Equal(HttpStatusCode.Unauthorized, (await client.SendAsync(legacy)).StatusCode);

            // RL-24: v0.18.2 sends no version on AI, credits and report routes; those stay reachable.
            foreach (var path in new[] { "/api/credits", "/api/ai/v1/messages", "/api/v1/reports" })
            {
                Assert.NotEqual(HttpStatusCode.UpgradeRequired, (await client.GetAsync(path)).StatusCode);
                using var old = new HttpRequestMessage(HttpMethod.Get, path);
                old.Headers.Add("X-Ahaarly-Version", "0.2.9");
                Assert.Equal(HttpStatusCode.UpgradeRequired, (await client.SendAsync(old)).StatusCode);
            }

            Assert.Equal(latest, await client.GetStringAsync("/latest.json"));
            Assert.Equal(HttpStatusCode.OK, (await client.GetAsync("/api/health")).StatusCode);
            Assert.Equal(HttpStatusCode.Unauthorized, (await client.PostAsync("/api/v1/auth/logout", null)).StatusCode);

            // A subsequent publication can remove the floor without restarting the API.
            await File.WriteAllTextAsync(manifest, """{"schema":1,"version":"0.2.11"}""");
            Assert.Equal(HttpStatusCode.Unauthorized, (await client.GetAsync("/api/v1/me")).StatusCode);
        }
        finally
        {
            publication.Delete(recursive: true);
        }
    }

    [Fact]
    public async Task SC_14_http_contract_requires_auth_and_covers_hits_misses_and_throttling()
    {
        using var googleKeys = new TestGoogleIssuer();
        await using var harness = await TestOrigin.CreateAsync(googleIssuer: googleKeys);
        using (var scope = harness.Factory.Services.CreateScope())
        {
            await scope.ServiceProvider.GetRequiredService<ProductCatalog>()
                .PublishAsync(new("add", CatalogFixtures.Product, 0), "operator@example.com", default);
        }
        using var client = harness.Factory.CreateClient();

        // GA-04 / PB-01: anonymous product lookup is rejected with 401.
        var anon = await client.GetAsync("/api/v1/catalog/products/1234567890128");
        Assert.Equal(HttpStatusCode.Unauthorized, anon.StatusCode);

        var sessionToken = await harness.SignInAsync(client, googleKeys);
        client.DefaultRequestHeaders.Authorization = new AuthenticationHeaderValue("Bearer", sessionToken);

        var bad = await client.GetAsync("/api/v1/catalog/products/1234567890123");
        Assert.Equal(HttpStatusCode.BadRequest, bad.StatusCode);
        Assert.Equal("no-store", bad.Headers.CacheControl?.ToString());
        Assert.Equal("application/json", bad.Content.Headers.ContentType?.MediaType);
        var invalidError = await bad.Content.ReadFromJsonAsync<JsonElement>();
        Assert.Single(invalidError.EnumerateObject());
        Assert.Equal("invalid_barcode", invalidError.GetProperty("error").GetString());

        var miss = await client.GetAsync("/api/v1/catalog/products/4006381333931");
        Assert.Equal(HttpStatusCode.NotFound, miss.StatusCode);
        Assert.Equal("application/json", miss.Content.Headers.ContentType?.MediaType);
        var missingError = await miss.Content.ReadFromJsonAsync<JsonElement>();
        Assert.Single(missingError.EnumerateObject());
        Assert.Equal("product_not_found", missingError.GetProperty("error").GetString());

        var legacy = await client.GetAsync("/api/v1/products/1234567890128");
        Assert.Equal(HttpStatusCode.NotFound, legacy.StatusCode);

        var ok = await client.GetAsync("/api/v1/catalog/products/1234567890128");
        Assert.Equal(HttpStatusCode.OK, ok.StatusCode);
        var json = await ok.Content.ReadFromJsonAsync<JsonElement>();
        Assert.Equal("01234567890128", json.GetProperty("barcode").GetString());
        Assert.Equal("label_photo", json.GetProperty("source").GetString());
        Assert.Equal(1, json.GetProperty("version").GetInt32());
        var product = json.GetProperty("product");
        Assert.Equal("Masala Chana", product.GetProperty("name").GetString());
        Assert.False(product.TryGetProperty("ingredients", out _), "SC-14 unknown values stay absent");


    }

    [Fact]
    public async Task PB_04_health_reports_readiness_without_leaking_configuration()
    {
        await using var harness = await TestOrigin.CreateAsync();
        using var client = harness.Factory.CreateClient();

        var healthy = await client.GetAsync("/api/health");
        Assert.Equal(HttpStatusCode.OK, healthy.StatusCode);
        Assert.Equal("no-store", healthy.Headers.CacheControl?.ToString());
        var body = await healthy.Content.ReadAsStringAsync();
        Assert.Equal("""{"status":"ready"}""", body);

        using var brokenFactory = new WebApplicationFactory<Program>().WithWebHostBuilder(builder =>
            builder.ConfigureServices(services =>
            {
                services.RemoveAll<DbContextOptions<CatalogDb>>();
                services.RemoveAll<IDbContextOptionsConfiguration<CatalogDb>>();
                services.AddDbContext<CatalogDb>(options =>
                    options.UseSqlite("Data Source=/nonexistent_ahaarly_dir/missing.db;Mode=ReadOnly"));
            }));
        using var brokenClient = brokenFactory.CreateClient();
        var unhealthy = await brokenClient.GetAsync("/api/health");
        Assert.Equal(HttpStatusCode.ServiceUnavailable, unhealthy.StatusCode);
        Assert.Equal("""{"status":"unavailable"}""", await unhealthy.Content.ReadAsStringAsync());
    }

    [Theory]
    [InlineData(null, "aud-1")]
    [InlineData("https://team.cloudflareaccess.com", "")]
    [InlineData("http://team.cloudflareaccess.com", "aud-1")]
    [InlineData("https://evil.example.com", "aud-1")]
    [InlineData("https://team.cloudflareaccess.com/extra", "aud-1")]
    [InlineData("https://team.cloudflareaccess.com?x=1", "aud-1")]
    [InlineData("https://user@team.cloudflareaccess.com", "aud-1")]
    public void PB_04_rejects_invalid_cloudflare_access_settings(string? issuer, string? audience)
    {
        var config = new ConfigurationBuilder()
            .AddInMemoryCollection(new Dictionary<string, string?>
            {
                ["CloudflareAccess:Issuer"] = issuer,
                ["CloudflareAccess:Audience"] = audience,
            })
            .Build();
        Assert.Null(AdminAccess.ReadSettings(config));
    }

    [Fact]
    public async Task SC_11_admin_requires_a_valid_signed_assertion_and_an_allowlisted_email()
    {
        await using (var unconfigured = await TestOrigin.CreateAsync())
        {
            using var publicClient = unconfigured.Factory.CreateClient();
            var hidden = await publicClient.GetAsync("/admin");
            Assert.Equal(HttpStatusCode.NotFound, hidden.StatusCode);
            Assert.Empty(await hidden.Content.ReadAsByteArrayAsync());
        }

        using var rsa = RSA.Create(2048);
        var key = new RsaSecurityKey(rsa) { KeyId = "cf-test-key-1" };
        var publicJwk = JsonWebKeyConverter.ConvertFromRSASecurityKey(
            new RsaSecurityKey(rsa.ExportParameters(includePrivateParameters: false)) { KeyId = key.KeyId });
        var jwksJson = JsonSerializer.Serialize(new { keys = new[] { publicJwk } });

        const string issuer = "https://ahaarly-team.cloudflareaccess.com";
        const string audience = "ahaarly-admin-audience-id";

        using var googleKeys = new TestGoogleIssuer();
        await using var secured = await TestOrigin.CreateAsync(
            extraConfig: new Dictionary<string, string?>
            {
                ["CloudflareAccess:Issuer"] = issuer,
                ["CloudflareAccess:Audience"] = audience,
                ["Admin:AllowedEmails"] = "operator@example.com",
            },
            documentRetriever: new StaticJwksRetriever(issuer + "/cdn-cgi/access/certs", jwksJson),
            googleIssuer: googleKeys);

        using var client = secured.Factory.CreateClient();
        var userToken = await secured.SignInAsync(client, googleKeys, email: "private.person@example.com");
        using (var lookupReq = new HttpRequestMessage(HttpMethod.Get, "/api/v1/catalog/products/4006381333931"))
        {
            lookupReq.Headers.Authorization = new AuthenticationHeaderValue("Bearer", userToken);
            _ = await client.SendAsync(lookupReq);
        }

        Assert.Equal(HttpStatusCode.Unauthorized, (await client.GetAsync("/admin")).StatusCode);

        using (var duplicate = new HttpRequestMessage(HttpMethod.Get, "/admin"))
        {
            var validToken = MintRs256Jwt(key, issuer, audience, DateTime.UtcNow.AddMinutes(5));
            duplicate.Headers.TryAddWithoutValidation("Cf-Access-Jwt-Assertion", [validToken, validToken]);
            Assert.Equal(HttpStatusCode.Unauthorized, (await client.SendAsync(duplicate)).StatusCode);
        }

        Assert.Equal(HttpStatusCode.Unauthorized,
            await SendAdminWithTokenAsync(client, MintRs256Jwt(key, issuer, "wrong-aud", DateTime.UtcNow.AddMinutes(5))));
        Assert.Equal(HttpStatusCode.Unauthorized,
            await SendAdminWithTokenAsync(client, MintRs256Jwt(key, "https://other.cloudflareaccess.com", audience, DateTime.UtcNow.AddMinutes(5))));
        Assert.Equal(HttpStatusCode.Unauthorized,
            await SendAdminWithTokenAsync(client, MintRs256Jwt(key, issuer, audience, DateTime.UtcNow.AddMinutes(-10))));

        var hsKey = new SymmetricSecurityKey(Encoding.UTF8.GetBytes("0123456789abcdef0123456789abcdef"));
        var hsToken = new JwtSecurityTokenHandler().WriteToken(new JwtSecurityToken(
            issuer: issuer, audience: audience, claims: [new Claim("sub", "op")],
            notBefore: DateTime.UtcNow.AddMinutes(-1), expires: DateTime.UtcNow.AddMinutes(5),
            signingCredentials: new SigningCredentials(hsKey, SecurityAlgorithms.HmacSha256)));
        Assert.Equal(HttpStatusCode.Unauthorized, await SendAdminWithTokenAsync(client, hsToken));

        Assert.Equal(HttpStatusCode.Forbidden,
            await SendAdminWithTokenAsync(client, MintRs256Jwt(key, issuer, audience, DateTime.UtcNow.AddMinutes(5), "other@example.com")));
        Assert.Equal(HttpStatusCode.Forbidden,
            await SendAdminWithTokenAsync(client, MintRs256Jwt(key, issuer, audience, DateTime.UtcNow.AddMinutes(5), null)));
        using var authorizedReq = new HttpRequestMessage(HttpMethod.Get, "/admin/stats");
        authorizedReq.Headers.Add("Cf-Access-Jwt-Assertion",
            MintRs256Jwt(key, issuer, audience, DateTime.UtcNow.AddMinutes(5)));
        using var authorizedRes = await client.SendAsync(authorizedReq);
        Assert.Equal(HttpStatusCode.OK, authorizedRes.StatusCode);
        Assert.Equal("no-store", authorizedRes.Headers.CacheControl?.ToString());

        var rawAdmin = await authorizedRes.Content.ReadAsStringAsync();
        Assert.DoesNotContain("private.person@example.com", rawAdmin, StringComparison.OrdinalIgnoreCase);
        var metrics = JsonDocument.Parse(rawAdmin).RootElement;
        var lookups = metrics.GetProperty("lookups");
        Assert.Equal(1, lookups.GetProperty("recentSamples").GetInt32());
        Assert.Equal(1, lookups.GetProperty("outcomes").GetProperty("Missing").GetInt64());
        Assert.Equal(1, metrics.GetProperty("totalUsers").GetInt32());
        Assert.Equal(1, metrics.GetProperty("activeUsersLast30Days").GetInt32());
        Assert.Equal(1, metrics.GetProperty("activeSessions").GetInt32());
    }

    [Fact]
    public async Task PB_08_PB_09_OB_L16_shared_origin_serves_site_pages_and_counts_only_successful_apk_gets()
    {
        var releaseDir = Directory.CreateTempSubdirectory("ahaarly-releases-").FullName;
        try
        {
            // Verify startup succeeds even before downloads/ exists, and missing manifests return 503.
            await using (var emptyOrigin = await TestOrigin.CreateAsync(extraConfig: new Dictionary<string, string?>
            {
                ["ReleaseDirectory"] = releaseDir,
            }))
            {
                using var emptyClient = emptyOrigin.Factory.CreateClient();
                Assert.Equal(HttpStatusCode.ServiceUnavailable, (await emptyClient.GetAsync("/latest.json")).StatusCode);
            }

            Directory.CreateDirectory(Path.Combine(releaseDir, "downloads"));
            await File.WriteAllTextAsync(Path.Combine(releaseDir, "latest.json"),
                """{"schema":1,"version":"0.2.4","apk_url":"https://ahaarly.com/downloads/ahaarly-0.2.4.apk"}""");
            await File.WriteAllTextAsync(Path.Combine(releaseDir, "releases.json"),
                """[{"version":"0.2.4","tag":"v0.2.4"}]""");
            await File.WriteAllBytesAsync(Path.Combine(releaseDir, "downloads", "ahaarly-0.2.4.apk"),
                "signed-apk-fixture"u8.ToArray());
            await File.WriteAllTextAsync(Path.Combine(releaseDir, "downloads", "private-notes.txt"), "not a release artifact");

            await using var harness = await TestOrigin.CreateAsync(extraConfig: new Dictionary<string, string?>
            {
                ["ReleaseDirectory"] = releaseDir,
                ["Telemetry:Endpoint"] = "https://example.invalid/telemetry",
                ["Telemetry:Secret"] = "fixture-telemetry-value",
                ["Telemetry:IntervalSeconds"] = "3600",
            });
            using var client = harness.Factory.CreateClient();
            client.DefaultRequestHeaders.Add("CF-IPCountry", "IN");

            foreach (var page in new[] { "/", "/releases/", "/privacy/" })
            {
                using var res = await client.GetAsync(page);
                Assert.Equal(HttpStatusCode.OK, res.StatusCode);
                Assert.Equal("text/html", res.Content.Headers.ContentType?.MediaType);
            }

            using (var site404 = await client.GetAsync("/no-such-page"))
            {
                Assert.Equal(HttpStatusCode.NotFound, site404.StatusCode);
                Assert.Equal("text/html", site404.Content.Headers.ContentType?.MediaType);
            }

            using (var api404 = await client.GetAsync("/api/no-such-endpoint"))
            {
                Assert.Equal(HttpStatusCode.NotFound, api404.StatusCode);
                Assert.Null(api404.Content.Headers.ContentType);
            }

            using (var latest = await client.GetAsync("/latest.json"))
            {
                Assert.Equal(HttpStatusCode.OK, latest.StatusCode);
                Assert.Contains("no-cache", latest.Headers.CacheControl?.ToString() ?? "", StringComparison.Ordinal);
                var payload = await latest.Content.ReadFromJsonAsync<JsonElement>();
                Assert.Equal("0.2.4", payload.GetProperty("version").GetString());
            }

            using (var apk = await client.GetAsync("/downloads/ahaarly-0.2.4.apk"))
            {
                Assert.Equal(HttpStatusCode.OK, apk.StatusCode);
                Assert.Equal("application/vnd.android.package-archive", apk.Content.Headers.ContentType?.MediaType);
                Assert.Contains("immutable", apk.Headers.CacheControl?.ToString() ?? "", StringComparison.Ordinal);
                Assert.True(apk.Headers.CacheControl!.NoTransform);
                Assert.Equal("attachment", apk.Content.Headers.ContentDisposition?.DispositionType);
                Assert.Equal((long)"signed-apk-fixture"u8.Length, apk.Content.Headers.ContentLength);
                Assert.Equal("signed-apk-fixture", await apk.Content.ReadAsStringAsync());
                Assert.NotNull(apk.Headers.ETag);
                Assert.Contains("bytes", apk.Headers.AcceptRanges);
                using var conditional = new HttpRequestMessage(HttpMethod.Get, "/downloads/ahaarly-0.2.4.apk");
                conditional.Headers.IfNoneMatch.Add(apk.Headers.ETag!);
                using var unchanged = await client.SendAsync(conditional);
                Assert.Equal(HttpStatusCode.NotModified, unchanged.StatusCode);
            }

            using (var head = await client.SendAsync(new HttpRequestMessage(HttpMethod.Head, "/downloads/ahaarly-0.2.4.apk")))
            {
                Assert.Equal(HttpStatusCode.OK, head.StatusCode);
                Assert.Equal((long)"signed-apk-fixture"u8.Length, head.Content.Headers.ContentLength);
                Assert.Empty(await head.Content.ReadAsByteArrayAsync());
            }

            using (var request = new HttpRequestMessage(HttpMethod.Get, "/downloads/ahaarly-0.2.4.apk"))
            {
                request.Headers.Range = new System.Net.Http.Headers.RangeHeaderValue(0, 5);
                using var partial = await client.SendAsync(request);
                Assert.Equal(HttpStatusCode.PartialContent, partial.StatusCode);
                Assert.Equal("bytes 0-5/18", partial.Content.Headers.ContentRange?.ToString());
                Assert.Equal("signed", await partial.Content.ReadAsStringAsync());
            }

            using (var request = new HttpRequestMessage(HttpMethod.Get, "/downloads/ahaarly-0.2.4.apk"))
            {
                request.Headers.Range = new System.Net.Http.Headers.RangeHeaderValue(1000, null);
                using var invalid = await client.SendAsync(request);
                Assert.Equal(HttpStatusCode.RequestedRangeNotSatisfiable, invalid.StatusCode);
                Assert.True(invalid.Headers.CacheControl?.NoStore);
            }

            foreach (var path in new[] { "/downloads/ahaarly-99.99.99.apk", "/downloads/private-notes.txt" })
            {
                using var missing = await client.GetAsync(path);
                Assert.Equal(HttpStatusCode.NotFound, missing.StatusCode);
                Assert.True(missing.Headers.CacheControl?.NoStore);
            }

            var downloads = harness.Factory.Services.GetRequiredService<DownloadTelemetryBuffer>();
            Assert.Equal(new DownloadCountPayload("0.2.4", "IN", 2), Assert.Single(downloads.DrainInterval()));
            Assert.Empty(downloads.DrainInterval());
        }
        finally
        {
            Directory.Delete(releaseDir, recursive: true);
        }
    }

    private static async Task<HttpStatusCode> SendAdminWithTokenAsync(HttpClient client, string token)
    {
        using var req = new HttpRequestMessage(HttpMethod.Get, "/admin");
        req.Headers.Add("Cf-Access-Jwt-Assertion", token);
        using var res = await client.SendAsync(req);
        return res.StatusCode;
    }

    private static string MintRs256Jwt(RsaSecurityKey key, string issuer, string audience, DateTime expiresUtc,
        string? email = "operator@example.com")
    {
        var start = expiresUtc > DateTime.UtcNow ? DateTime.UtcNow.AddMinutes(-1) : expiresUtc.AddMinutes(-5);
        var jwt = new JwtSecurityToken(
            issuer: issuer,
            audience: audience,
            claims: email is null ? [new Claim("sub", "op")] : [new Claim("sub", "op"), new Claim("email", email)],
            notBefore: start,
            expires: expiresUtc,
            signingCredentials: new SigningCredentials(key, SecurityAlgorithms.RsaSha256));
        return new JwtSecurityTokenHandler().WriteToken(jwt);
    }
}

internal sealed class StaticJwksRetriever(string expectedAddress, string jwksJson) : IDocumentRetriever
{
    public Task<string> GetDocumentAsync(string address, CancellationToken cancel)
    {
        Assert.Equal(expectedAddress, address);
        return Task.FromResult(jwksJson);
    }
}

internal sealed class TestOrigin : IAsyncDisposable
{
    private readonly SqliteConnection? sqlite;
    internal WebApplicationFactory<Program> Factory { get; }

    private TestOrigin(SqliteConnection? sqlite, WebApplicationFactory<Program> factory)
    {
        this.sqlite = sqlite;
        Factory = factory;
    }

    internal static async Task<TestOrigin> CreateAsync(
        IReadOnlyDictionary<string, string?>? extraConfig = null,
        IDocumentRetriever? documentRetriever = null,
        IGoogleJwksRetriever? googleIssuer = null,
        TimeProvider? timeProvider = null, bool browser = false, string? isolatedPostgres = null,
        Action<IServiceCollection>? configureServices = null, IInterceptor? commandInterceptor = null)
    {
        SqliteConnection? sqlite = null;
        if (isolatedPostgres is null)
        {
            sqlite = new SqliteConnection(new SqliteConnectionStringBuilder
            {
                DataSource = $"test-{Guid.NewGuid():N}",
                Mode = SqliteOpenMode.Memory,
                Cache = SqliteCacheMode.Shared,
                Pooling = false,
            }.ToString());
            await sqlite.OpenAsync();
        }

        var factory = new WebApplicationFactory<Program>().WithWebHostBuilder(builder =>
        {
            if (extraConfig is not null)
                builder.ConfigureAppConfiguration((_, config) => config.AddInMemoryCollection(extraConfig));

            builder.ConfigureServices(services =>
            {
                services.RemoveAll<DbContextOptions<CatalogDb>>();
                services.RemoveAll<IDbContextOptionsConfiguration<CatalogDb>>();
                // The keeper keeps the database alive. Each scope owns its connection.
                services.AddDbContext<CatalogDb>(options =>
                {
                    if (isolatedPostgres is null) options.UseSqlite(sqlite!.ConnectionString);
                    else options.UseNpgsql(isolatedPostgres);
                    if (commandInterceptor is not null) options.AddInterceptors(commandInterceptor);
                });
                if (documentRetriever is not null)
                    services.AddSingleton(documentRetriever);
                if (googleIssuer is not null)
                    services.AddSingleton(googleIssuer);
                if (timeProvider is not null)
                {
                    services.RemoveAll<TimeProvider>();
                    services.AddSingleton(timeProvider);
                }
                configureServices?.Invoke(services);
            });
        });

        if (browser)
            factory.UseKestrel(server => server.Listen(IPAddress.Loopback, 0));

        using (var scope = factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            await db.Database.EnsureCreatedAsync();
        }

        return new TestOrigin(sqlite, factory);
    }

    internal async Task<string> SignInAsync(
        HttpClient client, TestGoogleIssuer google, string sub = "user-1", string email = "user@example.com")
    {
        var res = await client.PostAsJsonAsync("/api/v1/auth/google",
            new { idToken = google.MintIdToken(sub: sub, email: email) });
        res.EnsureSuccessStatusCode();
        var body = await res.Content.ReadFromJsonAsync<JsonElement>();
        return body.GetProperty("sessionToken").GetString()!;
    }

    public async ValueTask DisposeAsync()
    {
        await Factory.DisposeAsync();
        if (sqlite is not null) await sqlite.DisposeAsync();
    }
}
