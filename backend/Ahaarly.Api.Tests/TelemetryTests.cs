using System.Collections.Concurrent;
using System.Net;
using System.Text;
using System.Text.Json;
using Ahaarly.Api.Catalog;
using Ahaarly.Api.Operations;
using Microsoft.AspNetCore.Http;
using Microsoft.AspNetCore.Mvc.Testing;
using Microsoft.AspNetCore.Routing;
using Microsoft.AspNetCore.Routing.Patterns;
using Microsoft.Data.Sqlite;
using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Infrastructure;
using Microsoft.Extensions.Configuration;
using Microsoft.Extensions.DependencyInjection;
using Microsoft.Extensions.DependencyInjection.Extensions;
using Microsoft.Extensions.Logging;

namespace Ahaarly.Api.Tests;

public sealed class TelemetryTests
{
    [Fact]
    public void OB_03_parses_linux_meminfo_and_validates_https_settings()
    {
        const string sampleMemInfo = """
            MemTotal:        4012000 kB
            MemFree:          512000 kB
            MemAvailable:    2006000 kB
            Buffers:          180000 kB
            """;

        var usedPct = TelemetryReporter.ParseLinuxMemoryUsedPercent(sampleMemInfo);
        Assert.Equal(50.0, usedPct);
        Assert.Equal(0, TelemetryReporter.ParseLinuxMemoryUsedPercent(""));

        var disabledConfig = new ConfigurationBuilder()
            .AddInMemoryCollection(new Dictionary<string, string?>
            {
                ["Telemetry:Endpoint"] = "http://ahaarly.piyushdoorwar.com/telemetry/v1/backend",
                ["Telemetry:Secret"] = "test-auth-value",
            })
            .Build();
        Assert.Null(TelemetryReporter.ReadSettings(disabledConfig));

        var enabledConfig = new ConfigurationBuilder()
            .AddInMemoryCollection(new Dictionary<string, string?>
            {
                ["Telemetry:Endpoint"] = "https://ahaarly.piyushdoorwar.com/telemetry/v1/backend",
                ["Telemetry:Secret"] = "test-auth-value",
                ["Telemetry:Version"] = "0.3.3",
                ["Telemetry:IntervalSeconds"] = "60",
            })
            .Build();
        var settings = TelemetryReporter.ReadSettings(enabledConfig);
        Assert.NotNull(settings);
        Assert.Equal("0.3.3", settings!.Version);
        Assert.Equal("production", settings.Environment);
    }

    [Fact]
    public void OB_L16_counts_only_release_get_responses_and_bounds_interval_dimensions()
    {
        var buffer = new DownloadTelemetryBuffer();
        buffer.Record("GET", 200, "ahaarly-0.3.3.apk", "IN");
        buffer.Record("GET", 206, "ahaarly-0.3.3.apk", "IN");
        buffer.Record("GET", 200, "ahaarly-0.3.3.apk", "XX");
        buffer.Record("GET", 200, "ahaarly-0.3.3.apk", "US\n");
        buffer.Record("GET", 200, "ahaarly-0.3.4.apk", "GB");
        buffer.Record("HEAD", 200, "ahaarly-0.3.3.apk", "IN");
        buffer.Record("GET", 304, "ahaarly-0.3.3.apk", "IN");
        buffer.Record("GET", 404, "ahaarly-0.3.3.apk", "IN");
        buffer.Record("GET", 416, "ahaarly-0.3.3.apk", "IN");
        buffer.Record("GET", 200, "other.apk", "IN");
        buffer.Record("GET", 200, "ahaarly-0.3.3.apk\n", "IN");
        var counts = buffer.DrainInterval();
        Assert.Equal(3, counts.Count);
        Assert.Contains(new DownloadCountPayload("0.3.3", "IN", 2), counts);
        Assert.Contains(new DownloadCountPayload("0.3.3", "", 2), counts);
        Assert.Contains(new DownloadCountPayload("0.3.4", "GB", 1), counts);
        Assert.Empty(buffer.DrainInterval());
        Parallel.For(0, 300, i => buffer.Record("GET", 200, $"ahaarly-1.0.{i}.apk", "IN"));
        var bounded = buffer.DrainInterval();
        Assert.Equal(257, bounded.Count);
        Assert.Contains(new DownloadCountPayload("other", "", 44), bounded);
        Assert.Equal(300L, bounded.Sum(row => row.Count));
        Assert.Empty(buffer.DrainInterval());
    }

