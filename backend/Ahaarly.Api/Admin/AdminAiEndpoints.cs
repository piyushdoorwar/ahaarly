using System.Collections.Concurrent;
using Ahaarly.Api.Catalog;
using Ahaarly.Api.Operations;
using Microsoft.EntityFrameworkCore;
using Npgsql;

namespace Ahaarly.Api.Admin;

/// <summary>Spec 35 routes. They sit in the /admin group, so Cloudflare Access, the email
/// allowlist and the same-origin POST rule run first (AV-19).</summary>
internal static class AdminAiEndpoints
{
    internal const string SettingsPath = "/admin/settings/ai";

    internal static void MapAdminAi(this RouteGroupBuilder admin)
    {
        admin.MapGet("/settings/ai", Settings);
        admin.MapPost("/settings/ai", SaveSettings);
        admin.MapPost("/review/{barcode}/check/{id:guid}", Check);
        admin.MapGet("/review/next-unchecked", NextUnchecked);
        admin.MapPost("/review/{barcode}/apply/{id:guid}", Apply);
    }

    private static async Task<IResult> Settings(HttpContext http, CatalogDb db, AdminAiSettings settings,
        IAnthropicGateway anthropic, AdminModelListCache modelCache, CancellationToken ct)
    {
        if (!settings.Configured)
            return AdminViews.AiNotConfigured();
        var row = await db.AiKeys.AsNoTracking().SingleOrDefaultAsync(key => key.Email == AdminAccess.Actor(http), ct);
        IReadOnlyList<AiModel>? models = null;
        if (row is not null)
        {
            if (modelCache.TryGet(row.Email, row.SetAt, out var cached))
            {
                models = cached;
            }
            else if (AdminAiCrypto.Open(settings.EncryptionKey!, row.Email, row.Ciphertext) is { } apiKey)
            {
                var listed = await anthropic.ListModelsAsync(apiKey, ct);
                if (listed.Outcome == KeyCheck.Ok)
                {
                    models = listed.Models;
                    modelCache.Set(row.Email, row.SetAt, listed.Models);
                }
            }
        }
        return AdminViews.AiSettings(row, models);
    }

    private static async Task<IResult> SaveSettings(HttpContext http, CatalogDb db, AdminAiSettings settings,
        IAnthropicGateway anthropic, AdminAiLocks locks, AdminModelListCache modelCache, TimeProvider time, CancellationToken ct)
    {
        if (!settings.Configured)
            return AdminViews.AiNotConfigured();
        var email = AdminAccess.Actor(http);
        await using var gate = await locks.AcquireAsync(db, email, ct);
        if (gate is null)
            return AdminViews.AiCheckProblem("An AI check or key change is running. Reload settings when it finishes.", 409, SettingsPath);
        var form = http.Request.HasFormContentType ? await http.Request.ReadFormAsync(ct) : new FormCollection([]);
        var row = await db.AiKeys.SingleOrDefaultAsync(key => key.Email == email, ct);
        switch (form["intent"].ToString())
        {
            case "remove":
                if (row is not null)
                {
                    db.AiKeys.Remove(row);
                    db.Audit.Add(new CatalogAudit { Action = "ai_key_removed", Channel = "admin" });
                    await db.SaveChangesAsync(ct);
                }
                modelCache.Invalidate(email);
                return AdminViews.RedirectNotice(SettingsPath, "ai-key-removed");

            case "model":
                if (row is null || AdminAiCrypto.Open(settings.EncryptionKey!, email, row.Ciphertext) is not { } stored)
                    return AdminViews.AiSettings(row, null, "Save a key before choosing a model.", 400);
                var available = await anthropic.ListModelsAsync(stored, ct);
                if (available.Outcome != KeyCheck.Ok)
                    return AdminViews.AiSettings(row, null, "Could not reach Anthropic to list models. Try again.", 503);
                var choice = available.Models.FirstOrDefault(model => model.Id == form["model"].ToString());
                if (choice is null)
                    return AdminViews.AiSettings(row, available.Models, "Choose one of the listed models.", 400);
                row.Model = choice.Id;
                row.ModelWebSearch = choice.WebSearch;
                db.Audit.Add(new CatalogAudit { Action = "ai_model_set", Channel = "admin", Reason = choice.Id });
                await db.SaveChangesAsync(ct);
                return AdminViews.RedirectNotice(SettingsPath, "ai-model-saved");

            case "save":
                var apiKey = form["apiKey"].ToString().Trim();
                if (!PlausibleKey(apiKey))
                    return AdminViews.AiSettings(row, null, "Paste the whole API key from the Anthropic Console.", 400);
                // AV-03: one inexpensive authenticated call before anything is stored.
                var check = await anthropic.ListModelsAsync(apiKey, ct);
                if (check.Outcome == KeyCheck.Rejected)
                    return AdminViews.AiSettings(row, null, "Anthropic did not accept this key. Nothing was stored.", 400);
                if (check.Outcome != KeyCheck.Ok)
                    return AdminViews.AiSettings(row, null, "Could not reach Anthropic to check this key. Nothing was stored. Try again.", 503);
                var replaced = row is not null;
                row ??= db.AiKeys.Add(new AdminAiKey { Email = email, Ciphertext = [] }).Entity;
                row.Ciphertext = AdminAiCrypto.Seal(settings.EncryptionKey!, email, apiKey);
                row.SetAt = time.GetUtcNow();
                row.LastUsedAt = null;
                modelCache.Set(email, row.SetAt, check.Models);
                var model = check.Models.FirstOrDefault(item => item.Id == row.Model)
                    ?? check.Models.FirstOrDefault(item => item.Id == settings.DefaultModel)
                    ?? check.Models.FirstOrDefault(item => item.WebSearch);
                row.Model = model?.Id;
                row.ModelWebSearch = model?.WebSearch ?? false;
                // AV-02: operator and time only (CreatedBy and CreatedAt), never the key.
                db.Audit.Add(new CatalogAudit { Action = replaced ? "ai_key_replaced" : "ai_key_set", Channel = "admin" });
                await db.SaveChangesAsync(ct);
                return AdminViews.RedirectNotice(SettingsPath, replaced ? "ai-key-replaced" : "ai-key-saved");

            default:
                return AdminViews.AiSettings(row, null, "Choose an action.", 400);
        }
    }

