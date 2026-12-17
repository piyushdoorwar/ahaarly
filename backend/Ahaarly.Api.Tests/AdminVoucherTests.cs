using System.Net;
using System.Text.RegularExpressions;
using Ahaarly.Api.Catalog;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.DependencyInjection;

namespace Ahaarly.Api.Tests;

public sealed class AdminVoucherTests
{
    [Fact]
    public async Task HA_40_HA_43_HA_61_admin_auth_create_one_time_code_list_and_revoke()
    {
        using var keys = new CatalogAdminTests.AccessIssuer();
        await using var origin = await AdminAiReviewTests.OriginAsync(keys,
            new Dictionary<string, string?>
            {
                ["HostedAi:VoucherPepper"] = Convert.ToBase64String(new byte[32]),
            });
        using var anonymous = origin.Factory.CreateClient();
        using var outsider = AdminAiReviewTests.Admin(origin, keys.Token("outsider@example.com"));
        using var admin = AdminAiReviewTests.Admin(origin, keys.Token());
        const string path = "/admin/vouchers";
        var form = new Dictionary<string, string>
        {
            ["credits"] = "25",
            ["validityDays"] = "30",
            ["maxRedemptions"] = "10",
            ["note"] = "Review <round>"
        };

        Assert.Equal(HttpStatusCode.Unauthorized, (await anonymous.GetAsync(path)).StatusCode);
        Assert.Equal(HttpStatusCode.Forbidden, (await outsider.GetAsync(path)).StatusCode);
        Assert.Equal(HttpStatusCode.Forbidden,
            (await AdminAiReviewTests.PostForm(admin, path, form, origin: "https://other.example")).StatusCode);
        Assert.Equal(HttpStatusCode.BadRequest,
            (await AdminAiReviewTests.PostForm(admin, path, new(form) { ["credits"] = "1001" })).StatusCode);

        using var created = await AdminAiReviewTests.PostForm(admin, path, form);
        Assert.Equal(HttpStatusCode.OK, created.StatusCode);
        Assert.True(created.Headers.CacheControl?.NoStore);
        Assert.Null(created.Headers.Location);
        var html = await created.Content.ReadAsStringAsync();
        var code = Regex.Match(html, @"AHRL-[0-9A-HJ-NP-TV-Z]{4}-[0-9A-HJ-NP-TV-Z]{4}-[0-9A-HJ-NP-TV-Z]{4}").Value;
        Assert.NotEmpty(code);
        // UC-03: the one-time code has its own Copy affordance and a way to issue another.
        Assert.Contains("<div class=\"admin-copy voucher-code\" data-copy-kind=\"voucher\">", html);
        Assert.Contains("Create another voucher", html);

        Guid id;
        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var voucher = await db.CreditVouchers.AsNoTracking().SingleAsync();
            id = voucher.Id;
            Assert.Equal(code[^4..], voucher.CodeLast4);
            Assert.Equal(10, voucher.MaxRedemptions);
            Assert.Equal(AdminAiReviewTests.Operator, voucher.CreatedBy);
            var audit = await db.Audit.AsNoTracking().SingleAsync(a => a.Action == "voucher_created");
            Assert.Equal(AdminAiReviewTests.Operator, audit.CreatedBy);
            Assert.DoesNotContain(code, audit.After ?? "");
        }

        var listed = await admin.GetStringAsync(path + "?tab=issued"); // HA-61: the list is the Issued tab
        Assert.Contains(code[^4..], listed);
        Assert.Contains("Review &lt;round&gt;", listed);
        Assert.DoesNotContain(code, listed);
        Assert.Contains("Active", listed);
        var revoke = path + "/" + id + "/revoke";
        Assert.Equal(HttpStatusCode.BadRequest,
            (await AdminAiReviewTests.PostForm(admin, revoke, [])).StatusCode);
        using var revoked = await AdminAiReviewTests.PostForm(admin, revoke, new() { ["reason"] = "Round ended" });
        Assert.Equal(HttpStatusCode.Found, revoked.StatusCode);
        Assert.Equal(HttpStatusCode.Conflict,
            (await AdminAiReviewTests.PostForm(admin, revoke, new() { ["reason"] = "Duplicate" })).StatusCode);
        listed = await admin.GetStringAsync(path + "?tab=issued");
        Assert.Contains("Revoked", listed);
        Assert.DoesNotContain(code, listed);
        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var voucher = await db.CreditVouchers.AsNoTracking().SingleAsync();
            Assert.NotNull(voucher.RevokedAt);
            Assert.Equal(AdminAiReviewTests.Operator, voucher.RevokedBy);
            Assert.Single(await db.Audit.AsNoTracking().Where(a => a.Action == "voucher_revoked").ToListAsync());
        }
    }
}
