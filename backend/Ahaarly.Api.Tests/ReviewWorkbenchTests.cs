using System.Net;
using Ahaarly.Api.Catalog;
using Microsoft.Extensions.DependencyInjection;

namespace Ahaarly.Api.Tests;

/// <summary>WS-14f: the review page is a two-pane workbench with the decision in a sticky strip.</summary>
public sealed class ReviewWorkbenchTests
{
    private const string First = CatalogFixtures.Barcode;
    private const string Second = "00000096385074";

    private static Dictionary<string, string> SecondForm()
    {
        var form = AdminAiReviewTests.ProductForm();
        form["barcode"] = "96385074";
        form["name"] = "Rice crackers";
        return form;
    }

    private static async Task<Guid[]> DraftIds(TestOrigin harness, string barcode)
    {
        using var scope = harness.Factory.Services.CreateScope();
        var catalog = scope.ServiceProvider.GetRequiredService<ProductCatalog>();
        return (await catalog.DraftsAsync(barcode, CancellationToken.None)).Select(row => row.Id).ToArray();
    }

    private static string Location(HttpResponseMessage response)
    {
        Assert.Equal(HttpStatusCode.Found, response.StatusCode);
        return response.Headers.Location!.ToString();
    }

    [Fact]
    public async Task WS_14f_2_the_strip_holds_the_product_and_the_decision_for_the_selected_draft()
    {
        using var keys = new CatalogAdminTests.AccessIssuer();
        await using var harness = await AdminAiReviewTests.OriginAsync(keys);
        using var admin = AdminAiReviewTests.Admin(harness, keys.Token());
        Assert.Equal(HttpStatusCode.Found, (await AdminAiReviewTests.PostForm(admin, "/admin/review/new", AdminAiReviewTests.ProductForm())).StatusCode);
        var id = Assert.Single(await DraftIds(harness, First));

        var html = await admin.GetStringAsync("/admin/review/" + First);

        var strip = html[html.IndexOf("data-review-strip", StringComparison.Ordinal)..html.IndexOf("</header>", html.IndexOf("data-review-strip", StringComparison.Ordinal), StringComparison.Ordinal)];
        Assert.Contains($"/admin/review/{First}/approve/{id}", strip);
        Assert.Contains($"/admin/review/{First}/edit/{id}", strip);
        Assert.Contains($"/admin/review/{First}/delete/{id}", strip);
        Assert.Contains("<details class=\"review-overflow\">", strip);
        Assert.Contains($"/admin/review/{First}/reject", strip);
        Assert.Contains("New product</span>", strip);
        Assert.Contains("Masala Chana", strip);
        Assert.DoesNotContain("No current approved version for comparison", html);
        // The per-draft action bars at the bottom are gone: one decision form on the page.
        Assert.Single(System.Text.RegularExpressions.Regex.Matches(html, "data-admin-action-bar"));
        Assert.DoesNotContain("data-review-tab", html);
        Assert.Contains("data-review-data", html);
        Assert.Contains("data-review-assessment", html);
        Assert.Contains("data-review-nutrients", html);
    }

    [Fact]
    public async Task WS_14f_3_drafts_are_tabs_and_the_draft_parameter_selects_one()
    {
        using var keys = new CatalogAdminTests.AccessIssuer();
        await using var harness = await AdminAiReviewTests.OriginAsync(keys);
        using var admin = AdminAiReviewTests.Admin(harness, keys.Token());
        Assert.Equal(HttpStatusCode.Found, (await AdminAiReviewTests.PostForm(admin, "/admin/review/new", AdminAiReviewTests.ProductForm())).StatusCode);
        var older = AdminAiReviewTests.ProductForm();
        older["name"] = "Masala Chana Second";
        Assert.Equal(HttpStatusCode.Found, (await AdminAiReviewTests.PostForm(admin, "/admin/review/new", older)).StatusCode);
        var ids = await DraftIds(harness, First);
        Assert.Equal(2, ids.Length);

        var latest = await admin.GetStringAsync("/admin/review/" + First);
        Assert.Equal(2, System.Text.RegularExpressions.Regex.Matches(latest, "data-review-tab ").Count);
        Assert.Contains($"?draft={ids[0]}\" aria-current=\"page\"", latest);
        Assert.Contains($"/approve/{ids[0]}", latest);

        var chosen = await admin.GetStringAsync($"/admin/review/{First}?draft={ids[1]}");
        Assert.Contains($"?draft={ids[1]}\" aria-current=\"page\"", chosen);
        Assert.Contains($"/approve/{ids[1]}", chosen);
        Assert.DoesNotContain($"/approve/{ids[0]}", chosen);

        // An unknown draft falls back to the latest submission.
        Assert.Contains($"/approve/{ids[0]}", await admin.GetStringAsync($"/admin/review/{First}?draft={Guid.NewGuid()}"));
    }

