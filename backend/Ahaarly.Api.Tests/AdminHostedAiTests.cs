using System.Net;
using System.Text.Json;
using Ahaarly.Api.Admin;
using Ahaarly.Api.Catalog;
using Ahaarly.Api.Credits;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.DependencyInjection;

namespace Ahaarly.Api.Tests;

public sealed class AdminHostedAiTests
{
    private static readonly string EncryptionKey = Convert.ToBase64String(Enumerable.Range(31, 32).Select(i => (byte)i).ToArray());
    private const string Path = "/admin/settings/hosted-ai";
    private const string First = "fixture-hosted-key-first";
    private const string Second = "fixture-hosted-key-second";

    private static Dictionary<string, string> Save(string candidate, string reason = "Rotate hosted key") =>
        new() { ["intent"] = "save", ["apiKey"] = candidate, ["reason"] = reason };

    [Fact]
    public async Task HA_30_HA_31_HA_60_admin_hosted_key_lifecycle_isolated_authenticated_and_not_disclosed()
    {
        using var access = new CatalogAdminTests.AccessIssuer();
        var config = AdminAiReviewTests.Configured();
        config["HostedAi:KeyEncryptionKey"] = EncryptionKey;
        var gateway = new AdminAiReviewTests.FakeAnthropic();
        var logs = new AdminAiReviewTests.CapturedLogs();
        await using var origin = await AdminAiReviewTests.OriginAsync(access, config,
            services => { gateway.Register(services); logs.Register(services); });
        using var admin = AdminAiReviewTests.Admin(origin, access.Token());
        using var outsider = AdminAiReviewTests.Admin(origin, access.Token("outsider@example.com"));
        using var anonymous = origin.Factory.CreateClient();
        Assert.Equal(HttpStatusCode.Unauthorized, (await anonymous.GetAsync(Path)).StatusCode);
        Assert.Equal(HttpStatusCode.Forbidden, (await outsider.GetAsync(Path)).StatusCode);
        Assert.Equal(HttpStatusCode.Forbidden,
            (await AdminAiReviewTests.PostForm(admin, Path, Save(First), origin: "https://other.example")).StatusCode);
        Assert.Equal(HttpStatusCode.BadRequest, (await AdminAiReviewTests.PostForm(admin, Path, Save(First, ""))).StatusCode);
        Assert.Equal(HttpStatusCode.BadRequest, (await AdminAiReviewTests.PostForm(admin, Path, Save(First, First))).StatusCode);
        Assert.Empty(gateway.Keys);

        using var before = await admin.GetAsync(Path);
        Assert.True(before.Headers.CacheControl?.NoStore);
        Assert.Contains("Not set", await before.Content.ReadAsStringAsync());
        // Personal catalog-review key remains a separate credential and settings surface.
        Assert.Equal(HttpStatusCode.Found, (await AdminAiReviewTests.PostForm(admin, "/admin/settings/ai", AdminAiReviewTests.SaveKey())).StatusCode);
        gateway.Keys.Clear();

        using var saved = await AdminAiReviewTests.PostForm(admin, Path, Save(First));
        Assert.Equal(HttpStatusCode.Found, saved.StatusCode);
        Assert.DoesNotContain(First, saved.Headers.Location!.ToString());
        Assert.Equal(First, Assert.Single(gateway.Keys));
        string html = await admin.GetStringAsync(saved.Headers.Location!);
        Assert.Contains("Hosted AI key verified and saved.", html);
        Assert.DoesNotContain(First, html);
        Assert.Contains("Last used", html);

        foreach (var outcome in new[] { KeyCheck.Rejected, KeyCheck.Unavailable })
        {
            gateway.Outcome = outcome;
            using var rejected = await AdminAiReviewTests.PostForm(admin, Path, Save(Second));
            Assert.Equal(outcome == KeyCheck.Rejected ? HttpStatusCode.BadRequest : HttpStatusCode.ServiceUnavailable, rejected.StatusCode);
            Assert.DoesNotContain(Second, await rejected.Content.ReadAsStringAsync());
            using var scope = origin.Factory.Services.CreateScope();
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var store = scope.ServiceProvider.GetRequiredService<HostedAiKeyStore>();
            Assert.Equal(First, await store.ReadActiveKeyAsync(db, default));
            Assert.Single(await db.Audit.AsNoTracking().Where(a => a.Action == "hosted_ai_key_saved").ToListAsync());
        }

        gateway.Outcome = KeyCheck.Ok;
        Assert.Equal(HttpStatusCode.Found, (await AdminAiReviewTests.PostForm(admin, Path, Save(Second))).StatusCode);
        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var store = scope.ServiceProvider.GetRequiredService<HostedAiKeyStore>();
            var current = (await store.ReadCredentialAsync(db, default))!;
            Assert.Equal(Second, current.Key);
            var row = await db.HostedAiKeys.AsNoTracking().SingleAsync();
            Assert.Equal(AdminAiReviewTests.Operator, row.SetBy);
            Assert.DoesNotContain(Second, System.Text.Encoding.UTF8.GetString(row.Ciphertext));
            Assert.Single(await db.AiKeys.AsNoTracking().ToListAsync());
            await store.MarkRejectedAsync(db, current, default);
        }
        html = await admin.GetStringAsync(Path);
        Assert.Contains("Key rejected", html);
        Assert.Contains("Rejected at", html);
        Assert.DoesNotContain(Second, html);

