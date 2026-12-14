using System.Text.Json;
using System.Globalization;
using System.Numerics;
using Microsoft.Extensions.Caching.Memory;

namespace Ahaarly.Api.Catalog;

internal enum InsightClassification { Food, Drink, EdibleOilFat, SpecialPurpose, Unknown }
internal sealed record InsightCheck(string Id, string Outcome, string? Reason = null);
internal sealed record InsightV2Result(string Ruleset, IReadOnlyList<InsightLabel> Labels,
    IReadOnlyList<InsightCheck> Checks, IReadOnlyList<InsightLabel> Suppressed);

/// <summary>LI-24/25 candidate. Classification and verification are explicit inputs.
/// Existing public API remains on v1 until the evidence contract is integrated.</summary>
internal static class LabelInsightsV2
{
    private sealed record Definition(string Ruleset, double ProteinReferenceG, RuleDefinition[] Rules);
    private sealed record RuleDefinition(string Id, string Label, string Kind, string Key,
        string Unit, double Food, double Drink, string Comparison, string Source,
        double? FoodPortion = null, double? DrinkPortion = null, double? Factor = null,
        double Scale = 1, bool ExcludeOilFat = false, string? SupersededBy = null, double? EnergyMaxPercent = null);
    private static readonly Definition Rules = Load();
    internal static string RulesetId => Rules.Ruleset;
    internal static IReadOnlySet<string> SearchableIds { get; } = Rules.Rules.Select(rule => rule.Id).ToHashSet(StringComparer.Ordinal);

    private static readonly MemoryCache Cache = new(new MemoryCacheOptions { SizeLimit = 4096 });
    private static Definition Load()
    {
        using var stream = typeof(LabelInsightsV2).Assembly.GetManifestResourceStream("LI-2026-2.json")
            ?? throw new InvalidOperationException("Missing shared LI-2026-2 ruleset.");
        return JsonSerializer.Deserialize<Definition>(stream, ProductRules.Json)
            ?? throw new InvalidOperationException("Invalid shared LI-2026-2 ruleset.");
    }

    // LI-25a: only approved version-matched product metadata is used. Missing evidence never implies classification.
    internal static InsightV2Result? ForProduct(ProductVersion row)
    {
        return ForProduct(row, Classification(row.Product), true);
    }

    private static InsightClassification Classification(ProductData product) =>
        string.IsNullOrWhiteSpace(product.NutritionClassificationEvidence)
            ? InsightClassification.Unknown : product.NutritionClassification switch
            {
                "food" => InsightClassification.Food, "drink" => InsightClassification.Drink,
                "edible_oil_fat" => InsightClassification.EdibleOilFat,
                "special_purpose" => InsightClassification.SpecialPurpose, _ => InsightClassification.Unknown,
            };

    // Operator-only provisional calculation. Never use the approved-row cache.
    internal static InsightV2Result? Preview(ProductData product) =>
        product.Nutrients is null ? null : Evaluate(product.Basis,
            product.Nutrients.ToDictionary(p => p.Key, p => (double)p.Value),
            Classification(product), true, printedServing: LabelInsights.ParseServing(product.ServingSize, product.Basis));

    internal static ProductData PublicationEvidence(ProductData candidate, ProductData? before) =>
        before is not null && candidate.NutritionClassificationEvidence == before.NutritionClassificationEvidence &&
        (candidate.NutritionClassification != before.NutritionClassification || candidate.Name != before.Name || candidate.Brand != before.Brand || candidate.Quantity != before.Quantity ||
         candidate.Basis != before.Basis || candidate.Source != before.Source || candidate.SourceUrl != before.SourceUrl)
            ? candidate with { NutritionClassification = null, NutritionClassificationEvidence = null } : candidate;

    internal static string LabelName(string id) => Rules.Rules.FirstOrDefault(rule => rule.Id == id)?.Label ?? id;

    // Approved row only. Classification must come from verified version-matched evidence.
    internal static InsightV2Result? ForProduct(ProductVersion row, InsightClassification classification, bool verified)
    {
        if (!verified || row.Retired || row.Product.Nutrients is null) return null;
        var key = (row.Product.Barcode, row.Version, row.UpdatedAt, Rules.Ruleset, classification);
        return Cache.GetOrCreate(key, entry =>
        {
            entry.Size = 1;
            entry.SlidingExpiration = TimeSpan.FromMinutes(30);
            return Evaluate(row.Product.Basis, row.Product.Nutrients.ToDictionary(p => p.Key, p => (double)p.Value),
                classification, verified, printedServing: LabelInsights.ParseServing(row.Product.ServingSize, row.Product.Basis));
        });
    }

    // Compare products of round-trip decimal representations exactly, including scientific notation.
    // BigInteger avoids decimal overflow/underflow for finite Double inputs.
    private static (BigInteger Coefficient, int Exponent) DecimalProduct(IEnumerable<double> values)
    {
        var coefficient = BigInteger.One;
        var exponent = 0;
        foreach (var value in values)
        {
            var parts = value.ToString("R", CultureInfo.InvariantCulture).Split('E', 'e');
            var mantissa = parts[0];
            if (parts.Length == 2) exponent += int.Parse(parts[1], CultureInfo.InvariantCulture);
            var dot = mantissa.IndexOf('.');
            if (dot >= 0) exponent -= mantissa.Length - dot - 1;
            coefficient *= BigInteger.Parse(mantissa.Replace(".", ""), CultureInfo.InvariantCulture);
        }
        return (coefficient, exponent);
    }

