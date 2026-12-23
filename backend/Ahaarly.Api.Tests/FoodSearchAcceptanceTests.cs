using System.Collections.Concurrent;
using System.Net;
using System.Net.Http.Headers;
using System.Net.Http.Json;
using System.Text;
using System.Text.Json;
using Ahaarly.Api.Admin;
using Ahaarly.Api.Catalog;
using Ahaarly.Api.Credits;
using Microsoft.AspNetCore.Mvc.Testing;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.DependencyInjection;
using Microsoft.Extensions.DependencyInjection.Extensions;
using Microsoft.Extensions.Logging;
using AccessIssuer = Ahaarly.Api.Tests.CatalogAdminTests.AccessIssuer;

namespace Ahaarly.Api.Tests;

/// <summary>Black-box acceptance for spec 15 LT-12a, LT-15 and spec 27 SC-28, SC-29. Foods are invented.</summary>
public sealed class FoodSearchAcceptanceTests
{
    private const string Search = "/api/v1/catalog/search";
    private const string Drafts = "/api/v1/catalog/drafts";
    private const string Barcode = "1234567890128";

    private sealed class OkGateway : IAnthropicGateway
    {
        public Task<ModelsResult> ListModelsAsync(string candidate, CancellationToken cancellation) =>
            Task.FromResult(new ModelsResult(KeyCheck.Ok, []));
        public Task<AiReply> ReviewAsync(string candidate, System.Text.Json.Nodes.JsonObject request, CancellationToken cancellation) =>
            throw new NotSupportedException();
    }

    private sealed class Logs : ILoggerProvider
    {
        public ConcurrentQueue<string> Messages { get; } = new();
        public ILogger CreateLogger(string categoryName) => new Entry(Messages);
        public void Dispose() { }
        private sealed class Entry(ConcurrentQueue<string> sink) : ILogger
        {
            public IDisposable? BeginScope<TState>(TState state) where TState : notnull => null;
            public bool IsEnabled(LogLevel logLevel) => true;
            public void Log<TState>(LogLevel logLevel, EventId eventId, TState state, Exception? exception,
                Func<TState, Exception?, string> formatter) => sink.Enqueue(formatter(state, exception));
        }
    }

    private static Task<TestOrigin> OriginAsync(AccessIssuer keys, TestGoogleIssuer google, Logs? logs = null,
        TimeProvider? clock = null, Dictionary<string, string?>? extra = null)
    {
        var config = new Dictionary<string, string?>
        {
            ["CloudflareAccess:Issuer"] = "https://catalog-test.cloudflareaccess.com",
            ["CloudflareAccess:Audience"] = "catalog-admin-test",
            ["Admin:AllowedEmails"] = "operator@example.com",
            ["Admin:Origin"] = "https://ahaarly.com",
            ["RateLimits:AiPerMinute"] = "1000",
            ["RateLimits:AccountPerMinute"] = "1000",
            ["HostedAi:KeyEncryptionKey"] = Convert.ToBase64String(Enumerable.Range(21, 32).Select(i => (byte)i).ToArray()),
        };
        foreach (var kv in extra ?? []) config[kv.Key] = kv.Value;
        return TestOrigin.CreateAsync(config, keys.Retriever, google, clock, configureServices: services =>
        {
            services.RemoveAll<IAnthropicGateway>();
            services.AddSingleton<IAnthropicGateway, OkGateway>();
            if (logs is not null) services.AddLogging(b => b.AddProvider(logs).SetMinimumLevel(LogLevel.Trace));
        });
    }

    private static async Task<HttpClient> Phone(TestOrigin origin, TestGoogleIssuer google, string sub = "buyer-1")
    {
        var client = origin.Factory.CreateClient();
        client.DefaultRequestHeaders.Authorization = new AuthenticationHeaderValue("Bearer",
            await origin.SignInAsync(client, google, sub, sub + "@example.com"));
        return client;
    }

    private static HttpClient Admin(TestOrigin origin, AccessIssuer keys)
    {
        var client = origin.Factory.CreateClient(new WebApplicationFactoryClientOptions { AllowAutoRedirect = false });
        client.DefaultRequestHeaders.Add("Cf-Access-Jwt-Assertion", keys.Token());
        return client;
    }