    private sealed class AccountClock(DateTimeOffset now) : TimeProvider
    {
        public DateTimeOffset Now { get; set; } = now;
        public override DateTimeOffset GetUtcNow() => Now;
    }

    [Fact]
    public async Task OB_L1_counts_only_account_aggregates_with_utc_and_rolling_boundaries()
    {
        var now = new DateTimeOffset(2026, 12, 13, 12, 0, 0, TimeSpan.Zero);
        var clock = new AccountClock(now);
        await using var sqlite = new SqliteConnection("Data Source=:memory:");
        await sqlite.OpenAsync();
        await using var db = new CatalogDb(new DbContextOptionsBuilder<CatalogDb>().UseSqlite(sqlite).Options, clock);
        await db.Database.EnsureCreatedAsync();
        Assert.Equal(new AccountTotalsPayload(0, 0, 0, 0, 0),
            await TelemetryReporter.ReadAccountTotalsAsync(db, now, CancellationToken.None));
        var samples = new[]
        {
            (now.AddHours(-1), now.AddHours(-1)),
            (now.AddDays(-40), now.AddDays(-1)),
            (now.AddDays(-40), now.AddDays(-7)),
            (now.AddDays(-40), now.AddDays(-30)),
            (now.AddDays(-40), now.AddDays(-30).AddMinutes(-1)),
            (now.AddDays(-40), now.AddMinutes(1)),
        };
        for (var i = 0; i < samples.Length; i++)
        {
            clock.Now = samples[i].Item1;
            db.Users.Add(new UserAccount
            {
                GoogleSub = $"synthetic-{i}", Email = $"sample-{i}@example.invalid",
                DisplayName = "Synthetic", LastSeenAt = samples[i].Item2,
            });
            await db.SaveChangesAsync();
        }
        var totals = await TelemetryReporter.ReadAccountTotalsAsync(db, now, CancellationToken.None);
        Assert.Equal(new AccountTotalsPayload(6, 1, 2, 3, 4), totals);
        using var payload = JsonDocument.Parse(JsonSerializer.Serialize(totals, new JsonSerializerOptions(JsonSerializerDefaults.Web)));
        Assert.Equal(new[] { "active1d", "active30d", "active7d", "newToday", "total" },
            payload.RootElement.EnumerateObject().Select(property => property.Name).OrderBy(name => name, StringComparer.Ordinal));
        Assert.All(payload.RootElement.EnumerateObject(), property => Assert.Equal(JsonValueKind.Number, property.Value.ValueKind));
    }

    [Fact]
    public async Task OB_L10_counts_only_business_gauges_and_excludes_disabled_accounts()
    {
        var now = new DateTimeOffset(2026, 12, 15, 12, 0, 0, TimeSpan.Zero);
        await using var sqlite = new SqliteConnection("Data Source=:memory:");
        await sqlite.OpenAsync();
        await using var db = new CatalogDb(new DbContextOptionsBuilder<CatalogDb>().UseSqlite(sqlite).Options, new AccountClock(now));
        await db.Database.EnsureCreatedAsync();
        Assert.Equal(new BusinessTotalsPayload(5, 0, 0, 0, 0, 0, 0, 0, 0, 0),
            await TelemetryReporter.ReadBusinessTotalsAsync(db, 5, CancellationToken.None));
        for (var i = 0; i < 3; i++)
            db.Users.Add(new UserAccount {
                GoogleSub = $"business-{i}", Email = $"business-{i}@example.invalid",
                DisplayName = "Synthetic", LastSeenAt = now,
                WaitlistedAt = i == 1 ? now : null, DisabledAt = i == 2 ? now : null
            });
        db.Drafts.Add(new CatalogDraft { Barcode = "00000096385074", Document = "{}", Action = "add" });
        db.Drafts.Add(new CatalogDraft { Barcode = "01234567890128", Document = "{}", Action = "add", ReviewedAt = now, Decision = "approved" });
        db.Products.Add(new CatalogProduct { Barcode = "01234567890128", Document = "{}", SearchName = "Synthetic", SearchBrand = "Synthetic", Version = 1 });
        db.Products.Add(new CatalogProduct { Barcode = "00036000291452", Document = "{}", SearchName = "Retired", SearchBrand = "Synthetic", Version = 1, Retired = true });
        db.Reports.Add(new AiReplyReport { Reply = "synthetic", Reason = "other", AppVersion = "0.1.0" });
        await db.SaveChangesAsync();
        var totals = await TelemetryReporter.ReadBusinessTotalsAsync(db, 0, CancellationToken.None);
        Assert.Equal(new BusinessTotalsPayload(0, 1, 1, 2, 1, 1, 1, 1, 1, 0), totals);
        using var payload = JsonDocument.Parse(JsonSerializer.Serialize(totals, new JsonSerializerOptions(JsonSerializerDefaults.Web)));
        Assert.Equal(10, payload.RootElement.EnumerateObject().Count());
        Assert.All(payload.RootElement.EnumerateObject(), property => Assert.Equal(JsonValueKind.Number, property.Value.ValueKind));
    }

