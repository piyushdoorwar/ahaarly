using System.Globalization;
using System.Net;
using System.Text;
using Ahaarly.Api.Catalog;
using Ahaarly.Api.Credits;
using Ahaarly.Api.Identity;
using Ahaarly.Api.Operations;
using Microsoft.EntityFrameworkCore;
using System.Reflection;

namespace Ahaarly.Api.Admin;

internal static partial class AdminViews
{
    private static readonly (string Key, string Name)[] ProductFields =
    [
        ("barcode", "Barcode"), ("name", "Product name"), ("brand", "Brand"),
        ("quantity", "Pack quantity"), ("basis", "Per-100 basis"), ("servingSize", "Serving size"),
        ("nutritionClassification", "Nutrition classification"), ("nutritionClassificationEvidence", "Classification evidence"),
        ("ingredients", "Ingredients"), ("fssaiLicense", "FSSAI licence number"),
        ("source", "Source"), ("sourceUrl", "Source page URL"), ("barcodeMatch", "Barcode in photo"),
        ("barcodeOnPage", "Barcode on cited page"),
        ("labelReader", "Label reading method"), ("appVersion", "App version"),
    ];

    internal static IResult Home(AdminStats stats, AccountCapacity capacity, IReadOnlyDictionary<string, int>? sources = null)
    {
        var counts = stats.Lookups.Outcomes;
        return Page("Overview", $"""
            <div class="heading"><p>Manage catalog quality, pending work and account capacity.</p><a class="button primary" href="/admin/catalog/new">{Icon("add")}Add product</a></div>
            <section class="dashboard-section" aria-labelledby="dashboard-priorities"><h2 id="dashboard-priorities">Catalog priorities</h2><div class="metrics dashboard-priorities">
                {Metric("Approved products", stats.ApprovedProducts, "/admin/catalog", "inventory_2")}
                {Metric("Pending drafts", stats.PendingDrafts, "/admin/review", "fact_check")}
                {Metric("No match", counts["Missing"], "/admin/catalog-demand", "barcode_scanner")}
            </div><p class="dashboard-note">No match counts lookup events, not unique products or people.</p></section>
            <form class="filters" method="get" action="/admin/review">
                <label class="search">Find a product<span class="search-field">{Icon("search")}<input type="search" name="q" maxlength="200" placeholder="Name, brand or barcode"></span></label>
                <button>Search review queue</button><button formaction="/admin/catalog">Search approved catalog</button>
            </form>
            <section class="dashboard-section" aria-labelledby="dashboard-review"><h2 id="dashboard-review">Pending drafts by source</h2><p>Open a filtered queue to review each source.</p><div class="metrics dashboard-source">
                {Metric("Android app", sources?.GetValueOrDefault("android") ?? 0, "/admin/review?source=android", "fact_check")}
                {Metric("MCP", sources?.GetValueOrDefault("via_mcp") ?? 0, "/admin/review?source=via_mcp", "fact_check")}
                {Metric("Admin", sources?.GetValueOrDefault("admin") ?? 0, "/admin/review?source=admin", "fact_check")}
            </div></section>
            <section class="dashboard-section" aria-labelledby="dashboard-lookups"><h2 id="dashboard-lookups">Barcode lookups</h2><p>Lookup outcome counts for the current origin snapshot.</p>
                <div class="metrics dashboard-lookups">
                    {Metric("My Foods", counts["MyFoods"])}{Metric("Ahaarly catalog", counts["Catalog"])}
                    {Metric("No match", counts["Missing"], "/admin/catalog-demand")}{Metric("Catalog unavailable", counts["Unavailable"])}
                </div>
            </section>
            <section class="dashboard-section" aria-labelledby="dashboard-accounts"><h2 id="dashboard-accounts">Accounts</h2><p>Admission capacity and account activity.</p>
                <div class="metrics dashboard-accounts">{Metric("Account cap", capacity.Cap)}
                {Metric("Admitted active accounts", capacity.Active)}
                {Metric("Waitlisted accounts", capacity.Waiting)}
                {Metric("Total users", stats.TotalUsers)}
                {Metric("Active in the last 30 days", stats.ActiveUsersLast30Days)}
                {Metric("Active sessions", stats.ActiveSessions)}</div>
                <p>Change Accounts__Cap on the VM to make more slots available. Existing admitted accounts are not displaced.</p>
                <form method="post" action="/admin/accounts/admit" class="filters account-admission">
                    <label>Admit next N<input type="number" name="count" min="1" max="100000" value="1" required></label>
                    <label class="check"><input type="checkbox" name="confirm" value="yes" required> Confirm admission within the cap</label>
                    <button>Admit next</button>
                </form>
            </section>
            """);

        static string Metric(string label, long value, string? href = null, string icon = "group")
        {
            if (label is "My Foods" or "Ahaarly catalog" or "No match" or "Catalog unavailable") icon = "barcode_scanner";
            var tile = $"""<span class="icon-tile">{Icon(icon)}</span>""";
            return href is null
                ? $"""<div class="metric">{tile}<div><span>{H(label)}</span><strong>{value:N0}</strong></div></div>"""
                : $"""<a class="metric metric-link" href="{H(href)}">{tile}<div><span>{H(label)}</span><strong>{value:N0}</strong></div><span class="metric-open">View</span></a>""";
        }
    }

    internal static IResult CatalogDemand(BarcodeMissRanking ranking, HashSet<string> active,
        HashSet<string> retired, HashSet<string> pending, string filter = "")
    {
        var rows = new StringBuilder();
        var unresolved = ranking.Rows.Where(row => !active.Contains(row.Barcode)).ToArray();
        string StatusFor(string code) => retired.Contains(code) ? "retired" : pending.Contains(code) ? "pending" : "unlisted";
        var ranked = unresolved.Select((row, index) => (Row: row, Rank: index + 1, Status: StatusFor(row.Barcode))).ToArray();
        var matching = ranked.Where(item => filter == "" || item.Status == filter).ToArray();
        foreach (var item in matching.Take(100))
        {
            var row = item.Row;
            var code = H(row.Barcode);
            var action = item.Status switch
            {
                "retired" => $"""<a class="button" href="/admin/catalog/{code}">Inspect retired product</a>""",
                "pending" => $"""<a class="button" href="/admin/review/{code}">Review existing drafts</a>""",
                _ => $"""<a class="button primary" href="/admin/review/new?barcode={code}">Create sourcing draft</a>""",
            };
            var status = item.Status switch
            {
                "retired" => Badge("neutral", "visibility_off", "Retired"),
                "pending" => Badge("check", "schedule", "Pending review"),
                _ => Badge("neutral", "search", "Not listed"),
            };
            rows.Append($"""<tr><td class="demand-rank">{item.Rank:N0}</td><td class="mono">{code}</td><td>{row.Requests:N0}</td><td>{status}</td><td>{action}</td></tr>""");
        }
        string Filter(string value, string label, int count) =>
            $"""<a class="demand-filter" href="/admin/catalog-demand{(value == "" ? "" : "?status=" + value)}" {(filter == value ? "aria-current=\"page\"" : "")}><span>{H(label)}</span><strong>{count:N0}</strong></a>""";
        var table = rows.Length == 0 ? Notice(filter == "" ? "No unresolved observed catalog misses." : "No unresolved products match this status.", "empty") :
            $"""<div class="scroll"><table class="demand-table"><thead><tr><th scope="col">Rank</th><th scope="col">Barcode</th><th scope="col">Miss requests</th><th scope="col">Current status</th><th scope="col">Action</th></tr></thead><tbody>{rows}</tbody></table></div>""";
        return Page("Catalog demand", $"""
            <section class="dashboard-section" aria-labelledby="demand-priorities"><h2 id="demand-priorities">Sourcing priorities</h2><p>Most requested missing barcodes, ranked by recorded miss requests.</p>
                <nav class="demand-filters" aria-label="Filter catalog demand by status">
                    {Filter("", "All unresolved", ranked.Length)}
                    {Filter("unlisted", "Not listed", ranked.Count(item => item.Status == "unlisted"))}
                    {Filter("pending", "Pending review", ranked.Count(item => item.Status == "pending"))}
                    {Filter("retired", "Retired", ranked.Count(item => item.Status == "retired"))}
                </nav>
            </section>
            <div class="review-queue-summary"><strong>Showing {Math.Min(100, matching.Length):N0} of {matching.Length:N0} matching products</strong><p>Verify label evidence before submitting a draft.</p></div>
            {table}
            <section class="panel demand-window"><h2>About this demand window</h2>
                <p>Durable seven-day UTC aggregate window started {H(ranking.WindowStart.ToString("u"))}; survives origin restarts. Counts are successfully recorded miss requests, including repeats and rechecks, not people. No account or individual scan history is retained. Failed observations are not included.</p>
                <p>Untracked miss requests due to capacity: {ranking.Dropped:N0}. Already approved active products are excluded.</p>
            </section>
            """);
    }

