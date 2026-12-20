using System.Net;
using System.Text.Json;
using System.Text.Json.Nodes;
using Ahaarly.Api.Admin;
using Ahaarly.Api.Catalog;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.DependencyInjection;
using static Ahaarly.Api.Tests.AdminAiReviewTests;

namespace Ahaarly.Api.Tests;

/// <summary>Spec 35 "Check with AI": the request, Claude's answer as the server validates it,
/// and the stored record. No test here reaches Anthropic; the gateway is a fake.</summary>
public sealed class AdminAiCheckTests
{
    private const string Brand = "https://brand.example.com/masala-chana";
    private const string Shop = "https://shop.example.in/p/masala-chana";
    internal const string ShopUrl = Shop;
    private const string Second = "08901234567890";

    [Fact]
    public void AV_08_request_sends_only_product_fields_with_web_search_and_the_strict_tool()
    {
        var request = AdminAiReview.Request(CatalogFixtures.Product, "fixture-model", 16_000, 5);

        Assert.Equal("fixture-model", (string?)request["model"]);
        Assert.Equal(16_000, (int)request["max_tokens"]!);
        Assert.Equal("auto", (string?)request["tool_choice"]!["type"]);
        var tools = request["tools"]!.AsArray();
        Assert.Equal("web_search_20260318", (string?)tools[0]!["type"]);
        Assert.Equal(5, (int)tools[0]!["max_uses"]!);
        Assert.Equal(AdminAiReview.ToolName, (string?)tools[1]!["name"]);
        Assert.True((bool)tools[1]!["strict"]!);
        Assert.False((bool)tools[1]!["input_schema"]!["additionalProperties"]!);
        var message = request["messages"]!.AsArray().Single()!;
        Assert.Equal("user", (string?)message["role"]);
        var draft = JsonNode.Parse((string)message["content"]!)!.AsObject();
        Assert.Equal(CatalogFixtures.Barcode, (string?)draft["barcode"]);
        string[] allowed = ["barcode", "name", "brand", "quantity", "basis", "nutrients", "servingSize", "ingredients",
            "fssaiLicense", "source", "sourceUrl", "barcodeMatch", "labelReader"];
        Assert.All(draft.Select(field => field.Key), key => Assert.Contains(key, allowed));
        var text = request.ToJsonString();
        Assert.DoesNotContain("@", text.Replace("\"@", ""));
        Assert.Contains("Open Food Facts", (string)request["system"]!);
    }

    [Fact]
    public void AV_09_validation_keeps_only_cited_quoted_known_values_and_converts_per_serving()
    {
        var review = Review("""
            {
              "flags": [
                {"field": "kcal", "severity": "warning", "reason": "The brand page prints a higher energy value."},
                {"field": "kcal", "severity": "fatal", "reason": "Not a severity."}
              ],
              "suggestions": [
                {"field": "protein_g", "value": 20, "url": "BRAND", "quote": "Protein 20 g", "basis": "per_100g", "servingAmount": 0, "servingUnit": "none", "barcodeOnPage": "same"},
                {"field": "fiber_g", "value": 3, "url": "SHOP", "quote": "Dietary fibre 3 g per 30 g serving", "basis": "per_serving", "servingAmount": 30, "servingUnit": "g", "barcodeOnPage": "not_shown"},
                {"field": "kcal", "value": 380, "url": "https://never.example.com/page", "quote": "Energy 380 kcal", "basis": "per_100g", "servingAmount": 0, "servingUnit": "none", "barcodeOnPage": "same"},
                {"field": "fat_g", "value": 7, "url": "BRAND", "quote": " ", "basis": "per_100g", "servingAmount": 0, "servingUnit": "none", "barcodeOnPage": "same"},
                {"field": "vitamin_x", "value": 1, "url": "BRAND", "quote": "Vitamin X 1 mg", "basis": "per_100g", "servingAmount": 0, "servingUnit": "none", "barcodeOnPage": "same"},
                {"field": "sugar", "value": 200000, "url": "BRAND", "quote": "Sugar 200000 g", "basis": "per_100g", "servingAmount": 0, "servingUnit": "none", "barcodeOnPage": "same"},
                {"field": "carbs_g", "value": 50, "url": "BRAND", "quote": "Carbohydrate 50 g", "basis": "per_100ml", "servingAmount": 0, "servingUnit": "none", "barcodeOnPage": "same"},
                {"field": "protein_g", "value": 21, "url": "BRAND", "quote": "Protein 21 g", "basis": "per_100g", "servingAmount": 0, "servingUnit": "none", "barcodeOnPage": "same"},
                {"field": "fat_g", "value": 6, "url": "SHOP", "quote": "Fat 6 g", "basis": "per_100g", "servingAmount": 0, "servingUnit": "none", "barcodeOnPage": "same"},
                {"field": "carbs_g", "value": 50, "url": "https://world.openfoodfacts.org/product/1", "quote": "Carbohydrate 50 g", "basis": "per_100g", "servingAmount": 0, "servingUnit": "none", "barcodeOnPage": "same"}
              ],
              "identity": {"sameProduct": "yes", "reason": "Same name, brand and pack size."}
            }
            """);
        string[] searched = [Brand, Shop, "https://world.openfoodfacts.org/product/1"];

        var result = AdminAiReview.Validate(CatalogFixtures.Product, review, searched.ToHashSet());

        var flag = Assert.Single(result.Flags);
        Assert.Equal(("kcal", "warning"), (flag.Field, flag.Severity));
        Assert.Equal(2, result.Suggestions.Length);
        var protein = result.Suggestions[0];
        Assert.Equal(("protein_g", 20m, "differs", 18m), (protein.Field, protein.Value, protein.Kind, protein.Current));
        Assert.Null(protein.Conversion);
        var fibre = result.Suggestions[1];
        Assert.Equal(("fiber_g", 10m, "fill"), (fibre.Field, fibre.Value, fibre.Kind));
        Assert.Equal("3 g per serving of 30 g = 10 g per 100 g", fibre.Conversion);
        Assert.Equal("yes", result.Identity.SameProduct);
        // One bad flag and seven bad suggestions; the unchanged fat value only confirms the draft.
        Assert.Equal(8, result.Dropped);
    }

