using System.Globalization;
using Ahaarly.Api.Catalog;
using Ahaarly.Api.Identity;
using Ahaarly.Api.Operations;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Admin;

// WS-08: carry only validated filter values through native navigation and PRG.
internal sealed record ReviewQueueContext(ReviewFilter Filter, int Page)
{
    internal static ReviewQueueContext Read(HttpContext http)
    {
        var q = http.Request.Query["q"].ToString().Trim();
        var source = http.Request.Query["source"].ToString();
        var action = http.Request.Query["action"].ToString();
        if (q.Length > 200) q = "";
        if (source is not ("" or "android" or "via_mcp" or "admin")) source = "";
        if (action is not ("" or "add" or "update" or "retire" or "restore")) action = "";
        var page = int.TryParse(http.Request.Query["page"], out var n) && n is >= 1 and <= 100_000 ? n : 1;
        return new(new ReviewFilter(q, source, action), page);
    }

    internal string Link(string path)
    {
        var query = new List<string>();
        if (Filter.Query.Length != 0) query.Add("q=" + Uri.EscapeDataString(Filter.Query));
        if (Filter.Source.Length != 0) query.Add("source=" + Uri.EscapeDataString(Filter.Source));
        if (Filter.Action.Length != 0) query.Add("action=" + Uri.EscapeDataString(Filter.Action));
        if (Page > 1) query.Add("page=" + Page.ToString(CultureInfo.InvariantCulture));
        return query.Count == 0 ? path : path + "?" + string.Join("&", query);
    }

    // WS-14f-3: the selected draft travels beside the queue context, never inside it.
    internal string DraftLink(string barcode, Guid? draft)
    {
        var path = Link("/admin/review/" + barcode);
        return draft is null ? path : path + (path.Contains('?') ? "&" : "?") + "draft=" + draft.Value.ToString("D");
    }

    internal static Guid? Draft(HttpContext http) =>
        Guid.TryParseExact(http.Request.Query["draft"].ToString(), "D", out var id) ? id : null;
}

/// <summary>WS-14f-2: the products before and after this one in the validated, filtered queue.</summary>
internal sealed record ReviewNeighbours(string? Previous, int PreviousPage, string? Next, int NextPage, int Page)
{
    internal static readonly ReviewNeighbours None = new(null, 1, null, 1, 1);

    internal string PreviousLink(ReviewFilter filter) => new ReviewQueueContext(filter, PreviousPage).Link("/admin/review/" + Previous);
    internal string NextLink(ReviewFilter filter) => new ReviewQueueContext(filter, NextPage).Link("/admin/review/" + Next);

    // Reads the context page first (where the operator came from), then the rest of the view.
    internal static async Task<ReviewNeighbours> FindAsync(ProductCatalog catalog, string actor,
        ReviewQueueContext queue, string barcode, CancellationToken ct)
    {
        var pages = new List<int> { queue.Page };
        for (var page = 1; page <= 20; page++)
            if (page != queue.Page) pages.Add(page);
        foreach (var page in pages)
        {
            var rows = (await catalog.QueueAsync(actor, page, ct, queue.Filter)).Select(group => group.Barcode).ToArray();
            var visible = Math.Min(rows.Length, ProductCatalog.PageSize);
            var index = Array.IndexOf(rows, barcode, 0, visible);
            if (index < 0)
            {
                // Pages after the queue's last page are empty; the earlier ones were read already.
                if (page != queue.Page && rows.Length <= ProductCatalog.PageSize) break;
                continue;
            }
            string? previous = null;
            var previousPage = page;
            if (index > 0)
                previous = rows[index - 1];
            else if (page > 1)
            {
                var before = (await catalog.QueueAsync(actor, page - 1, ct, queue.Filter)).Take(ProductCatalog.PageSize).ToArray();
                previous = before.LastOrDefault()?.Barcode;
                previousPage = page - 1;
            }
            var next = index + 1 < rows.Length ? rows[index + 1] : null;
            var nextPage = index + 1 < ProductCatalog.PageSize ? page : page + 1;
            return new(previous, previousPage, next, nextPage, page);
        }
        return None;
    }
}

