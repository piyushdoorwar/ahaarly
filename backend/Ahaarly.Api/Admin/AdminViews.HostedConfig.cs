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
            {ConfigField("bodyMiB", "Request body cap (MiB)", Exact((decimal)s.RequestBodyCapBytes / (1024 * 1024)), "1", "100", "1")}
            """;
        return Page("Hosted AI limits", $"""
            {HistoryNav(path, s.Version, current)}
            <section class="panel"><h2>Global controls</h2>
            <p>Version {s.Version} · {Date(s.EffectiveAt)} · {H(s.Operator)} · {H(s.Reason)}</p>
            <p>Pausing stops new requests; in-flight requests settle normally. Daily usage resets at midnight IST. Caps are not an exact external Anthropic spending guarantee.</p>
            {(s.Version == current ? $"""
                <form method="post" action="{path}"><input type="hidden" name="version" value="{s.Version}">
                {fields}{ConfigReason()}<div class="actions" data-admin-action-bar><button class="primary">Save new settings version</button></div></form>
                """ : $"""<fieldset disabled>{fields}</fieldset>""")}
            </section>
            """);
    }

    private static string ModelFields(ModelRateSnapshot? m, int i)
    {
        string F(string name, string label, decimal? value, bool required = true) =>
            ConfigField($"m{i}.{name}", label, value is { } n ? Exact(n) : "", "0", "1000", "0.000001", required && m is not null);
        return $"""
            <fieldset><legend>{(m is null ? "Add a model (optional)" : H(m.ModelId))}</legend>
            {(m is null ? $"""<label>Exact model ID<input name="m{i}.id" maxlength="100"></label>""" : $"""<input type="hidden" name="m{i}.id" value="{H(m.ModelId)}">""")}
            <label>Tier<select name="m{i}.tier"><option value="fast" {(m?.Tier != "deep" ? "selected" : "")}>Fast</option><option value="deep" {(m?.Tier == "deep" ? "selected" : "")}>Deep</option></select></label>
            {F("input", "Input", m?.InputUsdPerMillion)}
            {F("write5", "Cache write 5m", m?.CacheWrite5mUsdPerMillion)}
            {F("write1", "Cache write 1h", m?.CacheWrite1hUsdPerMillion)}
            {F("read", "Cache read", m?.CacheReadUsdPerMillion)}
            {F("output", "Output", m?.OutputUsdPerMillion)}
            <h3>Optional long-context prices</h3>
            {ConfigField($"m{i}.threshold", "Prompt threshold (tokens)", m?.PromptThresholdTokens?.ToString(CultureInfo.InvariantCulture) ?? "", "1", "10000000", "1", false)}
            {F("longInput", "Long input", m?.LongInputUsdPerMillion, false)}
            {F("longWrite5", "Long cache write 5m", m?.LongCacheWrite5mUsdPerMillion, false)}
            {F("longWrite1", "Long cache write 1h", m?.LongCacheWrite1hUsdPerMillion, false)}
            {F("longRead", "Long cache read", m?.LongCacheReadUsdPerMillion, false)}
            {F("longOutput", "Long output", m?.LongOutputUsdPerMillion, false)}
            </fieldset>
            """;
    }

    internal static IResult HostedRates(RateCardSnapshot rate, int current)
    {
        const string path = AdminHostedAiConfigEndpoints.RatesPath;
        var rows = rate.Models.Values.OrderBy(m => m.ModelId, StringComparer.Ordinal).ToArray();
        var fields = $"""
            {ConfigField("creditsPerUsd", "Credits per USD", rate.CreditsPerUsd.ToString(CultureInfo.InvariantCulture), "1", "100000", "1")}
            {ConfigField("webSearch", "Web search (USD per search)", Exact(rate.WebSearchUsd), "0", "1000", "0.000001")}
            <h3>Model prices (USD per million tokens)</h3>
            {string.Join("", rows.Select((m, i) => ModelFields(m, i)))}
            """;
        return Page("Hosted AI rate card", $"""
            {HistoryNav(path, rate.Version, current)}
            <section class="panel"><h2>Rate card</h2>
            <p>Version {rate.Version} · {Date(rate.EffectiveAt)} · {H(rate.Operator)} · {H(rate.Reason)}</p>
            <p>New requests use the new version; in-flight requests retain their original price. Add new pinned model IDs here before shipping the app. Existing models are retained.</p>
            {(rate.Version == current ? $"""
            <form method="post" action="{path}"><input type="hidden" name="version" value="{rate.Version}"><input type="hidden" name="count" value="{rows.Length}">
            {fields}{ModelFields(null, rows.Length)}{ConfigReason()}<div class="actions" data-admin-action-bar><button class="primary">Save new rate card version</button></div></form>
            """ : $"""<fieldset disabled>{fields}</fieldset>""")}
            </section>
            """);
    }

    internal static IResult HostedConfigProblem(string message, string path, int status) =>
        Page("Hosted AI settings", $"""<section class="panel">{Notice(message, "error")}<p><a href="{H(path)}">Reload current settings</a></p></section>""", status);
}
