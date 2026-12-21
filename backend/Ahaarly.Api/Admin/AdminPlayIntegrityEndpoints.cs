using System.Globalization;
using Ahaarly.Api.Catalog;
using Ahaarly.Api.Credits;
using Ahaarly.Api.Identity;
using Ahaarly.Api.Operations;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Admin;

/// <summary>PI-30: what the Integrity tab shows. Never a token, a request hash or the key.</summary>
internal sealed record PlayIntegrityAdminState(
    PlayIntegrityEffectiveState Effective,
    PlayIntegrityServiceStatus Service,
    DateTimeOffset? LastSuccessAt,
    int? LastErrorStatus,
    DateTimeOffset? LastErrorAt,
    DateTimeOffset? PausedUntil,
    long Dropped,
    int DecodesToday,
    int ServiceBudget);

/// <summary>PI-31: counts by action and outcome for one account.</summary>
internal sealed record PlayIntegrityCount(string Action, string Outcome, int Count);

/// <summary>PI-32: one IST day of integrity checks across the service.</summary>
internal sealed record PlayIntegrityDailySummary(
    DateOnly Day,
    int Captures,
    int Decodes,
    IReadOnlyList<(string Outcome, int Count)> Outcomes,
    int BudgetSkips,
    int DecodeFailures,
    int AccountsWithPass);

internal static class AdminPlayIntegrityEndpoints
{
    internal const string Path = "/admin/settings/hosted-ai/integrity";
    internal const int MinWaitMs = 100;
    internal const int MaxWaitMs = 3_000;
    internal const int MaxPerAccountDecodes = 10_000;
    internal const int MaxServiceDecodes = 1_000_000;

    internal static void MapPlayIntegrityAdmin(this RouteGroupBuilder admin)
    {
        admin.MapGet("/settings/hosted-ai/integrity", Integrity);
        admin.MapPost("/settings/hosted-ai/integrity", SaveIntegrity);
    }

    private static async Task<IResult> Integrity(HttpContext http, CatalogDb db, PlayIntegritySettingsCache cache,
        PlayIntegrityServiceConfig config, PlayIntegrityQueue queue, PlayIntegrityMonitor monitor, TimeProvider time,
        CancellationToken ct)
    {
        // The admin page always reads the latest version, which also refreshes the capture path's cache.
        cache.Invalidate();
        var active = await cache.GetAsync(db, ct);
        var requested = http.Request.Query["version"].ToString();
        PlayIntegritySettingsSnapshot? selected = active;
        if (requested.Length > 0)
        {
            var row = int.TryParse(requested, NumberStyles.None, CultureInfo.InvariantCulture, out var version)
                ? await db.PlayIntegritySettingsVersions.AsNoTracking().SingleOrDefaultAsync(r => r.Version == version, ct)
                : null;
            selected = row is null ? null : PlayIntegritySettingsSnapshot.FromEntity(row);
        }
        if (selected is null)
            return AdminViews.HostedConfigProblem("Integrity settings version not found.", Path, 404);
        var state = await StateAsync(db, active, config, queue, monitor, time, ct);
        return AdminViews.PlayIntegritySettings(state, selected, active.Version);
    }

    internal static async Task<PlayIntegrityAdminState> StateAsync(CatalogDb db, PlayIntegritySettingsSnapshot active,
        PlayIntegrityServiceConfig config, PlayIntegrityQueue queue, PlayIntegrityMonitor monitor, TimeProvider time,
        CancellationToken ct)
    {
        var service = config.Status;
        var now = time.GetUtcNow();
        var dayStart = CreditsUnits.IstDayStart(CreditsUnits.IstDay(now));
        var decoded = PlayIntegrityOutcomes.Decoded;
        var decodesToday = await db.PlayIntegrityChecks.AsNoTracking()
            .CountAsync(row => row.ReceivedAt >= dayStart && decoded.Contains(row.Outcome), ct);
        var (lastSuccess, lastErrorStatus, lastErrorAt, _) = monitor.Snapshot;
        return new PlayIntegrityAdminState(
            PlayIntegrityServiceConfig.Effective(active.Mode, service.Configured), service,
            lastSuccess, lastErrorStatus, lastErrorAt, monitor.PausedUntil(now), queue.Dropped,
            decodesToday, active.ServiceDailyDecodes);
    }

