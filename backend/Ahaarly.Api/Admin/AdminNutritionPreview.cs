using System.Globalization;
using System.Net;
using Ahaarly.Api.Catalog;

namespace Ahaarly.Api.Admin;

/// <summary>LI-27b: read-only, operator-only rendering of the shared calculation.</summary>
internal static class AdminNutritionPreview
{
    private static string H(string? value) => WebUtility.HtmlEncode(value ?? "");
    private static string N(double value) => value.ToString("0.###", CultureInfo.InvariantCulture);
    private static string Name(InsightLabel label, string? basis) =>
        label.Id == "contains_trans_fat" ? (basis is null ? "Trans-fat concern" : label.Label + " " + basis) : label.Label;
    private static string Pill(InsightLabel label, string? basis) =>
        $"<span class=\"nutrition-pill {(label.Kind == "warning" ? "concern" : "strength")}\">{H(Name(label, basis))}</span>";

    internal static string Compact(InsightV2Result? result, string? action)
    {
        if (action == "retire") return "<small>Retirement only — no nutrition change.</small>";
        if (result is null) return "<small>Draft preview unavailable or not applicable.</small>";
        var visible = result.Labels.OrderBy(l => l.Kind == "warning" ? 0 : 1).Take(2).ToArray();
        var more = result.Labels.Count(l => l.Kind == "warning") - visible.Count(l => l.Kind == "warning");
        var strengths = result.Labels.Count(l => l.Kind == "positive") - visible.Count(l => l.Kind == "positive");
        var incomplete = result.Checks.Any(c => c.Outcome == "not_checked");
        return $"""
            <div class="nutrition-compact"><small>Latest draft · provisional{(incomplete ? " · Some nutrition checks unavailable." : "")}</small>
            <div class="nutrition-pills">{string.Join("", visible.Select(l => Pill(l, null)))}
            {(more > 0 ? $"<span class=\"nutrition-pill concern\">+{more} more concerns</span>" : "")}
            {(strengths > 0 ? $"<small>+{strengths} more strengths</small>" : "")}</div>
            {(visible.Length == 0 ? "<small>No applicable badges from these values.</small>" : "")}</div>
            """;
    }

    internal static string Approved(ProductVersion row) =>
        Details(LabelInsightsV2.ForProduct(row), row.Product.Basis, $"Approved version {row.Version}", false);

    internal static string FromFields(Dictionary<string, string> fields, ProductVersion? current, ProductData? previousDraft = null)
    {
        var form = new AdminForm(fields);
        var product = form.Product();
        if (form.Errors.Count > 0)
            return $"""
                <p>Provisional — complete or correct the product fields before calculating labels.</p>
                <ul class="nutrition-checks">{string.Join("", form.Errors.Select(e => $"<li>{H(e.Value)}</li>"))}</ul>
                {(current is null ? "" : Approved(current))}
                """;
        return Proposal(product, current, "Unsaved preview", previousDraft: previousDraft) + (current is null ? "" :
            "<details><summary>Approved nutrition baseline</summary>" + Approved(current) + "</details>");
    }

    internal static string Proposal(ProductData product, ProductVersion? current, string title = "Draft preview", string? action = null, ProductData? previousDraft = null,
        bool noBaselineNote = true)
    {
        if (action == "retire")
            return "<p>Retirement proposal — no nutrition change. Product availability is a separate decision.</p>";
        var candidate = LabelInsightsV2.PublicationEvidence(
            LabelInsightsV2.PublicationEvidence(product, previousDraft), current?.Product);
        var result = LabelInsightsV2.Preview(candidate);
        var approved = current is null ? null : LabelInsightsV2.ForProduct(current);
        var proposedIds = result?.Labels.Select(l => l.Id).ToHashSet() ?? [];
        var approvedIds = approved?.Labels.Select(l => l.Id).ToHashSet() ?? [];
        string Delta(IEnumerable<string> ids) { var names = string.Join(", ", ids.Select(LabelInsightsV2.LabelName)); return names.Length == 0 ? "None" : H(names); }
        // WS-14f-2: the review workbench shows a New product chip in its strip instead.
        var delta = current is null ? (noBaselineNote ? "<p>No current approved version for comparison.</p>" : "") : $"""
            <p>Compared with approved version {current.Version}: visible badge changes, not proof of a nutrient change.</p>
            <p><strong>Added:</strong> {Delta(proposedIds.Except(approvedIds))}</p>
            <p><strong>Removed:</strong> {Delta(approvedIds.Except(proposedIds))}</p>
            """;
        var clearing = product.NutritionClassificationEvidence is not null && candidate.NutritionClassificationEvidence is null
            ? "<p class=\"nutrition-uncertain\">Classification evidence will be cleared on publication unless reconfirmed for the changed classification, identity or source.</p>" : "";
        return Details(result, candidate.Basis, title, true) + clearing + delta;
    }

    private static string Details(InsightV2Result? result, string? basis, string title, bool provisional)
    {
        string Group(string kind, string heading)
        {
            var items = result?.Labels.Where(l => l.Kind == kind).ToArray() ?? [];
            if (items.Length == 0) return "";
            return $"<h3>{heading}</h3><ul class=\"nutrition-checks\">" + string.Join("", items.Select(l =>
                $"<li>{Pill(l, basis)} <span>{N(l.Per100)} {H(l.Unit)} per 100 {H(basis)}; " +
                (l.Rule == "portion" && l.Serving is double serving
                    ? $"printed serving {N(serving)} {H(basis)}: {N(l.Value)} {H(l.Unit)}, limit {N(l.Limit)} {H(l.Unit)}"
                    : $"limit {N(l.Limit)} {H(l.Unit)} per 100 {H(basis)}") +
                (l.Id == "low_saturated_fat" ? "; also ≤10% energy from saturated fat" : "") +
                $". {H(l.Source)}</span></li>")) + "</ul>";
        }
        var checks = result?.Checks.Where(c => c.Outcome is "not_checked" or "not_applicable")
            .Select(c => $"<li>{H(LabelInsightsV2.LabelName(c.Id))}: {(c.Outcome == "not_checked" ? "Not checked — missing, inconsistent or unverified data" : "Not applicable")} ({H(c.Reason)}).</li>")
            .ToArray() ?? [];
        var suppressed = result?.Suppressed.Where(l => l.Id.StartsWith("low_", StringComparison.Ordinal))
            .Select(l => $"<li>{H(l.Label)}: per-100 condition met, but the serving warning takes precedence.</li>").ToArray() ?? [];
        return $"""
            <div class="nutrition-result">
            <h3>{H(title)} · {H(LabelInsightsV2.RulesetId)}</h3>
            <p>{(provisional ? "Provisional — unapproved values, not a catalog claim." : "Calculated from the approved product version.")}</p>
            {(result is null ? "<p>Nutrition checks unavailable or not applicable.</p>" : result.Labels.Count == 0 ? "<p>No applicable badges from these values. This does not mean low or safe.</p>" : "")}
            {Group("warning", "Nutrients of concern")}{Group("positive", "Nutritional strengths")}
            {(checks.Length + suppressed.Length > 0 ? $"<details><summary>Incomplete, excluded or suppressed checks ({checks.Length + suppressed.Length})</summary><ul class=\"nutrition-checks\">{string.Join("", checks.Concat(suppressed))}</ul></details>" : "")}
            <p>Experimental composition information. Dietary claims are not evaluated. Not an official FSSAI label.</p>
            </div>
            """;
    }
}
