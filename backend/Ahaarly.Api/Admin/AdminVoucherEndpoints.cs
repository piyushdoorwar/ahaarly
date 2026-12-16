using System.Globalization;
using Ahaarly.Api.Catalog;
using Ahaarly.Api.Credits;
using Ahaarly.Api.Operations;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Admin;

// HA-40..43, HA-61: the existing admin access filter protects all voucher operations.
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
        return AdminViews.Vouchers(rows, page, db.Now(), vouchers.Configured, abuse.GetPrefixStats(),
            http.Request.Query["tab"].ToString());
    }

    private static async Task<IResult> Create(HttpContext http, CatalogDb db, VoucherService vouchers,
        CancellationToken ct)
    {
        var form = await AdminForm.Read(http, ct);
        if (!int.TryParse(form.Get("credits"), NumberStyles.None, CultureInfo.InvariantCulture, out var credits) ||
            !int.TryParse(form.Get("validityDays"), NumberStyles.None, CultureInfo.InvariantCulture, out var validity) ||
            !int.TryParse(form.Get("maxRedemptions"), NumberStyles.None, CultureInfo.InvariantCulture, out var max))
            return AdminViews.VoucherProblem("Enter whole numbers for credits, validity and maximum redemptions.", 400);

        DateTimeOffset? redeemBy = null;
        if (!string.IsNullOrWhiteSpace(form.Get("redeemBy")))
        {
            if (!DateOnly.TryParseExact(form.Get("redeemBy"), "yyyy-MM-dd", CultureInfo.InvariantCulture,
                DateTimeStyles.None, out var date) || date <= DateOnly.MinValue || date >= DateOnly.MaxValue)
                return AdminViews.VoucherProblem("Choose a valid redeem-by date.", 400);
            redeemBy = new DateTimeOffset(date.ToDateTime(new TimeOnly(23, 59, 59)), TimeSpan.FromMinutes(330));
        }

        var result = await vouchers.CreateAsync(db, AdminAccess.Actor(http), credits, validity, redeemBy, max,
            form.Get("note"), ct);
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