internal static class AdminEndpoints
{
    internal static void MapAdmin(this WebApplication app)
    {
        var admin = app.MapGroup("/admin").AddEndpointFilter((context, next) => AdminAccess.Filter(context, next));
        admin.MapGet("", Home);
        admin.MapPost("/accounts/admit", Admit);
        admin.MapGet("/stats", async (CatalogDb db, LookupSnapshot snapshots, TimeProvider time, CancellationToken ct) =>
            Results.Ok(await Stats(db, snapshots, time, ct)));
        admin.MapGet("/catalog", List);
        admin.MapGet("/catalog-demand", CatalogDemand);
        admin.MapPost("/nutrition-preview", NutritionPreview);
        admin.MapGet("/catalog/new", () => AdminViews.Form(new Dictionary<string, string> { ["basis"] = "g" }));
        admin.MapPost("/catalog/new", SaveNew);
        admin.MapGet("/catalog/{barcode}", Detail);
        admin.MapPost("/catalog/{barcode}", SaveEdit);
        admin.MapPost("/catalog/{barcode}/status", ChangeStatus);
        admin.MapGet("/catalog/{barcode}/delete", ConfirmDelete);
        admin.MapPost("/catalog/{barcode}/delete", Delete);
        admin.MapGet("/review", Queue);
        admin.MapGet("/review/new", (HttpContext http) =>
        {
            var fields = new Dictionary<string, string> { ["basis"] = "g" };
            if (new ProductLookupRequest(http.Request.Query["barcode"].ToString()).CanonicalBarcode() is { } barcode)
                fields["barcode"] = barcode;
            return AdminViews.Form(fields, newDraft: true, queue: ReviewQueueContext.Read(http));
        });
        admin.MapPost("/review/new", AddDraft);
        admin.MapGet("/review/{barcode}/delete/{id:guid}", ConfirmDeleteDraft);
        admin.MapPost("/review/{barcode}/delete/{id:guid}", DeleteDraft);
        admin.MapGet("/review/{barcode}/reject", ConfirmRejectGroup);
        admin.MapGet("/review/{barcode}", ReviewGroup);
        admin.MapGet("/review/{barcode}/edit/{id:guid}", EditDraft);
        admin.MapPost("/review/{barcode}/edit/{id:guid}", SaveDraft);
        admin.MapPost("/review/{barcode}/approve/{id:guid}", ApproveDraft);
        admin.MapPost("/review/{barcode}", RejectGroup);
        admin.MapPost("/review/bulk", BulkApprove);
        admin.MapAdminAi();
        admin.MapAdminVouchers();
        admin.MapAdminHostedAi();
        admin.MapAdminUsers();
        admin.MapAdminHostedAiOverview();
        admin.MapGet("/reports", async (HttpContext http, CatalogDb db, CancellationToken ct) =>
        {
            var page = Page(http);
            var reports = await db.Reports.AsNoTracking().Where(row => row.ReviewedAt == null)
                .OrderBy(row => row.CreatedAt).ThenBy(row => row.Id).Skip((page - 1) * 50).Take(51).ToArrayAsync(ct);
            return AdminViews.Reports(reports, page);
        });
        admin.MapPost("/reports/{id:guid}", async (Guid id, HttpContext http, CatalogDb db, CancellationToken ct) =>
        {
            var form = await AdminForm.Read(http, ct);
            var note = form.Get("note")?.Trim();
            if (string.IsNullOrEmpty(note) || note.Length > 500 || ReportRules.HasCredential(note))
                return AdminViews.Problem("Enter a review note of 1 to 500 characters without credentials.", 400);
            var row = await db.Reports.SingleOrDefaultAsync(row => row.Id == id && row.ReviewedAt == null, ct);
            if (row is null) return AdminViews.Problem("Report not pending.", 409);
            row.ReporterId = null;
            row.ReviewedAt = db.Now();
            row.ReviewNote = note;
            db.Audit.Add(new CatalogAudit { Action = "report_reviewed", Channel = "admin",
                After = System.Text.Json.JsonSerializer.Serialize(new { report = id }) });
            try { await db.SaveChangesAsync(ct); }
            catch (DbUpdateConcurrencyException) { return AdminViews.Problem("Report already reviewed.", 409); }
            return AdminViews.RedirectNotice("/admin/reports", "report-reviewed");
        });
        admin.MapGet("/account-deletions", async (CatalogDb db, CancellationToken ct) =>
            AdminViews.AccountDeletions(await (
                from deletion in db.Deletions
                join user in db.Users on deletion.UserId equals (Guid?)user.Id
                where deletion.DeletedAt == null
                orderby deletion.RequestedAt
                select new AccountDeletionReview(deletion.Id, user.Email, deletion.RequestedAt)
            ).Take(100).ToListAsync(ct)));
        admin.MapPost("/account-deletions/{id:guid}", async (Guid id, CatalogDb db, HttpContext http, CancellationToken ct) =>
        {
            var form = await AdminForm.Read(http, ct);
            if (form.Get("confirmReference") != id.ToString())
                return AdminViews.Problem("Type the request reference to confirm account deletion.", 400);
            var email = await AccountDeletionEndpoints.Complete(db, id, ct);
            if (email is null)
                return AdminViews.Problem("No pending deletion request found.", 409);
            // ADM-2: record operator completion with reference ID only (no email or personal data).
            db.Audit.Add(new CatalogAudit
            {
                Action = "account_deleted",
                Channel = "admin_web",
                Reason = id.ToString("D"),
            });
            await db.SaveChangesAsync(ct);
            return AdminViews.AccountDeleted(email);
        });
        admin.MapLearningReview();
        admin.MapMcp();
    }

