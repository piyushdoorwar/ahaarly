using System.Collections.Concurrent;
using System.Globalization;
using Ahaarly.Api.Catalog;
using Ahaarly.Api.Credits;
using Ahaarly.Api.Operations;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Admin;

// HA-40..43, HA-61: the existing admin access filter protects all voucher operations.
/// <summary>ADM-3, ADM-4: prevents duplicate voucher creation or manual credit adjustments on reload/retry.</summary>
internal sealed class AdminFormIdempotencyCache(TimeProvider time)
{
    private static readonly TimeSpan Ttl = TimeSpan.FromHours(24);
    private readonly ConcurrentDictionary<string, DateTimeOffset> _seen = new(StringComparer.Ordinal);

    internal bool TryClaim(string actor, string scope, string? requestId)
    {
        if (string.IsNullOrWhiteSpace(requestId) || requestId.Length > 128) return true;
        var now = time.GetUtcNow();
        if (_seen.Count > 10_000)
        {
            foreach (var (k, exp) in _seen)
                if (exp < now) _seen.TryRemove(k, out _);
        }
        var key = $"{actor}:{scope}:{requestId.Trim()}";
        // Atomic claim: two concurrent posts with the same request id must not both proceed.
        while (true)
        {
            if (_seen.TryAdd(key, now + Ttl))
                return true;
            if (!_seen.TryGetValue(key, out var existing))
                continue;
            if (existing >= now)
                return false;
            if (_seen.TryUpdate(key, now + Ttl, existing))
                return true;
        }
    }

    internal void Release(string actor, string scope, string? requestId)
    {
        if (string.IsNullOrWhiteSpace(requestId) || requestId.Length > 128) return;
        _seen.TryRemove($"{actor}:{scope}:{requestId.Trim()}", out _);
    }
}

internal static class AdminVoucherEndpoints
{
    internal const string Path = "/admin/vouchers";

    internal static void MapAdminVouchers(this RouteGroupBuilder admin)
    {
        admin.MapGet("/vouchers", List);
        admin.MapPost("/vouchers", Create);
        admin.MapPost("/vouchers/{id:guid}/revoke", Revoke);
    }

    private static async Task<IResult> List(HttpContext http, CatalogDb db, VoucherService vouchers,
        VoucherAbuseTracker abuse, CancellationToken ct)
    {
        var page = int.TryParse(http.Request.Query["page"].ToString(), out var requested)
            ? Math.Clamp(requested, 1, 10_000) : 1;
        var rows = await db.CreditVouchers.AsNoTracking()
            .OrderByDescending(v => v.CreatedAt).ThenByDescending(v => v.Id)
            .Skip((page - 1) * 50).Take(51).ToArrayAsync(ct);
        // HA-49: whether an account with each assigned address exists now.
        var assigned = rows.Where(v => v.AssignedEmail is not null).Select(v => v.AssignedEmail!).Distinct().ToArray();
        var withAccount = new HashSet<string>(StringComparer.Ordinal);
        if (assigned.Length > 0)
        {
            var emails = await db.Users.AsNoTracking()
                .Where(u => assigned.Contains(u.Email.ToLower())).Select(u => u.Email).ToListAsync(ct);
            foreach (var email in emails)
                withAccount.Add(email.Trim().ToLowerInvariant());
        }
        return AdminViews.Vouchers(rows, page, db.Now(), vouchers.Configured, abuse.GetPrefixStats(),
            http.Request.Query["tab"].ToString(), withAccount);
    }

    private static async Task<IResult> Create(HttpContext http, CatalogDb db, VoucherService vouchers,
        AdminFormIdempotencyCache idempotency, CancellationToken ct)
    {
        var form = await AdminForm.Read(http, ct);
        var actor = AdminAccess.Actor(http);
        var requestId = form.Get("requestId");
        if (!idempotency.TryClaim(actor, "voucher-create", requestId))
            return AdminViews.VoucherAlreadyCreated();
        if (!int.TryParse(form.Get("credits"), NumberStyles.None, CultureInfo.InvariantCulture, out var credits) ||
            !int.TryParse(form.Get("validityDays"), NumberStyles.None, CultureInfo.InvariantCulture, out var validity) ||
            !int.TryParse(form.Get("maxRedemptions"), NumberStyles.None, CultureInfo.InvariantCulture, out var max))
        {
            idempotency.Release(actor, "voucher-create", requestId);
            return AdminViews.VoucherProblem("Enter whole numbers for credits, validity and maximum redemptions.", 400);
        }

        DateTimeOffset? redeemBy = null;
        if (!string.IsNullOrWhiteSpace(form.Get("redeemBy")))
        {
            if (!DateOnly.TryParseExact(form.Get("redeemBy"), "yyyy-MM-dd", CultureInfo.InvariantCulture,
                DateTimeStyles.None, out var date) || date <= DateOnly.MinValue || date >= DateOnly.MaxValue)
            {
                idempotency.Release(actor, "voucher-create", requestId);
                return AdminViews.VoucherProblem("Choose a valid redeem-by date.", 400);
            }
            redeemBy = new DateTimeOffset(date.ToDateTime(new TimeOnly(23, 59, 59)), TimeSpan.FromMinutes(330));
        }

        var result = await vouchers.CreateAsync(db, actor, credits, validity, redeemBy, max,
            form.Get("note"), ct, form.Get("assignedEmail"));
        if (result.Outcome != VoucherCreateOutcome.Created)
            idempotency.Release(actor, "voucher-create", requestId);
        return result.Outcome == VoucherCreateOutcome.Created
            ? AdminViews.VoucherCreated(result.FormattedCode!, result.Voucher!)
            : AdminViews.VoucherProblem(result.Error ?? "Voucher could not be created.",
                result.Outcome == VoucherCreateOutcome.NotConfigured ? 503 : 400);
    }

    private static async Task<IResult> Revoke(Guid id, HttpContext http, CatalogDb db, VoucherService vouchers,
        CancellationToken ct)
    {
        var form = await AdminForm.Read(http, ct);
        var outcome = await vouchers.RevokeAsync(db, id, AdminAccess.Actor(http), form.Get("reason"), ct);
        return outcome switch
        {
            VoucherRevokeOutcome.Revoked => AdminViews.RedirectNotice(Path + "?tab=issued", "voucher-revoked"),
            VoucherRevokeOutcome.NotFound => AdminViews.VoucherProblem("Voucher not found.", 404),
            VoucherRevokeOutcome.InvalidReason => AdminViews.VoucherProblem("Enter a reason of 1 to 500 characters.", 400),
            _ => AdminViews.VoucherProblem("This voucher is already revoked or fully redeemed.", 409),
        };
    }
}
