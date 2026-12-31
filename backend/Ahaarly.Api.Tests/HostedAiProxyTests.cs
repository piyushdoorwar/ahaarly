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

public sealed class HostedAiProxyTests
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

    [Fact]
    public async Task HA_11_checks_1_to_7_reject_in_strict_order_before_upstream_cost()
    {
        var (origin, transport, _, bearer) = await CreateHarnessAsync();
        await using var disposeOrigin = origin;
        using var client = origin.Factory.CreateClient();

        Guid userId;
        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            userId = (await db.Users.SingleAsync()).Id;
        }

        // 1a. Invalid session -> 401.
        using (var r401 = await client.SendAsync(BuildProxyPost("invalid-bearer", ValidChatJson(), Guid.NewGuid())))
        {
            Assert.Equal(HttpStatusCode.Unauthorized, r401.StatusCode);
        }

        // 1b. Account blocked for hosted AI -> 403 ai_blocked (checked even if hosted AI is also paused!).
        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var configCache = scope.ServiceProvider.GetRequiredService<HostedAiConfigCache>();
            await HostedAiConfigCache.EnsureSeededAsync(db, default);
            db.AccountCredits.Add(new AccountCredit { UserId = userId, AiBlocked = true, OverrideReason = "Abuse test" });
            db.HostedAiSettingsVersions.Add(new HostedAiSettingsVersion
            {
                Version = 2,
                HostedAiOn = false,
                GlobalDailyCapMicro = 500_000_000,
                PerUserDailyCapMicro = 25_000_000,
                PerUserConcurrentRequests = 2,
                MinBalanceToStartMicro = 1_000_000,
                OutputAllowanceTokens = 4_000,
                RequestBodyCapBytes = 1024,
                EffectiveAt = db.Now(),
                Operator = "op@example.com",
                Reason = "Pause to test check 1 vs 2 precedence",
            });
            await db.SaveChangesAsync();
            configCache.Invalidate();
        }

        using (var r403 = await client.SendAsync(BuildProxyPost(bearer, ValidChatJson(), Guid.NewGuid())))
        {
            Assert.Equal(HttpStatusCode.Forbidden, r403.StatusCode);
            var json = JsonDocument.Parse(await r403.Content.ReadAsStringAsync()).RootElement;
            Assert.Equal("ai_blocked", json.GetProperty("code").GetString());
            Assert.Equal("ai_blocked", json.GetProperty("error").GetProperty("type").GetString());
        }

        // Unblock user -> Check 2a now fires: HostedAiOn == false -> 503 ai_paused.
        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var acc = await db.AccountCredits.SingleAsync(a => a.UserId == userId);
            acc.AiBlocked = false;
            await db.SaveChangesAsync();
        }

        using (var r503Off = await client.SendAsync(BuildProxyPost(bearer, ValidChatJson(), Guid.NewGuid())))
        {
            Assert.Equal(HttpStatusCode.ServiceUnavailable, r503Off.StatusCode);
            var json = JsonDocument.Parse(await r503Off.Content.ReadAsStringAsync()).RootElement;
            Assert.Equal("ai_paused", json.GetProperty("code").GetString());
        }

        // Turn HostedAiOn = true with tiny GlobalDailyCapMicro = 100_000, and insert a settled request today of 100_000 -> Check 2b 503 ai_paused + alert.
        var seenReqId = Guid.NewGuid();
        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var configCache = scope.ServiceProvider.GetRequiredService<HostedAiConfigCache>();
            db.HostedAiSettingsVersions.Add(new HostedAiSettingsVersion
            {
                Version = 3,
                HostedAiOn = true,
                GlobalDailyCapMicro = 100_000,
                PerUserDailyCapMicro = 25_000_000,
                PerUserConcurrentRequests = 1,
                MinBalanceToStartMicro = 1_000_000,
                OutputAllowanceTokens = 4_000,
                RequestBodyCapBytes = 512,
                EffectiveAt = db.Now(),
                Operator = "op@example.com",
                Reason = "Test global cap",
            });
            db.HostedAiRequests.Add(new HostedAiRequest
            {
                UserId = userId,
                ClientRequestId = seenReqId,
                Purpose = "chat",
                Model = "claude-haiku-5-5",
                Status = "completed",
                RateCardVersion = 1,
                HeldMicro = 100_000,
                ChargedMicro = 100_000,
                StartedAt = db.Now(),
            });
            await db.SaveChangesAsync();
            configCache.Invalidate();
        }

        using (var r503Cap = await client.SendAsync(BuildProxyPost(bearer, ValidChatJson(), Guid.NewGuid())))
        {
            Assert.Equal(HttpStatusCode.ServiceUnavailable, r503Cap.StatusCode);
            var telemetry = origin.Factory.Services.GetRequiredService<TelemetryReporter>();
            Assert.Equal(1L, telemetry.GlobalAiCapAlertsObserved);
        }

        // Raise GlobalDailyCapMicro -> Check 3: duplicate request ID -> 409 duplicate_request.
        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var configCache = scope.ServiceProvider.GetRequiredService<HostedAiConfigCache>();
            db.HostedAiSettingsVersions.Add(new HostedAiSettingsVersion
            {
                Version = 4,
                HostedAiOn = true,
                GlobalDailyCapMicro = 500_000_000,
                PerUserDailyCapMicro = 2_000_000,
                PerUserConcurrentRequests = 1,
                MinBalanceToStartMicro = 1_000_000,
                OutputAllowanceTokens = 4_000,
                RequestBodyCapBytes = 512,
                EffectiveAt = db.Now(),
                Operator = "op@example.com",
                Reason = "Raise global cap for checks 3..7",
            });
            await db.SaveChangesAsync();
            configCache.Invalidate();
        }

        using (var r409 = await client.SendAsync(BuildProxyPost(bearer, "not even json", seenReqId)))
        {
            Assert.Equal(HttpStatusCode.Conflict, r409.StatusCode);
            var json = JsonDocument.Parse(await r409.Content.ReadAsStringAsync()).RootElement;
            Assert.Equal("duplicate_request", json.GetProperty("code").GetString());
        }

        // Check 4: invalid requests -> 400 invalid_request (body cap, unlisted model, max_tokens > 16000, bad client tool, web_search on chat, non-global region).
        var oversized = ValidChatJson(text: new string('a', 600));
        using (var rTooBig = await client.SendAsync(BuildProxyPost(bearer, oversized, Guid.NewGuid())))
            Assert.Equal(HttpStatusCode.BadRequest, rTooBig.StatusCode);

        using (var rBadModel = await client.SendAsync(BuildProxyPost(bearer, ValidChatJson(model: "claude-unknown-9"), Guid.NewGuid())))
            Assert.Equal(HttpStatusCode.BadRequest, rBadModel.StatusCode);

        using (var rBadMax = await client.SendAsync(BuildProxyPost(bearer, ValidChatJson(maxTokens: 16_001), Guid.NewGuid())))
            Assert.Equal(HttpStatusCode.BadRequest, rBadMax.StatusCode);

        var badClientTool = ValidChatJson(extraJson: "\"tools\":[{\"name\":\"execute_shell\",\"input_schema\":{\"type\":\"object\"}}]");
        using (var rBadTool = await client.SendAsync(BuildProxyPost(bearer, badClientTool, Guid.NewGuid())))
            Assert.Equal(HttpStatusCode.BadRequest, rBadTool.StatusCode);

        var webSearchOnChat = ValidChatJson(extraJson: "\"tools\":[{\"type\":\"web_search_20250305\",\"name\":\"web_search\",\"max_uses\":3}]");
        using (var rSearchChat = await client.SendAsync(BuildProxyPost(bearer, webSearchOnChat, Guid.NewGuid(), purpose: "chat")))
            Assert.Equal(HttpStatusCode.BadRequest, rSearchChat.StatusCode);

        // LT-15: chat web search allows exactly one search use.
        foreach (var limit in new[] { "", ",\"max_uses\":0", ",\"max_uses\":2", ",\"max_uses\":\"1\"" })
        {
            var search = ValidChatJson(extraJson: "\"tools\":[{\"type\":\"web_search_20250305\",\"name\":\"web_search\"" + limit + "}]");
            using var refused = await client.SendAsync(BuildProxyPost(bearer, search, Guid.NewGuid(), purpose: "chat_web_search"));
            Assert.Equal(HttpStatusCode.BadRequest, refused.StatusCode);
            Assert.Contains("invalid_search_limit", await refused.Content.ReadAsStringAsync());
        }

        var nonGlobalRegion = ValidChatJson(extraJson: "\"inference_geo\":\"us\"");
        using (var rRegion = await client.SendAsync(BuildProxyPost(bearer, nonGlobalRegion, Guid.NewGuid())))
            Assert.Equal(HttpStatusCode.BadRequest, rRegion.StatusCode);

        // HA-11.4: fields that change price or reach (service_tier, speed, mcp_servers) are refused.
        foreach (var extra in new[] { "\"service_tier\":\"priority\"", "\"speed\":\"fast\"", "\"mcp_servers\":[]" })
        {
            using var rField = await client.SendAsync(BuildProxyPost(bearer, ValidChatJson(extraJson: extra), Guid.NewGuid()));
            Assert.Equal(HttpStatusCode.BadRequest, rField.StatusCode);
            Assert.Contains("disallowed_field", await rField.Content.ReadAsStringAsync());
        }

        // The fields the app really sends pass validation (and then stop at the balance check).
        var appFields = ValidChatJson(extraJson: "\"output_config\":{\"effort\":\"low\"},\"cache_control\":{\"type\":\"ephemeral\"},\"fallbacks\":\"default\"");
        using (var rAppFields = await client.SendAsync(BuildProxyPost(bearer, appFields, Guid.NewGuid())))
            Assert.Equal(HttpStatusCode.PaymentRequired, rAppFields.StatusCode);

        // Check 7: valid request, 0 balance -> 402 insufficient_credits with balance.
        using (var r402 = await client.SendAsync(BuildProxyPost(bearer, ValidChatJson(), Guid.NewGuid())))
        {
            Assert.Equal(HttpStatusCode.PaymentRequired, r402.StatusCode);
            var json = JsonDocument.Parse(await r402.Content.ReadAsStringAsync()).RootElement;
            Assert.Equal("insufficient_credits", json.GetProperty("code").GetString());
            Assert.Equal(0L, json.GetProperty("balanceMicro").GetInt64());
            Assert.Equal(0L, json.GetProperty("balanceCredits").GetInt64());
        }

        // Check 5: concurrency limit (1 in flight) -> 429 too_many_requests.
        Guid openHoldReqId;
        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var ledger = scope.ServiceProvider.GetRequiredService<CreditsLedger>();
            await ledger.GrantCreditsAsync(db, userId, 10_000_000, 30, "voucher", "v10", null, null, "grant", default);
            var held = new HostedAiRequest
            {
                UserId = userId,
                ClientRequestId = Guid.NewGuid(),
                Purpose = "chat",
                Model = "claude-haiku-5-5",
                Status = "held",
                RateCardVersion = 1,
                HeldMicro = 100_000,
                ChargedMicro = 0,
                StartedAt = db.Now(),
            };
            db.HostedAiRequests.Add(held);
            await db.SaveChangesAsync();
            openHoldReqId = held.Id;
        }

        using (var r429Conc = await client.SendAsync(BuildProxyPost(bearer, ValidChatJson(), Guid.NewGuid())))
        {
            Assert.Equal(HttpStatusCode.TooManyRequests, r429Conc.StatusCode);
            var json = JsonDocument.Parse(await r429Conc.Content.ReadAsStringAsync()).RootElement;
            Assert.Equal("too_many_requests", json.GetProperty("code").GetString());
        }

        // Mark that open request completed at 2_000_000 micro-credits (= PerUserDailyCapMicro) -> Check 6: 429 daily_limit with Retry-After.
        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var req = await db.HostedAiRequests.SingleAsync(r => r.Id == openHoldReqId);
            req.Status = "completed";
            req.ChargedMicro = 2_000_000;
            await db.SaveChangesAsync();
        }

        using (var r429Daily = await client.SendAsync(BuildProxyPost(bearer, ValidChatJson(), Guid.NewGuid())))
        {
            Assert.Equal(HttpStatusCode.TooManyRequests, r429Daily.StatusCode);
            Assert.True(r429Daily.Headers.RetryAfter?.Delta is { TotalSeconds: > 0 and <= 86400 });
            var json = JsonDocument.Parse(await r429Daily.Content.ReadAsStringAsync()).RootElement;
            Assert.Equal("daily_limit", json.GetProperty("code").GetString());
        }

        // Zero requests ever reached Anthropic across all failed checks.
        Assert.Empty(transport.Received);
    }

    [Fact]
    public async Task HA_13_HA_14_streaming_and_non_streaming_forward_bytes_unchanged_filter_betas_and_settle_usage()
    {
        var (origin, transport, _, bearer) = await CreateHarnessAsync();
        await using var disposeOrigin = origin;
        using var client = origin.Factory.CreateClient();

        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var ledger = scope.ServiceProvider.GetRequiredService<CreditsLedger>();
            var userId = (await db.Users.SingleAsync()).Id;
            await ledger.GrantCreditsAsync(db, userId, 10_000_000, 30, "voucher", "v-stream", null, null, "grant", default);
        }

        const string ssePayload =
            "event: message_start\n" +
            "data: {\"type\":\"message_start\",\"message\":{\"id\":\"msg_01\",\"model\":\"claude-haiku-5-5\",\"usage\":{\"input_tokens\":2000,\"cache_creation_input_tokens\":0,\"cache_read_input_tokens\":15000,\"output_tokens\":1}}}\n\n" +
            "event: content_block_start\n" +
            "data: {\"type\":\"content_block_start\",\"index\":0,\"content_block\":{\"type\":\"text\",\"text\":\"\"}}\n\n" +
            "event: content_block_delta\n" +
            "data: {\"type\":\"content_block_delta\",\"index\":0,\"delta\":{\"type\":\"text_delta\",\"text\":\"Logged your idli meal.\"}}\n\n" +
            "event: message_delta\n" +
            "data: {\"type\":\"message_delta\",\"delta\":{\"stop_reason\":\"end_turn\"},\"usage\":{\"output_tokens\":1500}}\n\n" +
            "event: message_stop\n" +
            "data: {\"type\":\"message_stop\"}\n\n";

        transport.Handler = (_, _) => Task.FromResult(new HostedUpstreamResponse
        {
            StatusCode = HttpStatusCode.OK,
            ContentType = "text/event-stream; charset=utf-8",
            AnthropicRequestId = "req_ant_stream_1",
            BodyStream = new MemoryStream(Encoding.UTF8.GetBytes(ssePayload)),
        });

        var streamReqId = Guid.NewGuid();
        var streamBody = ValidChatJson(stream: true,
            extraJson: "\"tools\":[{\"name\":\"propose_food_entries\",\"input_schema\":{\"type\":\"object\"}}]");
        using (var resp = await client.SendAsync(BuildProxyPost(
            bearer, streamBody, streamReqId,
            betas: "server-side-fallback-2026-07-01, unapproved-beta-2099-01-01",
            betaQuery: true)))
        {
            Assert.Equal(HttpStatusCode.OK, resp.StatusCode);
            Assert.Equal("req_ant_stream_1", resp.Headers.GetValues("request-id").Single());
            var bodyOut = await resp.Content.ReadAsStringAsync();
            Assert.Equal(ssePayload, bodyOut);
        }

        Assert.True(transport.Received.TryDequeue(out var forwardedStream));
        Assert.True(forwardedStream!.BetaQuery);
        Assert.Equal(["server-side-fallback-2026-07-01"], forwardedStream.AnthropicBetas);

        // Non-streaming barcode_web_search with 1 web search ($0.01 = 1,000,000 micro-credits) + Sonnet tokens.
        const string nonStreamJson =
            "{\"id\":\"msg_02\",\"type\":\"message\",\"model\":\"claude-sonnet-5-5\",\"stop_reason\":\"end_turn\"," +
            "\"content\":[{\"type\":\"text\",\"text\":\"null\"}]," +
            "\"usage\":{\"input_tokens\":1000,\"output_tokens\":500,\"cache_creation_input_tokens\":0,\"cache_read_input_tokens\":0,\"server_tool_use\":{\"web_search_requests\":1}}}";

        transport.Handler = (_, _) => Task.FromResult(new HostedUpstreamResponse
        {
            StatusCode = HttpStatusCode.OK,
            ContentType = "application/json; charset=utf-8",
            AnthropicRequestId = "req_ant_search_2",
            BodyStream = new MemoryStream(Encoding.UTF8.GetBytes(nonStreamJson)),
        });

        var searchReqId = Guid.NewGuid();
        var searchBody = ValidChatJson(
            model: "claude-sonnet-5-5",
            stream: false,
            extraJson: "\"tools\":[{\"type\":\"web_search_20250305\",\"name\":\"web_search\",\"max_uses\":3}]");
        using (var resp = await client.SendAsync(BuildProxyPost(bearer, searchBody, searchReqId, purpose: "barcode_web_search")))
        {
            Assert.Equal(HttpStatusCode.OK, resp.StatusCode);
            Assert.Equal(nonStreamJson, await resp.Content.ReadAsStringAsync());
        }

        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var ledger = scope.ServiceProvider.GetRequiredService<CreditsLedger>();
            var streamRow = await db.HostedAiRequests.AsNoTracking().SingleAsync(r => r.ClientRequestId == streamReqId);
            // Worked example: 2,000*10 + 15,000*1 + 1,500*50 = 110,000 micro-credits.
            Assert.Equal("completed", streamRow.Status);
            Assert.Equal(110_000L, streamRow.ChargedMicro);
            Assert.Equal("req_ant_stream_1", streamRow.AnthropicRequestId);

            var searchRow = await db.HostedAiRequests.AsNoTracking().SingleAsync(r => r.ClientRequestId == searchReqId);
            // Sonnet 1,000*200 + 500*1,000 + 1*1,000,000 = 1,700,000 micro-credits.
            Assert.Equal("completed", searchRow.Status);
            Assert.Equal(1_700_000L, searchRow.ChargedMicro);
            Assert.Equal(1, searchRow.WebSearchRequests);

            var acc = await db.AccountCredits.AsNoTracking().SingleAsync();
            Assert.Equal(10_000_000L - 110_000L - 1_700_000L, acc.BalanceMicro);
            Assert.Equal(0L, acc.OpenHoldsMicro);
            Assert.Empty(await ledger.VerifyLedgerConsistencyAsync(db, default));
        }
    }

    [Fact]
    public async Task HA_14_HA_31_upstream_error_releases_hold_without_charge_and_401_pauses_hosted_ai()
    {
        var (origin, transport, _, bearer) = await CreateHarnessAsync();
        await using var disposeOrigin = origin;
        using var client = origin.Factory.CreateClient();

        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var ledger = scope.ServiceProvider.GetRequiredService<CreditsLedger>();
            var userId = (await db.Users.SingleAsync()).Id;
            await ledger.GrantCreditsAsync(db, userId, 5_000_000, 30, "voucher", "v-err", null, null, "grant", default);
        }

        // Upstream 529 overloaded error before any output -> hold released, zero charge, accidental key pattern scrubbed.
        var accidentalLeak = "sk-" + "ant-" + new string('z', 24);
        var upstream529Json = $"{{\"type\":\"error\",\"error\":{{\"type\":\"overloaded_error\",\"message\":\"Overloaded {accidentalLeak}\"}}}}";
        transport.Handler = (_, _) => Task.FromResult(new HostedUpstreamResponse
        {
            StatusCode = (HttpStatusCode)529,
            ContentType = "application/json",
            AnthropicRequestId = "req_529",
            BodyStream = new MemoryStream(Encoding.UTF8.GetBytes(upstream529Json)),
        });

        var errReqId = Guid.NewGuid();
        using (var resp529 = await client.SendAsync(BuildProxyPost(bearer, ValidChatJson(stream: true), errReqId)))
        {
            Assert.Equal((HttpStatusCode)529, resp529.StatusCode);
            var text = await resp529.Content.ReadAsStringAsync();
            Assert.DoesNotContain(accidentalLeak, text);
            Assert.Contains("overloaded_error", text);
        }

        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var acc = await db.AccountCredits.AsNoTracking().SingleAsync();
            Assert.Equal(5_000_000L, acc.BalanceMicro);
            Assert.Equal(0L, acc.OpenHoldsMicro);
            var req = await db.HostedAiRequests.AsNoTracking().SingleAsync(r => r.ClientRequestId == errReqId);
            Assert.Equal("upstream_error", req.Status);
            Assert.Equal(0L, req.ChargedMicro);
        }

        // Upstream 401 -> marks hosted key rejected, releases hold without charge, and pauses hosted AI (503 ai_paused).
        transport.Handler = (_, _) => Task.FromResult(new HostedUpstreamResponse
        {
            StatusCode = HttpStatusCode.Unauthorized,
            ContentType = "application/json",
            AnthropicRequestId = "req_401",
            BodyStream = new MemoryStream("{\"type\":\"error\"}"u8.ToArray()),
        });

        using (var resp401 = await client.SendAsync(BuildProxyPost(bearer, ValidChatJson(), Guid.NewGuid())))
        {
            Assert.Equal(HttpStatusCode.ServiceUnavailable, resp401.StatusCode);
            var json = JsonDocument.Parse(await resp401.Content.ReadAsStringAsync()).RootElement;
            Assert.Equal("ai_paused", json.GetProperty("code").GetString());
        }

        while (transport.Received.TryDequeue(out _)) { }

        // Next call immediately fails at Check 2 (503 ai_paused) without calling upstream.
        using (var respAfter = await client.SendAsync(BuildProxyPost(bearer, ValidChatJson(), Guid.NewGuid())))
        {
            Assert.Equal(HttpStatusCode.ServiceUnavailable, respAfter.StatusCode);
            Assert.Empty(transport.Received);
        }
    }

    [Fact]
    public async Task BE_4_non_authentication_403_fails_only_the_request_and_does_not_pause_ai()
    {
        var (origin, transport, _, bearer) = await CreateHarnessAsync();
        await using var disposeOrigin = origin;
        using var client = origin.Factory.CreateClient();
        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var ledger = scope.ServiceProvider.GetRequiredService<CreditsLedger>();
            await ledger.GrantCreditsAsync(db, (await db.Users.SingleAsync()).Id, 5_000_000, 30,
                "voucher", "v-403", null, null, "grant", default);
        }
        transport.Handler = (_, _) => Task.FromResult(new HostedUpstreamResponse
        {
            StatusCode = HttpStatusCode.Forbidden,
            ContentType = "application/json",
            BodyStream = new MemoryStream("{\"type\":\"error\",\"error\":{\"type\":\"permission_error\",\"message\":\"x\"}}"u8.ToArray()),
        });
        using (var first = await client.SendAsync(BuildProxyPost(bearer, ValidChatJson(), Guid.NewGuid())))
            Assert.Equal(HttpStatusCode.BadGateway, first.StatusCode);

        transport.Handler = (_, _) => Task.FromResult(new HostedUpstreamResponse
        {
            StatusCode = HttpStatusCode.OK,
            ContentType = "application/json",
            BodyStream = new MemoryStream("{\"type\":\"message\",\"usage\":{\"input_tokens\":1,\"output_tokens\":1}}"u8.ToArray()),
        });
        using var second = await client.SendAsync(BuildProxyPost(bearer, ValidChatJson(), Guid.NewGuid()));
        Assert.Equal(HttpStatusCode.OK, second.StatusCode);
    }

    [Fact]
    public async Task HA_31_delayed_auth_failure_for_rotated_key_does_not_pause_replacement()
    {
        var (origin, transport, _, bearer) = await CreateHarnessAsync();
        await using var disposeOrigin = origin;
        using var client = origin.Factory.CreateClient();
        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var ledger = scope.ServiceProvider.GetRequiredService<CreditsLedger>();
            await ledger.GrantCreditsAsync(db, (await db.Users.SingleAsync()).Id, 5_000_000, 30,
                "voucher", "v-rotate", null, null, "grant", default);
        }
        var entered = new TaskCompletionSource(TaskCreationOptions.RunContinuationsAsynchronously);
        var release = new TaskCompletionSource(TaskCreationOptions.RunContinuationsAsynchronously);
        transport.Handler = async (_, ct) =>
        {
            entered.TrySetResult();
            await release.Task.WaitAsync(ct);
            return new HostedUpstreamResponse
            {
                StatusCode = HttpStatusCode.Unauthorized,
                ContentType = "application/json",
                BodyStream = new MemoryStream("{}"u8.ToArray()),
            };
        };
        var pending = client.SendAsync(BuildProxyPost(bearer, ValidChatJson(), Guid.NewGuid()));
        try
        {
            await entered.Task.WaitAsync(TimeSpan.FromSeconds(10));
            using var scope = origin.Factory.Services.CreateScope();
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var store = scope.ServiceProvider.GetRequiredService<HostedAiKeyStore>();
            var gateway = scope.ServiceProvider.GetRequiredService<IAnthropicGateway>();
            Assert.Equal(HostedKeySaveOutcome.Saved, await store.SaveKeyAsync(db, gateway,
                "op@example.com", "hosted-upstream-credential-replacement", "Rotate", default));
        }
        finally
        {
            release.TrySetResult();
        }
        using var oldResponse = await pending;
        Assert.Equal(HttpStatusCode.ServiceUnavailable, oldResponse.StatusCode);
        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var store = scope.ServiceProvider.GetRequiredService<HostedAiKeyStore>();
            Assert.Null((await store.GetStatusAsync(db, default)).RejectedAt);
            Assert.Equal("hosted-upstream-credential-replacement", await store.ReadActiveKeyAsync(db, default));
        }
        transport.Handler = (_, _) => Task.FromResult(new HostedUpstreamResponse
        {
            StatusCode = (HttpStatusCode)529,
            ContentType = "application/json",
            BodyStream = new MemoryStream("{}"u8.ToArray()),
        });
        using var next = await client.SendAsync(BuildProxyPost(bearer, ValidChatJson(), Guid.NewGuid()));
        Assert.Equal((HttpStatusCode)529, next.StatusCode);
        Assert.Equal("hosted-upstream-credential-replacement", transport.Received.Last().ApiKey);
    }

    [Fact]
    public async Task HA_14_idle_timeout_and_client_cancel_cancel_upstream_and_settle_input_plus_estimated_output()
    {
        var (origin, transport, _, bearer) = await CreateHarnessAsync(idleTimeout: TimeSpan.FromMilliseconds(150));
        await using var disposeOrigin = origin;
        using var client = origin.Factory.CreateClient();

        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var ledger = scope.ServiceProvider.GetRequiredService<CreditsLedger>();
            var userId = (await db.Users.SingleAsync()).Id;
            await ledger.GrantCreditsAsync(db, userId, 10_000_000, 30, "voucher", "v-timeout", null, null, "grant", default);
        }

        // 1. Idle timeout after message_start and 40 bytes of streamed text.
        var upstreamCancelledTcs = new TaskCompletionSource(TaskCreationOptions.RunContinuationsAsynchronously);
        transport.Handler = (_, ct) =>
        {
            var stream = new HangingSseStream(
                "event: message_start\n" +
                "data: {\"type\":\"message_start\",\"message\":{\"id\":\"msg_hang\",\"model\":\"claude-haiku-5-5\",\"usage\":{\"input_tokens\":1000,\"output_tokens\":0}}}\n\n" +
                "event: content_block_delta\n" +
                "data: {\"type\":\"content_block_delta\",\"index\":0,\"delta\":{\"type\":\"text_delta\",\"text\":\"0123456789012345678901234567890123456789\"}}\n\n",
                ct,
                upstreamCancelledTcs);
            return Task.FromResult(new HostedUpstreamResponse
            {
                StatusCode = HttpStatusCode.OK,
                ContentType = "text/event-stream",
                AnthropicRequestId = "req_hang_1",
                BodyStream = stream,
            });
        };

        var timeoutReqId = Guid.NewGuid();
        using (var resp = await client.SendAsync(BuildProxyPost(bearer, ValidChatJson(stream: true), timeoutReqId),
            HttpCompletionOption.ResponseContentRead))
        {
            Assert.Equal(HttpStatusCode.OK, resp.StatusCode);
            _ = await resp.Content.ReadAsStringAsync();
        }

        await upstreamCancelledTcs.Task.WaitAsync(TimeSpan.FromSeconds(3));

        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var ledger = scope.ServiceProvider.GetRequiredService<CreditsLedger>();
            var row = await db.HostedAiRequests.AsNoTracking().SingleAsync(r => r.ClientRequestId == timeoutReqId);
            Assert.Equal("timeout", row.Status);
            Assert.Equal(1_000L, row.InputTokens);
            // 40 bytes of text_delta / 4 = 10 estimated output tokens -> 1000*10 + 10*50 = 10,500 micro-credits.
            Assert.Equal(10L, row.OutputTokens);
            Assert.Equal(10_500L, row.ChargedMicro);
            Assert.Empty(await ledger.VerifyLedgerConsistencyAsync(db, default));
        }
    }

    [Fact]
    public async Task BE_1_BE_2_non_streaming_timeout_returns_504_and_charges_hold_while_slow_call_within_deadline_succeeds()
    {
        // IdleTimeout is 80ms, NonStreamingTimeout is 300ms: a 150ms non-streaming call must succeed,
        // while a 600ms non-streaming call must time out with JSON 504 and settle at HeldMicro.
        var (origin, transport, _, bearer) = await CreateHarnessAsync(
            idleTimeout: TimeSpan.FromMilliseconds(80),
            nonStreamingTimeout: TimeSpan.FromMilliseconds(300));
        await using var disposeOrigin = origin;
        using var client = origin.Factory.CreateClient();

        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var ledger = scope.ServiceProvider.GetRequiredService<CreditsLedger>();
            var userId = (await db.Users.SingleAsync()).Id;
            await ledger.GrantCreditsAsync(db, userId, 10_000_000, 30, "voucher", "v-be12", null, null, "grant", default);
        }

        const string okJson =
            "{\"id\":\"msg_slow\",\"type\":\"message\",\"model\":\"claude-haiku-5-5\",\"stop_reason\":\"end_turn\"," +
            "\"content\":[{\"type\":\"text\",\"text\":\"ok\"}]," +
            "\"usage\":{\"input_tokens\":100,\"output_tokens\":20,\"cache_creation_input_tokens\":0,\"cache_read_input_tokens\":0}}";

        transport.Handler = async (_, ct) =>
        {
            await Task.Delay(TimeSpan.FromMilliseconds(150), ct);
            return new HostedUpstreamResponse
            {
                StatusCode = HttpStatusCode.OK,
                ContentType = "application/json; charset=utf-8",
                AnthropicRequestId = "req_slow_ok",
                BodyStream = new MemoryStream(Encoding.UTF8.GetBytes(okJson)),
            };
        };

        var slowOkId = Guid.NewGuid();
        using (var resp = await client.SendAsync(BuildProxyPost(bearer, ValidChatJson(stream: false), slowOkId, purpose: "title")))
        {
            Assert.Equal(HttpStatusCode.OK, resp.StatusCode);
            Assert.Equal(okJson, await resp.Content.ReadAsStringAsync());
        }

        // Now exceed NonStreamingTimeout -> JSON 504 + settled at HeldMicro.
        transport.Handler = async (_, ct) =>
        {
            await Task.Delay(TimeSpan.FromSeconds(5), ct);
            throw new InvalidOperationException("Should have timed out");
        };

        var timedOutId = Guid.NewGuid();
        using (var resp = await client.SendAsync(BuildProxyPost(bearer, ValidChatJson(stream: false), timedOutId, purpose: "barcode_web_search")))
        {
            Assert.Equal(HttpStatusCode.GatewayTimeout, resp.StatusCode);
            var json = JsonDocument.Parse(await resp.Content.ReadAsStringAsync()).RootElement;
            Assert.Equal("upstream_timeout", json.GetProperty("code").GetString());
        }

        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var ledger = scope.ServiceProvider.GetRequiredService<CreditsLedger>();
            var row = await db.HostedAiRequests.AsNoTracking().SingleAsync(r => r.ClientRequestId == timedOutId);
            Assert.Equal("timeout", row.Status);
            Assert.True(row.HeldMicro > 0);
            Assert.Equal(row.HeldMicro, row.ChargedMicro);
            Assert.Empty(await ledger.VerifyLedgerConsistencyAsync(db, default));
        }
    }

    [Fact]
    public async Task BE_1_cancelled_non_streaming_and_pre_message_start_stream_settle_at_hold()
    {
        var (origin, transport, _, bearer) = await CreateHarnessAsync();
        await using var disposeOrigin = origin;
        using var client = origin.Factory.CreateClient();

        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var ledger = scope.ServiceProvider.GetRequiredService<CreditsLedger>();
            var userId = (await db.Users.SingleAsync()).Id;
            await ledger.GrantCreditsAsync(db, userId, 10_000_000, 30, "voucher", "v-cancel", null, null, "grant", default);
        }

        // 1. Non-streaming client cancel while waiting for upstream headers.
        var entered = new TaskCompletionSource(TaskCreationOptions.RunContinuationsAsynchronously);
        transport.Handler = async (_, ct) =>
        {
            entered.TrySetResult();
            await Task.Delay(TimeSpan.FromSeconds(30), ct);
            throw new InvalidOperationException("Should have cancelled");
        };

        var nonStreamCancelId = Guid.NewGuid();
        using (var cts = new CancellationTokenSource())
        {
            var sendTask = client.SendAsync(BuildProxyPost(bearer, ValidChatJson(stream: false), nonStreamCancelId, purpose: "barcode_web_search"), cts.Token);
            await entered.Task.WaitAsync(TimeSpan.FromSeconds(5));
            cts.Cancel();
            await Assert.ThrowsAnyAsync<OperationCanceledException>(() => sendTask);
        }

        // 2. Streaming client cancel before message_start.
        var streamEntered = new TaskCompletionSource(TaskCreationOptions.RunContinuationsAsynchronously);
        transport.Handler = async (_, ct) =>
        {
            streamEntered.TrySetResult();
            await Task.Delay(TimeSpan.FromSeconds(30), ct);
            throw new InvalidOperationException("Should have cancelled");
        };

        var preStartCancelId = Guid.NewGuid();
        using (var cts = new CancellationTokenSource())
        {
            var sendTask = client.SendAsync(BuildProxyPost(bearer, ValidChatJson(stream: true), preStartCancelId, purpose: "chat"), cts.Token);
            await streamEntered.Task.WaitAsync(TimeSpan.FromSeconds(5));
            cts.Cancel();
            await Assert.ThrowsAnyAsync<OperationCanceledException>(() => sendTask);
        }

        // Give the server's finally settlement block a brief moment to complete after client disconnect.
        await Task.Delay(TimeSpan.FromMilliseconds(200));

        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var ledger = scope.ServiceProvider.GetRequiredService<CreditsLedger>();
            foreach (var id in new[] { nonStreamCancelId, preStartCancelId })
            {
                var row = await db.HostedAiRequests.AsNoTracking().SingleAsync(r => r.ClientRequestId == id);
                Assert.Equal("cancelled", row.Status);
                Assert.True(row.HeldMicro > 0);
                Assert.Equal(row.HeldMicro, row.ChargedMicro);
            }
            Assert.Empty(await ledger.VerifyLedgerConsistencyAsync(db, default));
        }
    }

    [Fact]
    public async Task HA_16_no_body_or_prompt_text_appears_in_logs_or_database_at_any_stage()
    {
        const string marker = "UNIQUE_MEAL_MARKER_DAL_MAKHANI_7741";
        var (origin, transport, logs, bearer) = await CreateHarnessAsync();
        await using var disposeOrigin = origin;
        using var client = origin.Factory.CreateClient();

        // Fail at 401, 400 malformed JSON, 400 disallowed tool, and 402 insufficient credits with marker in body.
        using (await client.SendAsync(BuildProxyPost("bad-session", ValidChatJson(text: marker), Guid.NewGuid()))) { }
        using (await client.SendAsync(BuildProxyPost(bearer, "{bad json " + marker, Guid.NewGuid()))) { }
        using (await client.SendAsync(BuildProxyPost(bearer,
            ValidChatJson(text: marker, extraJson: "\"tools\":[{\"name\":\"bad_tool_" + marker + "\"}]"), Guid.NewGuid()))) { }
        using (await client.SendAsync(BuildProxyPost(bearer, ValidChatJson(text: marker), Guid.NewGuid()))) { }

        // Now grant credits and succeed on streaming with marker in both request and response!
        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var ledger = scope.ServiceProvider.GetRequiredService<CreditsLedger>();
            var userId = (await db.Users.SingleAsync()).Id;
            await ledger.GrantCreditsAsync(db, userId, 5_000_000, 30, "voucher", "v-priv", null, null, "grant", default);
        }

        var sse =
            "event: message_start\n" +
            "data: {\"type\":\"message_start\",\"message\":{\"id\":\"msg_p\",\"model\":\"claude-haiku-5-5\",\"usage\":{\"input_tokens\":100,\"output_tokens\":0}}}\n\n" +
            "event: content_block_delta\n" +
            $"data: {{\"type\":\"content_block_delta\",\"index\":0,\"delta\":{{\"type\":\"text_delta\",\"text\":\"Reply about {marker}\"}}}}\n\n" +
            "event: message_delta\n" +
            "data: {\"type\":\"message_delta\",\"delta\":{\"stop_reason\":\"end_turn\"},\"usage\":{\"output_tokens\":20}}\n\n" +
            "event: message_stop\n" +
            "data: {\"type\":\"message_stop\"}\n\n";

        transport.Handler = (_, _) => Task.FromResult(new HostedUpstreamResponse
        {
            StatusCode = HttpStatusCode.OK,
            ContentType = "text/event-stream",
            AnthropicRequestId = "req_priv",
            BodyStream = new MemoryStream(Encoding.UTF8.GetBytes(sse)),
        });

        using (var ok = await client.SendAsync(BuildProxyPost(bearer, ValidChatJson(stream: true, text: marker), Guid.NewGuid())))
        {
            Assert.Equal(HttpStatusCode.OK, ok.StatusCode);
            Assert.Contains(marker, await ok.Content.ReadAsStringAsync());
        }

        // Verify marker NEVER appeared in any log message or stored database row.
        Assert.All(logs.Messages, entry => Assert.DoesNotContain(marker, entry, StringComparison.OrdinalIgnoreCase));

        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var requestsDump = JsonSerializer.Serialize(await db.HostedAiRequests.AsNoTracking().ToListAsync());
            var ledgerDump = JsonSerializer.Serialize(await db.CreditLedgerEntries.AsNoTracking().ToListAsync());
            var auditDump = JsonSerializer.Serialize(await db.Audit.AsNoTracking().ToListAsync());
            Assert.DoesNotContain(marker, requestsDump, StringComparison.OrdinalIgnoreCase);
            Assert.DoesNotContain(marker, ledgerDump, StringComparison.OrdinalIgnoreCase);
            Assert.DoesNotContain(marker, auditDump, StringComparison.OrdinalIgnoreCase);
        }
    }

    [Fact]
    public async Task HA_24a_a_chat_with_a_photo_is_recorded_as_chat_photo_and_nothing_else_changes()
    {
        const string image = "UNIQUE_IMAGE_DATA_5512";
        var (origin, transport, logs, bearer) = await CreateHarnessAsync();
        await using var disposeOrigin = origin;
        using var client = origin.Factory.CreateClient();
        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var ledger = scope.ServiceProvider.GetRequiredService<CreditsLedger>();
            var userId = (await db.Users.SingleAsync()).Id;
            await ledger.GrantCreditsAsync(db, userId, 20_000_000, 30, "voucher", "v-photo", null, null, "grant", default);
        }

        static string Body(string model, string content, string extra = "") =>
            "{\"model\":\"" + model + "\",\"max_tokens\":1024,\"messages\":[{\"role\":\"user\",\"content\":" + content + "}]" + extra + "}";
        const string photo = $$"""[{"type":"image","source":{"type":"base64","media_type":"image/jpeg","data":"{{image}}"} },{"type":"text","text":"Lunch"}]""";
        const string search = ""","tools":[{"type":"web_search_20250305","name":"web_search","max_uses":1}]""";
        const string fast = "claude-haiku-5-5", deep = "claude-sonnet-5-5";
        (string Label, string Body, string Purpose, string Recorded)[] accepted =
        [
            ("photo on fast", Body(fast, photo), "chat", "chat_photo"),
            ("photo on deep", Body(deep, photo), "chat", "chat_photo"),
            ("typed", Body(fast, "\"2 idlis\""), "chat", "chat"),
            ("typed escalation", Body(deep, """[{"type":"text","text":"2 idlis"}]"""), "chat", "chat"),
            ("replayed photo marker", Body(fast, """[{"type":"text","text":"[image: a photo was here]"}]"""), "chat", "chat"),
            ("another purpose keeps its name", Body(fast, photo), "chat_label_image", "chat_label_image"),
        ];
        transport.Handler = (_, _) => Task.FromResult(new HostedUpstreamResponse
        {
            StatusCode = HttpStatusCode.OK,
            ContentType = "application/json",
            AnthropicRequestId = "req_photo",
            BodyStream = new MemoryStream(Encoding.UTF8.GetBytes(
                """{"id":"m","type":"message","model":"m","content":[],"usage":{"input_tokens":1000,"output_tokens":100}}""")),
        });

        foreach (var (label, body, purpose, recorded) in accepted)
        {
            var id = Guid.NewGuid();
            using var response = await client.SendAsync(BuildProxyPost(bearer, body, id, purpose));
            Assert.True(response.StatusCode == HttpStatusCode.OK, label);
            Assert.True(transport.Received.TryDequeue(out _), label);
            using var scope = origin.Factory.Services.CreateScope();
            var row = await scope.ServiceProvider.GetRequiredService<CatalogDb>().HostedAiRequests.AsNoTracking()
                .SingleAsync(r => r.ClientRequestId == id);
            Assert.Equal((label, recorded, "completed"), (label, row.Purpose, row.Status));
            Assert.DoesNotContain(image, JsonSerializer.Serialize(row), StringComparison.Ordinal);
        }

        // A photo message keeps the tool rules of chat, and the recorded name is the server's own.
        using (var refused = await client.SendAsync(BuildProxyPost(bearer, Body(fast, photo, search), Guid.NewGuid())))
            Assert.Equal(HttpStatusCode.BadRequest, refused.StatusCode);
        using (var refused = await client.SendAsync(BuildProxyPost(bearer, Body(fast, photo), Guid.NewGuid(), "chat_photo")))
            Assert.Equal(HttpStatusCode.BadRequest, refused.StatusCode);
        Assert.Empty(transport.Received);
        Assert.All(logs.Messages, entry => Assert.DoesNotContain(image, entry, StringComparison.Ordinal));
    }

    private sealed class HangingSseStream(
        string initialPayload,
        CancellationToken upstreamToken,
        TaskCompletionSource cancelledNotice) : Stream
    {
        private readonly byte[] _initial = Encoding.UTF8.GetBytes(initialPayload);
        private int _offset;

        public override bool CanRead => true;
        public override bool CanSeek => false;
        public override bool CanWrite => false;
        public override long Length => throw new NotSupportedException();
        public override long Position { get => _offset; set => throw new NotSupportedException(); }
        public override void Flush() { }
        public override int Read(byte[] buffer, int offset, int count) => throw new NotSupportedException();
        public override long Seek(long offset, SeekOrigin origin) => throw new NotSupportedException();
        public override void SetLength(long value) => throw new NotSupportedException();
        public override void Write(byte[] buffer, int offset, int count) => throw new NotSupportedException();

        public override async ValueTask<int> ReadAsync(Memory<byte> buffer, CancellationToken cancellationToken = default)
        {
            if (_offset < _initial.Length)
            {
                var toCopy = Math.Min(buffer.Length, _initial.Length - _offset);
                _initial.AsMemory(_offset, toCopy).CopyTo(buffer);
                _offset += toCopy;
                return toCopy;
            }

            using var linked = CancellationTokenSource.CreateLinkedTokenSource(upstreamToken, cancellationToken);
            try
            {
                await Task.Delay(TimeSpan.FromSeconds(30), linked.Token);
                return 0;
            }
            catch (OperationCanceledException)
            {
                cancelledNotice.TrySetResult();
                throw;
            }
        }
    }
}