    // AV-06 to AV-12, AV-17, AV-18, AV-21: one check of one exact pending draft revision,
    // run in the request with the operator's own key. Nothing in the draft changes here.
    private static async Task<IResult> Check(string barcode, Guid id, HttpContext http, CatalogDb db,
        ProductCatalog catalog, AdminAiSettings settings, IAnthropicGateway anthropic, AdminAiLocks locks, TimeProvider time, CancellationToken ct)
    {
        if (!settings.Configured)
            return AdminViews.AiNotConfigured();
        var queue = ReviewQueueContext.Read(http);
        var back = queue.DraftLink(barcode, id);
        var email = AdminAccess.Actor(http);
        await using var gate = await locks.AcquireAsync(db, email, ct);
        if (gate is null)
            return AdminViews.AiCheckProblem("A check or key change is already running for you. Reload the draft.", 409, back);
        var form = http.Request.HasFormContentType ? await http.Request.ReadFormAsync(ct) : new FormCollection([]);
        if (!Guid.TryParseExact(form["requestId"].ToString(), "D", out var requestId) ||
            requestId.Version != 7)
            return AdminViews.AiCheckProblem("Reload the draft to start a new AI check.", 400, back);
        var existing = await db.AiChecks.AsNoTracking().SingleOrDefaultAsync(row => row.Id == requestId, ct);
        if (existing is not null)
        {
            if (existing.Operator != email || existing.DraftId != id || existing.Barcode != barcode)
                return AdminViews.AiCheckProblem("Reload the draft to start a new AI check.", 409, back);
            if (existing.Outcome == "pending")
                return AdminViews.AiCheckProblem("The outcome of this check is uncertain. Reload the draft before deciding whether to start a new check.", 409, back);
            return AdminViews.RedirectNotice(back, existing.Outcome == "ok" ? "ai-check-done" : "ai-check-failed");
        }
        var draft = await db.Drafts.AsNoTracking().SingleOrDefaultAsync(row => row.Id == id && row.Barcode == barcode &&
            row.ReviewedAt == null, ct);
        if (draft is null || draft.Action == "retire")
            return AdminViews.AiCheckProblem("This draft is no longer pending, or it has no product fields to check. Reload the draft.", 404, back);
        var key = await db.AiKeys.AsNoTracking().SingleOrDefaultAsync(row => row.Email == email, ct);
        if (KeyProblem(key) is { } problem)
            return AdminViews.AiCheckProblem(problem, 409, back, settingsLink: true);
        if (await RemainingAsync(db, settings, email, time, ct) <= 0)
            return AdminViews.AiCheckProblem($"You have used today's {settings.DailyChecks} checks. Uncertain checks reserve allowance until the next UTC day. The count starts again at 00:00 UTC.", 429, back);
        if (AdminAiCrypto.Open(settings.EncryptionKey!, email, key!.Ciphertext) is not { } apiKey)
            return AdminViews.AiCheckProblem("Your saved key could not be read. Save it again in AI check settings.", 409, back, settingsLink: true);
        {
            var product = ProductRules.Read(draft.Document);
            var model = key.Model!;
            var check = new AdminAiCheck
            {
                Id = requestId, DraftId = draft.Id, Barcode = barcode, Operator = email,
                CheckedAt = time.GetUtcNow(), Model = model, Outcome = "pending",
                Failure = "The check has no confirmed result. Reload before starting another check.",
            };
            try { await catalog.ReserveAiCheckAsync(check, draft.Document, ct); }
            catch (CatalogConflict conflict) { return AdminViews.AiCheckProblem(conflict.Message, 409, back); }
            catch (DbUpdateException)
            {
                // Reservation did not return a confirmed commit; never call the provider.
                return AdminViews.AiCheckProblem("The check reservation could not be confirmed. Reload the draft before trying again.", 503, back);
            }
            AiReply? reply = null;
            AiCheckResult? result = null;
            string? failure;
            using (var timeout = CancellationTokenSource.CreateLinkedTokenSource(ct))
            {
                timeout.CancelAfter(settings.Timeout);
                try
                {
                    reply = await anthropic.ReviewAsync(apiKey,
                        AdminAiReview.Request(product, model, settings.MaxTokens, settings.WebSearchMaxUses), timeout.Token);
                    failure = AdminAiReview.Unusable(reply);
                    if (failure is null)
                        result = AdminAiReview.Validate(product, reply.Review!.Value, reply.SearchedUrls);
                }
                catch (AdminAiFailure error)
                {
                    failure = error.Message;
                }
                catch (OperationCanceledException) when (!ct.IsCancellationRequested)
                {
                    failure = $"The check took longer than {(int)settings.Timeout.TotalSeconds} seconds and was stopped.";
                }
                catch (OperationCanceledException) when (ct.IsCancellationRequested)
                {
                    // Leave the durable pending receipt: the remote outcome is unknown.
                    throw;
                }
            }
            var now = time.GetUtcNow();
            check.InputTokens = reply?.InputTokens ?? 0;
            check.OutputTokens = reply?.OutputTokens ?? 0;
            check.Searches = reply?.Searches ?? 0;
            check.CostEstimate = reply is null ? null : settings.Price(model)?.Estimate(reply.InputTokens, reply.OutputTokens, reply.Searches);
            check.Outcome = result is null ? "failed" : "ok";
            check.Failure = failure;
            check.Result = result?.Encode();
            check.Dropped = result?.Dropped ?? 0;
            // AV-11: earlier results stay in the audit log when a check is run again.
            db.Audit.Add(new CatalogAudit
            {
                Barcode = barcode,
                Action = "ai_check",
                Channel = "admin",
                Reason = result is null ? Clip("failed: " + failure) : $"ok: draft {draft.Id}, {result.Flags.Length} flag(s), {result.Suggestions.Length} suggestion(s), {result.Dropped} dropped",
                After = result?.Encode(),
            });
            var stored = await db.AiKeys.SingleOrDefaultAsync(row => row.Email == email, CancellationToken.None);
            if (stored is not null && stored.Ciphertext.SequenceEqual(key.Ciphertext) && stored.Model == key.Model)
                stored.LastUsedAt = now;
            try { await db.SaveChangesAsync(CancellationToken.None); }
            catch (Exception error) when (error is DbUpdateException or NpgsqlException or TimeoutException)
            {
                return AdminViews.AiCheckProblem("The check outcome could not be confirmed. Reload the draft before deciding whether to start another check.", 503, back);
            }
            return AdminViews.RedirectNotice(back, result is null ? "ai-check-failed" : "ai-check-done");
        }
    }

