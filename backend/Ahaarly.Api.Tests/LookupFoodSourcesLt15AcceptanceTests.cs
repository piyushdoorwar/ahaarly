using System.Collections.Concurrent;
using System.Net;
using System.Net.Http.Headers;
using System.Text;
using System.Text.Json;
using Ahaarly.Api.Admin;
using Ahaarly.Api.Catalog;
using Ahaarly.Api.Credits;
using Ahaarly.Api.Operations;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.DependencyInjection;
using Microsoft.Extensions.DependencyInjection.Extensions;
using Microsoft.Extensions.Logging;

namespace Ahaarly.Api.Tests;

// Black-box acceptance for spec 15 LT-15 (proxy allows the chat tools and one search use). Harness as HostedAiProxyTests.
public sealed class LookupFoodSourcesLt15AcceptanceTests
{
    private static readonly string EncryptionKey =
        Convert.ToBase64String(Enumerable.Range(21, 32).Select(i => (byte)i).ToArray());

    private sealed class CapturingLoggerProvider : ILoggerProvider
    {
        public ConcurrentQueue<string> Messages { get; } = new();
        public ILogger CreateLogger(string categoryName) => new EntryLogger(categoryName, Messages);
        public void Dispose() { }

        private sealed class EntryLogger(string category, ConcurrentQueue<string> sink) : ILogger
        {
            public IDisposable? BeginScope<TState>(TState state) where TState : notnull => null;
            public bool IsEnabled(LogLevel logLevel) => true;
            public void Log<TState>(LogLevel logLevel, EventId eventId, TState state, Exception? exception,
                Func<TState, Exception?, string> formatter) =>
                sink.Enqueue($"[{category}] {formatter(state, exception)} {exception?.Message}");
        }
    }

    private sealed class FakeHostedTransport : IHostedAnthropicTransport
    {
        public ConcurrentQueue<HostedUpstreamRequest> Received { get; } = new();
        public Func<HostedUpstreamRequest, CancellationToken, Task<HostedUpstreamResponse>> Handler { get; set; } =
            (_, _) => throw new InvalidOperationException("Configure FakeHostedTransport.Handler.");

        public Task<HostedUpstreamResponse> SendAsync(HostedUpstreamRequest request, CancellationToken cancellation)
        {
            Received.Enqueue(request);
            return Handler(request, cancellation);
        }
    }

    private sealed class AlwaysOkAdminGateway : IAnthropicGateway
    {
        public Task<ModelsResult> ListModelsAsync(string candidate, CancellationToken cancellation) =>
            Task.FromResult(new ModelsResult(KeyCheck.Ok, []));

        public Task<AiReply> ReviewAsync(string candidate, System.Text.Json.Nodes.JsonObject request, CancellationToken cancellation) =>
            throw new NotSupportedException();
    }

    private static async Task<(TestOrigin Origin, FakeHostedTransport Transport, CapturingLoggerProvider Logs, string Bearer)> CreateHarnessAsync(
        TimeSpan? idleTimeout = null,
        Dictionary<string, string?>? extra = null,
        TimeSpan? nonStreamingTimeout = null)
    {
        var issuer = new TestGoogleIssuer();
        var transport = new FakeHostedTransport();
        var logs = new CapturingLoggerProvider();
        var config = new Dictionary<string, string?>
        {
            ["HostedAi:KeyEncryptionKey"] = EncryptionKey,
            ["RateLimits:AiPerMinute"] = "100",
            ["RateLimits:AccountPerMinute"] = "200",
        };
        if (extra is not null)
        {
            foreach (var kv in extra)
                config[kv.Key] = kv.Value;
        }

        var origin = await TestOrigin.CreateAsync(
            extraConfig: config,
            googleIssuer: issuer,
            configureServices: services =>
            {
                services.AddLogging(b => b.AddProvider(logs).SetMinimumLevel(LogLevel.Trace));
                services.RemoveAll<IHostedAnthropicTransport>();
                services.AddSingleton<IHostedAnthropicTransport>(transport);
                services.RemoveAll<IAnthropicGateway>();
                services.AddSingleton<IAnthropicGateway, AlwaysOkAdminGateway>();
                if (idleTimeout is not null || nonStreamingTimeout is not null)
                {
                    services.RemoveAll<HostedAiProxyOptions>();
                    var opts = new HostedAiProxyOptions();
                    if (idleTimeout is { } timeout) opts.IdleTimeout = timeout;
                    if (nonStreamingTimeout is { } nsTimeout) opts.NonStreamingTimeout = nsTimeout;
                    services.AddSingleton(opts);
                }
            });

        using var authClient = origin.Factory.CreateClient();
        var bearer = await origin.SignInAsync(authClient, issuer, "proxy-user", "proxy@example.com");

        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var keyStore = scope.ServiceProvider.GetRequiredService<HostedAiKeyStore>();
            var gateway = scope.ServiceProvider.GetRequiredService<IAnthropicGateway>();
            await keyStore.SaveKeyAsync(db, gateway, "op@example.com", "hosted-upstream-credential-alpha", "Seed key", default);
        }

