using System.Globalization;
using System.Text.Json;
using System.Text.RegularExpressions;
using Microsoft.Extensions.Caching.Memory;

namespace Ahaarly.Api.Catalog;

internal sealed record InsightLabel(string Id, string Label, string Kind, string Rule,
    double Value, double Limit, string Unit, int? EnergyPercent, double Per100,
    double? Serving, string Source);

internal sealed record InsightResult(string Ruleset, IReadOnlyList<InsightLabel> Labels,
    IReadOnlyList<string> NotChecked, IReadOnlyList<string> Inconsistent);

/// <summary>LI-01..09, LI-15 and LI-17: read-only evaluation of approved pack values.
/// The shared immutable ruleset is also consumed by the Android runner.</summary>
internal static class LabelInsights
{
    private sealed record Definition(string Ruleset, RuleDefinition[] Rules);
    private sealed record RuleDefinition(string Id, string Label, string Kind, string Key,
        string Unit, double Food, double Drink, string Source, double? FoodPortion = null,
        double? DrinkPortion = null, bool Inclusive = false, double? Factor = null, double Scale = 1);

    private static readonly Definition Rules = Load();
    // Bounded process-local cache. Never cache drafts or write derived values to the database.
    private static readonly MemoryCache Cache = new(new MemoryCacheOptions { SizeLimit = 4096 });
    private static readonly Regex ServingPattern = new(
        @"^([0-9]+(?:\.[0-9]+)?)\s*(g|kg|ml|l)$",
        RegexOptions.IgnoreCase | RegexOptions.CultureInvariant | RegexOptions.NonBacktracking);

    private static Definition Load()
    {
        using var stream = typeof(LabelInsights).Assembly.GetManifestResourceStream("LI-2026-1.json")
            ?? throw new InvalidOperationException("Missing shared label insight ruleset.");
        return JsonSerializer.Deserialize<Definition>(stream, ProductRules.Json)
            ?? throw new InvalidOperationException("Invalid shared label insight ruleset.");
    }

    internal static InsightResult? ForProduct(ProductVersion row)
    {
        if (row.Retired || row.Product.Basis is not ("g" or "ml") || row.Product.Nutrients is null)
            return null;
        var key = (row.Product.Barcode, row.Version, row.UpdatedAt, Rules.Ruleset);
        return Cache.GetOrCreate(key, entry =>
        {
            entry.Size = 1;
            entry.SlidingExpiration = TimeSpan.FromMinutes(30);
            return Evaluate(row.Product.Basis, row.Product.Nutrients.ToDictionary(p => p.Key, p => (double)p.Value),
                printedServing: ParseServing(row.Product.ServingSize, row.Product.Basis));
        });
    }

    // LI-06: use only an unambiguous printed serving, never net pack quantity or amount eaten.
    internal static double? ParseServing(string? text, string? basis)
    {
        if (basis is not ("g" or "ml") || string.IsNullOrWhiteSpace(text))
            return null;
        var match = ServingPattern.Match(text.Trim());
        if (!match.Success || !double.TryParse(match.Groups[1].Value, NumberStyles.AllowDecimalPoint,
            CultureInfo.InvariantCulture, out var amount))
            return null;
        var unit = match.Groups[2].Value.ToLowerInvariant();
        var multiplier = (basis, unit) switch
        {
            ("g", "g") or ("ml", "ml") => 1,
            ("g", "kg") or ("ml", "l") => 1000,
            _ => 0,
        };
        var value = amount * multiplier;
        return double.IsFinite(value) && value > 0 ? value : null;
    }

    // Stored serving is used by shared vectors to check scaling parity; approved catalog rows
    // are already per 100. The caller must establish pack provenance.
    internal static InsightResult? Evaluate(string? basis, IReadOnlyDictionary<string, double> nutrients,
        double? storedServing = null, double? printedServing = null)
    {
        if (basis is not ("g" or "ml") ||
            storedServing is double serving && (!double.IsFinite(serving) || serving <= 0))
            return null;
        var scale = storedServing is double size ? 100.0 / size : 1.0;
        var values = nutrients.Select(pair => (pair.Key, Value: pair.Value * scale))
            .Where(pair => double.IsFinite(pair.Value) && pair.Value >= 0)
            .ToDictionary(pair => pair.Key, pair => pair.Value);
        var inconsistent = new List<string>();
        foreach (var (parent, child) in new[] { ("fat_g", "saturated_fat"), ("carbs_g", "sugar") })
        {
            if (values.TryGetValue(parent, out var p) && values.TryGetValue(child, out var c) && c > p)
            {
                inconsistent.Add(parent);
                inconsistent.Add(child);
            }
        }
        var drink = basis == "ml";
        var printed = printedServing is double portion && double.IsFinite(portion) &&
            portion > (drink ? 150 : 100) ? printedServing : null;
        var labels = new List<InsightLabel>();
        var missing = new List<string>();
        foreach (var rule in Rules.Rules)
        {
            if (!values.TryGetValue(rule.Key, out var raw))
            {
                missing.Add(rule.Key);
                continue;
            }
            if (inconsistent.Contains(rule.Key))
                continue;
            var amount = raw * rule.Scale;
            var limit = drink ? rule.Drink : rule.Food;
            var portionLimit = drink ? rule.DrinkPortion : rule.FoodPortion;
            var portionAmount = printed is double printedSize ? amount * printedSize / 100.0 : (double?)null;
            var per100Fires = rule.Inclusive ? amount >= limit : amount > limit;
            var portionFires = portionLimit.HasValue && portionAmount.HasValue && portionAmount.Value > portionLimit.Value;
            if (!per100Fires && !portionFires)
                continue;
            int? percent = null;
            if (rule.Factor is double factor && values.TryGetValue("kcal", out var energy) && energy >= 20)
            {
                var ratio = raw * factor / energy * 100;
                if (ratio is >= 0 and <= 100)
                    percent = (int)Math.Floor(ratio + 0.5);
            }
            labels.Add(new(rule.Id, rule.Label, rule.Kind, per100Fires ? "per_100" : "portion",
                per100Fires ? amount : portionAmount!.Value,
                per100Fires ? limit : portionLimit!.Value,
                rule.Unit, percent, amount, per100Fires ? null : printed, rule.Source));
        }
        return new(Rules.Ruleset, labels.AsReadOnly(), missing.AsReadOnly(), inconsistent.AsReadOnly());
    }
}