        var remove = new Dictionary<string, string> { ["intent"] = "remove", ["reason"] = "Disable hosted AI" };
        Assert.Equal(HttpStatusCode.BadRequest, (await AdminAiReviewTests.PostForm(admin, Path, remove)).StatusCode);
        remove["confirm"] = "yes";
        Assert.Equal(HttpStatusCode.Found, (await AdminAiReviewTests.PostForm(admin, Path, remove)).StatusCode);
        Assert.Equal(HttpStatusCode.Found, (await AdminAiReviewTests.PostForm(admin, Path, remove)).StatusCode);
        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var store = scope.ServiceProvider.GetRequiredService<HostedAiKeyStore>();
            Assert.Null(await store.ReadActiveKeyAsync(db, default));
            Assert.Empty(await db.HostedAiKeys.AsNoTracking().ToListAsync());
            Assert.Single(await db.AiKeys.AsNoTracking().ToListAsync());
            var audit = await db.Audit.AsNoTracking().Where(a => a.Action.StartsWith("hosted_ai_key_")).ToListAsync();
            Assert.Equal(3, audit.Count);
            Assert.All(audit, row => Assert.Equal(AdminAiReviewTests.Operator, row.CreatedBy));
            var auditText = JsonSerializer.Serialize(audit);
            Assert.DoesNotContain(First, auditText);
            Assert.DoesNotContain(Second, auditText);
        }
        Assert.All(logs.Lines, line => { Assert.DoesNotContain(First, line); Assert.DoesNotContain(Second, line); });
    }

    [Fact]
    public async Task HA_30_missing_encryption_configuration_disables_saving_without_provider_calls()
    {
        using var access = new CatalogAdminTests.AccessIssuer();
        var gateway = new AdminAiReviewTests.FakeAnthropic();
        await using var origin = await AdminAiReviewTests.OriginAsync(access,
            new Dictionary<string, string?> { ["HostedAi:KeyEncryptionKey"] = "" }, gateway.Register);
        using var admin = AdminAiReviewTests.Admin(origin, access.Token());
        Assert.Contains("encryption is not configured", await admin.GetStringAsync(Path));
        Assert.Equal(HttpStatusCode.ServiceUnavailable, (await AdminAiReviewTests.PostForm(admin, Path, Save(First))).StatusCode);
        Assert.Empty(gateway.Keys);
    }
}
