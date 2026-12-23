using System.Globalization;
using Ahaarly.Api.Credits;

namespace Ahaarly.Api.Admin;

// BL-55..BL-57: Play Billing in admin. Nothing here ever shows a purchase token, its hash, an account reference
// or a buyer address.
internal static partial class AdminViews
{
    internal static string PlayBillingStateLabel(PlayBillingEffectiveState state) => state switch
    {
        PlayBillingEffectiveState.Off => "Off",
        PlayBillingEffectiveState.Testers => "Testers only",
        PlayBillingEffectiveState.On => "Selling",
        _ => "Not configured",
    };

    private static string Credits(long micro) => CreditsUnits.FormatTwoDecimals(micro);

    private static string Money(decimal? amount, string? currency) =>
        amount is { } value && currency is not null
            ? H(currency) + " " + value.ToString("0.00####", CultureInfo.InvariantCulture)
            : "—";

    internal static IResult PlayBillingSettings(PlayBillingAdminState state, PlayBillingActive active)
    {
        const string path = AdminPlayBillingEndpoints.Path;
        var label = PlayBillingStateLabel(state.Effective);
        var badge = state.Effective switch
        {
            PlayBillingEffectiveState.On => Badge("good", "check_circle", label),
            PlayBillingEffectiveState.Testers => Badge("check", "group", label),
            PlayBillingEffectiveState.Off => Badge("neutral", "block", label),
            _ => Badge("check", "schedule", label),
        };
        var missing = state.Effective == PlayBillingEffectiveState.NotConfigured && state.Service.Missing.Count > 0
            ? " · Missing: " + H(string.Join(", ", state.Service.Missing)) : "";
        var key = !state.Service.KeySet ? "Not set"
            : !state.Service.KeyReadable ? "Set · Key unreadable"
            : "Set · " + H(state.Service.ServiceAccountName);
        var secret = state.Service.SecretValid ? "Set" : state.Service.SecretSet ? "Set · under 32 bytes or not base64" : "Not set";
        var notifications = state.Service.NotificationsConfigured
            ? Badge("good", "check_circle", "Notifications configured")
            : Badge("check", "schedule", "Notifications not configured");
        var poll = state.LastPoll is { } last
            ? last.Kind == PlayEventKinds.VoidedPoll
                ? $"{Date(last.ReceivedAt)} · {H(last.Detail)} entries"
                : $"{Date(last.ReceivedAt)} · failed ({H(last.Detail)})"
            : "Not run yet";
        var lastError = state.LastGoogleErrorStatus is { } status && state.LastGoogleErrorAt is { } errorAt
            ? $"HTTP {status.ToString(CultureInfo.InvariantCulture)} · {Date(errorAt)}" : "—";
        var today = state.TodayByState.Count == 0 ? "None"
            : H(string.Join(" · ", state.TodayByState.Select(row => $"{row.State} {row.Count.ToString("N0", CultureInfo.InvariantCulture)}")));
        var s = active.Settings;
        var settingsFields = $"""
            <label>Sell credit packs<select name="sellMode">
            <option value="{PlayBillingModes.Off}" {(s.SellMode == PlayBillingModes.Off ? "selected" : "")}>Off</option>
            <option value="{PlayBillingModes.Testers}" {(s.SellMode == PlayBillingModes.Testers ? "selected" : "")}>Testers only</option>
            <option value="{PlayBillingModes.On}" {(s.SellMode == PlayBillingModes.On ? "selected" : "")}>On</option></select></label>
            {ConfigField("purchaseWaitMs", "Token wait for purchases (Play Integrity, ms)", s.PurchaseWaitMs.ToString(CultureInfo.InvariantCulture), AdminPlayBillingEndpoints.MinWaitMs.ToString(CultureInfo.InvariantCulture), AdminPlayBillingEndpoints.MaxWaitMs.ToString(CultureInfo.InvariantCulture), "1")}
            <label>Tester emails (one per line, for Testers only)<textarea name="testers" rows="4">{H(string.Join("\n", s.TesterEmails))}</textarea></label>
            """;
        var table = active.ActivePackTable;
        // Two empty rows let the operator add packs; an empty product id drops a row.
        var packRows = table.Packs.Select(pack => (PlayPackSnapshot?)pack).Concat([null, null])
            .Select((pack, index) => PackRow(index, pack)).ToArray();
        return Page("Hosted AI Play Billing", $"""
            {HostedAiTabs("billing")}
            <section class="panel"><h2>Play Billing</h2>
            <p>Credit packs sold through Google Play in the Google Play build. Google Play takes the payment; the server checks each purchase with Google, adds the credits once and then consumes the purchase.</p>
            <dl class="facts">
                <div><dt>Effective state</dt><dd>{badge}{missing}</dd></div>
                <div><dt>Service account key</dt><dd>{key}</dd></div>
                <div><dt>Billing secret</dt><dd>{secret}</dd></div>
                <div><dt>Real-time notifications</dt><dd>{notifications}</dd></div>
                <div><dt>Last notification</dt><dd>{(state.LastNotificationAt is { } note ? Date(note) : "None")}</dd></div>
                <div><dt>Last test notification</dt><dd>{(state.LastTestNotificationAt is { } test ? Date(test) : "None")}</dd></div>
                <div><dt>Refused notifications since the API started</dt><dd>{state.RejectedNotifications.ToString("N0", CultureInfo.InvariantCulture)}</dd></div>
                <div><dt>Last voided purchases check</dt><dd>{poll}</dd></div>
                <div><dt>Last Google error</dt><dd>{lastError}</dd></div>
                {(state.PausedUntil is { } paused ? $"<div><dt>Google calls paused until</dt><dd>{Date(paused)}</dd></div>" : "")}
                <div><dt>Purchases today (IST) by state</dt><dd>{today}</dd></div>
            </dl>
            <form method="post" action="{AdminPlayBillingEndpoints.RefundsPath}"><div class="form-grid">{ConfigReason()}</div>
            <div class="actions" data-admin-action-bar><button>Check refunds now</button></div></form>
            </section>
            {PlayBillingWarnings(state)}
            <section class="panel"><h2>Selling and purchase wait</h2>
            <p>Version {s.Version} · {Date(s.EffectiveAt)} · {H(s.Operator)} · {H(s.Reason)}</p>
            <p>A change applies within five minutes. The app learns it from its next credits refresh. Tester emails are recorded in the audit log as a count only.</p>
            <form method="post" action="{path}"><input type="hidden" name="version" value="{s.Version}">
            <div class="form-grid">{settingsFields}{ConfigReason()}</div><div class="actions" data-admin-action-bar><button class="primary">Save new Play Billing settings version</button></div></form>
            </section>
            <section class="panel"><h2>Credit pack table</h2>
            <p>Version {table.Version} · {Date(table.EffectiveAt)} · {H(table.Operator)} · {H(table.Reason)}</p>
            <p>Prices are set in Play Console; the app shows Google Play's price. A pack made inactive still grants its credits for purchases made earlier. Leave a product id empty to drop the row.</p>
            <form method="post" action="{AdminPlayBillingEndpoints.PacksPath}"><input type="hidden" name="version" value="{table.Version}"><input type="hidden" name="count" value="{packRows.Length}">
            <div class="scroll"><table class="catalog-table"><thead><tr><th>Product id</th><th class="num">Credits</th><th>Validity</th><th>Active</th></tr></thead><tbody>{string.Join("", packRows)}</tbody></table></div>
            <div class="form-grid">{ConfigReason()}</div><div class="actions" data-admin-action-bar><button class="primary">Save new pack table version</button></div></form>
            </section>
            """);
    }

