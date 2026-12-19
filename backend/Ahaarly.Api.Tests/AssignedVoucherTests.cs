using System.Net;
using System.Net.Http.Json;
using System.Text.Json;
using System.Text.RegularExpressions;
using Ahaarly.Api.Catalog;
using Ahaarly.Api.Credits;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.DependencyInjection;

namespace Ahaarly.Api.Tests;

public sealed partial class VoucherAndCreditsEndpointsTests
{
    [Fact]
    public async Task HA_45_assigned_voucher_needs_a_valid_email_and_a_single_redemption()
    {
        var (origin, _, _) = await CreateHarnessAsync();
        await using var disposeOrigin = origin;
        using var scope = origin.Factory.Services.CreateScope();
        var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
        var vouchers = scope.ServiceProvider.GetRequiredService<VoucherService>();

        var many = await vouchers.CreateAsync(db, "op@example.com", 50, 30, null, 2, null, default, "person@example.com");
        Assert.Equal(VoucherCreateOutcome.InvalidInput, many.Outcome);
        Assert.Equal("A voucher assigned to an email can be redeemed once.", many.Error);

        foreach (var bad in new[] { "no-at-sign", "@example.com", "a@b", "a@@example.com", "a b@example.com", "a@example." })
            Assert.Equal(VoucherCreateOutcome.InvalidInput,
                (await vouchers.CreateAsync(db, "op@example.com", 50, 30, null, 1, null, default, bad)).Outcome);

        var created = await vouchers.CreateAsync(db, "op@example.com", 50, 30, null, 1, null, default, "  Person.Name+tag@Example.COM ");
        Assert.Equal(VoucherCreateOutcome.Created, created.Outcome);
        Assert.Equal("person.name+tag@example.com", created.Voucher!.AssignedEmail);

        var plain = await vouchers.CreateAsync(db, "op@example.com", 50, 30, null, 3, null, default, "  ");
        Assert.Equal(VoucherCreateOutcome.Created, plain.Outcome);
        Assert.Null(plain.Voucher!.AssignedEmail);

        // HA-49: the audit says the voucher is assigned, never the address.
        var audits = await db.Audit.AsNoTracking().Where(a => a.Action == "voucher_created").ToListAsync();
        Assert.Contains(audits, a => (a.After ?? "").Contains("\"assigned\":true", StringComparison.Ordinal));
        Assert.DoesNotContain(audits, a => (a.After ?? "").Contains("example.com", StringComparison.OrdinalIgnoreCase));
    }

    [Fact]
    public async Task HA_46_HA_47_HA_48_waiting_voucher_shows_only_for_its_email_and_redeems_by_id_or_code()
    {
        var (origin, issuer, clock) = await CreateHarnessAsync();
        await using var disposeOrigin = origin;

        Guid assignedId, plainId, revokedId, expiringId;
        string assignedCode, typedCode;
        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var vouchers = scope.ServiceProvider.GetRequiredService<VoucherService>();
            // HA-46: assigned before the account exists; it waits for whoever signs in with the address.
            var assigned = await vouchers.CreateAsync(db, "op@example.com", 40, 60, null, 1, "Tester", default, "person@example.com");
            assignedId = assigned.Voucher!.Id;
            assignedCode = assigned.FormattedCode!;
            var typed = await vouchers.CreateAsync(db, "op@example.com", 5, 30, null, 1, null, default, "person@example.com");
            typedCode = typed.FormattedCode!;
            plainId = (await vouchers.CreateAsync(db, "op@example.com", 10, 30, null, 5, null, default)).Voucher!.Id;
            revokedId = (await vouchers.CreateAsync(db, "op@example.com", 7, 30, null, 1, null, default, "person@example.com")).Voucher!.Id;
            expiringId = (await vouchers.CreateAsync(db, "op@example.com", 8, 30, clock.Current.AddMinutes(5), 1, null, default,
                "person@example.com")).Voucher!.Id;
        }

        using var signInClient = origin.Factory.CreateClient();
        var bearerA = await origin.SignInAsync(signInClient, issuer, "assigned-a", "Person@Example.com");
        var bearerB = await origin.SignInAsync(signInClient, issuer, "assigned-b", "other@example.com");
        using var clientA = AuthenticatedClient(origin, bearerA, "198.51.100.21");
        using var clientB = AuthenticatedClient(origin, bearerB, "198.51.100.22");

