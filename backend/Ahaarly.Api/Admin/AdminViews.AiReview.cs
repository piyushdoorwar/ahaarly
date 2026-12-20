using System.Globalization;
using Ahaarly.Api.Catalog;

namespace Ahaarly.Api.Admin;

/// <summary>AV-06, AV-17: what the review page needs to show the AI check of each draft.</summary>
internal sealed record AiReviewContext(bool HasKey, string? KeyProblem, int Remaining,
    IReadOnlyDictionary<Guid, AdminAiCheck> Checks, bool HasStale);

/// <summary>AV-06: the small state shown per product group in the queue.</summary>
internal sealed record AiQueueState(string State, int Flags = 0, int Suggestions = 0)
{
    internal bool Unchecked => State is "none" or "stale";
}

internal static partial class AdminViews
{
    // AV-10: the server's own checks, shown on every pending draft with no key needed.
    private static string RuleChecks(ProductData product, string action)
    {
        if (action == "retire")
            return "";
        var flags = AdminReviewRules.Check(product);
        // WS-14f-5: one line when clean, the list when not.
        if (flags.Count == 0)
            return """<section class="comparison-section review-rules-clean" data-rule-checks><h3>Rule checks</h3><p class="review-flags-empty">No problems found</p></section>""";
        return $"""<section class="comparison-section" data-rule-checks><h3>Rule checks</h3><ul class="review-flags">{string.Join("", flags.Select(FlagItem))}</ul></section>""";
    }

    private static string FlagItem(ReviewFlag flag)
    {
        var (tone, icon) = flag.Severity switch
        {
            "error" => ("bad", "report"),
            "warning" => ("check", "report"),
            _ => ("neutral", "fact_check"),
        };
        var source = flag.Source == "rule" ? "Rule" : "Claude";
        return $"""<li data-flag-source="{H(flag.Source)}" data-flag-field="{H(flag.Field)}">{Badge(tone, icon, source)} <strong>{H(FieldName(flag.Field))}</strong> <span>{H(flag.Reason)}</span></li>""";
    }

    // AV-06, AV-09, AV-12, AV-17, AV-20: the check button and the latest result for one draft
    // revision. Everything that came from Claude or a web page is HTML-escaped data.
    private static string AiCheckSection(string barcode, CatalogDraft draft, AiReviewContext? ai, ReviewQueueContext queue)
    {
        if (ai is null || draft.Action == "retire")
            return "";
        var check = ai.Checks.GetValueOrDefault(draft.Id);
        var stale = check is null && ai.HasStale
            ? Notice("An earlier AI check read a previous version of this draft. It is stale and cannot be applied. Run the check again.", "info", "schedule")
            : "";
        var result = check is null ? "" : check.Outcome == "ok" && AiCheckResult.Read(check.Result) is { } found
            ? AiResult(found, check, queue.Link($"/admin/review/{barcode}/apply/{check.Id}"),
                ProductRules.Read(draft.Document).SourceUrl)
            : check.Outcome == "pending" ? Notice("The last check has no confirmed result. Reload before explicitly starting another check; it may already have used your key.", "info", "schedule")
            : Notice("The last check failed: " + (check.Failure ?? "unknown reason."), "error");
        var meta = check is null ? "" : check.Outcome == "pending" ? $"""<p class="ai-check-meta" data-ai-check-meta>{H(check.Model)} · Usage unconfirmed · {Date(check.CheckedAt)}</p>""" : $"""<p class="ai-check-meta" data-ai-check-meta>{H(check.Model)} · {check.InputTokens.ToString("N0", CultureInfo.InvariantCulture)} input and {check.OutputTokens.ToString("N0", CultureInfo.InvariantCulture)} output tokens · {check.Searches} web search(es) · {(check.CostEstimate is { } cost ? "about US$" + cost.ToString("0.####", CultureInfo.InvariantCulture) : "no price configured for this model")} · {Date(check.CheckedAt)}</p>""";
        var button = ai.KeyProblem is { } problem
            ? $"""<p class="ai-check-key">{H(problem)} <a href="{AdminAiEndpoints.SettingsPath}">AI check settings</a></p><button type="button" disabled>Check with AI</button>"""
            : $"""<button class="{(check is null ? "primary" : "")}" {(ai.Remaining <= 0 ? "disabled" : "")}>{(check is null ? "Check with AI" : "Check again")}</button><span class="ai-check-left">{ai.Remaining} {(ai.Remaining == 1 ? "check" : "checks")} left today</span>""";
        // WS-14f-5: the one-line result above the detail.
        var summary = check is { Outcome: "ok" } && AiCheckResult.Read(check.Result) is { } counted
            ? $"""<p class="ai-check-summary" data-ai-check-summary>{counted.Flags.Length} {(counted.Flags.Length == 1 ? "flag" : "flags")} · {counted.Suggestions.Length} {(counted.Suggestions.Length == 1 ? "suggestion" : "suggestions")}</p>"""
            : "";
        return $"""
            <section class="comparison-section ai-check" id="ai-check-{draft.Id}" data-ai-check>
                <h3>Check with AI</h3>
                <form class="actions" data-ai-check-form method="post" action="{H(queue.Link($"/admin/review/{barcode}/check/{draft.Id}"))}"><input type="hidden" name="requestId" value="{Guid.CreateVersion7():D}">{button}</form>
                {stale}{summary}{meta}{result}
            </section>
            """;
    }