    private static async Task<HttpStatusCode> Form(HttpClient admin, string path, Dictionary<string, string> values)
    {
        using var request = new HttpRequestMessage(HttpMethod.Post, path) { Content = new FormUrlEncodedContent(values) };
        request.Headers.Add("Origin", "https://ahaarly.com");
        using var response = await admin.SendAsync(request);
        return response.StatusCode;
    }

    private static Dictionary<string, string> ProductForm() => new()
    {
        ["barcode"] = Barcode, ["name"] = "Masala Chana", ["brand"] = "Invented Kitchen",
        ["quantity"] = "180 g", ["basis"] = "g", ["kcal"] = "350", ["protein_g"] = "18", ["carbs_g"] = "56",
        ["fat_g"] = "6", ["sodium"] = "120", ["fiber_g"] = "9", ["source"] = "label_photo",
        ["ingredients"] = "SECRETINGREDIENT chickpeas", ["fssaiLicense"] = "10012345678901",
        ["sourceUrl"] = "https://brand.example.com/secretpage",
    };

    private static async Task<JsonElement> Json(HttpResponseMessage response) =>
        await response.Content.ReadFromJsonAsync<JsonElement>();

    [Fact]
    public async Task SC_28_result_carries_the_four_values_and_no_private_fields()
    {
        using var keys = new AccessIssuer();
        using var google = new TestGoogleIssuer();
        await using var origin = await OriginAsync(keys, google);
        using var phone = await Phone(origin, google);
        using var admin = Admin(origin, keys);
        Assert.Equal(HttpStatusCode.Found, await Form(admin, "/admin/catalog/new", ProductForm()));

        using var response = await phone.PostAsJsonAsync(Search, new { query = "masala", offset = 0 });
        Assert.Equal(HttpStatusCode.OK, response.StatusCode);
        var raw = await response.Content.ReadAsStringAsync();
        var row = Assert.Single(JsonDocument.Parse(raw).RootElement.GetProperty("products").EnumerateArray());
        Assert.Equal(350, row.GetProperty("kcal").GetDecimal());
        Assert.Equal(18, row.GetProperty("protein_g").GetDecimal());
        Assert.Equal(56, row.GetProperty("carbs_g").GetDecimal());
        Assert.Equal(6, row.GetProperty("fat_g").GetDecimal());
        foreach (var banned in new[] { "SECRETINGREDIENT", "10012345678901", "secretpage", "sodium\"", "fiber_g", "operator@", "ingredients", "sourceUrl" })
            Assert.DoesNotContain(banned, raw);
    }

    [Fact]
    public async Task SC_28_pages_are_at_most_20_and_no_session_is_401()
    {
        using var keys = new AccessIssuer();
        using var google = new TestGoogleIssuer();
        await using var origin = await OriginAsync(keys, google);
        using var anonymous = origin.Factory.CreateClient();
        Assert.Equal(HttpStatusCode.Unauthorized, (await anonymous.PostAsJsonAsync(Search, new { query = "oats" })).StatusCode);
        using var phone = await Phone(origin, google);
        using var admin = Admin(origin, keys);
        for (var i = 0; i < 22; i++)
        {
            var body = (100000000000L + i).ToString();
            var sum = body.Reverse().Select((c, at) => (c - '0') * (at % 2 == 0 ? 3 : 1)).Sum();
            var form = ProductForm();
            form["barcode"] = body + (10 - sum % 10) % 10;
            form["name"] = $"Masala Chana {i}";
            Assert.Equal(HttpStatusCode.Found, await Form(admin, "/admin/catalog/new", form));
        }
        var page = await Json(await phone.PostAsJsonAsync(Search, new { query = "masala" }));
        Assert.Equal(20, page.GetProperty("products").GetArrayLength());
    }

