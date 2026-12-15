using Ahaarly.Api.Catalog;

namespace Ahaarly.Api.Admin;

internal static partial class AdminViews
{
    // AV-10: the server's own checks, shown on every pending draft with no key needed.
    private static string RuleChecks(ProductData product, string action)
    {
        if (action == "retire")
            return "";
        var flags = AdminReviewRules.Check(product);
        var body = flags.Count == 0
            ? """<p class="review-flags-empty">No problems found by the server's rule checks.</p>"""
            : $"""<ul class="review-flags">{string.Join("", flags.Select(FlagItem))}</ul>""";
        return $"""<section class="comparison-section" data-rule-checks><h3>Rule checks</h3>{body}</section>""";
    }

    private static string FlagItem(ReviewFlag flag)
    {
        var (tone, icon) = flag.Severity switch
        {
            "error" => ("bad", "error"),
            "warning" => ("check", "warning"),
            _ => ("neutral", "info"),
        };
        var source = flag.Source == "rule" ? "Rule" : "Claude";
        return $"""<li data-flag-source="{H(flag.Source)}" data-flag-field="{H(flag.Field)}">{Badge(tone, icon, source)} <strong>{H(FieldName(flag.Field))}</strong> <span>{H(flag.Reason)}</span></li>""";
    }

    private static string FieldName(string key) =>
        ProductFields.FirstOrDefault(field => field.Key == key).Name
        ?? ProductRules.Nutrients.FirstOrDefault(nutrient => nutrient.Key == key)?.Label
        ?? (key == "product" ? "Product" : key);
}
