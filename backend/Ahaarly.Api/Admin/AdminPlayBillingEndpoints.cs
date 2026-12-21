using System.Globalization;
using Ahaarly.Api.Catalog;
using Ahaarly.Api.Credits;
using Ahaarly.Api.Identity;
using Ahaarly.Api.Operations;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Admin;

/// <summary>BL-55: what the Play Billing tab shows. Never a purchase token, its hash, an account reference or a
/// buyer address.</summary>
internal sealed record PlayBillingAdminState(
    PlayBillingEffectiveState Effective,
    PlayBillingServiceStatus Service,
    DateTimeOffset? LastNotificationAt,
    DateTimeOffset? LastTestNotificationAt,
    PlayEvent? LastPoll,
    DateTimeOffset? PausedUntil,
    int? LastGoogleErrorStatus,
    DateTimeOffset? LastGoogleErrorAt,
    long RejectedNotifications,
    IReadOnlyList<(string State, int Count)> TodayByState,
    IReadOnlyList<PlayPurchase> UnconsumedGrants,
    IReadOnlyList<PlayPurchase> VerifyFailed,
    IReadOnlyList<PlayPurchase> Unclaimed,
    IReadOnlyList<PlayEvent> VoidUnmatched,
    IReadOnlyList<PlayEvent> PartialRefunds);

/// <summary>BL-56: one purchase in the user detail, with its Play Integrity outcome when one was recorded (BL-61).</summary>
internal sealed record PlayPurchaseAdminRow(PlayPurchase Purchase, string? IntegrityOutcome);

/// <summary>BL-57: one IST day of Play purchases across the service.</summary>
internal sealed record PlayBillingDailySummary(
    DateOnly Day,
    int Granted,
    long GrantedMicro,
    IReadOnlyList<(string Currency, decimal Amount)> Paid,
    int TestPurchases,
    int Voids,
    long ClawedBackMicro,
    long DebtAddedMicro,
    int UnconsumedGrants);

internal static class AdminPlayBillingEndpoints
{
    internal const string Path = "/admin/settings/hosted-ai/billing";
    internal const string PacksPath = Path + "/packs";
    internal const string RefundsPath = Path + "/refunds";
    internal const int MinWaitMs = 100;
    internal const int MaxWaitMs = 3_000;
    internal const int MaxPackRows = 50;
    internal static readonly TimeSpan UnconsumedWarning = TimeSpan.FromHours(24);

    internal static void MapPlayBillingAdmin(this RouteGroupBuilder admin)
    {
        admin.MapGet("/settings/hosted-ai/billing", Billing);
        admin.MapPost("/settings/hosted-ai/billing", SaveSettings);
        admin.MapPost("/settings/hosted-ai/billing/packs", SavePacks);
        admin.MapPost("/settings/hosted-ai/billing/refunds", CheckRefunds);
    }

    private static async Task<IResult> Billing(CatalogDb db, PlayBillingSettingsCache cache, PlayBillingServiceConfig config,
        PlayBillingMonitor monitor, TimeProvider time, CancellationToken ct)
    {
        // The admin page always reads the latest versions, which also refreshes the cache.
        cache.Invalidate();
        var active = await cache.GetAsync(db, ct);
        var state = await StateAsync(db, active, config, monitor, time.GetUtcNow(), ct);
        return AdminViews.PlayBillingSettings(state, active);
    }

