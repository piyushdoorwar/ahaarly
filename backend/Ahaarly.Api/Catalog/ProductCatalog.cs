using System.Text.Json.Serialization;
using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Storage;

namespace Ahaarly.Api.Catalog;

internal enum LookupOutcome { Catalog, Missing, Unavailable, MyFoods }

internal sealed record CatalogPage(IReadOnlyList<ProductVersion> Products, int? NextPage);
internal sealed record CatalogDiscoveryHit(string Barcode, string Name, string? Brand, string? Quantity,
    string? Basis, int Version, string[] LabelIds, bool Incomplete)
{
    /// <summary>SC-28: the approved row's per-100 values, the only nutrition a result carries.</summary>
    [JsonPropertyName("kcal"), JsonIgnore(Condition = JsonIgnoreCondition.WhenWritingNull)]
    public decimal? Kcal { get; init; }
    [JsonPropertyName("protein_g"), JsonIgnore(Condition = JsonIgnoreCondition.WhenWritingNull)]
    public decimal? ProteinG { get; init; }
    [JsonPropertyName("carbs_g"), JsonIgnore(Condition = JsonIgnoreCondition.WhenWritingNull)]
    public decimal? CarbsG { get; init; }
    [JsonPropertyName("fat_g"), JsonIgnore(Condition = JsonIgnoreCondition.WhenWritingNull)]
    public decimal? FatG { get; init; }
}
internal sealed record CatalogDiscoveryPage(string Ruleset, IReadOnlyList<CatalogDiscoveryHit> Products,
    int Examined, int Incomplete, int? NextOffset);
internal sealed record CatalogDraftGroup(string Barcode, int Count, DateTimeOffset Latest, DraftChoice[] OperatorDrafts,
    string? Name = null, string? Brand = null, string? Channel = null,
    InsightV2Result? ProposedInsights = null, string? ProposalAction = null);
internal sealed record ReviewFilter(string Query = "", string Source = "", string Action = "")
{
    internal bool Active => Query.Length > 0 || Source.Length > 0 || Action.Length > 0;
}
internal sealed record DraftChoice(Guid Id, string Label);
internal sealed record CatalogChange(string Action, ProductData Product, int BaseVersion, string? Reason = null);
internal sealed record PendingDraft(Guid Id, ProductData Product, string Action, int BaseVersion,
    string Channel, string? Reason, DateTimeOffset CreatedAt)
{
    internal static PendingDraft Read(CatalogDraft row) => new(row.Id, ProductRules.Read(row.Document),
        row.Action, row.BaseVersion, row.Channel, row.Reason, row.CreatedAt);
}
internal sealed record DraftPage(PendingDraft[] Drafts, int? NextPage);

internal sealed class CatalogConflict(string message) : Exception(message);

internal sealed class ProductCatalog(CatalogDb database, TimeProvider time)
{
    internal const int PageSize = 50;
    private const string QuotaTable = "catalog.draft_quotas";
    private const string QuotaUpsert = """
        INSERT INTO catalog.draft_quotas AS quota ("UserId", "Day", "Count", "CreatedAt", "CreatedBy", "UpdatedAt", "UpdatedBy")
        VALUES ({0}, {1}, 1, {2}, {3}, {2}, {3})
        ON CONFLICT ("UserId", "Day") DO UPDATE
        SET "Count" = quota."Count" + 1, "UpdatedAt" = {2}, "UpdatedBy" = {3}
        WHERE quota."Count" < {4}
        """;
    private const string QuotaPrune = """DELETE FROM catalog.draft_quotas WHERE "UserId" = {0} AND "Day" < {1}""";

    internal async Task<ProductVersion?> LookupAsync(string barcode, CancellationToken cancellation)
    {
        while (true)
        {
            var row = await database.Products.AsNoTracking().SingleOrDefaultAsync(
                row => row.Barcode == barcode && !row.Retired, cancellation);
            if (row is null)
                return null;
            if (row.Served || await database.Products.Where(current => current.Barcode == barcode &&
                    !current.Retired && current.Version == row.Version && !current.Served)
                .ExecuteUpdateAsync(update => update.SetProperty(current => current.Served, true), cancellation) == 1)
                return ProductVersion.Read(row);
        }
    }