    internal static IResult AccountDeletions(IReadOnlyList<AccountDeletionReview> pending)
    {
        // Review list (spec 29): one compact row per request; the reference and delete form open below it.
        var rows = new StringBuilder();
        foreach (var row in pending)
            rows.Append($"""
                <details class="review-row deletion-row"><summary>
                    <span class="report-cell"><small>Requested (UTC)</small>{H(row.RequestedAt.ToString("u"))}</span>
                    <span class="report-cell"><small>Verified email</small><strong>{H(row.Email)}</strong></span>
                    <span class="report-cell">{Badge("check", "schedule", "Pending deletion")}</span></summary>
                <div class="report-body">
                <dl class="operations-meta"><div><dt>Request reference</dt><dd><code>{row.Id}</code></dd></div></dl>
                <section class="destructive-zone"><h3>Permanent account deletion</h3><p>Deletion is irreversible. Copy the verified email for the confirmation message.</p>
                <form action="/admin/account-deletions/{row.Id}" method="post">
                    <label>Type the request reference<input name="confirmReference" required></label>
                    <div class="actions" data-admin-action-bar><button class="danger" type="submit">Delete account</button></div>
                </form></section></div></details>
                """);
        return Page("Account deletion requests", $"""
            <section class="operations-summary"><h2>Deletion requests</h2><p>{pending.Count} pending request(s) shown · oldest first, up to 100.</p></section>
            {(rows.Length == 0 ? Notice("No pending requests.", "empty") : $"""<div class="review-list">{rows}</div>""")}
            """);
    }

    internal static IResult AccountDeleted(string email) => Page("Account deleted", $"""
        {Notice("Account deleted.", "success")}
        <section class="panel operations-card"><h2>Send confirmation</h2><p>Send the deletion confirmation to the verified address now:</p>
        <p class="confirmed-email">{H(email)}</p><p>The address is not retained in the deletion record.</p>
        <div class="actions"><a class="button" href="/admin/account-deletions">Return to requests</a></div></section>
        """);

    internal static IResult HostedAiUsers(IReadOnlyList<HostedAiUserRow> users, string query, int page, int total, bool hasNext)
    {
        var rows = string.Join("", users.Select(user => $"""
            <tr><td><a href="/admin/users/{user.Id}">{H(user.Email)}</a></td><td>{Date(user.JoinedAt)}</td><td>{Date(user.LastActiveAt)}</td>
            <td class="num">{CreditsUnits.FormatTwoDecimals(user.BalanceMicro)}</td>
            <td class="num">{CreditsUnits.FormatTwoDecimals(user.CreditsUsed30DaysMicro)}</td><td class="num">{user.AiCalls30Days:N0}</td>
            <td>{(user.LastPaymentAt is { } paid ? Date(paid) : "—")}</td>
            <td>{(user.AiBlocked ? Badge("bad", "block", "AI blocked") : Badge("neutral", "check_circle", "Not blocked"))}</td></tr>
            """));
        var table = rows.Length == 0 ? Notice("No accounts match this email search.", "empty") : $"""
            <div class="scroll"><table class="catalog-table">
            <thead><tr><th scope="col">Email</th><th scope="col">Joined</th><th scope="col">Last active</th>
            <th scope="col" class="num">Balance (credits)</th><th scope="col" class="num">Used in 30 days</th><th scope="col" class="num">AI calls in 30 days</th>
            <th scope="col">Last payment</th><th scope="col">AI access</th></tr></thead><tbody>{rows}</tbody></table></div>
            """;
        var queryString = "&q=" + Uri.EscapeDataString(query);
        return Page("Hosted AI users", $"""
            <form class="filters" method="get" action="/admin/users">
                <label class="search">Search by email<span class="search-field">{Icon("search")}<input type="search" name="q" value="{H(query)}" maxlength="200"></span></label>
                <button>Search</button><a class="button" href="/admin/users">Clear</a>
            </form>
            <div class="review-queue-summary"><strong>{users.Count:N0} account(s) on this page</strong><p>{total:N0} matching account(s); usage covers the last 30 days.</p></div>
            {table}
            {Pagination(page, hasNext, "/admin/users", queryString)}
            """);
    }

    internal static IResult List(CatalogPage result, string query, int page, bool retired)
    {
        var rows = new StringBuilder();
        foreach (var version in result.Products)
        {
            var product = version.Product;
            var status = AvailabilityBadge(version.Retired);
            rows.Append($"""
                <tr><td class="catalog-product"><a href="/admin/catalog/{Uri.EscapeDataString(product.Barcode ?? "")}">{H(product.Name)}</a><span class="review-brand">{Show(product.Brand)}</span></td><td>{status}</td>
                <td class="mono">{H(product.Barcode)}</td><td>{Show(product.Quantity)}</td>
                <td>{product.Nutrients?.GetValueOrDefault("kcal"):0.###} / 100 {H(product.Basis)}</td>
                <td>{Source(product.Source)}</td><td>{version.Version}</td><td>{Date(version.UpdatedAt)}</td></tr>
                """);
        }
        var checkedValue = retired ? "checked" : "";
        var table = rows.Length == 0 ? Notice("No products match this search.", "empty") : $"""
            <div class="scroll"><table class="catalog-table">
            <thead><tr><th>Product / brand</th><th>Status</th><th>Barcode</th><th>Pack</th><th>Energy (kcal)</th>
            <th>Source</th><th>Version</th><th>Last change</th></tr></thead><tbody>{rows}</tbody></table></div>
            """;
        return Page("Product catalog", $"""
            <div class="heading"><a class="button primary" href="/admin/catalog/new">{Icon("add")}Add product</a></div>
            <form class="filters" action="/admin/catalog">
                <label class="search">Search by barcode, name or brand<span class="search-field">{Icon("search")}<input type="search" name="q" value="{H(query)}" maxlength="200"></span></label>
                <label class="check"><input type="checkbox" name="retired" value="1" {checkedValue}> Show retired</label>
                <button>Search</button><a class="button" href="/admin/catalog">Clear filters</a>
            </form>
            <div class="review-queue-summary"><strong>{result.Products.Count()} product(s) on this page</strong><p>{(retired ? "Includes retired products." : "Approved, non-retired products.")}</p></div>
            {table}
            {Pagination(page, result.NextPage.HasValue, "/admin/catalog", "&q=" + Uri.EscapeDataString(query) + (retired ? "&retired=1" : ""))}
            """);
    }