    [Fact]
    public void AV_12_unusable_answers_have_a_plain_reason()
    {
        Assert.Equal("Claude declined to check this draft.", AdminAiReview.Unusable(Reply(null, stop: "refusal")));
        Assert.Equal("The check paused before it finished. Try again.", AdminAiReview.Unusable(Reply(null, stop: "pause_turn")));
        Assert.Equal("Claude did not return a review.", AdminAiReview.Unusable(Reply(null)));
        Assert.Null(AdminAiReview.Unusable(Reply(EmptyReview)));
    }

    [Fact]
    public void AV_18_one_check_at_a_time_per_operator()
    {
        var locks = new AdminAiLocks();
        Assert.True(locks.TryEnter(Operator));
        Assert.False(locks.TryEnter(Operator.ToUpperInvariant()));
        Assert.True(locks.TryEnter("second@example.com"));
        locks.Exit(Operator);
        Assert.True(locks.TryEnter(Operator));
    }

    [Fact]
    public async Task AV_12_AV_17_AV_20_AV_21_check_stores_a_record_and_never_changes_the_draft()
    {
        using var keys = new CatalogAdminTests.AccessIssuer();
        var anthropic = new FakeAnthropic();
        var config = Configured();
        config["AdminAi:DailyChecks"] = "2";
        config["AdminAi:Prices:fixture-model:InputPerMillion"] = "4";
        config["AdminAi:Prices:fixture-model:OutputPerMillion"] = "20";
        config["AdminAi:Prices:fixture-model:SearchesPerThousand"] = "10";
        await using var harness = await OriginAsync(keys, config, anthropic.Register);
        using var admin = AdminAiReviewTests.Admin(harness, keys.Token());
        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, Settings, SaveKey())).StatusCode);
        var draft = await NewDraftAsync(harness, admin, ProductForm());
        var page = "/admin/review/" + CatalogFixtures.Barcode;
        var check = $"{page}/check/{draft.Id}";
        Assert.Contains("2 checks left today", await admin.GetStringAsync(page));

        anthropic.Review = _ => Task.FromResult(Reply(null, stop: "refusal"));
        await AssertFailedAsync(admin, check, "Claude declined to check this draft.");
        anthropic.Review = _ => throw new AdminAiFailure("Anthropic is unavailable right now. Try again.");
        await AssertFailedAsync(admin, check, "Anthropic is unavailable right now. Try again.");
        anthropic.Review = _ => throw new TaskCanceledException();
        await AssertFailedAsync(admin, check, "The check took longer than 90 seconds and was stopped.");
        Assert.Contains("2 checks left today", await admin.GetStringAsync(page));

        anthropic.Review = _ => Task.FromResult(Reply(Review("""
            {"flags": [], "suggestions": [
              {"field": "protein_g", "value": 20, "url": "BRAND", "quote": "<script>alert(1)</script> Protein 20 g", "basis": "per_100g", "servingAmount": 0, "servingUnit": "none", "barcodeOnPage": "same"}
            ], "identity": {"sameProduct": "yes", "reason": "Same pack."}}
            """)));
        using (var done = await PostForm(admin, check, []))
        {
            Assert.Equal(HttpStatusCode.Found, done.StatusCode);
            Assert.Contains("AI check finished.", await admin.GetStringAsync(done.Headers.Location!.ToString()));
        }
        var html = await admin.GetStringAsync(page);
        Assert.Contains("data-ai-suggestion", html);
        Assert.Contains("&lt;script&gt;alert(1)&lt;/script&gt; Protein 20 g", html);
        Assert.DoesNotContain("<script>alert(1)", html);
        Assert.Contains("1 check left today", html);
        Assert.Contains("data-ai-identity", html);

        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, check, [])).StatusCode);
        using (var capped = await PostForm(admin, check, []))
        {
            Assert.Equal((HttpStatusCode)429, capped.StatusCode);
            Assert.Contains(WebUtility.HtmlEncode("You have used today's 2 checks."), await capped.Content.ReadAsStringAsync());
        }

        Assert.All(anthropic.ReviewKeys, key => Assert.Equal(OperatorKey, key));
        await using var scope = harness.Factory.Services.CreateAsyncScope();
        var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
        var pending = Assert.Single(await db.Drafts.AsNoTracking().Where(row => row.ReviewedAt == null).ToListAsync());
        Assert.Equal((draft.Id, draft.Document), (pending.Id, pending.Document));
        var checks = await db.AiChecks.AsNoTracking().OrderBy(row => row.CheckedAt).ThenBy(row => row.Id).ToListAsync();
        Assert.Equal(["failed", "failed", "failed", "ok", "ok"], checks.Select(row => row.Outcome));
        var ok = checks[3];
        Assert.Equal((Operator, "fixture-model", draft.Id), (ok.Operator, ok.Model, ok.DraftId));
        Assert.Equal((1200L, 300L, 1), (ok.InputTokens, ok.OutputTokens, ok.Searches));
        Assert.Equal(0.0208m, ok.CostEstimate);
        Assert.Equal(5, await db.Audit.CountAsync(row => row.Action == "ai_check"));
        var stored = string.Join("\n", checks.Select(row => row.Result + row.Failure)) +
            string.Join("\n", await db.Audit.AsNoTracking().Select(row => row.Reason + row.After).ToListAsync());
        Assert.DoesNotContain(KeySuffix, stored);
        Assert.DoesNotContain("web_search_tool_result", stored);
        Assert.NotNull((await db.AiKeys.AsNoTracking().SingleAsync()).LastUsedAt);
    }

    [Fact]
    public async Task AV_06_AV_11_queue_shows_check_state_and_next_unchecked_skips_checked_groups()
    {
        using var keys = new CatalogAdminTests.AccessIssuer();
        var anthropic = new FakeAnthropic { Review = _ => Task.FromResult(Reply(EmptyReview)) };
        await using var harness = await OriginAsync(keys, Configured(), anthropic.Register);
        using var admin = AdminAiReviewTests.Admin(harness, keys.Token());
        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, Settings, SaveKey())).StatusCode);
        var first = await NewDraftAsync(harness, admin, ProductForm());
        var other = ProductForm();
        other["barcode"] = Second;
        other["name"] = "Roasted Makhana";
        var second = await NewDraftAsync(harness, admin, other);

        var queue = await admin.GetStringAsync("/admin/review");
        Assert.Contains("data-next-unchecked", queue);
        Assert.Contains("Not checked", queue);

        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, $"/admin/review/{first.Barcode}/check/{first.Id}", [])).StatusCode);
        Assert.EndsWith("/admin/review/" + second.Barcode, Path(await admin.GetAsync("/admin/review/next-unchecked")));
        Assert.Contains("Checked: 0 flag(s), 0 suggestion(s)", await admin.GetStringAsync("/admin/review"));

        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, $"/admin/review/{second.Barcode}/check/{second.Id}", [])).StatusCode);
        using (var none = await admin.GetAsync("/admin/review/next-unchecked?after=" + second.Barcode))
            Assert.Contains("No unchecked drafts in this view.", await admin.GetStringAsync(none.Headers.Location!.ToString()));

        // AV-11: a new revision makes the earlier check stale; it cannot be applied.
        var edit = ProductForm();
        edit["protein_g"] = "19";
        edit["reason"] = "Read the label again";
        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, $"/admin/review/{first.Barcode}/edit/{first.Id}", edit)).StatusCode);
        Assert.Contains("Stale check", await admin.GetStringAsync("/admin/review"));
        Assert.Contains("It is stale and cannot be applied.", await admin.GetStringAsync("/admin/review/" + first.Barcode));
        Assert.EndsWith("/admin/review/" + first.Barcode, Path(await admin.GetAsync("/admin/review/next-unchecked?after=" + second.Barcode)));
        using var old = await PostForm(admin, $"/admin/review/{first.Barcode}/check/{first.Id}", []);
        Assert.Equal(HttpStatusCode.NotFound, old.StatusCode);
    }

    [Fact]
    public async Task AV_11_17_21_duplicate_and_uncertain_check_identity_never_dispatch_twice()
    {
        using var keys = new CatalogAdminTests.AccessIssuer();
        var anthropic = new FakeAnthropic { Review = _ => Task.FromResult(Reply(EmptyReview)) };
        await using var harness = await OriginAsync(keys, Configured(), anthropic.Register);
        using var admin = AdminAiReviewTests.Admin(harness, keys.Token());
        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, Settings, SaveKey())).StatusCode);
        var draft = await NewDraftAsync(harness, admin, ProductForm());
        var page = "/admin/review/" + draft.Barcode;
        var path = $"{page}/check/{draft.Id}";
        var html = await admin.GetStringAsync(page);
        var requestId = System.Text.RegularExpressions.Regex.Match(html, "name=\"requestId\" value=\"([^\"]+)\"").Groups[1].Value;
        Assert.True(Guid.TryParse(requestId, out var id));
        var form = new Dictionary<string, string> { ["requestId"] = requestId };
        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, path, form)).StatusCode);
        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, path, form)).StatusCode);
        Assert.Single(anthropic.Requests);
        await using (var scope = harness.Factory.Services.CreateAsyncScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var receipt = await db.AiChecks.SingleAsync();
            Assert.Equal(id, receipt.Id);
            Assert.Equal("ok", receipt.Outcome);
            var uncertain = Guid.CreateVersion7();
            db.AiChecks.Add(new AdminAiCheck { Id = uncertain, DraftId = draft.Id, Barcode = draft.Barcode,
                Operator = Operator, CheckedAt = receipt.CheckedAt.AddSeconds(1), Model = "fixture-model",
                Outcome = "pending" });
            await db.SaveChangesAsync();
            form["requestId"] = uncertain.ToString("D");
        }
        Assert.Equal(HttpStatusCode.Conflict, (await PostForm(admin, path, form)).StatusCode);
        Assert.Contains("no confirmed result", await admin.GetStringAsync(page));
        Assert.Contains("Check outcome uncertain", await admin.GetStringAsync("/admin/review"));
        Assert.Single(anthropic.Requests);
        Assert.Equal(HttpStatusCode.BadRequest, (await PostForm(admin, path,
            new() { ["requestId"] = "invalid" })).StatusCode);
    }

    internal static readonly JsonElement EmptyReview = Review("""
        {"flags": [], "suggestions": [], "identity": {"sameProduct": "unsure", "reason": "No page showed the pack."}}
        """);

    internal static JsonElement Review(string json) =>
        JsonDocument.Parse(json.Replace("\"BRAND\"", $"\"{Brand}\"").Replace("\"SHOP\"", $"\"{Shop}\"")).RootElement.Clone();

    /// <summary>A Messages API response in the shape the gateway reads, with two searched pages.</summary>
    internal static AiReply Reply(JsonElement? review, string stop = "tool_use")
    {
        var content = new JsonArray
        {
            new JsonObject { ["type"] = "server_tool_use", ["id"] = "srvtoolu_1", ["name"] = "web_search" },
            new JsonObject
            {
                ["type"] = "web_search_tool_result",
                ["content"] = new JsonArray(
                    new JsonObject { ["type"] = "web_search_result", ["url"] = Brand, ["title"] = "Brand page" },
                    new JsonObject { ["type"] = "web_search_result", ["url"] = Shop, ["title"] = "Shop page" }),
            },
        };
        if (review is { } input)
            content.Add(new JsonObject
            {
                ["type"] = "tool_use", ["id"] = "toolu_1", ["name"] = AdminAiReview.ToolName,
                ["input"] = JsonNode.Parse(input.GetRawText()),
            });
        var message = new JsonObject
        {
            ["stop_reason"] = stop,
            ["content"] = content,
            ["usage"] = new JsonObject
            {
                ["input_tokens"] = 1000, ["cache_read_input_tokens"] = 200, ["output_tokens"] = 300,
                ["server_tool_use"] = new JsonObject { ["web_search_requests"] = 1 },
            },
        };
        return AdminAiReview.Parse(JsonSerializer.SerializeToElement(message));
    }

    private static async Task<CatalogDraft> NewDraftAsync(TestOrigin harness, HttpClient admin, Dictionary<string, string> form)
    {
        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, "/admin/review/new", form)).StatusCode);
        await using var scope = harness.Factory.Services.CreateAsyncScope();
        var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
        var barcode = form["barcode"].PadLeft(14, '0');
        return await db.Drafts.AsNoTracking().SingleAsync(row => row.Barcode == barcode && row.ReviewedAt == null);
    }

    private static async Task AssertFailedAsync(HttpClient admin, string check, string reason)
    {
        using var failed = await PostForm(admin, check, []);
        Assert.Equal(HttpStatusCode.Found, failed.StatusCode);
        var html = await admin.GetStringAsync(failed.Headers.Location!.ToString());
        Assert.Contains("The AI check did not finish.", html);
        Assert.Contains(WebUtility.HtmlEncode(reason), html);
    }

    private static string Path(HttpResponseMessage response)
    {
        using (response)
        {
            Assert.Equal(HttpStatusCode.Found, response.StatusCode);
            var location = response.Headers.Location!.ToString();
            return location.Split('?')[0];
        }
    }
}

