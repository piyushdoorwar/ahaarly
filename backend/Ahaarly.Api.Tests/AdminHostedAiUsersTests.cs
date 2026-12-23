using System.Net;
using Ahaarly.Api.Catalog;
using Ahaarly.Api.Credits;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.DependencyInjection;

namespace Ahaarly.Api.Tests;

public sealed class AdminHostedAiUsersTests
{
    [Fact]
    public async Task HA_62_admin_users_search_shows_bounded_usage_payment_and_block_state()
    {
        using var access = new CatalogAdminTests.AccessIssuer();
        await using var origin = await AdminAiReviewTests.OriginAsync(access);
        using var admin = AdminAiReviewTests.Admin(origin, access.Token());
        using var outsider = AdminAiReviewTests.Admin(origin, access.Token("outsider@example.com"));
        using var anonymous = origin.Factory.CreateClient();

        Assert.Equal(HttpStatusCode.Unauthorized, (await anonymous.GetAsync("/admin/users")).StatusCode);
        Assert.Equal(HttpStatusCode.Forbidden, (await outsider.GetAsync("/admin/users")).StatusCode);

        var now = DateTimeOffset.UtcNow;
        var user = new UserAccount
        {
            GoogleSub = "ha62-user-one",
            Email = "tester@example.com",
            DisplayName = "Tester",
            LastSeenAt = now.AddHours(-2),
        };
        var noUsageUser = new UserAccount
        {
            GoogleSub = "ha62-user-two",
            Email = "other@example.com",
            DisplayName = "Other",
            LastSeenAt = now.AddDays(-2),
        };
        await using (var scope = origin.Factory.Services.CreateAsyncScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            db.Users.AddRange(user, noUsageUser);
            db.AccountCredits.Add(new AccountCredit
            {
                UserId = user.Id,
                BalanceMicro = 12_345_678,
                AiBlocked = true,
            });
            db.HostedAiRequests.AddRange(
                new HostedAiRequest
                {
                    UserId = user.Id,
                    ClientRequestId = Guid.NewGuid(),
                    Purpose = "chat",
                    Model = "fixture-model",
                    Status = "completed",
                    StartedAt = now.AddDays(-10),
                    ChargedMicro = 2_500_000,
                },
                new HostedAiRequest
                {
                    UserId = user.Id,
                    ClientRequestId = Guid.NewGuid(),
                    Purpose = "chat",
                    Model = "fixture-model",
                    Status = "completed",
                    StartedAt = now.AddDays(-31),
                    ChargedMicro = 9_000_000,
                });
            db.PlayPurchases.Add(new PlayPurchase
            {
                UserId = user.Id,
                ProductId = "fixture-pack",
                OrderId = "fixture-order",
                TokenHash = "fixture-token-hash",
                Currency = "INR",
                State = PlayPurchaseStates.Granted,
                FirstSeenAt = now.AddDays(-3),
                GrantedAt = now.AddDays(-3),
            });
            // BL-57: a later test purchase does not count as the last payment.
            db.PlayPurchases.Add(new PlayPurchase
            {
                UserId = user.Id,
                ProductId = "fixture-pack",
                TokenHash = "fixture-test-token-hash",
                State = PlayPurchaseStates.Granted,
                IsTestPurchase = true,
                FirstSeenAt = now.AddDays(-1),
                GrantedAt = now.AddDays(-1),
            });
            await db.SaveChangesAsync();
        }

        using var response = await admin.GetAsync("/admin/users?q=TESTER%40EXAMPLE.COM");
        Assert.Equal(HttpStatusCode.OK, response.StatusCode);
        Assert.True(response.Headers.CacheControl?.NoStore);
        var html = await response.Content.ReadAsStringAsync();
        Assert.Contains("tester@example.com", html);
        Assert.Contains("12.35", html);
        Assert.Contains("2.50", html);
        Assert.Contains(">1</td>", html);
        Assert.Contains("AI blocked", html);
        Assert.Contains(now.AddDays(-3).ToString("dd MMM yyyy HH:mm 'UTC'", System.Globalization.CultureInfo.InvariantCulture), html);
        Assert.DoesNotContain(now.AddDays(-1).ToString("dd MMM yyyy HH:mm 'UTC'", System.Globalization.CultureInfo.InvariantCulture), html);
        Assert.DoesNotContain("9.00", html);
        Assert.DoesNotContain("other@example.com", html);

        using var emptyBalance = await admin.GetAsync("/admin/users?q=other%40example.com");
        var emptyHtml = await emptyBalance.Content.ReadAsStringAsync();
        Assert.Contains("0.00", emptyHtml);
        Assert.Contains("Not blocked", emptyHtml);
    }

    [Fact]
    public async Task HA_62_admin_users_rejects_overlong_email_search()
    {
        using var access = new CatalogAdminTests.AccessIssuer();
        await using var origin = await AdminAiReviewTests.OriginAsync(access);
        using var admin = AdminAiReviewTests.Admin(origin, access.Token());

        using var response = await admin.GetAsync("/admin/users?q=" + new string('a', 201));

        Assert.Equal(HttpStatusCode.BadRequest, response.StatusCode);
        Assert.Contains("200 characters or fewer", await response.Content.ReadAsStringAsync());
    }

