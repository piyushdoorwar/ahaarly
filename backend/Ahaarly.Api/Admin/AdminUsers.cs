using System.Globalization;
using Ahaarly.Api.Catalog;
using Ahaarly.Api.Credits;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Admin;

internal sealed record HostedAiUserRow(
    Guid Id,
    string Email,
    DateTimeOffset JoinedAt,
    DateTimeOffset LastActiveAt,
    long BalanceMicro,
    long CreditsUsed30DaysMicro,
    int AiCalls30Days,
    DateTimeOffset? LastPaymentAt,
    bool AiBlocked);

internal static class AdminUserEndpoints
{
    private const int PageSize = 50;
    private const int MaxPage = 100_000;

    internal static void MapAdminUsers(this RouteGroupBuilder admin) =>
        admin.MapGet("/users", List);

    private static async Task<IResult> List(HttpContext http, CatalogDb db, TimeProvider time, CancellationToken ct)
    {
        var search = http.Request.Query["q"].ToString().Trim();
        if (search.Length > 200) return AdminViews.Problem("Search using 200 characters or fewer.", 400);
        var page = int.TryParse(http.Request.Query["page"], NumberStyles.None, CultureInfo.InvariantCulture, out var requestedPage)
            && requestedPage is >= 1 and <= MaxPage ? requestedPage : 1;
        var offset = (page - 1) * PageSize;
        var usersQuery = db.Users.AsNoTracking();
        if (search.Length > 0)
        {
            var normalized = search.ToLowerInvariant();
            usersQuery = usersQuery.Where(user => user.Email.ToLower().Contains(normalized));
        }

        var total = await usersQuery.CountAsync(ct);
        var users = await usersQuery
            .OrderBy(user => user.Email).ThenBy(user => user.Id)
            .Skip(offset).Take(PageSize + 1)
            .Select(user => new
            {
                user.Id,
                user.Email,
                JoinedAt = user.CreatedAt,
                user.LastSeenAt,
            })
            .ToArrayAsync(ct);
        var hasNext = users.Length > PageSize;
        var visibleUsers = users.Take(PageSize).ToArray();
        var userIds = visibleUsers.Select(user => user.Id).ToArray();
        if (userIds.Length == 0) return AdminViews.HostedAiUsers([], search, page, total, hasNext);

        var credits = await db.AccountCredits.AsNoTracking()
            .Where(row => userIds.Contains(row.UserId))
            .Select(row => new { row.UserId, row.BalanceMicro, row.AiBlocked })
            .ToDictionaryAsync(row => row.UserId, ct);
        var cutoff = time.GetUtcNow() - TimeSpan.FromDays(30);
        var usage = await db.HostedAiRequests.AsNoTracking()
            .Where(row => userIds.Contains(row.UserId) && row.StartedAt >= cutoff)
            .GroupBy(row => row.UserId)
            .Select(group => new
            {
                UserId = group.Key,
                Calls = group.Count(),
                ChargedMicro = group.Sum(row => row.ChargedMicro),
            })
            .ToDictionaryAsync(row => row.UserId, ct);
        var payments = await db.PlayPurchases.AsNoTracking()
            .Where(row => row.UserId != null && userIds.Contains(row.UserId.Value))
            .GroupBy(row => row.UserId!.Value)
            .Select(group => new { UserId = group.Key, LastPaymentAt = group.Max(row => row.PurchasedAt) })
            .ToDictionaryAsync(row => row.UserId, row => (DateTimeOffset?)row.LastPaymentAt, ct);

        var rows = visibleUsers.Select(user =>
        {
            credits.TryGetValue(user.Id, out var credit);
            usage.TryGetValue(user.Id, out var requests);
            payments.TryGetValue(user.Id, out var lastPayment);
            return new HostedAiUserRow(
                user.Id,
                user.Email,
                user.JoinedAt,
                user.LastSeenAt,
                credit?.BalanceMicro ?? 0,
                requests?.ChargedMicro ?? 0,
                requests?.Calls ?? 0,
                lastPayment,
                credit?.AiBlocked ?? false);
        }).ToArray();
        return AdminViews.HostedAiUsers(rows, search, page, total, hasNext);
    }
}