    private static string PackRow(int index, PlayPackSnapshot? pack)
    {
        var i = index.ToString(CultureInfo.InvariantCulture);
        string Option(int days) =>
            $"""<option value="{days}" {(pack?.ValidityDays == days ? "selected" : "")}>{days} days</option>""";
        return $"""
            <tr><td><input name="productId{i}" value="{H(pack?.ProductId)}" maxlength="64" aria-label="Product id"></td>
            <td class="num"><input type="number" name="credits{i}" value="{(pack is null ? "" : pack.Credits.ToString(CultureInfo.InvariantCulture))}" min="{PlayPackCatalog.MinCredits}" max="{PlayPackCatalog.MaxCredits}" step="1" aria-label="Credits"></td>
            <td><select name="validity{i}" aria-label="Validity">{Option(30)}{Option(60)}{Option(90)}</select></td>
            <td><select name="active{i}" aria-label="Active"><option value="yes" {(pack?.Active != false ? "selected" : "")}>Yes</option><option value="no" {(pack?.Active == false ? "selected" : "")}>No</option></select></td></tr>
            """;
    }

    private static string PlayBillingWarnings(PlayBillingAdminState state)
    {
        static string PurchaseList(string heading, IReadOnlyList<PlayPurchase> rows, Func<PlayPurchase, string> describe) =>
            rows.Count == 0 ? "" : $"""
                <h3>{H(heading)}</h3><ul>{string.Join("", rows.Select(row =>
                    $"""<li>{H(row.ProductId)} · {describe(row)}{(row.UserId is { } user ? $" · <a href=\"/admin/users/{user:D}\">account</a>" : "")}</li>"""))}</ul>
                """;
        var items = string.Join("",
            PurchaseList("Granted, not consumed 24 hours after the grant", state.UnconsumedGrants,
                row => "granted " + (row.GrantedAt is { } at ? Date(at) : "—")),
            PurchaseList("Verification failed", state.VerifyFailed, row => "first seen " + Date(row.FirstSeenAt)),
            PurchaseList("Unclaimed (no account reference; refunded by Google Play after 3 days)", state.Unclaimed,
                row => "first seen " + Date(row.FirstSeenAt)),
            state.VoidUnmatched.Count == 0 ? "" : $"""
                <h3>Refunds that matched no purchase</h3><ul>{string.Join("", state.VoidUnmatched.Select(row =>
                    $"""<li>{Date(row.ReceivedAt)} · order {Show(row.OrderId)}</li>"""))}</ul>
                """,
            state.PartialRefunds.Count == 0 ? "" : $"""
                <h3>Partial refunds to review (no credits were taken back)</h3><ul>{string.Join("", state.PartialRefunds.Select(row =>
                    $"""<li>{Date(row.ReceivedAt)} · order {Show(row.OrderId)}</li>"""))}</ul>
                """);
        return items.Length == 0 ? "" : $"""
            <section class="panel"><h2>Needs attention</h2>{Notice("These purchases or refunds need a look.", "error")}{items}</section>
            """;
    }