    [Fact]
    public async Task HA_63_admin_user_detail_shows_lots_ledger_requests_and_access_controls_without_content()
    {
        using var access = new CatalogAdminTests.AccessIssuer();
        await using var origin = await AdminAiReviewTests.OriginAsync(access);
        using var admin = AdminAiReviewTests.Admin(origin, access.Token());
        var now = DateTimeOffset.UtcNow;
        var user = new UserAccount
        {
            GoogleSub = "ha63-user-one",
            Email = "detail@example.com",
            DisplayName = "Detail User",
            LastSeenAt = now.AddHours(-1),
        };
        await using (var scope = origin.Factory.Services.CreateAsyncScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            db.Users.Add(user);
            db.AccountCredits.Add(new AccountCredit
            {
                UserId = user.Id,
                BalanceMicro = 7_000_000,
                DebtMicro = 1_000_000,
                DailyCapOverrideMicro = 20_000_000,
                AiBlocked = true,
                OverrideReason = "fixture access reason",
            });
            db.CreditLots.Add(new CreditLot
            {
                UserId = user.Id,
                InitialMicro = 8_000_000,
                RemainingMicro = 7_000_000,
                Source = "voucher",
                GrantedAt = now.AddDays(-1),
                ExpiresAt = now.AddDays(29),
            });
            db.HostedAiRequests.Add(new HostedAiRequest
            {
                UserId = user.Id,
                ClientRequestId = Guid.NewGuid(),
                Purpose = "chat",
                Model = "fixture-model",
                Status = "completed",
                InputTokens = 100,
                OutputTokens = 20,
                ChargedMicro = 1_000_000,
                StartedAt = now.AddHours(-2),
            });
            await db.SaveChangesAsync();
        }

        using var response = await admin.GetAsync($"/admin/users/{user.Id}");
        Assert.Equal(HttpStatusCode.OK, response.StatusCode);
        var overview = await response.Content.ReadAsStringAsync();
        var credits = await admin.GetStringAsync($"/admin/users/{user.Id}?tab=credits");
        var usage = await admin.GetStringAsync($"/admin/users/{user.Id}?tab=usage");

        Assert.Contains("detail@example.com", overview);
        Assert.Contains("fixture access reason", overview);
        Assert.Contains("Manual credit adjustment", overview);
        Assert.Contains("AI access and daily cap", overview);
        Assert.DoesNotContain("Credit ledger", overview);
        Assert.Contains("Credit lots", credits);
        Assert.Contains("Credit ledger", credits);
        Assert.DoesNotContain("Recent AI requests", credits);
        Assert.Contains("Recent AI requests", usage);
        Assert.Contains("<td>chat</td>", usage);
        Assert.DoesNotContain("private body", usage);
    }

    [Fact]
    public async Task HA_63a_admin_user_tables_page_newest_first_and_keep_older_rows_reachable()
    {
        using var access = new CatalogAdminTests.AccessIssuer();
        await using var origin = await AdminAiReviewTests.OriginAsync(access);
        using var admin = AdminAiReviewTests.Admin(origin, access.Token());
        var now = DateTimeOffset.UtcNow;
        var user = new UserAccount { GoogleSub = "ha63a-user", Email = "paged@example.com", DisplayName = "Paged" };
        await using (var scope = origin.Factory.Services.CreateAsyncScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            db.Users.Add(user);
            db.HostedAiRequests.AddRange(Enumerable.Range(1, 26).Select(index => new HostedAiRequest
            {
                UserId = user.Id,
                ClientRequestId = Guid.NewGuid(),
                Purpose = "chat",
                Model = $"fixture-model-{index:D2}",
                Status = "completed",
                StartedAt = now.AddMinutes(-index),
            }));
            await db.SaveChangesAsync();
        }

        var first = await admin.GetStringAsync($"/admin/users/{user.Id}?tab=usage");
        Assert.Contains("fixture-model-25", first);
        Assert.DoesNotContain("fixture-model-26", first);
        Assert.Contains("tab=usage&amp;requests=2#requests", first);

        var second = await admin.GetStringAsync($"/admin/users/{user.Id}?tab=usage&requests=2");
        Assert.Contains("fixture-model-26", second);
        Assert.DoesNotContain("fixture-model-25", second);
        Assert.Contains("Previous", second);
    }

    [Fact]
    public async Task HA_64_hosted_ai_overview_is_admin_only_and_renders_empty_state()
    {
        using var access = new CatalogAdminTests.AccessIssuer();
        await using var origin = await AdminAiReviewTests.OriginAsync(access);
        using var admin = AdminAiReviewTests.Admin(origin, access.Token());
        using var outsider = AdminAiReviewTests.Admin(origin, access.Token("outsider@example.com"));

        Assert.Equal(HttpStatusCode.Forbidden, (await outsider.GetAsync("/admin/hosted-ai/overview")).StatusCode);
        using var response = await admin.GetAsync("/admin/hosted-ai/overview");

        Assert.Equal(HttpStatusCode.OK, response.StatusCode);
        Assert.Contains("Hosted AI overview", await response.Content.ReadAsStringAsync());
    }
}