    internal static async Task<PlayBillingAdminState> StateAsync(CatalogDb db, PlayBillingActive active,
        PlayBillingServiceConfig config, PlayBillingMonitor monitor, DateTimeOffset now, CancellationToken ct)
    {
        var service = config.Status;
        var effective = PlayBillingState.Effective(active.Settings.SellMode, service.KeyReadable, service.SecretValid);
        var notificationKinds = new[] { PlayEventKinds.OneTime, PlayEventKinds.Voided, PlayEventKinds.Test, PlayEventKinds.Ignored };
        var notifications = await db.PlayEvents.AsNoTracking().Where(e => notificationKinds.Contains(e.Kind))
            .Select(e => new { e.Kind, e.ReceivedAt }).ToListAsync(ct);
        var polls = await db.PlayEvents.AsNoTracking()
            .Where(e => e.Kind == PlayEventKinds.VoidedPoll || e.Kind == PlayEventKinds.VoidedPollFailed)
            .ToListAsync(ct);
        var dayStart = CreditsUnits.IstDayStart(CreditsUnits.IstDay(now));
        var today = await db.PlayPurchases.AsNoTracking().Where(p => p.FirstSeenAt >= dayStart)
            .GroupBy(p => p.State).Select(g => new { State = g.Key, Count = g.Count() }).ToListAsync(ct);
        var warningStates = new[] { PlayPurchaseStates.Granted, PlayPurchaseStates.VerifyFailed, PlayPurchaseStates.Unclaimed };
        var open = await db.PlayPurchases.AsNoTracking()
            .Where(p => warningStates.Contains(p.State)).ToListAsync(ct);
        var unconsumedBefore = now - UnconsumedWarning;
        var unconsumed = open.Where(p => p.State == PlayPurchaseStates.Granted && p.ConsumedAt is null &&
                                         p.GrantedAt is { } granted && granted <= unconsumedBefore)
            .OrderBy(p => p.GrantedAt).Take(50).ToArray();
        var verifyFailed = open.Where(p => p.State == PlayPurchaseStates.VerifyFailed)
            .OrderBy(p => p.FirstSeenAt).Take(50).ToArray();
        var unclaimed = open.Where(p => p.State == PlayPurchaseStates.Unclaimed)
            .OrderBy(p => p.FirstSeenAt).Take(50).ToArray();
        var unmatched = (await db.PlayEvents.AsNoTracking().Where(e => e.Kind == PlayEventKinds.VoidUnmatched).ToListAsync(ct))
            .OrderByDescending(e => e.ReceivedAt).Take(50).ToArray();
        var partial = (await db.PlayEvents.AsNoTracking()
                .Where(e => e.Kind == PlayEventKinds.Voided && e.Detail == "partial_refund").ToListAsync(ct))
            .OrderByDescending(e => e.ReceivedAt).Take(50).ToArray();
        var (errorStatus, errorAt) = monitor.LastError;
        return new PlayBillingAdminState(
            effective,
            service,
            notifications.Count == 0 ? null : notifications.Max(e => e.ReceivedAt),
            notifications.Where(e => e.Kind == PlayEventKinds.Test).Select(e => (DateTimeOffset?)e.ReceivedAt).Max(),
            polls.OrderByDescending(e => e.ReceivedAt).FirstOrDefault(),
            monitor.PausedUntil(now),
            errorStatus,
            errorAt,
            monitor.RejectedNotifications,
            PlayPurchaseStates.All
                .Select(stateName => (State: stateName, Count: today.FirstOrDefault(row => row.State == stateName)?.Count ?? 0))
                .Where(row => row.Count > 0).ToArray(),
            unconsumed,
            verifyFailed,
            unclaimed,
            unmatched,
            partial);
    }

    private static async Task<IResult> SaveSettings(HttpContext http, CatalogDb db, PlayBillingSettingsCache cache,
        CancellationToken ct)
    {
        var f = await AdminForm.Read(http, ct);
        var reason = Reason(f);
        var mode = f.Get("sellMode");
        var testers = PlayBillingTesters.Parse(f.Get("testers"));
        if (reason is null || f.Version is < 1 or int.MaxValue || !PlayBillingModes.IsValid(mode) || testers is null ||
            !int.TryParse(f.Get("purchaseWaitMs"), NumberStyles.None, CultureInfo.InvariantCulture, out var wait) ||
            wait is < MinWaitMs or > MaxWaitMs)
            return AdminViews.HostedConfigProblem(
                $"Choose off, testers or on, list up to {PlayBillingTesters.MaxEntries} tester emails, set the purchase token wait from {MinWaitMs} to {MaxWaitMs:N0} ms, and enter an audit reason.",
                Path, 400);
        var next = new PlayBillingSettingsVersion
        {
            Version = f.Version + 1,
            SellMode = mode!,
            TesterEmails = string.Join('\n', testers),
            PurchaseWaitMs = wait,
            EffectiveAt = db.Now(),
            Operator = AdminAccess.Actor(http),
            Reason = reason,
        };
        if (!await HostedAiConfigEditor.SavePlayBillingSettingsAsync(db, f.Version, next, ct))
            return AdminViews.HostedConfigProblem("Play Billing settings changed since this page was opened. Reload and review the current version.", Path, 409);
        cache.Invalidate();
        await cache.GetAsync(db, ct);
        return AdminViews.RedirectNotice(Path, "billing-settings-saved");
    }