    // AV-13 to AV-16: the operator's chosen values from one check become a new draft revision
    // through the SC-12 edit path. Nothing here approves; identity doubts need the operator's tick.
    private static async Task<IResult> Apply(string barcode, Guid id, HttpContext http, CatalogDb db,
        ProductCatalog catalog, AdminAiSettings settings, TimeProvider time, CancellationToken ct)
    {
        if (!settings.Configured)
            return AdminViews.AiNotConfigured();
        var queue = ReviewQueueContext.Read(http);
        var back = queue.Link($"/admin/review/{barcode}");
        var check = await db.AiChecks.AsNoTracking().SingleOrDefaultAsync(row => row.Id == id && row.Barcode == barcode, ct);
        var draft = check is null ? null : await db.Drafts.AsNoTracking().SingleOrDefaultAsync(row =>
            row.Id == check.DraftId && row.Barcode == barcode && row.ReviewedAt == null, ct);
        if (check is null || check.Outcome != "ok" || AiCheckResult.Read(check.Result) is not { } result)
            return AdminViews.AiCheckProblem("This AI check has no values to apply.", 404, back);
        if (draft is null || draft.Action == "retire")
            return AdminViews.AiCheckProblem("This AI check read an earlier version of the draft, so it is stale. Run the check again on the current draft.", 409, back);
        var form = http.Request.HasFormContentType ? await http.Request.ReadFormAsync(ct) : null;
        var picked = (form?["apply"].ToArray() ?? []).Select(value => int.TryParse(value, out var index) ? index : -1)
            .Distinct().ToArray();
        // AV-23: the cited page as source link can be applied with or without values.
        var link = form?["sourceLink"].ToString() == "yes" ? result.Reference : null;
        if (form?["sourceLink"].ToString() == "yes" && link is null)
            return AdminViews.AiCheckProblem("This AI check proposed no source link. Reload the draft and select again.", 400, back);
        if (picked.Length == 0 && link is null)
            return AdminViews.AiCheckProblem("Select at least one value or the source link to apply.", 400, back);
        if (picked.Any(index => index < 0 || index >= result.Suggestions.Length))
            return AdminViews.AiCheckProblem("Reload the draft and select the values again.", 400, back);
        var chosen = picked.Select(index => result.Suggestions[index]).ToArray();
        if (chosen.GroupBy(suggestion => suggestion.Field).Any(group => group.Count() > 1))
            return AdminViews.AiCheckProblem("Select one value per field.", 400, back);
        var confirmed = form?["sameProduct"].ToString() == "yes";
        var doubtful = chosen.Where(suggestion => NeedsIdentityTick(result, suggestion)).ToArray();
        var doubtfulLink = link is not null && NeedsIdentityTick(result, link);
        if ((doubtful.Length > 0 || doubtfulLink) && !confirmed)
            return AdminViews.AiCheckProblem("Some selected values may come from a different product. Tick Same product, checked by me, if you checked that they match.", 400, back);
        // AV-14: re-check the citation on the stored record before anything is written.
        if (chosen.Any(suggestion => string.IsNullOrWhiteSpace(suggestion.Quote) || !ProductRules.AllowedSourceUrl(suggestion.Url)) ||
            link is not null && !ProductRules.AllowedSourceUrl(link.Url))
            return AdminViews.AiCheckProblem("Only values with a cited page and a quote can be applied.", 400, back);

        var current = ProductRules.Read(draft.Document);
        var nutrients = new Dictionary<string, decimal>(current.Nutrients ?? [], StringComparer.Ordinal);
        foreach (var suggestion in chosen)
            nutrients[suggestion.Field] = suggestion.Value;
        var errors = new Dictionary<string, string>();
        // AV-23: the link never changes source; a label_photo draft stays label_photo and gains it.
        var product = ProductRules.Validate(current with
        {
            Nutrients = nutrients,
            SourceUrl = link?.Url ?? current.SourceUrl,
        }, errors);
        if (errors.Count > 0)
            return AdminViews.AiCheckProblem("The draft would not be valid with these values: " +
                string.Join(" ", errors.Values.Distinct()), 400, back);
        var today = time.GetUtcNow().UtcDateTime.ToString("yyyy-MM-dd", System.Globalization.CultureInfo.InvariantCulture);
        var applied = chosen.ToDictionary(suggestion => suggestion.Field, suggestion => new FieldSource(suggestion.Url, today),
            StringComparer.Ordinal);
        var reason = $"AI check: {chosen.Length} {(chosen.Length == 1 ? "field" : "fields")} from cited pages" +
            (link is null ? "" : current.SourceUrl is { Length: > 0 } old && old != link.Url
                ? $"; source link corrected from {old} to {link.Url}" : $"; source link set to {link.Url}") +
            (doubtful.Length > 0 || doubtfulLink ? "; same product, checked by operator" : "");
        Guid revised;
        try
        {
            revised = await catalog.ReviseDraftAsync(barcode, draft.Id, product, reason, AdminAccess.Actor(http), "admin", ct, applied, check.Id,
                sourceLinkApplied: link is not null);
        }
        catch (CatalogConflict conflict)
        {
            return AdminViews.AiCheckProblem(conflict.Message, 409, back);
        }
        catch (Exception error) when (error is DbUpdateException or NpgsqlException or TimeoutException)
        {
            return AdminViews.AiCheckProblem("The application outcome could not be confirmed. Reload the draft and check its current revision before retrying.", 503, back);
        }
        // WS-14f-6: Apply selected stays on the same draft, now its new revision.
        return AdminViews.RedirectNotice(queue.DraftLink(barcode, revised), "ai-applied");
    }

