using System.Globalization;
using Ahaarly.Api.Catalog;

namespace Ahaarly.Api.Admin;

/// <summary>One finding shown beside a draft. Source is "rule" for the server's checks and
/// "claude" for an AI check (spec 35 AV-09, AV-10).</summary>
internal sealed record ReviewFlag(string Field, string Severity, string Reason, string Source);

/// <summary>The server's own fixed checks on a draft (AV-10). They need no API key.</summary>
internal static class AdminReviewRules
{
    // Salt is 39.34% sodium, so 100 g of pure salt holds about 39,340 mg of sodium. More
    // sodium than that per 100 units cannot be consistent with any salt content.
    internal const decimal MaxSodiumMgPer100 = 39_340m;

    internal static IReadOnlyList<ReviewFlag> Check(ProductData product)
    {
        var flags = new List<ReviewFlag>();
        var errors = new Dictionary<string, string>();
        ProductRules.Validate(product, errors);
        foreach (var (field, reason) in errors.OrderBy(error => error.Key, StringComparer.Ordinal))
            flags.Add(new(field, "error", reason, "rule"));

        var values = product.Nutrients ?? [];
        var basis = product.Basis is "g" or "ml" ? product.Basis : "g";
        if (Greater(values, "sugar", "carbs_g"))
            flags.Add(new("sugar", "error",
                $"Sugars ({Amount(values["sugar"])} g) are higher than carbohydrate ({Amount(values["carbs_g"])} g) per 100 {basis}.", "rule"));
        if (Greater(values, "saturated_fat", "fat_g"))
            flags.Add(new("saturated_fat", "error",
                $"Saturated fat ({Amount(values["saturated_fat"])} g) is higher than total fat ({Amount(values["fat_g"])} g) per 100 {basis}.", "rule"));
        if (values.TryGetValue("sodium", out var sodium) && sodium > MaxSodiumMgPer100)
            flags.Add(new("sodium", "error",
                $"Sodium of {Amount(sodium)} mg per 100 {basis} would need more than 100 g of salt. It may be grams entered as milligrams.", "rule"));
        return flags;
    }

    private static bool Greater(Dictionary<string, decimal> values, string part, string whole) =>
        values.TryGetValue(part, out var amount) && values.TryGetValue(whole, out var total) && amount > total;

    private static string Amount(decimal value) => value.ToString("0.##", CultureInfo.InvariantCulture);
}
