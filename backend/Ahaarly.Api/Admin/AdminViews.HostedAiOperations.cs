using System.Text;
using Ahaarly.Api.Catalog;
using Ahaarly.Api.Credits;

namespace Ahaarly.Api.Admin;

internal static partial class AdminViews
{
    internal static IResult HostedAiUserDetail(UserAccount user, AccountCredit? credit, long effectiveDailyCapMicro)
    {
        var id = user.Id;
        var status = user.DisabledAt is { } disabled ? Badge("bad", "block", "Suspended " + Date(disabled))
            : user.WaitlistedAt is not null ? Badge("neutral", "schedule", "Waitlisted")
            : Badge("good", "check_circle", "Active");
        var accountCredit = credit ?? new AccountCredit { UserId = id };
        var capValue = accountCredit.DailyCapOverrideMicro is { } overrideMicro
            ? CreditsUnits.FormatTwoDecimals(overrideMicro) : "";

        return HostedAiUserPage(user, "overview", $"""
            <section class="panel"><h2>Account</h2>
            <dl class="facts">
                <div><dt>Account ID</dt><dd><code>{id}</code></dd></div>
                <div><dt>Status</dt><dd>{status}</dd></div>
                <div><dt>Joined</dt><dd>{Date(user.CreatedAt)}</dd></div>
                <div><dt>Last active</dt><dd>{Date(user.LastSeenAt)}</dd></div>
                <div><dt>Balance</dt><dd>{CreditsUnits.FormatTwoDecimals(accountCredit.BalanceMicro)} credits</dd></div>
                <div><dt>Debt</dt><dd>{CreditsUnits.FormatTwoDecimals(accountCredit.DebtMicro)} credits</dd></div>
                <div><dt>Daily cap</dt><dd>{(accountCredit.DailyCapOverrideMicro is null ? "Default" : capValue)} · effective {CreditsUnits.FormatTwoDecimals(effectiveDailyCapMicro)} credits</dd></div>
                <div><dt>Cap hits</dt><dd>{accountCredit.DailyCapHits:N0} · last {(accountCredit.LastCapHitAt is { } hit ? Date(hit) : "never")}</dd></div>
                <div><dt>AI access</dt><dd>{(accountCredit.AiBlocked ? Badge("bad", "block", "Blocked") : Badge("good", "check_circle", "Allowed"))}</dd></div>
            </dl></section>
            <div class="settings-split"><section class="panel"><h2>Manual credit adjustment</h2>
            <p>Positive amounts create a new expiring lot. Negative amounts debit available lots. Each adjustment requires a reason.</p>
            <form method="post" action="/admin/users/{Uri.EscapeDataString(id.ToString("D"))}/adjust">
                <input type="hidden" name="requestId" value="{Guid.CreateVersion7()}">
                <label>Credits (positive grant, negative debit)<input name="credits" inputmode="decimal" required></label>
                <label>Grant validity in days<input name="validityDays" type="number" min="1" max="3650" value="30"></label>
                <label>Reason<input name="reason" maxlength="300" required></label>
                <div class="actions" data-admin-action-bar><button class="primary">Apply adjustment</button></div>
            </form></section>
            <section class="panel"><h2>AI access and daily cap</h2>
            <form method="post" action="/admin/users/{Uri.EscapeDataString(id.ToString("D"))}/access">
                <label>Hosted AI access<select name="aiBlocked"><option value="no" {(!accountCredit.AiBlocked ? "selected" : "")}>Allowed</option><option value="yes" {(accountCredit.AiBlocked ? "selected" : "")}>Blocked</option></select></label>
                <label>Daily cap override in credits<input name="dailyCap" inputmode="decimal" value="{H(capValue)}" placeholder="Use global default"></label>
                <p>Current override reason: {Show(accountCredit.OverrideReason)}</p>
                <label>Reason for this change<input name="reason" maxlength="300" required></label>
                <div class="actions" data-admin-action-bar><button class="primary">Save access and cap</button></div>
            </form></section></div>
            """);
    }

