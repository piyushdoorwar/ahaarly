using System.Net;
using System.Text.Json;
using System.Threading.RateLimiting;

namespace Ahaarly.Api.Catalog;

internal sealed class OpenFoodFacts(HttpClient client, UpstreamBudget budget)
{
    private const string Fields =
        "product_name,brands,quantity,ingredients_text,nutrition_data_per,nutriments";
    private static readonly string[] Nutrients =
    [
        "energy-kcal", "proteins", "carbohydrates", "fat", "fiber",
        "sugars", "added-sugars", "saturated-fat", "trans-fat", "sodium", "salt",
    ];

    internal async Task<ProductFacts?> FetchAsync(string barcode, CancellationToken cancellation)
    {
        using var permit = budget.Limiter.AttemptAcquire();
        if (!permit.IsAcquired)
            throw new HttpRequestException("The product provider's request budget is exhausted.",
                null, HttpStatusCode.TooManyRequests);

        using var reply = await client.GetAsync($"api/v3/product/{barcode}?fields={Fields}",
            cancellation);
        if (reply.StatusCode == HttpStatusCode.NotFound)
            return null;

        reply.EnsureSuccessStatusCode();
        await using var body = await reply.Content.ReadAsStreamAsync(cancellation);
        using var data = await JsonDocument.ParseAsync(body, cancellationToken: cancellation);
        if (!data.RootElement.TryGetProperty("product", out var product) ||
            product.ValueKind != JsonValueKind.Object)
            throw new JsonException("The product provider omitted the product.");

        var values = new Dictionary<string, decimal>();
        var basis = Text(product, "nutrition_data_per") switch
        {
            "100g" => "100 g",
            "100ml" => "100 mL",
            _ => null,
        };

        if (basis is not null && product.TryGetProperty("nutriments", out var facts) &&
            facts.ValueKind == JsonValueKind.Object)
        {
            foreach (var nutrient in Nutrients)
                if (facts.TryGetProperty(nutrient + "_100g", out var value) &&
                    value.ValueKind == JsonValueKind.Number && value.TryGetDecimal(out var amount) &&
                    amount >= 0)
                    values.Add(nutrient, amount);
        }

        return new ProductFacts(Text(product, "product_name"), Text(product, "brands"),
            Text(product, "quantity"), Text(product, "ingredients_text"),
            values.Count > 0 ? basis : null, values.Count > 0 ? values : null);
    }

    private static string? Text(JsonElement value, string key) =>
        value.TryGetProperty(key, out var field) && field.ValueKind == JsonValueKind.String &&
        field.GetString() is { } text && !string.IsNullOrWhiteSpace(text) ? text.Trim() : null;
}

internal sealed class UpstreamBudget : IDisposable
{
    internal SlidingWindowRateLimiter Limiter { get; } = new(new SlidingWindowRateLimiterOptions
    {
        PermitLimit = 12,
        Window = TimeSpan.FromMinutes(1),
        SegmentsPerWindow = 6,
        QueueLimit = 0,
    });

    public void Dispose() => Limiter.Dispose();
}