    /// <summary>AV-15: a suggestion from a page that may show another product needs the tick.</summary>
    internal static bool NeedsIdentityTick(AiCheckResult result, AiSuggestion suggestion) =>
        result.Identity.SameProduct != "yes" || suggestion.BarcodeOnPage == "different";

    /// <summary>AV-23 with AV-15: the proposed source link needs the same tick.</summary>
    internal static bool NeedsIdentityTick(AiCheckResult result, AiReference reference) =>
        result.Identity.SameProduct != "yes" || reference.BarcodeOnPage == "different";

    // AV-06: moves through the filtered queue one unchecked (or stale) product group at a time.
    private static async Task<IResult> NextUnchecked(HttpContext http, CatalogDb db, ProductCatalog catalog,
        AdminAiSettings settings, CancellationToken ct)
    {
        var queue = ReviewQueueContext.Read(http);
        var after = http.Request.Query["after"].ToString();
        var order = new List<(string Barcode, bool Unchecked)>();
        for (var page = 1; page <= 20; page++)
        {
            var groups = await catalog.QueueAsync(AdminAccess.Actor(http), page, ct, queue.Filter);
            var visible = groups.Take(ProductCatalog.PageSize).Select(group => group.Barcode).ToArray();
            var states = await QueueStatesAsync(db, settings, visible, ct);
            order.AddRange(visible.Select(barcode => (barcode, states?.GetValueOrDefault(barcode) is not { Unchecked: false })));
            if (groups.Length <= ProductCatalog.PageSize)
                break;
        }
        // After the current group first, then wrap round to the start of the view.
        var start = order.FindIndex(item => item.Barcode == after) + 1;
        var next = order.Skip(start).Concat(order.Take(start))
            .FirstOrDefault(item => item.Unchecked && item.Barcode != after).Barcode;
        if (next is not null)
            return Results.Redirect(new ReviewQueueContext(queue.Filter, 1).Link($"/admin/review/{next}"));
        return AdminViews.RedirectNotice(new ReviewQueueContext(queue.Filter, 1).Link("/admin/review"), "no-unchecked");
    }