    [Fact]
    public async Task AV_22_counts_only_ai_check_totals_for_the_previous_utc_day()
    {
        var now = new DateTimeOffset(2026, 12, 15, 12, 0, 0, TimeSpan.Zero);
        var day = new DateTimeOffset(2026, 12, 14, 0, 0, 0, TimeSpan.Zero);
        await using var sqlite = new SqliteConnection("Data Source=:memory:");
        await sqlite.OpenAsync();
        await using var db = new CatalogDb(new DbContextOptionsBuilder<CatalogDb>().UseSqlite(sqlite).Options, new AccountClock(now));
        await db.Database.EnsureCreatedAsync();
        Assert.Equal(new AiCheckTotalsPayload(0, 0, 0, 0, 0, 0, 0, 0),
            await TelemetryReporter.ReadAiCheckTotalsAsync(db, day, CancellationToken.None));
        var suggestion = new Ahaarly.Api.Admin.AiSuggestion("protein_g", 3m, "fill", null,
            "https://example.invalid/synthetic", "Protein 3 g", "per_100", null, "not_shown");
        var result = new Ahaarly.Api.Admin.AiCheckResult([], [suggestion, suggestion with { Field = "fiber_g" }],
            new Ahaarly.Api.Admin.AiIdentity("yes", "Synthetic"), 1).Encode();
        AdminAiCheck Check(DateTimeOffset at, string outcome, string? json, int dropped, decimal? cost) => new()
        {
            Barcode = "00000096385074", Operator = "operator@example.invalid", CheckedAt = at, Model = "synthetic-model",
            InputTokens = 1000, OutputTokens = 200, Outcome = outcome, Result = json, Dropped = dropped, CostEstimate = cost
        };
        var applied = Check(day.AddHours(2), "ok", result, 1, 0.0123456m);
        applied.AppliedAt = day.AddHours(3);
        applied.Applied = 2;
        db.AiChecks.Add(applied);
        db.AiChecks.Add(Check(day.AddHours(5), "failed", null, 0, null));
        db.AiChecks.Add(new AdminAiCheck { Barcode = "00000096385074", Operator = "operator@example.invalid",
            CheckedAt = day.AddHours(6), Model = "synthetic-model", Outcome = "pending" });
        var older = Check(day.AddDays(-1), "ok", result, 0, 1m);
        older.AppliedAt = day.AddHours(1);
        older.Applied = 1;
        db.AiChecks.Add(older);
        db.AiChecks.Add(Check(day.AddDays(1), "ok", result, 0, 1m));
        await db.SaveChangesAsync();
        var totals = await TelemetryReporter.ReadAiCheckTotalsAsync(db, day, CancellationToken.None);
        Assert.Equal(new AiCheckTotalsPayload(3, 1, 2, 3, 1, 2000, 400, 12346), totals);
        var json = JsonSerializer.Serialize(totals, new JsonSerializerOptions(JsonSerializerDefaults.Web));
        Assert.DoesNotContain("00000096385074", json);
        Assert.DoesNotContain("example.invalid", json);
        using var payload = JsonDocument.Parse(json);
        Assert.Equal(8, payload.RootElement.EnumerateObject().Count());
        Assert.All(payload.RootElement.EnumerateObject(), property => Assert.Equal(JsonValueKind.Number, property.Value.ValueKind));
    }

