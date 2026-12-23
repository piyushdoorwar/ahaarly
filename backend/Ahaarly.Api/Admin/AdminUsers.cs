using System.Globalization;
using Ahaarly.Api.Catalog;
using Ahaarly.Api.Credits;
using Ahaarly.Api.Identity;
using Ahaarly.Api.Operations;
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

    internal static void MapAdminUsers(this RouteGroupBuilder admin)
    {
        admin.MapGet("/users", List);
        admin.MapGet("/users/{id:guid}", Detail);
        admin.MapPost("/users/{id:guid}/adjust", Adjust);
        admin.MapPost("/users/{id:guid}/access", UpdateAccess);
    }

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
        if (userIds.Length == 0)         return AdminViews.HostedAiUsers([], search, page, total, hasNext);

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
        // BL-57: the last payment ignores test purchases.
        var payments = await AdminPlayBillingEndpoints.LastPaymentsAsync(db, userIds, ct);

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

    private const int DetailPageSize = 25;

    // HA-63a: only the selected tab is read, and each table pages on its own.
    private static async Task<IResult> Detail(Guid id, HttpContext http, CatalogDb db, HostedAiConfigCache config,
        TimeProvider time, CancellationToken ct)
    {
        var user = await db.Users.AsNoTracking().SingleOrDefaultAsync(row => row.Id == id, ct);
        if (user is null) return AdminViews.Problem("Account not found.", 404);
        var tab = http.Request.Query["tab"].ToString() switch
        {
            "credits" => "credits",
            "usage" => "usage",
            "integrity" => "integrity",
            _ => "overview",
        };

        int PageNumber(string key) =>
            int.TryParse(http.Request.Query[key], NumberStyles.None, CultureInfo.InvariantCulture, out var value)
                && value is >= 1 and <= MaxPage ? value : 1;

        async Task<TablePage<T>> Paged<T>(IQueryable<T> query, string key)
        {
            var number = PageNumber(key);
            var rows = await query.Skip((number - 1) * DetailPageSize).Take(DetailPageSize + 1).ToArrayAsync(ct);
            return TablePage<T>.From(rows, key, number, DetailPageSize);
        }

        if (tab == "credits")
        {
            var lots = await Paged(db.CreditLots.AsNoTracking().Where(row => row.UserId == id)
                .OrderByDescending(row => row.GrantedAt).ThenBy(row => row.Id), "lots");
            var ledger = await Paged(db.CreditLedgerEntries.AsNoTracking().Where(row => row.UserId == id)
                .OrderByDescending(row => row.CreatedAt).ThenBy(row => row.Id), "ledger");
            var vouchers = await Paged(db.VoucherRedemptions.AsNoTracking().Where(row => row.UserId == id)
                .OrderByDescending(row => row.RedeemedAt).ThenBy(row => row.VoucherId), "vouchers");
            var adjustments = await Paged(db.AdminAdjustments.AsNoTracking().Where(row => row.UserId == id)
                .OrderByDescending(row => row.CreatedAt).ThenBy(row => row.Id), "adjustments");
            // BL-56: purchases with their Play Integrity outcome; the totals need all of them.
            var purchases = await AdminPlayBillingEndpoints.UserPurchasesAsync(db, id, ct);
            return AdminViews.HostedAiUserCredits(user, lots, ledger, vouchers, adjustments, purchases,
                PageNumber("purchases"), DetailPageSize);
        }

        if (tab == "usage")
        {
            var since = time.GetUtcNow() - TimeSpan.FromDays(90);
            var recent = db.HostedAiRequests.AsNoTracking().Where(row => row.UserId == id && row.StartedAt >= since);
            var requests = await Paged(recent.OrderByDescending(row => row.StartedAt).ThenBy(row => row.Id), "requests");
            var totals = await recent.Select(row => new { row.StartedAt, row.Status, row.ChargedMicro }).ToArrayAsync(ct);
            var days = totals.GroupBy(row => DateOnly.FromDateTime(row.StartedAt.UtcDateTime))
                .OrderByDescending(group => group.Key)
                .Select(group => new HostedAiUserDay(group.Key, group.Count(),
                    group.Count(row => row.Status == "completed"), group.Sum(row => row.ChargedMicro)))
                .ToArray();
            var dayPage = PageNumber("days");
            var lookups = await Paged(db.AccountLookupCounts.AsNoTracking()
                .Where(row => row.UserId == id && row.Day >= DateOnly.FromDateTime(since.UtcDateTime))
                .OrderByDescending(row => row.Day), "lookups");
            return AdminViews.HostedAiUserUsage(user, requests,
                TablePage<HostedAiUserDay>.From(days.Skip((dayPage - 1) * DetailPageSize).Take(DetailPageSize + 1).ToArray(),
                    "days", dayPage, DetailPageSize),
                lookups);
        }

        if (tab == "integrity")
        {
            // PI-31: integrity checks for the last 30 days.
            var (counts, latest) = await AdminPlayIntegrityEndpoints.UserChecksAsync(db, id, time.GetUtcNow(), ct);
            return AdminViews.HostedAiUserIntegrity(user, counts, latest);
        }

        var credit = await db.AccountCredits.AsNoTracking().SingleOrDefaultAsync(row => row.UserId == id, ct);
        var (_, activeLimits) = await config.GetActiveAsync(db, ct);
        return AdminViews.HostedAiUserDetail(user, credit,
            credit?.DailyCapOverrideMicro ?? activeLimits.PerUserDailyCapMicro);
    }

    private static async Task<IResult> Adjust(Guid id, HttpContext http, CatalogDb db, CreditsLedger ledger,
        AdminFormIdempotencyCache idempotency, CancellationToken ct)
    {
        if (!await db.Users.AnyAsync(row => row.Id == id, ct)) return AdminViews.Problem("Account not found.", 404);
        var form = await AdminForm.Read(http, ct);
        var actor = AdminAccess.Actor(http);
        var requestId = form.Get("requestId");
        if (!idempotency.TryClaim(actor, $"credit-adjust:{id:N}", requestId))
            return AdminViews.RedirectNotice($"/admin/users/{id}", "credit-adjusted");
        var raw = form.Get("credits")?.Trim() ?? "";
        var reason = form.Get("reason")?.Trim() ?? "";
        if (!decimal.TryParse(raw, NumberStyles.AllowLeadingSign | NumberStyles.AllowDecimalPoint,
                CultureInfo.InvariantCulture, out var credits) ||
            credits is 0 or < -1_000_000 or > 1_000_000 || decimal.Round(credits, 6) != credits ||
            reason.Length is < 1 or > 300 || ReportRules.HasCredential(reason))
        {
            idempotency.Release(actor, $"credit-adjust:{id:N}", requestId);
            return AdminViews.Problem("Enter a non-zero adjustment of at most 1,000,000 credits (six decimals) and a reason.", 400);
        }
        int? validity = null;
        if (credits > 0)
        {
            if (!int.TryParse(form.Get("validityDays"), NumberStyles.None, CultureInfo.InvariantCulture, out var days) ||
                days is < 1 or > 3650)
            {
                idempotency.Release(actor, $"credit-adjust:{id:N}", requestId);
                return AdminViews.Problem("Positive grants need a validity from 1 to 3650 days.", 400);
            }
            validity = days;
        }
        try
        {
            await ledger.ApplyAdminAdjustmentAsync(db, id, (long)(credits * CreditsUnits.MicroPerCredit),
                validity, actor, reason, ct);
        }
        catch
        {
            idempotency.Release(actor, $"credit-adjust:{id:N}", requestId);
            throw;
        }
        return AdminViews.RedirectNotice($"/admin/users/{id}", "credit-adjusted");
    }

    private static async Task<IResult> UpdateAccess(Guid id, HttpContext http, CatalogDb db,
        CreditsLedger ledger, CancellationToken ct)
    {
        if (!await db.Users.AnyAsync(row => row.Id == id, ct)) return AdminViews.Problem("Account not found.", 404);
        var form = await AdminForm.Read(http, ct);
        var blocked = form.Get("aiBlocked") switch { "yes" => true, "no" => false, _ => (bool?)null };
        var capText = form.Get("dailyCap")?.Trim() ?? "";
        var reason = form.Get("reason")?.Trim() ?? "";
        long? capMicro = null;
        if (capText.Length > 0)
        {
            if (!decimal.TryParse(capText, NumberStyles.AllowDecimalPoint, CultureInfo.InvariantCulture, out var credits) ||
                credits is <= 0 or > 1_000_000 || decimal.Round(credits, 6) != credits)
                return AdminViews.Problem("The daily cap must be blank or a positive amount up to 1,000,000 credits.", 400);
            capMicro = (long)(credits * CreditsUnits.MicroPerCredit);
        }
        if (blocked is null || reason.Length is < 1 or > 300 || ReportRules.HasCredential(reason))
            return AdminViews.Problem("Choose an access state and enter a reason.", 400);
        var blockedValue = blocked.Value;
        await ledger.RunWithAccountLockAsync(db, id, (credit, now) =>
        {
            credit.AiBlocked = blockedValue;
            credit.DailyCapOverrideMicro = capMicro;
            credit.OverrideReason = reason;
            db.Audit.Add(new CatalogAudit
            {
                Action = "hosted_ai_user_access_updated",
                Channel = "admin",
                Reason = reason,
                After = System.Text.Json.JsonSerializer.Serialize(new
                {
                    userId = id,
                    aiBlocked = blockedValue,
                    dailyCapOverrideMicro = capMicro,
                }),
            });
            return Task.FromResult(true);
        }, ct);
        return AdminViews.RedirectNotice($"/admin/users/{id}", "user-access-updated");
    }
}
