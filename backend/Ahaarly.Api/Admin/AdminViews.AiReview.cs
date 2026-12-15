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

    internal static IResult AiNotConfigured() => Page("AI check settings",
        Notice(AdminAiSettings.NotConfigured, "info", "info"), 503);

    // AV-02: only whether a key is set, when, and when it was last used. Never the key.
    internal static IResult AiSettings(AdminAiKey? row, IReadOnlyList<AiModel>? models,
        string? error = null, int status = 200)
    {
        var state = row is null
            ? "<p>No key saved. Checks with AI are off for your account until you save one.</p>"
            : $"""
                <dl class="facts"><div><dt>API key</dt><dd>{Badge("good", "key", "Set")}</dd></div>
                <div><dt>Set</dt><dd>{Date(row.SetAt)}</dd></div>
                <div><dt>Last used</dt><dd>{(row.LastUsedAt is { } used ? Date(used) : "Not used yet")}</dd></div>
                <div><dt>Model</dt><dd>{Show(row.Model)}{(row.Model is not null && !row.ModelWebSearch ? " (no web search, checks are refused)" : "")}</dd></div></dl>
                """;
        var modelForm = row is null ? "" : models is null
            ? """<p class="notice">The model list could not be loaded right now.</p>"""
            : $"""
                <form class="actions" method="post" action="/admin/settings/ai"><input type="hidden" name="intent" value="model">
                <label>Model<select name="model">{string.Join("", models.Select(model =>
                    $"""<option value="{H(model.Id)}" {(model.Id == row.Model ? "selected" : "")}>{H(model.DisplayName)}{(model.WebSearch ? "" : " (no web search)")}</option>"""))}</select></label>
                <button>Save model</button></form>
                """;
        var remove = row is null ? "" : """
            <form class="actions" method="post" action="/admin/settings/ai"><input type="hidden" name="intent" value="remove">
            <button class="danger">Remove my key</button></form>
            """;
        return Page("AI check settings", $"""
            {(error is null ? "" : Notice(error, "error"))}
            <section class="panel"><h2>Your Anthropic API key</h2>
            <p>Checks with AI use your own key. Only product fields of the draft are sent to Anthropic.</p>
            {state}
            <form method="post" action="/admin/settings/ai" autocomplete="off"><input type="hidden" name="intent" value="save">
                <label>{(row is null ? "API key" : "Replace API key")}<input name="apiKey" type="password" autocomplete="off" spellcheck="false" required maxlength="500"></label>
                <div class="actions"><button class="primary">{(row is null ? "Save key" : "Replace key")}</button></div></form>
            {modelForm}{remove}
            </section>
            """, status);
    }

    private static string FieldName(string key) =>
        ProductFields.FirstOrDefault(field => field.Key == key).Name
        ?? ProductRules.Nutrients.FirstOrDefault(nutrient => nutrient.Key == key)?.Label
        ?? (key == "product" ? "Product" : key);
}