    [Fact]
    public async Task SC_29_default_is_10_a_minute_and_offset_pages_count()
    {
        using var keys = new AccessIssuer();
        using var google = new TestGoogleIssuer();
        await using var origin = await OriginAsync(keys, google);
        using var phone = await Phone(origin, google);
        for (var i = 0; i < 10; i++)
            Assert.Equal(HttpStatusCode.OK, (await phone.PostAsJsonAsync(Search, new { query = "oats", offset = i * 20 })).StatusCode);
        using var limited = await phone.PostAsJsonAsync(Search, new { query = "oats" });
        Assert.Equal(HttpStatusCode.TooManyRequests, limited.StatusCode);
        Assert.NotNull(limited.Headers.RetryAfter);
        using var other = await Phone(origin, google, "buyer-2");
        Assert.Equal(HttpStatusCode.OK, (await other.PostAsJsonAsync(Search, new { query = "oats" })).StatusCode);
    }

    [Fact]
    public async Task SC_29_default_is_60_a_day_and_rejected_requests_do_not_count()
    {
        using var keys = new AccessIssuer();
        var clock = new ManualTimeProvider(new DateTimeOffset(2026, 12, 20, 6, 0, 0, TimeSpan.Zero));
        using var google = new TestGoogleIssuer(clock);
        await using var origin = await OriginAsync(keys, google, clock: clock,
            extra: new() { ["RateLimits:CatalogSearchPerMinute"] = "1000" });
        using var phone = await Phone(origin, google);
        for (var i = 0; i < 5; i++)
            Assert.Equal(HttpStatusCode.BadRequest, (await phone.PostAsJsonAsync(Search, new { offset = -1 })).StatusCode);
        for (var i = 0; i < 60; i++)
            Assert.Equal(HttpStatusCode.OK, (await phone.PostAsJsonAsync(Search, new { query = "oats" })).StatusCode);
        using var limited = await phone.PostAsJsonAsync(Search, new { query = "oats" });
        Assert.Equal(HttpStatusCode.TooManyRequests, limited.StatusCode);
        Assert.NotNull(limited.Headers.RetryAfter);
    }

    [Fact]
    public async Task SC_29_query_text_is_neither_stored_nor_logged()
    {
        const string marker = "zzqmarker";
        using var keys = new AccessIssuer();
        using var google = new TestGoogleIssuer();
        var logs = new Logs();
        await using var origin = await OriginAsync(keys, google, logs);
        using var phone = await Phone(origin, google);
        Assert.Equal(HttpStatusCode.OK, (await phone.PostAsJsonAsync(Search, new { query = marker })).StatusCode);
        Assert.DoesNotContain(logs.Messages, m => m.Contains(marker, StringComparison.OrdinalIgnoreCase));

        using var scope = origin.Factory.Services.CreateScope();
        var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
        var connection = db.Database.GetDbConnection();
        await db.Database.OpenConnectionAsync();
        var tables = new List<string>();
        using (var command = connection.CreateCommand())
        {
            command.CommandText = "select name from sqlite_master where type='table'";
            using var reader = await command.ExecuteReaderAsync();
            while (await reader.ReadAsync()) tables.Add(reader.GetString(0));
        }
        Assert.NotEmpty(tables);
        foreach (var table in tables)
        {
            using var command = connection.CreateCommand();
            command.CommandText = $"select * from \"{table}\"";
            using var reader = await command.ExecuteReaderAsync();
            while (await reader.ReadAsync())
                for (var i = 0; i < reader.FieldCount; i++)
                    Assert.DoesNotContain(marker, Convert.ToString(reader.GetValue(i)) ?? "", StringComparison.OrdinalIgnoreCase);
        }
    }

    private static ProductData WebDraft(string url = "https://shop.example.com/chana", bool? onPage = true) =>
        CatalogFixtures.Product with
        {
            Barcode = Barcode, Source = "web_search", SourceUrl = url, BarcodeMatch = null, LabelReader = null,
            Capture = "chat", BarcodeOnPage = onPage, AppVersion = "0.30.0",
        };