    private static string? KeyProblem(AdminAiKey? key) => key switch
    {
        null => "Save your Anthropic API key in AI check settings to run checks.",
        { Model: null } => "Choose a model in AI check settings.",
        { ModelWebSearch: false } => "The chosen model does not support web search, which the check needs. Choose another model in AI check settings.",
        _ => null,
    };

    /// <summary>AV-17: successful and uncertain reserved checks count; confirmed failures release allowance.</summary>
    private static async Task<int> RemainingAsync(CatalogDb db, AdminAiSettings settings, string email,
        TimeProvider time, CancellationToken ct)
    {
        var today = new DateTimeOffset(time.GetUtcNow().UtcDateTime.Date, TimeSpan.Zero);
        var used = await db.AiChecks.CountAsync(row => row.Operator == email && (row.Outcome == "ok" || row.Outcome == "pending") &&
            row.CheckedAt >= today && row.CheckedAt < today.AddDays(1), ct);
        return Math.Max(0, settings.DailyChecks - used);
    }

    /// <summary>AV-06, AV-11: the newest check of each pending draft, and whether an older
    /// revision of the group was checked (shown as stale).</summary>
    internal static async Task<AiReviewContext?> ReviewContextAsync(HttpContext http, CatalogDb db,
        AdminAiSettings settings, TimeProvider time, string barcode, CatalogDraft[] drafts, CancellationToken ct)
    {
        if (!settings.Configured)
            return null;
        var email = AdminAccess.Actor(http);
        var key = await db.AiKeys.AsNoTracking().SingleOrDefaultAsync(row => row.Email == email, ct);
        var checks = (await db.AiChecks.AsNoTracking().Where(row => row.Barcode == barcode).ToListAsync(ct))
            .OrderByDescending(row => row.CheckedAt).ThenByDescending(row => row.Id).ToList();
        var pending = drafts.Select(draft => draft.Id).ToHashSet();
        var latest = checks.Where(row => pending.Contains(row.DraftId)).GroupBy(row => row.DraftId)
            .ToDictionary(group => group.Key, group => group.First());
        return new(key is not null, KeyProblem(key), await RemainingAsync(db, settings, email, time, ct), latest,
            checks.Any(row => !pending.Contains(row.DraftId)));
    }