    private static string PlayPurchasesUserSection(IReadOnlyList<PlayPurchaseAdminRow> rows, int page, int size, Guid userId)
    {
        if (rows.Count == 0)
            return $"""<section class="panel" id="purchases"><h2>Purchases</h2>{Notice("No purchases.", "empty")}</section>""";
        var real = rows.Select(row => row.Purchase).Where(p => !p.IsTestPurchase).ToArray();
        var tests = rows.Count(row => row.Purchase.IsTestPurchase);
        var totals = real.Where(p => p.PriceAmount is not null && p.Currency is not null)
            .GroupBy(p => p.Currency!, StringComparer.Ordinal).OrderBy(group => group.Key, StringComparer.Ordinal)
            .Select(group => Money(group.Sum(p => p.PriceAmount!.Value), group.Key)).ToArray();
        var lastPayment = real.Where(p => p.GrantedAt is not null).Select(p => p.GrantedAt).Max();
        var lines = string.Join("", rows.Skip((page - 1) * size).Take(size).Select(row =>
        {
            var p = row.Purchase;
            var voided = p.VoidedAt is { } at
                ? $"{IstTime(at)} · {H(PlayGoogleAnswers.VoidedReasonName(p.VoidedReason))} · {H(PlayGoogleAnswers.VoidedSourceName(p.VoidedSource))}"
                : "—";
            return $"""
                <tr><td>{IstTime(p.FirstSeenAt)}</td><td>{H(p.ProductId)}</td><td class="num">{(p.CreditsGrantedMicro is { } c ? Credits(c) : "—")}</td>
                <td>{H(p.State)}{(p.RejectReason is { } reason ? " · " + H(reason) : "")}</td><td>{(p.IsTestPurchase ? Badge("neutral", "fact_check", "Test") : "")}</td>
                <td class="num">{Money(p.PriceAmount, p.Currency)}</td><td>{(p.ConsumedAt is { } consumed ? IstTime(consumed) : "—")}</td>
                <td class="wrap">{voided}</td><td class="num">{Credits(p.ClawedBackMicro)}</td><td class="num">{Credits(p.DebtAddedMicro)}</td>
                <td>{Show(row.IntegrityOutcome)}</td></tr>
                """;
        }));
        return $"""
            <section class="panel" id="purchases"><h2>Purchases</h2>
            <dl class="facts">
                <div><dt>Purchases</dt><dd>{rows.Count.ToString("N0", CultureInfo.InvariantCulture)}</dd></div>
                <div><dt>Total paid (without test purchases)</dt><dd>{(totals.Length == 0 ? "—" : string.Join(" · ", totals))}</dd></div>
                <div><dt>Test purchases</dt><dd>{tests.ToString("N0", CultureInfo.InvariantCulture)}</dd></div>
                <div><dt>Last payment</dt><dd>{(lastPayment is { } paid ? IstTime(paid) : "—")}</dd></div>
            </dl>
            <div class="scroll"><table class="catalog-table"><thead><tr><th>Time (IST)</th><th>Product</th><th class="num">Credits</th><th>State</th><th>Test</th><th class="num">Price</th><th>Consumed (IST)</th><th>Voided (IST)</th><th class="num">Clawed back</th><th class="num">Debt added</th><th>Play Integrity</th></tr></thead><tbody>{lines}</tbody></table></div>
            {UserTablePager(userId, "credits", "purchases", page, rows.Count > page * size)}
            </section>
            """;
    }