    private static async Task<IResult> SavePacks(HttpContext http, CatalogDb db, PlayBillingSettingsCache cache,
        CancellationToken ct)
    {
        var f = await AdminForm.Read(http, ct);
        var reason = Reason(f);
        if (reason is null || f.Version is < 1 or int.MaxValue ||
            !int.TryParse(f.Get("count"), NumberStyles.None, CultureInfo.InvariantCulture, out var count) ||
            count is < 0 or > MaxPackRows)
            return AdminViews.HostedConfigProblem("Enter an audit reason and the pack rows.", Path, 400);
        var packs = new List<PlayPackSnapshot>();
        for (var i = 0; i < count; i++)
        {
            var index = i.ToString(CultureInfo.InvariantCulture);
            var productId = f.Get("productId" + index)?.Trim() ?? "";
            if (productId.Length == 0)
                continue;
            var credits = int.TryParse(f.Get("credits" + index), NumberStyles.None, CultureInfo.InvariantCulture, out var c) ? c : 0;
            var validity = int.TryParse(f.Get("validity" + index), NumberStyles.None, CultureInfo.InvariantCulture, out var v) ? v : 0;
            var activeValue = f.Get("active" + index);
            if (activeValue is not ("yes" or "no"))
                return AdminViews.HostedConfigProblem($"Row {i + 1}: choose whether the pack is active.", Path, 400);
            packs.Add(new PlayPackSnapshot(productId, credits, validity, activeValue == "yes"));
        }
        var errors = PlayPackCatalog.Validate(packs);
        if (errors.Count > 0)
            return AdminViews.HostedConfigProblem(string.Join(" ", errors), Path, 400);
        var version = f.Version + 1;
        var next = new PlayPackTableVersion
        {
            Version = version,
            EffectiveAt = db.Now(),
            Operator = AdminAccess.Actor(http),
            Reason = reason,
            Packs = packs.Select((pack, position) => new PlayPack
            {
                PackTableVersion = version,
                ProductId = pack.ProductId,
                Position = position,
                Credits = pack.Credits,
                ValidityDays = pack.ValidityDays,
                Active = pack.Active,
            }).ToList(),
        };
        if (!await HostedAiConfigEditor.SavePlayPackTableAsync(db, f.Version, next, ct))
            return AdminViews.HostedConfigProblem("The credit pack table changed since this page was opened. Reload and review the current version.", Path, 409);
        cache.Invalidate();
        await cache.GetAsync(db, ct);
        return AdminViews.RedirectNotice(Path, "billing-packs-saved");
    }

    /// <summary>BL-44, BL-58: <b>Check refunds now</b> runs the daily poll at once and is audited with a reason.</summary>
    private static async Task<IResult> CheckRefunds(HttpContext http, CatalogDb db, PlayBillingJobs jobs, CancellationToken ct)
    {
        var f = await AdminForm.Read(http, ct);
        if (Reason(f) is not { } reason)
            return AdminViews.HostedConfigProblem("Enter an audit reason to check refunds.", Path, 400);
        var result = await jobs.RunVoidedPollAsync(db, ct);
        db.Audit.Add(new CatalogAudit
        {
            Action = "play_billing_refund_check",
            Channel = "admin",
            Reason = reason,
            After = System.Text.Json.JsonSerializer.Serialize(new
            {
                actor = AdminAccess.Actor(http),
                succeeded = result.Succeeded,
                entries = result.Entries,
                error = result.Error,
            }),
        });
        await db.SaveChangesAsync(ct);
        return AdminViews.RedirectNotice(Path, result.Succeeded ? "billing-refunds-checked" : "billing-refunds-failed");
    }

    private static string? Reason(AdminForm f) =>
        f.Get("reason")?.Trim() is { Length: >= 1 and <= 300 } r && !ReportRules.HasCredential(r) ? r : null;