    internal async Task<ProductVersion?> GetAsync(string barcode, CancellationToken cancellation) =>
        await database.Products.AsNoTracking().SingleOrDefaultAsync(row => row.Barcode == barcode, cancellation)
            is { } row ? ProductVersion.Read(row) : null;

    internal Task<CatalogRevision[]> HistoryAsync(string barcode, CancellationToken cancellation) =>
        database.Revisions.AsNoTracking()
            .Where(row => database.Products.Any(product => product.Id == row.ProductId && product.Barcode == barcode))
            .OrderByDescending(row => row.Version).ToArrayAsync(cancellation);

    private Task<CatalogProduct?> ProductAsync(string barcode, CancellationToken cancellation) =>
        database.Products.SingleOrDefaultAsync(row => row.Barcode == barcode, cancellation);

    internal async Task<CatalogPage> SearchAsync(string? query, int page, bool showRetired, CancellationToken cancellation)
    {
        var rows = database.Products.AsNoTracking().Where(row => showRetired || !row.Retired);
        var words = ProductRules.SearchText(query ?? "")
            .Split((char[]?)null, StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries);
        foreach (var word in words)
        {
            var barcode = new ProductLookupRequest(word).CanonicalBarcode() ?? word;
            rows = rows.Where(row => row.Barcode != null && (row.Barcode.Contains(barcode) || row.Barcode.Contains(word)) ||
                row.SearchName.Contains(word) || row.SearchBrand.Contains(word));
        }
        var result = await rows.OrderByDescending(row => row.UpdatedAt).ThenBy(row => row.Barcode)
            .Skip((page - 1) * PageSize).Take(PageSize + 1).ToArrayAsync(cancellation);
        return new(result.Take(PageSize).Select(ProductVersion.Read).ToArray(),
            result.Length > PageSize ? page + 1 : null);
    }

    internal const int DiscoveryScanLimit = 100;
    internal const int DiscoveryResultLimit = 20;

    // LI-27a: bound the work before evaluating the shared rules. Offset is over
    // candidates (not matches); a sparse/empty page can still have a continuation.
    internal async Task<CatalogDiscoveryPage> DiscoverAsync(string query, IReadOnlySet<string> labelIds,
        int offset, CancellationToken cancellation)
    {
        // PB-14 reserves nullable barcodes for future support. This consumer contract
        // requires a barcode for identity, detail lookup and served protection.
        var rows = database.Products.AsNoTracking().Where(row => !row.Retired && row.Barcode != null);
        foreach (var word in ProductRules.SearchText(query)
                     .Split((char[]?)null, StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries))
        {
            var barcode = new ProductLookupRequest(word).CanonicalBarcode() ?? word;
            rows = rows.Where(row => (row.Barcode != null && (row.Barcode.Contains(barcode) || row.Barcode.Contains(word))) ||
                row.SearchName.Contains(word) || row.SearchBrand.Contains(word));
        }
        var candidates = await rows.OrderBy(row => row.Barcode).Skip(offset).Take(DiscoveryScanLimit + 1)
            .ToArrayAsync(cancellation);
        var hits = new List<CatalogDiscoveryHit>();
        var examined = 0;
        var incomplete = 0;
        foreach (var row in candidates.Take(DiscoveryScanLimit))
        {
            cancellation.ThrowIfCancellationRequested();
            examined++;
            if (row.Barcode is not { } barcode) continue;
            var product = ProductVersion.Read(row);
            var result = LabelInsightsV2.ForProduct(product);
            var missing = result is null
                ? product.Product.NutritionClassification != "special_purpose"
                : result.Checks.Any(check => check.Outcome == "not_checked" &&
                    (labelIds.Count == 0 || labelIds.Contains(check.Id)));
            if (missing) incomplete++;
            var visible = result?.Labels.Select(label => label.Id).ToArray() ?? [];
            if (!labelIds.All(visible.Contains)) continue;

            // Search is a consumer read: protect returned products from permanent deletion.
            // Never serve a version retired/replaced between scan and marking it served.
            var current = await LookupAsync(barcode, cancellation);
            if (current is null || current.Version != product.Version || current.UpdatedAt != product.UpdatedAt)
                continue;
            decimal? Value(string key) => product.Product.Nutrients is { } values && values.TryGetValue(key, out var value)
                ? value : null;
            hits.Add(new(barcode, product.Product.Name ?? "", product.Product.Brand, product.Product.Quantity,
                product.Product.Basis, product.Version, visible, missing)
            {
                Kcal = Value("kcal"), ProteinG = Value("protein_g"), CarbsG = Value("carbs_g"), FatG = Value("fat_g"),
            });
            if (hits.Count == DiscoveryResultLimit) break;
        }
        return new(LabelInsightsV2.RulesetId, hits, examined, incomplete,
            candidates.Length > examined ? offset + examined : null);
    }

