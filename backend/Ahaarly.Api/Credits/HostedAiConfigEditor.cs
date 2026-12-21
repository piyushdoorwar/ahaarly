using System.Data;
using Ahaarly.Api.Catalog;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Credits;

// HA-22/35: immutable versions and audit receipt commit together. The expected
// version prevents a stale form from replacing another operator's changes.
internal static class HostedAiConfigEditor
{
    private static readonly SemaphoreSlim Gate = new(1, 1);

    internal static Task<bool> SaveSettingsAsync(CatalogDb db, int expected, HostedAiSettingsVersion next, CancellationToken ct) =>
        SaveAsync(db, expected, next.Operator, next.Reason, "hosted_ai_settings_version_created", next.Version,
            async () => await db.HostedAiSettingsVersions.MaxAsync(s => s.Version, ct) == expected,
            () => db.HostedAiSettingsVersions.Add(next), ct);

    internal static Task<bool> SaveRateCardAsync(CatalogDb db, int expected, RateCardVersion next, CancellationToken ct) =>
        SaveAsync(db, expected, next.Operator, next.Reason, "hosted_ai_rate_card_version_created", next.Version,
            async () =>
            {
                if (await db.RateCardVersions.MaxAsync(r => r.Version, ct) != expected) return false;
                var existing = await db.Set<RateCardModel>().AsNoTracking().Where(m => m.RateCardVersion == expected)
                    .Select(m => m.ModelId).ToListAsync(ct);
                // HA-04: never drop a model while supported app versions may still pin it.
                return existing.All(id => next.Models.Any(m => m.ModelId == id));
            }, () => db.RateCardVersions.Add(next), ct);

    // PI-05: Play Integrity settings are versioned and audited the same way.
    internal static async Task<bool> SavePlayIntegritySettingsAsync(CatalogDb db, int expected,
        PlayIntegritySettingsVersion next, CancellationToken ct)
    {
        await PlayIntegritySettingsCache.EnsureSeededAsync(db, ct);
        return await SaveAsync(db, expected, next.Operator, next.Reason, "play_integrity_settings_version_created", next.Version,
            async () => await db.PlayIntegritySettingsVersions.MaxAsync(s => s.Version, ct) == expected,
            () => db.PlayIntegritySettingsVersions.Add(next), ct);
    }

    // BL-05, BL-58: the selling switch, tester list and purchase wait; tester emails are audited as a count.
    internal static async Task<bool> SavePlayBillingSettingsAsync(CatalogDb db, int expected,
        PlayBillingSettingsVersion next, CancellationToken ct)
    {
        await PlayBillingSettingsCache.EnsureSeededAsync(db, ct);
        return await SaveAsync(db, expected, next.Operator, next.Reason, "play_billing_settings_version_created", next.Version,
            async () => await db.PlayBillingSettingsVersions.MaxAsync(s => s.Version, ct) == expected,
            () => db.PlayBillingSettingsVersions.Add(next), ct,
            new
            {
                sellMode = next.SellMode,
                testerCount = PlayBillingTesters.Split(next.TesterEmails).Count,
                purchaseWaitMs = next.PurchaseWaitMs,
            });
    }

    // BL-06, BL-58: a new credit pack table version.
    internal static async Task<bool> SavePlayPackTableAsync(CatalogDb db, int expected, PlayPackTableVersion next,
        CancellationToken ct)
    {
        await PlayBillingSettingsCache.EnsureSeededAsync(db, ct);
        return await SaveAsync(db, expected, next.Operator, next.Reason, "play_pack_table_version_created", next.Version,
            async () => await db.PlayPackTableVersions.MaxAsync(s => s.Version, ct) == expected,
            () => db.PlayPackTableVersions.Add(next), ct,
            new
            {
                packs = next.Packs.OrderBy(pack => pack.Position).Select(pack => new
                {
                    productId = pack.ProductId,
                    credits = pack.Credits,
                    validityDays = pack.ValidityDays,
                    active = pack.Active,
                }).ToArray(),
            });
    }

    private static async Task<bool> SaveAsync(CatalogDb db, int expected, string actor, string reason,
        string action, int version, Func<Task<bool>> check, Action add, CancellationToken ct, object? details = null)
    {
        if (expected < 1 || expected == int.MaxValue || version != expected + 1) return false;
        var local = !db.Database.IsNpgsql();
        if (local) await Gate.WaitAsync(ct);
        try
        {
            await HostedAiConfigCache.EnsureSeededAsync(db, ct);
            await using var tx = await db.Database.BeginTransactionAsync(IsolationLevel.ReadCommitted, ct);
            if (db.Database.IsNpgsql())
                await db.Database.ExecuteSqlRawAsync("SELECT pg_advisory_xact_lock(24, 35)", ct);
            if (!await check()) return false;
            add();
            db.Audit.Add(new CatalogAudit
            {
                Action = action, Channel = "admin", Reason = reason,
                After = details is null
                    ? System.Text.Json.JsonSerializer.Serialize(new { version, previousVersion = expected, actor })
                    : System.Text.Json.JsonSerializer.Serialize(new { version, previousVersion = expected, actor, details }),
            });
            await db.SaveChangesAsync(ct);
            await tx.CommitAsync(ct);
            return true;
        }
        finally { if (local) Gate.Release(); }
    }
}