    private static string PlayBillingOverviewSection(IReadOnlyList<PlayBillingDailySummary> days)
    {
        if (days.Count == 0)
            return $"""<section class="panel"><h2>Play purchases by day</h2>{Notice("No Play purchases recorded.", "empty")}</section>""";
        static string N(int value) => value.ToString("N0", CultureInfo.InvariantCulture);
        var rows = string.Join("", days.Select(day => $"""
            <tr><th scope="row">{H(day.Day.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture))}</th><td class="num">{N(day.Granted)}</td>
            <td class="num">{Credits(day.GrantedMicro)}</td><td class="wrap">{(day.Paid.Count == 0 ? "—" : string.Join(" · ", day.Paid.Select(p => Money(p.Amount, p.Currency))))}</td>
            <td class="num">{N(day.TestPurchases)}</td><td class="num">{N(day.Voids)}</td><td class="num">{Credits(day.ClawedBackMicro)}</td>
            <td class="num">{Credits(day.DebtAddedMicro)}</td><td class="num">{N(day.UnconsumedGrants)}</td></tr>
            """));
        return $"""
            <section class="panel"><h2>Play purchases by day</h2>
            <p>Google Play credit packs. Paid totals leave out test purchases; voids, clawbacks and debt are counted on the day of the void.</p>
            <div class="scroll"><table class="catalog-table"><thead><tr><th>IST day</th><th class="num">Purchases granted</th><th class="num">Credits granted</th><th>Paid (without tests)</th><th class="num">Test purchases</th><th class="num">Voids</th><th class="num">Clawed back</th><th class="num">Debt added</th><th class="num">Not consumed</th></tr></thead><tbody>{rows}</tbody></table></div>
            </section>
            """;
    }
}