    /// <summary>AV-06: not checked, checked (flags and suggestions), stale, or failed, per group.</summary>
    internal static async Task<IReadOnlyDictionary<string, AiQueueState>?> QueueStatesAsync(CatalogDb db,
        AdminAiSettings settings, string[] barcodes, CancellationToken ct)
    {
        if (!settings.Configured)
            return null;
        var pending = (await db.Drafts.AsNoTracking().Where(row => barcodes.Contains(row.Barcode) && row.ReviewedAt == null)
            .Select(row => row.Id).ToListAsync(ct)).ToHashSet();
        var checks = (await db.AiChecks.AsNoTracking().Where(row => barcodes.Contains(row.Barcode))
            .Select(row => new { row.Barcode, row.DraftId, row.CheckedAt, row.Id, row.Outcome, row.Result }).ToListAsync(ct))
            .ToLookup(row => row.Barcode);
        return barcodes.Distinct().ToDictionary(barcode => barcode, barcode =>
        {
            var latest = checks[barcode].Where(row => pending.Contains(row.DraftId))
                .OrderByDescending(row => row.CheckedAt).ThenByDescending(row => row.Id).FirstOrDefault();
            if (latest is null)
                return new AiQueueState(checks[barcode].Any() ? "stale" : "none");
            if (latest.Outcome == "pending")
                return new AiQueueState("uncertain");
            if (latest.Outcome != "ok" || AiCheckResult.Read(latest.Result) is not { } result)
                return new AiQueueState("failed");
            return new AiQueueState("checked", result.Flags.Length, result.Suggestions.Length);
        });
    }

    private static string Clip(string text) => text.Length <= 300 ? text : text[..300];

    private static bool PlausibleKey(string key) =>
        key.Length is >= 20 and <= 500 && key.All(character => character is > ' ' and <= '~');

    /// <summary>AV-04: an operator removed from the allowlist leaves no key behind. Runs once
    /// at start; a database that is not ready yet only delays the cleanup to the next start.</summary>
    internal static async Task<int> RemoveKeysOfRemovedOperatorsAsync(CatalogDb db, AdminAiSettings settings,
        CancellationToken ct)
    {
        var emails = await db.AiKeys.Select(row => row.Email).ToListAsync(ct);
        var removed = emails.Where(email => !settings.Allowed(email)).ToArray();
        if (removed.Length == 0)
            return 0;
        await db.AiKeys.Where(row => removed.Contains(row.Email)).ExecuteDeleteAsync(ct);
        return removed.Length;
    }
}

internal sealed class AdminAiKeyCleanup(IServiceScopeFactory scopes, ILogger<AdminAiKeyCleanup> log) : BackgroundService
{
    protected override async Task ExecuteAsync(CancellationToken cancellationToken)
    {
        try
        {
            using var scope = scopes.CreateScope();
            var removed = await AdminAiEndpoints.RemoveKeysOfRemovedOperatorsAsync(
                scope.ServiceProvider.GetRequiredService<CatalogDb>(),
                scope.ServiceProvider.GetRequiredService<AdminAiSettings>(), cancellationToken);
            if (removed > 0)
                log.LogInformation("Removed {Count} AI keys of operators no longer allowed.", removed);
        }
        catch (Exception failure) when (failure is DbUpdateException or InvalidOperationException
            or System.Data.Common.DbException)
        {
            log.LogWarning("AI key cleanup skipped: the database is not ready.");
        }
        catch (OperationCanceledException) when (cancellationToken.IsCancellationRequested)
        {
        }
    }
}