    [Theory]
    [InlineData(true)]
    [InlineData(false)]
    public async Task LT_12a_chat_web_draft_is_queued_with_page_and_barcode_mark_and_not_published(bool onPage)
    {
        using var keys = new AccessIssuer();
        using var google = new TestGoogleIssuer();
        await using var origin = await OriginAsync(keys, google);
        using var phone = await Phone(origin, google);
        using var admin = Admin(origin, keys);
        using var accepted = await phone.PostAsJsonAsync(Drafts, WebDraft(onPage: onPage));
        Assert.True(HttpStatusCode.Accepted == accepted.StatusCode, await accepted.Content.ReadAsStringAsync());
        Assert.Equal(HttpStatusCode.NotFound, (await phone.GetAsync("/api/v1/catalog/products/" + Barcode)).StatusCode);
        var search = await Json(await phone.PostAsJsonAsync(Search, new { query = "masala" }));
        Assert.Empty(search.GetProperty("products").EnumerateArray());
        using var scope = origin.Factory.Services.CreateScope();
        var draft = await scope.ServiceProvider.GetRequiredService<CatalogDb>().Drafts.SingleAsync();
        var stored = ProductRules.Read(draft.Document);
        Assert.Equal("chat", stored.Capture);
        Assert.Equal(onPage, stored.BarcodeOnPage);
        Assert.Equal("https://shop.example.com/chana", stored.SourceUrl);
        var html = await admin.GetStringAsync("/admin/review/" + CatalogFixtures.Barcode);
        Assert.Contains("shop.example.com/chana", html);
        var text = System.Text.RegularExpressions.Regex.Replace(
            System.Text.RegularExpressions.Regex.Replace(html, "<[^>]+>", " "), "\\s+", " ");
        Assert.Contains("Barcode on cited page " + (onPage ? "seen" : "not_seen"), text);
    }

    [Theory]
    [InlineData("")]
    [InlineData("http://shop.example.com/chana")]
    [InlineData("shop.example.com/chana")]
    [InlineData("https://localhost/chana")]
    [InlineData("https://127.0.0.1/chana")]
    [InlineData("https://10.0.0.5/chana")]
    [InlineData("https://192.168.1.1/chana")]
    [InlineData("https://[::1]/chana")]
    [InlineData("https://asha:secret@shop.example.com/chana")]
    [InlineData("https://world.openfoodfacts.org/product/123")]
    public async Task LT_12a_draft_needs_a_public_https_page(string url)
    {
        using var keys = new AccessIssuer();
        using var google = new TestGoogleIssuer();
        await using var origin = await OriginAsync(keys, google);
        using var phone = await Phone(origin, google);
        using var response = await phone.PostAsJsonAsync(Drafts, WebDraft(url));
        Assert.Equal(HttpStatusCode.BadRequest, response.StatusCode);
    }

    [Fact]
    public async Task LT_12a_estimates_and_incomplete_or_invalid_values_are_refused()
    {
        using var keys = new AccessIssuer();
        using var google = new TestGoogleIssuer();
        await using var origin = await OriginAsync(keys, google);
        using var phone = await Phone(origin, google);
        var good = WebDraft();
        var cases = new Dictionary<string, ProductData>
        {
            ["ai_estimate"] = good with { Source = "ai_estimate" },
            ["knowledge"] = good with { Source = "knowledge" },
            ["no barcode"] = good with { Barcode = null },
            ["bad check digit"] = good with { Barcode = "1234567890123" },
            ["no kcal"] = good with { Nutrients = new() { ["protein_g"] = 18, ["carbs_g"] = 56, ["fat_g"] = 6 } },
            ["no protein"] = good with { Nutrients = new() { ["kcal"] = 350, ["carbs_g"] = 56, ["fat_g"] = 6 } },
            ["negative"] = good with { Nutrients = new() { ["kcal"] = 350, ["protein_g"] = -1, ["carbs_g"] = 56, ["fat_g"] = 6 } },
            ["energy mismatch"] = good with { Nutrients = new() { ["kcal"] = 900, ["protein_g"] = 1, ["carbs_g"] = 1, ["fat_g"] = 1 } },
            ["serving basis"] = good with { Basis = "serving" },
            ["unknown capture"] = good with { Capture = "private_chat" },
        };
        var wrong = new List<string>();
        foreach (var (label, draft) in cases)
        {
            using var response = await phone.PostAsJsonAsync(Drafts, draft);
            if (response.StatusCode != HttpStatusCode.BadRequest) wrong.Add($"{label}: {(int)response.StatusCode}");
        }
        Assert.Empty(wrong);
    }