public sealed class AdminAiApplyTests
{
    private const string Brand = "https://brand.example.com/masala-chana";
    private static readonly string Page = "/admin/review/" + CatalogFixtures.Barcode;

    private static JsonElement TwoValues(string identity) => AdminAiCheckTests.Review($$$"""
        {"flags": [{"field": "kcal", "severity": "info", "reason": "Energy matches the brand page."}],
         "suggestions": [
          {"field": "protein_g", "value": 20, "url": "BRAND", "quote": "Protein 20 g", "basis": "per_100g", "servingAmount": 0, "servingUnit": "none", "barcodeOnPage": "same"},
          {"field": "fiber_g", "value": 0.9, "url": "SHOP", "quote": "Fibre 0.9 g per 30 g", "basis": "per_serving", "servingAmount": 30, "servingUnit": "g", "barcodeOnPage": "not_shown"}
         ], "identity": {"sameProduct": "{{{identity}}}", "reason": "Checked name, brand and size."}}
        """);

    private static Task<(TestOrigin Harness, HttpClient Admin, CatalogDraft Draft, AdminAiCheck Check)> CheckedAsync(
        CatalogAdminTests.AccessIssuer keys, string identity) => CheckedWithAsync(keys, TwoValues(identity));

    private static async Task<(TestOrigin Harness, HttpClient Admin, CatalogDraft Draft, AdminAiCheck Check)> CheckedWithAsync(
        CatalogAdminTests.AccessIssuer keys, JsonElement review)
    {
        var anthropic = new FakeAnthropic { Review = _ => Task.FromResult(AdminAiCheckTests.Reply(review)) };
        var harness = await OriginAsync(keys, Configured(), anthropic.Register);
        var admin = AdminAiReviewTests.Admin(harness, keys.Token());
        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, Settings, SaveKey())).StatusCode);
        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, "/admin/review/new", ProductForm())).StatusCode);
        await using var scope = harness.Factory.Services.CreateAsyncScope();
        var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
        var draft = await db.Drafts.AsNoTracking().SingleAsync(row => row.ReviewedAt == null);
        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, $"{Page}/check/{draft.Id}", [])).StatusCode);
        var check = await db.AiChecks.AsNoTracking().SingleAsync();
        return (harness, admin, draft, check);
    }

    private static Task<HttpResponseMessage> ApplyAsync(HttpClient admin, Guid check, params string[] fields)
    {
        var pairs = fields.Select(field => new KeyValuePair<string, string>(field.Contains('=') ? field.Split('=')[0] : "apply",
            field.Contains('=') ? field.Split('=')[1] : field)).ToList();
        var request = new HttpRequestMessage(HttpMethod.Post, $"{Page}/apply/{check}") { Content = new FormUrlEncodedContent(pairs) };
        request.Headers.Add("Origin", "https://ahaarly.com");
        return admin.SendAsync(request);
    }

    [Fact]
    public async Task AV_13_AV_16_apply_selected_creates_a_revision_with_field_sources_and_never_approves()
    {
        using var keys = new CatalogAdminTests.AccessIssuer();
        var (harness, admin, draft, check) = await CheckedAsync(keys, "yes");
        await using var _ = harness;
        using var __ = admin;

        var html = await admin.GetStringAsync(Page);
        Assert.Contains("data-ai-apply", html);
        Assert.Contains("name=\"apply\" value=\"0\" aria-label", html);
        Assert.DoesNotContain("checked aria-label", html);
        Assert.DoesNotContain("data-ai-same-product", html);

        using (var applied = await ApplyAsync(admin, check.Id, "0"))
        {
            Assert.Equal(HttpStatusCode.Found, applied.StatusCode);
            Assert.Contains("applied as a new draft revision", await admin.GetStringAsync(applied.Headers.Location!.ToString()));
        }
        using (var again = await ApplyAsync(admin, check.Id, "1"))
            Assert.Equal(HttpStatusCode.Conflict, again.StatusCode);

        Guid revisionId;
        await using (var scope = harness.Factory.Services.CreateAsyncScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var revision = await db.Drafts.AsNoTracking().SingleAsync(row => row.ReviewedAt == null);
            revisionId = revision.Id;
            Assert.NotEqual(draft.Id, revision.Id);
            Assert.Equal("AI check: 1 field from cited pages", revision.Reason);
            var product = ProductRules.Read(revision.Document);
            Assert.Equal(20m, product.Nutrients!["protein_g"]);
            Assert.False(product.Nutrients.ContainsKey("fiber_g"));
            var source = Assert.Single(product.FieldSources!);
            Assert.Equal("protein_g", source.Key);
            Assert.Equal(Brand, source.Value.Url);
            Assert.Matches(@"^\d{4}-\d{2}-\d{2}$", source.Value.AppliedOn);
            Assert.Empty(await db.Products.ToListAsync());
            var stored = await db.AiChecks.AsNoTracking().SingleAsync();
            Assert.Equal(1, stored.Applied);
            Assert.NotNull(stored.AppliedAt);
            Assert.Contains(await db.Audit.AsNoTracking().Where(row => row.Action == "update_draft").Select(row => row.Reason).ToListAsync(),
                reason => reason == "AI check: 1 field from cited pages");
        }
        Assert.Contains("data-field-source=\"protein_g\"", await admin.GetStringAsync(Page));

        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, $"{Page}/approve/{revisionId}", [])).StatusCode);
        await using (var scope = harness.Factory.Services.CreateAsyncScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var published = ProductRules.Read((await db.Products.AsNoTracking().SingleAsync()).Document);
            Assert.Equal(Brand, published.FieldSources!["protein_g"].Url);
            Assert.Contains("\"fieldSources\":{\"protein_g\":{\"url\":", JsonSerializer.Serialize(published, new JsonSerializerOptions(JsonSerializerDefaults.Web)));
        }
    }

    [Fact]
    public async Task AV_15_values_from_a_page_that_may_show_another_product_need_the_tick()
    {
        using var keys = new CatalogAdminTests.AccessIssuer();
        var (harness, admin, _, check) = await CheckedAsync(keys, "unsure");
        await using var _h = harness;
        using var _a = admin;

        var html = await admin.GetStringAsync(Page);
        Assert.Contains("data-ai-same-product", html);
        Assert.Contains("value=\"0\" aria-label=\"Apply Protein\" disabled", html);
        using (var refused = await ApplyAsync(admin, check.Id, "0", "1"))
        {
            Assert.Equal(HttpStatusCode.BadRequest, refused.StatusCode);
            Assert.Contains("may come from a different product", await refused.Content.ReadAsStringAsync());
        }
        using (var none = await ApplyAsync(admin, check.Id))
            Assert.Equal(HttpStatusCode.BadRequest, none.StatusCode);
        using (var outside = await ApplyAsync(admin, check.Id, "7", "sameProduct=yes"))
            Assert.Equal(HttpStatusCode.BadRequest, outside.StatusCode);

        using (var ticked = await ApplyAsync(admin, check.Id, "0", "1", "sameProduct=yes"))
            Assert.Equal(HttpStatusCode.Found, ticked.StatusCode);
        await using var scope = harness.Factory.Services.CreateAsyncScope();
        var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
        var revision = await db.Drafts.AsNoTracking().SingleAsync(row => row.ReviewedAt == null);
        Assert.Equal("AI check: 2 fields from cited pages; same product, checked by operator", revision.Reason);
        var product = ProductRules.Read(revision.Document);
        Assert.Equal(3m, product.Nutrients!["fiber_g"]);
        Assert.Equal(["fiber_g", "protein_g"], product.FieldSources!.Keys.Order());
    }

    [Fact]
    public async Task AV_11_a_check_on_an_older_revision_cannot_be_applied()
    {
        using var keys = new CatalogAdminTests.AccessIssuer();
        var (harness, admin, draft, check) = await CheckedAsync(keys, "yes");
        await using var _h = harness;
        using var _a = admin;
        var edit = ProductForm();
        edit["fat_g"] = "7";
        edit["reason"] = "Read the label again";
        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, $"{Page}/edit/{draft.Id}", edit)).StatusCode);

        using var stale = await ApplyAsync(admin, check.Id, "0");
        Assert.Equal(HttpStatusCode.Conflict, stale.StatusCode);
        Assert.Contains("stale", await stale.Content.ReadAsStringAsync());
    }

    [Fact]
    public async Task AV_11_newer_check_on_same_draft_blocks_older_result()
    {
        using var keys = new CatalogAdminTests.AccessIssuer();
        var (harness, admin, draft, check) = await CheckedAsync(keys, "yes");
        await using var _h = harness;
        using var _a = admin;
        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, $"{Page}/check/{draft.Id}", [])).StatusCode);
        Assert.Equal(HttpStatusCode.Conflict, (await ApplyAsync(admin, check.Id, "0")).StatusCode);
        await using var scope = harness.Factory.Services.CreateAsyncScope();
        var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
        Assert.Equal(draft.Id, (await db.Drafts.AsNoTracking().SingleAsync(row => row.ReviewedAt == null)).Id);
        Assert.All(await db.AiChecks.AsNoTracking().ToListAsync(), row => Assert.Null(row.AppliedAt));
        Assert.Empty(await db.Products.ToListAsync());
    }

    [Fact]
    public void AV_16_field_sources_follow_the_values_and_are_never_taken_from_input()
    {
        var cited = new FieldSource(Brand, "2026-12-15");
        var before = CatalogFixtures.Product with
        {
            Source = "web_search", SourceUrl = Brand, BarcodeMatch = null,
            Nutrients = new() { ["kcal"] = 350, ["protein_g"] = 18, ["carbs_g"] = 56, ["fat_g"] = 6, ["fiber_g"] = 3 },
            FieldSources = new() { ["fiber_g"] = cited, ["protein_g"] = cited },
        };
        var forged = new Dictionary<string, FieldSource> { ["kcal"] = new("https://forged.example.com/", "2026-01-01") };

        var revised = ProductFieldSources.Carry(before with
        {
            Nutrients = new(before.Nutrients!) { ["protein_g"] = 19 }, FieldSources = forged,
        }, before, newDraft: false);
        Assert.Equal(["fiber_g"], revised.FieldSources!.Keys);

        var webDraft = ProductFieldSources.Carry(before with { FieldSources = null }, before, newDraft: true);
        Assert.Equal(["fiber_g", "protein_g"], webDraft.FieldSources!.Keys.Order());

        var labelDraft = ProductFieldSources.Carry(before with { Source = "label_photo", SourceUrl = null, FieldSources = null },
            before, newDraft: true);
        Assert.Null(labelDraft.FieldSources);

        var added = ProductFieldSources.Carry(before with { FieldSources = forged }, null, newDraft: true,
            new Dictionary<string, FieldSource> { ["fiber_g"] = cited });
        Assert.Equal(["fiber_g"], added.FieldSources!.Keys);
    }

    private static JsonElement LinkOnly(string identity, string barcode = "same", string url = "SHOP") => AdminAiCheckTests.Review($$$"""
        {"flags": [], "suggestions": [],
         "identity": {"sameProduct": "{{{identity}}}", "reason": "Checked name, brand and size."},
         "reference": {"url": "{{{url}}}", "barcodeOnPage": "{{{barcode}}}"}}
        """);

    [Fact]
    public void AV_23_reference_must_be_a_searched_https_page_and_needs_no_quote()
    {
        var searched = new HashSet<string>(StringComparer.Ordinal) { Brand };
        var product = CatalogFixtures.Product;
        var kept = AdminAiReview.Validate(product, LinkOnly("yes", url: "BRAND"), searched);
        Assert.Equal(new AiReference(Brand, "same"), kept.Reference);
        Assert.Equal(0, kept.Dropped);

        var unsearched = AdminAiReview.Validate(product, LinkOnly("yes"), searched);
        Assert.Null(unsearched.Reference);
        Assert.Equal(1, unsearched.Dropped);

        var none = AdminAiReview.Validate(product, LinkOnly("yes", url: ""), searched);
        Assert.Null(none.Reference);
        Assert.Equal(0, none.Dropped);

        // Older stored results have no reference and still read.
        Assert.Null(AiCheckResult.Read("""{"flags":[],"suggestions":[],"identity":{"sameProduct":"yes","reason":""},"dropped":0}""")!.Reference);
        Assert.Contains("\"reference\"", AdminAiReview.ToolJson);
    }

    [Fact]
    public void AV_23_SC_07_a_label_photo_draft_may_carry_an_https_source_link()
    {
        var errors = new Dictionary<string, string>();
        var product = ProductRules.Validate(CatalogFixtures.Product with { SourceUrl = Brand }, errors);
        Assert.Empty(errors);
        Assert.Equal("label_photo", product.Source);
        Assert.Equal(Brand, product.SourceUrl);

        errors.Clear();
        ProductRules.Validate(CatalogFixtures.Product with { SourceUrl = "http://brand.example.com/p" }, errors);
        Assert.True(errors.ContainsKey("sourceUrl"));
    }

    [Fact]
    public async Task AV_23_save_as_source_link_alone_sets_the_link_and_keeps_label_photo()
    {
        using var keys = new CatalogAdminTests.AccessIssuer();
        var (harness, admin, _, check) = await CheckedWithAsync(keys, LinkOnly("yes"));
        await using var _h = harness;
        using var _a = admin;

        var html = await admin.GetStringAsync(Page);
        Assert.Contains("data-ai-source-link", html);
        Assert.Contains("name=\"sourceLink\" value=\"yes\">", html);
        Assert.Contains("This draft has no source link.", html);
        Assert.DoesNotContain("data-ai-same-product", html);

        using (var applied = await ApplyAsync(admin, check.Id, "sourceLink=yes"))
            Assert.Equal(HttpStatusCode.Found, applied.StatusCode);
        Guid revisionId;
        await using (var scope = harness.Factory.Services.CreateAsyncScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var revision = await db.Drafts.AsNoTracking().SingleAsync(row => row.ReviewedAt == null);
            revisionId = revision.Id;
            var product = ProductRules.Read(revision.Document);
            Assert.Equal("label_photo", product.Source);
            Assert.Equal(AdminAiCheckTests.ShopUrl, product.SourceUrl);
            Assert.Null(product.FieldSources);
            Assert.Equal($"AI check: 0 fields from cited pages; source link set to {AdminAiCheckTests.ShopUrl}", revision.Reason);
            Assert.Equal(1, (await db.AiChecks.AsNoTracking().SingleAsync()).Applied);
        }

        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, $"{Page}/approve/{revisionId}", [])).StatusCode);
        await using (var scope = harness.Factory.Services.CreateAsyncScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var published = ProductRules.Read((await db.Products.AsNoTracking().SingleAsync()).Document);
            Assert.Equal("label_photo", published.Source);
            Assert.Equal(AdminAiCheckTests.ShopUrl, published.SourceUrl);
        }
    }

    [Fact]
    public async Task AV_23_AV_15_a_link_from_a_page_that_may_show_another_product_needs_the_tick()
    {
        using var keys = new CatalogAdminTests.AccessIssuer();
        var (harness, admin, _, check) = await CheckedWithAsync(keys, LinkOnly("yes", barcode: "different"));
        await using var _h = harness;
        using var _a = admin;

        var html = await admin.GetStringAsync(Page);
        Assert.Contains("data-ai-same-product", html);
        Assert.Contains("name=\"sourceLink\" value=\"yes\" disabled>", html);
        using (var refused = await ApplyAsync(admin, check.Id, "sourceLink=yes"))
            Assert.Equal(HttpStatusCode.BadRequest, refused.StatusCode);
        using (var nothing = await ApplyAsync(admin, check.Id))
            Assert.Equal(HttpStatusCode.BadRequest, nothing.StatusCode);
        using (var ticked = await ApplyAsync(admin, check.Id, "sourceLink=yes", "sameProduct=yes"))
            Assert.Equal(HttpStatusCode.Found, ticked.StatusCode);
        await using var scope = harness.Factory.Services.CreateAsyncScope();
        var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
        var revision = await db.Drafts.AsNoTracking().SingleAsync(row => row.ReviewedAt == null);
        Assert.EndsWith("; same product, checked by operator", revision.Reason);
    }
}