        return (origin, transport, logs, bearer);
    }

    private static HttpRequestMessage BuildProxyPost(
        string? bearer,
        string body,
        Guid? requestId = null,
        string? purpose = "chat",
        string? betas = null,
        bool betaQuery = false)
    {
        var uri = betaQuery ? "/api/ai/v1/messages?beta=true" : "/api/ai/v1/messages";
        var msg = new HttpRequestMessage(HttpMethod.Post, uri)
        {
            Content = new StringContent(body, Encoding.UTF8, "application/json"),
        };
        if (bearer is not null)
            msg.Headers.Authorization = new AuthenticationHeaderValue("Bearer", bearer);
        if (requestId is { } id)
            msg.Headers.TryAddWithoutValidation(HostedAiProxyEndpoints.RequestIdHeader, id.ToString("D"));
        if (purpose is not null)
            msg.Headers.TryAddWithoutValidation(HostedAiProxyEndpoints.PurposeHeader, purpose);
        if (betas is not null)
            msg.Headers.TryAddWithoutValidation("anthropic-beta", betas);
        return msg;
    }

    private static string ValidChatJson(
        string model = "claude-haiku-5-5",
        int maxTokens = 1024,
        bool stream = false,
        string text = "2 idlis and sambar",
        string? extraJson = null) =>
        $$"""
        {
          "model": "{{model}}",
          "max_tokens": {{maxTokens}},
          "stream": {{(stream ? "true" : "false")}},
          "messages": [{"role": "user", "content": "{{text}}"}]{{(extraJson is null ? "" : "," + extraJson)}}
        }
        """;

    // A request that passes validation stops at the balance check (402), before any upstream cost.
    private static async Task<List<string>> Statuses(string purpose, params (string Name, string Extra)[] cases)
    {
        var (origin, _, _, bearer) = await CreateHarnessAsync();
        await using var disposeOrigin = origin;
        using var client = origin.Factory.CreateClient();
        var results = new List<string>();
        foreach (var (name, extra) in cases)
        {
            using var response = await client.SendAsync(BuildProxyPost(bearer, ValidChatJson(extraJson: extra), Guid.NewGuid(), purpose));
            results.Add($"{name}={(int)response.StatusCode}");
        }
        return results;
    }

    private static string Search(string rest) => "\"tools\":[{\"type\":\"web_search_20250305\",\"name\":\"web_search\"" + rest + "}]";

    [Fact]
    public async Task LT_15_chat_allows_the_two_new_client_tools() =>
        Assert.Equal(["both=402"], await Statuses("chat", ("both",
            "\"tools\":[{\"name\":\"search_catalog\",\"input_schema\":{\"type\":\"object\"}},{\"name\":\"request_web_search\",\"input_schema\":{\"type\":\"object\"}}]")));

    [Fact]
    public async Task LT_15_chat_web_search_allows_one_use() =>
        Assert.Equal(["one=402"], await Statuses("chat_web_search", ("one", Search(",\"max_uses\":1"))));

    [Fact]
    public async Task LT_15_a_larger_or_missing_limit_is_400() =>
        Assert.Equal(["missing=400", "zero=400", "two=400", "negative=400", "fraction=400", "text=400", "null=400", "huge=400"],
            await Statuses("chat_web_search",
                ("missing", Search("")), ("zero", Search(",\"max_uses\":0")), ("two", Search(",\"max_uses\":2")),
                ("negative", Search(",\"max_uses\":-1")), ("fraction", Search(",\"max_uses\":1.5")),
                ("text", Search(",\"max_uses\":\"1\"")), ("null", Search(",\"max_uses\":null")),
                ("huge", Search(",\"max_uses\":99999999999999999999"))));

    [Fact]
    public async Task LT_15_the_one_use_limit_cannot_be_multiplied()
    {
        const string one = "{\"type\":\"web_search_20250305\",\"name\":\"web_search\",\"max_uses\":1}";
        Assert.Equal(["two_tools=400", "duplicate_key=400"], await Statuses("chat_web_search",
            ("two_tools", "\"tools\":[" + one + "," + one + "]"),
            ("duplicate_key", Search(",\"max_uses\":1,\"max_uses\":5"))));
    }

    [Fact]
    public async Task LT_15_chat_has_no_server_search_and_web_search_purpose_no_other_server_tool()
    {
        Assert.Equal(["search=400"], await Statuses("chat", ("search", Search(",\"max_uses\":1"))));
        Assert.Equal(["fetch=400"], await Statuses("chat_web_search",
            ("fetch", "\"tools\":[{\"type\":\"web_fetch_20250910\",\"name\":\"web_fetch\",\"max_uses\":1}]")));
    }
}