    internal async Task<CatalogDraftGroup[]> QueueAsync(string actor, int page, CancellationToken cancellation,
        ReviewFilter? filter = null)
    {
        filter ??= new();
        var pending = database.Drafts.AsNoTracking().Where(draft => draft.ReviewedAt == null);
        if (filter.Source.Length > 0) pending = pending.Where(draft => draft.Channel == filter.Source);
        if (filter.Action.Length > 0) pending = pending.Where(draft => draft.Action == filter.Action);
        foreach (var word in filter.Query.Split((char[]?)null, StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries))
        {
            // Query JSON scalar fields, not the entire document. Provider SQL is fixed;
            // FromSqlInterpolated binds literal search terms as parameters, not patterns.
            var barcode = new ProductLookupRequest(word).CanonicalBarcode() ?? word;
            var matches = database.Database.IsNpgsql()
                ? database.Drafts.FromSqlInterpolated($"""
                    SELECT * FROM catalog.drafts WHERE
                    strpos("Barcode", {barcode}) > 0 OR strpos("Barcode", {word}) > 0 OR
                    strpos(lower(coalesce("Document"->>'name', '')), lower({word})) > 0 OR
                    strpos(lower(coalesce("Document"->>'brand', '')), lower({word})) > 0
                    """)
                : database.Drafts.FromSqlInterpolated($"""
                    SELECT * FROM drafts WHERE
                    instr("Barcode", {barcode}) > 0 OR instr("Barcode", {word}) > 0 OR
                    instr(lower(coalesce(json_extract("Document", '$.name'), '')), lower({word})) > 0 OR
                    instr(lower(coalesce(json_extract("Document", '$.brand'), '')), lower({word})) > 0
                    """);
            pending = pending.Where(draft => matches.Any(match => match.Id == draft.Id));
        }
        var groups = await pending.GroupBy(draft => draft.Barcode)
            .Select(group => new { Barcode = group.Key, Count = group.Count(), Latest = group.Max(draft => draft.CreatedAt) })
            .OrderByDescending(group => group.Latest).ThenBy(group => group.Barcode)
            .Skip((page - 1) * PageSize).Take(PageSize + 1).ToArrayAsync(cancellation);
        var barcodes = groups.Take(PageSize).Select(group => group.Barcode).ToArray();
        var visible = await pending.Where(draft => barcodes.Contains(draft.Barcode))
            .OrderByDescending(draft => draft.CreatedAt).ThenByDescending(draft => draft.Id)
            .Select(draft => new { draft.Id, draft.Barcode, draft.Action, draft.Document, draft.Channel, draft.Operator })
            .ToArrayAsync(cancellation);
        var choices = visible.Where(draft => draft.Operator == actor).ToLookup(draft => draft.Barcode,
            draft => new DraftChoice(draft.Id, $"{draft.Action} · {ProductRules.Read(draft.Document).Name}"));
        var latest = visible.ToLookup(draft => draft.Barcode);
        var currentRows = await database.Products.AsNoTracking()
            .Where(row => row.Barcode != null && barcodes.Contains(row.Barcode)).ToArrayAsync(cancellation);
        var currentProducts = new Dictionary<string, ProductData>(StringComparer.Ordinal);
        foreach (var current in currentRows)
            if (current.Barcode is { } barcode)
                currentProducts.Add(barcode, ProductVersion.Read(current).Product);
        return groups.Select(group =>
        {
            var row = latest[group.Barcode].FirstOrDefault();
            var product = row is null ? null : ProductRules.Read(row.Document);
            return new CatalogDraftGroup(group.Barcode, group.Count, group.Latest,
                choices[group.Barcode].ToArray(), product?.Name, product?.Brand, row?.Channel,
                product is not null && row?.Action != "retire" ? LabelInsightsV2.Preview(LabelInsightsV2.PublicationEvidence(product, currentProducts.GetValueOrDefault(group.Barcode))) : null, row?.Action);
        }).ToArray();
    }

