using Ahaarly.Api.Credits;

namespace Ahaarly.Api.Admin;

internal static partial class AdminViews
{
    // HA-61: one panel with three tabs; only the selected tab's content is rendered.
    internal static IResult Vouchers(CreditVoucher[] rows, int page, DateTimeOffset now, bool configured,
        IReadOnlyList<VoucherPrefixFailureStat> failures, string tab = "create",
        IReadOnlySet<string>? emailsWithAccount = null)
    {
        tab = tab is "issued" or "failures" ? tab : "create";
        var create = configured ? $"""
            <form method="post" action="/admin/vouchers" class="voucher-form">
            <input type="hidden" name="requestId" value="{Guid.CreateVersion7()}">
            <div class="form-grid">
            <label>Credits<input type="number" name="credits" min="1" max="1000" step="1" required></label>
            <label>Validity after redemption<select name="validityDays"><option value="30">30 days</option><option value="60">60 days</option></select></label>
            <label>Redeem by (IST)<input type="date" name="redeemBy"><small>Leave blank for 90 days from creation.</small></label>
            <label>Maximum redemptions<input type="number" name="maxRedemptions" min="1" max="10000" step="1" value="1" required></label>
            <label class="wide">Assign to email<input type="email" name="assignedEmail" maxlength="254" autocomplete="off" spellcheck="false"><small>Optional. The voucher waits in that account's app; it can be redeemed once.</small></label>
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
            // UC-05: status is a badge in the shared tones.
            var badge = state switch
            {
                "Active" => Badge("good", "check_circle", state),
                "Revoked" => Badge("bad", "block", state),
                _ => Badge("neutral", "schedule", state),
            };
            var revoke = v.RevokedAt is null && v.RedemptionCount < v.MaxRedemptions ? $"""
                <form method="post" action="/admin/vouchers/{v.Id}/revoke" class="inline-form">
                <input name="reason" maxlength="500" required aria-label="Revocation reason for voucher ending {H(v.CodeLast4)}" placeholder="Revocation reason">
                <button class="small">Revoke</button></form>
                """ : "";
            return $"""
                <tr><td class="wrap"><code>Ending {H(v.CodeLast4)}</code>{Assignment(v, emailsWithAccount)}<small class="cell-note">{Show(v.Note)}</small></td>
                <td class="num">{v.Credits}</td><td class="num">{v.ValidityDays} days</td><td>{Date(v.RedeemBy)}</td><td>{badge}</td>
                <td class="num">{v.RedemptionCount} / {v.MaxRedemptions}</td><td class="num">{(state == "Active" ? v.MaxRedemptions - v.RedemptionCount : 0)}</td>
                <td>{(revoke.Length == 0 ? "—" : revoke)}</td></tr>
                """;
        });
        var failureRows = failures.Select(f => $"""
            <tr><td class="mono">{H(f.Prefix)}</td><td class="num">{f.FailuresLastHour}</td><td class="num">{f.TotalFailures}</td>
            <td class="wrap">{H(f.LastReason)}</td><td>{Date(f.LastFailedAt)}</td></tr>
            """);
        return Page("Vouchers", $"""
            <section class="panel"><nav class="tabs" aria-label="Voucher sections">{TabLink("create", "Create voucher")}{TabLink("issued", "Issued vouchers")}{TabLink("failures", "Redemption failures")}</nav>
            {(tab == "create" ? $"""<h2>Create voucher</h2>{create}""" : "")}
            {(tab == "issued" ? $"""
            <h2>Issued vouchers</h2>
            <p>Only the last four characters are available after creation. Revoking a voucher does not remove credits already granted.</p>
            {(rows.Length == 0 ? Notice("No vouchers on this page.", "empty") : $"""
                <div class="scroll"><table><thead><tr><th>Voucher</th><th class="num">Credits</th><th class="num">Validity</th><th>Redeem by</th>
                <th>Status</th><th class="num">Redemptions</th><th class="num">Remaining uses</th><th>Action</th></tr></thead>
                <tbody>{string.Join("", items)}</tbody></table></div>
                """)}
            {Pagination(page, rows.Length > 50, AdminVoucherEndpoints.Path, "&tab=issued")}
            """ : "")}
            {(tab == "failures" ? $"""
            <h2>Redemption failures</h2>
            {(failures.Count == 0 ? Notice("No recent failure data.", "empty") : $"""
                <div class="scroll"><table><thead><tr><th>Prefix</th><th class="num">Last hour</th><th class="num">Total</th><th>Last reason</th><th>Last failure</th></tr></thead>
                <tbody>{string.Join("", failureRows)}</tbody></table></div>
                """)}
            """ : "")}
            </section>
            """);
    }

    // HA-49: an assigned voucher shows who it is for and whether that account exists yet.
    private static string Assignment(CreditVoucher voucher, IReadOnlySet<string>? emailsWithAccount)
    {
        if (voucher.AssignedEmail is not { } email)
            return "";
        var found = emailsWithAccount?.Contains(email) == true;
        return $"""<small class="cell-note" data-assigned-email>For {H(email)} · {(found ? "Account found" : "No account yet")}</small>""";
    }

    // The full code appears only in the successful POST response, never in a GET URL or receipt.
    internal static IResult VoucherCreated(string code, CreditVoucher voucher) => Page("Voucher created", $"""
        <section class="panel" data-one-time-voucher>
        {Notice("Voucher created.", "success")}
        <h2>Copy the voucher code now</h2>
        <p>The full code will not be shown again. Share it only with the intended recipients.</p>
        <div class="admin-copy voucher-code" data-copy-kind="voucher"><code class="admin-copy-value" data-voucher-code>{H(code)}</code></div>
        <p>{voucher.Credits} credits per redemption · {voucher.ValidityDays} days validity · {voucher.MaxRedemptions} maximum redemptions.</p>
        {(voucher.AssignedEmail is { } email ? $"<p data-assigned-email>It will show on the Credits page of the account signed in with {H(email)}.</p>" : "")}
        <div class="actions"><a class="button primary" href="/admin/vouchers?tab=issued">Done</a><a class="button" href="/admin/vouchers">Create another voucher</a></div></section>
        """);

    internal static IResult VoucherAlreadyCreated() => Page("Voucher already created", $"""
        <section class="panel">
        {Notice("This voucher was already created. The full code is shown only once when first created.", "info")}
        <div class="actions"><a class="button primary" href="/admin/vouchers?tab=issued">View issued vouchers</a><a class="button" href="/admin/vouchers">Create another voucher</a></div></section>
        """);

    internal static IResult VoucherProblem(string message, int status) =>
        Page("Voucher action", $"""
            <section class="panel">{Notice(message, "error")}<a class="button" href="/admin/vouchers">Back to vouchers</a></section>
            """, status);
}