    internal static IResult Form(Dictionary<string, string> fields, Dictionary<string, string>? errors = null,
        ProductVersion? active = null, CatalogRevision[]? history = null, bool canDelete = false,
        CatalogDraft? draft = null, int? postedVersion = null, bool newDraft = false, ProductVersion? comparison = null, ReviewQueueContext? queue = null)
    {
        var barcode = active?.Product.Barcode ?? draft?.Barcode;
        var safeBarcode = barcode is null ? null : Uri.EscapeDataString(barcode);
        var title = draft is not null ? "Edit draft" :
            newDraft ? "Add draft" : active is null ? "Add product" : "Edit product";
        var action = draft is not null ? $"/admin/review/{safeBarcode}/edit/{draft.Id}" :
            newDraft ? "/admin/review/new" : active is null ? "/admin/catalog/new" : $"/admin/catalog/{safeBarcode}";
        var back = draft is not null ? $"/admin/review/{safeBarcode}" : newDraft ? "/admin/review" : "/admin/catalog";
        string ReviewLink(string path) => H(queue?.Link(path) ?? path);
        var save = draft is not null || newDraft ? "Save draft" : active is null ? "Publish product" : "Save new version";
        var approve = draft is not null
            ? $"""<button formaction="{ReviewLink($"/admin/review/{safeBarcode}/approve/{draft.Id}")}" name="edit" value="yes">Save and approve</button>"""
            : "";
        var requiredFields = ProductRules.Nutrients.Where(n => n.Required || n.Key == "fiber_g");
        var otherFields = ProductRules.Nutrients.Except(requiredFields);
        var nutError = errors?.ContainsKey("nutrients") == true;

        string Error(string key) => errors?.TryGetValue(key, out var error) == true
            ? $"""<small class="error" id="error-{key}">{H(error)}</small>""" : "";
        string Field(string key, string label, int maxlength, string? hint = null, bool locked = false, bool numeric = false)
        {
            var value = H(locked ? barcode : fields.GetValueOrDefault(key));
            var attr = locked ? "readonly" : "";
            var mode = numeric ? """inputmode="decimal" """ : "";
            var aria = errors?.ContainsKey(key) == true ? $"""aria-invalid="true" aria-describedby="error-{key}" """ : "";
            var help = hint is null ? "" : $"<small>{H(hint)}</small>";
            return $"""
                <label>{H(label)}
                    <input name="{key}" value="{value}" maxlength="{maxlength}" {mode}{attr} {aria}>
                    {help}{Error(key)}
                </label>
                """;
        }
        string Choice(string key, string label, params (string Value, string Label)[] options) => $"""
            <label><span id="label-{key}">{H(label)}</span><select name="{key}" aria-labelledby="label-{key}" {(errors?.ContainsKey(key) == true ? $"""aria-invalid="true" aria-describedby="error-{key}" """ : "")}>
            {string.Join("", options.Select(option => $"""<option value="{option.Value}" {(option.Value == fields.GetValueOrDefault(key) ? "selected" : "")}>{H(option.Label)}</option>"""))}
            </select>{Error(key)}</label>
            """;
        string NutrientField(CatalogNutrient nutrient) =>
            Field(nutrient.Key, $"{nutrient.Label} ({nutrient.Symbol})", 24, numeric: true);

        var reason = barcode is not null ? Field("reason", "Reason for change", 300) : "";
        var version = active is null ? "" : $"""<input type="hidden" name="version" value="{postedVersion ?? active.Version}">""";
        var basis = Choice("basis", "Values per", ("g", "100 g"), ("ml", "100 mL"));
        var classification = Choice("nutritionClassification", "Nutrition classification", ("", "Unknown"), ("food", "Food"), ("drink", "Drink"), ("edible_oil_fat", "Edible oil or fat"), ("special_purpose", "Special-purpose food"));
        var source = Choice("source", "Source", ("", "Select a source"), ("label_photo", "Label photo"), ("web_search", "Cited web page"));
        var match = Choice("barcodeMatch", "Barcode in photo", ("", "Unspecified"), ("matched", "Matched"), ("not_seen", "Not seen"));
        var reader = Choice("labelReader", "Label reading method", ("", "Unspecified"), ("ocr_rules", "On-device OCR"),
            ("claude_text", "Claude (OCR text)"), ("claude_image", "Claude (photo)"));
        var messages = errors?.Count > 0 ? Notice("Check the highlighted fields and try again.", "error") : "";
        return Page(title, $"""
            <a class="back" href="{ReviewLink(back)}">Back to {(draft is not null ? "review group" : newDraft ? "review queue" : "catalog")}</a>
            {(active is null ? "<p class=\"notice\">Enter values as printed on the product label or cited page.</p>" : $"""<p class="notice">Version {active.Version} · {AvailabilityBadge(active.Retired)} · {Date(active.UpdatedAt)}</p>""")}
            {messages}{Error("form")}
            {(barcode is null ? "" : CopyBarcode(barcode))}
            <form class="product-editor" method="post" action="{ReviewLink(action)}" data-nutrition-preview-form>
                {version}
                {(draft is null ? "" : $"<input type=\"hidden\" name=\"nutritionPreviewDraftId\" value=\"{draft.Id}\">")}
                <section class="panel editor-section" aria-labelledby="editor-identity"><h2 id="editor-identity">Product details</h2><p>Identify the exact product and package shown by the evidence.</p>
                    <div class="fields">
                    {Field("barcode", "Barcode (GTIN)", 14, locked: barcode is not null)}
                    {Field("name", "Product name", 200)}{Field("brand", "Brand", 120)}
                    {Field("quantity", "Pack quantity", 80, "For example, 250 g")}
                    {Field("servingSize", "Serving size", 80, "If printed on the label")}
                    {Field("fssaiLicense", "FSSAI licence number", 14)}
                    </div>
                    <label>Ingredients<textarea name="ingredients" rows="3" maxlength="5000">{H(fields.GetValueOrDefault("ingredients"))}</textarea>{Error("ingredients")}</label>
                </section>
                <section class="panel editor-section" aria-labelledby="editor-nutrition"><h2 id="editor-nutrition">Nutrition</h2><p>Enter energy, protein, carbohydrate and fat. Leave unlisted nutrients blank.</p>
                    <div class="basis">{basis}</div>{Error("nutrients")}
                    <div class="fields">{classification}{Field("nutritionClassificationEvidence", "Classification evidence", 300, "Pack or cited page; reconfirm after identity/source changes")}</div>
                    <div class="fields nutrients">{string.Join("", requiredFields.Select(NutrientField))}</div>
                    <details {(nutError || otherFields.Any(n => errors?.ContainsKey(n.Key) == true || fields.ContainsKey(n.Key)) ? "open" : "")}>
                        <summary>More nutrients</summary>
                        <div class="fields nutrients">{string.Join("", otherFields.Select(NutrientField))}</div>
                    </details>
                </section>
                <section class="panel editor-section" aria-labelledby="editor-source"><h2 id="editor-source">Product source</h2><p>Record where the values came from and retain the available capture evidence.</p>
                    <div class="fields">{source}{Field("sourceUrl", "Source page URL", 2048, "Required for a cited web page; optional for a label photo")}</div>
                    <details {(new[] { "barcodeMatch", "labelReader", "appVersion" }.Any(key =>
                        errors?.ContainsKey(key) == true || !string.IsNullOrEmpty(fields.GetValueOrDefault(key))) ? "open" : "")}>
                        <summary>Capture details</summary><div class="fields">{match}{reader}{Field("appVersion", "App version", 40)}</div>
                    </details>
                </section>
                <section class="panel editor-section nutrition-preview" aria-label="Nutrition insights preview">
                    <h2>Nutrition insights preview</h2>
                    <p data-nutrition-status role="status"></p>
                    <div data-nutrition-preview-result>{AdminNutritionPreview.FromFields(fields, active ?? comparison, draft is null ? null : ProductRules.Read(draft.Document))}</div>
                    <button type="button" data-nutrition-recalculate hidden>Recalculate preview</button>
                    <noscript><p>Preview reflects the loaded values. Save the draft and reopen it to recalculate; no automatic approval.</p></noscript>
                </section>
                {(reason.Length == 0 ? "" : $"""<section class="panel editor-section" aria-labelledby="editor-reason"><h2 id="editor-reason">Change history</h2><p>Explain the correction for the audit record.</p>{reason}</section>""")}
                <div class="actions editor-actions" data-admin-action-bar><p class="action-hint">{(draft is not null || newDraft ? "Saving a draft does not publish it." : "Saving publishes a catalog version.")}</p><div class="action-buttons"><a class="button text-button" href="{ReviewLink(back)}">Cancel</a><button class="primary">{save}</button>{approve}</div></div>
            </form>
            {Status(active, history, canDelete)}
            """, errors?.Count > 0 ? 400 : 200);
    }