/// <summary>AV-18: per-operator gate; PostgreSQL coordinates across API processes.</summary>
internal sealed class AdminAiLocks
{
    private readonly System.Collections.Concurrent.ConcurrentDictionary<string, byte> running = new(StringComparer.Ordinal);

    internal bool TryEnter(string email) => running.TryAdd(AdminAiCrypto.Normalise(email), 0);

    internal void Exit(string email) => running.TryRemove(AdminAiCrypto.Normalise(email), out _);

    // Session advisory lock, not a transaction across the provider request.
    // PostgreSQL two-int namespace is distinct from the single-bigint barcode locks.
    internal async Task<IAsyncDisposable?> AcquireAsync(CatalogDb db, string email, CancellationToken ct)
    {
        if (!TryEnter(email)) return null;
        var acquired = false;
        NpgsqlConnection? connection = null;
        try
        {
            if (db.Database.IsNpgsql())
            {
                // Dedicated physical session; never return a possibly locked session to a pool.
                var builder = new NpgsqlConnectionStringBuilder(db.Database.GetConnectionString()) { Pooling = false };
                connection = new NpgsqlConnection(builder.ConnectionString);
                await connection.OpenAsync(ct);
                await using var command = new NpgsqlCommand(
                    "SELECT pg_try_advisory_lock(3518, hashtext(@email))", connection);
                command.Parameters.AddWithValue("email", AdminAiCrypto.Normalise(email));
                if (await command.ExecuteScalarAsync(ct) is not true) return null;
            }
            acquired = true;
            return new Lease(this, email, connection);
        }
        finally
        {
            if (!acquired)
            {
                try { if (connection is not null) await connection.DisposeAsync(); }
                finally { Exit(email); }
            }
        }
    }

    private sealed class Lease(AdminAiLocks owner, string email, NpgsqlConnection? connection) : IAsyncDisposable
    {
        public async ValueTask DisposeAsync()
        {
            try
            {
                if (connection is not null)
                {
                    try
                    {
                        await using var command = new NpgsqlCommand(
                            "SELECT pg_advisory_unlock(3518, hashtext(@email))", connection);
                        command.Parameters.AddWithValue("email", AdminAiCrypto.Normalise(email));
                        await command.ExecuteScalarAsync(CancellationToken.None);
                    }
                    finally { await connection.DisposeAsync(); }
                }
            }
            finally { owner.Exit(email); }
        }
    }
}

/// <summary>Short-lived in-memory cache of Anthropic model listings per admin key so
/// repeated GET /admin/settings/ai loads do not hit Anthropic on every page view.</summary>
internal sealed class AdminModelListCache(TimeProvider time)
{
    private static readonly TimeSpan Ttl = TimeSpan.FromMinutes(5);
    private readonly ConcurrentDictionary<string, Entry> _entries = new(StringComparer.OrdinalIgnoreCase);

    internal bool TryGet(string email, DateTimeOffset keySetAt, out IReadOnlyList<AiModel> models)
    {
        var now = time.GetUtcNow();
        if (_entries.TryGetValue(email, out var entry) && entry.KeySetAt == keySetAt && entry.ExpiresAt > now)
        {
            models = entry.Models;
            return true;
        }
        models = [];
        return false;
    }

    internal void Set(string email, DateTimeOffset keySetAt, IReadOnlyList<AiModel> models)
    {
        var now = time.GetUtcNow();
        if (_entries.Count > 100)
        {
            foreach (var pair in _entries)
            {
                if (pair.Value.ExpiresAt <= now)
                    _entries.TryRemove(pair.Key, out _);
            }
        }
        _entries[email] = new Entry(keySetAt, now.Add(Ttl), models);
    }

    internal void Invalidate(string email) => _entries.TryRemove(email, out _);

    private sealed record Entry(DateTimeOffset KeySetAt, DateTimeOffset ExpiresAt, IReadOnlyList<AiModel> Models);
}