    private static string AiResult(AiCheckResult result, AdminAiCheck check, string applyAction, string? currentLink = null)
    {
        var (tone, icon, label) = result.Identity.SameProduct switch
        {
            "yes" => ("good", "check_circle", "Same product"),
            "no" => ("bad", "report", "Different product"),
            _ => ("check", "report", "Not sure it is the same product"),
        };
        var identity = $"""<p data-ai-identity="{H(result.Identity.SameProduct)}">{Badge(tone, icon, label)} <span>{H(result.Identity.Reason)}</span></p>""";
        var flags = result.Flags.Length == 0 ? """<p class="review-flags-empty">Claude raised no flags.</p>""" :
            $"""<ul class="review-flags">{string.Join("", result.Flags.Select(flag => FlagItem(new ReviewFlag(flag.Field, flag.Severity, flag.Reason, "claude"))))}</ul>""";
        var linkDoubtful = result.Reference is { } proposed && AdminAiEndpoints.NeedsIdentityTick(result, proposed);
        var doubtful = linkDoubtful || result.Suggestions.Any(suggestion => AdminAiEndpoints.NeedsIdentityTick(result, suggestion));
        var tick = doubtful
            ? """<label class="ai-same-product"><input type="checkbox" name="sameProduct" value="yes" data-ai-same-product> Same product, checked by me</label>"""
            : "";
        var applied = check.AppliedAt is { } when
            ? $"""<p class="ai-check-meta" data-ai-applied>{check.Applied} {(check.Applied == 1 ? "item was" : "items were")} applied from this check on {Date(when)}.</p>"""
            : "";
        var table = result.Suggestions.Length == 0 ? "<p>No values from cited pages.</p>" : $"""
            <div class="scroll"><table class="ai-suggestions"><thead><tr><th scope="col">Apply</th><th scope="col">Field</th><th scope="col">Draft</th><th scope="col">Page shows</th><th scope="col">Cited page</th></tr></thead>
            <tbody>{string.Join("", result.Suggestions.Select((suggestion, index) => AiSuggestionRow(suggestion, index, AdminAiEndpoints.NeedsIdentityTick(result, suggestion))))}</tbody></table></div>
            """;
        var link = result.Reference is { } reference ? AiSourceLinkRow(reference, currentLink, linkDoubtful) : "";
        var suggestions = result.Suggestions.Length == 0 && result.Reference is null ? table : $"""
            <form method="post" action="{H(applyAction)}" data-ai-apply>
            {table}{link}
            <div class="actions">{tick}<button type="submit">Apply selected</button><span class="ai-check-left">Creates a new draft revision. It never approves.</span></div>
            </form>{applied}
            """;
        var dropped = result.Dropped == 0 ? "" :
            $"""<p class="ai-check-dropped">{result.Dropped} item(s) from Claude were dropped because they had no searched page, no quote, an unknown field or a value out of range.</p>""";
        return identity + flags + suggestions + dropped;
    }

    // AV-23: Save as source link, off by default, beside the draft's current link; it replaces
    // that link when applied, and it is greyed like a doubtful value until the operator's tick.
    private static string AiSourceLinkRow(AiReference reference, string? currentLink, bool doubtful)
    {
        var barcode = reference.BarcodeOnPage switch
        {
            "same" => "Page shows the same barcode.",
            "different" => "Page shows a different barcode.",
            _ => "Page does not show the barcode.",
        };
        var current = currentLink is { Length: > 0 }
            ? $"""Current link: <a href="{H(currentLink)}" target="_blank" rel="noopener noreferrer">{H(Host(currentLink))}</a>. Applying replaces it."""
            : "This draft has no source link.";
        return $"""
            <div class="ai-source-link{(doubtful ? " ai-doubtful" : "")}" data-ai-source-link{(doubtful ? " data-ai-doubtful" : "")}>
            <label><input type="checkbox" name="sourceLink" value="yes"{(doubtful ? " disabled" : "")}> Save as source link</label>
            <a href="{H(reference.Url)}" target="_blank" rel="noopener noreferrer">{H(Host(reference.Url))}</a>
            <small>{H(barcode)} {current} The product's source stays as it is.</small>{(doubtful ? "<small>This page may show a different product. Tick Same product, checked by me, to select it.</small>" : "")}
            </div>
            """;
    }

