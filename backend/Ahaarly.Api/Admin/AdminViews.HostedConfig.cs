using System.Globalization;
using Ahaarly.Api.Credits;

namespace Ahaarly.Api.Admin;

internal static partial class AdminViews
{
    private static string Exact(decimal value) => value.ToString("0.######", CultureInfo.InvariantCulture);
    private static string CreditsValue(long micro) => Exact((decimal)micro / CreditsUnits.MicroPerCredit);
    private static string HistoryNav(string path, int version, int current) => $"""
        <p><a href="{AdminHostedAiEndpoints.Path}">Hosted AI settings</a> · Version {version} of {current}
        {(version > 1 ? $"""<a href="{path}?version={version - 1}">Previous</a>""" : "")}
        {(version < current ? $"""<a href="{path}?version={version + 1}">Next</a> · <a href="{path}">Active version</a>""" : " · Active")}</p>
        """;
    private static string ConfigField(string name, string label, string value, string min, string max, string step, bool required = true) =>
        $"""<label>{H(label)}<input type="number" name="{H(name)}" value="{H(value)}" min="{min}" max="{max}" step="{step}" {(required ? "required" : "")}></label>""";
    private static string ConfigReason() => """<label>Reason<input name="reason" maxlength="300" required></label>""";

    // One tab bar for the Hosted AI settings pages (key, limits, rate card, integrity: PI-30, Play Billing: BL-55).
    private static string HostedAiTabs(string current)
    {
        string Current(string key) => current == key ? " aria-current=\"page\"" : "";
        return $"""
            <nav class="tabs" aria-label="Hosted AI settings sections"><a href="{AdminHostedAiEndpoints.Path}"{Current("hosted-ai")}>Key</a><a href="{AdminHostedAiConfigEndpoints.LimitsPath}"{Current("limits")}>Limits</a><a href="{AdminHostedAiConfigEndpoints.RatesPath}"{Current("rate-card")}>Rate card</a><a href="{AdminPlayIntegrityEndpoints.Path}"{Current("integrity")}>Integrity</a><a href="{AdminPlayBillingEndpoints.Path}"{Current("billing")}>Play Billing</a></nav>
            """;
    }

    internal static IResult HostedLimits(HostedAiSettingsSnapshot s, int current)
    {
        const string path = AdminHostedAiConfigEndpoints.LimitsPath;
        var fields = $"""
            <label>Hosted AI<select name="hostedAiOn"><option value="yes" {(s.HostedAiOn ? "selected" : "")}>On</option><option value="no" {(!s.HostedAiOn ? "selected" : "")}>Paused</option></select></label>
            {ConfigField("globalCap", "Global daily cap (credits, IST)", CreditsValue(s.GlobalDailyCapMicro), "0.000001", "1000000", "0.000001")}
            {ConfigField("userCap", "Per-user daily cap (credits, IST)", CreditsValue(s.PerUserDailyCapMicro), "0.000001", "1000000", "0.000001")}
            {ConfigField("minimum", "Minimum balance to start (credits)", CreditsValue(s.MinBalanceToStartMicro), "0.000001", "1000000", "0.000001")}
            {ConfigField("concurrency", "Concurrent requests per user", s.PerUserConcurrentRequests.ToString(CultureInfo.InvariantCulture), "1", "10", "1")}
            {ConfigField("outputAllowance", "Output token allowance for holds", s.OutputAllowanceTokens.ToString(CultureInfo.InvariantCulture), "1", "16000", "1")}
            {ConfigField("bodyMiB", "Request body cap (MiB)", Exact((decimal)s.RequestBodyCapBytes / (1024 * 1024)), "1", "32", "1")}
            """;
        return Page("Hosted AI limits", $"""
            {HostedAiTabs("limits")}
            {HistoryNav(path, s.Version, current)}
            <section class="panel"><h2>Global controls</h2>
            <p>Version {s.Version} · {Date(s.EffectiveAt)} · {H(s.Operator)} · {H(s.Reason)}</p>
            <p>Pausing stops new requests; in-flight requests settle normally. Daily usage resets at midnight IST. Caps are not an exact external Anthropic spending guarantee.</p>
            {(s.Version == current ? $"""
                <form method="post" action="{path}"><input type="hidden" name="version" value="{s.Version}">
                <div class="form-grid">{fields}{ConfigReason()}</div><div class="actions" data-admin-action-bar><button class="primary">Save new settings version</button></div></form>
                """ : $"""<fieldset disabled><div class="form-grid">{fields}</div></fieldset>""")}
            </section>
            """);
    }

    // Model prices are one table: a row per model, a column per price kind. Field names
    // (m{i}.id, tier, input, write5, ...) are unchanged, so the save contract is too.
    private static string PriceCell(int i, string name, string column, string model, decimal? value, bool required = false) =>
        $"""<td><input type="number" name="m{i}.{name}" value="{(value is { } n ? Exact(n) : "")}" min="0" max="1000" step="0.000001" aria-label="{H(column)} for {H(model)}" {(required ? "required" : "")}></td>""";

