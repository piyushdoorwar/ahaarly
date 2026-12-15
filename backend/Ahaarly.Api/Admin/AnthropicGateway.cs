using Anthropic;
using Anthropic.Core;
using Anthropic.Exceptions;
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
}

internal sealed class AnthropicSdkGateway(AdminAiSettings settings) : IAnthropicGateway
{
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
                    model.Capabilities?.ServerTools?.WebSearch?.Supported ?? true)));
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

    private AnthropicClient Client(string key, TimeSpan timeout) => new(new ClientOptions
    {
        ApiKey = key,
        MaxRetries = 1,
        Timeout = timeout < settings.Timeout ? timeout : settings.Timeout,
    });
}