    private static string Status(ProductVersion? active, CatalogRevision[]? history, bool canDelete)
    {
        if (active is null || history is null)
            return "";
        var barcode = active.Product.Barcode ?? "";
        var safeBarcode = Uri.EscapeDataString(barcode);
        var action = active.Retired ? "Restore" : "Retire";
        var delete = canDelete ? $"""<a class="button text-button danger-link" href="/admin/catalog/{safeBarcode}/delete">Permanently delete…</a>""" : "";
        var revisions = history.Select(row => $"""
            <tr><td>Version {row.Version}</td><td>{AvailabilityBadge(row.Retired)}</td><td>{Date(row.CreatedAt)}</td>
            <td><details><summary>View version {row.Version}</summary>{Facts(ProductRules.Read(row.Document), null)}</details></td></tr>
            """);
        return $"""
            <section class="panel"><h2>Catalog availability</h2>
                <form method="post" action="/admin/catalog/{safeBarcode}/status">
                    <input type="hidden" name="version" value="{active.Version}">
                    <input type="hidden" name="action" value="{action.ToLowerInvariant()}">
                    <label>Reason<input name="reason" required maxlength="300"></label>
                    <label class="check"><input type="checkbox" name="confirm" value="yes" required> Confirm {action.ToLowerInvariant()} for this barcode</label>
                    <div class="actions"><button>{action} product</button>{delete}</div>
                </form>
            </section>
            <section class="panel"><h2>Version history</h2><div class="scroll history"><table><thead><tr><th>Version</th><th>Status</th><th>Created</th><th>Details</th></tr></thead><tbody>{string.Join("", revisions)}</tbody></table></div></section>
            """;
    }

    internal static IResult Delete(ProductVersion product) => Page("Permanently delete product", $"""
        <p class="notice">{H(product.Product.Name)} · {H(product.Product.Barcode)}</p>
        <form class="panel" method="post" action="/admin/catalog/{Uri.EscapeDataString(product.Product.Barcode ?? "")}/delete">
            <p>Deleting removes the product and its versions. The audit log keeps a record of this action.</p>
            <input type="hidden" name="version" value="{product.Version}">
            <label>Type {H(product.Product.Barcode)} to confirm<input name="confirmBarcode" required maxlength="14"></label>
            <label>Reason<input name="reason" required maxlength="300"></label>
            <div class="actions"><button class="danger">Delete permanently</button><a href="/admin/catalog/{Uri.EscapeDataString(product.Product.Barcode ?? "")}">Cancel</a></div>
        </form>
        """);

    internal static IResult Queue(CatalogDraftGroup[] groups, int page, ReviewFilter? filter = null,
        IReadOnlyDictionary<string, AiQueueState>? ai = null)
    {
        filter ??= new();
        var queue = new ReviewQueueContext(filter, page);
        // Browser continuity stores a hash of the canonical filter context,
        // visible catalog row identifiers and geometry, not search text or form contents.
        var contextKey = Convert.ToHexString(System.Security.Cryptography.SHA256.HashData(
            System.Text.Encoding.UTF8.GetBytes(queue.Link("/admin/review"))));
        string Link(string path) => H(queue.Link(path));
        string Option(string value, string label, string selected) =>
            $"""<option value="{H(value)}" {(value == selected ? "selected" : "")}>{H(label)}</option>""";
        var source = Option("", "All sources", filter.Source) + Option("android", "Android app", filter.Source) +
            Option("via_mcp", "MCP", filter.Source) + Option("admin", "Admin", filter.Source);
        var action = Option("", "All actions", filter.Action) + Option("add", "New product", filter.Action) +
            Option("update", "Correction", filter.Action) + Option("retire", "Retirement", filter.Action) +
            Option("restore", "Restore", filter.Action);
        var visibleGroups = groups.Take(ProductCatalog.PageSize).ToArray();
        var eligibleGroups = visibleGroups.Count(group => group.OperatorDrafts.Length > 0);
        var rows = visibleGroups.Select(group =>
        {
            var check = group.OperatorDrafts.Length switch
            {
                0 => """<span class="review-eligibility">Manual review</span>""",
                1 => $"""<label class="draft-selection"><input type="checkbox" name="draft" value="{group.OperatorDrafts[0].Id}" aria-label="Select draft for {H(group.Barcode)}"></label>""",
                _ => $"""
                    <select name="draft" aria-label="Choose one draft for {H(group.Barcode)}">
                    <option value="">Skip</option>
                    {string.Join("", group.OperatorDrafts.Select(draft => $"""<option value="{draft.Id}">{H(draft.Label)}</option>"""))}
                    </select>
                    """,
            };
            var origin = group.Channel switch { "android" => "Android app", "via_mcp" => "MCP", "admin" => "Admin", _ => "Unknown" };
            var safeGroupBarcode = Uri.EscapeDataString(group.Barcode);
            return $"""<tr data-review-row="{H(group.Barcode)}"><td>{check}</td><td class="review-product"><a data-review-open href="{Link($"/admin/review/{safeGroupBarcode}")}">{Show(group.Name)}</a><span class="review-brand">{Show(group.Brand)}</span>{AdminNutritionPreview.Compact(group.ProposedInsights, group.ProposalAction)}</td><td class="mono"><a data-review-open href="{Link($"/admin/review/{safeGroupBarcode}")}">{H(group.Barcode)}</a></td><td>{H(origin)}</td><td>{Badge("check", "schedule", $"{group.Count} pending")}</td><td>{Date(group.Latest)}</td>{(ai is null ? "" : $"<td data-ai-state=\"{H(ai.GetValueOrDefault(group.Barcode)?.State)}\">{AiQueueCell(ai.GetValueOrDefault(group.Barcode))}</td>")}</tr>""";
        });
        var items = groups.Length == 0 ? Notice(filter.Active ? "No drafts match these filters." : "No drafts waiting for review.", "empty") : $"""
            <form method="post" data-review-bulk action="{Link("/admin/review/bulk")}">
                {(eligibleGroups == 0 ? "" : $"""<div class="actions review-bulk-actions" data-bulk-toolbar><div class="bulk-summary"><strong data-bulk-count>{eligibleGroups} eligible product group(s) on this page</strong><p>Select one operator draft per group.</p></div><div class="bulk-controls"><button type="button" class="text-button" data-bulk-clear hidden>Clear selection</button><button type="submit" class="primary" data-bulk-approve>Approve selected drafts</button></div></div>""")}
                <div class="scroll"><table class="review-table"><thead><tr><th scope="col">Bulk approval</th><th scope="col">Product / brand</th><th scope="col">Barcode</th><th scope="col">Source</th><th scope="col">Drafts</th>
                    <th scope="col">Latest submission</th>{(ai is null ? "" : """<th scope="col">AI check</th>""")}</tr></thead><tbody>{string.Join("", rows)}</tbody></table></div>
            </form>
            """;
        return Page("Review queue", $"""
            <div class="heading"><p>Review product changes by barcode. Select one operator draft per barcode for bulk approval.</p><span class="actions">{(ai is null ? "" : $"""<a class="button" data-next-unchecked href="{Link("/admin/review/next-unchecked")}">Next unchecked</a>""")}<a class="button primary" href="{Link("/admin/review/new")}">{Icon("add")}Add draft</a></span></div>
            <form class="filters" data-review-queue="{contextKey}" method="get" action="/admin/review">
                <label class="search">Search by barcode, name or brand<span class="search-field">{Icon("search")}<input type="search" name="q" value="{H(filter.Query)}" maxlength="200"></span></label>
                <label>Source<select name="source">{source}</select></label>
                <label>Action<select name="action">{action}</select></label>
                <button>Search</button><a class="button" href="/admin/review">Clear filters</a>
            </form>
            <div class="review-queue-summary"><strong>{visibleGroups.Length} product group(s) on this page</strong><p>{(filter.Active ? "Filtered results. " : "")}Open a product to review all pending versions.</p></div>
            {items}{Pagination(page, groups.Length > ProductCatalog.PageSize, "/admin/review",
                "&q=" + Uri.EscapeDataString(filter.Query) + "&source=" + Uri.EscapeDataString(filter.Source) + "&action=" + Uri.EscapeDataString(filter.Action))}
            """);
    }