    private static string ModelRow(ModelRateSnapshot? m, int i)
    {
        var model = m?.ModelId ?? "new model";
        var required = m is not null;
        var idCell = m is null
            ? $"""<th scope="row"><input name="m{i}.id" maxlength="100" aria-label="Exact model ID for the new model" placeholder="New model ID"></th>"""
            : $"""<th scope="row"><input type="hidden" name="m{i}.id" value="{H(m.ModelId)}"><code>{H(m.ModelId)}</code></th>""";
        return $"""
            <tr>{idCell}
            <td><select name="m{i}.tier" aria-label="Tier for {H(model)}"><option value="fast" {(m?.Tier != "deep" ? "selected" : "")}>Fast</option><option value="deep" {(m?.Tier == "deep" ? "selected" : "")}>Deep</option></select></td>
            {PriceCell(i, "input", "Input", model, m?.InputUsdPerMillion, required)}
            {PriceCell(i, "write5", "Cache write 5m", model, m?.CacheWrite5mUsdPerMillion, required)}
            {PriceCell(i, "write1", "Cache write 1h", model, m?.CacheWrite1hUsdPerMillion, required)}
            {PriceCell(i, "read", "Cache read", model, m?.CacheReadUsdPerMillion, required)}
            {PriceCell(i, "output", "Output", model, m?.OutputUsdPerMillion, required)}
            </tr>
            """;
    }

    private static string LongRow(ModelRateSnapshot? m, int i)
    {
        var model = m?.ModelId ?? "new model";
        return $"""
            <tr><th scope="row">{(m is null ? "Model added above" : H(m.ModelId))}</th>
            <td><input type="number" name="m{i}.threshold" value="{H(m?.PromptThresholdTokens?.ToString(CultureInfo.InvariantCulture) ?? "")}" min="1" max="10000000" step="1" aria-label="Prompt threshold (tokens) for {H(model)}"></td>
            {PriceCell(i, "longInput", "Long input", model, m?.LongInputUsdPerMillion)}
            {PriceCell(i, "longWrite5", "Long cache write 5m", model, m?.LongCacheWrite5mUsdPerMillion)}
            {PriceCell(i, "longWrite1", "Long cache write 1h", model, m?.LongCacheWrite1hUsdPerMillion)}
            {PriceCell(i, "longRead", "Long cache read", model, m?.LongCacheReadUsdPerMillion)}
            {PriceCell(i, "longOutput", "Long output", model, m?.LongOutputUsdPerMillion)}
            </tr>
            """;
    }

    private static string RateTables(IReadOnlyList<ModelRateSnapshot> rows, bool editable)
    {
        var standard = string.Concat(rows.Select((m, i) => ModelRow(m, i)));
        var longPrices = string.Concat(rows.Select((m, i) => LongRow(m, i)));
        if (editable)
        {
            standard += ModelRow(null, rows.Count);
            longPrices += LongRow(null, rows.Count);
        }
        return $"""
            <h3>Model prices (USD per million tokens)</h3>
            <div class="scroll"><table class="rate-table"><thead><tr><th scope="col">Model</th><th scope="col">Tier</th><th scope="col">Input</th><th scope="col">Cache write 5m</th><th scope="col">Cache write 1h</th><th scope="col">Cache read</th><th scope="col">Output</th></tr></thead><tbody>{standard}</tbody></table></div>
            <h3>Optional long-context prices (USD per million tokens)</h3>
            <p>Used for requests whose prompt is over the threshold. Leave a row empty if the model has no long-context price.</p>
            <div class="scroll"><table class="rate-table"><thead><tr><th scope="col">Model</th><th scope="col">Prompt threshold (tokens)</th><th scope="col">Long input</th><th scope="col">Long cache write 5m</th><th scope="col">Long cache write 1h</th><th scope="col">Long cache read</th><th scope="col">Long output</th></tr></thead><tbody>{longPrices}</tbody></table></div>
            """;
    }

    internal static IResult HostedRates(RateCardSnapshot rate, int current)
    {
        const string path = AdminHostedAiConfigEndpoints.RatesPath;
        var rows = rate.Models.Values.OrderBy(m => m.ModelId, StringComparer.Ordinal).ToArray();
        var fields = $"""
            {ConfigField("creditsPerUsd", "Credits per USD", rate.CreditsPerUsd.ToString(CultureInfo.InvariantCulture), "1", "100000", "1")}
            {ConfigField("webSearch", "Web search (USD per search)", Exact(rate.WebSearchUsd), "0", "1000", "0.000001")}
            """;
        return Page("Hosted AI rate card", $"""
            {HostedAiTabs("rate-card")}
            {HistoryNav(path, rate.Version, current)}
            <section class="panel"><h2>Rate card</h2>
            <p>Version {rate.Version} · {Date(rate.EffectiveAt)} · {H(rate.Operator)} · {H(rate.Reason)}</p>
            <p>New requests use the new version; in-flight requests retain their original price. Add new pinned model IDs here before shipping the app. Existing models are retained.</p>
            {(rate.Version == current ? $"""
            <form method="post" action="{path}"><input type="hidden" name="version" value="{rate.Version}"><input type="hidden" name="count" value="{rows.Length}">
            <div class="form-grid">{fields}</div>{RateTables(rows, editable: true)}<div class="form-grid">{ConfigReason()}</div><div class="actions" data-admin-action-bar><button class="primary">Save new rate card version</button></div></form>
            """ : $"""<fieldset disabled><div class="form-grid">{fields}</div>{RateTables(rows, editable: false)}</fieldset>""")}
            </section>
            """);
    }

    internal static IResult HostedConfigProblem(string message, string path, int status) =>
        Page("Hosted AI settings", $"""<section class="panel">{Notice(message, "error")}<p><a href="{H(path)}">Reload current settings</a></p></section>""", status);
}
