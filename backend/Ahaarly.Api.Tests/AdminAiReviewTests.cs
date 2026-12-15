using System.Net;
using Ahaarly.Api.Admin;
using Ahaarly.Api.Catalog;
using Microsoft.AspNetCore.Mvc.Testing;

namespace Ahaarly.Api.Tests;

public sealed class AdminAiReviewTests
{
    private const string Operator = "operator@example.com";
    private const string Origin = "https://ahaarly.piyushdoorwar.com";

    [Fact]
    public void AV_10_rule_checks_flag_inconsistent_per_100_values()
    {
        var product = CatalogFixtures.Product with
        {
            Nutrients = new()
            {
                ["kcal"] = 350, ["protein_g"] = 18, ["carbs_g"] = 56, ["fat_g"] = 6,
                ["sugar"] = 60, ["saturated_fat"] = 7, ["sodium"] = 45_000,
            },
        };

        var flags = AdminReviewRules.Check(product);

        Assert.All(flags, flag => Assert.Equal("rule", flag.Source));
        Assert.Contains(flags, flag => flag.Field == "sugar" && flag.Severity == "error");
        Assert.Contains(flags, flag => flag.Field == "saturated_fat" && flag.Severity == "error");
        Assert.Contains(flags, flag => flag.Field == "sodium" && flag.Reason.Contains("salt"));
    }

    [Fact]
    public void AV_10_rule_checks_include_the_energy_rule_and_pass_a_consistent_draft()
    {
        Assert.Empty(AdminReviewRules.Check(CatalogFixtures.Product));

        var flags = AdminReviewRules.Check(CatalogFixtures.Product with
        {
            Nutrients = new() { ["kcal"] = 900, ["protein_g"] = 18, ["carbs_g"] = 56, ["fat_g"] = 6 },
        });

        var energy = Assert.Single(flags);
        Assert.Equal("kcal", energy.Field);
        Assert.Equal("rule", energy.Source);
    }

    [Fact]
    public async Task AV_10_review_page_shows_rule_flags_without_a_key()
    {
        using var keys = new CatalogAdminTests.AccessIssuer();
        await using var harness = await OriginAsync(keys);
        using var admin = Admin(harness, keys.Token());
        var form = ProductForm();
        form["sugar"] = "70";
        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, "/admin/review/new", form)).StatusCode);

        var html = await admin.GetStringAsync("/admin/review/" + CatalogFixtures.Barcode);

        Assert.Contains("data-rule-checks", html);
        Assert.Contains("data-flag-source=\"rule\" data-flag-field=\"sugar\"", html);
        Assert.Contains("are higher than carbohydrate", html);
    }

    internal static Task<TestOrigin> OriginAsync(CatalogAdminTests.AccessIssuer keys,
        IReadOnlyDictionary<string, string?>? config = null,
        Action<Microsoft.Extensions.DependencyInjection.IServiceCollection>? services = null)
    {
        var settings = new Dictionary<string, string?>
        {
            ["CloudflareAccess:Issuer"] = "https://catalog-test.cloudflareaccess.com",
            ["CloudflareAccess:Audience"] = "catalog-admin-test",
            ["Admin:AllowedEmails"] = Operator + ",second@example.com",
            ["Admin:Origin"] = Origin,
        };
        foreach (var (key, value) in config ?? new Dictionary<string, string?>())
            settings[key] = value;
        return TestOrigin.CreateAsync(extraConfig: settings, documentRetriever: keys.Retriever, configureServices: services);
    }

    internal static HttpClient Admin(TestOrigin harness, string token)
    {
        var client = harness.Factory.CreateClient(new WebApplicationFactoryClientOptions { AllowAutoRedirect = false });
        client.DefaultRequestHeaders.Add("Cf-Access-Jwt-Assertion", token);
        return client;
    }

    internal static async Task<HttpResponseMessage> PostForm(HttpClient client, string path,
        Dictionary<string, string> values, string? origin = Origin)
    {
        using var request = new HttpRequestMessage(HttpMethod.Post, path) { Content = new FormUrlEncodedContent(values) };
        if (origin is not null)
            request.Headers.Add("Origin", origin);
        return await client.SendAsync(request);
    }

    internal static Dictionary<string, string> ProductForm() => new()
    {
        ["barcode"] = "1234567890128", ["name"] = "Masala Chana", ["brand"] = "Kāfi Kitchen",
        ["quantity"] = "180 g", ["basis"] = "g", ["kcal"] = "350", ["protein_g"] = "18",
        ["carbs_g"] = "56", ["fat_g"] = "6", ["sodium"] = "120", ["source"] = "label_photo",
    };
}
