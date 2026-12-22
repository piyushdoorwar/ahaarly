using Ahaarly.Api.Catalog;
using Ahaarly.Api.Credits;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Admin;

internal static class AdminHostedAiOverviewEndpoints
{
    internal const string Path = "/admin/hosted-ai/overview";

    internal static void MapAdminHostedAiOverview(this RouteGroupBuilder admin) =>
        admin.MapGet("/hosted-ai/overview", Overview);

    private static async Task<IResult> Overview(CatalogDb db, TimeProvider time, CancellationToken ct)
    {
        var since = time.GetUtcNow() - TimeSpan.FromDays(90);
        var creditsRows = await db.CreditLedgerEntries.AsNoTracking()
            .Where(row => row.CreatedAt >= since && (row.Kind == "expired" || row.Kind == "refund_clawback"))
            .Select(row => new { row.CreatedAt, row.Kind, row.AmountMicro })
            .ToArrayAsync(ct);
        var grants = await db.CreditLots.AsNoTracking().Where(row => row.GrantedAt >= since)
            .Select(row => new { row.GrantedAt, row.InitialMicro })
            .ToArrayAsync(ct);
        // ADM-5: project only the columns required for 90-day aggregation rather than materializing full entities.
        var requests = await db.HostedAiRequests.AsNoTracking().Where(row => row.StartedAt >= since)
            .Select(row => new
            {
                row.StartedAt,
                row.UserId,
                row.RateCardVersion,
                row.Model,
                row.Status,
                row.ChargedMicro,
                row.InputTokens,
                row.CacheWrite5mTokens,
                row.CacheWrite1hTokens,
                row.CacheReadTokens,
                row.OutputTokens,
                row.WebSearchRequests,
            })
            .ToArrayAsync(ct);
        var pauses = await db.HostedAiPauseCounts.AsNoTracking().Where(row => row.Day >= CreditsUnits.IstDay(since))
            .OrderByDescending(row => row.Day).ThenBy(row => row.Reason)
            .Select(row => new HostedAiPauseDailyReason(row.Day, row.Reason, row.Count))
            .ToArrayAsync(ct);
        var versions = requests.Select(row => row.RateCardVersion).Distinct().ToArray();
        var rateCards = await db.RateCardVersions.AsNoTracking().Include(row => row.Models)
            .Where(row => versions.Contains(row.Version)).ToArrayAsync(ct);
        var snapshots = rateCards.ToDictionary(row => row.Version, RateCardSnapshot.FromEntity);
        var byDay = new Dictionary<DateOnly, HostedAiDailySummary>();

        HostedAiDailySummary Get(DateOnly day)
        {
            if (!byDay.TryGetValue(day, out var summary))
                byDay[day] = summary = new HostedAiDailySummary(day, 0, 0, 0, 0, 0, 0, 0, 0);
            return summary;
        }

        foreach (var row in grants)
        {
            var day = CreditsUnits.IstDay(row.GrantedAt);
            byDay[day] = Get(day) with { GrantedMicro = Get(day).GrantedMicro + row.InitialMicro };
        }
        foreach (var row in creditsRows)
        {
            var day = CreditsUnits.IstDay(row.CreatedAt);
            var current = Get(day);
            byDay[day] = row.Kind == "expired"
                ? current with { ExpiredMicro = current.ExpiredMicro + row.AmountMicro }
                : current with { ClawedBackMicro = current.ClawedBackMicro + row.AmountMicro };
        }
        foreach (var row in requests)
        {
            var day = CreditsUnits.IstDay(row.StartedAt);
            var current = Get(day);
            var cost = snapshots.TryGetValue(row.RateCardVersion, out var card)
                ? card.ListCostUsd(row.Model, new TokenUsageCounts(row.InputTokens, row.CacheWrite5mTokens,
                    row.CacheWrite1hTokens, row.CacheReadTokens, row.OutputTokens, row.WebSearchRequests))
                : 0m;
            byDay[day] = current with
            {
                UsedMicro = current.UsedMicro + row.ChargedMicro,
                AnthropicCostUsd = current.AnthropicCostUsd + cost,
                Requests = current.Requests + 1,
                Errors = current.Errors + (row.Status is "upstream_error" or "timeout" or "abandoned" ? 1 : 0),
            };
        }
        var activeCounts = requests.GroupBy(row => CreditsUnits.IstDay(row.StartedAt))
            .ToDictionary(group => group.Key, group => group.Select(row => row.UserId).Distinct().Count());
        var result = byDay.Select(pair => pair.Value with
        {
            ActiveUsers = activeCounts.GetValueOrDefault(pair.Key),
        }).OrderByDescending(day => day.Day).ToArray();
        // PI-32: integrity checks per IST day over the same window.
        var integrity = await AdminPlayIntegrityEndpoints.DailyAsync(db, since, ct);
        // BL-57: Play purchases per IST day over the same window.
        var billing = await AdminPlayBillingEndpoints.DailyAsync(db, since, ct);
        return AdminViews.HostedAiOverview(result, pauses, integrity, billing);
    }
}