    private static async Task<IResult> SaveIntegrity(HttpContext http, CatalogDb db, PlayIntegritySettingsCache cache,
        CancellationToken ct)
    {
        var f = await AdminForm.Read(http, ct);
        var reason = f.Get("reason")?.Trim() is { Length: >= 1 and <= 300 } r && !ReportRules.HasCredential(r) ? r : null;
        var mode = f.Get("mode");
        if (reason is null || f.Version is < 1 or int.MaxValue || mode is not (PlayIntegrityModes.Log or PlayIntegrityModes.Off) ||
            !Integer(f.Get("perAccount"), 0, MaxPerAccountDecodes, out var perAccount) ||
            !Integer(f.Get("service"), 0, MaxServiceDecodes, out var service) ||
            !Integer(f.Get("aiWaitMs"), MinWaitMs, MaxWaitMs, out var aiWait) ||
            !Integer(f.Get("voucherWaitMs"), MinWaitMs, MaxWaitMs, out var voucherWait))
            return AdminViews.HostedConfigProblem(
                $"Choose a mode, decode budgets from 0 and token waits from {MinWaitMs} to {MaxWaitMs:N0} ms, and enter an audit reason.",
                Path, 400);
        var next = new PlayIntegritySettingsVersion
        {
            Version = f.Version + 1, Mode = mode, PerAccountDailyDecodes = perAccount, ServiceDailyDecodes = service,
            AiWaitMs = aiWait, VoucherWaitMs = voucherWait, EffectiveAt = db.Now(),
            Operator = AdminAccess.Actor(http), Reason = reason,
        };
        if (!await HostedAiConfigEditor.SavePlayIntegritySettingsAsync(db, f.Version, next, ct))
            return AdminViews.HostedConfigProblem("Integrity settings changed since this page was opened. Reload and review the current version.", Path, 409);
        cache.Invalidate();
        await cache.GetAsync(db, ct);
        return AdminViews.RedirectNotice(Path, "integrity-settings-saved");
    }

    private static bool Integer(string? value, int min, int max, out int number) =>
        int.TryParse(value, NumberStyles.None, CultureInfo.InvariantCulture, out number) && number >= min && number <= max;

    /// <summary>PI-31: the last 30 days for one account.</summary>
    internal static async Task<(IReadOnlyList<PlayIntegrityCount> Counts, IReadOnlyList<PlayIntegrityCheck> Latest)> UserChecksAsync(
        CatalogDb db, Guid userId, DateTimeOffset now, CancellationToken ct)
    {
        var since = now - TimeSpan.FromDays(30);
        var grouped = await db.PlayIntegrityChecks.AsNoTracking()
            .Where(row => row.UserId == userId && row.ReceivedAt >= since)
            .GroupBy(row => new { row.Action, row.Outcome })
            .Select(group => new { group.Key.Action, group.Key.Outcome, Count = group.Count() })
            .ToListAsync(ct);
        var latest = await db.PlayIntegrityChecks.AsNoTracking()
            .Where(row => row.UserId == userId && row.ReceivedAt >= since)
            .OrderByDescending(row => row.ReceivedAt).Take(20).ToArrayAsync(ct);
        var counts = grouped
            .OrderBy(row => row.Action, StringComparer.Ordinal).ThenBy(row => row.Outcome, StringComparer.Ordinal)
            .Select(row => new PlayIntegrityCount(row.Action, row.Outcome, row.Count)).ToArray();
        return (counts, latest);
    }

    /// <summary>PI-32: per IST day over the same window as the hosted AI overview.</summary>
    internal static async Task<IReadOnlyList<PlayIntegrityDailySummary>> DailyAsync(
        CatalogDb db, DateTimeOffset since, CancellationToken ct)
    {
        var rows = await db.PlayIntegrityChecks.AsNoTracking().Where(row => row.ReceivedAt >= since)
            .Select(row => new { row.ReceivedAt, row.UserId, row.Outcome })
            .ToArrayAsync(ct);
        var decoded = PlayIntegrityOutcomes.Decoded.ToHashSet(StringComparer.Ordinal);
        var skips = PlayIntegrityOutcomes.BudgetSkips.ToHashSet(StringComparer.Ordinal);
        return rows.GroupBy(row => CreditsUnits.IstDay(row.ReceivedAt))
            .OrderByDescending(group => group.Key)
            .Select(group => new PlayIntegrityDailySummary(
                group.Key,
                group.Count(),
                group.Count(row => decoded.Contains(row.Outcome)),
                group.GroupBy(row => row.Outcome, StringComparer.Ordinal)
                    .OrderBy(outcome => outcome.Key, StringComparer.Ordinal)
                    .Select(outcome => (Outcome: outcome.Key, Count: outcome.Count())).ToArray(),
                group.Count(row => skips.Contains(row.Outcome)),
                group.Count(row => row.Outcome == PlayIntegrityOutcomes.DecodeFailed),
                group.Where(row => row.Outcome == PlayIntegrityOutcomes.Pass).Select(row => row.UserId).Distinct().Count()))
            .ToArray();
    }
}
