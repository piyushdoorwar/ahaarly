using System.Net;
using Ahaarly.Api.Catalog;
using Ahaarly.Api.Credits;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.DependencyInjection;

namespace Ahaarly.Api.Tests;

public sealed class AdminHostedAiConfigTests
{
    internal const string Limits = "/admin/settings/hosted-ai/limits";
    private const string Rates = "/admin/settings/hosted-ai/rate-card";

    internal static Dictionary<string, string> LimitForm(string version = "1", string on = "no") => new()
    {
        ["version"] = version, ["hostedAiOn"] = on, ["globalCap"] = "100.5", ["userCap"] = "20",
        ["minimum"] = "0.5", ["concurrency"] = "1", ["outputAllowance"] = "2000", ["bodyMiB"] = "10",
        ["reason"] = "Test operator controls",
    };

    private static Dictionary<string, string> RateForm()
    {
        var f = new Dictionary<string, string> { ["version"] = "1", ["count"] = "2", ["creditsPerUsd"] = "200",
            ["webSearch"] = "0.01", ["reason"] = "New price" };
        void Model(int i, string id, string tier)
        {
            f[$"m{i}.id"] = id; f[$"m{i}.tier"] = tier;
            foreach (var field in new[] { "input", "write5", "write1", "read", "output" })
                f[$"m{i}.{field}"] = "0.5";
        }
        Model(0, "claude-haiku-5-5", "fast");
        Model(1, "claude-sonnet-5-5", "deep");
        Model(2, "claude-fixture-new-model", "fast");
        f["m0.threshold"] = "100000";
        foreach (var field in new[] { "longInput", "longWrite5", "longWrite1", "longRead", "longOutput" })
            f[$"m0.{field}"] = "1";
        return f;
    }

    [Fact]
    public async Task HA_21_HA_22_HA_35_HA_60_admin_versions_validation_conflicts_history_and_fresh_cache()
    {
        using var access = new CatalogAdminTests.AccessIssuer();
        await using var origin = await AdminAiReviewTests.OriginAsync(access);
        using var admin = AdminAiReviewTests.Admin(origin, access.Token());
        using var outsider = AdminAiReviewTests.Admin(origin, access.Token("outsider@example.com"));
        using var anonymous = origin.Factory.CreateClient();
        Assert.Equal(HttpStatusCode.Unauthorized, (await anonymous.GetAsync(Limits)).StatusCode);
        Assert.Equal(HttpStatusCode.Forbidden, (await outsider.GetAsync(Rates)).StatusCode);
        Assert.Equal(HttpStatusCode.Forbidden, (await AdminAiReviewTests.PostForm(admin, Limits, LimitForm(), origin: "https://other.example")).StatusCode);
        Assert.Contains("Global daily cap", await admin.GetStringAsync(Limits));
        Assert.Contains("claude-haiku-5-5", await admin.GetStringAsync(Rates));

        // Independent caches must see committed changes without an explicit invalidation signal.
        var otherCache = new HostedAiConfigCache(TimeProvider.System);
        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var (rate, settings) = await otherCache.GetActiveAsync(db, default);
            Assert.Equal(1, rate.Version);
            Assert.True(settings.HostedAiOn);
        }
        Assert.Equal(HttpStatusCode.BadRequest, (await AdminAiReviewTests.PostForm(admin, Limits, new(LimitForm()) { ["globalCap"] = "0" })).StatusCode);
        Assert.Equal(HttpStatusCode.BadRequest, (await AdminAiReviewTests.PostForm(admin, Limits, new(LimitForm()) { ["minimum"] = "0.0000001" })).StatusCode);
        Assert.Equal(HttpStatusCode.Found, (await AdminAiReviewTests.PostForm(admin, Limits, LimitForm())).StatusCode);
        Assert.Equal(HttpStatusCode.Conflict, (await AdminAiReviewTests.PostForm(admin, Limits, LimitForm())).StatusCode);
        Assert.Contains("Version 1 of 2", await admin.GetStringAsync(Limits + "?version=1"));

        Assert.Equal(HttpStatusCode.BadRequest, (await AdminAiReviewTests.PostForm(admin, Rates, new(RateForm()) { ["m0.longOutput"] = "" })).StatusCode);
        Assert.Equal(HttpStatusCode.BadRequest, (await AdminAiReviewTests.PostForm(admin, Rates, new(RateForm()) { ["m0.input"] = "-1" })).StatusCode);
        Assert.Equal(HttpStatusCode.Conflict, (await AdminAiReviewTests.PostForm(admin, Rates, new(RateForm()) { ["m1.id"] = "claude-different-model" })).StatusCode);
        Assert.Equal(HttpStatusCode.Found, (await AdminAiReviewTests.PostForm(admin, Rates, RateForm())).StatusCode);
        Assert.Equal(HttpStatusCode.Conflict, (await AdminAiReviewTests.PostForm(admin, Rates, RateForm())).StatusCode);
        Assert.Contains("Version 1 of 2", await admin.GetStringAsync(Rates + "?version=1"));
        Assert.Equal(HttpStatusCode.NotFound, (await admin.GetAsync(Rates + "?version=999")).StatusCode);

        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var (rate, settings) = await otherCache.GetActiveAsync(db, default);
            Assert.Equal(2, settings.Version);
            Assert.False(settings.HostedAiOn);
            Assert.Equal(100_500_000L, settings.GlobalDailyCapMicro);
            Assert.Equal(10L * 1024 * 1024, settings.RequestBodyCapBytes);
            Assert.Equal(2, rate.Version);
            Assert.True(rate.AllowsModel("claude-fixture-new-model"));
            Assert.Equal(200L, rate.PriceMicro("claude-haiku-5-5", new TokenUsageCounts(0, 0, 0, 0, 2)));
            var original = await db.RateCardVersions.AsNoTracking().Include(r => r.Models).SingleAsync(r => r.Version == 1);
            Assert.Equal(100L, original.CreditsPerUsd);
            Assert.Equal(2, original.Models.Count);
            Assert.Equal(2, await db.HostedAiSettingsVersions.CountAsync());
            Assert.Equal(2, await db.RateCardVersions.CountAsync());
            var audit = await db.Audit.AsNoTracking().Where(a => a.Action == "hosted_ai_settings_version_created" ||
                a.Action == "hosted_ai_rate_card_version_created").ToListAsync();
            Assert.Equal(2, audit.Count);
            Assert.All(audit, a => Assert.Equal(AdminAiReviewTests.Operator, a.CreatedBy));
        }
        Assert.Equal(HttpStatusCode.Found, (await AdminAiReviewTests.PostForm(admin, Limits, LimitForm("2", "yes"))).StatusCode);
        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            Assert.True((await otherCache.GetActiveAsync(db, default)).Settings.HostedAiOn);
        }
    }
}
