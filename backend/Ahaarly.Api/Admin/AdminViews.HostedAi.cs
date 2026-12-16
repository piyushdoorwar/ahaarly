using Ahaarly.Api.Credits;

namespace Ahaarly.Api.Admin;

internal static partial class AdminViews
{
    internal static IResult HostedAiSettings(HostedKeyStatus key, string? error = null, int status = 200)
    {
        var keyState = key.RejectedAt is not null ? Badge("bad", "block", "Key rejected")
            : key.HasKey ? Badge("good", "check_circle", "Set") : Badge("neutral", "key", "Not set");
        var keyForm = !key.Configured ? Notice(HostedAiKeyStore.NotConfiguredMessage, "info") : $"""
            <form method="post" action="{AdminHostedAiEndpoints.Path}" autocomplete="off">
                <input type="hidden" name="intent" value="save">
                <label>{(key.HasKey ? "Replacement API key" : "API key")}
                    <input name="apiKey" type="password" autocomplete="new-password" spellcheck="false" required minlength="20" maxlength="500">
                </label>
                <label>Reason<input name="reason" maxlength="300" required></label>
                <div class="actions" data-admin-action-bar><button class="primary">{(key.HasKey ? "Verify and replace key" : "Verify and save key")}</button></div>
            </form>
            """;
        var removal = !key.HasKey ? "" : $"""
            <section class="panel"><h2>Remove key</h2><p>Hosted AI will pause for all users until a key is saved. Existing credits are unchanged.</p>
            <form method="post" action="{AdminHostedAiEndpoints.Path}">
                <input type="hidden" name="intent" value="remove">
                <label>Reason<input name="reason" maxlength="300" required></label>
                <label><input type="checkbox" name="confirm" value="yes" required> I understand that removing the key pauses hosted AI.</label>
                <div class="actions" data-admin-action-bar><button class="danger">Remove hosted key</button></div>
            </form></section>
            """;
        return Page("Hosted AI settings", $"""
            {(error is null ? "" : Notice(error, "error"))}
            <section class="panel"><h2>Limits and pricing</h2><div class="actions"><a class="button" href="{AdminHostedAiConfigEndpoints.LimitsPath}">Global switch and limits</a><a class="button" href="{AdminHostedAiConfigEndpoints.RatesPath}">Rate card and history</a></div></section>
            <section class="panel"><h2>Production Anthropic key</h2>
            <p>This key serves all hosted AI requests. It does not replace the separate AI check settings for catalog review.</p>
            <dl class="facts">
                <div><dt>Status</dt><dd>{keyState}</dd></div>
                <div><dt>Set at</dt><dd>{(key.SetAt is { } set ? Date(set) : "Not set")}</dd></div>
                <div><dt>Set by</dt><dd>{Show(key.SetBy)}</dd></div>
                <div><dt>Last used</dt><dd>{(key.LastUsedAt is { } used ? Date(used) : "Not used yet")}</dd></div>
                <div><dt>Last error</dt><dd>{Show(key.LastError)}{(key.LastErrorAt is { } failed ? " · " + Date(failed) : "")}</dd></div>
                <div><dt>Rejected at</dt><dd>{(key.RejectedAt is { } rejected ? Date(rejected) : "—")}</dd></div>
            </dl>
            {keyForm}</section>
            {removal}
            <section class="panel"><h2>Anthropic spend backstop</h2>
            <p>Use a dedicated hosted AI workspace and set a monthly spend limit in the Anthropic Console. Record the workspace and limit in the project decisions, not the key. This page cannot verify that external limit.</p></section>
            """, status);
    }
}