    [Fact]
    public async Task LT_12a_chat_text_cannot_ride_along_in_a_draft()
    {
        using var keys = new AccessIssuer();
        using var google = new TestGoogleIssuer();
        await using var origin = await OriginAsync(keys, google);
        using var phone = await Phone(origin, google);
        var node = JsonSerializer.SerializeToNode(WebDraft(), new JsonSerializerOptions(JsonSerializerDefaults.Web))!.AsObject();
        node["chat"] = "what I ate today";
        using var response = await phone.PostAsync(Drafts, new StringContent(node.ToJsonString(), Encoding.UTF8, "application/json"));
        Assert.Equal(HttpStatusCode.BadRequest, response.StatusCode);
    }

    // ---------- LT-15 proxy ----------

    private static async Task<HttpStatusCode> Proxy(HttpClient client, string tools, string purpose)
    {
        var body = $$"""{"model":"claude-haiku-5-5","max_tokens":1024,"messages":[{"role":"user","content":"Example oat bites"}],"tools":{{tools}}}""";
        using var message = new HttpRequestMessage(HttpMethod.Post, "/api/ai/v1/messages")
        { Content = new StringContent(body, Encoding.UTF8, "application/json") };
        message.Headers.TryAddWithoutValidation(HostedAiProxyEndpoints.RequestIdHeader, Guid.NewGuid().ToString("D"));
        message.Headers.TryAddWithoutValidation(HostedAiProxyEndpoints.PurposeHeader, purpose);
        using var response = await client.SendAsync(message);
        return response.StatusCode;
    }

    private static string WebTool(string limit) => "{\"type\":\"web_search_20250305\",\"name\":\"web_search\"" + limit + "}";

    [Fact]
    public async Task LT_15_new_tools_pass_validation_and_larger_or_missing_limits_are_refused()
    {
        using var keys = new AccessIssuer();
        using var google = new TestGoogleIssuer();
        await using var origin = await OriginAsync(keys, google);
        using var phone = await Phone(origin, google);
        using (var scope = origin.Factory.Services.CreateScope())
        {
            var services = scope.ServiceProvider;
            await services.GetRequiredService<HostedAiKeyStore>().SaveKeyAsync(services.GetRequiredService<CatalogDb>(),
                services.GetRequiredService<IAnthropicGateway>(), "operator@example.com", "invented-upstream-credential", "Seed", default);
        }
        var clientTools = "[{\"name\":\"search_catalog\",\"input_schema\":{\"type\":\"object\"}},{\"name\":\"request_web_search\",\"input_schema\":{\"type\":\"object\"}}]";
        // 402: the request is valid and stops only at the empty balance.
        Assert.Equal(HttpStatusCode.PaymentRequired, await Proxy(phone, clientTools, "chat"));
        Assert.Equal(HttpStatusCode.PaymentRequired, await Proxy(phone, $"[{WebTool(",\"max_uses\":1")}]", "chat_web_search"));

        var wrong = new List<string>();
        async Task Refused(string label, string tools, string purpose)
        {
            var status = await Proxy(phone, tools, purpose);
            if (status != HttpStatusCode.BadRequest) wrong.Add($"{label}: {(int)status}");
        }
        foreach (var limit in new[] { "", ",\"max_uses\":0", ",\"max_uses\":2", ",\"max_uses\":-1", ",\"max_uses\":1.5",
                     ",\"max_uses\":\"1\"", ",\"max_uses\":null", ",\"max_uses\":99999999999" })
            await Refused("limit" + limit, $"[{WebTool(limit)}]", "chat_web_search");
        var one = WebTool(",\"max_uses\":1");
        await Refused("two web_search tools", $"[{one},{one}]", "chat_web_search");
        await Refused("web_search on chat", $"[{one}]", "chat");
        await Refused("web_fetch", "[{\"type\":\"web_fetch_20250910\",\"name\":\"web_fetch\",\"max_uses\":1}]", "chat_web_search");
        await Refused("unknown purpose", $"[{one}]", "chat_web_search_2");
        Assert.True(wrong.Count == 0, "WRONG " + string.Join("; ", wrong));
    }
}
