using System.Collections.Concurrent;
using System.Net;
using System.Net.Http.Headers;
using System.Text;
using System.Text.Json;
using Ahaarly.Api.Admin;
using Ahaarly.Api.Catalog;
using Ahaarly.Api.Credits;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.DependencyInjection;
using Microsoft.Extensions.DependencyInjection.Extensions;

namespace Ahaarly.Api.Tests;

/// <summary>Black-box tests from spec 24 HA-24a: what a request must hold to count as a photo message.</summary>
public sealed class PhotoMessageCostAcceptanceTests
{
    private static readonly string EncryptionKey =
        Convert.ToBase64String(Enumerable.Range(21, 32).Select(i => (byte)i).ToArray());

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

    private static async Task<(TestOrigin Origin, FakeHostedTransport Transport, string Bearer)> CreateHarnessAsync()
    {
        var issuer = new TestGoogleIssuer();
        var transport = new FakeHostedTransport();
        var config = new Dictionary<string, string?>
        {
            ["HostedAi:KeyEncryptionKey"] = EncryptionKey,
            ["RateLimits:AiPerMinute"] = "100",
            ["RateLimits:AccountPerMinute"] = "200",
        };
        var origin = await TestOrigin.CreateAsync(
            extraConfig: config,
            googleIssuer: issuer,
            configureServices: services =>
            {
                services.RemoveAll<IHostedAnthropicTransport>();
                services.AddSingleton<IHostedAnthropicTransport>(transport);
                services.RemoveAll<IAnthropicGateway>();
                services.AddSingleton<IAnthropicGateway, AlwaysOkAdminGateway>();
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

        return (origin, transport, bearer);
    }

    private const string Fast = "claude-haiku-5-5", Deep = "claude-sonnet-5-5";
    private const string Image = """{"type":"image","source":{"type":"base64","media_type":"image/jpeg","data":"aW52ZW50ZWQ="}}""";

    private static string Chat(string model, params string[] turns) =>
        $$"""{"model":"{{model}}","max_tokens":1024,"messages":[{{string.Join(",", turns)}}]}""";
    private static string User(string content) => $$"""{"role":"user","content":{{content}}}""";
    private static string Assistant(string content) => $$"""{"role":"assistant","content":{{content}}}""";

    [Fact]
    public async Task HA_24a_a_photo_counts_wherever_it_is_in_the_messages_and_words_about_a_photo_do_not()
    {
        var (origin, transport, bearer) = await CreateHarnessAsync();
        await using var disposeOrigin = origin;
        using var client = origin.Factory.CreateClient();
        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var userId = (await db.Users.SingleAsync()).Id;
            await scope.ServiceProvider.GetRequiredService<CreditsLedger>()
                .GrantCreditsAsync(db, userId, 20_000_000, 30, "voucher", "v-photo-acceptance", null, null, "grant", default);
        }
        transport.Handler = (_, _) => Task.FromResult(new HostedUpstreamResponse
        {
            StatusCode = HttpStatusCode.OK,
            ContentType = "application/json",
            AnthropicRequestId = "req_photo_acceptance",
            BodyStream = new MemoryStream(Encoding.UTF8.GetBytes(
                """{"id":"m","type":"message","model":"m","content":[],"usage":{"input_tokens":1000,"output_tokens":100}}""")),
        });

        const string call = """[{"type":"tool_use","id":"toolu_1","name":"search_my_foods","input":{"query":"invented dal"}}]""";
        const string result = """[{"type":"tool_result","tool_use_id":"toolu_1","content":"none"}]""";
        (string Label, string Body, string Recorded)[] cases =
        [
            ("the lookup after a photo", Chat(Fast, User($"[{Image}]"), Assistant(call), User(result)), "chat_photo"),
            ("the escalation of a photo message", Chat(Deep, User($$"""[{{Image}},{"type":"text","text":"Lunch"}]""")), "chat_photo"),
            ("a second photo of four", Chat(Fast, User($$"""[{"type":"text","text":"Lunch"},{{Image}},{{Image}}]""")), "chat_photo"),
            ("a photo after a typed exchange", Chat(Fast, User("\"2 idlis\""), Assistant("\"Noted\""), User($"[{Image}]")), "chat_photo"),
            ("the lookup after typed food", Chat(Fast, User("\"2 idlis\""), Assistant(call), User(result)), "chat"),
            ("typed text that looks like a photo", Chat(Fast, User(JsonSerializer.Serialize(Image))), "chat"),
            ("a text block that looks like a photo", Chat(Fast, User($$"""[{"type":"text","text":{{JsonSerializer.Serialize(Image)}}}]""")), "chat"),
        ];
        foreach (var (label, body, recorded) in cases)
        {
            var id = Guid.NewGuid();
            using var request = new HttpRequestMessage(HttpMethod.Post, "/api/ai/v1/messages")
            {
                Content = new StringContent(body, Encoding.UTF8, "application/json"),
            };
            request.Headers.Authorization = new AuthenticationHeaderValue("Bearer", bearer);
            request.Headers.TryAddWithoutValidation(HostedAiProxyEndpoints.RequestIdHeader, id.ToString("D"));
            request.Headers.TryAddWithoutValidation(HostedAiProxyEndpoints.PurposeHeader, "chat");
            using var response = await client.SendAsync(request);
            Assert.True(response.StatusCode == HttpStatusCode.OK, $"{label}: {response.StatusCode}");
            using var scope = origin.Factory.Services.CreateScope();
            var row = await scope.ServiceProvider.GetRequiredService<CatalogDb>().HostedAiRequests.AsNoTracking()
                .SingleAsync(r => r.ClientRequestId == id);
            Assert.Equal((label, recorded), (label, row.Purpose));
            Assert.DoesNotContain("aW52ZW50ZWQ=", JsonSerializer.Serialize(row), StringComparison.Ordinal);
        }
    }
}
