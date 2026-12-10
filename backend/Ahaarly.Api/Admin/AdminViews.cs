using System.Globalization;
using System.Net;
using System.Text;
using Ahaarly.Api.Catalog;
using Ahaarly.Api.Identity;

namespace Ahaarly.Api.Admin;

internal static class AdminViews
{
    private static readonly (string Key, string Name)[] ProductFields =
    [
        ("barcode", "Barcode"), ("name", "Product name"), ("brand", "Brand"),
        ("quantity", "Pack quantity"), ("basis", "Per-100 basis"), ("servingSize", "Serving size"),
        ("ingredients", "Ingredients"), ("fssaiLicense", "FSSAI licence number"),
        ("source", "Source"), ("sourceUrl", "Source page URL"), ("barcodeMatch", "Barcode in photo"),
        ("labelReader", "Label reading method"), ("appVersion", "App version"),
    ];

    internal static IResult Home(AdminStats stats, AccountCapacity capacity)
    {
        var counts = stats.Lookups.Outcomes;
        return Page("Overview", $"""
            <div class="heading"><div><h1>Overview</h1><p>Manage packaged foods available to barcode scans.</p></div>
            <a class="button primary" href="/admin/catalog/new">Add product</a></div>
            <section class="metrics">
                {Metric("Approved products", stats.ApprovedProducts, "/admin/catalog")}
                {Metric("Pending drafts", stats.PendingDrafts, "/admin/review")}
            </section>
            <section class="panel"><h2>Barcode lookups</h2>
                <dl class="metrics">
                    {Metric("My Foods", counts["MyFoods"])}{Metric("Ahaarly catalog", counts["Catalog"])}
                    {Metric("No match", counts["Missing"])}{Metric("Catalog unavailable", counts["Unavailable"])}
                </dl>
            </section>
            <section class="panel"><h2>Accounts</h2>
                <dl class="metrics">{Metric("Account cap", capacity.Cap)}
                {Metric("Admitted active accounts", capacity.Active)}
                {Metric("Waitlisted accounts", capacity.Waiting)}
                {Metric("Total users", stats.TotalUsers)}
                {Metric("Active in the last 30 days", stats.ActiveUsersLast30Days)}
                {Metric("Active sessions", stats.ActiveSessions)}</dl>
                <p>Change Accounts__Cap on the VM to make more slots available. Existing admitted accounts are not displaced.</p>
                <form method="post" action="/admin/accounts/admit" class="filters">
                    <label>Admit next N<input type="number" name="count" min="1" max="100000" value="1" required></label>
                    <label class="check"><input type="checkbox" name="confirm" value="yes" required> Confirm admission within the cap</label>
                    <button>Admit next</button>
                </form>
            </section>
            """);

        static string Metric(string label, long value, string? href = null) => href is null
            ? $"""<div class="metric"><dt>{H(label)}</dt><dd>{value:N0}</dd></div>"""
            : $"""<a class="metric" href="{href}"><span>{H(label)}</span><strong>{value:N0}</strong></a>""";
    }

    internal static IResult AccountDeletions(IReadOnlyList<AccountDeletionReview> pending)
    {
        var rows = new StringBuilder();
        foreach (var row in pending)
            rows.Append($"""
                <section class="panel"><h2>{H(row.Email)}</h2>
                <p>Requested {H(row.RequestedAt.ToString("u"))} · Reference {row.Id}</p>
                <p>Deletion is irreversible. Copy the verified email for the confirmation message.</p>
                <form action="/admin/account-deletions/{row.Id}" method="post">
                    <label>Type the request reference<input name="confirmReference" required></label>
                    <button class="button" type="submit">Delete account</button>
                </form></section>
                """);
        return Page("Account deletions", $"<h1>Account deletion requests</h1>{(rows.Length == 0 ? "<p>No pending requests.</p>" : rows.ToString())}");
    }

    internal static IResult AccountDeleted(string email) => Page("Account deleted", $"""
        <h1>Account deleted</h1><p>Send the deletion confirmation to the verified address now:
        {H(email)}. The address is not retained in the deletion record.</p>
        <a href="/admin/account-deletions">Return to requests</a>
        """);

