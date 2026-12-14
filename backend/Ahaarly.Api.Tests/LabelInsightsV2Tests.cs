using System.Text.Json;
using Ahaarly.Api.Catalog;

namespace Ahaarly.Api.Tests;

public sealed class LabelInsightsV2Tests
{
    private sealed record Vector(string Name, string Basis, string Classification, bool Verified,
        Dictionary<string, double> Nutrients, string[] Labels, double? PrintedServing = null,
        bool Ineligible = false, Dictionary<string, string>? Check = null, double? StoredServing = null);

    [Fact]
    public void LI_24_25_shared_v2_vectors()
    {
        using var stream = File.OpenRead(Path.Combine(AppContext.BaseDirectory, "label-insights", "golden-vectors-v2.json"));
        var vectors = JsonSerializer.Deserialize<Vector[]>(stream, ProductRules.Json)!;
        Assert.True(vectors.Length >= 130);
        foreach (var vector in vectors)
        {
            Assert.All(vector.Nutrients.Keys, key => Assert.Contains(ProductRules.Nutrients, n => n.Key == key));
            var classification = vector.Classification switch
            {
                "food" => InsightClassification.Food, "drink" => InsightClassification.Drink,
                "edible_oil_fat" => InsightClassification.EdibleOilFat,
                "special_purpose" => InsightClassification.SpecialPurpose, "unknown" => InsightClassification.Unknown,
                _ => throw new InvalidOperationException("Unknown test classification"),
            };
            var result = LabelInsightsV2.Evaluate(vector.Basis, vector.Nutrients, classification,
                vector.Verified, storedServing: vector.StoredServing, printedServing: vector.PrintedServing);
            if (vector.Ineligible) { Assert.Null(result); continue; }
            Assert.NotNull(result);
            Assert.Equal("LI-2026-2", result.Ruleset);
            Assert.True(vector.Labels.SequenceEqual(result.Labels.Select(l => l.Id)), vector.Name);
            foreach (var (id, outcome) in vector.Check ?? [])
                Assert.Equal(outcome, result.Checks.Single(c => c.Id == id).Outcome);
        }
    }

    [Fact]
    public void LI_24_explanation_preserves_suppressed_low_and_portion_values()
    {
        var result = LabelInsightsV2.Evaluate("ml", new Dictionary<string, double> { ["sugar"] = 2.5 },
            InsightClassification.Drink, true, printedServing: 600)!;
        var high = Assert.Single(result.Labels);
        Assert.Equal("portion", high.Rule);
        Assert.Equal(15, high.Value);
        Assert.Equal(13.5, high.Limit);
        Assert.Equal("low_sugar", Assert.Single(result.Suppressed).Id);
        var salt = LabelInsightsV2.Evaluate("g", new Dictionary<string, double> { ["sodium"] = 800 },
            InsightClassification.Food, true)!;
        Assert.Equal(2, Assert.Single(salt.Labels).Value, 6);
        Assert.Equal("g", salt.Labels[0].Unit);
    }

    [Fact]
    public void LI_25a_changed_class_requires_fresh_evidence_and_preview_is_uncached()
    {
        var original = CatalogFixtures.Product with { Barcode = "00000096385074", Basis = "g", NutritionClassification = "food",
            NutritionClassificationEvidence = "Original classification evidence", Nutrients = new() { ["protein_g"] = 12m } };
        var row = new ProductVersion(original, 1, DateTimeOffset.Parse("2026-12-14T00:00:00Z"), false);
        var proposed = original with { NutritionClassification = "edible_oil_fat", Nutrients = new() { ["protein_g"] = 2m } };
        var invalidated = LabelInsightsV2.PublicationEvidence(proposed, original);
        Assert.Null(invalidated.NutritionClassification);
        Assert.Null(invalidated.NutritionClassificationEvidence);
        Assert.Empty(LabelInsightsV2.Preview(invalidated)!.Labels);
        Assert.Equal("high_protein", Assert.Single(LabelInsightsV2.ForProduct(row)!.Labels).Id);
        var reconfirmed = proposed with { NutritionClassificationEvidence = "New explicit oil evidence" };
        Assert.Equal("edible_oil_fat", LabelInsightsV2.PublicationEvidence(reconfirmed, original).NutritionClassification);
        Assert.Empty(LabelInsightsV2.Preview(reconfirmed)!.Labels);
        Assert.Equal("high_protein", Assert.Single(LabelInsightsV2.ForProduct(row)!.Labels).Id);
    }

    [Fact]
    public void LI_25_cache_distinguishes_versions_and_evidence()
    {
        var product = CatalogFixtures.Product with { Basis = "g", Nutrients = new() { ["protein_g"] = 10.2m } };
        var row = new ProductVersion(product, 1, DateTimeOffset.Parse("2026-12-14T00:00:00Z"), false);
        Assert.Equal("high_protein", Assert.Single(LabelInsights.ForProduct(row)!.Labels).Id);
        var initial = LabelInsightsV2.ForProduct(row, InsightClassification.Food, true)!;
        Assert.Equal("source_protein", Assert.Single(initial.Labels).Id);
        Assert.Same(initial, LabelInsightsV2.ForProduct(row, InsightClassification.Food, true));
        Assert.Null(LabelInsightsV2.ForProduct(row, InsightClassification.Food, false));
        Assert.Empty(LabelInsightsV2.ForProduct(row, InsightClassification.Unknown, true)!.Labels);
        var changed = row with { Version = 2, Product = product with { Nutrients = new() { ["protein_g"] = 12m } } };
        Assert.Equal("high_protein", Assert.Single(LabelInsightsV2.ForProduct(changed, InsightClassification.Food, true)!.Labels).Id);
        Assert.Null(LabelInsightsV2.ForProduct(changed with { Retired = true }, InsightClassification.Food, true));
        var invalid = LabelInsightsV2.Evaluate("g", new Dictionary<string, double> { ["sugar"] = double.NaN, ["sodium"] = double.PositiveInfinity },
            InsightClassification.Food, true)!;
        Assert.Empty(invalid.Labels);
        Assert.Equal("not_checked", invalid.Checks.Single(c => c.Id == "low_sodium").Outcome);
    }
}