    internal Task<CatalogDraft[]> DraftsAsync(string barcode, CancellationToken cancellation) =>
        database.Drafts.AsNoTracking().Where(row => row.Barcode == barcode && row.ReviewedAt == null)
            .OrderByDescending(row => row.CreatedAt).ToArrayAsync(cancellation);

    internal async Task<DraftPage> ListDraftsAsync(string? barcode, int page, CancellationToken cancellation)
    {
        var query = database.Drafts.AsNoTracking().Where(row => row.ReviewedAt == null);
        if (barcode is not null)
            query = query.Where(row => row.Barcode == barcode);
        var drafts = await query.OrderByDescending(row => row.CreatedAt).ThenBy(row => row.Id)
            .Skip((page - 1) * PageSize).Take(PageSize + 1).ToArrayAsync(cancellation);
        return new(drafts.Take(PageSize).Select(PendingDraft.Read).ToArray(), drafts.Length > PageSize ? page + 1 : null);
    }

    internal Task<CatalogDraft?> FindDraftAsync(Guid id, CancellationToken cancellation) =>
        database.Drafts.AsNoTracking().SingleOrDefaultAsync(row => row.Id == id && row.ReviewedAt == null, cancellation);

    internal async Task AddDraftAsync(ProductData product, string actor, CancellationToken cancellation)
    {
        var barcode = product.Barcode!;
        await using var transaction = await LockAsync([barcode], cancellation);
        var current = await ProductAsync(barcode, cancellation);
        product = ProductFieldSources.Carry(product, current is null ? null : ProductRules.Read(current.Document), newDraft: true);
        NewDraft(new(current is null ? "add" : "update", product, current?.Version ?? 0), actor, "admin", null);
        AddAudit("admin", "add_draft", barcode, null, null, product);
        await CommitAsync(transaction, cancellation);
    }

    // AV-11: reserve the check under the same product lock as edit/apply/approval.
    // The lock is released before contacting Anthropic.
    internal async Task ReserveAiCheckAsync(AdminAiCheck check, string expectedDocument, CancellationToken cancellation)
    {
        await using var transaction = await LockAsync([check.Barcode], cancellation);
        var draft = await PendingDraftForWriteAsync(check.Barcode, check.DraftId, cancellation);
        if (draft.Action == "retire" || draft.Document != expectedDocument)
            throw new CatalogConflict("This draft changed. Reload before starting a new check.");
        database.AiChecks.Add(check);
        await CommitAsync(transaction, cancellation);
    }

    internal async Task<Guid> ReviseDraftAsync(string barcode, Guid id, ProductData product,
        string reason, string actor, string channel, CancellationToken cancellation,
        IReadOnlyDictionary<string, FieldSource>? applied = null, Guid? aiCheckId = null, bool sourceLinkApplied = false)
    {
        await using var transaction = await LockAsync([barcode], cancellation);
        var draft = await PendingDraftForWriteAsync(barcode, id, cancellation);
        if (aiCheckId is { } checkId)
        {
            var check = await database.AiChecks.SingleOrDefaultAsync(row => row.Id == checkId &&
                row.DraftId == id && row.Barcode == barcode, cancellation);
            var latest = await database.AiChecks.AsNoTracking().Where(row => row.DraftId == id && row.Barcode == barcode)
                .OrderByDescending(row => row.CheckedAt).ThenByDescending(row => row.Id)
                .Select(row => row.Id).FirstOrDefaultAsync(cancellation);
            if (check is null || check.Outcome != "ok" || check.AppliedAt != null || latest != checkId ||
                (applied?.Count ?? 0) == 0 && !sourceLinkApplied)
                throw new CatalogConflict("This AI check is stale or already applied. Reload the draft before continuing.");
            // AV-23: the receipt counts the source link as one applied item; fieldSources stay per nutrient.
            check.AppliedAt = time.GetUtcNow();
            check.Applied = (applied?.Count ?? 0) + (sourceLinkApplied ? 1 : 0);
        }
        if (draft.Action == "retire")
            throw new CatalogConflict("Retirement drafts have no editable product fields.");
        var previous = ProductRules.Read(draft.Document);
        product = ProductFieldSources.Carry(LabelInsightsV2.PublicationEvidence(product, previous), previous, newDraft: false, applied);
        product = ChatWebEvidence.Carry(product, previous);
        var replacement = NewDraft(new(draft.Action, product, draft.BaseVersion, reason),
            draft.Operator, draft.Channel, draft.SubmitterId);
        ResolveDraft(draft, "superseded");
        AddAudit(channel, "update_draft", barcode, reason, previous, product);
        await CommitAsync(transaction, cancellation);
        return replacement.Id;
    }