    internal static IResult List(CatalogPage result, string query, int page, bool retired)
    {
        var rows = new StringBuilder();
        foreach (var version in result.Products)
        {
            var product = version.Product;
            var status = version.Retired ? """ <small class="tag">Retired</small>""" : "";
            rows.Append($"""
                <tr><td><a href="/admin/catalog/{product.Barcode}">{H(product.Name)}</a>{status}</td>
                <td>{H(product.Barcode)}</td><td>{Show(product.Brand)}</td><td>{Show(product.Quantity)}</td>
                <td>{product.Nutrients?.GetValueOrDefault("kcal"):0.###} / 100 {H(product.Basis)}</td>
                <td>{Source(product.Source)}</td><td>{version.Version}</td><td>{Date(version.UpdatedAt)}</td></tr>
                """);
        }
        var checkedValue = retired ? "checked" : "";
        var table = rows.Length == 0 ? """<p class="empty">No products match this search.</p>""" : $"""
            <div class="scroll"><table>
            <thead><tr><th>Product</th><th>Barcode</th><th>Brand</th><th>Pack</th><th>Energy (kcal)</th>
            <th>Source</th><th>Version</th><th>Last change</th></tr></thead><tbody>{rows}</tbody></table></div>
            """;
        return Page("Catalog", $"""
            <div class="heading"><div><h1>Product catalog</h1><p>Find, add, and maintain packaged foods.</p></div>
            <a class="button primary" href="/admin/catalog/new">Add product</a></div>
            <form class="filters" action="/admin/catalog">
                <label class="search">Search by barcode, name or brand<input type="search" name="q" value="{H(query)}" maxlength="200"></label>
                <label class="check"><input type="checkbox" name="retired" value="1" {checkedValue}> Show retired</label>
                <button>Search</button>
            </form>
            {table}
            {Pagination(page, result.NextPage.HasValue, "/admin/catalog", "&q=" + Uri.EscapeDataString(query) + (retired ? "&retired=1" : ""))}
            """);
    }