    /// <summary>BL-56: one account's purchases, newest first, with their integrity outcome (BL-61).</summary>
    internal static async Task<IReadOnlyList<PlayPurchaseAdminRow>> UserPurchasesAsync(CatalogDb db, Guid userId,
        CancellationToken ct)
    {
        var purchases = (await db.PlayPurchases.AsNoTracking().Where(p => p.UserId == userId).ToListAsync(ct))
            .OrderByDescending(p => p.FirstSeenAt).Take(200).ToArray();
        if (purchases.Length == 0)
            return [];
        var hashes = purchases.Select(p => p.TokenHash).ToArray();
        var checks = await db.PlayIntegrityChecks.AsNoTracking()
            .Where(c => c.UserId == userId && c.Action == IntegrityActions.PlayPurchase &&
                        c.PurchaseTokenHash != null && hashes.Contains(c.PurchaseTokenHash))
            .Select(c => new { c.PurchaseTokenHash, c.ReceivedAt, c.Outcome }).ToListAsync(ct);
        return purchases.Select(p => new PlayPurchaseAdminRow(p,
            checks.Where(c => c.PurchaseTokenHash == p.TokenHash).OrderByDescending(c => c.ReceivedAt)
                .Select(c => c.Outcome).FirstOrDefault())).ToArray();
    }

    /// <summary>BL-57: last payment per account, ignoring test purchases.</summary>
    internal static async Task<Dictionary<Guid, DateTimeOffset?>> LastPaymentsAsync(CatalogDb db, Guid[] userIds,
        CancellationToken ct)
    {
        var rows = await db.PlayPurchases.AsNoTracking()
            .Where(p => p.UserId != null && userIds.Contains(p.UserId.Value) && !p.IsTestPurchase && p.GrantedAt != null)
            .Select(p => new { UserId = p.UserId!.Value, p.GrantedAt }).ToListAsync(ct);
        return rows.GroupBy(row => row.UserId)
            .ToDictionary(group => group.Key, group => group.Max(row => row.GrantedAt));
    }

    /// <summary>BL-57: per IST day over the overview's window.</summary>
    internal static async Task<IReadOnlyList<PlayBillingDailySummary>> DailyAsync(CatalogDb db, DateTimeOffset since,
        CancellationToken ct)
    {
        var rows = (await db.PlayPurchases.AsNoTracking()
                .Where(p => p.GrantedAt != null || p.VoidedAt != null).ToListAsync(ct))
            .Where(p => p.GrantedAt >= since || p.VoidedAt >= since).ToArray();
        var granted = rows.Where(p => p.GrantedAt is { } at && at >= since)
            .GroupBy(p => CreditsUnits.IstDay(p.GrantedAt!.Value)).ToDictionary(g => g.Key, g => g.ToArray());
        var voided = rows.Where(p => p.VoidedAt is { } at && at >= since)
            .GroupBy(p => CreditsUnits.IstDay(p.VoidedAt!.Value)).ToDictionary(g => g.Key, g => g.ToArray());
        return granted.Keys.Union(voided.Keys).OrderByDescending(day => day).Select(day =>
        {
            var g = granted.GetValueOrDefault(day) ?? [];
            var v = voided.GetValueOrDefault(day) ?? [];
            var real = g.Where(p => !p.IsTestPurchase).ToArray();
            return new PlayBillingDailySummary(
                day,
                g.Length,
                g.Sum(p => p.CreditsGrantedMicro ?? 0),
                real.Where(p => p.PriceAmount is not null && p.Currency is not null)
                    .GroupBy(p => p.Currency!, StringComparer.Ordinal).OrderBy(group => group.Key, StringComparer.Ordinal)
                    .Select(group => (Currency: group.Key, Amount: group.Sum(p => p.PriceAmount!.Value))).ToArray(),
                g.Count(p => p.IsTestPurchase),
                v.Length,
                v.Sum(p => p.ClawedBackMicro),
                v.Sum(p => p.DebtAddedMicro),
                g.Count(p => p.State == PlayPurchaseStates.Granted && p.ConsumedAt is null));
        }).ToArray();
    }
}