    // WS-14f: the review workbench. A sticky strip with the product and the decision for the
    // selected draft, drafts as server-rendered tabs, a data pane and an assessment pane.
    // Layout only: the POST routes, eligibility, confirmations and receipts are unchanged.
    internal static IResult Review(string barcode, CatalogDraft[] drafts, ProductVersion? current, ReviewQueueContext queue,
        AiReviewContext? ai = null, Guid? selected = null, ReviewNeighbours? neighbours = null)
    {
        string Link(string path) => H(queue.Link(path));
        neighbours ??= ReviewNeighbours.None;
        var draft = drafts.FirstOrDefault(row => row.Id == selected) ?? drafts[0];
        var product = ProductRules.Read(draft.Document);
        var origin = Origin(draft.Channel);
        var changed = draft.BaseVersion != (current?.Version ?? 0);
        var edit = draft.Action == "retire" ? "" :
            $"""<a class="button" href="{Link($"/admin/review/{barcode}/edit/{draft.Id}")}">Edit before approving</a>""";
        var blocked = changed
            ? $"""<p class="result-notice error" role="alert" id="approval-blocked-{draft.Id}">{Icon("report")}<span>The current version changed after this draft was submitted. Review the current version and prepare a new draft before approving.</span></p>"""
            : "";
        var previous = neighbours.Previous is null
            ? """<span class="button review-step" aria-disabled="true">Previous</span>"""
            : $"""<a class="button review-step" data-review-previous href="{H(neighbours.PreviousLink(queue.Filter))}">Previous</a>""";
        var next = neighbours.Next is null
            ? """<span class="button review-step" aria-disabled="true">Next</span>"""
            : $"""<a class="button review-step" data-review-next href="{H(neighbours.NextLink(queue.Filter))}">Next</a>""";
        var nextUnchecked = ai is null ? "" :
            $"""<a class="button review-step" data-next-unchecked href="{H(queue.Link("/admin/review/next-unchecked") + (queue.Link("").Contains('?') ? "&" : "?") + "after=" + barcode)}">Next unchecked</a>""";
        var pack = string.Join(" · ", new[] { product.Quantity, product.Basis is null ? null : "per 100 " + product.Basis }
            .Where(part => !string.IsNullOrEmpty(part)));
        var strip = $"""
            <header class="review-strip" data-review-strip>
                <div class="review-strip-product">
                    <div class="review-strip-meta">{CopyBarcode(barcode)}{Source(product.Source)}{(current is null ? Badge("check", "add", "New product") : "")}<span>{drafts.Length} pending {(drafts.Length == 1 ? "draft" : "drafts")}</span></div>
                    <h2>{Show(product.Name)}</h2>
                    <p>{Show(product.Brand)}{(pack.Length == 0 ? "" : " · " + H(pack))}</p>
                </div>
                <nav class="review-strip-nav" aria-label="Review queue"><a class="button review-step" href="{Link("/admin/review")}">Back to review queue</a>{previous}{next}{nextUnchecked}</nav>
                <form class="review-strip-actions" data-admin-action-bar aria-label="Decision for {H(origin)}, draft {draft.Id}" method="post" action="{Link($"/admin/review/{barcode}/approve/{draft.Id}")}">
                    <p class="review-decision-context">Decision · {H(origin)} · {Date(draft.CreatedAt)}</p>
                    <button class="primary" {(changed ? $"""disabled aria-describedby="approval-blocked-{draft.Id}" """ : "")}>Approve</button>
                    {edit}
                    <a class="button text-button danger-link" href="{Link($"/admin/review/{barcode}/delete/{draft.Id}")}">Delete draft</a>
                    <details class="review-overflow"><summary class="button">More</summary><div class="review-overflow-menu"><a class="button text-button danger-link" href="{Link($"/admin/review/{barcode}/reject")}">Reject all drafts for this barcode…</a></div></details>
                </form>
                <p class="review-keys" data-review-keys hidden>{(ai is null ? "Keys: j next product, k previous product." : "Keys: j next product, k previous product, n next unchecked, c check with AI.")}</p>
            </header>
            """;
        var tabItems = drafts.Select(row =>
        {
            var state = AiTabState(ai, row);
            var currentTab = row.Id == draft.Id ? " aria-current=\"page\"" : "";
            var note = state.Length == 0 ? "" : $"<small>{H(state)}</small>";
            return $"""<a class="review-tab" data-review-tab href="{H(queue.DraftLink(barcode, row.Id))}"{currentTab}><strong>{H(Submitter(row.Channel))}</strong><span>{Date(row.CreatedAt)}</span>{note}</a>""";
        });
        var tabs = drafts.Length < 2 ? "" :
            $"""<nav class="review-tabs" aria-label="Pending drafts">{string.Join("", tabItems)}</nav>""";
        var data = $"""
            <section class="review-pane review-data" data-review-data data-review-proposal aria-label="Product data">
                <p>{Badge("check", "schedule", "Pending")} {Badge("neutral", draft.Channel == "via_mcp" ? "link" : "fact_check", origin)} · {H(draft.Action)} · {Date(draft.CreatedAt)}</p>
                {(draft.Reason is null ? "" : $"<p>{H(draft.Reason)}</p>")}
                {WorkbenchFacts(product, current?.Product, CitedValues(ai, draft))}
                {FieldSourceList(product)}
            </section>
            """;
        var assessment = $"""
            <section class="review-pane review-assessment" data-review-assessment aria-label="Assessment">
                {AiCheckSection(barcode, draft, ai, queue)}
                {RuleChecks(product, draft.Action)}
                <section class="comparison-section review-nutrition"><h3>Nutrition assessment</h3>{AdminNutritionPreview.Proposal(product, current, action: draft.Action, noBaselineNote: false)}{(current is null ? "" : $"<details class=\"review-current-assessment\"><summary>Current approved version {current.Version}</summary>{AdminNutritionPreview.Approved(current)}</details>")}</section>
            </section>
            """;
        return Page($"Review {barcode}", $"""
            <div class="review-workbench" data-review-workbench>
                {strip}{tabs}{blocked}
                <div class="review-panes">{data}{assessment}</div>
            </div>
            """);
    }

    private static string Origin(string channel) => channel switch
    {
        "via_mcp" => "MCP proposal",
        "admin" => "Admin draft",
        _ => "Android submission",
    };

    private static string Submitter(string channel) => channel switch
    {
        "via_mcp" => "MCP",
        "admin" => "Operator",
        _ => "Android",
    };

    // WS-14f-3: the AI state of one draft for its tab: not checked, n flags, stale or failed.
    private static string AiTabState(AiReviewContext? ai, CatalogDraft draft)
    {
        if (ai is null || draft.Action == "retire")
            return "";
        var check = ai.Checks.GetValueOrDefault(draft.Id);
        if (check is null)
            return ai.HasStale ? "Not checked or stale" : "Not checked";
        if (check.Outcome == "pending")
            return "Check unconfirmed";
        if (check.Outcome != "ok" || AiCheckResult.Read(check.Result) is not { } result)
            return "Check failed";
        return result.Flags.Length == 1 ? "1 flag" : $"{result.Flags.Length} flags";
    }

    // AV-13: the values Claude found on cited pages for this draft's latest check, by nutrient.
    private static IReadOnlyDictionary<string, string>? CitedValues(AiReviewContext? ai, CatalogDraft draft)
    {
        if (ai?.Checks.GetValueOrDefault(draft.Id) is not { Outcome: "ok" } check || AiCheckResult.Read(check.Result) is not { } result)
            return null;
        return result.Suggestions.GroupBy(suggestion => suggestion.Field, StringComparer.Ordinal)
            .ToDictionary(group => group.Key, group => string.Join(" / ", group.Select(suggestion =>
                suggestion.Value.ToString("0.###", CultureInfo.InvariantCulture)).Distinct()), StringComparer.Ordinal);
    }