    private static async Task<IResult> Home(CatalogDb db, LookupSnapshot snapshots, TimeProvider time,
        AccountAdmission admission, CancellationToken ct) =>
        AdminViews.Home(await Stats(db, snapshots, time, ct), await admission.ReadAsync(db, ct),
            await db.Drafts.AsNoTracking().Where(row => row.ReviewedAt == null)
                .GroupBy(row => row.Channel).Select(g => new { Channel = g.Key, Count = g.Count() })
                .ToDictionaryAsync(x => x.Channel, x => x.Count, ct));

    private static async Task<IResult> Admit(HttpContext http, CatalogDb db, AccountAdmission admission, CancellationToken ct)
    {
        var form = await AdminForm.Read(http, ct);
        if (!int.TryParse(form.Get("count"), NumberStyles.None, CultureInfo.InvariantCulture, out var count) ||
            count is < 1 or > 100_000 || form.Get("confirm") != "yes")
            return AdminViews.Problem("Enter a positive number and confirm admission.", 400);
        var admitted = await admission.RunAsync(db, () => admission.AdmitAvailableAsync(db, count, ct), ct);
        return AdminViews.RedirectNotice("/admin", admitted == 0 ? "admission-unchanged" : "admission-completed");
    }

    private static async Task<AdminStats> Stats(CatalogDb db, LookupSnapshot snapshots, TimeProvider time,
        CancellationToken ct)
    {
        var now = time.GetUtcNow();
        var activeCutoff = now - TimeSpan.FromDays(30);
        return new(
            await db.Products.CountAsync(row => !row.Retired, ct),
            await db.Drafts.CountAsync(row => row.ReviewedAt == null, ct),
            await db.Users.CountAsync(ct),
            await db.Users.CountAsync(row => row.DisabledAt == null && row.WaitlistedAt == null && row.LastSeenAt >= activeCutoff, ct),
            await db.Sessions.CountAsync(row => row.RevokedAt == null && row.ExpiresAt > now &&
                row.User.DisabledAt == null && row.User.WaitlistedAt == null, ct),
            snapshots.Read());
    }

    private static async Task<IResult> CatalogDemand(CatalogDb db, CatalogDemandStore demand, HttpContext http, CancellationToken ct)
    {
        var filter = http.Request.Query["status"].ToString();
        if (filter is not ("" or "unlisted" or "pending" or "retired")) filter = "";
        var ranking = await demand.ReadAsync(db, ct);
        var codes = ranking.Rows.Select(row => row.Barcode).ToArray();
        var active = new HashSet<string>(StringComparer.Ordinal);
        var retired = new HashSet<string>(StringComparer.Ordinal);
        var pending = new HashSet<string>(StringComparer.Ordinal);
        // Small batches also stay within SQLite's parameter limits in tests.
        foreach (var batch in codes.Chunk(200))
        {
            var products = await db.Products.AsNoTracking()
                .Where(row => row.Barcode != null && batch.Contains(row.Barcode))
                .Select(row => new { row.Barcode, row.Retired }).ToArrayAsync(ct);
            foreach (var product in products)
                (product.Retired ? retired : active).Add(product.Barcode!);
            var drafts = await db.Drafts.AsNoTracking()
                .Where(row => row.ReviewedAt == null && batch.Contains(row.Barcode))
                .Select(row => row.Barcode).Distinct().ToArrayAsync(ct);
            pending.UnionWith(drafts);
        }
        return AdminViews.CatalogDemand(ranking, active, retired, pending, filter);
    }

