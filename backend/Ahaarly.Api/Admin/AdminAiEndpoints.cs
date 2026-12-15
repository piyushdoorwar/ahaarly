using Ahaarly.Api.Catalog;
using Ahaarly.Api.Operations;
using Microsoft.EntityFrameworkCore;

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
    }

    private static async Task<IResult> Settings(HttpContext http, CatalogDb db, AdminAiSettings settings,
        IAnthropicGateway anthropic, CancellationToken ct)
    {
        if (!settings.Configured)
            return AdminViews.AiNotConfigured();
        var row = await db.AiKeys.AsNoTracking().SingleOrDefaultAsync(key => key.Email == AdminAccess.Actor(http), ct);
        IReadOnlyList<AiModel>? models = null;
        if (row is not null && AdminAiCrypto.Open(settings.EncryptionKey!, row.Email, row.Ciphertext) is { } apiKey)
        {
            var listed = await anthropic.ListModelsAsync(apiKey, ct);
            models = listed.Outcome == KeyCheck.Ok ? listed.Models : null;
        }
        return AdminViews.AiSettings(row, models);
    }

    private static async Task<IResult> SaveSettings(HttpContext http, CatalogDb db, AdminAiSettings settings,
        IAnthropicGateway anthropic, TimeProvider time, CancellationToken ct)
    {
        if (!settings.Configured)
            return AdminViews.AiNotConfigured();
        var email = AdminAccess.Actor(http);
        var form = await http.Request.ReadFormAsync(ct);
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
