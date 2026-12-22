using Ahaarly.Api.Catalog;
using Ahaarly.Api.Credits;
using Ahaarly.Api.Identity;
using Ahaarly.Api.Operations;

namespace Ahaarly.Api.Admin;

// HA-30..32, HA-60: shared hosted credential, deliberately separate from personal review keys.
internal static class AdminHostedAiEndpoints
{
    internal const string Path = "/admin/settings/hosted-ai";

    internal static void MapAdminHostedAi(this RouteGroupBuilder admin)
    {
        admin.MapGet("/settings/hosted-ai", Settings);
        admin.MapPost("/settings/hosted-ai", UpdateKey);
        admin.MapHostedAiConfig();
        admin.MapPlayIntegrityAdmin();
        admin.MapPlayBillingAdmin();
    }

    private static async Task<IResult> Settings(CatalogDb db, HostedAiKeyStore keys, CancellationToken ct) =>
        AdminViews.HostedAiSettings(await keys.GetStatusAsync(db, ct));

    private static async Task<IResult> UpdateKey(HttpContext http, CatalogDb db, HostedAiKeyStore keys,
        IAnthropicGateway gateway, CancellationToken ct)
    {
        var form = await AdminForm.Read(http, ct);
        var intent = form.Get("intent");
        var candidate = form.Get("apiKey")?.Trim() ?? "";
        var reason = form.Get("reason")?.Trim() ?? "";
        async Task<IResult> Error(string message, int status) =>
            AdminViews.HostedAiSettings(await keys.GetStatusAsync(db, ct), message, status);

        if (reason.Length is < 1 or > 300 || ReportRules.HasCredential(reason) ||
            (candidate.Length > 0 && reason.Contains(candidate, StringComparison.Ordinal)))
            return await Error("Enter a reason of 1 to 300 characters without credentials.", 400);

        if (intent == "remove")
        {
            if (form.Get("confirm") != "yes")
                return await Error("Confirm that removing the key pauses hosted AI.", 400);
            var removed = await keys.RemoveKeyAsync(db, reason, ct);
            return AdminViews.RedirectNotice(Path, removed ? "hosted-key-removed" : "hosted-key-absent");
        }

        if (intent != "save")
            return await Error("Choose a key action.", 400);
        if (!keys.Configured)
            return await Error(HostedAiKeyStore.NotConfiguredMessage, 503);
        if (candidate.Length is < 20 or > 500 || !candidate.All(c => c is > ' ' and <= '~'))
            return await Error("Paste a valid Anthropic API key.", 400);

        var outcome = await keys.SaveKeyAsync(db, gateway, AdminAccess.Actor(http), candidate, reason, ct);
        return outcome switch
        {
            HostedKeySaveOutcome.Saved => AdminViews.RedirectNotice(Path, "hosted-key-saved"),
            HostedKeySaveOutcome.Rejected => await Error("Anthropic rejected the candidate key. The saved key was not changed.", 400),
            HostedKeySaveOutcome.NotConfigured => await Error(HostedAiKeyStore.NotConfiguredMessage, 503),
            _ => await Error("Could not verify the candidate with Anthropic. The saved key was not changed. Try again.", 503),
        };
    }
}