    private static async Task<IResult> List(HttpContext http, ProductCatalog catalog, CancellationToken ct)
    {
        var query = http.Request.Query["q"].ToString();
        if (query.Length > 200)
            return AdminViews.Problem("Search using 200 characters or fewer.", 400);
        var page = Page(http);
        var retired = http.Request.Query["retired"] == "1";
        return AdminViews.List(await catalog.SearchAsync(query, page, retired, ct), query, page, retired);
    }

    private static async Task<IResult> NutritionPreview(HttpContext http, ProductCatalog catalog, CancellationToken ct)
    {
        if (!http.Request.HasFormContentType) return Results.StatusCode(415);
        if (http.Features.Get<Microsoft.AspNetCore.Http.Features.IHttpMaxRequestBodySizeFeature>()
            is { IsReadOnly: false } limit) limit.MaxRequestBodySize = 64 * 1024;
        var form = await AdminForm.Read(http, ct);
        var barcode = new ProductLookupRequest(form.Get("barcode")?.Trim() ?? "").CanonicalBarcode();
        var current = barcode is null ? null : await catalog.GetAsync(barcode, ct);
        ProductData? previousDraft = null;
        if (!string.IsNullOrEmpty(form.Get("nutritionPreviewDraftId")))
        {
            if (!Guid.TryParse(form.Get("nutritionPreviewDraftId"), out var id) ||
                await catalog.FindDraftAsync(id, ct) is not { } draft || draft.Barcode != barcode || draft.Action == "retire")
                return Results.StatusCode(409);
            previousDraft = ProductRules.Read(draft.Document);
        }
        return Results.Content(AdminNutritionPreview.FromFields(form.Fields, current, previousDraft), "text/html; charset=utf-8");
    }

    private static async Task<IResult> Detail(string barcode, ProductCatalog catalog, CatalogDb db,
        CancellationToken ct)
    {
        if (await catalog.GetAsync(barcode, ct) is not { } current)
            return AdminViews.Problem("Product not found.", 404);
        var canDelete = current.Retired && await db.Products.AnyAsync(row => row.Barcode == barcode && !row.Served, ct);
        return AdminViews.Form(AdminForm.ValuesFor(current.Product), active: current,
            history: await catalog.HistoryAsync(barcode, ct), canDelete: canDelete);
    }

    private static async Task<IResult> SaveNew(HttpContext http, ProductCatalog catalog, CancellationToken ct)
    {
        var form = await AdminForm.Read(http, ct);
        var code = new ProductLookupRequest(form.Get("barcode")?.Trim() ?? "").CanonicalBarcode();
        if (code is not null && await catalog.GetAsync(code, ct) is not null)
            return AdminViews.RedirectNotice("/admin/catalog/" + code, "already-exists");
        var product = form.Product();
        if (form.Errors.Count != 0)
            return AdminViews.Form(form.Fields, form.Errors);
        try
        {
            await catalog.PublishAsync(new("add", product, 0), AdminAccess.Actor(http), ct);
        }
        catch (CatalogConflict)
        {
            if (await catalog.GetAsync(product.Barcode!, ct) is not null)
                return AdminViews.RedirectNotice("/admin/catalog/" + product.Barcode, "already-exists");
            throw;
        }
        return AdminViews.RedirectNotice("/admin/catalog/" + product.Barcode, "product-published");
    }

    private static async Task<IResult> SaveEdit(string barcode, HttpContext http, ProductCatalog catalog,
        CancellationToken ct)
    {
        if (await catalog.GetAsync(barcode, ct) is not { } current)
            return AdminViews.Problem("Product not found.", 404);
        var form = await AdminForm.Read(http, ct);
        var product = form.Product(barcode);
        var reason = form.Reason();
        if (form.Version != current.Version)
            form.Errors["form"] = "The product changed. Open it again to edit the latest version.";
        if (form.Errors.Count != 0)
            return AdminViews.Form(form.Fields, form.Errors, current, postedVersion: form.Version);
        return await Change(async () =>
        {
            await catalog.PublishAsync(new("update", product, form.Version, reason), AdminAccess.Actor(http), ct);
            return AdminViews.RedirectNotice("/admin/catalog/" + barcode, "version-saved");
        });
    }

