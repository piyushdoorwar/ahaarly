using System.Collections.Concurrent;
using System.Net;
using System.Text;
using Ahaarly.Api.Admin;
using Ahaarly.Api.Catalog;
using Microsoft.AspNetCore.Mvc.Testing;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.Configuration;
using Microsoft.Extensions.DependencyInjection;
using Microsoft.Extensions.DependencyInjection.Extensions;
using Microsoft.Extensions.Logging;

namespace Ahaarly.Api.Tests;

public sealed class AdminAiReviewTests
{
    internal const string Operator = "operator@example.com";
    private const string Origin = "https://ahaarly.piyushdoorwar.com";

    [Fact]
    public void AV_10_rule_checks_flag_inconsistent_per_100_values()
    {
        var product = CatalogFixtures.Product with
        {
            Nutrients = new()
            {
                ["kcal"] = 350, ["protein_g"] = 18, ["carbs_g"] = 56, ["fat_g"] = 6,
                ["sugar"] = 60, ["saturated_fat"] = 7, ["sodium"] = 45_000,
            },
        };

        var flags = AdminReviewRules.Check(product);

        Assert.All(flags, flag => Assert.Equal("rule", flag.Source));
        Assert.Contains(flags, flag => flag.Field == "sugar" && flag.Severity == "error");
        Assert.Contains(flags, flag => flag.Field == "saturated_fat" && flag.Severity == "error");
        Assert.Contains(flags, flag => flag.Field == "sodium" && flag.Reason.Contains("salt"));
    }

    [Fact]
    public void AV_10_rule_checks_include_the_energy_rule_and_pass_a_consistent_draft()
    {
        Assert.Empty(AdminReviewRules.Check(CatalogFixtures.Product));

        var flags = AdminReviewRules.Check(CatalogFixtures.Product with
        {
            Nutrients = new() { ["kcal"] = 900, ["protein_g"] = 18, ["carbs_g"] = 56, ["fat_g"] = 6 },
        });

        var energy = Assert.Single(flags);
        Assert.Equal("kcal", energy.Field);
        Assert.Equal("rule", energy.Source);
    }

