using System.Globalization;
using Ahaarly.Api.Credits;

namespace Ahaarly.Api.Admin;

// PI-30..PI-32: Play Integrity in admin. Nothing here ever shows a token, a request hash or the key.
internal static partial class AdminViews
{
    private static string IstTime(DateTimeOffset value) =>
        value.ToOffset(CreditsUnits.IstOffset).ToString("dd MMM yyyy HH:mm 'IST'", CultureInfo.InvariantCulture);

    internal static string PlayIntegrityStateLabel(PlayIntegrityEffectiveState state) => state switch
    {
        PlayIntegrityEffectiveState.Logging => "Logging",
        PlayIntegrityEffectiveState.Off => "Off",
        _ => "Not configured",
    };

    internal static IResult PlayIntegritySettings(PlayIntegrityAdminState state, PlayIntegritySettingsSnapshot s, int current)
    {
        const string path = AdminPlayIntegrityEndpoints.Path;
        var label = PlayIntegrityStateLabel(state.Effective);
        var badge = state.Effective switch
        {
            PlayIntegrityEffectiveState.Logging => Badge("good", "check_circle", label),
            PlayIntegrityEffectiveState.Off => Badge("neutral", "block", label),
            _ => Badge("check", "schedule", label),
        };
        var missing = state.Effective == PlayIntegrityEffectiveState.NotConfigured && state.Service.Missing.Count > 0
            ? " · Missing: " + H(string.Join(", ", state.Service.Missing)) : "";
        var key = !state.Service.KeySet ? "Not set"
            : !state.Service.KeyReadable ? "Set · Key unreadable"
            : "Set · " + H(state.Service.ServiceAccountName);
        var project = state.Service.CloudProjectNumber is { } number ? $"<code>{H(number)}</code>"
            : state.Service.ProjectNumberSet ? "Set · not 1 to 20 digits" : "Not set";
        var lastError = state.LastErrorStatus is { } status && state.LastErrorAt is { } errorAt
            ? $"HTTP {status.ToString(CultureInfo.InvariantCulture)} · {Date(errorAt)}" : "—";
        var fields = $"""
            <label>Integrity mode<select name="mode"><option value="{PlayIntegrityModes.Log}" {(s.IsLogging ? "selected" : "")}>Log</option><option value="{PlayIntegrityModes.Off}" {(!s.IsLogging ? "selected" : "")}>Off</option></select></label>
            {ConfigField("perAccount", "Decodes per account per IST day", s.PerAccountDailyDecodes.ToString(CultureInfo.InvariantCulture), "0", AdminPlayIntegrityEndpoints.MaxPerAccountDecodes.ToString(CultureInfo.InvariantCulture), "1")}
            {ConfigField("service", "Decodes for the whole service per IST day", s.ServiceDailyDecodes.ToString(CultureInfo.InvariantCulture), "0", AdminPlayIntegrityEndpoints.MaxServiceDecodes.ToString(CultureInfo.InvariantCulture), "1")}
            {ConfigField("aiWaitMs", "Token wait for AI requests (ms)", s.AiWaitMs.ToString(CultureInfo.InvariantCulture), AdminPlayIntegrityEndpoints.MinWaitMs.ToString(CultureInfo.InvariantCulture), AdminPlayIntegrityEndpoints.MaxWaitMs.ToString(CultureInfo.InvariantCulture), "1")}
            {ConfigField("voucherWaitMs", "Token wait for voucher redemption (ms)", s.VoucherWaitMs.ToString(CultureInfo.InvariantCulture), AdminPlayIntegrityEndpoints.MinWaitMs.ToString(CultureInfo.InvariantCulture), AdminPlayIntegrityEndpoints.MaxWaitMs.ToString(CultureInfo.InvariantCulture), "1")}
            """;
        return Page("Hosted AI integrity", $"""
            {HostedAiTabs("integrity")}
            <section class="panel"><h2>Play Integrity</h2>
            <p>Log-only: results are recorded and never block, limit or charge a request. Only the Google Play build sends integrity tokens.</p>
            <dl class="facts">
                <div><dt>Effective state</dt><dd>{badge}{missing}</dd></div>
                <div><dt>Service account key</dt><dd>{key}</dd></div>
                <div><dt>Cloud project number</dt><dd>{project}</dd></div>
                <div><dt>Last successful decode</dt><dd>{(state.LastSuccessAt is { } success ? Date(success) : "None since the API started")}</dd></div>
                <div><dt>Last Google error</dt><dd>{lastError}</dd></div>
                {(state.PausedUntil is { } paused ? $"<div><dt>Decoding paused until</dt><dd>{Date(paused)}</dd></div>" : "")}
                <div><dt>Items dropped since the API started</dt><dd>{state.Dropped.ToString("N0", CultureInfo.InvariantCulture)}</dd></div>
                <div><dt>Decodes today (IST)</dt><dd>{state.DecodesToday.ToString("N0", CultureInfo.InvariantCulture)} of {state.ServiceBudget.ToString("N0", CultureInfo.InvariantCulture)}</dd></div>
            </dl></section>
            {HistoryNav(path, s.Version, current)}
            <section class="panel"><h2>Integrity settings</h2>
            <p>Version {s.Version} · {Date(s.EffectiveAt)} · {H(s.Operator)} · {H(s.Reason)}</p>
            <p>A change applies within five minutes. The app learns the mode and token waits from its next credits refresh.</p>
            {(s.Version == current ? $"""
                <form method="post" action="{path}"><input type="hidden" name="version" value="{s.Version}">
                <div class="form-grid">{fields}{ConfigReason()}</div><div class="actions" data-admin-action-bar><button class="primary">Save new integrity settings version</button></div></form>
                """ : $"""<fieldset disabled><div class="form-grid">{fields}</div></fieldset>""")}
            </section>
            """);
    }