    private static string AiSuggestionRow(AiSuggestion suggestion, int index, bool doubtful)
    {
        var unit = ProductRules.Nutrients.FirstOrDefault(nutrient => nutrient.Key == suggestion.Field)?.Symbol ?? "";
        var kind = suggestion.Kind == "fill" ? Badge("neutral", "add", "Missing in draft") : Badge("check", "fact_check", "Differs");
        var barcode = suggestion.BarcodeOnPage switch
        {
            "same" => "Page shows the same barcode.",
            "different" => "Page shows a different barcode.",
            _ => "Page does not show the barcode.",
        };
        var basis = suggestion.Conversion ?? suggestion.Basis.Replace("per_100", "per 100 ", StringComparison.Ordinal);
        return $"""
            <tr data-ai-suggestion="{H(suggestion.Field)}"{(doubtful ? " class=\"ai-doubtful\" data-ai-doubtful" : "")}><td><input type="checkbox" name="apply" value="{index}" aria-label="Apply {H(FieldName(suggestion.Field))}"{(doubtful ? " disabled" : "")}></td><th scope="row">{H(FieldName(suggestion.Field))}</th>
            <td>{(suggestion.Current is { } current ? H(AdminAiReview.Number(current) + " " + unit) : "Missing")}</td>
            <td><strong>{H(AdminAiReview.Number(suggestion.Value) + " " + unit)}</strong> {kind}<small>{H(basis)}</small></td>
            <td><a href="{H(suggestion.Url)}" target="_blank" rel="noopener noreferrer">{H(Host(suggestion.Url))}</a><q>{H(suggestion.Quote)}</q><small>{H(barcode)}</small>{(doubtful ? "<small>This page may show a different product. Tick Same product, checked by me, to select it.</small>" : "")}</td></tr>
            """;
    }

    // AV-16: values in this version that came from a cited page, not the main source.
    private static string FieldSourceList(ProductData product) => product.FieldSources is not { Count: > 0 } sources ? "" : $"""
        <section class="comparison-section" data-field-sources><h3>Values from cited pages</h3><ul class="review-flags">{string.Join("", sources.Select(pair =>
            $"""<li data-field-source="{H(pair.Key)}"><strong>{H(FieldName(pair.Key))}</strong> <a href="{H(pair.Value.Url)}" target="_blank" rel="noopener noreferrer">{H(Host(pair.Value.Url))}</a> <span>applied {H(pair.Value.AppliedOn)}</span></li>"""))}</ul></section>
        """;

    private static string Host(string url) => Uri.TryCreate(url, UriKind.Absolute, out var uri) ? uri.Host : url;

    private static string AiQueueCell(AiQueueState? state) => state?.State switch
    {
        null => "",
        "checked" => Badge("good", "fact_check", $"Checked: {state.Flags} flag(s), {state.Suggestions} suggestion(s)"),
        "stale" => Badge("check", "schedule", "Stale check"),
        "failed" => Badge("bad", "report", "Check failed"),
        "uncertain" => Badge("check", "schedule", "Check outcome uncertain"),
        _ => Badge("neutral", "schedule", "Not checked"),
    };

    internal static IResult AiCheckProblem(string message, int status, string? back = null, bool settingsLink = false) => Page("AI check",
        Notice(message, "error") + (settingsLink ? $"""<p><a class="button" href="{AdminAiEndpoints.SettingsPath}">AI check settings</a></p>""" : "") +
        (back is null ? "" : $"""<p><a class="back" href="{H(back)}">Back to the draft</a></p>"""), status);

    internal static IResult AiNotConfigured() => Page("AI check settings",
        Notice(AdminAiSettings.NotConfigured, "info", "fact_check"), 503);

    // AV-02: only whether a key is set, when, and when it was last used. Never the key.
    internal static IResult AiSettings(AdminAiKey? row, IReadOnlyList<AiModel>? models,
        string? error = null, int status = 200)
    {
        var state = row is null
            ? "<p>No key saved. Checks with AI are off for your account until you save one.</p>"
            : $"""
                <dl class="facts"><div><dt>API key</dt><dd>{Badge("good", "check_circle", "Set")}</dd></div>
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
            <div class="settings-split">
            <div>{state}{modelForm}</div>
            <div><form method="post" action="/admin/settings/ai" autocomplete="off"><input type="hidden" name="intent" value="save">
                <label>{(row is null ? "API key" : "Replace API key")}<input name="apiKey" type="password" autocomplete="off" spellcheck="false" required maxlength="500"></label>
                <div class="actions"><button class="primary">{(row is null ? "Save key" : "Replace key")}</button></div></form>
            {remove}</div>
            </div>
            </section>
            """, status);
    }

    private static string FieldName(string key) =>
        ProductFields.FirstOrDefault(field => field.Key == key).Name
        ?? ProductRules.Nutrients.FirstOrDefault(nutrient => nutrient.Key == key)?.Label
        ?? (key == "product" ? "Product" : key);
}