    private static async Task<IResult> ChangeStatus(string barcode, HttpContext http, ProductCatalog catalog,
        CancellationToken ct)
    {
        var form = await AdminForm.Read(http, ct);
        var action = form.Get("action");
        var reason = form.Reason();
        var current = await catalog.GetAsync(barcode, ct);
        if (current is null)
            return AdminViews.Problem("Product not found.", 404);
        if (action is not ("retire" or "restore") || reason is null || form.Get("confirm") != "yes")
            return AdminViews.Problem("Confirm the action and enter a short reason.", 400);
        return await Change(async () =>
        {
            await catalog.PublishAsync(new(action, current.Product, form.Version, reason), AdminAccess.Actor(http), ct);
            return AdminViews.RedirectNotice("/admin/catalog/" + barcode, action == "retire" ? "product-retired" : "product-restored");
        });
    }

    private static async Task<IResult> ConfirmDelete(string barcode, CatalogDb db, CancellationToken ct)
    {
        var row = await db.Products.AsNoTracking().SingleOrDefaultAsync(row => row.Barcode == barcode, ct);
        return row is { Retired: true, Served: false } ? AdminViews.Delete(ProductVersion.Read(row)) :
            AdminViews.Problem("Only retired products that have never been served can be deleted.", 409);
    }

    private static async Task<IResult> Delete(string barcode, HttpContext http, ProductCatalog catalog,
        CancellationToken ct)
    {
        var form = await AdminForm.Read(http, ct);
        var reason = form.Reason();
        if (form.Get("confirmBarcode") != barcode || reason is null)
            return AdminViews.Problem("Type the barcode to confirm and enter a short reason.", 400);
        return await Change(async () =>
        {
            await catalog.DeleteAsync(barcode, form.Version, reason, AdminAccess.Actor(http), ct);
            return AdminViews.RedirectNotice("/admin/catalog", "product-deleted");
        });
    }

    private static async Task<IResult> Queue(HttpContext http, ProductCatalog catalog, CatalogDb db,
        AdminAiSettings ai, CancellationToken ct)
    {
        var query = http.Request.Query["q"].ToString().Trim();
        var source = http.Request.Query["source"].ToString();
        var action = http.Request.Query["action"].ToString();
        if (query.Length > 200 || source is not ("" or "android" or "via_mcp" or "admin") ||
            action is not ("" or "add" or "update" or "retire" or "restore"))
            return AdminViews.Problem("Choose a valid filter and use 200 characters or fewer.", 400);
        var filter = new ReviewFilter(query, source, action);
        var page = Page(http);
        var groups = await catalog.QueueAsync(AdminAccess.Actor(http), page, ct, filter);
        var states = await AdminAiEndpoints.QueueStatesAsync(db,
            ai, groups.Take(ProductCatalog.PageSize).Select(group => group.Barcode).ToArray(), ct);
        return AdminViews.Queue(groups, page, filter, states);
    }

    private static async Task<IResult> ReviewGroup(string barcode, HttpContext http, ProductCatalog catalog,
        CatalogDb db, AdminAiSettings ai, TimeProvider time, CancellationToken ct)
    {
        var drafts = await catalog.DraftsAsync(barcode, ct);
        var queue = ReviewQueueContext.Read(http);
        if (drafts.Length == 0)
            return AdminViews.ReviewProblem("No pending drafts for this barcode.", 404, queue);
        var neighbours = await ReviewNeighbours.FindAsync(catalog, AdminAccess.Actor(http), queue, barcode, ct);
        return AdminViews.Review(barcode, drafts, await catalog.GetAsync(barcode, ct), queue,
            await AdminAiEndpoints.ReviewContextAsync(http, db, ai, time, barcode, drafts, ct),
            ReviewQueueContext.Draft(http), neighbours);
    }

    // WS-14f-6: after Approve, Delete draft or Reject all, stay on the barcode while drafts are
    // left (the next tab), else open the next product in the filtered queue, else the queue.
    // The neighbours are read before the write; once this group leaves the queue the next
    // product takes its place on the same page.
    private static async Task<string> AfterDecisionAsync(HttpContext http, ProductCatalog catalog, string barcode,
        Guid? decided, Guid[] before, ReviewNeighbours neighbours, CancellationToken ct)
    {
        var queue = ReviewQueueContext.Read(http);
        var remaining = (await catalog.DraftsAsync(barcode, ct)).Select(row => row.Id).ToArray();
        if (remaining.Length > 0)
        {
            var start = decided is { } id ? Array.IndexOf(before, id) + 1 : 0;
            var next = before.Skip(start).Concat(before.Take(start)).FirstOrDefault(row => Array.IndexOf(remaining, row) >= 0);
            return queue.DraftLink(barcode, next == Guid.Empty ? remaining[0] : next);
        }
        return neighbours.Next is { } following
            ? new ReviewQueueContext(queue.Filter, neighbours.Page).Link("/admin/review/" + following)
            : queue.Link("/admin/review");
    }