    internal async Task DeleteDraftAsync(string barcode, Guid id, string reason, string actor,
        string channel, CancellationToken cancellation)
    {
        await using var transaction = await LockAsync([barcode], cancellation);
        var draft = await PendingDraftForWriteAsync(barcode, id, cancellation);
        if (channel == "via_mcp" && (draft.Channel != channel || draft.Operator != actor))
            throw new CatalogConflict("Only your own MCP drafts can be withdrawn through this tool.");
        ResolveDraft(draft, "deleted");
        AddAudit(channel, "delete_draft", barcode, reason, ProductRules.Read(draft.Document), null);
        await CommitAsync(transaction, cancellation);
    }

    private async Task<CatalogDraft> PendingDraftForWriteAsync(string barcode, Guid id, CancellationToken cancellation) =>
        await database.Drafts.SingleOrDefaultAsync(row => row.Id == id &&
            row.Barcode == barcode && row.ReviewedAt == null, cancellation) ??
        throw new CatalogConflict("That draft changed or is no longer pending. Reload the review queue.");

    internal async Task PublishAsync(CatalogChange change, string actor, CancellationToken cancellation)
    {
        await using var transaction = await LockAsync([change.Product.Barcode!], cancellation);
        var current = await ProductAsync(change.Product.Barcode!, cancellation);
        change = change with { Product = ProductFieldSources.Carry(change.Product,
            current is null ? null : ProductRules.Read(current.Document), newDraft: false) };
        await ApplyAsync(change, "admin", cancellation);
        await CommitAsync(transaction, cancellation);
    }

    internal async Task DeleteAsync(string barcode, int version, string reason, string actor,
        CancellationToken cancellation)
    {
        await using var transaction = await LockAsync([barcode], cancellation);
        var row = await ProductAsync(barcode, cancellation);
        if (row is null || !row.Retired || row.Served || row.Version != version)
            throw new CatalogConflict("Only a retired product that has never been served can be deleted.");
        await CloseDraftsAsync(barcode, null, cancellation);
        AddAudit("admin", "delete", barcode, reason, ProductVersion.Read(row), null);
        database.Products.Remove(row);
        await CommitAsync(transaction, cancellation);
    }

    internal async Task<CatalogDraft?> SubmitAsync(ProductData product, UserAccount user, bool seeder,
        string? operatorEmail, int limit, CancellationToken cancellation)
    {
        await using var transaction = await LockAsync([product.Barcode!], cancellation);
        var approved = await ProductAsync(product.Barcode!, cancellation);
        if (approved is not null)
            throw new CatalogConflict("This barcode already has a catalog entry.");
        product = product with { FieldSources = null };
        var document = ProductRules.Encode(product);
        var existing = await database.Drafts.AsNoTracking().FirstOrDefaultAsync(row =>
            row.Barcode == product.Barcode && row.SubmitterId == user.Id && row.ReviewedAt == null &&
            row.Document == document, cancellation);
        if (existing is not null)
            return existing;
        if (!seeder)
        {
            var day = Ahaarly.Api.Credits.CreditsUnits.IstDay(time.GetUtcNow());
            // PB-15: this upsert bypasses the context, so it sets the row metadata itself.
            var npgsql = database.Database.IsNpgsql();
            var used = await database.Database.ExecuteSqlRawAsync(npgsql ? QuotaUpsert : QuotaUpsert.Replace(QuotaTable, "draft_quotas"),
                [user.Id, day, database.Now(), database.Actor, limit], cancellation);
            if (used == 0)
                return null;
            await database.Database.ExecuteSqlRawAsync(npgsql ? QuotaPrune : QuotaPrune.Replace(QuotaTable, "draft_quotas"),
                [user.Id, day], cancellation);
        }
        var draft = NewDraft(new("add", product, 0), operatorEmail, "android", user.Id);
        await CommitAsync(transaction, cancellation);
        return draft;
    }