    [Fact]
    public async Task OB_03_sends_authenticated_heartbeat_with_runtime_db_http_and_catalog_metrics()
    {
        var captured = new ConcurrentQueue<(string? Authorization, string Body)>();
        var telemetryLog = new TelemetryLog();
        var responseStatus = HttpStatusCode.Accepted;
        // The keeper keeps a shared in-memory database alive; each scope owns its own
        // connection, because the retention services query it while the test creates it.
        await using var sqlite = new SqliteConnection(new SqliteConnectionStringBuilder
        {
            DataSource = $"telemetry-{Guid.NewGuid():N}",
            Mode = SqliteOpenMode.Memory,
            Cache = SqliteCacheMode.Shared,
        }.ToString());
        await sqlite.OpenAsync();

        await using var factory = new WebApplicationFactory<Program>().WithWebHostBuilder(builder =>
        {
            builder.ConfigureAppConfiguration((_, config) =>
            {
                config.AddInMemoryCollection(new Dictionary<string, string?>
                {
                    ["ConnectionStrings:Catalog"] = "Data Source=:memory:",
                    ["Telemetry:Endpoint"] = "https://ahaarly.piyushdoorwar.com/telemetry/v1/backend",
                    ["Telemetry:Secret"] = "unit-test-telemetry-key-987654",
                    ["Telemetry:Version"] = "0.3.3",
                    ["Telemetry:IntervalSeconds"] = "3600",
                });
            });
            builder.ConfigureServices(services =>
            {
                services.RemoveAll<DbContextOptions<CatalogDb>>();
                services.RemoveAll<IDbContextOptionsConfiguration<CatalogDb>>();
                services.AddDbContext<CatalogDb>(options => options.UseSqlite(sqlite.ConnectionString));
                services.AddSingleton<ILogger<TelemetryReporter>>(telemetryLog);
                services.AddHttpClient(TelemetryReporter.HttpClientName)
                    .ConfigurePrimaryHttpMessageHandler(() => new StubHandler((request, body) =>
                    {
                        captured.Enqueue((request.Headers.Authorization?.ToString(), body));
                        return new HttpResponseMessage(responseStatus);
                    }));
            });
        });

        using (var init = factory.Services.CreateScope())
        {
            var db = init.ServiceProvider.GetRequiredService<CatalogDb>();
            await db.Database.EnsureCreatedAsync();
        }

        using var client = factory.CreateClient();
        // Exercise HTTP middleware and LookupSnapshot counters before triggering a heartbeat.
        var unauthResp = await client.GetAsync("/api/v1/catalog/products/8901030865275");
        Assert.Equal(HttpStatusCode.Unauthorized, unauthResp.StatusCode);

        var healthResp = await client.GetAsync("/api/health");
        Assert.Equal(HttpStatusCode.OK, healthResp.StatusCode);

        var lookups = factory.Services.GetRequiredService<LookupSnapshot>();
        lookups.Record(LookupOutcome.Catalog, TimeSpan.FromMilliseconds(4));
        lookups.Record(LookupOutcome.Catalog, TimeSpan.FromMilliseconds(5));
        lookups.Record(LookupOutcome.Missing, TimeSpan.FromMilliseconds(85));
        lookups.Record(LookupOutcome.Unavailable, TimeSpan.FromMilliseconds(210));

        var downloadBuffer = factory.Services.GetRequiredService<DownloadTelemetryBuffer>();
        downloadBuffer.Record("GET", 200, "ahaarly-0.3.3.apk", "IN");
        downloadBuffer.Record("GET", 206, "ahaarly-0.3.3.apk", "IN");
        var reporter = factory.Services.GetRequiredService<TelemetryReporter>();
        Assert.True(reporter.IsEnabled);
        await reporter.SendHeartbeatOnceAsync(CancellationToken.None);

        Assert.True(captured.TryDequeue(out var sent));
        Assert.Equal("Bearer unit-test-telemetry-key-987654", sent.Authorization);

        using var doc = JsonDocument.Parse(sent.Body);
        var root = doc.RootElement;
        Assert.Equal("heartbeat", root.GetProperty("kind").GetString());
        Assert.Equal("0.3.3", root.GetProperty("version").GetString());
        Assert.Equal("ok", root.GetProperty("status").GetString());

        var metrics = root.GetProperty("metrics");
        Assert.True(metrics.GetProperty("workingSetMb").GetDouble() > 0);
        Assert.True(metrics.GetProperty("gcHeapMb").GetDouble() > 0);
        Assert.True(metrics.GetProperty("threadCount").GetInt32() >= 1);
        Assert.True(metrics.GetProperty("postgresReady").GetBoolean());
        Assert.Equal(1, metrics.GetProperty("httpRequests").GetInt64());
        Assert.Equal(2, metrics.GetProperty("catalogHits").GetInt64());
        Assert.Equal(1, metrics.GetProperty("catalogMisses").GetInt64());
        Assert.Equal(1, metrics.GetProperty("catalogUnavailable").GetInt64());
        var accounts = root.GetProperty("accounts");
        Assert.Equal(5, accounts.EnumerateObject().Count());
        Assert.All(accounts.EnumerateObject(), property => Assert.Equal(0L, property.Value.GetInt64()));
        var business = root.GetProperty("business");
        Assert.Equal(10, business.EnumerateObject().Count());
        Assert.All(business.EnumerateObject(), property => Assert.Equal(JsonValueKind.Number, property.Value.ValueKind));
        var download = Assert.Single(root.GetProperty("downloads").EnumerateArray());
        Assert.Equal(3, download.EnumerateObject().Count());
        Assert.Equal("0.3.3", download.GetProperty("version").GetString());
        Assert.Equal("IN", download.GetProperty("country").GetString());
        Assert.Equal(2, download.GetProperty("count").GetInt64());
        Assert.Empty(downloadBuffer.DrainInterval());
        Assert.Empty(telemetryLog.Warnings);

        responseStatus = HttpStatusCode.Unauthorized;
        await reporter.SendHeartbeatOnceAsync(CancellationToken.None);

        Assert.Equal("Telemetry heartbeat was not accepted. HTTP status: 401.", Assert.Single(telemetryLog.Warnings));
    }