    // WS-14f-4: product fields in a compact grid, nutrients in one dense table with the draft,
    // the current approved value and, after a check, the cited value. Changed rows come first
    // and are labelled; every unchanged field stays visible (WS-14c).
    private static string WorkbenchFacts(ProductData product, ProductData? baseline, IReadOnlyDictionary<string, string>? cited)
    {
        var fields = AdminForm.ValuesFor(product);
        var original = baseline is null ? null : AdminForm.ValuesFor(baseline);
        (string Key, string Name, string? Value, string? Prior, bool Changed) Row((string Key, string Name) field)
        {
            var value = fields.GetValueOrDefault(field.Key);
            var prior = original?.GetValueOrDefault(field.Key);
            return (field.Key, field.Name, value, prior,
                original is not null && !string.Equals(value ?? "", prior ?? "", StringComparison.Ordinal));
        }
        bool Present((string Key, string Name, string? Value, string? Prior, bool Changed) row) =>
            !string.IsNullOrEmpty(row.Value) || !string.IsNullOrEmpty(row.Prior) || cited?.ContainsKey(row.Key) == true;
        var productRows = ProductFields.Where(field => field.Key != "barcode").Select(Row).Where(Present)
            .OrderByDescending(row => row.Changed).ToArray();
        var nutrientRows = ProductRules.Nutrients.Select(n => Row((n.Key, $"{n.Label} ({n.Symbol})"))).Where(Present)
            .OrderByDescending(row => row.Changed).ToArray();
        var count = productRows.Count(row => row.Changed) + nutrientRows.Count(row => row.Changed);
        var summary = original is null ? "" : $"""<p class="change-summary" data-change-summary>{count} changed field(s)</p>""";
        var grid = string.Join("", productRows.Select(row => $"""
            <div class="{(row.Changed ? "changed" : "")}">
            <dt>{H(row.Name)}{(row.Changed ? "<small class=\"field-change-label\">Changed</small>" : "")}</dt>
            <dd>{(row.Key == "source" ? Source(row.Value) : row.Key == "sourceUrl" && !string.IsNullOrEmpty(row.Value) ? $"<span class=\"review-url\">{H(row.Value)}</span>" : Show(row.Value))}
            {(row.Changed ? $"<small>Previously {Show(row.Prior)}</small>" : "")}</dd></div>
            """));
        var currentHead = original is null ? "" : """<th scope="col" data-review-current>Current</th>""";
        var citedHead = cited is null ? "" : """<th scope="col" data-review-cited>Cited</th>""";
        var body = string.Join("", nutrientRows.Select(row => $"""
            <tr class="{(row.Changed ? "changed" : "")}"><th scope="row">{H(row.Name)}{(row.Changed ? "<small class=\"field-change-label\">Changed</small>" : "")}</th>
            <td>{Show(row.Value)}</td>{(original is null ? "" : $"<td>{(row.Changed ? "Previously " + Show(row.Prior) : Show(row.Prior))}</td>")}{(cited is null ? "" : $"<td>{(cited.GetValueOrDefault(row.Key) is { } value ? H(value) : "—")}</td>")}</tr>
            """));
        var table = nutrientRows.Length == 0 ? "" : $"""
            <div class="scroll review-nutrients-scroll"><table class="review-nutrients" data-review-nutrients><thead><tr><th scope="col">Nutrient</th><th scope="col">Draft</th>{currentHead}{citedHead}</tr></thead><tbody>{body}</tbody></table></div>
            """;
        return $"""{summary}<dl class="facts review-fields">{grid}</dl>{table}""";
    }

    internal static IResult DeleteDraftConfirmation(CatalogDraft draft, ReviewQueueContext queue, string? reason = null, string? error = null) => Page("Delete draft", $"""
        {(error is null ? "" : Notice(error, "error"))}
        <form class="panel" method="post" action="{H(queue.Link($"/admin/review/{draft.Barcode}/delete/{draft.Id}"))}">
            <h2>{H(ProductRules.Read(draft.Document).Name)}</h2>
            <p>Delete this pending draft for {H(draft.Barcode)}. The approved catalog is not changed.</p>
            <label>Reason<input name="reason" required maxlength="300" value="{H(reason)}"></label>
            <label class="check"><input name="confirm" type="checkbox" value="yes" required> Confirm deletion</label>
            <div class="actions"><button class="danger">Delete this draft</button><a class="button text-button" href="{H(queue.Link($"/admin/review/{draft.Barcode}"))}">Cancel</a></div>
        </form>
        """, error is null ? 200 : 400);

    internal static IResult RejectConfirmation(string barcode, int count, ReviewQueueContext queue, string? reason = null, string? error = null) => Page("Reject group", $"""
        {(error is null ? "" : Notice(error, "error"))}
        <form class="panel" method="post" action="{H(queue.Link($"/admin/review/{barcode}"))}">
            <h2>{H(barcode)} · {count} pending</h2>
            <p>Reject all pending drafts for this barcode. The approved catalog is not changed.</p>
            <label>Reason<input name="reason" maxlength="300" required value="{H(reason)}"></label>
            <label class="check"><input name="reject" type="checkbox" value="yes" required> Confirm rejection of all pending drafts</label>
            <div class="actions"><button class="danger">Reject all drafts for this barcode</button><a class="button text-button" href="{H(queue.Link($"/admin/review/{barcode}"))}">Cancel</a></div>
        </form>
        """, error is null ? 200 : 400);

    private static string Facts(ProductData product, ProductData? baseline)
    {
        var fields = AdminForm.ValuesFor(product);
        var original = baseline is null ? null : AdminForm.ValuesFor(baseline);
        var members = ProductFields.Concat(ProductRules.Nutrients.Select(n => (Key: n.Key, Name: $"{n.Label} ({n.Symbol})")));
        var compared = members.Where(field => !string.IsNullOrEmpty(fields.GetValueOrDefault(field.Key)) ||
                !string.IsNullOrEmpty(original?.GetValueOrDefault(field.Key)))
            .Select(field =>
            {
                var value = fields.GetValueOrDefault(field.Key);
                var prior = original?.GetValueOrDefault(field.Key);
                var changed = original is not null && !string.Equals(value ?? "", prior ?? "", StringComparison.Ordinal);
                return (Field: field, Value: value, Prior: prior, Changed: changed);
            }).OrderByDescending(row => row.Changed).ToArray();
        var values = compared.Select(row => $"""
            <div class="{(row.Changed ? "changed" : "")}">
            <dt>{H(row.Field.Name)}{(row.Changed ? "<small class=\"field-change-label\">Changed</small>" : "")}</dt>
            <dd>{(row.Field.Key == "source" ? Source(row.Value) : Show(row.Value))}
            {(row.Changed ? $"<small>Previously {Show(row.Prior)}</small>" : "")}</dd></div>
            """);
        var summary = original is null ? "" : $"""<p class="change-summary" data-change-summary>{compared.Count(row => row.Changed)} changed field(s)</p>""";
        return $"""{summary}<dl class="facts">{string.Join("", values)}</dl>""";
    }

    internal static IResult Problem(string message, int status) =>
        ProblemPage("Catalog action could not complete", message, status, "/admin", "Back to overview");

    internal static IResult ReviewProblem(string message, int status, ReviewQueueContext queue) =>
        ProblemPage("Review action could not complete", message, status, queue.Link("/admin/review"), "Back to review queue");

    internal static IResult AccessProblem(int status) => status == 401
        ? ProblemPage("Sign-in required", "Sign in through Cloudflare Access to open the operator console.", status, "/admin", "Return to admin")
        : ProblemPage("Access denied", "This account or request is not authorized for the operator console.", status, "/", "Back to site");

    private static IResult ProblemPage(string title, string message, int status, string href, string label) =>
        Results.Content($"""
            <!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
            <meta name="robots" content="noindex"><title>{H(title)} · Ahaarly Admin</title>
            <link rel="icon" href="/assets/ahaarly.svg" type="image/svg+xml">
            <link rel="stylesheet" href="/assets/catalog-admin.css"></head>
            <body class="problem-page"><main class="panel problem"><img src="/assets/ahaarly.svg" alt="" width="52" height="52">
            <p>Ahaarly Admin</p><h1>{H(title)}</h1>{Notice(message, "error")}
            <a class="button primary" href="{H(href)}">{H(label)}</a></main></body></html>
            """, "text/html; charset=utf-8", statusCode: status);

