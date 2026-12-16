using System.Globalization;
using Ahaarly.Api.Catalog;
using Ahaarly.Api.Credits;
using Ahaarly.Api.Identity;
using Ahaarly.Api.Operations;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Admin;

internal static class AdminHostedAiConfigEndpoints
{
    internal const string LimitsPath = "/admin/settings/hosted-ai/limits";
    internal const string RatesPath = "/admin/settings/hosted-ai/rate-card";

    internal static void MapHostedAiConfig(this RouteGroupBuilder admin)
    {
        admin.MapGet("/settings/hosted-ai/limits", Limits);
        admin.MapPost("/settings/hosted-ai/limits", SaveLimits);
        admin.MapGet("/settings/hosted-ai/rate-card", Rates);
        admin.MapPost("/settings/hosted-ai/rate-card", SaveRates);
    }

    private static async Task<IResult> Limits(HttpContext http, CatalogDb db, HostedAiConfigCache cache, CancellationToken ct)
    {
        var (_, active) = await cache.GetActiveAsync(db, ct);
        var requested = http.Request.Query["version"].ToString();
        HostedAiSettingsSnapshot? selected = active;
        if (requested.Length > 0)
        {
            var row = int.TryParse(requested, out var version)
                ? await db.HostedAiSettingsVersions.AsNoTracking().SingleOrDefaultAsync(r => r.Version == version, ct) : null;
            selected = row is null ? null : HostedAiSettingsSnapshot.FromEntity(row);
        }
        return selected is null ? AdminViews.HostedConfigProblem("Settings version not found.", LimitsPath, 404)
            : AdminViews.HostedLimits(selected, active.Version);
    }

    private static async Task<IResult> Rates(HttpContext http, CatalogDb db, HostedAiConfigCache cache, CancellationToken ct)
    {
        var (active, _) = await cache.GetActiveAsync(db, ct);
        var requested = http.Request.Query["version"].ToString();
        RateCardSnapshot? selected = active;
        if (requested.Length > 0)
        {
            var row = int.TryParse(requested, out var version)
                ? await db.RateCardVersions.AsNoTracking().Include(r => r.Models).SingleOrDefaultAsync(r => r.Version == version, ct) : null;
            selected = row is null ? null : RateCardSnapshot.FromEntity(row);
        }
        return selected is null ? AdminViews.HostedConfigProblem("Rate-card version not found.", RatesPath, 404)
            : AdminViews.HostedRates(selected, active.Version);
    }

    private static async Task<IResult> SaveLimits(HttpContext http, CatalogDb db, HostedAiConfigCache cache, CancellationToken ct)
    {
        var f = await AdminForm.Read(http, ct);
        var reason = Reason(f);
        var on = f.Get("hostedAiOn");
        if (reason is null || f.Version is < 1 or int.MaxValue || on is not ("yes" or "no") ||
            !Micro(f.Get("globalCap"), out var global) || !Micro(f.Get("userCap"), out var user) ||
            !Micro(f.Get("minimum"), out var minimum) ||
            !Integer(f.Get("concurrency"), 1, 10, out var concurrency) ||
            !Integer(f.Get("outputAllowance"), 1, 16000, out var output) ||
            !Integer(f.Get("bodyMiB"), 1, 100, out var body))
            return AdminViews.HostedConfigProblem("Enter valid limits and an audit reason. Credits must be positive, with at most six decimals.", LimitsPath, 400);
        var next = new HostedAiSettingsVersion
        {
            Version = f.Version + 1, HostedAiOn = on == "yes", GlobalDailyCapMicro = global,
            PerUserDailyCapMicro = user, MinBalanceToStartMicro = minimum,
            PerUserConcurrentRequests = concurrency, OutputAllowanceTokens = output,
            RequestBodyCapBytes = body * 1024L * 1024L, EffectiveAt = db.Now(),
            Operator = AdminAccess.Actor(http), Reason = reason,
        };
        if (!await HostedAiConfigEditor.SaveSettingsAsync(db, f.Version, next, ct))
            return AdminViews.HostedConfigProblem("Settings changed since this page was opened. Reload and review the current version.", LimitsPath, 409);
        cache.Invalidate();
        return AdminViews.RedirectNotice(LimitsPath, "hosted-limits-saved");
    }