    internal async Task<Guid> ProposeAsync(CatalogChange change, string actor, string tool, CancellationToken cancellation)
    {
        await using var transaction = await LockAsync([change.Product.Barcode!], cancellation);
        var current = await ProductAsync(change.Product.Barcode!, cancellation);
        CheckVersion(change, current);
        change = change with { Product = ProductFieldSources.Carry(change.Product,
            current is null ? null : ProductRules.Read(current.Document), newDraft: true) };
        var draft = NewDraft(change, actor, "via_mcp", null);
        AddAudit("via_mcp", tool, draft.Barcode, change.Reason,
            current is null ? null : ProductVersion.Read(current), change.Product);
        await CommitAsync(transaction, cancellation);
        return draft.Id;
    }

    internal async Task<ProductVersion> ApproveDraftAsync(string barcode, Guid id, ProductData? edited,
        string? reason, string actor, string channel, CancellationToken cancellation)
    {
        await using var transaction = await LockAsync([barcode], cancellation);
        var draft = await PendingDraftForWriteAsync(barcode, id, cancellation);
        var original = ProductRules.Read(draft.Document);
        var candidate = edited is null ? original
            : ChatWebEvidence.Carry(ProductFieldSources.Carry(
                LabelInsightsV2.PublicationEvidence(edited, original), original, newDraft: false), original);
        var published = await ApplyAsync(new(draft.Action, candidate,
            draft.BaseVersion, reason ?? draft.Reason), channel, cancellation, draft.Id);
        await CommitAsync(transaction, cancellation);
        return ProductVersion.Read(published);
    }

    internal async Task RejectDraftGroupAsync(string barcode, string reason, string actor, CancellationToken cancellation)
    {
        await using var transaction = await LockAsync([barcode], cancellation);
        var drafts = await CloseDraftsAsync(barcode, null, cancellation);
        if (drafts.Length == 0)
            throw new CatalogConflict("That group has already been reviewed.");
        AddAudit("admin", "reject_group", barcode, reason,
            drafts.Select(row => ProductRules.Read(row.Document)).ToArray(), null);
        await CommitAsync(transaction, cancellation);
    }

    internal async Task BulkApproveAsync(Guid[] ids, string actor, CancellationToken cancellation)
    {
        var barcodes = await database.Drafts.AsNoTracking().Where(row => ids.Contains(row.Id))
            .Select(row => row.Barcode).Distinct().ToArrayAsync(cancellation);
        if (barcodes.Length != ids.Length)
            throw new CatalogConflict("Select one pending operator draft per barcode.");
        await using var transaction = await LockAsync(barcodes, cancellation);
        var drafts = await database.Drafts.Where(row => ids.Contains(row.Id) &&
            row.ReviewedAt == null && row.Operator == actor).ToArrayAsync(cancellation);
        if (drafts.Length != ids.Length)
            throw new CatalogConflict("Bulk approval is limited to your pending operator drafts.");
        foreach (var draft in drafts)
            await ApplyAsync(new(draft.Action, ProductRules.Read(draft.Document), draft.BaseVersion, draft.Reason),
                "admin", cancellation, draft.Id);
        await CommitAsync(transaction, cancellation);
    }

    internal Task LogToolAsync(string action, string? barcode, string outcome, CancellationToken cancellation)
    {
        AddAudit("via_mcp", action, barcode, outcome, null, null);
        return database.SaveChangesAsync(cancellation);
    }

    private CatalogDraft NewDraft(CatalogChange change, string? actor, string channel, Guid? submitter)
    {
        var draft = new CatalogDraft
        {
            Barcode = change.Product.Barcode!,
            Document = ProductRules.Encode(change.Product),
            Action = change.Action,
            BaseVersion = change.BaseVersion,
            Operator = actor,
            Channel = channel,
            SubmitterId = submitter,
            Reason = change.Reason,
        };
        database.Drafts.Add(draft);
        return draft;
    }