    internal static IResult HostedAiUserCredits(
        UserAccount user,
        TablePage<CreditLot> lots,
        TablePage<CreditLedgerEntry> ledger,
        TablePage<VoucherRedemption> vouchers,
        TablePage<AdminAdjustment> adjustments,
        IReadOnlyList<PlayPurchaseAdminRow> purchases,
        int purchasePage,
        int pageSize)
    {
        var lotRows = string.Join("", lots.Rows.Select(lot => $"""
            <tr><td>{Date(lot.GrantedAt)}</td><td>{H(lot.Source)}</td><td class="num">{CreditsUnits.FormatTwoDecimals(lot.InitialMicro)}</td>
            <td class="num">{CreditsUnits.FormatTwoDecimals(lot.RemainingMicro)}</td><td>{Date(lot.ExpiresAt)}</td></tr>
            """));
        var ledgerRows = string.Join("", ledger.Rows.Select(row => $"""
            <tr><td>{Date(row.CreatedAt)}</td><td>{H(row.Kind)}</td><td class="num">{CreditsUnits.FormatTwoDecimals(row.AmountMicro)}</td>
            <td>{Show(row.Direction)}</td><td class="wrap">{H(row.Reason ?? row.SourceId ?? "—")}</td></tr>
            """));
        var voucherRows = string.Join("", vouchers.Rows.Select(row => $"""
            <tr><td>{Date(row.RedeemedAt)}</td><td>{row.VoucherId}</td><td class="num">{CreditsUnits.FormatTwoDecimals(row.CreditsMicro)}</td><td>{row.LotId}</td></tr>
            """));
        var adjustmentRows = string.Join("", adjustments.Rows.Select(row => $"""
            <tr><td>{Date(row.CreatedAt)}</td><td class="num">{CreditsUnits.FormatTwoDecimals(row.SignedAmountMicro)}</td>
            <td class="num">{row.ValidityDays?.ToString() ?? "—"}</td><td>{H(row.Operator)}</td><td class="wrap">{H(row.Reason)}</td></tr>
            """));
        return HostedAiUserPage(user, "credits", $"""
            {UserTable(user.Id, "credits", "Credit lots", "<th>Granted</th><th>Source</th><th class=\"num\">Initial</th><th class=\"num\">Remaining</th><th>Expires</th>", lotRows, "No credit lots.", lots)}
            {UserTable(user.Id, "credits", "Credit ledger", "<th>Time</th><th>Kind</th><th class=\"num\">Amount</th><th>Direction</th><th>Reason / source</th>", ledgerRows, "No ledger entries.", ledger)}
            {UserTable(user.Id, "credits", "Voucher redemptions", "<th>Redeemed</th><th>Voucher reference</th><th class=\"num\">Credits</th><th>Lot</th>", voucherRows, "No vouchers redeemed.", vouchers)}
            {PlayPurchasesUserSection(purchases, purchasePage, pageSize, user.Id)}
            {UserTable(user.Id, "credits", "Manual adjustments", "<th>Time</th><th class=\"num\">Credits</th><th class=\"num\">Validity days</th><th>Operator</th><th>Reason</th>", adjustmentRows, "No manual adjustments.", adjustments)}
            """);
    }

    internal static IResult HostedAiUserUsage(
        UserAccount user,
        TablePage<HostedAiRequest> requests,
        TablePage<HostedAiUserDay> days,
        TablePage<AccountLookupCount> lookups)
    {
        var requestRows = string.Join("", requests.Rows.Select(row => $"""
            <tr><td>{Date(row.StartedAt)}</td><td>{H(row.Purpose)}</td><td>{H(row.Model)}</td><td>{H(row.Status)}</td>
            <td class="num">{row.InputTokens + row.CacheWrite5mTokens + row.CacheWrite1hTokens + row.CacheReadTokens:N0}</td>
            <td class="num">{row.OutputTokens:N0}</td><td class="num">{CreditsUnits.FormatTwoDecimals(row.ChargedMicro)}</td></tr>
            """));
        var lookupRows = string.Join("", lookups.Rows.Select(row =>
            $"""<tr><td>{H(row.Day.ToString("yyyy-MM-dd"))}</td><td class="num">{row.Count:N0}</td></tr>"""));
        var dayRows = string.Join("", days.Rows.Select(day =>
            $"""<tr><th scope="row">{H(day.Day.ToString("yyyy-MM-dd", System.Globalization.CultureInfo.InvariantCulture))}</th><td class="num">{day.Requests:N0}</td><td class="num">{day.Completed:N0}</td><td class="num">{CreditsUnits.FormatTwoDecimals(day.ChargedMicro)}</td></tr>"""));
        return HostedAiUserPage(user, "usage", $"""
            {UserTable(user.Id, "usage", "AI requests by day", "<th>UTC day</th><th class=\"num\">Requests</th><th class=\"num\">Completed</th><th class=\"num\">Credits charged</th>", dayRows, "No AI requests in the last 90 days.", days)}
            {UserTable(user.Id, "usage", "Recent AI requests", "<th>Time</th><th>Purpose</th><th>Model</th><th>Status</th><th class=\"num\">Input tokens</th><th class=\"num\">Output tokens</th><th class=\"num\">Credits</th>", requestRows, "No AI requests in the last 90 days.", requests)}
            {UserTable(user.Id, "usage", "Barcode lookups by day", "<th>IST day</th><th class=\"num\">Count</th>", lookupRows, "No recorded barcode lookups.", lookups)}
            """);
    }

    internal static IResult HostedAiUserIntegrity(UserAccount user, IReadOnlyList<PlayIntegrityCount> counts,
        IReadOnlyList<PlayIntegrityCheck> latest) =>
        HostedAiUserPage(user, "integrity", PlayIntegrityUserSection(counts, latest));