    private static async Task<IResult> SaveRates(HttpContext http, CatalogDb db, HostedAiConfigCache cache, CancellationToken ct)
    {
        var f = await AdminForm.Read(http, ct);
        var reason = Reason(f);
        if (reason is null || f.Version is < 1 or int.MaxValue ||
            !Integer(f.Get("creditsPerUsd"), 1, 100_000, out var credits) ||
            !Price(f.Get("webSearch"), out var search) || !Integer(f.Get("count"), 1, 100, out var count))
            return AdminViews.HostedConfigProblem("Enter valid prices, credits per USD and an audit reason.", RatesPath, 400);
        var models = new List<RateCardModel>();
        for (var i = 0; i <= count; i++)
        {
            string? Field(string field) => f.Get($"m{i}.{field}");
            var id = Field("id")?.Trim() ?? "";
            if (i == count && id.Length == 0)
            {
                if (new[] { "input", "write5", "write1", "read", "output", "threshold", "longInput", "longWrite5", "longWrite1", "longRead", "longOutput" }
                    .Any(field => !string.IsNullOrWhiteSpace(Field(field))))
                    return AdminViews.HostedConfigProblem("Enter the new model ID or leave its prices blank.", RatesPath, 400);
                continue;
            }
            var tier = Field("tier");
            if (models.Count >= 100 || id.Length is < 1 or > 100 || id.Any(c => !(char.IsAsciiLetterOrDigit(c) || c is '-' or '_' or '.')) ||
                models.Any(m => m.ModelId == id) || tier is not ("fast" or "deep") ||
                !Price(Field("input"), out var input) || !Price(Field("write5"), out var write5) ||
                !Price(Field("write1"), out var write1) || !Price(Field("read"), out var read) ||
                !Price(Field("output"), out var output) || input == 0 || output == 0)
                return AdminViews.HostedConfigProblem("Each model must have a unique ID, tier and valid prices; input and output must be positive.", RatesPath, 400);
            int? threshold = null;
            decimal? li = null, lw5 = null, lw1 = null, lr = null, lo = null;
            var longFields = new[] { "longInput", "longWrite5", "longWrite1", "longRead", "longOutput" };
            if (!string.IsNullOrWhiteSpace(Field("threshold")) || longFields.Any(field => !string.IsNullOrWhiteSpace(Field(field))))
            {
                if (!Integer(Field("threshold"), 1, 10_000_000, out var t) ||
                    !Price(Field("longInput"), out var p1) || !Price(Field("longWrite5"), out var p2) ||
                    !Price(Field("longWrite1"), out var p3) || !Price(Field("longRead"), out var p4) ||
                    !Price(Field("longOutput"), out var p5) || p1 == 0 || p5 == 0)
                    return AdminViews.HostedConfigProblem("Long-context pricing requires a threshold and all five prices.", RatesPath, 400);
                (threshold, li, lw5, lw1, lr, lo) = (t, p1, p2, p3, p4, p5);
            }
            models.Add(new RateCardModel
            {
                RateCardVersion = f.Version + 1, ModelId = id, Tier = tier,
                InputUsdPerMillion = input, CacheWrite5mUsdPerMillion = write5,
                CacheWrite1hUsdPerMillion = write1, CacheReadUsdPerMillion = read, OutputUsdPerMillion = output,
                PromptThresholdTokens = threshold, LongInputUsdPerMillion = li, LongCacheWrite5mUsdPerMillion = lw5,
                LongCacheWrite1hUsdPerMillion = lw1, LongCacheReadUsdPerMillion = lr, LongOutputUsdPerMillion = lo,
            });
        }
        var next = new RateCardVersion { Version = f.Version + 1, CreditsPerUsd = credits, WebSearchUsd = search,
            EffectiveAt = db.Now(), Operator = AdminAccess.Actor(http), Reason = reason, Models = models };
        if (!await HostedAiConfigEditor.SaveRateCardAsync(db, f.Version, next, ct))
            return AdminViews.HostedConfigProblem("The rate card changed or a current model is missing. Reload and retain all existing models.", RatesPath, 409);
        cache.Invalidate();
        return AdminViews.RedirectNotice(RatesPath, "hosted-rates-saved");
    }

    private static string? Reason(AdminForm f) => f.Get("reason")?.Trim() is { Length: >= 1 and <= 300 } reason &&
        !ReportRules.HasCredential(reason) ? reason : null;
    private static bool Integer(string? value, int min, int max, out int number) =>
        int.TryParse(value, NumberStyles.None, CultureInfo.InvariantCulture, out number) && number >= min && number <= max;
    private static bool Price(string? value, out decimal price) =>
        decimal.TryParse(value, NumberStyles.AllowDecimalPoint, CultureInfo.InvariantCulture, out price) &&
        price is >= 0 and <= 1000 && decimal.Round(price, 6) == price;
    private static bool Micro(string? value, out long micro)
    {
        micro = 0;
        if (!decimal.TryParse(value, NumberStyles.AllowDecimalPoint, CultureInfo.InvariantCulture, out var credits) ||
            credits is <= 0 or > 1_000_000 || decimal.Round(credits, 6) != credits) return false;
        micro = (long)(credits * CreditsUnits.MicroPerCredit);
        return true;
    }
}