    [Fact]
    public void OB_04_builds_scrubbed_server_error_without_exception_message_barcodes_or_tokens()
    {
        var settings = new TelemetrySettings(
            new Uri("https://ahaarly.piyushdoorwar.com/telemetry/v1/backend"),
            "unit-test-key",
            "production",
            "0.3.3",
            TimeSpan.FromSeconds(60));

        var httpContext = new DefaultHttpContext();
        httpContext.Request.Path = "/api/v1/catalog/products/8901030865275";
        httpContext.Request.Headers.Authorization = "Bearer secret-user-session-xyz";
        var endpoint = new RouteEndpoint(
            _ => Task.CompletedTask,
            RoutePatternFactory.Parse("/api/v1/catalog/products/{barcode}"),
            order: 0,
            EndpointMetadataCollection.Empty,
            displayName: "ProductLookup");
        httpContext.SetEndpoint(endpoint);

        Exception thrown;
        try
        {
            throw new InvalidOperationException(
                "Failed SQL for user@example.com barcode 8901030865275 with Bearer secret-user-session-xyz and sk-ant-api03-secret");
        }
        catch (Exception ex)
        {
            thrown = ex;
        }

        var route = TelemetryReporter.ResolveRouteTemplate(httpContext);
        Assert.Equal("/api/v1/catalog/products/{barcode}", route);

        var payload = TelemetryReporter.BuildServerErrorPayload(settings, route, 503, thrown);
        var json = JsonSerializer.Serialize(payload, new JsonSerializerOptions(JsonSerializerDefaults.Web));

        Assert.Contains("System.InvalidOperationException", json, StringComparison.Ordinal);
        Assert.Contains("/api/v1/catalog/products/{barcode}", json, StringComparison.Ordinal);
        Assert.DoesNotContain("8901030865275", json, StringComparison.Ordinal);
        Assert.DoesNotContain("user@example.com", json, StringComparison.Ordinal);
        Assert.DoesNotContain("secret-user-session-xyz", json, StringComparison.Ordinal);
        Assert.DoesNotContain("sk-ant-", json, StringComparison.Ordinal);
        Assert.NotEmpty(payload.Frames);
    }

    private sealed class TelemetryLog : ILogger<TelemetryReporter>
    {
        internal ConcurrentQueue<string> Warnings { get; } = new();
        public IDisposable? BeginScope<TState>(TState state) where TState : notnull => null;
        public bool IsEnabled(LogLevel logLevel) => logLevel == LogLevel.Warning;
        public void Log<TState>(LogLevel level, EventId id, TState state, Exception? exception,
            Func<TState, Exception?, string> formatter)
        {
            if (IsEnabled(level))
                Warnings.Enqueue(formatter(state, exception));
        }
    }

    private sealed class StubHandler(
        Func<HttpRequestMessage, string, HttpResponseMessage> handler) : HttpMessageHandler
    {
        protected override async Task<HttpResponseMessage> SendAsync(
            HttpRequestMessage request, CancellationToken cancellationToken)
        {
            var body = request.Content is null
                ? ""
                : await request.Content.ReadAsStringAsync(cancellationToken);
            return handler(request, body);
        }
    }
}
