using System.Text.Json;
using Ahaarly.Api.Catalog;

namespace Ahaarly.Api.Tests;

public sealed class LabelInsightsTests
{
    private sealed record Expected(string Id, string Rule, int? EnergyPercent = null);
    private sealed record Vector(string Name, string Basis, Dictionary<string, double> Nutrients,
        Expected[] Labels, double? PrintedServing = null, double? StoredServing = null,
        string[]? MissingIncludes = null, string[]? Inconsistent = null);

    [Fact]
    public void LI_05_06_07_08_09_15_shared_golden_vectors()
    {
        using var stream = File.OpenRead(Path.Combine(AppContext.BaseDirectory, "label-insights", "golden-vectors.json"));
        var vectors = JsonSerializer.Deserialize<Vector[]>(stream, ProductRules.Json)!;
        Assert.NotEmpty(vectors);
        foreach (var vector in vectors)
        {
            Assert.All(vector.Nutrients.Keys, key => Assert.Contains(ProductRules.Nutrients, n => n.Key == key));
            var result = LabelInsights.Evaluate(vector.Basis, vector.Nutrients,
                vector.StoredServing, vector.PrintedServing)!;
            Assert.Equal("LI-2026-1", result.Ruleset);
            Assert.True(vector.Labels.SequenceEqual(result.Labels.Select(l => new Expected(l.Id, l.Rule, l.EnergyPercent))),
                vector.Name);
            Assert.All(vector.MissingIncludes ?? [], key => Assert.Contains(key, result.NotChecked));
            Assert.Equal(vector.Inconsistent ?? [], result.Inconsistent.ToArray());
        }
    }

    [Theory]
    [InlineData("300 ml", "ml", 300)]
    [InlineData("0.3 L", "ml", 300)]
    [InlineData("0.2 kg", "g", 200)]
    [InlineData("150g", "g", 150)]
    public void LI_06_printed_serving_is_normalized(string text, string basis, double expected) =>
        Assert.Equal(expected, LabelInsights.ParseServing(text, basis));

    [Theory]
    [InlineData("1 cup", "ml")]
    [InlineData("300 g", "ml")]
    [InlineData("2 x 150 ml", "ml")]
    [InlineData("0 g", "g")]
    [InlineData("200-300 ml", "ml")]
    [InlineData(null, "g")]
    public void LI_06_ambiguous_or_missing_serving_is_not_inferred(string? text, string basis) =>
        Assert.Null(LabelInsights.ParseServing(text, basis));

    [Fact]
    public void LI_03_04_missing_zero_and_inconsistent_pairs_are_distinct()
    {
        var result = LabelInsights.Evaluate("g", new Dictionary<string, double>
        {
            ["sugar"] = 0, ["fat_g"] = 10, ["saturated_fat"] = 12, ["protein_g"] = 11,
        })!;
        Assert.DoesNotContain("sugar", result.NotChecked);
        Assert.Contains("sodium", result.NotChecked);
        Assert.Equal(new[] { "fat_g", "saturated_fat" }, result.Inconsistent);
        Assert.Equal("high_protein", Assert.Single(result.Labels).Id);
    }

    [Fact]
    public void LI_17_approved_product_cache_is_versioned_and_pack_quantity_is_not_serving()
    {
        var product = CatalogFixtures.Product with
        {
            Basis = "ml", Quantity = "300 ml", ServingSize = null,
            Nutrients = new() { ["kcal"] = 44, ["sugar"] = 11 },
        };
        var row = new ProductVersion(product, 1, DateTimeOffset.Parse("2026-12-13T00:00:00Z"), false);
        var initial = LabelInsights.ForProduct(row)!;
        Assert.Empty(initial.Labels);
        Assert.Same(initial, LabelInsights.ForProduct(row));
        var changed = row with { Version = 2, Product = product with { ServingSize = "300 ml" } };
        var next = LabelInsights.ForProduct(changed)!;
        var label = Assert.Single(next.Labels);
        Assert.Equal("high_sugar", label.Id);
        Assert.Equal("portion", label.Rule);
        Assert.Equal(33, label.Value);
        Assert.Equal(13.5, label.Limit);
        Assert.Equal(100, label.EnergyPercent);
        Assert.Null(LabelInsights.ForProduct(changed with { Retired = true }));
        Assert.False(ProductRules.Encode(changed.Product).Contains("insights", StringComparison.OrdinalIgnoreCase));
    }
}