    private static string PlayIntegrityUserSection(IReadOnlyList<PlayIntegrityCount> counts, IReadOnlyList<PlayIntegrityCheck> latest)
    {
        if (counts.Count == 0 && latest.Count == 0)
            return $"""<section class="panel"><h2>Integrity checks</h2>{Notice("No integrity checks in the last 30 days.", "empty")}</section>""";
        var countRows = string.Join("", counts.Select(row =>
            $"""<tr><td>{H(row.Action)}</td><td>{H(row.Outcome)}</td><td class="num">{row.Count.ToString("N0", CultureInfo.InvariantCulture)}</td></tr>"""));
        var latestRows = string.Join("", latest.Select(row => $"""
            <tr><td>{IstTime(row.ReceivedAt)}</td><td>{H(row.Action)}</td><td>{H(row.Outcome)}</td><td>{Show(row.AppRecognitionVerdict)}</td>
            <td class="wrap">{Show(row.DeviceRecognitionLabels?.Replace(",", ", ", StringComparison.Ordinal))}</td><td>{Show(row.AppLicensingVerdict)}</td>
            <td>{Show(row.DeviceActivityLevel)}</td><td class="num">{(row.AppVersionCode is { } code ? code.ToString(CultureInfo.InvariantCulture) : "—")}</td>
            <td class="num">{(row.AppWaitMs is { } wait ? wait.ToString(CultureInfo.InvariantCulture) : "—")}</td>
            <td>{(row.IsTestingResponse ? Badge("neutral", "fact_check", "Test response") : "")}</td></tr>
            """));
        return $"""
            <section class="panel"><h2>Integrity checks</h2>
            <p>Last 30 days. Log-only: these results never block, limit or charge anything.</p>
            <div class="scroll"><table class="catalog-table"><thead><tr><th>Action</th><th>Outcome</th><th class="num">Count</th></tr></thead><tbody>{countRows}</tbody></table></div>
            <h3>Latest checks</h3>
            <div class="scroll"><table class="catalog-table"><thead><tr><th>Time (IST)</th><th>Action</th><th>Outcome</th><th>App recognition</th><th>Device labels</th><th>Licensing</th><th>Activity level</th><th class="num">Version code</th><th class="num">App wait ms</th><th>Testing</th></tr></thead><tbody>{latestRows}</tbody></table></div>
            </section>
            """;
    }

    private static string PlayIntegrityOverviewSection(IReadOnlyList<PlayIntegrityDailySummary> days)
    {
        if (days.Count == 0)
            return $"""<section class="panel"><h2>Integrity checks by day</h2>{Notice("No integrity checks recorded.", "empty")}</section>""";
        static string N(int value) => value.ToString("N0", CultureInfo.InvariantCulture);
        var rows = string.Join("", days.Select(day => $"""
            <tr><th scope="row">{H(day.Day.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture))}</th><td class="num">{N(day.Captures)}</td><td class="num">{N(day.Decodes)}</td>
            <td class="num">{N(day.BudgetSkips)}</td><td class="num">{N(day.DecodeFailures)}</td><td class="num">{N(day.AccountsWithPass)}</td>
            <td class="wrap">{H(string.Join(" · ", day.Outcomes.Select(o => $"{o.Outcome} {N(o.Count)}")))}</td></tr>
            """));
        return $"""
            <section class="panel"><h2>Integrity checks by day</h2>
            <p>Play Integrity, log-only. Captures are AI requests and voucher redemptions that reached the server; decodes are Google calls.</p>
            <div class="scroll"><table class="catalog-table"><thead><tr><th>IST day</th><th class="num">Captures</th><th class="num">Decodes</th><th class="num">Budget skips</th><th class="num">Decode failures</th><th class="num">Accounts with a pass</th><th>By outcome</th></tr></thead><tbody>{rows}</tbody></table></div>
            </section>
            """;
    }
}