    private async Task<CatalogProduct> ApplyAsync(CatalogChange change, string channel,
        CancellationToken cancellation, Guid? selected = null)
    {
        var barcode = change.Product.Barcode!;
        var row = await ProductAsync(barcode, cancellation);
        CheckVersion(change, row);
        var before = row is null ? null : ProductVersion.Read(row);
        if (row is null)
        {
            row = new CatalogProduct { Barcode = barcode, Document = "", SearchName = "", SearchBrand = "" };
            database.Products.Add(row);
        }
        if (change.Action is "add" or "update")
        {
            // LI-25a: inherited classification is not evidence for a changed identity/source.
            var candidate = LabelInsightsV2.PublicationEvidence(change.Product, before?.Product);
            row.Document = ProductRules.Encode(candidate);
            row.SearchName = ProductRules.SearchText(change.Product.Name!);
            row.SearchBrand = ProductRules.SearchText(change.Product.Brand ?? "");
        }
        if (change.Action is "retire" or "restore")
            row.Retired = change.Action == "retire";
        row.Version++;

        database.Revisions.Add(new CatalogRevision
        {
            ProductId = row.Id, Version = row.Version, Document = row.Document, Retired = row.Retired,
        });
        if (selected.HasValue)
            await CloseDraftsAsync(barcode, selected, cancellation);
        var action = selected.HasValue && channel == "via_mcp" ? "approve_draft" : change.Action;
        AddAudit(channel, action, barcode, change.Reason, before,
            new { Product = ProductRules.Read(row.Document), row.Version, row.Retired });
        return row;
    }

    private async Task<CatalogDraft[]> CloseDraftsAsync(string barcode, Guid? approved,
        CancellationToken cancellation)
    {
        var drafts = await database.Drafts.Where(row => row.Barcode == barcode && row.ReviewedAt == null)
            .ToArrayAsync(cancellation);
        foreach (var draft in drafts)
            ResolveDraft(draft, draft.Id == approved ? "approved" : "closed");
        return drafts;
    }

    private void ResolveDraft(CatalogDraft draft, string decision)
    {
        draft.SubmitterId = null;
        draft.ReviewedAt = time.GetUtcNow();
        draft.Decision = decision;
    }

    private static void CheckVersion(CatalogChange change, CatalogProduct? row)
    {
        if ((row?.Version ?? 0) != change.BaseVersion)
            throw new CatalogConflict("This product changed. Reload it before applying this change.");
        if (change.Action == "add" && row is not null || change.Action != "add" && row is null ||
            change.Action == "retire" && row?.Retired == true ||
            change.Action == "restore" && row?.Retired == false)
            throw new CatalogConflict("The requested action no longer applies to this product.");
    }

    private async Task<IDbContextTransaction> LockAsync(string[] barcodes, CancellationToken cancellation)
    {
        // Admin routes pass the barcode from the URL; reject anything that is not a stored GTIN key
        // before it reaches the advisory lock, so a typo is a conflict page and not a 5xx.
        if (barcodes.Any(barcode => barcode.Length is < 8 or > 14 || !barcode.All(char.IsAsciiDigit)))
            throw new CatalogConflict("Enter a valid barcode.");
        var transaction = await database.Database.BeginTransactionAsync(cancellation);
        try
        {
            if (database.Database.IsNpgsql())
                foreach (var barcode in barcodes.Distinct().Order(StringComparer.Ordinal))
                    await database.Database.ExecuteSqlInterpolatedAsync(
                        $"SELECT pg_advisory_xact_lock({long.Parse(barcode)})", cancellation);
            return transaction;
        }
        catch
        {
            await transaction.DisposeAsync();
            throw;
        }
    }

    private async Task CommitAsync(IDbContextTransaction transaction, CancellationToken cancellation)
    {
        try
        {
            await database.SaveChangesAsync(cancellation);
            await transaction.CommitAsync(cancellation);
        }
        catch (DbUpdateConcurrencyException)
        {
            database.ChangeTracker.Clear();
            throw new CatalogConflict("This product changed. Reload it before applying this change.");
        }
    }

    // PB-15: the entry's CreatedBy is the request's actor, set by the context.
    private void AddAudit(string channel, string action, string? barcode, string? reason,
        object? before, object? after) =>
        database.Audit.Add(new CatalogAudit
        {
            Channel = channel, Action = action, Barcode = barcode, Reason = reason,
            Before = before is null ? null : ProductRules.Encode(before),
            After = after is null ? null : ProductRules.Encode(after),
        });
}