    [Fact]
    public async Task AV_10_review_page_shows_rule_flags_without_a_key()
    {
        using var keys = new CatalogAdminTests.AccessIssuer();
        await using var harness = await OriginAsync(keys);
        using var admin = Admin(harness, keys.Token());
        var form = ProductForm();
        form["sugar"] = "70";
        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, "/admin/review/new", form)).StatusCode);

        var html = await admin.GetStringAsync("/admin/review/" + CatalogFixtures.Barcode);

        Assert.Contains("data-rule-checks", html);
        Assert.Contains("data-flag-source=\"rule\" data-flag-field=\"sugar\"", html);
        Assert.Contains("are higher than carbohydrate", html);
    }

    private const string Second = "second@example.com";
    internal const string OperatorKey = "fixture-operator-key-0123456789-Qz7Wk";
    internal const string KeySuffix = "Qz7Wk";
    private static readonly string EncryptionKey = Convert.ToBase64String(Enumerable.Range(1, 32).Select(i => (byte)i).ToArray());
    internal const string Settings = "/admin/settings/ai";

    [Fact]
    public async Task AV_01_without_an_encryption_key_settings_and_saves_are_not_configured()
    {
        using var keys = new CatalogAdminTests.AccessIssuer();
        var anthropic = new FakeAnthropic();
        await using var harness = await OriginAsync(keys, services: anthropic.Register);
        using var admin = Admin(harness, keys.Token());

        using var page = await admin.GetAsync(Settings);
        Assert.Contains(AdminAiSettings.NotConfigured, await page.Content.ReadAsStringAsync());
        using var save = await PostForm(admin, Settings, SaveKey());
        Assert.Equal(HttpStatusCode.ServiceUnavailable, save.StatusCode);
        Assert.Empty(anthropic.Keys);
        await using var scope = harness.Factory.Services.CreateAsyncScope();
        Assert.Empty(await scope.ServiceProvider.GetRequiredService<CatalogDb>().AiKeys.ToListAsync());
    }

    [Fact]
    public async Task AV_01_AV_02_saved_key_is_encrypted_audited_and_never_shown_again()
    {
        using var keys = new CatalogAdminTests.AccessIssuer();
        var anthropic = new FakeAnthropic();
        var logs = new CapturedLogs();
        await using var harness = await OriginAsync(keys, Configured(), services => { anthropic.Register(services); logs.Register(services); });
        using var admin = Admin(harness, keys.Token());

        using var saved = await PostForm(admin, Settings, SaveKey());
        Assert.Equal(HttpStatusCode.Found, saved.StatusCode);
        var html = await admin.GetStringAsync(saved.Headers.Location!.ToString());
        Assert.Contains("API key checked and saved.", html);
        Assert.Contains("Not used yet", html);
        Assert.Contains("fixture-model", html);
        Assert.DoesNotContain(KeySuffix, html);
        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, Settings, SaveKey())).StatusCode);
        using var removed = await PostForm(admin, Settings, new() { ["intent"] = "remove" });
        Assert.Equal(HttpStatusCode.Found, removed.StatusCode);
        Assert.Contains("No key saved", await admin.GetStringAsync(Settings));

        await using var scope = harness.Factory.Services.CreateAsyncScope();
        var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
        Assert.Empty(await db.AiKeys.ToListAsync());
        var audit = await db.Audit.AsNoTracking().Where(row => row.Action.StartsWith("ai_key_")).OrderBy(row => row.CreatedAt).ToListAsync();
        Assert.Equal(["ai_key_set", "ai_key_replaced", "ai_key_removed"], audit.Select(row => row.Action));
        Assert.All(audit, row =>
        {
            Assert.Equal(Operator, row.CreatedBy);
            Assert.Null(row.Before);
            Assert.Null(row.After);
            Assert.Null(row.Reason);
        });
        Assert.DoesNotContain(logs.Lines, line => line.Contains(KeySuffix, StringComparison.Ordinal));
    }

    [Fact]
    public void AV_01_AV_04_ciphertext_hides_the_key_and_opens_only_for_its_operator()
    {
        var key = Convert.FromBase64String(EncryptionKey);
        var sealedValue = AdminAiCrypto.Seal(key, Operator.ToUpperInvariant(), OperatorKey);

        Assert.DoesNotContain(KeySuffix, Encoding.UTF8.GetString(sealedValue));
        Assert.Equal(OperatorKey, AdminAiCrypto.Open(key, Operator, sealedValue));
        Assert.Null(AdminAiCrypto.Open(key, Second, sealedValue));
        Assert.Null(AdminAiCrypto.Open(new byte[32], Operator, sealedValue));
    }

    [Fact]
    public async Task AV_03_rejected_or_unreachable_keys_are_not_stored()
    {
        using var keys = new CatalogAdminTests.AccessIssuer();
        var anthropic = new FakeAnthropic { Outcome = KeyCheck.Rejected };
        await using var harness = await OriginAsync(keys, Configured(), anthropic.Register);
        using var admin = Admin(harness, keys.Token());

        using var rejected = await PostForm(admin, Settings, SaveKey());
        Assert.Equal(HttpStatusCode.BadRequest, rejected.StatusCode);
        var body = await rejected.Content.ReadAsStringAsync();
        Assert.Contains("Anthropic did not accept this key. Nothing was stored.", body);
        Assert.DoesNotContain(KeySuffix, body);
        anthropic.Outcome = KeyCheck.Unavailable;
        using var offline = await PostForm(admin, Settings, SaveKey());
        Assert.Equal(HttpStatusCode.ServiceUnavailable, offline.StatusCode);
        Assert.Contains("Try again", await offline.Content.ReadAsStringAsync());

        Assert.Equal([OperatorKey, OperatorKey], anthropic.Keys);
        await using var scope = harness.Factory.Services.CreateAsyncScope();
        Assert.Empty(await scope.ServiceProvider.GetRequiredService<CatalogDb>().AiKeys.ToListAsync());
    }

    [Fact]
    public async Task AV_04_keys_belong_to_one_operator_and_removed_operators_lose_them()
    {
        using var keys = new CatalogAdminTests.AccessIssuer();
        var anthropic = new FakeAnthropic();
        await using var harness = await OriginAsync(keys, Configured(), anthropic.Register);
        using var first = Admin(harness, keys.Token());
        using var second = Admin(harness, keys.Token(Second));
        Assert.Equal(HttpStatusCode.Found, (await PostForm(first, Settings, SaveKey())).StatusCode);
        Assert.Contains("No key saved", await second.GetStringAsync(Settings));
        Assert.Equal(HttpStatusCode.Found, (await PostForm(second, Settings, SaveKey("fixture-second-key-0123456789-AbCdE"))).StatusCode);
        Assert.Equal(HttpStatusCode.Found, (await PostForm(second, Settings, new() { ["intent"] = "remove" })).StatusCode);

        await using (var scope = harness.Factory.Services.CreateAsyncScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            Assert.Equal(Operator, Assert.Single(await db.AiKeys.ToListAsync()).Email);
        }
        Assert.Equal(HttpStatusCode.Found, (await PostForm(second, Settings, SaveKey("fixture-second-key-0123456789-AbCdE"))).StatusCode);
        var narrowed = new AdminAiSettings(new ConfigurationBuilder().AddInMemoryCollection(new Dictionary<string, string?>
        {
            ["Admin:AllowedEmails"] = Operator,
        }).Build());
        await using (var scope = harness.Factory.Services.CreateAsyncScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            Assert.Equal(1, await AdminAiEndpoints.RemoveKeysOfRemovedOperatorsAsync(db, narrowed, CancellationToken.None));
            Assert.Equal(Operator, Assert.Single(await db.AiKeys.AsNoTracking().ToListAsync()).Email);
        }
    }

    [Fact]
    public void AV_17_shipped_prices_give_a_cost_for_the_current_models()
    {
        var settings = new AdminAiSettings(new ConfigurationBuilder()
            .AddJsonFile(Path.Combine(AppContext.BaseDirectory, "appsettings.json")).Build());
        foreach (var model in new[] { "claude-fable-5-2", "claude-opus-5-5", "claude-sonnet-5-5" })
            Assert.NotNull(settings.Price(model));
        // 10,000 input, 2,000 output, 3 searches at $4 / $20 per million and $10 per thousand.
        Assert.Equal(0.11m, settings.Price("claude-opus-5-5")!.Estimate(10_000, 2_000, 3));
        Assert.Null(settings.Price("unknown-model"));
    }

    [Fact]
    public async Task AV_19_ai_routes_use_the_admin_gate_and_same_origin_posts()
    {
        using var keys = new CatalogAdminTests.AccessIssuer();
        var anthropic = new FakeAnthropic();
        await using var harness = await OriginAsync(keys, Configured(), anthropic.Register);
        using var anonymous = harness.Factory.CreateClient(new WebApplicationFactoryClientOptions { AllowAutoRedirect = false });
        using var outsider = Admin(harness, keys.Token("outsider@example.com"));
        using var admin = Admin(harness, keys.Token());

        Assert.Equal(HttpStatusCode.Unauthorized, (await anonymous.GetAsync(Settings)).StatusCode);
        Assert.Equal(HttpStatusCode.Forbidden, (await outsider.GetAsync(Settings)).StatusCode);
        Assert.Equal(HttpStatusCode.Forbidden, (await PostForm(outsider, Settings, SaveKey())).StatusCode);
        Assert.Equal(HttpStatusCode.Forbidden, (await PostForm(admin, Settings, SaveKey(), origin: null)).StatusCode);
        Assert.Equal(HttpStatusCode.Forbidden, (await PostForm(admin, Settings, SaveKey(), origin: "https://evil.example")).StatusCode);
        Assert.Empty(anthropic.Keys);
    }

    internal static Dictionary<string, string> SaveKey(string key = OperatorKey) => new() { ["intent"] = "save", ["apiKey"] = key };

    internal static Dictionary<string, string?> Configured() => new()
    {
        ["AdminAi:KeyEncryptionKey"] = EncryptionKey,
        ["AdminAi:DefaultModel"] = "fixture-model",
    };

    internal sealed class FakeAnthropic : IAnthropicGateway
    {
        internal KeyCheck Outcome { get; set; } = KeyCheck.Ok;
        internal ConcurrentQueue<string> Keys { get; } = new();

        internal void Register(IServiceCollection services)
        {
            services.RemoveAll<IAnthropicGateway>();
            services.AddSingleton<IAnthropicGateway>(this);
        }

        public Task<ModelsResult> ListModelsAsync(string apiKey, CancellationToken cancellation)
        {
            Keys.Enqueue(apiKey);
            return Task.FromResult(new ModelsResult(Outcome, Outcome == KeyCheck.Ok
                ? [new AiModel("fixture-model", "Fixture model", true), new AiModel("fixture-plain", "Fixture plain", false)]
                : []));
        }

        internal ConcurrentQueue<string> ReviewKeys { get; } = new();
        internal ConcurrentQueue<System.Text.Json.Nodes.JsonObject> Requests { get; } = new();
        internal Func<CancellationToken, Task<AiReply>>? Review { get; set; }

        public Task<AiReply> ReviewAsync(string apiKey, System.Text.Json.Nodes.JsonObject request, CancellationToken cancellation)
        {
            ReviewKeys.Enqueue(apiKey);
            Requests.Enqueue(request);
            return Review?.Invoke(cancellation) ?? throw new AdminAiFailure("No review was set up for this test.");
        }
    }

    internal sealed class CapturedLogs : ILoggerProvider
    {
        internal ConcurrentQueue<string> Lines { get; } = new();
        internal void Register(IServiceCollection services) => services.AddSingleton<ILoggerProvider>(this);
        public ILogger CreateLogger(string categoryName) => new Logger(this);
        public void Dispose() { }

        private sealed class Logger(CapturedLogs sink) : ILogger
        {
            public IDisposable? BeginScope<TState>(TState state) where TState : notnull => null;
            public bool IsEnabled(LogLevel logLevel) => true;
            public void Log<TState>(LogLevel logLevel, EventId eventId, TState state, Exception? exception,
                Func<TState, Exception?, string> formatter) =>
                sink.Lines.Enqueue(formatter(state, exception) + " " + exception);
        }
    }

    internal static Task<TestOrigin> OriginAsync(CatalogAdminTests.AccessIssuer keys,
        IReadOnlyDictionary<string, string?>? config = null,
        Action<Microsoft.Extensions.DependencyInjection.IServiceCollection>? services = null,
        string? isolatedPostgres = null)
    {
        var settings = new Dictionary<string, string?>
        {
            ["CloudflareAccess:Issuer"] = "https://catalog-test.cloudflareaccess.com",
            ["CloudflareAccess:Audience"] = "catalog-admin-test",
            ["Admin:AllowedEmails"] = Operator + ",second@example.com",
            ["Admin:Origin"] = Origin,
        };
        foreach (var (key, value) in config ?? new Dictionary<string, string?>())
            settings[key] = value;
        return TestOrigin.CreateAsync(extraConfig: settings, documentRetriever: keys.Retriever, configureServices: services, isolatedPostgres: isolatedPostgres);
    }

    internal static HttpClient Admin(TestOrigin harness, string token)
    {
        var client = harness.Factory.CreateClient(new WebApplicationFactoryClientOptions { AllowAutoRedirect = false });
        client.DefaultRequestHeaders.Add("Cf-Access-Jwt-Assertion", token);
        return client;
    }

    internal static async Task<HttpResponseMessage> PostForm(HttpClient client, string path,
        Dictionary<string, string> values, string? origin = Origin)
    {
        if (path.Contains("/check/", StringComparison.Ordinal) && !values.ContainsKey("requestId"))
            values = new(values) { ["requestId"] = Guid.CreateVersion7().ToString("D") };
        using var request = new HttpRequestMessage(HttpMethod.Post, path) { Content = new FormUrlEncodedContent(values) };
        if (origin is not null)
            request.Headers.Add("Origin", origin);
        return await client.SendAsync(request);
    }

    internal static Dictionary<string, string> ProductForm() => new()
    {
        ["barcode"] = "1234567890128", ["name"] = "Masala Chana", ["brand"] = "Kāfi Kitchen",
        ["quantity"] = "180 g", ["basis"] = "g", ["kcal"] = "350", ["protein_g"] = "18",
        ["carbs_g"] = "56", ["fat_g"] = "6", ["sodium"] = "120", ["source"] = "label_photo",
    };
}