    private static async Task<(Guid[] Before, ReviewNeighbours Neighbours)> BeforeDecisionAsync(HttpContext http,
        ProductCatalog catalog, string barcode, CancellationToken ct) =>
        ((await catalog.DraftsAsync(barcode, ct)).Select(row => row.Id).ToArray(),
            await ReviewNeighbours.FindAsync(catalog, AdminAccess.Actor(http), ReviewQueueContext.Read(http), barcode, ct));

    private static async Task<IResult> AddDraft(HttpContext http, ProductCatalog catalog, CancellationToken ct)
    {
        var form = await AdminForm.Read(http, ct);
        var product = form.Product();
        if (form.Errors.Count != 0)
            return AdminViews.Form(form.Fields, form.Errors, newDraft: true, queue: ReviewQueueContext.Read(http));
        return await Change(async () =>
        {
            await catalog.AddDraftAsync(product, AdminAccess.Actor(http), ct);
            return AdminViews.RedirectNotice(ReviewQueueContext.Read(http).Link("/admin/review/" + product.Barcode), "draft-added");
        }, ReviewQueueContext.Read(http));
    }

    private static async Task<IResult> ConfirmDeleteDraft(string barcode, Guid id, HttpContext http, ProductCatalog catalog, CancellationToken ct)
    {
        var draft = (await catalog.DraftsAsync(barcode, ct)).FirstOrDefault(row => row.Id == id);
        return draft is null ? AdminViews.ReviewProblem("No pending draft found.", 404, ReviewQueueContext.Read(http)) :
            AdminViews.DeleteDraftConfirmation(draft, ReviewQueueContext.Read(http));
    }

    private static async Task<IResult> ConfirmRejectGroup(string barcode, HttpContext http, ProductCatalog catalog, CancellationToken ct)
    {
        var drafts = await catalog.DraftsAsync(barcode, ct);
        return drafts.Length == 0 ? AdminViews.ReviewProblem("No pending drafts for this barcode.", 404, ReviewQueueContext.Read(http)) :
            AdminViews.RejectConfirmation(barcode, drafts.Length, ReviewQueueContext.Read(http));
    }

    private static async Task<IResult> DeleteDraft(string barcode, Guid id, HttpContext http,
        ProductCatalog catalog, CancellationToken ct)
    {
        var form = await AdminForm.Read(http, ct);
        var reason = form.Reason();
        if (form.Get("confirm") != "yes" || reason is null)
        {
            var pending = (await catalog.DraftsAsync(barcode, ct)).FirstOrDefault(row => row.Id == id);
            return pending is null ? AdminViews.ReviewProblem("No pending draft found.", 404, ReviewQueueContext.Read(http)) :
                AdminViews.DeleteDraftConfirmation(pending, ReviewQueueContext.Read(http), form.Get("reason"), "Confirm deletion and enter a reason.");
        }
        var (before, neighbours) = await BeforeDecisionAsync(http, catalog, barcode, ct);
        return await Change(async () =>
        {
            await catalog.DeleteDraftAsync(barcode, id, reason, AdminAccess.Actor(http), "admin", ct);
            return AdminViews.RedirectNotice(await AfterDecisionAsync(http, catalog, barcode, id, before, neighbours, ct), "draft-deleted");
        }, ReviewQueueContext.Read(http));
    }

    private static async Task<IResult> EditDraft(string barcode, Guid id, HttpContext http, ProductCatalog catalog, CancellationToken ct)
    {
        var draft = (await catalog.DraftsAsync(barcode, ct)).FirstOrDefault(row => row.Id == id);
        return draft is null || draft.Action == "retire" ? AdminViews.ReviewProblem("Editable draft not found.", 404, ReviewQueueContext.Read(http)) :
            AdminViews.Form(AdminForm.ValuesFor(ProductRules.Read(draft.Document)), draft: draft,
                comparison: await catalog.GetAsync(barcode, ct), queue: ReviewQueueContext.Read(http));
    }