    private static IResult HostedAiUserPage(UserAccount user, string tab, string content)
    {
        string Tab(string key, string label) =>
            $"""<a href="/admin/users/{user.Id:D}?tab={key}"{(tab == key ? " aria-current=\"page\"" : "")}>{label}</a>""";

        return Page("Hosted AI user", $"""
            <div class="heading"><h2>{H(user.Email)}</h2><a class="button" href="/admin/users">Back to users</a></div>
            <nav class="tabs" aria-label="Account sections">{Tab("overview", "Overview")}{Tab("credits", "Credits")}{Tab("usage", "AI usage")}{Tab("integrity", "Integrity")}</nav>
            {content}
            """);
    }

    private static string UserTable<T>(Guid userId, string tab, string heading, string headers, string rows,
        string empty, TablePage<T> page) =>
        $"""
        <section class="panel" id="{page.Key}"><h2>{H(heading)}</h2>
        {(rows.Length == 0 ? Notice(empty, "empty") : $"""<div class="scroll"><table class="catalog-table"><thead><tr>{headers}</tr></thead><tbody>{rows}</tbody></table></div>""")}
        {UserTablePager(userId, tab, page.Key, page.Number, page.HasNext)}
        </section>
        """;

    private static string UserTablePager(Guid userId, string tab, string key, int page, bool next)
    {
        if (page == 1 && !next) return "";

        string Link(int number, string label) =>
            $"""<a class="button" href="{H($"/admin/users/{userId:D}?tab={tab}&{key}={number}#{key}")}">{label}</a>""";

        return $"""<nav class="actions" aria-label="Pages">{(page > 1 ? Link(page - 1, "Previous") : "")}<span>Page {page}</span>{(next ? Link(page + 1, "Next") : "")}</nav>""";
    }

    internal static IResult HostedAiOverview(
        IReadOnlyList<HostedAiDailySummary> days,
        IReadOnlyList<HostedAiPauseDailyReason> pauses,
        IReadOnlyList<PlayIntegrityDailySummary>? integrity = null,
        IReadOnlyList<PlayBillingDailySummary>? billing = null)
    {
        var pauseRows = string.Join("", pauses.Select(row =>
            $"""<tr><td>{H(row.Day.ToString("yyyy-MM-dd"))}</td><td class="wrap">{H(row.Reason)}</td><td class="num">{row.Count:N0}</td></tr>"""));
        var pauseTable = pauses.Count == 0 ? Notice("No paused or rejected requests recorded.", "empty") : $"""
            <div class="scroll"><table class="catalog-table"><thead><tr>
            <th>IST day</th><th>Reason</th><th class="num">Requests paused</th></tr></thead><tbody>{pauseRows}</tbody></table></div>
            """;
        return Page("Hosted AI overview", $"""
            <p>Daily totals use the previous 90 days. Anthropic cost is calculated from the rate card active when each request began; request and credit totals are metadata only.</p>
            {(days.Count == 0 ? Notice("No hosted AI activity recorded.", "empty") : $"""
            <div class="scroll"><table class="catalog-table">
            <thead><tr><th>IST day</th><th class="num">Credits granted</th><th class="num">Credits used</th><th class="num">Expired</th><th class="num">Clawed back</th>
            <th class="num">Anthropic list cost (USD)</th><th class="num">Requests</th><th class="num">Errors</th><th class="num">Active users</th></tr></thead><tbody>
            {string.Join("", days.Select(day => $"""
                <tr><th scope="row">{H(day.Day.ToString("yyyy-MM-dd"))}</th>
                <td class="num">{CreditsUnits.FormatTwoDecimals(day.GrantedMicro)}</td><td class="num">{CreditsUnits.FormatTwoDecimals(day.UsedMicro)}</td>
                <td class="num">{CreditsUnits.FormatTwoDecimals(day.ExpiredMicro)}</td><td class="num">{CreditsUnits.FormatTwoDecimals(day.ClawedBackMicro)}</td>
                <td class="num">${day.AnthropicCostUsd:N4}</td><td class="num">{day.Requests:N0}</td><td class="num">{day.Errors:N0}</td><td class="num">{day.ActiveUsers:N0}</td></tr>
                """))}
            </tbody></table></div>
            """)}
            <section class="panel"><h2>Pause reasons by day</h2>{pauseTable}</section>
            {PlayBillingOverviewSection(billing ?? [])}
            {PlayIntegrityOverviewSection(integrity ?? [])}
            """);
    }
}

internal sealed record HostedAiDailySummary(
    DateOnly Day,
    long GrantedMicro,
    long UsedMicro,
    long ExpiredMicro,
    long ClawedBackMicro,
    decimal AnthropicCostUsd,
    int Requests,
    int Errors,
    int ActiveUsers);

/// <summary>HA-63a: one page of a user detail table; <see cref="Key"/> is its query value and anchor.</summary>
internal sealed record TablePage<T>(IReadOnlyList<T> Rows, string Key, int Number, bool HasNext)
{
    internal static TablePage<T> From(T[] rows, string key, int number, int size) =>
        new(rows.Take(size).ToArray(), key, number, rows.Length > size);
}

internal sealed record HostedAiUserDay(DateOnly Day, int Requests, int Completed, long ChargedMicro);

internal sealed record HostedAiPauseDailyReason(DateOnly Day, string Reason, long Count);