    private static int CompareProducts(double[] left, double[] right)
    {
        var (a, ae) = DecimalProduct(left);
        var (b, be) = DecimalProduct(right);
        if (ae > be) a *= BigInteger.Pow(10, ae - be);
        if (be > ae) b *= BigInteger.Pow(10, be - ae);
        return a.CompareTo(b);
    }

    internal static InsightV2Result? Evaluate(string? basis, IReadOnlyDictionary<string, double> nutrients,
        InsightClassification classification, bool verified, double? storedServing = null, double? printedServing = null)
    {
        if (!verified || classification == InsightClassification.SpecialPurpose ||
            storedServing is double s && (!double.IsFinite(s) || s <= 0)) return null;
        var drink = classification == InsightClassification.Drink;
        var compatible = classification != InsightClassification.Unknown && basis == (drink ? "ml" : "g");
        var basisAmount = storedServing ?? 100;
        var scale = storedServing is double size ? 100.0 / size : 1;
        var values = nutrients.Select(p => (p.Key, Value: p.Value * scale))
            .Where(p => double.IsFinite(p.Value) && p.Value >= 0).ToDictionary(p => p.Key, p => p.Value);
        var inconsistent = new HashSet<string>();
        foreach (var (parent, child) in new[] { ("fat_g", "saturated_fat"), ("carbs_g", "sugar") })
            if (values.TryGetValue(parent, out var p) && values.TryGetValue(child, out var c) && c > p)
            { inconsistent.Add(parent); inconsistent.Add(child); }
        var printed = printedServing is double amount && double.IsFinite(amount) && amount > (drink ? 150 : 100)
            ? printedServing : null;
        var labels = new List<InsightLabel>();
        var suppressed = new List<InsightLabel>();
        var checks = new List<InsightCheck>();
        foreach (var rule in Rules.Rules)
        {
            void Check(string outcome, string? reason = null) => checks.Add(new(rule.Id, outcome, reason));
            if (rule.ExcludeOilFat && classification == InsightClassification.EdibleOilFat)
            { Check("not_applicable", "edible_oil_fat"); continue; }
            if (!compatible) { Check("not_checked", "classification_or_basis"); continue; }
            if (!values.TryGetValue(rule.Key, out var raw) || inconsistent.Contains(rule.Key))
            { Check("not_checked", rule.Key); continue; }
            var limit = drink ? rule.Drink : rule.Food;
            var portionLimit = drink ? rule.DrinkPortion : rule.FoodPortion;
            var portion = printed is double ps ? raw * ps / 100 : (double?)null;
            if (portion is double pp && !double.IsFinite(pp)) portion = null;
            var hasEnergy = values.TryGetValue("kcal", out var energy);
            if (rule.EnergyMaxPercent.HasValue && (!hasEnergy || energy <= 0 || !rule.Factor.HasValue))
            { Check("not_checked", "kcal"); continue; }
            var original = nutrients[rule.Key];
            var comparison = CompareProducts([original, 100], [limit, basisAmount]);
            var per100 = (rule.Comparison switch
            {
                "gt" => comparison > 0, "gte" => comparison >= 0, "lte" => comparison <= 0,
                _ => throw new InvalidOperationException("Unknown comparator"),
            }) && (!rule.EnergyMaxPercent.HasValue || CompareProducts([original, rule.Factor!.Value, 100], [rule.EnergyMaxPercent.Value, nutrients["kcal"]]) <= 0);
            var byPortion = portion.HasValue && portionLimit.HasValue && printed.HasValue &&
                CompareProducts([original, printed.Value], [portionLimit.Value, basisAmount]) > 0;
            if (!per100 && !byPortion) { Check("does_not_apply"); continue; }
            int? percent = null;
            if (hasEnergy && energy >= 20 && rule.Factor is double factor)
            {
                var ratio = raw * factor / energy * 100;
                if (ratio is >= 0 and <= 100) percent = (int)Math.Floor(ratio + 0.5);
            }
            var label = new InsightLabel(rule.Id, rule.Label, rule.Kind, per100 ? "per_100" : "portion",
                (per100 ? raw : portion!.Value) * rule.Scale, (per100 ? limit : portionLimit!.Value) * rule.Scale,
                rule.Unit, percent, raw * rule.Scale, per100 ? null : printed, rule.Source);
            if (labels.Any(l => l.Id == rule.SupersededBy))
            { suppressed.Add(label); Check("suppressed", rule.SupersededBy); }
            else { labels.Add(label); Check("applies"); }
        }
        return new(Rules.Ruleset, labels.AsReadOnly(), checks.AsReadOnly(), suppressed.AsReadOnly());
    }
}