    internal static IResult Reports(AiReplyReport[] reports, int page)
    {
        // Review list (spec 29 "Review lists"): one compact row per report; opening it shows the full text and form.
        var cards = reports.Take(50).Select(row => $"""
            <details class="review-row"><summary>
                <span class="report-cell"><small>Reported</small>{Date(row.CreatedAt)}</span>
                <span class="report-cell"><small>Reason</small><strong title="{H(row.Reason)}">{H(row.Reason)}</strong></span>
                <span class="report-cell"><small>Model</small>{Show(row.Model)}</span>
                <span class="report-cell"><small>App</small>{H(row.AppVersion)}</span>
                <span class="report-cell report-preview">{H(row.Reply)}</span></summary>
            <div class="report-body">
            <dl class="operations-meta"><div><dt>Reference</dt><dd><code>{row.Id}</code></dd></div><div><dt>Prompt</dt><dd>{Show(row.PromptVersion)}</dd></div></dl>
            <section class="report-evidence"><h3>Reported assistant reply</h3><pre>{H(row.Reply)}</pre><h3>Reporter comment</h3><p>{Show(row.Comment)}</p></section>
            <form method="post" action="/admin/reports/{row.Id}">
                <label>Review note<textarea name="note" maxlength="500" required rows="3"></textarea><small>Record the review outcome without credentials.</small></label>
                <div class="actions" data-admin-action-bar><button class="primary">Mark reviewed</button></div>
            </form></div></details>
            """);
        return Page("AI reply reports", $"""
            <section class="operations-summary"><h2>Pending reports</h2><p>{Math.Min(50, reports.Length)} report(s) on this page · oldest first.</p></section>
            {(reports.Length == 0 ? Notice("No pending reports.", "empty") : $"""<div class="review-list">{string.Join("", cards)}</div>""")}
            {Pagination(page, reports.Length > 50, "/admin/reports")}
            """);
    }

    // WS-03/07: render shared chrome only after the existing access filter authorizes the request.
    private static IResult Page(string title, string body, int code = 200) => new ConsolePage(title, body, code);

    private sealed class ConsolePage(string title, string body, int code) : IResult
    {
        public async Task ExecuteAsync(HttpContext http)
        {
            var db = http.RequestServices.GetRequiredService<CatalogDb>();
            var pending = await db.Drafts.AsNoTracking().CountAsync(row => row.ReviewedAt == null, http.RequestAborted);
            var path = http.Request.Path;
            var current = path.StartsWithSegments("/admin/hosted-ai/overview") ? "hosted-ai-overview"
                : path.StartsWithSegments("/admin/catalog-demand") ? "demand"
                : path.StartsWithSegments("/admin/catalog") ? "catalog"
                : path.StartsWithSegments("/admin/review") ? "review"
                : path.StartsWithSegments("/admin/learning") ? "learning"
                : path.StartsWithSegments("/admin/reports") ? "reports"
                : path.StartsWithSegments("/admin/vouchers") ? "vouchers"
                : path.StartsWithSegments("/admin/users") ? "users"
                : path.StartsWithSegments("/admin/settings/hosted-ai") ? "hosted-ai"
                : path.StartsWithSegments("/admin/settings/ai") ? "ai"
                : path.StartsWithSegments("/admin/account-deletions") ? "deletions" : "home";
            var email = AdminAccess.Actor(http);
            var local = email.Split('@')[0].Split(new[] { '.', '-', '_' }, StringSplitOptions.RemoveEmptyEntries);
            var initials = string.Concat(local.Take(2).Select(part => char.ToUpperInvariant(part[0])));
            if (initials.Length == 0) initials = "A";
            var version = typeof(AdminViews).Assembly.GetCustomAttribute<AssemblyInformationalVersionAttribute>()?.InformationalVersion
                ?? typeof(AdminViews).Assembly.GetName().Version?.ToString() ?? "unknown";
            var description = current switch
            {
                "catalog" => "Find, add and maintain packaged foods.",
                "demand" => "Prioritize evidence-backed sourcing for observed catalog misses.",
                "review" => "Review submitted product changes against the current catalog.",
                "learning" => "Review inactive AI learning proposals and evaluation evidence.",
                "reports" => "Review reported assistant replies.",
                "vouchers" => "Create and manage hosted AI credit vouchers.",
                "users" => "Review account balances and hosted AI usage.",
                "hosted-ai" => "Manage the production Anthropic credential for hosted AI.",
                "hosted-ai-overview" => "Review hosted AI credit, request and provider cost totals.",
                "ai" => "Manage your own key for checking drafts with AI.",
                "deletions" => "Manage verified account deletion requests.",
                _ => "Manage packaged foods available to barcode scans.",
            };
            var words = title.Split(' ', 2);
            var heading = H(words[0]) + (words.Length > 1 ? $" <span>{H(words[1])}</span>" : "");
            var count = pending > 0 ? $"<span class=\"nav-count\" aria-hidden=\"true\">{pending:N0}</span>" : "";
            string Nav(string key, string href, string label, string icon, string suffix = "") =>
                $"""<a href="{href}" {(key == current ? "aria-current=\"page\"" : "")} aria-label="{H(label)}">{Icon(icon)}<span>{H(label)}</span>{suffix}</a>""";
            var html = $"""
                <!doctype html>
                <html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
                <meta name="robots" content="noindex"><title>{H(title)} · Ahaarly Admin</title>
                <link rel="icon" href="/assets/ahaarly.svg" type="image/svg+xml">
                <link rel="stylesheet" href="/assets/catalog-admin.css">
                <script src="/assets/catalog-admin-actions.js" defer></script></head>
                <body><a class="skip" href="#content">Skip to content</a><div class="console">
                <aside class="sidebar"><a class="brand" href="/admin" aria-label="Ahaarly Admin home">
                    <img src="/assets/ahaarly.svg" width="34" height="34" alt=""><span>Ahaarly<small>Admin</small></span></a>
                    <nav aria-label="Admin"><span class="nav-label">Catalog</span>
                    {Nav("home", "/admin", "Overview", "dashboard")}
                    {Nav("catalog", "/admin/catalog", "Product catalog", "inventory_2")}
                    {Nav("review", "/admin/review", "Review queue", "fact_check", count)}
                    {Nav("demand", "/admin/catalog-demand", "Catalog demand", "barcode_scanner")}
                    {Nav("ai", "/admin/settings/ai", "AI check settings", "key")}
                    <span class="nav-label">Reports</span>
                    {Nav("reports", "/admin/reports", "AI reply reports", "report")}
                    {Nav("learning", "/admin/learning", "AI learning", "school")}
                    <span class="nav-label">Hosted AI</span>
                    {Nav("hosted-ai-overview", AdminHostedAiOverviewEndpoints.Path, "Hosted AI overview", "analytics")}
                    {Nav("users", "/admin/users", "Hosted AI users", "group")}
                    {Nav("vouchers", "/admin/vouchers", "Vouchers", "confirmation_number")}
                    {Nav("hosted-ai", "/admin/settings/hosted-ai", "Hosted AI settings", "settings")}
                    <span class="nav-label">Accounts</span>
                    {Nav("deletions", "/admin/account-deletions", "Account deletions", "delete")}
                    </nav>
                </aside>
                <header class="band"><div><h1>{heading}</h1><p>{H(description)}</p></div>
                    <details class="account"><summary class="avatar" aria-label="Account menu for {H(email)}" title="{H(email)}">{H(initials)}</summary>
                    <div class="account-menu"><p class="account-email"><span>Signed in as</span><strong>{H(email)}</strong></p>
                    <a href="/">{Icon("arrow_back")}Back to site</a><hr>
                    <a href="/cdn-cgi/access/logout">{Icon("logout")}Sign out</a></div></details></header>
                <main id="content" tabindex="-1"><div class="content">{(ResultNotice(http) is { Length: > 0 } receipt ? $"<div data-action-receipt>{receipt}</div>" : "")}{body}</div></main>
                <footer class="status-bar" title="Ahaarly Admin · API {H(version)}">Ahaarly Admin <span aria-hidden="true">·</span> API {H(version)}</footer>
                </div></body></html>
                """;
            await Results.Content(Versioned(http, html), "text/html; charset=utf-8", statusCode: code).ExecuteAsync(http);
        }
    }

    // UC-10: the CDN and browsers cache these files for hours; a stamp from the served file's
    // modified time makes every release a new URL.
    private static string Versioned(HttpContext http, string html)
    {
        var files = http.RequestServices.GetRequiredService<IWebHostEnvironment>().WebRootFileProvider;
        foreach (var asset in new[] { "catalog-admin.css", "catalog-admin-actions.js", "admin-icons.svg" })
        {
            var modified = files.GetFileInfo("assets/" + asset).LastModified;
            var stamp = modified == default ? "0" : modified.ToUnixTimeSeconds().ToString(System.Globalization.CultureInfo.InvariantCulture);
            html = html.Replace("/assets/" + asset, $"/assets/{asset}?v={stamp}", StringComparison.Ordinal);
        }
        return html;
    }

