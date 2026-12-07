using System.Net;
using System.Text;
using System.Text.Json;
using Ahaarly.Api.Catalog;

namespace Ahaarly.Api.Tests;

public sealed class OpenFoodFactsUnitTests
{
    [Fact]
    public async Task PB_02_normalizes_identity_nutrients_and_omits_unknown_or_invalid_values()
    {
        var handler = new RecordingHttpHandler(_ => JsonResponse("""
            {
              "product": {
                "product_name": "  Plain Greek Yogurt  ",
                "brands": "   ",
                "quantity": " 500 g ",
                "ingredients_text": "Milk, live cultures",
                "nutrition_data_per": "100g",
                "nutriments": {
                  "energy-kcal_100g": 97,
                  "proteins_100g": 9.5,
                  "carbohydrates_100g": 3.6,
                  "fat_100g": 5.0,
                  "sugars_100g": 3.2,
                  "added-sugars_100g": 0,
                  "fiber_100g": -1,
                  "sodium_100g": "not-a-number",
                  "unknown_100g": 42
                }
              }
            }
            """));
        using var budget = new UpstreamBudget();
        using var http = CreateClient(handler);
        var client = new OpenFoodFacts(http, budget);

        var facts = await client.FetchAsync("4006381333931", CancellationToken.None);

        Assert.NotNull(facts);
        Assert.Equal("Plain Greek Yogurt", facts.Name);
        Assert.Null(facts.Brand);
        Assert.Equal("500 g", facts.Quantity);
        Assert.Equal("Milk, live cultures", facts.Ingredients);
        Assert.Equal("100 g", facts.Basis);
        Assert.NotNull(facts.Nutrients);
        Assert.Equal(97m, facts.Nutrients["energy-kcal"]);
        Assert.Equal(9.5m, facts.Nutrients["proteins"]);
        Assert.Equal(0m, facts.Nutrients["added-sugars"]);
        Assert.False(facts.Nutrients.ContainsKey("fiber"));
        Assert.False(facts.Nutrients.ContainsKey("sodium"));
        Assert.False(facts.Nutrients.ContainsKey("unknown"));
    }

    [Theory]
    [InlineData("100ml", "100 mL")]
    [InlineData("serving", null)]
    [InlineData("", null)]
    public async Task PB_02_maps_basis_only_when_per_100_nutrients_are_present(
        string upstreamBasis, string? expectedBasis)
    {
        var handler = new RecordingHttpHandler(_ => JsonResponse($$"""
            {
              "product": {
                "product_name": "Oat Drink",
                "nutrition_data_per": "{{upstreamBasis}}",
                "nutriments": {
                  "energy-kcal_100g": 46,
                  "fat_100g": 1.5
                }
              }
            }
            """));
        using var budget = new UpstreamBudget();
        using var http = CreateClient(handler);
        var client = new OpenFoodFacts(http, budget);

        var facts = await client.FetchAsync("96385074", CancellationToken.None);

        Assert.NotNull(facts);
        Assert.Equal(expectedBasis, facts.Basis);
        if (expectedBasis is null)
            Assert.Null(facts.Nutrients);
        else
            Assert.Equal(46m, facts.Nutrients!["energy-kcal"]);
    }

    [Fact]
    public async Task PB_03_sends_ahaarly_user_agent_handles_404_and_enforces_upstream_budget()
    {
        HttpRequestMessage? captured = null;
        var handler = new RecordingHttpHandler(request =>
        {
            captured = request;
            return request.RequestUri!.AbsolutePath.EndsWith("/96385074", StringComparison.Ordinal)
                ? new HttpResponseMessage(HttpStatusCode.NotFound)
                : JsonResponse("""{"product":{"product_name":"Crackers"}}""");
        });
        using var budget = new UpstreamBudget();
        using var http = CreateClient(handler);
        var client = new OpenFoodFacts(http, budget);

        var missing = await client.FetchAsync("96385074", CancellationToken.None);
        Assert.Null(missing);
        Assert.NotNull(captured);
        Assert.Contains("Ahaarly/1.0", captured.Headers.UserAgent.ToString(), StringComparison.Ordinal);

        for (var i = 1; i < 12; i++)
            Assert.NotNull(await client.FetchAsync("1234567890128", CancellationToken.None));

        var exhausted = await Assert.ThrowsAsync<HttpRequestException>(() =>
            client.FetchAsync("1234567890128", CancellationToken.None));
        Assert.Equal(HttpStatusCode.TooManyRequests, exhausted.StatusCode);
    }

    [Fact]
    public async Task PB_02_rejects_malformed_upstream_payload_without_product_object()
    {
        var handler = new RecordingHttpHandler(_ => JsonResponse("""{"status":1}"""));
        using var budget = new UpstreamBudget();
        using var http = CreateClient(handler);
        var client = new OpenFoodFacts(http, budget);

        await Assert.ThrowsAsync<JsonException>(() =>
            client.FetchAsync("1234567890128", CancellationToken.None));
    }

    private static HttpClient CreateClient(HttpMessageHandler handler)
    {
        var client = new HttpClient(handler)
        {
            BaseAddress = new Uri("https://world.openfoodfacts.org/"),
        };
        client.DefaultRequestHeaders.UserAgent.ParseAdd("Ahaarly/1.0 (https://ahaarly.piyushdoorwar.com)");
        return client;
    }

    private static HttpResponseMessage JsonResponse(string json) =>
        new(HttpStatusCode.OK)
        {
            Content = new StringContent(json, Encoding.UTF8, "application/json"),
        };
}

internal sealed class RecordingHttpHandler(Func<HttpRequestMessage, Task<HttpResponseMessage>> responder)
    : HttpMessageHandler
{
    private int calls;

    internal RecordingHttpHandler(Func<HttpRequestMessage, HttpResponseMessage> syncResponder)
        : this(request => Task.FromResult(syncResponder(request)))
    {
    }

    internal int Calls => Volatile.Read(ref calls);

    protected override Task<HttpResponseMessage> SendAsync(
        HttpRequestMessage request, CancellationToken cancellationToken)
    {
        Interlocked.Increment(ref calls);
        return responder(request);
    }
}