    [Fact]
    public async Task WS_14f_6_a_decision_stays_on_the_barcode_while_drafts_are_left()
    {
        using var keys = new CatalogAdminTests.AccessIssuer();
        await using var harness = await AdminAiReviewTests.OriginAsync(keys);
        using var admin = AdminAiReviewTests.Admin(harness, keys.Token());
        Assert.Equal(HttpStatusCode.Found, (await AdminAiReviewTests.PostForm(admin, "/admin/review/new", AdminAiReviewTests.ProductForm())).StatusCode);
        Assert.Equal(HttpStatusCode.Found, (await AdminAiReviewTests.PostForm(admin, "/admin/review/new", AdminAiReviewTests.ProductForm())).StatusCode);
        var ids = await DraftIds(harness, First);

        var deleted = Location(await AdminAiReviewTests.PostForm(admin, $"/admin/review/{First}/delete/{ids[0]}",
            new() { ["confirm"] = "yes", ["reason"] = "Duplicate fixture" }));

        Assert.StartsWith($"/admin/review/{First}?draft={ids[1]}&receipt=", deleted);
        Assert.Contains("Draft deleted.", await admin.GetStringAsync(deleted));
    }

    [Fact]
    public async Task WS_14f_6_a_decision_opens_the_next_product_in_the_filtered_queue()
    {
        using var keys = new CatalogAdminTests.AccessIssuer();
        await using var harness = await AdminAiReviewTests.OriginAsync(keys);
        using var admin = AdminAiReviewTests.Admin(harness, keys.Token());
        Assert.Equal(HttpStatusCode.Found, (await AdminAiReviewTests.PostForm(admin, "/admin/review/new", SecondForm())).StatusCode);
        Assert.Equal(HttpStatusCode.Found, (await AdminAiReviewTests.PostForm(admin, "/admin/review/new", AdminAiReviewTests.ProductForm())).StatusCode);
        // The queue lists the latest submission first: First, then Second.
        var queue = await admin.GetStringAsync("/admin/review?source=admin");
        Assert.True(queue.IndexOf(First, StringComparison.Ordinal) < queue.IndexOf(Second, StringComparison.Ordinal));
        var page = await admin.GetStringAsync($"/admin/review/{First}?source=admin");
        Assert.Contains($"data-review-next href=\"/admin/review/{Second}?source=admin\"", page);
        Assert.Contains("<span class=\"button review-step\" aria-disabled=\"true\">Previous</span>", page);
        Assert.Contains($"data-review-previous href=\"/admin/review/{First}?source=admin\"",
            await admin.GetStringAsync($"/admin/review/{Second}?source=admin"));

        var id = Assert.Single(await DraftIds(harness, First));
        var approved = Location(await AdminAiReviewTests.PostForm(admin, $"/admin/review/{First}/approve/{id}?source=admin", []));
        Assert.StartsWith($"/admin/review/{Second}?source=admin&receipt=", approved);
        Assert.Contains("Draft approved.", await admin.GetStringAsync(approved));

        // The last product returns to the queue with the receipt.
        var last = Assert.Single(await DraftIds(harness, Second));
        var rejected = Location(await AdminAiReviewTests.PostForm(admin, $"/admin/review/{Second}?source=admin",
            new() { ["reject"] = "yes", ["reason"] = "Fixture complete" }));
        Assert.StartsWith("/admin/review?source=admin&receipt=", rejected);
        Assert.Contains("Group rejected.", await admin.GetStringAsync(rejected));
        Assert.NotEqual(Guid.Empty, last);
    }

    [Fact]
    public async Task WS_14f_6_edit_stays_on_the_same_draft_as_its_new_revision()
    {
        using var keys = new CatalogAdminTests.AccessIssuer();
        await using var harness = await AdminAiReviewTests.OriginAsync(keys);
        using var admin = AdminAiReviewTests.Admin(harness, keys.Token());
        Assert.Equal(HttpStatusCode.Found, (await AdminAiReviewTests.PostForm(admin, "/admin/review/new", AdminAiReviewTests.ProductForm())).StatusCode);
        var id = Assert.Single(await DraftIds(harness, First));
        var edit = AdminAiReviewTests.ProductForm();
        edit["name"] = "Masala Chana Roasted";
        edit["reason"] = "Corrected the name";

        var saved = Location(await AdminAiReviewTests.PostForm(admin, $"/admin/review/{First}/edit/{id}", edit));

        var revised = Assert.Single(await DraftIds(harness, First));
        Assert.NotEqual(id, revised);
        Assert.StartsWith($"/admin/review/{First}?draft={revised}&receipt=", saved);
        Assert.Contains("Revised draft saved.", await admin.GetStringAsync(saved));
    }
}