    internal static IResult Form(Dictionary<string, string> fields, Dictionary<string, string>? errors = null,
        ProductVersion? active = null, CatalogRevision[]? history = null, bool canDelete = false,
        CatalogDraft? draft = null, int? postedVersion = null, bool newDraft = false)
    {
        var barcode = active?.Product.Barcode ?? draft?.Barcode;
        var title = draft is not null ? "Edit draft" :
            newDraft ? "Add draft" : active is null ? "Add product" : "Edit product";
        var action = draft is not null ? $"/admin/review/{barcode}/edit/{draft.Id}" :
            newDraft ? "/admin/review/new" : active is null ? "/admin/catalog/new" : $"/admin/catalog/{barcode}";
        var back = draft is not null ? $"/admin/review/{barcode}" : newDraft ? "/admin/review" : "/admin/catalog";
        var save = draft is not null || newDraft ? "Save draft" : active is null ? "Publish product" : "Save new version";
        var approve = draft is not null
            ? $"""<button formaction="/admin/review/{barcode}/approve/{draft.Id}" name="edit" value="yes">Save and approve</button>"""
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
            <label><span id="label-{key}">{H(label)}</span><select name="{key}" aria-labelledby="label-{key}">
            {string.Join("", options.Select(option => $"""<option value="{option.Value}" {(option.Value == fields.GetValueOrDefault(key) ? "selected" : "")}>{H(option.Label)}</option>"""))}
            </select>{Error(key)}</label>
            """;
        string NutrientField(CatalogNutrient nutrient) =>
            Field(nutrient.Key, $"{nutrient.Label} ({nutrient.Symbol})", 24, numeric: true);

        var reason = barcode is not null ? Field("reason", "Reason for change", 300) : "";
        var version = active is null ? "" : $"""<input type="hidden" name="version" value="{postedVersion ?? active.Version}">""";
        var basis = Choice("basis", "Values per", ("g", "100 g"), ("ml", "100 mL"));
        var source = Choice("source", "Source", ("", "Select a source"), ("label_photo", "Label photo"), ("web_search", "Cited web page"));
        var match = Choice("barcodeMatch", "Barcode in photo", ("", "Unspecified"), ("matched", "Matched"), ("not_seen", "Not seen"));
        var reader = Choice("labelReader", "Label reading method", ("", "Unspecified"), ("ocr_rules", "On-device OCR"),
            ("claude_text", "Claude (OCR text)"), ("claude_image", "Claude (photo)"));
        var messages = errors?.Count > 0 ? """<p class="alert" role="alert">Check the highlighted fields and try again.</p>""" : "";
        return Page(title, $"""
            <a class="back" href="{back}">Back to {(draft is not null ? "review group" : newDraft ? "review queue" : "catalog")}</a>
            <div class="heading"><div><h1>{title}</h1><p>{(active is null ? "Enter values as printed on the product label or cited page." :
                $"Version {active.Version} · {(active.Retired ? "Retired" : "Active")} · {Date(active.UpdatedAt)}")}</p></div></div>
            {messages}{Error("form")}
            <form method="post" action="{action}">
                {version}
                <section class="panel"><h2>Product details</h2>
                    <div class="fields">
                    {Field("barcode", "Barcode (GTIN)", 14, locked: barcode is not null)}
                    {Field("name", "Product name", 200)}{Field("brand", "Brand", 120)}
                    {Field("quantity", "Pack quantity", 80, "For example, 250 g")}
                    {Field("servingSize", "Serving size", 80, "If printed on the label")}
                    {Field("fssaiLicense", "FSSAI licence number", 14)}
                    </div>
                    <label>Ingredients<textarea name="ingredients" rows="3" maxlength="5000">{H(fields.GetValueOrDefault("ingredients"))}</textarea>{Error("ingredients")}</label>
                </section>
                <section class="panel"><h2>Nutrition</h2><p>Enter energy, protein, carbohydrate and fat. Leave unlisted nutrients blank.</p>
                    <div class="basis">{basis}</div>{Error("nutrients")}
                    <div class="fields nutrients">{string.Join("", requiredFields.Select(NutrientField))}</div>
                    <details {(nutError || otherFields.Any(n => errors?.ContainsKey(n.Key) == true || fields.ContainsKey(n.Key)) ? "open" : "")}>
                        <summary>More nutrients</summary>
                        <div class="fields nutrients">{string.Join("", otherFields.Select(NutrientField))}</div>
                    </details>
                </section>
                <section class="panel"><h2>Product source</h2>
                    <div class="fields">{source}{Field("sourceUrl", "Source page URL", 2048, "Required for a cited web page")}</div>
                    <details {(new[] { "barcodeMatch", "labelReader", "appVersion" }.Any(key =>
                        errors?.ContainsKey(key) == true || !string.IsNullOrEmpty(fields.GetValueOrDefault(key))) ? "open" : "")}>
                        <summary>Capture details</summary><div class="fields">{match}{reader}{Field("appVersion", "App version", 40)}</div>
                    </details>
                </section>
                {reason}
                <div class="actions"><button class="primary">{save}</button>{approve}<a href="{back}">Cancel</a></div>
            </form>
            {Status(active, history, canDelete)}
            """, errors?.Count > 0 ? 400 : 200);
    }

    private static string Status(ProductVersion? active, CatalogRevision[]? history, bool canDelete)
    {
        if (active is null || history is null)
            return "";
        var barcode = active.Product.Barcode;
        var action = active.Retired ? "Restore" : "Retire";
        var delete = canDelete ? $"""<a class="danger-link" href="/admin/catalog/{barcode}/delete">Permanently delete…</a>""" : "";
        var revisions = history.Select(row => $"""
            <details><summary>Version {row.Version} · {Date(row.CreatedAt)} · {(row.Retired ? "Retired" : "Active")}</summary>
            {Facts(ProductRules.Read(row.Document), null)}</details>
            """);
        return $"""
            <section class="panel"><h2>Catalog availability</h2>
                <form method="post" action="/admin/catalog/{barcode}/status">
                    <input type="hidden" name="version" value="{active.Version}">
                    <input type="hidden" name="action" value="{action.ToLowerInvariant()}">
                    <label>Reason<input name="reason" required maxlength="300"></label>
                    <label class="check"><input type="checkbox" name="confirm" value="yes" required> Confirm {action.ToLowerInvariant()} for this barcode</label>
                    <div class="actions"><button>{action} product</button>{delete}</div>
                </form>
            </section>
            <section class="panel"><h2>Version history</h2>{string.Join("", revisions)}</section>
            """;
    }

    internal static IResult Delete(ProductVersion product) => Page("Delete product", $"""
        <div class="heading"><div><h1>Permanently delete product</h1><p>{H(product.Product.Name)} · {H(product.Product.Barcode)}</p></div></div>
        <form class="panel" method="post" action="/admin/catalog/{product.Product.Barcode}/delete">
            <p>Deleting removes the product and its versions. The audit log keeps a record of this action.</p>
            <input type="hidden" name="version" value="{product.Version}">
            <label>Type {product.Product.Barcode} to confirm<input name="confirmBarcode" required maxlength="14"></label>
            <label>Reason<input name="reason" required maxlength="300"></label>
            <div class="actions"><button class="danger">Delete permanently</button><a href="/admin/catalog/{product.Product.Barcode}">Cancel</a></div>
        </form>
        """);

    internal static IResult Queue(CatalogDraftGroup[] groups, int page)
    {
        var rows = groups.Take(ProductCatalog.PageSize).Select(group =>
        {
            var check = group.OperatorDrafts.Length switch
            {
                0 => "",
                1 => $"""<input type="checkbox" name="draft" value="{group.OperatorDrafts[0].Id}" aria-label="Select draft for {group.Barcode}">""",
                _ => $"""
                    <select name="draft" aria-label="Choose one draft for {group.Barcode}">
                    <option value="">Skip</option>
                    {string.Join("", group.OperatorDrafts.Select(draft => $"""<option value="{draft.Id}">{H(draft.Label)}</option>"""))}
                    </select>
                    """,
            };
            return $"""<tr><td>{check}</td><td><a href="/admin/review/{group.Barcode}">{group.Barcode}</a></td><td>{group.Count}</td><td>{Date(group.Latest)}</td></tr>""";
        });
        var items = groups.Length == 0 ? """<p class="empty">No drafts waiting for review.</p>""" : $"""
            <form method="post" action="/admin/review/bulk">
                <div class="scroll"><table><thead><tr><th>Bulk approval</th><th>Barcode</th><th>Drafts</th>
                    <th>Latest submission</th></tr></thead><tbody>{string.Join("", rows)}</tbody></table></div>
                <div class="actions"><button class="primary">Approve selected drafts</button></div>
            </form>
            """;
        return Page("Review queue", $"""
            <div class="heading"><div><h1>Review queue</h1><p>Review product changes by barcode. Select one operator draft per barcode for bulk approval.</p></div>
                <a class="button primary" href="/admin/review/new">Add draft</a></div>
            {items}{Pagination(page, groups.Length > ProductCatalog.PageSize, "/admin/review")}
            """);
    }

    internal static IResult Review(string barcode, CatalogDraft[] drafts, ProductVersion? current)
    {
        var cards = drafts.Select(draft =>
        {
            var product = ProductRules.Read(draft.Document);
            var edit = draft.Action == "retire" ? "" :
                $"""<a href="/admin/review/{barcode}/edit/{draft.Id}">Edit before approving</a>""";
            var changed = draft.BaseVersion != (current?.Version ?? 0);
            var origin = draft.Channel switch
            {
                "via_mcp" => "MCP proposal",
                "admin" => "Admin draft",
                _ => "Android submission",
            };
            return $"""
                <article class="panel comparison"><h2>{H(product.Name)}</h2>
                    <p>{H(origin)} · {H(draft.Action)} · {Date(draft.CreatedAt)}</p>
                    {(draft.Reason is null ? "" : $"<p>{H(draft.Reason)}</p>")}
                    {(changed ? """<p class="alert">The current version changed after this draft was submitted.</p>""" : "")}
                    {Facts(product, current?.Product)}
                    <form class="actions" method="post" action="/admin/review/{barcode}/approve/{draft.Id}">
                        <button class="primary" {(changed ? "disabled" : "")}>Approve</button>
                        {edit}
                    </form>
                    <details><summary>Delete draft</summary>
                        <form method="post" action="/admin/review/{barcode}/delete/{draft.Id}">
                            <label>Reason<input name="reason" required maxlength="300"></label>
                            <label class="check"><input name="confirm" type="checkbox" value="yes" required> Confirm deletion</label>
                            <div class="actions"><button class="danger">Delete this draft</button></div>
                        </form>
                    </details>
                </article>
                """;
        });
        var active = current is null ? "" : $"""
            <article class="panel comparison"><h2>Current version {current.Version}</h2>
            <p>{(current.Retired ? "Retired" : "Active")}</p>{Facts(current.Product, null)}</article>
            """;
        return Page("Review barcode", $"""
            <a class="back" href="/admin/review">Back to review queue</a>
            <div class="heading"><div><h1>Review {barcode}</h1><p>Changed values are highlighted against the current version.</p></div></div>
            <div class="comparisons">{active}{string.Join("", cards)}</div>
            <section class="panel"><h2>Reject group</h2>
                <form method="post" action="/admin/review/{barcode}">
                    <label>Reason<input name="reason" maxlength="300" required></label>
                    <div class="actions"><button class="danger" name="reject" value="yes">Reject all drafts for this barcode</button></div>
                </form>
            </section>
            """);
    }

    private static string Facts(ProductData product, ProductData? baseline)
    {
        var fields = AdminForm.ValuesFor(product);
        var original = baseline is null ? null : AdminForm.ValuesFor(baseline);
        var members = ProductFields.Concat(ProductRules.Nutrients.Select(n => (Key: n.Key, Name: $"{n.Label} ({n.Symbol})")));
        var values = members.Where(field => !string.IsNullOrEmpty(fields.GetValueOrDefault(field.Key)) ||
                !string.IsNullOrEmpty(original?.GetValueOrDefault(field.Key)))
            .Select(field =>
            {
                var value = fields.GetValueOrDefault(field.Key);
                var prior = original?.GetValueOrDefault(field.Key);
                var changed = original is not null && !string.Equals(value ?? "", prior ?? "", StringComparison.Ordinal);
                return $"""
                    <div class="{(changed ? "changed" : "")}">
                    <dt>{H(field.Name)}</dt><dd>{(field.Key == "source" ? Source(value) : Show(value))}
                    {(changed ? $"<small>Previously {Show(prior)}</small>" : "")}</dd></div>
                    """;
            });
        return $"""<dl class="facts">{string.Join("", values)}</dl>""";
    }

    internal static IResult Problem(string message, int status) => Page("Catalog action", $"""
        <div class="heading"><h1>Catalog action</h1></div>
        <p class="alert" role="alert">{H(message)}</p>
        <a href="/admin/catalog">Back to catalog</a>
        """, status);

    internal static IResult Reports(AiReplyReport[] reports, int page)
    {
        var cards = reports.Take(50).Select(row => $"""
            <article class="panel"><h2>{H(row.Reason)}</h2>
            <p>Reference {row.Id} · {Date(row.CreatedAt)} · Model {Show(row.Model)} · Prompt {Show(row.PromptVersion)} · App {H(row.AppVersion)}</p>
            <pre>{H(row.Reply)}</pre><p>{H(row.Comment)}</p>
            <form method="post" action="/admin/reports/{row.Id}">
                <label>Review note<textarea name="note" maxlength="500" required></textarea></label>
                <button class="primary">Mark reviewed</button>
            </form></article>
            """);
        return Page("Reports", $"<h1>AI reply reports</h1>{(reports.Length == 0 ? "<p>No pending reports.</p>" : string.Join("", cards))}{Pagination(page, reports.Length > 50, "/admin/reports")}");
    }

    private static IResult Page(string title, string body, int code = 200) => Results.Content($"""
        <!doctype html>
        <html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
        <title>{H(title)} · Ahaarly Admin</title><link rel="stylesheet" href="/assets/catalog-admin.css"></head>
        <body><header class="bar"><div class="wrap">
            <a class="brand" href="/admin">Ahaarly <span>Admin</span></a>
            <nav aria-label="Admin"><a href="/admin">Overview</a><a href="/admin/catalog">Catalog</a><a href="/admin/review">Review queue</a><a href="/admin/reports">Reports</a><a href="/admin/account-deletions">Account deletions</a></nav>
        </div></header><main class="wrap">{body}</main></body></html>
        """, "text/html; charset=utf-8", statusCode: code);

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
    private static string Source(string? source) => source == "label_photo" ? "Label photo" : "Cited web page";
}

internal sealed record AccountDeletionReview(Guid Id, string Email, DateTimeOffset RequestedAt);
