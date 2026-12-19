using System.Text.Json;
using System.Text.Json.Nodes;
using Anthropic;
using Anthropic.Core;
using Anthropic.Exceptions;
using Anthropic.Models.Messages;
using Anthropic.Models.Models;

namespace Ahaarly.Api.Admin;

internal enum KeyCheck { Ok, Rejected, Unavailable }

internal sealed record AiModel(string Id, string DisplayName, bool WebSearch);

internal sealed record ModelsResult(KeyCheck Outcome, IReadOnlyList<AiModel> Models);

/// <summary>Spec 35: the backend's only outbound calls to Anthropic. The key is passed per
/// call, never stored by the gateway and never written to a log or exception message.</summary>
internal interface IAnthropicGateway
{
    /// <summary>AV-03, AV-05: the inexpensive authenticated check, and the model choices.</summary>
    Task<ModelsResult> ListModelsAsync(string apiKey, CancellationToken cancellation);

    /// <summary>HA-30: one inexpensive authenticated check without model discovery.</summary>
    async Task<KeyCheck> CheckHostedKeyAsync(string apiKey, CancellationToken cancellation) =>
        (await ListModelsAsync(apiKey, cancellation)).Outcome;

    /// <summary>AV-08: one Messages API request. Returns the parts the server uses, or throws
    /// <see cref="AdminAiFailure"/> with a plain reason that never holds the key or a body.</summary>
    Task<AiReply> ReviewAsync(string apiKey, JsonObject request, CancellationToken cancellation);
}

internal sealed class AnthropicSdkGateway(AdminAiSettings settings) : IAnthropicGateway
{
    public async Task<KeyCheck> CheckHostedKeyAsync(string apiKey, CancellationToken cancellation)
    {
        try
        {
            using var client = Client(apiKey, TimeSpan.FromSeconds(20), maxRetries: 0);
            _ = await client.Models.List(new ModelListParams { Limit = 1 }, cancellation);
            return KeyCheck.Ok;
        }
        catch (AnthropicUnauthorizedException)
        {
            return KeyCheck.Rejected;
        }
        catch (AnthropicForbiddenException)
        {
            return KeyCheck.Rejected;
        }
        catch (Exception failure) when (failure is AnthropicException or HttpRequestException or TaskCanceledException
            && !cancellation.IsCancellationRequested)
        {
            return KeyCheck.Unavailable;
        }
    }

    public async Task<ModelsResult> ListModelsAsync(string apiKey, CancellationToken cancellation)
    {
        try
        {
            using var client = Client(apiKey, TimeSpan.FromSeconds(20));
            var models = new List<AiModel>();
            var page = await client.Models.List(new ModelListParams { Limit = 100 }, cancellation);
            for (var pages = 0; ; pages++)
            {
                models.AddRange(page.Items.Select(model => new AiModel(model.ID, model.DisplayName ?? model.ID,
                    model.Capabilities?.ServerTools?.WebSearch?.Supported ?? false)));
                if (!page.HasNext() || pages >= 4)
                    break;
                page = await page.Next(cancellation);
            }
            return new(KeyCheck.Ok, models);
        }
        catch (AnthropicUnauthorizedException)
        {
            return new(KeyCheck.Rejected, []);
        }
        catch (AnthropicForbiddenException)
        {
            return new(KeyCheck.Rejected, []);
        }
        catch (Exception failure) when (failure is AnthropicException or HttpRequestException or TaskCanceledException
            && !cancellation.IsCancellationRequested)
        {
            // AV-03: nothing is stored; the caller asks the operator to try again.
            return new(KeyCheck.Unavailable, []);
        }
    }

    public async Task<AiReply> ReviewAsync(string apiKey, JsonObject request, CancellationToken cancellation)
    {
        try
        {
            using var client = Client(apiKey, settings.Timeout, maxRetries: 0);
            var body = JsonSerializer.Deserialize<Dictionary<string, JsonElement>>(request.ToJsonString())!;
            var message = await client.Messages.Create(
                MessageCreateParams.FromRawUnchecked(new Dictionary<string, JsonElement>(),
                    new Dictionary<string, JsonElement>(), body), cancellation);
            // Parsed in memory only; the body is never logged or stored (AV-21, CL-15).
            return AdminAiReview.Parse(JsonSerializer.SerializeToElement(message.RawData));
        }
        catch (AnthropicUnauthorizedException)
        {
            throw new AdminAiFailure("Anthropic did not accept your saved key. Replace it in AI check settings.");
        }
        catch (AnthropicForbiddenException)
        {
            throw new AdminAiFailure("Anthropic refused this request for your key.");
        }
        catch (AnthropicRateLimitException)
        {
            throw new AdminAiFailure("Anthropic's rate limit for your key was reached. Try again later.");
        }
        catch (AnthropicApiException failure) when ((int)failure.StatusCode is >= 400 and < 500)
        {
            // Only a fixed phrase is matched; the body itself never reaches the page.
            throw new AdminAiFailure(failure.ResponseBody?.Contains("credit balance", StringComparison.OrdinalIgnoreCase) == true
                ? "Your Anthropic account has no credit left for this key."
                : "Anthropic rejected the request. The chosen model may not support this check.");
        }
        catch (AnthropicApiException)
        {
            throw new AdminAiFailure("Anthropic is unavailable right now. Try again.");
        }
        catch (Exception failure) when (failure is AnthropicException or HttpRequestException or JsonException
            || failure is TaskCanceledException && !cancellation.IsCancellationRequested)
        {
            throw new AdminAiFailure("Could not reach Anthropic. Try again.");
        }
    }

    private AnthropicClient Client(string key, TimeSpan timeout, int maxRetries = 1) => new(new ClientOptions
    {
        ApiKey = key,
        MaxRetries = maxRetries,
        Timeout = timeout < settings.Timeout ? timeout : settings.Timeout,
    });
}