        // HA-48: the summary lists the waiting vouchers, soonest redeem-by first, without the code or the address.
        var summaryA = await clientA.GetStringAsync("/api/credits");
        var waitingA = JsonDocument.Parse(summaryA).RootElement.GetProperty("waitingVouchers");
        Assert.Equal(4, waitingA.GetArrayLength());
        Assert.Equal(expiringId, waitingA[0].GetProperty("id").GetGuid());
        Assert.Contains(waitingA.EnumerateArray(), v => v.GetProperty("id").GetGuid() == assignedId &&
            v.GetProperty("credits").GetInt32() == 40 && v.GetProperty("validityDays").GetInt32() == 60 &&
            v.GetProperty("codeLast4").GetString() == assignedCode[^4..]);
        Assert.DoesNotContain(assignedCode, summaryA, StringComparison.OrdinalIgnoreCase);
        Assert.DoesNotContain("person@example.com", summaryA, StringComparison.OrdinalIgnoreCase);
        var summaryB = (await clientB.GetFromJsonAsync<JsonElement>("/api/credits")).GetProperty("waitingVouchers");
        Assert.Equal(0, summaryB.GetArrayLength());

        // HA-47: another account gets the generic answer by code and by id.
        using (var other = await clientB.PostAsJsonAsync("/api/credits/vouchers/redeem",
            new { code = assignedCode, acceptedTermsVersion = "2026-12-16" }))
        {
            Assert.Equal(HttpStatusCode.BadRequest, other.StatusCode);
            Assert.Equal("This code can't be used", (await other.Content.ReadFromJsonAsync<JsonElement>()).GetProperty("message").GetString());
        }
        using (var otherById = await clientB.PostAsJsonAsync("/api/credits/vouchers/redeem",
            new { voucherId = assignedId, acceptedTermsVersion = "2026-12-16" }))
            Assert.Equal(HttpStatusCode.BadRequest, otherById.StatusCode);
        using (var scope = origin.Factory.Services.CreateScope())
        {
            var stats = scope.ServiceProvider.GetRequiredService<VoucherAbuseTracker>().GetPrefixStats();
            Assert.Contains(stats, s => s.LastReason == "assigned_other");
            Assert.Contains(stats, s => s.Prefix == VoucherService.AssignedPrefix && s.LastReason == "not_assigned");
        }

        // HA-48: one id redeems through the same Terms gate (HA-82).
        using (var noTerms = await clientA.PostAsJsonAsync("/api/credits/vouchers/redeem", new { voucherId = assignedId }))
            Assert.Equal(HttpStatusCode.Conflict, noTerms.StatusCode);
        using (var bothFields = await clientA.PostAsJsonAsync("/api/credits/vouchers/redeem",
            new { voucherId = assignedId, code = assignedCode, acceptedTermsVersion = "2026-12-16" }))
            Assert.Equal(HttpStatusCode.BadRequest, bothFields.StatusCode);
        using (var plainById = await clientA.PostAsJsonAsync("/api/credits/vouchers/redeem",
            new { voucherId = plainId, acceptedTermsVersion = "2026-12-16" }))
            Assert.Equal(HttpStatusCode.BadRequest, plainById.StatusCode);

        using var tapRequest = new HttpRequestMessage(HttpMethod.Post, "/api/credits/vouchers/redeem")
        {
            Content = JsonContent.Create(new { voucherId = assignedId, acceptedTermsVersion = "2026-12-16" }),
        };
        tapRequest.Headers.Add("Idempotency-Key", "tap-1");
        using (var redeemed = await clientA.SendAsync(tapRequest))
        {
            Assert.Equal(HttpStatusCode.OK, redeemed.StatusCode);
            Assert.Equal(40, (await redeemed.Content.ReadFromJsonAsync<JsonElement>()).GetProperty("creditsAdded").GetInt32());
        }
        // HA-84: a lost-response retry with the same key replays the receipt.
        using var retry = new HttpRequestMessage(HttpMethod.Post, "/api/credits/vouchers/redeem")
        {
            Content = JsonContent.Create(new { voucherId = assignedId }),
        };
        retry.Headers.Add("Idempotency-Key", "tap-1");
        using (var replayed = await clientA.SendAsync(retry))
            Assert.Equal(HttpStatusCode.OK, replayed.StatusCode);
        using (var again = await clientA.PostAsJsonAsync("/api/credits/vouchers/redeem", new { voucherId = assignedId }))
            Assert.Equal(HttpStatusCode.BadRequest, again.StatusCode);