    // WS-10: only the already-visible catalog GTIN is eligible, never account IDs or private values.
    private static string CopyBarcode(string barcode) =>
        $"""<div class="admin-copy"><span>Barcode <code class="admin-copy-value">{H(barcode)}</code></span></div>""";

    private static string Icon(string name) =>
        $"""<svg class="icon" aria-hidden="true" focusable="false"><use href="/assets/admin-icons.svg#{name}"></use></svg>""";

    private static string Pagination(int page, bool next, string path, string query = "")
    {
        var prevLink = page > 1 ? Link(page - 1, "Previous") : "";
        var nextLink = next ? Link(page + 1, "Next") : "";
        return page == 1 && !next ? "" :
            $"""<nav class="actions" aria-label="Pages">{prevLink}<span>Page {page}</span>{nextLink}</nav>""";

        string Link(int number, string label) => $"""<a class="button" href="{H($"{path}?page={number}{query}")}">{label}</a>""";
    }

    private static string H(string? value) => WebUtility.HtmlEncode(value ?? "");
    private static string Show(string? value) => string.IsNullOrEmpty(value) ? "—" : H(value);
    private static string Date(DateTimeOffset value) => value.ToString("dd MMM yyyy HH:mm 'UTC'", CultureInfo.InvariantCulture);
    private static string Badge(string tone, string icon, string label) =>
        $"""<span class="tag {tone}">{Icon(icon)}{H(label)}</span>""";

    private static string AvailabilityBadge(bool retired) => retired
        ? Badge("neutral", "visibility_off", "Retired · hidden")
        : Badge("good", "check_circle", "Approved");

    private static string Source(string? source) => source switch
    {
        "label_photo" => Badge("neutral", "photo_camera", "Label photo"),
        "web_search" => Badge("neutral", "link", "Cited web page"),
        _ => Badge("neutral", "report", "Source unspecified"),
    };

    private static string Notice(string message, string kind, string? icon = null)
    {
        var glyph = icon ?? (kind == "error" ? "report" : kind == "empty" ? "inventory_2" : "check_circle");
        var role = kind == "error" ? "alert" : "status";
        return $"""<p class="result-notice {kind}" role="{role}">{Icon(glyph)}<span>{H(message)}</span></p>""";
    }

    // Called only on the committed/no-change branch of an authorized native POST.
    internal static IResult RedirectNotice(string path, string code) => new ReceiptRedirect(path, code);

    private sealed class ReceiptRedirect(string path, string code) : IResult
    {
        public Task ExecuteAsync(HttpContext http)
        {
            var token = http.RequestServices.GetRequiredService<AdminActionReceipts>()
                .Issue(AdminAccess.Actor(http), path, code);
            return Results.Redirect(path + (path.Contains('?') ? "&receipt=" : "?receipt=") + token).ExecuteAsync(http);
        }
    }

    private static string ResultNotice(HttpContext http)
    {
        var code = AdminActionReceipts.Consume(http);
        if (code is null) return "";
        var path = http.Request.Path.Value?.TrimEnd('/') ?? "";
        var product = path.StartsWith("/admin/catalog/", StringComparison.Ordinal) &&
            path["/admin/catalog/".Length..].Length == 14 && path["/admin/catalog/".Length..].All(char.IsAsciiDigit);
        var group = path.StartsWith("/admin/review/", StringComparison.Ordinal) &&
            path["/admin/review/".Length..].Length == 14 && path["/admin/review/".Length..].All(char.IsAsciiDigit);
        return code switch
        {
            "admission-completed" when path == "/admin" => Notice("Waiting accounts were admitted. See current account counts.", "success"),
            "admission-unchanged" when path == "/admin" => Notice("No accounts were admitted. Check the available slots and waitlist.", "info", "info"),
            "already-exists" when product => Notice("This product already exists. No new product was published.", "info", "inventory_2"),
            "product-published" when product => Notice("Product published.", "success"),
            "version-saved" when product => Notice("New product version saved.", "success"),
            "product-retired" when product => Notice("Product retired and hidden from lookups.", "success"),
            "product-restored" when product => Notice("Product restored.", "success"),
            "product-deleted" when path == "/admin/catalog" => Notice("Product permanently deleted.", "success"),
            "draft-added" when group => Notice("Draft saved to the review queue.", "success"),
            "draft-saved" when group => Notice("Revised draft saved.", "success"),
            "draft-deleted" when path == "/admin/review" || group => Notice("Draft deleted.", "success"),
            "draft-approved" when path == "/admin/review" || group => Notice("Draft approved.", "success"),
            "drafts-approved" when path == "/admin/review" => Notice("Selected drafts approved.", "success"),
            "group-rejected" when path == "/admin/review" || group => Notice("Group rejected.", "success", "block"),
            "learning-reviewed" when path == "/admin/learning" => Notice("Learning review recorded. No runtime change was made.", "success"),
            "hosted-limits-saved" when path == AdminHostedAiConfigEndpoints.LimitsPath => Notice("New settings version saved.", "success"),
            "hosted-rates-saved" when path == AdminHostedAiConfigEndpoints.RatesPath => Notice("New rate card version saved.", "success"),
            "integrity-settings-saved" when path == AdminPlayIntegrityEndpoints.Path => Notice("New integrity settings version saved.", "success"),
            "billing-settings-saved" when path == AdminPlayBillingEndpoints.Path => Notice("New Play Billing settings version saved.", "success"),
            "billing-packs-saved" when path == AdminPlayBillingEndpoints.Path => Notice("New credit pack table version saved.", "success"),
            "billing-refunds-checked" when path == AdminPlayBillingEndpoints.Path => Notice("Refunds checked with Google Play.", "success"),
            "billing-refunds-failed" when path == AdminPlayBillingEndpoints.Path => Notice("Refunds could not be checked with Google Play. The reason is shown below.", "error"),
            "hosted-key-saved" when path == AdminHostedAiEndpoints.Path => Notice("Hosted AI key verified and saved.", "success"),
            "hosted-key-removed" when path == AdminHostedAiEndpoints.Path => Notice("Hosted AI key removed. Hosted AI is paused.", "success"),
            "hosted-key-absent" when path == AdminHostedAiEndpoints.Path => Notice("No hosted AI key was set.", "info"),
            "voucher-revoked" when path == AdminVoucherEndpoints.Path => Notice("Voucher revoked. Previously granted credits are unchanged.", "success"),
            "credit-adjusted" when path.StartsWith("/admin/users/", StringComparison.Ordinal) => Notice("Credit adjustment recorded.", "success"),
            "user-access-updated" when path.StartsWith("/admin/users/", StringComparison.Ordinal) => Notice("Account access updated.", "success"),
            "report-reviewed" when path == "/admin/reports" => Notice("Report marked reviewed.", "success"),
            "ai-key-saved" when path == AdminAiEndpoints.SettingsPath => Notice("API key checked and saved.", "success"),
            "ai-key-replaced" when path == AdminAiEndpoints.SettingsPath => Notice("API key checked and replaced.", "success"),
            "ai-key-removed" when path == AdminAiEndpoints.SettingsPath => Notice("API key removed.", "success"),
            "ai-model-saved" when path == AdminAiEndpoints.SettingsPath => Notice("Model saved.", "success"),
            "ai-check-done" when group => Notice("AI check finished. Its result is shown on the draft.", "success"),
            "ai-check-failed" when group => Notice("The AI check did not finish. The reason is shown on the draft.", "error"),
            "ai-applied" when group => Notice("The selected values were applied as a new draft revision. Review it, then approve it as usual.", "success"),
            "no-unchecked" when path == "/admin/review" => Notice("No unchecked drafts in this view.", "info", "fact_check"),
            _ => "",
        };
    }
}

internal sealed record AccountDeletionReview(Guid Id, string Email, DateTimeOffset RequestedAt);
