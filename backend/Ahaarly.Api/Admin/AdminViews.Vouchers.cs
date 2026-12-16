using Ahaarly.Api.Credits;

namespace Ahaarly.Api.Admin;

internal static partial class AdminViews
{
    // HA-61: one panel with three tabs; only the selected tab's content is rendered.
    internal static IResult Vouchers(CreditVoucher[] rows, int page, DateTimeOffset now, bool configured,
        IReadOnlyList<VoucherPrefixFailureStat> failures, string tab = "create")
    {
        tab = tab is "issued" or "failures" ? tab : "create";
        var create = configured ? """
            <form method="post" action="/admin/vouchers" class="voucher-form">
            <div class="form-grid">
            <label>Credits<input type="number" name="credits" min="1" max="1000" step="1" required></label>
            <label>Validity after redemption<select name="validityDays"><option value="30">30 days</option><option value="60">60 days</option></select></label>
            <label>Redeem by (IST)<input type="date" name="redeemBy"><small>Leave blank for 90 days from creation.</small></label>
            <label>Maximum redemptions<input type="number" name="maxRedemptions" min="1" max="10000" step="1" value="1" required></label>
            <label class="wide">Private note<textarea name="note" maxlength="500" rows="2"></textarea></label>
            </div>
            <div class="actions" data-admin-action-bar><button class="primary">Create voucher</button></div></form>
            """ : Notice("Voucher creation is unavailable until the server voucher secret is configured.", "info");
        string Current(string key) => tab == key ? " aria-current=\"page\"" : "";
        string TabLink(string key, string label) =>
            $"""<a href="{AdminVoucherEndpoints.Path}?tab={key}"{Current(key)}>{label}</a>""";
        var items = rows.Take(50).Select(v =>
        {
            var state = v.RevokedAt is not null ? "Revoked" : v.RedemptionCount >= v.MaxRedemptions
                ? "Fully redeemed" : v.RedeemBy < now ? "Expired" : "Active";
            var revoke = v.RevokedAt is null && v.RedemptionCount < v.MaxRedemptions ? $"""
                <form method="post" action="/admin/vouchers/{v.Id}/revoke">
                <label>Revocation reason<input name="reason" maxlength="500" required></label>
                <div class="actions" data-admin-action-bar><button>Revoke</button></div></form>
                """ : "";
            return $"""
                <tr><td><code>Ending {H(v.CodeLast4)}</code><br>{Show(v.Note)}</td>
                <td>{v.Credits}</td><td>{v.ValidityDays} days</td><td>{Date(v.RedeemBy)}</td><td>{H(state)}</td>
                <td>{v.RedemptionCount} / {v.MaxRedemptions}</td><td>{(state == "Active" ? v.MaxRedemptions - v.RedemptionCount : 0)}</td>
                <td>{revoke}</td></tr>
                """;
        });
        var failureRows = failures.Select(f => $"""
            <tr><td>{H(f.Prefix)}</td><td>{f.FailuresLastHour}</td><td>{f.TotalFailures}</td>
            <td>{H(f.LastReason)}</td><td>{Date(f.LastFailedAt)}</td></tr>
            """);
        return Page("Vouchers", $"""
            <section class="panel"><nav class="tabs" aria-label="Voucher sections">{TabLink("create", "Create voucher")}{TabLink("issued", "Issued vouchers")}{TabLink("failures", "Redemption failures")}</nav>
            {(tab == "create" ? $"""<h2>Create voucher</h2>{create}""" : "")}
            {(tab == "issued" ? $"""
            <h2>Issued vouchers</h2>
            <p>Only the last four characters are available after creation. Revoking a voucher does not remove credits already granted.</p>
            {(rows.Length == 0 ? Notice("No vouchers on this page.", "empty") : $"""
                <div class="scroll"><table><thead><tr><th>Voucher</th><th>Credits</th><th>Validity</th><th>Redeem by</th>
                <th>Status</th><th>Redemptions</th><th>Remaining uses</th><th>Action</th></tr></thead>
                <tbody>{string.Join("", items)}</tbody></table></div>
                """)}
            {Pagination(page, rows.Length > 50, AdminVoucherEndpoints.Path, "&tab=issued")}
            """ : "")}
            {(tab == "failures" ? $"""
            <h2>Redemption failures</h2>
            {(failures.Count == 0 ? Notice("No recent failure data.", "empty") : $"""
                <div class="scroll"><table><thead><tr><th>Prefix</th><th>Last hour</th><th>Total</th><th>Last reason</th><th>Last failure</th></tr></thead>
                <tbody>{string.Join("", failureRows)}</tbody></table></div>
                """)}
            """ : "")}
            </section>
            """);
    }

    // The full code appears only in the successful POST response, never in a GET URL or receipt.
    internal static IResult VoucherCreated(string code, CreditVoucher voucher) => Page("Voucher created", $"""
        <section class="panel" data-one-time-voucher>
        {Notice("Voucher created.", "success")}
        <h2>Copy the voucher code now</h2>
        <p>The full code will not be shown again. Share it only with the intended recipients.</p>
        <p><strong><code data-voucher-code>{H(code)}</code></strong></p>
        <p>{voucher.Credits} credits per redemption · {voucher.ValidityDays} days validity · {voucher.MaxRedemptions} maximum redemptions.</p>
        <a class="button primary" href="/admin/vouchers">Done</a></section>
        """);

    internal static IResult VoucherProblem(string message, int status) =>
        Page("Voucher action", $"""
            <section class="panel">{Notice(message, "error")}<a class="button" href="/admin/vouchers">Back to vouchers</a></section>
            """, status);
}