        // HA-47: the waiting account can also type the code.
        using (var typed = await clientA.PostAsJsonAsync("/api/credits/vouchers/redeem", new { code = typedCode }))
            Assert.Equal(HttpStatusCode.OK, typed.StatusCode);

        // HA-49: a revoked or expired voucher leaves the list.
        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var vouchers = scope.ServiceProvider.GetRequiredService<VoucherService>();
            Assert.Equal(VoucherRevokeOutcome.Revoked, await vouchers.RevokeAsync(db, revokedId, "op@example.com", "Sent by mistake", default));
        }
        clock.Current = clock.Current.AddMinutes(10);
        var left = (await clientA.GetFromJsonAsync<JsonElement>("/api/credits")).GetProperty("waitingVouchers");
        Assert.Equal(0, left.GetArrayLength());
    }

    [Fact]
    public async Task HA_49_account_deletion_removes_the_address_and_revokes_an_unredeemed_assigned_voucher()
    {
        var (origin, _, _) = await CreateHarnessAsync();
        await using var disposeOrigin = origin;
        using var scope = origin.Factory.Services.CreateScope();
        var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
        var vouchers = scope.ServiceProvider.GetRequiredService<VoucherService>();
        var waiting = (await vouchers.CreateAsync(db, "op@example.com", 20, 30, null, 1, null, default, "gone@example.com")).Voucher!.Id;
        var unrelated = (await vouchers.CreateAsync(db, "op@example.com", 20, 30, null, 1, null, default, "stay@example.com")).Voucher!.Id;

        await VoucherService.ReleaseAssignedOnAccountDeletionInTxAsync(db, "Gone@Example.com", db.Now(), default);
        await db.SaveChangesAsync();
        db.ChangeTracker.Clear();

        var released = await db.CreditVouchers.AsNoTracking().SingleAsync(v => v.Id == waiting);
        Assert.Null(released.AssignedEmail);
        Assert.NotNull(released.RevokedAt);
        Assert.Equal("Assigned account deleted", released.RevokeReason);
        var kept = await db.CreditVouchers.AsNoTracking().SingleAsync(v => v.Id == unrelated);
        Assert.Equal("stay@example.com", kept.AssignedEmail);
        Assert.Null(kept.RevokedAt);
    }
}

public sealed partial class AssignedVoucherAdminTests
{
    [GeneratedRegex(@"AHRL-[0-9A-HJ-NP-TV-Z]{4}-[0-9A-HJ-NP-TV-Z]{4}-[0-9A-HJ-NP-TV-Z]{4}")]
    private static partial Regex CodeRegex();

    [Fact]
    public async Task HA_45_HA_49_admin_assigns_an_email_and_lists_who_it_is_for()
    {
        using var keys = new CatalogAdminTests.AccessIssuer();
        await using var origin = await AdminAiReviewTests.OriginAsync(keys,
            new Dictionary<string, string?>
            {
                ["HostedAi:VoucherPepper"] = Convert.ToBase64String(new byte[32]),
            });
        using var admin = AdminAiReviewTests.Admin(origin, keys.Token());
        const string path = "/admin/vouchers";
        var form = new Dictionary<string, string>
        {
            ["credits"] = "25",
            ["validityDays"] = "30",
            ["maxRedemptions"] = "1",
            ["assignedEmail"] = "Person@Example.com",
        };

        var page = await admin.GetStringAsync(path);
        Assert.Contains("name=\"assignedEmail\"", page);

        Assert.Equal(HttpStatusCode.BadRequest,
            (await AdminAiReviewTests.PostForm(admin, path, new(form) { ["maxRedemptions"] = "3" })).StatusCode);
        Assert.Equal(HttpStatusCode.BadRequest,
            (await AdminAiReviewTests.PostForm(admin, path, new(form) { ["assignedEmail"] = "not an email" })).StatusCode);

        using var created = await AdminAiReviewTests.PostForm(admin, path, form);
        Assert.Equal(HttpStatusCode.OK, created.StatusCode);
        var html = await created.Content.ReadAsStringAsync();
        Assert.Matches(CodeRegex(), html);
        Assert.Contains("It will show on the Credits page of the account signed in with person@example.com.", html);

        var listed = await admin.GetStringAsync(path + "?tab=issued");
        Assert.Contains("For person@example.com · No account yet", listed);
    }
}