    private static async Task<IResult> SaveDraft(string barcode, Guid id, HttpContext http,
        ProductCatalog catalog, CancellationToken ct)
    {
        var draft = (await catalog.DraftsAsync(barcode, ct)).FirstOrDefault(row => row.Id == id);
        if (draft is null || draft.Action == "retire")
            return AdminViews.ReviewProblem("Editable draft not found.", 404, ReviewQueueContext.Read(http));
        var form = await AdminForm.Read(http, ct);
        var product = form.Product(barcode);
        var reason = form.Reason();
        if (form.Errors.Count != 0)
            return AdminViews.Form(form.Fields, form.Errors, draft: draft, comparison: await catalog.GetAsync(barcode, ct), queue: ReviewQueueContext.Read(http));
        return await Change(async () =>
        {
            var revised = await catalog.ReviseDraftAsync(barcode, id, product, reason!, AdminAccess.Actor(http), "admin", ct);
            return AdminViews.RedirectNotice(ReviewQueueContext.Read(http).DraftLink(barcode, revised), "draft-saved");
        }, ReviewQueueContext.Read(http));
    }

    private static async Task<IResult> ApproveDraft(string barcode, Guid id, HttpContext http,
        ProductCatalog catalog, CancellationToken ct)
    {
        var form = await AdminForm.Read(http, ct);
        ProductData? product = null;
        string? reason = null;
        if (form.Get("edit") == "yes")
        {
            var draft = await catalog.FindDraftAsync(id, ct);
            if (draft is null || draft.Barcode != barcode || draft.Action == "retire")
                return AdminViews.ReviewProblem("Editable draft not found.", 404, ReviewQueueContext.Read(http));
            product = form.Product(barcode);
            reason = form.Reason();
            if (form.Errors.Count != 0)
                return AdminViews.Form(form.Fields, form.Errors, draft: draft, comparison: await catalog.GetAsync(barcode, ct), queue: ReviewQueueContext.Read(http));
        }
        var (before, neighbours) = await BeforeDecisionAsync(http, catalog, barcode, ct);
        return await Change(async () =>
        {
            await catalog.ApproveDraftAsync(barcode, id, product, reason, AdminAccess.Actor(http), "admin", ct);
            return AdminViews.RedirectNotice(await AfterDecisionAsync(http, catalog, barcode, id, before, neighbours, ct), "draft-approved");
        }, ReviewQueueContext.Read(http));
    }

    private static async Task<IResult> RejectGroup(string barcode, HttpContext http, ProductCatalog catalog,
        CancellationToken ct)
    {
        var form = await AdminForm.Read(http, ct);
        var reason = form.Reason();
        if (form.Get("reject") != "yes" || reason is null)
        {
            var pending = await catalog.DraftsAsync(barcode, ct);
            return pending.Length == 0 ? AdminViews.ReviewProblem("No pending drafts for this barcode.", 404, ReviewQueueContext.Read(http)) :
                AdminViews.RejectConfirmation(barcode, pending.Length, ReviewQueueContext.Read(http), form.Get("reason"), "Confirm rejection and enter a reason.");
        }
        var (before, neighbours) = await BeforeDecisionAsync(http, catalog, barcode, ct);
        return await Change(async () =>
        {
            await catalog.RejectDraftGroupAsync(barcode, reason, AdminAccess.Actor(http), ct);
            return AdminViews.RedirectNotice(await AfterDecisionAsync(http, catalog, barcode, null, before, neighbours, ct), "group-rejected");
        }, ReviewQueueContext.Read(http));
    }

    private static async Task<IResult> BulkApprove(HttpContext http, ProductCatalog catalog, CancellationToken ct)
    {
        if (!http.Request.HasFormContentType)
            return AdminViews.ReviewProblem("Use the review form to select drafts.", 400, ReviewQueueContext.Read(http));
        var values = (await http.Request.ReadFormAsync(ct))["draft"];
        var ids = values.Where(value => !string.IsNullOrEmpty(value))
            .Select(value => Guid.TryParse(value, out var id) ? id : Guid.Empty).Distinct().ToArray();
        if (ids.Length is 0 or > ProductCatalog.PageSize || ids.Contains(Guid.Empty))
            return AdminViews.ReviewProblem("Select up to 50 operator drafts.", 400, ReviewQueueContext.Read(http));
        return await Change(async () =>
        {
            await catalog.BulkApproveAsync(ids, AdminAccess.Actor(http), ct);
            return AdminViews.RedirectNotice(ReviewQueueContext.Read(http).Link("/admin/review"), "drafts-approved");
        }, ReviewQueueContext.Read(http));
    }

    private static async Task<IResult> Change(Func<Task<IResult>> write, ReviewQueueContext? queue = null)
    {
        try
        {
            return await write();
        }
        catch (CatalogConflict conflict)
        {
            return queue is null ? AdminViews.Problem(conflict.Message, 409) : AdminViews.ReviewProblem(conflict.Message, 409, queue);
        }
    }

    private static int Page(HttpContext context) =>
        int.TryParse(context.Request.Query["page"], out var page) && page is >= 1 and <= 100_000 ? page : 1;
}

internal sealed record AdminStats(int ApprovedProducts, int PendingDrafts, int TotalUsers,
    int ActiveUsersLast30Days, int ActiveSessions, LookupStats Lookups);

internal sealed class AdminForm(Dictionary<string, string> fields)
{
    internal Dictionary<string, string> Fields => fields;
    internal Dictionary<string, string> Errors { get; } = [];
    internal string? Get(string name) => fields.GetValueOrDefault(name);
    internal int Version => int.TryParse(Get("version"), out var version) ? version : -1;

    internal static async Task<AdminForm> Read(HttpContext http, CancellationToken ct) =>
        new(http.Request.HasFormContentType
            ? (await http.Request.ReadFormAsync(ct)).ToDictionary(pair => pair.Key, pair => pair.Value.ToString())
            : []);

    internal string? Reason()
    {
        var reason = ProductRules.Reason(Get("reason"));
        if (reason is null)
            Errors["reason"] = "Enter a reason of 1 to 300 characters.";
        return reason;
    }

    internal ProductData Product(string? barcode = null)
    {
        var values = new Dictionary<string, decimal>();
        foreach (var nutrient in ProductRules.Nutrients)
        {
            var raw = Get(nutrient.Key);
            if (string.IsNullOrWhiteSpace(raw))
                continue;
            if (decimal.TryParse(raw, NumberStyles.AllowLeadingSign | NumberStyles.AllowDecimalPoint,
                    CultureInfo.InvariantCulture, out var number))
                values[nutrient.Key] = number;
            else
                Errors[nutrient.Key] = "Enter a number using a decimal point.";
        }
        var errors = new Dictionary<string, string>();
        var product = ProductRules.Validate(new(barcode ?? Get("barcode"), Get("name"),
            Get("brand"), Get("quantity"), Get("basis"), values, Get("servingSize"), Get("ingredients"),
            Get("fssaiLicense"), Get("source"), Get("sourceUrl"), Get("barcodeMatch").NullIfEmpty(),
            Get("labelReader").NullIfEmpty(), Get("appVersion"),
            NutritionClassification: Get("nutritionClassification").NullIfEmpty(),
            NutritionClassificationEvidence: Get("nutritionClassificationEvidence").NullIfEmpty()), errors);
        foreach (var error in errors)
            Errors.TryAdd(error.Key, error.Value);
        return product;
    }

    internal static Dictionary<string, string> ValuesFor(ProductData product)
    {
        var result = new Dictionary<string, string>
        {
            ["barcode"] = product.Barcode ?? "",
            ["name"] = product.Name ?? "",
            ["brand"] = product.Brand ?? "",
            ["quantity"] = product.Quantity ?? "",
            ["basis"] = product.Basis ?? "",
            ["servingSize"] = product.ServingSize ?? "",
            ["ingredients"] = product.Ingredients ?? "",
            ["fssaiLicense"] = product.FssaiLicense ?? "",
            ["source"] = product.Source ?? "",
            ["sourceUrl"] = product.SourceUrl ?? "",
            ["barcodeMatch"] = product.BarcodeMatch ?? "",
            // LT-12a: shown in the review queue like the SC-18 mark.
            ["barcodeOnPage"] = product.BarcodeOnPage switch { true => "seen", false => "not_seen", null => "" },
            ["labelReader"] = product.LabelReader ?? "",
            ["appVersion"] = product.AppVersion ?? "",
            ["nutritionClassification"] = product.NutritionClassification ?? "",
            ["nutritionClassificationEvidence"] = product.NutritionClassificationEvidence ?? "",
        };
        foreach (var (key, amount) in product.Nutrients ?? [])
            result[key] = amount.ToString(CultureInfo.InvariantCulture);
        return result;
    }
}

file static class FormStrings
{
    internal static string? NullIfEmpty(this string? value) => string.IsNullOrWhiteSpace(value) ? null : value;
}
