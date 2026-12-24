using System.Diagnostics;
using System.IdentityModel.Tokens.Jwt;
using System.Net;
using System.Net.Http.Headers;
using System.Net.Http.Json;
using System.Security.Claims;
using System.Security.Cryptography;
using System.Text.Json;
using Ahaarly.Api.Catalog;
using Microsoft.AspNetCore.Hosting.Server;
using Microsoft.AspNetCore.Hosting.Server.Features;
using Microsoft.AspNetCore.Mvc.Testing;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.DependencyInjection;
using Microsoft.Extensions.Configuration;
using Microsoft.IdentityModel.Tokens;

namespace Ahaarly.Api.Tests;

public sealed class CatalogAdminTests
{
    private const string Operator = "operator@example.com";
    private const string Issuer = "https://catalog-test.cloudflareaccess.com";
    private const string Audience = "catalog-admin-test";
    private const string Origin = "https://ahaarly.com";
    private const string ProductUrl = "/api/v1/catalog/products/1234567890128";
    private const string EditUrl = "/admin/catalog/" + CatalogFixtures.Barcode;
    private const string ReviewUrl = "/admin/review/" + CatalogFixtures.Barcode;

    [Fact]
    public async Task OB_L5_ranked_misses_are_protected_and_open_evidence_drafts()
    {
        using var keys = new AccessIssuer();
        using var google = new TestGoogleIssuer();
        await using var harness = await OriginAsync(keys, google);
        using var admin = Admin(harness, keys.Token());
        using var phone = await PhoneAsync(harness, google);
        using var anonymous = harness.Factory.CreateClient(new WebApplicationFactoryClientOptions { AllowAutoRedirect = false });
        using var outsider = Admin(harness, keys.Token("outsider@example.com"));
        Assert.Equal(HttpStatusCode.Unauthorized, (await anonymous.GetAsync("/admin/catalog-demand")).StatusCode);
        Assert.Equal(HttpStatusCode.Forbidden, (await outsider.GetAsync("/admin/catalog-demand")).StatusCode);
        Assert.Equal(HttpStatusCode.NotFound, (await phone.GetAsync(ProductUrl)).StatusCode);
        Assert.Equal(HttpStatusCode.NotFound, (await phone.GetAsync(ProductUrl)).StatusCode);
        Assert.Equal(HttpStatusCode.BadRequest, (await phone.GetAsync("/api/v1/catalog/products/invalid")).StatusCode);
        var html = await admin.GetStringAsync("/admin/catalog-demand");
        Assert.Contains("/admin/review/new?barcode=" + CatalogFixtures.Barcode, html);
        Assert.Contains("<td>2</td>", html);
        Assert.Contains("Showing 1 of 1 matching products", html);
        Assert.Contains("Filter catalog demand by status", html);
        Assert.Contains("/admin/catalog-demand?status=unlisted", html);
        Assert.Contains("/admin/review/new?barcode=" + CatalogFixtures.Barcode, await admin.GetStringAsync("/admin/catalog-demand?status=unlisted"));
        Assert.Contains("No unresolved products match this status.", await admin.GetStringAsync("/admin/catalog-demand?status=pending"));
        Assert.Contains("No unresolved products match this status.", await admin.GetStringAsync("/admin/catalog-demand?status=retired"));
        Assert.Contains("/admin/review/new?barcode=" + CatalogFixtures.Barcode, await admin.GetStringAsync("/admin/catalog-demand?status=unknown"));
        Assert.DoesNotContain("user@example.com", html);
        var draft = await admin.GetStringAsync("/admin/review/new?barcode=" + CatalogFixtures.Barcode);
        Assert.Contains("value=\"" + CatalogFixtures.Barcode + "\"", draft);
        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, "/admin/catalog/new", ProductForm())).StatusCode);
        Assert.DoesNotContain("/admin/review/new?barcode=" + CatalogFixtures.Barcode,
            await admin.GetStringAsync("/admin/catalog-demand"));
    }

    [Fact]
    public async Task WS_03_WS_07_admin_shell_has_one_current_item_and_private_headers()
    {
        using var keys = new AccessIssuer();
        using var google = new TestGoogleIssuer();
        await using var harness = await OriginAsync(keys, google);
        using var admin = Admin(harness, keys.Token());
        foreach (var path in new[] { "/admin", "/admin/catalog", "/admin/catalog/new", "/admin/review",
            "/admin/review/new", "/admin/reports", "/admin/account-deletions", "/admin/learning" })
        {
            using var response = await admin.GetAsync(path);
            response.EnsureSuccessStatusCode();
            Assert.Contains("noindex", response.Headers.GetValues("X-Robots-Tag"));
            var csp = response.Headers.GetValues("Content-Security-Policy").Single();
            Assert.Contains("default-src 'none'", csp);
            Assert.Contains("font-src 'self'", csp);
            Assert.Contains("img-src 'self'", csp);
            var html = await response.Content.ReadAsStringAsync();
            Assert.Single(System.Text.RegularExpressions.Regex.Matches(html, "aria-current=\"page\"").Cast<System.Text.RegularExpressions.Match>());
            Assert.Contains("aria-label=\"Admin\"", html);
            Assert.Contains("class=\"status-bar\"", html);
            Assert.Contains("class=\"band\"", html);
            Assert.Contains("script-src 'self'", csp);
            Assert.Matches("<script src=\"/assets/catalog-admin-actions\\.js\\?v=\\d+\" defer></script>", html);
            Assert.Matches("<link rel=\"stylesheet\" href=\"/assets/catalog-admin\\.css\\?v=\\d+\">", html);
            Assert.Matches("admin-icons\\.svg\\?v=\\d+#", html);
            Assert.Single(System.Text.RegularExpressions.Regex.Matches(html, "<script\\b").Cast<System.Text.RegularExpressions.Match>());
        }
        var actions = await admin.GetStringAsync("/assets/catalog-admin-actions.js");
        Assert.Contains("requestSubmit", actions);
        var css = await admin.GetStringAsync("/assets/catalog-admin.css");
        Assert.Contains("tokens.css", css);
        Assert.DoesNotMatch("#[0-9a-fA-F]{3,8}\\b", css);
        var sprite = await admin.GetStringAsync("/assets/admin-icons.svg");
        var manifest = await admin.GetFromJsonAsync<JsonElement>("/assets/admin-icons.json");
        foreach (var role in manifest.GetProperty("roles").EnumerateArray())
            Assert.Contains($"id=\"{role.GetString()}\"", sprite);
    }

    [Fact]
    public async Task UC_04_UC_06_admin_icons_exist_and_the_account_menu_names_the_operator()
    {
        using var keys = new AccessIssuer();
        using var google = new TestGoogleIssuer();
        await using var harness = await OriginAsync(keys, google);
        using var admin = Admin(harness, keys.Token());
        var sprite = await admin.GetStringAsync("/assets/admin-icons.svg");
        var manifest = await admin.GetFromJsonAsync<JsonElement>("/assets/admin-icons.json");
        var roles = manifest.GetProperty("roles").EnumerateArray().Select(role => role.GetString()!).ToHashSet();
        foreach (var path in new[] { "/admin", "/admin/catalog", "/admin/catalog/new", "/admin/review",
            "/admin/reports", "/admin/account-deletions", "/admin/learning" })
        {
            var html = await admin.GetStringAsync(path);
            foreach (System.Text.RegularExpressions.Match use in
                System.Text.RegularExpressions.Regex.Matches(html, "admin-icons\\.svg(?:\\?v=\\d+)?#([a-z0-9_]+)"))
            {
                var name = use.Groups[1].Value;
                Assert.Contains(name, roles);
                Assert.Contains($"id=\"{name}\"", sprite);
            }
            var sidebar = html[html.IndexOf("aria-label=\"Admin\"", StringComparison.Ordinal)..html.IndexOf("</nav>", StringComparison.Ordinal)];
            var navIcons = System.Text.RegularExpressions.Regex.Matches(sidebar, "admin-icons\\.svg(?:\\?v=\\d+)?#([a-z0-9_]+)")
                .Select(match => match.Groups[1].Value).ToArray();
            Assert.Equal(navIcons.Length, navIcons.Distinct().Count());
            Assert.Contains("class=\"account-email\"", html);
            Assert.True(html.IndexOf("Back to site", StringComparison.Ordinal) < html.IndexOf("Sign out", StringComparison.Ordinal));
        }
    }

    [Fact]
    public async Task WS_07b_admin_pages_use_the_public_site_favicon()
    {
        using var keys = new AccessIssuer();
        using var google = new TestGoogleIssuer();
        await using var harness = await OriginAsync(keys, google);
        using var admin = Admin(harness, keys.Token());
        using var anonymous = harness.Factory.CreateClient(new WebApplicationFactoryClientOptions { AllowAutoRedirect = false });
        using var outsider = Admin(harness, keys.Token("outsider@example.com"));
        const string favicon = "<link rel=\"icon\" href=\"/assets/ahaarly.svg\" type=\"image/svg+xml\">";
        foreach (var route in new[] { "/admin", "/admin/catalog", "/admin/catalog/new", "/admin/review",
            "/admin/review/new", "/admin/reports", "/admin/account-deletions", "/admin/learning" })
            Assert.Contains(favicon, await admin.GetStringAsync(route));
        using var denied = await anonymous.GetAsync("/admin");
        Assert.Equal(HttpStatusCode.Unauthorized, denied.StatusCode);
        Assert.Contains(favicon, await denied.Content.ReadAsStringAsync());
        using var forbidden = await outsider.GetAsync("/admin");
        Assert.Equal(HttpStatusCode.Forbidden, forbidden.StatusCode);
        Assert.Contains(favicon, await forbidden.Content.ReadAsStringAsync());
        using var icon = await anonymous.GetAsync("/assets/ahaarly.svg");
        icon.EnsureSuccessStatusCode();
        Assert.Equal("image/svg+xml", icon.Content.Headers.ContentType?.MediaType);
        Assert.Contains("<svg", await icon.Content.ReadAsStringAsync());
    }

    [Fact]
    public async Task RSI_13_14_learning_console_is_guarded_disabled_by_default_and_never_activates()
    {
        using var keys = new AccessIssuer();
        using var google = new TestGoogleIssuer();
        await using var disabled = await OriginAsync(keys, google);
        using var disabledAdmin = Admin(disabled, keys.Token());
        Assert.Contains("Learning storage is not configured", await disabledAdmin.GetStringAsync("/admin/learning"));
        Assert.Equal(HttpStatusCode.ServiceUnavailable,
            (await PostForm(disabledAdmin, "/admin/learning/" + Guid.NewGuid(), new())).StatusCode);

        await using var keeper = new Microsoft.Data.Sqlite.SqliteConnection("Data Source=:memory:");
        await keeper.OpenAsync();
        await using var harness = await TestOrigin.CreateAsync(
            extraConfig: new Dictionary<string, string?>
            {
                ["CloudflareAccess:Issuer"] = Issuer, ["CloudflareAccess:Audience"] = Audience,
                ["Admin:AllowedEmails"] = Operator, ["Admin:Origin"] = Origin
            }, documentRetriever: keys.Retriever, googleIssuer: google,
            configureServices: services => services.AddDbContext<Ahaarly.Api.Learning.LearningDraftDb>(
                options => options.UseSqlite(keeper)));
        using var scope = harness.Factory.Services.CreateScope();
        var db = scope.ServiceProvider.GetRequiredService<Ahaarly.Api.Learning.LearningDraftDb>();
        await db.Database.EnsureCreatedAsync();
        var candidate = Ahaarly.Api.Learning.LearningCandidate.Create(Ahaarly.Api.Learning.LearningSkill.FoodProposal,
            Ahaarly.Api.Learning.LearningTrigger.MissingInput, new(new DateOnly(2026, 12, 12), 1, 1),
            Ahaarly.Api.Learning.LearningEvidence.Synthetic(Ahaarly.Api.Learning.SyntheticFixture.MissingServing));
        var receipt = await new Ahaarly.Api.Learning.LearningDraftStore(db).SubmitAsync(candidate);
        var url = "/admin/learning/" + receipt.CandidateId;
        using var admin = Admin(harness, keys.Token());
        using var anonymous = harness.Factory.CreateClient(new WebApplicationFactoryClientOptions { AllowAutoRedirect = false });
        using var outsider = Admin(harness, keys.Token("outsider@example.com"));
        Assert.Equal(HttpStatusCode.Unauthorized, (await anonymous.GetAsync(url)).StatusCode);
        Assert.Equal(HttpStatusCode.Forbidden, (await outsider.GetAsync(url)).StatusCode);
        Assert.Contains(receipt.CandidateId.ToString(), await admin.GetStringAsync("/admin/learning"));
        var emptyMonitoring = await admin.GetStringAsync("/admin/learning");
        Assert.Contains("Review-only learning", emptyMonitoring);
        Assert.Contains("candidate(s) on this page", emptyMonitoring);
        Assert.Contains("Regression monitoring", emptyMonitoring);
        Assert.Contains("No monitoring records yet", emptyMonitoring);
        var now = db.Now();
        var baseline = new Ahaarly.Api.Learning.LearningMetricCohort(
            candidate.Skill, candidate.BaseVersion, 1, now.AddDays(-2), now.AddDays(-1),
            100, 90, 85, 50, 45, 5, 5, 20, 15, 3, 0, 0, 0, 1m, 1000);
        var current = baseline with
        {
            Version = candidate.BaseVersion with { PromptRevision = 2 },
            From = now.AddDays(-1), Until = now, DuplicateWrites = 1
        };
        var monitoring = await new Ahaarly.Api.Learning.LearningMonitoringStore(db).RecordAsync(
            new(baseline, current, new(100, 10, TimeSpan.FromDays(2), 0.05m, 0.1m, 2000)));
        Assert.Equal(Ahaarly.Api.Learning.LearningMonitoringStatus.Recorded, monitoring.Status);
        var monitored = await admin.GetStringAsync("/admin/learning");
        Assert.Contains("SafetyBreach", monitored);
        Assert.Contains("Persistent worker restriction: <strong>Paused</strong>", monitored);
        Assert.Contains("review rollback with the operator", monitored);
        Assert.Contains("100 / 100", monitored);
        Assert.DoesNotContain("No monitoring records yet", monitored);
        Assert.Equal(HttpStatusCode.Unauthorized, (await anonymous.GetAsync("/admin/learning")).StatusCode);
        Assert.Equal(HttpStatusCode.Forbidden, (await outsider.GetAsync("/admin/learning")).StatusCode);
        var detail = await admin.GetStringAsync(url);
        Assert.Contains("Proposed guidance", detail);
        Assert.Contains("Candidate review", detail);
        Assert.Contains("Approval and runtime activation remain unavailable", detail);
        Assert.Contains("Approval is unavailable", detail);
        Assert.Contains("No evaluation yet", detail);
        var evidence = new Ahaarly.Api.Learning.EvaluationEvidence(candidate.Fingerprint, candidate.BaseVersion,
            1, 1, db.Now(), new[] { new Ahaarly.Api.Learning.EvaluationCase(101,
                Ahaarly.Api.Learning.EvaluationArea.Target, false, true) }, 0, 2);
        // Synthetic persistence fixture, not proof of a complete passing evaluation.
        var evaluation = new Ahaarly.Api.Learning.LearningEvaluationRow(receipt.CandidateId,
            Ahaarly.Api.Learning.LearningEvaluationRunner.RunKey(candidate, 1, 1), 1, evidence,
            new Ahaarly.Api.Learning.EvaluationEligibility(null, 1, 1),
            new Ahaarly.Api.Learning.EvaluationPolicy(1, 1, 2, 1, 1m, 1000, TimeSpan.FromDays(1)));
        db.Evaluations.Add(evaluation);
        await db.SaveChangesAsync();
        detail = await admin.GetStringAsync(url);
        Assert.Contains("Invalid or stale evaluation provenance", detail);
        Assert.DoesNotContain("Passed offline gate", detail);
        Assert.Contains("Evaluation history", detail);
        Assert.Contains("Approval is unavailable", detail);
        var form = new Dictionary<string, string>
        {
            ["action"] = "approve", ["reason"] = "InsufficientEvidence", ["confirm"] = "yes",
            ["fingerprint"] = candidate.Fingerprint, ["version"] = "1", ["evaluation"] = evaluation.Id.ToString()
        };
        Assert.Equal(HttpStatusCode.Conflict, (await PostForm(admin, url, form)).StatusCode);
        form["action"] = "request-changes";
        Assert.Equal(HttpStatusCode.Forbidden, (await PostForm(admin, url, form, "https://other.example")).StatusCode);
        Assert.Equal(HttpStatusCode.Forbidden, (await PostForm(admin, url, form, null)).StatusCode);
        form["evaluation"] = Guid.NewGuid().ToString();
        Assert.Equal(HttpStatusCode.Conflict, (await PostForm(admin, url, form)).StatusCode);
        form["evaluation"] = "";
        Assert.Equal(HttpStatusCode.Conflict, (await PostForm(admin, url, form)).StatusCode);
        form["evaluation"] = evaluation.Id.ToString();
        form["reason"] = "invalid";
        Assert.Equal(HttpStatusCode.BadRequest, (await PostForm(admin, url, form)).StatusCode);
        form["reason"] = "InsufficientEvidence";
        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, url, form)).StatusCode);
        Assert.Equal(HttpStatusCode.Conflict, (await PostForm(admin, url, form)).StatusCode);
        Assert.Contains("Changes requested", await admin.GetStringAsync(url));
        var decision = await db.ReviewDecisions.AsNoTracking().SingleAsync();
        Assert.Equal(Operator, decision.Actor);
        Assert.Equal(candidate.Fingerprint, decision.Fingerprint);
        Assert.Equal(evaluation.Id, decision.EvaluationId);
        Assert.Equal(Ahaarly.Api.Learning.LearningCandidateState.Draft, (await db.Candidates.SingleAsync()).State);
    }

    [Fact]
    public async Task WS_07a_write_notices_badges_and_confirmation_pages_preserve_security()
    {
        using var keys = new AccessIssuer();
        using var google = new TestGoogleIssuer();
        await using var harness = await OriginAsync(keys, google);
        using var admin = Admin(harness, keys.Token());
        using var anonymous = harness.Factory.CreateClient(new WebApplicationFactoryClientOptions { AllowAutoRedirect = false });
        using var denied = await anonymous.GetAsync("/admin");
        Assert.Equal(HttpStatusCode.Unauthorized, denied.StatusCode);
        var refusal = await denied.Content.ReadAsStringAsync();
        Assert.Contains("problem-page", refusal);
        Assert.Contains("Sign-in required", refusal);
        Assert.DoesNotContain("aria-label=\"Admin\"", refusal);
        Assert.Contains("noindex", denied.Headers.GetValues("X-Robots-Tag"));
        Assert.Equal(HttpStatusCode.Forbidden, (await anonymous.PostAsJsonAsync("/admin/mcp", new { })).StatusCode);

        var published = await PostForm(admin, "/admin/catalog/new", ProductForm());
        Assert.StartsWith(EditUrl + "?receipt=", published.Headers.Location?.ToString());
        var detail = await admin.GetStringAsync(published.Headers.Location!);
        Assert.Contains("result-notice success", detail);
        Assert.Contains("Product published.", detail);
        Assert.DoesNotContain("Product published.", await admin.GetStringAsync(published.Headers.Location!));
        Assert.DoesNotContain("Product published.", await admin.GetStringAsync(EditUrl + "?notice=product-published"));
        Assert.Contains("tag good", detail);
        Assert.Contains("Version history", detail);
        Assert.Contains("tag good", await admin.GetStringAsync("/admin/catalog"));
        Assert.DoesNotContain("Product published.", await admin.GetStringAsync("/admin/review?notice=product-published"));
        Assert.DoesNotContain("result-notice success", await admin.GetStringAsync(EditUrl + "?notice=unknown"));
        var duplicate = await PostForm(admin, "/admin/catalog/new", ProductForm());
        Assert.Contains("No new product was published.", await admin.GetStringAsync(duplicate.Headers.Location!));

        var draft = await PostForm(admin, "/admin/review/new", ProductForm());
        Assert.Equal(HttpStatusCode.Found, draft.StatusCode);
        Assert.Contains("Draft saved to the review queue.", await admin.GetStringAsync(draft.Headers.Location!));
        var listed = await Tool(admin, "list_drafts", new { barcode = "1234567890128" });
        var id = Assert.Single(listed.GetProperty("drafts").EnumerateArray()).GetProperty("id").GetString()!;
        var review = await admin.GetStringAsync(ReviewUrl);
        Assert.Contains("tag check", review);
        Assert.Contains(ReviewUrl + "/reject", review);
        Assert.Contains(ReviewUrl + "/delete/" + id, review);
        Assert.DoesNotContain("class=\"danger\"", review);
        var delete = await admin.GetStringAsync(ReviewUrl + "/delete/" + id);
        Assert.Contains("Confirm deletion", delete);
        Assert.Contains("class=\"danger\"", delete);
        var reject = await admin.GetStringAsync(ReviewUrl + "/reject");
        Assert.Contains("Confirm rejection of all pending drafts", reject);
        Assert.Equal(HttpStatusCode.BadRequest, (await PostForm(admin, ReviewUrl, new() { ["reason"] = "Not confirmed" })).StatusCode);
        var rejected = await PostForm(admin, ReviewUrl, new() { ["reason"] = "Review fixture", ["reject"] = "yes" });
        Assert.Equal(HttpStatusCode.Found, rejected.StatusCode);
        Assert.Contains("Group rejected.", await admin.GetStringAsync(rejected.Headers.Location!));
        Assert.Contains("No drafts waiting for review.", await admin.GetStringAsync("/admin/review"));
        Assert.Equal(HttpStatusCode.NotFound, (await admin.GetAsync(ReviewUrl + "/reject")).StatusCode);
    }

    [Fact]
    public async Task WS_10_stale_draft_approval_has_an_accessible_reason_and_remains_blocked()
    {
        using var keys = new AccessIssuer();
        using var google = new TestGoogleIssuer();
        await using var harness = await OriginAsync(keys, google);
        using var admin = Admin(harness, keys.Token());
        var form = ProductForm();
        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, "/admin/catalog/new", form)).StatusCode);
        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, "/admin/review/new", ProductForm())).StatusCode);
        var listed = await Tool(admin, "list_drafts", new { barcode = "1234567890128" });
        var id = Assert.Single(listed.GetProperty("drafts").EnumerateArray()).GetProperty("id").GetString()!;
        form["version"] = "1";
        form["reason"] = "Update printed name";
        form["name"] = "Updated name";
        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, EditUrl, form)).StatusCode);
        var review = await admin.GetStringAsync(ReviewUrl);
        Assert.Contains($"id=\"approval-blocked-{id}\"", review);
        Assert.Contains($"disabled aria-describedby=\"approval-blocked-{id}\"", review);
        Assert.Contains("Review the current version and prepare a new draft before approving.", review);
        Assert.Equal(HttpStatusCode.Conflict, (await PostForm(admin, ReviewUrl + "/approve/" + id, new())).StatusCode);
    }

    [Fact]
    public async Task SC_21_SC_22_SC_23_admin_can_add_search_edit_retire_restore_and_guard_deletion()
    {
        using var keys = new AccessIssuer();
        using var google = new TestGoogleIssuer();
        await using var harness = await OriginAsync(keys, google);
        using var admin = Admin(harness, keys.Token());
        using var phone = await PhoneAsync(harness, google);

        var form = ProductForm();
        var invalid = await PostForm(admin, "/admin/catalog/new", WithBrandUrl());
        Assert.Equal(HttpStatusCode.BadRequest, invalid.StatusCode);
        Assert.Contains("error-sourceUrl", await invalid.Content.ReadAsStringAsync());
        Assert.Equal(HttpStatusCode.Forbidden, (await PostForm(admin, "/admin/catalog/new", form, "https://other.example")).StatusCode);
        Assert.Equal(HttpStatusCode.Forbidden, (await PostForm(admin, "/admin/catalog/new", form, null)).StatusCode);
        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, "/admin/catalog/new", form)).StatusCode);
        Assert.StartsWith(EditUrl + "?receipt=", (await PostForm(admin, "/admin/catalog/new", form)).Headers.Location?.ToString());

        var search = await admin.GetStringAsync("/admin/catalog?q=mas+kafi");
        Assert.Contains(EditUrl, search);
        Assert.DoesNotContain("Masala Chana", await admin.GetStringAsync("/admin/catalog?q=unrelated"));
        var initial = await phone.GetFromJsonAsync<JsonElement>(ProductUrl);
        var unknown = initial.GetProperty("nutritionInsights");
        Assert.Equal("LI-2026-2", unknown.GetProperty("ruleset").GetString());
        Assert.Empty(unknown.GetProperty("labels").EnumerateArray());
        Assert.All(unknown.GetProperty("checks").EnumerateArray(), check => Assert.Equal("not_checked", check.GetProperty("outcome").GetString()));
        Assert.Equal(120, initial.GetProperty("product").GetProperty("nutrients").GetProperty("sodium").GetDecimal());
        // LI-17: derived insights are siblings, never stored as product nutrients.
        var insights = initial.GetProperty("insights");
        Assert.Equal("LI-2026-1", insights.GetProperty("ruleset").GetString());
        var protein = Assert.Single(insights.GetProperty("labels").EnumerateArray());
        Assert.Equal("high_protein", protein.GetProperty("id").GetString());
        Assert.Equal("positive", protein.GetProperty("kind").GetString());
        Assert.Equal("per_100", protein.GetProperty("rule").GetString());
        Assert.Equal(18, protein.GetProperty("value").GetDouble());
        Assert.Equal(10, protein.GetProperty("limit").GetDouble());
        Assert.Equal("g", protein.GetProperty("unit").GetString());
        Assert.Equal(21, protein.GetProperty("energyPercent").GetInt32());
        Assert.Contains("sugar", insights.GetProperty("notChecked").EnumerateArray().Select(x => x.GetString()));
        Assert.False(initial.GetProperty("product").TryGetProperty("insights", out _));

        form["version"] = "1";
        form["reason"] = "Correct the printed name";
        form["name"] = "Masala Chana & Makhana";
        form["sodium"] = "800";
        form["nutritionClassification"] = "food";
        form["nutritionClassificationEvidence"] = "Pack identifies roasted chana snack.";
        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, EditUrl, form)).StatusCode);
        Assert.Equal(HttpStatusCode.BadRequest, (await PostForm(admin, EditUrl, form)).StatusCode);
        Assert.Contains("Version 1", await admin.GetStringAsync(EditUrl));
        var updated = await phone.GetFromJsonAsync<JsonElement>(ProductUrl);
        Assert.Equal(2, updated.GetProperty("version").GetInt32());
        Assert.Equal("food", updated.GetProperty("product").GetProperty("nutritionClassification").GetString());
        var v2Labels = updated.GetProperty("nutritionInsights").GetProperty("labels").EnumerateArray().Select(x => x.GetProperty("id").GetString()).ToArray();
        Assert.Contains("high_protein", v2Labels);
        Assert.Contains("high_salt", v2Labels);
        Assert.Contains(updated.GetProperty("insights").GetProperty("labels").EnumerateArray(),
            item => item.GetProperty("id").GetString() == "high_salt" && item.GetProperty("value").GetDouble() == 2.0);

        var state = new Dictionary<string, string>
        {
            ["action"] = "retire", ["version"] = "2", ["reason"] = "Old label", ["confirm"] = "yes",
        };
        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, EditUrl + "/status", state)).StatusCode);
        Assert.Equal(HttpStatusCode.NotFound, (await phone.GetAsync(ProductUrl)).StatusCode);
        Assert.DoesNotContain(EditUrl, await admin.GetStringAsync("/admin/catalog"));
        Assert.Contains(EditUrl, await admin.GetStringAsync("/admin/catalog?retired=1"));
        Assert.Equal(HttpStatusCode.Conflict, (await admin.GetAsync(EditUrl + "/delete")).StatusCode);

        state["action"] = "restore";
        state["version"] = "3";
        state["reason"] = "Pack verified";
        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, EditUrl + "/status", state)).StatusCode);
        var restored = await phone.GetFromJsonAsync<JsonElement>(ProductUrl);
        Assert.Equal(4, restored.GetProperty("version").GetInt32());

        form["barcode"] = "96385074";
        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, "/admin/catalog/new", form)).StatusCode);
        const string unused = "/admin/catalog/00000096385074";
        state["action"] = "retire";
        state["version"] = "1";
        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, unused + "/status", state)).StatusCode);
        Assert.Equal(HttpStatusCode.OK, (await admin.GetAsync(unused + "/delete")).StatusCode);
        Assert.Equal(HttpStatusCode.BadRequest, (await PostForm(admin, unused + "/delete", state)).StatusCode);
        state["confirmBarcode"] = "00000096385074";
        state["version"] = "2";
        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, unused + "/delete", state)).StatusCode);
        Assert.Equal(HttpStatusCode.NotFound, (await admin.GetAsync(unused)).StatusCode);

        using var scope = harness.Factory.Services.CreateScope();
        var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
        Assert.Equal(4, await db.Revisions.CountAsync());
        var audit = await db.Audit.SingleAsync(row => row.Action == "update");
        Assert.Equal(Operator, audit.CreatedBy);
        Assert.Contains("Makhana", audit.After!);
        Assert.DoesNotContain("Makhana", audit.Before!);
        Assert.Equal(1, await db.Audit.CountAsync(row => row.Action == "delete"));

        Dictionary<string, string> WithBrandUrl() => new(form)
        {
            ["source"] = "web_search", ["sourceUrl"] = "https://world.openfoodfacts.org/product/123",
        };
    }

    [Fact]
    public async Task SC_12_SC_25_admin_and_MCP_edit_or_delete_pending_drafts_without_publishing()
    {
        using var keys = new AccessIssuer();
        using var google = new TestGoogleIssuer();
        await using var harness = await OriginAsync(keys, google);
        using var admin = Admin(harness, keys.Token());
        using var phone = await PhoneAsync(harness, google);

        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, "/admin/review/new", ProductForm())).StatusCode);
        var listed = await Tool(admin, "list_drafts", new { barcode = "1234567890128" });
        var original = Assert.Single(listed.GetProperty("drafts").EnumerateArray());
        var originalId = original.GetProperty("id").GetString()!;
        Assert.Equal("admin", original.GetProperty("channel").GetString());
        Assert.False(original.TryGetProperty("submitterId", out _));

        var edit = ProductForm();
        edit["name"] = "Updated draft name";
        edit["reason"] = "Read the label again";
        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, ReviewUrl + "/edit/" + originalId, edit)).StatusCode);
        Assert.Equal(HttpStatusCode.NotFound, (await phone.GetAsync(ProductUrl)).StatusCode);
        Assert.Equal(HttpStatusCode.Conflict, (await PostForm(admin, ReviewUrl + "/approve/" + originalId, new())).StatusCode);
        Assert.Equal(HttpStatusCode.Conflict, (await PostForm(admin, "/admin/review/not-a-barcode/approve/" + originalId, new())).StatusCode);
        Assert.Equal(HttpStatusCode.Conflict, (await PostForm(admin, "/admin/review/not-a-barcode", new()
        {
            ["reject"] = "yes", ["reason"] = "Typo in the address",
        })).StatusCode);

        var revised = Assert.Single((await Tool(admin, "list_drafts", new { })).GetProperty("drafts").EnumerateArray());
        var revisedId = revised.GetProperty("id").GetString()!;
        Assert.NotEqual(originalId, revisedId);
        Assert.Equal("Updated draft name", revised.GetProperty("product").GetProperty("name").GetString());
        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, ReviewUrl + "/delete/" + revisedId, new()
        {
            ["confirm"] = "yes", ["reason"] = "Prepare an updated label",
        })).StatusCode);

        var mcp = await Tool(admin, "add_product", CatalogFixtures.Product);
        var id = mcp.GetProperty("draftId").GetString()!;
        var updated = await Tool(admin, "update_draft", new { draft_id = id, changes = new { name = "Reviewed name" }, reason = "Corrected spelling" });
        var current = updated.GetProperty("draftId").GetString()!;
        Assert.NotEqual(id, current);
        var fetched = await Tool(admin, "get_draft", new { draft_id = current });
        Assert.Equal("Reviewed name", fetched.GetProperty("product").GetProperty("name").GetString());
        await Tool(admin, "delete_draft", new { draft_id = current, reason = "Use another photo" });
        Assert.Empty((await Tool(admin, "list_drafts", new { })).GetProperty("drafts").EnumerateArray());
        Assert.Equal(HttpStatusCode.NotFound, (await phone.GetAsync(ProductUrl)).StatusCode);
    }

    [Theory]
    [InlineData("Test mints sugar free", null, 241, 97, true)]
    [InlineData("Test mints", "Sweetener (Sorbitol), flavouring", 241, 97, true)]
    [InlineData("Test mints", "Sweetener (INS 965)", 241, 97, true)]
    [InlineData("Test mints", "Sugar, flavouring", 241, 97, false)]
    [InlineData("Test mints sugar free", null, 700, 97, false)]
    [InlineData("Test mints sugar free", null, 400, 106, false)]
    public void SC_09_sugar_free_energy_floor_and_macro_weight(string name, string? ingredients, int kcal, int carbs,
        bool accepted)
    {
        var errors = new Dictionary<string, string>();
        ProductRules.Validate(CatalogFixtures.Product with
        {
            Name = name, Ingredients = ingredients,
            Nutrients = new() { ["kcal"] = kcal, ["protein_g"] = 0.3m, ["carbs_g"] = carbs, ["fat_g"] = 0.6m },
        }, errors);
        Assert.Equal(accepted, errors.Count == 0);
    }

    [Fact]
    public async Task SC_26_mcp_identity_can_approve_its_own_draft()
    {
        using var keys = new AccessIssuer();
        using var google = new TestGoogleIssuer();
        await using var harness = await OriginAsync(keys, google);
        using var admin = Admin(harness, keys.Token());
        var draft = await Tool(admin, "add_product", CatalogFixtures.Product);
        var id = draft.GetProperty("draftId").GetString()!;
        using var phone = await PhoneAsync(harness, google);
        Assert.Equal(HttpStatusCode.NotFound, (await phone.GetAsync(ProductUrl)).StatusCode);
        var approval = await Tool(admin, "approve_draft", new { draft_id = id });
        Assert.Equal("published", approval.GetProperty("status").GetString());
        Assert.Equal(HttpStatusCode.OK, (await phone.GetAsync(ProductUrl)).StatusCode);
    }

    [Fact]
    public async Task SC_21_search_pages_keep_matching_results_and_return_fifty_at_a_time()
    {
        await using var harness = await TestOrigin.CreateAsync();
        using var scope = harness.Factory.Services.CreateScope();
        var catalog = scope.ServiceProvider.GetRequiredService<ProductCatalog>();
        for (var number = 1; number <= 51; number++)
        {
            var prefix = number.ToString("D13");
            var sum = prefix.Select((digit, i) => (digit - '0') * (i % 2 == 0 ? 3 : 1)).Sum();
            var product = CatalogFixtures.Product with { Barcode = prefix + (10 - sum % 10) % 10 };
            await catalog.PublishAsync(new("add", product, 0), Operator, default);
        }
        var first = await catalog.SearchAsync("kafi mas", 1, false, default);
        var second = await catalog.SearchAsync("kafi mas", 2, false, default);
        Assert.Equal(50, first.Products.Count);
        Assert.Equal(2, first.NextPage);
        Assert.Null(second.NextPage);
        var last = Assert.Single(second.Products);
        Assert.DoesNotContain(first.Products, product => product.Product.Barcode == last.Product.Barcode);
    }

    [Fact]
    public async Task LI_27b_preview_is_operator_only_read_only_and_matches_publication_evidence()
    {
        using var keys = new AccessIssuer();
        using var google = new TestGoogleIssuer();
        await using var harness = await OriginAsync(keys, google);
        using var admin = Admin(harness, keys.Token());
        using var outsider = Admin(harness, keys.Token("outsider@example.com"));
        using var phone = await PhoneAsync(harness, google);
        const string preview = "/admin/nutrition-preview";
        var form = ProductForm();
        form["nutritionClassification"] = "food";
        form["nutritionClassificationEvidence"] = "Synthetic snack pack";
        Assert.Equal(HttpStatusCode.Forbidden, (await PostForm(outsider, preview, form)).StatusCode);
        Assert.Equal(HttpStatusCode.Forbidden, (await PostForm(admin, preview, form, null)).StatusCode);
        var proposed = await PostForm(admin, preview, form);
        Assert.Equal(HttpStatusCode.OK, proposed.StatusCode);
        Assert.Equal("no-store", proposed.Headers.CacheControl?.ToString());
        var html = await proposed.Content.ReadAsStringAsync();
        Assert.Contains("Provisional", html);
        Assert.Contains("LI-2026-2", html);
        Assert.Contains("High in protein", html);
        Assert.Contains("Low sodium", html);
        Assert.Equal(HttpStatusCode.NotFound, (await phone.GetAsync(ProductUrl)).StatusCode);
        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, "/admin/catalog/new", form)).StatusCode);

        using var scope = harness.Factory.Services.CreateScope();
        var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
        var before = await db.Audit.CountAsync();
        form["sodium"] = "800";
        var corrected = await (await PostForm(admin, preview, form)).Content.ReadAsStringAsync();
        Assert.Contains("High in salt", corrected);
        Assert.Contains("<strong>Added:</strong>", corrected);
        Assert.Contains("<strong>Removed:</strong> Low sodium", corrected);
        Assert.Contains("Compared with approved version 1", corrected);
        form["name"] = "Changed identity";
        var stale = await (await PostForm(admin, preview, form)).Content.ReadAsStringAsync();
        Assert.Contains("Classification evidence will be cleared", stale);
        Assert.Contains("classification_or_basis", stale);
        form["protein_g"] = "invalid";
        var invalid = await (await PostForm(admin, preview, form)).Content.ReadAsStringAsync();
        Assert.Contains("complete or correct", invalid);
        Assert.Equal(before, await db.Audit.CountAsync());
        Assert.Empty(await db.Drafts.ToArrayAsync());
        Assert.Equal(1, (await db.Products.AsNoTracking().SingleAsync()).Version);

        form = ProductForm();
        form["nutritionClassification"] = "food";
        form["nutritionClassificationEvidence"] = "Synthetic snack pack";
        form["sodium"] = "800";
        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, "/admin/review/new", form)).StatusCode);
        var queue = await admin.GetStringAsync("/admin/review");
        Assert.Contains("Latest draft · provisional", queue);
        var review = await admin.GetStringAsync(ReviewUrl);
        Assert.Contains("Draft preview", review);
        Assert.Contains("Approved version 1", review);
        Assert.Contains("High in salt", review);
        Assert.Contains("Low sodium", review);
        Assert.Equal(1, (await db.Products.AsNoTracking().SingleAsync()).Version);
        var lookup = await phone.GetFromJsonAsync<JsonElement>(ProductUrl);
        Assert.Equal(120, lookup.GetProperty("product").GetProperty("nutrients").GetProperty("sodium").GetDecimal());
    }

    [Fact]
    public async Task LI_27a_discovery_uses_AND_filters_and_preserves_sparse_continuations()
    {
        await using var harness = await TestOrigin.CreateAsync();
        using var scope = harness.Factory.Services.CreateScope();
        var catalog = scope.ServiceProvider.GetRequiredService<ProductCatalog>();
        var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
        static string Code(int number)
        {
            var prefix = number.ToString("D13");
            var sum = prefix.Select((digit, i) => (digit - '0') * (i % 2 == 0 ? 3 : 1)).Sum();
            return prefix + (10 - sum % 10) % 10;
        }
        for (var number = 1; number <= 105; number++)
        {
            var classified = number != 1;
            var nutrients = new Dictionary<string, decimal>(CatalogFixtures.Product.Nutrients!)
                { ["protein_g"] = number >= 101 || number == 1 ? 18 : 4 };
            if (number == 102) nutrients.Remove("sodium");
            if (number == 103) nutrients["sodium"] = 800;
            var product = CatalogFixtures.Product with
            {
                Barcode = Code(number), Nutrients = nutrients,
                NutritionClassification = classified ? "food" : null,
                NutritionClassificationEvidence = classified ? "Synthetic snack pack" : null,
            };
            await catalog.PublishAsync(new("add", product, 0), Operator, default);
            if (number == 105) await catalog.PublishAsync(new("retire", product, 1, "Synthetic retirement"), Operator, default);
        }
        var filter = new HashSet<string> { "high_protein", "low_sodium" };
        var timer = System.Diagnostics.Stopwatch.StartNew();
        var first = await catalog.DiscoverAsync("kafi mas", filter, 0, default);
        Assert.Equal(100, first.Examined);
        Assert.Empty(first.Products);
        Assert.Equal(1, first.Incomplete);
        Assert.Equal(100, first.NextOffset);
        var next = await catalog.DiscoverAsync("kafi mas", filter, first.NextOffset!.Value, default);
        Assert.Equal(4, next.Examined);
        Assert.Equal(1, next.Incomplete);
        Assert.Null(next.NextOffset);
        Assert.Equal(new[] { Code(101), Code(104) }, next.Products.Select(p => p.Barcode));
        Assert.All(next.Products, hit => Assert.All(filter, id => Assert.Contains(id, hit.LabelIds)));
        Assert.Equal(2, await db.Products.AsNoTracking().CountAsync(row => row.Served));
        var browse = await catalog.DiscoverAsync("", new HashSet<string>(), 0, default);
        Assert.Equal(20, browse.Products.Count);
        Assert.Equal(20, browse.Examined);
        Assert.Equal(20, browse.NextOffset);
        Assert.Equal(1, browse.Products.Count(hit => hit.Barcode == Code(1)));
        Assert.Empty(browse.Products.Single(hit => hit.Barcode == Code(1)).LabelIds);
        Console.WriteLine("LI-27a bounded SQLite discovery (105 seeded products): {0} ms", timer.ElapsedMilliseconds);
    }

    [Fact]
    public async Task PB_14_nullable_barcodes_do_not_enter_barcode_discovery_or_draft_matching()
    {
        await using var harness = await TestOrigin.CreateAsync();
        using var scope = harness.Factory.Services.CreateScope();
        var catalog = scope.ServiceProvider.GetRequiredService<ProductCatalog>();
        var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
        var product = CatalogFixtures.Product with
        {
            NutritionClassification = "food",
            NutritionClassificationEvidence = "Synthetic snack pack",
        };
        await catalog.PublishAsync(new("add", product, 0), Operator, default);
        for (var i = 0; i < 2; i++)
            db.Products.Add(new CatalogProduct
            {
                Barcode = null,
                Document = ProductRules.Encode(product with { Barcode = null }),
                SearchName = ProductRules.SearchText(product.Name ?? ""),
                SearchBrand = ProductRules.SearchText(product.Brand ?? ""),
                Version = 1,
            });
        await db.SaveChangesAsync();

        var adminSearch = await catalog.SearchAsync("masala", 1, false, default);
        Assert.Equal(3, adminSearch.Products.Count);
        foreach (var query in new[] { "", "masala" })
        {
            var discovery = await catalog.DiscoverAsync(query, new HashSet<string>(), 0, default);
            Assert.Equal(CatalogFixtures.Barcode, Assert.Single(discovery.Products).Barcode);
            Assert.Equal(1, discovery.Examined);
            Assert.Null(discovery.NextOffset);
        }
        Assert.Equal(1, await db.Products.AsNoTracking().CountAsync(row => row.Served));
        Assert.Equal(0, await db.Products.AsNoTracking().CountAsync(row => row.Barcode == null && row.Served));

        await catalog.AddDraftAsync(product, Operator, default);
        var group = Assert.Single(await catalog.QueueAsync(Operator, 1, default));
        Assert.Equal(CatalogFixtures.Barcode, group.Barcode);
        Assert.Equal(1, group.Count);
        Assert.Single(group.OperatorDrafts);
        Assert.NotNull(group.ProposedInsights);
    }

    [Fact]
    public async Task LI_27a_search_endpoint_requires_session_and_rejects_unknown_filters()
    {
        using var keys = new AccessIssuer();
        using var google = new TestGoogleIssuer();
        await using var harness = await OriginAsync(keys, google);
        using var anonymous = harness.Factory.CreateClient();
        using var phone = await PhoneAsync(harness, google);
        using var admin = Admin(harness, keys.Token());
        const string path = "/api/v1/catalog/search";
        Assert.Equal(HttpStatusCode.Unauthorized, (await anonymous.PostAsJsonAsync(path, new { query = "" })).StatusCode);
        Assert.Equal(HttpStatusCode.BadRequest, (await phone.PostAsJsonAsync(path, new { labelIds = new[] { "gluten_free" } })).StatusCode);
        Assert.Equal(HttpStatusCode.BadRequest, (await phone.PostAsJsonAsync(path, new { offset = -1 })).StatusCode);
        var form = ProductForm();
        form["nutritionClassification"] = "food";
        form["nutritionClassificationEvidence"] = "Synthetic snack pack.";
        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, "/admin/catalog/new", form)).StatusCode);
        var response = await phone.PostAsJsonAsync(path, new { query = "Masala", labelIds = new[] { "high_protein", "low_sodium" } });
        Assert.Equal(HttpStatusCode.OK, response.StatusCode);
        var json = await response.Content.ReadFromJsonAsync<JsonElement>();
        Assert.Equal("LI-2026-2", json.GetProperty("ruleset").GetString());
        Assert.Single(json.GetProperty("products").EnumerateArray());
        var result = json.GetProperty("products")[0];
        Assert.Contains("high_protein", result.GetProperty("labelIds").EnumerateArray().Select(x => x.GetString()));
        Assert.Contains("low_sodium", result.GetProperty("labelIds").EnumerateArray().Select(x => x.GetString()));
        Assert.False(result.TryGetProperty("ingredients", out _));
        // SC-28: the four values and no other nutrient.
        Assert.All(new[] { "kcal", "protein_g", "carbs_g", "fat_g" }, key => Assert.True(result.TryGetProperty(key, out _), key));
        Assert.False(result.TryGetProperty("sodium", out _));
        Assert.False(result.TryGetProperty("nutrients", out _));
    }

    [Fact]
    public async Task LI_25a_classification_requires_evidence_and_is_cleared_on_changed_identity()
    {
        using var keys = new AccessIssuer();
        using var google = new TestGoogleIssuer();
        await using var harness = await OriginAsync(keys, google);
        using var admin = Admin(harness, keys.Token());
        using var phone = await PhoneAsync(harness, google);

        var form = ProductForm();
        form["nutritionClassification"] = "food";
        var invalid = await PostForm(admin, "/admin/catalog/new", form);
        Assert.Equal(HttpStatusCode.BadRequest, invalid.StatusCode);
        Assert.Contains("error-nutritionClassificationEvidence", await invalid.Content.ReadAsStringAsync());
        form["nutritionClassificationEvidence"] = "Printed pack identifies a roasted snack.";
        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, "/admin/catalog/new", form)).StatusCode);
        var approved = await phone.GetFromJsonAsync<JsonElement>(ProductUrl);
        Assert.Equal("food", approved.GetProperty("product").GetProperty("nutritionClassification").GetString());
        Assert.NotEmpty(approved.GetProperty("nutritionInsights").GetProperty("labels").EnumerateArray());

        form["version"] = "1";
        form["reason"] = "Correct product identity";
        form["name"] = "Corrected product name";
        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, EditUrl, form)).StatusCode);
        var revised = await phone.GetFromJsonAsync<JsonElement>(ProductUrl);
        Assert.Equal(2, revised.GetProperty("version").GetInt32());
        Assert.False(revised.GetProperty("product").TryGetProperty("nutritionClassification", out _));
        Assert.Empty(revised.GetProperty("nutritionInsights").GetProperty("labels").EnumerateArray());
    }

    [Fact]
    public async Task SC_24_SC_25_SC_26_mcp_requires_access_and_queues_versioned_changes_for_review()
    {
        using var keys = new AccessIssuer();
        using var google = new TestGoogleIssuer();
        await using var harness = await OriginAsync(keys, google);
        using var operatorClient = Admin(harness, keys.Token());
        using var foreign = Admin(harness, keys.Token("unlisted@example.com"));
        using var service = Admin(harness, keys.Token(null, "fixture.access"));
        using var phone = await PhoneAsync(harness, google);
        using var anonymous = harness.Factory.CreateClient();
        Assert.Equal(HttpStatusCode.Forbidden, (await anonymous.PostAsJsonAsync("/admin/mcp", new { })).StatusCode);
        Assert.Equal(HttpStatusCode.Forbidden, (await foreign.PostAsJsonAsync("/admin/mcp", new { })).StatusCode);
        // SC-24: a token with the operator's email but signed by another key, a phone session,
        // and an unmapped service token are all refused.
        using (var attacker = new AccessIssuer())
        using (var forged = Admin(harness, attacker.Token()))
            Assert.Equal(HttpStatusCode.Forbidden, (await forged.PostAsJsonAsync("/admin/mcp", new { })).StatusCode);
        Assert.Equal(HttpStatusCode.Forbidden, (await phone.PostAsJsonAsync("/admin/mcp", new { })).StatusCode);
        using (var unmapped = Admin(harness, keys.Token(null, "other.access")))
            Assert.Equal(HttpStatusCode.Forbidden, (await unmapped.PostAsJsonAsync("/admin/mcp", new { })).StatusCode);
        Assert.Equal(HttpStatusCode.Forbidden, (await service.GetAsync("/admin/catalog")).StatusCode);

        var initialized = await Rpc(service, "initialize", new { protocolVersion = "2025-11-25" });
        Assert.Equal("2025-11-25", initialized.GetProperty("protocolVersion").GetString());
        var tools = await Rpc(operatorClient, "tools/list", new { });
        Assert.Equal(10, tools.GetProperty("tools").GetArrayLength());
        Assert.Contains("sodium", tools.ToString());
        using var crossOrigin = new HttpRequestMessage(HttpMethod.Post, "/admin/mcp")
        {
            Content = JsonContent.Create(new { jsonrpc = "2.0", id = 1, method = "tools/list" }),
        };
        crossOrigin.Headers.Add("Origin", "https://other.example");
        Assert.Equal(HttpStatusCode.Forbidden, (await operatorClient.SendAsync(crossOrigin)).StatusCode);

        var draft = await Tool(service, "add_product", CatalogFixtures.Product);
        Assert.Equal("queued_for_review", draft.GetProperty("status").GetString());
        Assert.Equal(HttpStatusCode.NotFound, (await phone.GetAsync(ProductUrl)).StatusCode);
        Assert.Contains("MCP proposal", await operatorClient.GetStringAsync(ReviewUrl));
        Assert.Equal(HttpStatusCode.Found, (await PostForm(operatorClient, "/admin/review/bulk", new()
        {
            ["draft"] = draft.GetProperty("draftId").GetString()!,
        })).StatusCode);
        Assert.Equal(HttpStatusCode.OK, (await phone.GetAsync(ProductUrl)).StatusCode);
        var mcpProduct = await Tool(operatorClient, "get_product", new { barcode = CatalogFixtures.Barcode });
        var apiProduct = await phone.GetFromJsonAsync<JsonElement>(ProductUrl);
        Assert.Equal(apiProduct.GetProperty("insights").ToString(), mcpProduct.GetProperty("insights").ToString());
        Assert.Equal(apiProduct.GetProperty("nutritionInsights").ToString(), mcpProduct.GetProperty("nutritionInsights").ToString());

        var update = await Tool(operatorClient, "update_product", new
        {
            barcode = CatalogFixtures.Barcode, changes = new { nutrients = new { sodium = 150 }, nutritionClassification = "food", nutritionClassificationEvidence = "Pack identifies roasted chana snack." },
            reason = "Updated label",
        });
        var reviewHtml = await operatorClient.GetStringAsync(ReviewUrl);
        Assert.Contains("Previously 120", reviewHtml);
        Assert.Contains("data-review-current", reviewHtml);
        Assert.Contains("data-review-proposal", reviewHtml);
        Assert.Contains("Decision for MCP proposal, draft", reviewHtml);
        Assert.Contains("review-decision-context", reviewHtml);
        Assert.Contains("data-change-summary", reviewHtml);
        Assert.Contains("field-change-label", reviewHtml);
        Assert.Contains("Changed</small>", reviewHtml);
        Assert.Equal(HttpStatusCode.Found, (await PostForm(operatorClient,
            ReviewUrl + "/approve/" + update.GetProperty("draftId").GetString(), new())).StatusCode);
        var current = await Tool(operatorClient, "get_product", new { barcode = CatalogFixtures.Barcode });
        Assert.Equal(2, current.GetProperty("version").GetInt32());
        Assert.Equal(150, current.GetProperty("product").GetProperty("nutrients").GetProperty("sodium").GetDecimal());
        Assert.Equal("food", current.GetProperty("product").GetProperty("nutritionClassification").GetString());
        Assert.Contains(current.GetProperty("nutritionInsights").GetProperty("labels").EnumerateArray(), label => label.GetProperty("id").GetString() == "high_protein");
        var currentApi = await phone.GetFromJsonAsync<JsonElement>(ProductUrl);
        Assert.Equal(currentApi.GetProperty("nutritionInsights").ToString(), current.GetProperty("nutritionInsights").ToString());
        Assert.Equal(350, current.GetProperty("product").GetProperty("nutrients").GetProperty("kcal").GetDecimal());

        await Tool(operatorClient, "update_product", new
        {
            barcode = CatalogFixtures.Barcode, changes = new { brand = "Second pending change" }, reason = "New label",
        });
        var retire = await Tool(operatorClient, "retire_product", new { barcode = CatalogFixtures.Barcode, reason = "Discontinued" });
        Assert.Equal(HttpStatusCode.OK, (await phone.GetAsync(ProductUrl)).StatusCode);
        Assert.Equal(HttpStatusCode.Found, (await PostForm(operatorClient,
            ReviewUrl + "/approve/" + retire.GetProperty("draftId").GetString(), new())).StatusCode);
        Assert.Equal(HttpStatusCode.NotFound, (await phone.GetAsync(ProductUrl)).StatusCode);
        var search = await Tool(operatorClient, "search_products", new { query = "chana" });
        Assert.Empty(search.GetProperty("products").EnumerateArray());

        using var scope = harness.Factory.Services.CreateScope();
        var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
        // LI-17: the explicit get_product parity check adds one audited read.
        Assert.Equal(7, await db.Audit.CountAsync(row => row.CreatedBy == Operator && row.Channel == "via_mcp"));
        Assert.Equal(0, await db.Drafts.CountAsync(row => row.ReviewedAt == null));
    }

    [Fact]
    public async Task SC_07_SC_09_SC_10_SC_12_drafts_validate_product_data_remove_submitters_and_keep_daily_quota()
    {
        using var keys = new AccessIssuer();
        using var google = new TestGoogleIssuer();
        await using var harness = await OriginAsync(keys, google);
        using var admin = Admin(harness, keys.Token());
        using var phone = await PhoneAsync(harness, google);
        var input = CatalogFixtures.Product with { LabelReader = "ocr_rules", AppVersion = "0.3.0" };
        var forbiddenSource = input with { Source = "web_search", BarcodeMatch = null, LabelReader = null,
            SourceUrl = "https://world.openfoodfacts.org/product/123" };
        Assert.Equal(HttpStatusCode.BadRequest, (await phone.PostAsJsonAsync("/api/v1/catalog/drafts", forbiddenSource)).StatusCode);
        Assert.Equal(HttpStatusCode.BadRequest, (await phone.PostAsJsonAsync("/api/v1/catalog/drafts",
            input with { BarcodeMatch = "mismatch" })).StatusCode);
        Assert.Equal(HttpStatusCode.BadRequest, (await phone.PostAsJsonAsync("/api/v1/catalog/drafts",
            input with { Capture = "private_chat" })).StatusCode);
        Assert.Equal(HttpStatusCode.Forbidden, (await phone.PostAsJsonAsync("/api/v1/catalog/drafts",
            input with { Capture = "seeding" })).StatusCode);
        var accepted = await phone.PostAsJsonAsync("/api/v1/catalog/drafts", input with { Capture = "chat" });
        Assert.Equal(HttpStatusCode.Accepted, accepted.StatusCode);
        Assert.Equal(HttpStatusCode.NotFound, (await phone.GetAsync(ProductUrl)).StatusCode);
        var html = await admin.GetStringAsync(ReviewUrl);
        Assert.Contains("Matched", html, StringComparison.OrdinalIgnoreCase);
        Assert.DoesNotContain("user@example.com", html);
        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, ReviewUrl, new()
        {
            ["reject"] = "yes", ["reason"] = "Need a clearer label",
        })).StatusCode);

        using var scope = harness.Factory.Services.CreateScope();
        var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
        var rejected = await db.Drafts.SingleAsync();
        Assert.NotNull(rejected.ReviewedAt);
        Assert.Null(rejected.SubmitterId);
        var audit = await db.Audit.SingleAsync();
        Assert.DoesNotContain("user@example.com", audit.Before!);
        Assert.Equal(HttpStatusCode.TooManyRequests, (await phone.PostAsJsonAsync("/api/v1/catalog/drafts", input)).StatusCode);
    }

    [Fact]
    public async Task LT_12a_chat_web_draft_needs_the_page_barcode_check_and_review_shows_it()
    {
        using var keys = new AccessIssuer();
        using var google = new TestGoogleIssuer();
        await using var harness = await OriginAsync(keys, google);
        using var admin = Admin(harness, keys.Token());
        using var phone = await PhoneAsync(harness, google);
        var web = CatalogFixtures.Product with
        {
            Source = "web_search", SourceUrl = "https://brand.example.com/chana", BarcodeMatch = null,
            LabelReader = null, Capture = "chat", BarcodeOnPage = false, AppVersion = "0.28.0",
        };
        foreach (var invalid in new[]
        {
            web with { BarcodeOnPage = null },
            web with { Capture = "my_foods" },
            web with { SourceUrl = "http://brand.example.com/chana" },
            CatalogFixtures.Product with { LabelReader = "ocr_rules", AppVersion = "0.28.0", BarcodeOnPage = true },
        })
            Assert.Equal(HttpStatusCode.BadRequest, (await phone.PostAsJsonAsync("/api/v1/catalog/drafts", invalid)).StatusCode);
        Assert.Equal(HttpStatusCode.Accepted, (await phone.PostAsJsonAsync("/api/v1/catalog/drafts", web)).StatusCode);

        var html = await admin.GetStringAsync(ReviewUrl);
        Assert.Contains("Barcode on cited page", html);
        Assert.Contains("not_seen", html);

        // The edit form has no control for the check, so a correction keeps it.
        var listed = await Tool(admin, "list_drafts", new { barcode = CatalogFixtures.Barcode });
        var id = Assert.Single(listed.GetProperty("drafts").EnumerateArray()).GetProperty("id").GetString()!;
        await Tool(admin, "update_draft", new { draft_id = id, changes = new { name = "Reviewed name" }, reason = "Corrected spelling" });
        var revised = Assert.Single((await Tool(admin, "list_drafts", new { })).GetProperty("drafts").EnumerateArray());
        Assert.False(revised.GetProperty("product").GetProperty("barcodeOnPage").GetBoolean());
        Assert.Equal("chat", revised.GetProperty("product").GetProperty("capture").GetString());
    }

    [Fact]
    public async Task SC_12b_reviewed_saved_label_can_submit_without_historical_reader()
    {
        using var keys = new AccessIssuer();
        using var google = new TestGoogleIssuer();
        await using var harness = await OriginAsync(keys, google);
        using var phone = await PhoneAsync(harness, google);
        var input = CatalogFixtures.Product with
        {
            Barcode = "00633148100174", Name = "Fixture reduced sodium seasoning",
            Brand = "Fixture", Quantity = "255 g", ServingSize = "0.25 tsp (1 g)",
            Basis = "g", Source = "label_photo", SourceUrl = null,
            BarcodeMatch = "not_seen", LabelReader = null, Capture = null, AppVersion = "0.15.0",
            Nutrients = new() { ["kcal"] = 0, ["protein_g"] = 0, ["carbs_g"] = 0, ["fat_g"] = 0 },
        };
        foreach (var invalid in new[]
        {
            input with { Capture = "chat" },
            input with { Capture = "my_foods" },
            input with { Capture = "seeding" },
            input with { BarcodeMatch = "matched" },
            input with { BarcodeMatch = "mismatch" },
            input with { BarcodeMatch = null },
            input with { LabelReader = "unknown" },
        })
        {
            using var response = await phone.PostAsJsonAsync("/api/v1/catalog/drafts", invalid);
            Assert.Equal(HttpStatusCode.BadRequest, response.StatusCode);
            Assert.Contains("invalid_product_fields", await response.Content.ReadAsStringAsync());
        }

        using var accepted = await phone.PostAsJsonAsync("/api/v1/catalog/drafts", input);
        Assert.Equal(HttpStatusCode.Accepted, accepted.StatusCode);
        using var scope = harness.Factory.Services.CreateScope();
        var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
        var pending = await db.Drafts.SingleAsync();
        Assert.Null(pending.ReviewedAt);
        var stored = ProductRules.Read(pending.Document);
        Assert.Null(stored.LabelReader);
        Assert.Null(stored.Capture);
        Assert.Equal("not_seen", stored.BarcodeMatch);
        Assert.Equal(0m, stored.Nutrients!["kcal"]);
    }

    [Fact]
    public async Task SC_12a_review_queue_search_filters_and_overview_links_use_pending_product_data()
    {
        using var keys = new AccessIssuer();
        using var google = new TestGoogleIssuer();
        await using var harness = await OriginAsync(keys, google);
        using var admin = Admin(harness, keys.Token());
        using var phone = await PhoneAsync(harness, google);
        var input = CatalogFixtures.Product with { AppVersion = "0.15.0", LabelReader = "claude_image" };
        Assert.Equal(HttpStatusCode.Accepted, (await phone.PostAsJsonAsync("/api/v1/catalog/drafts", input)).StatusCode);
        var overview = await admin.GetStringAsync("/admin");
        Assert.Contains("/admin/review?source=android", overview);
        Assert.Contains("Search approved catalog", overview);
        var matching = await admin.GetStringAsync("/admin/review?q=masala%20kitchen&source=android&action=add");
        Assert.Contains("Masala Chana", matching);
        Assert.Contains("Kitchen", matching);
        Assert.Contains(ReviewUrl, matching);
        Assert.DoesNotContain("name=\"draft\"", matching);
        Assert.Contains(ReviewUrl, await admin.GetStringAsync("/admin/review?q=1234567890128"));
        Assert.Contains("No drafts match these filters.", await admin.GetStringAsync("/admin/review?q=unknown"));
        Assert.Contains("No drafts match these filters.", await admin.GetStringAsync("/admin/review?source=via_mcp"));
        Assert.Contains("No drafts match these filters.", await admin.GetStringAsync("/admin/review?action=update"));
        Assert.Equal(HttpStatusCode.BadRequest, (await admin.GetAsync("/admin/review?source=unknown")).StatusCode);
        Assert.Contains("No drafts match these filters.", await admin.GetStringAsync("/admin/review?q=%25"));
        Assert.DoesNotContain("user@example.com", matching);
        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, ReviewUrl, new()
        {
            ["reject"] = "yes", ["reason"] = "Fixture review complete",
        })).StatusCode);
        Assert.Contains("No drafts match these filters.", await admin.GetStringAsync("/admin/review?source=android"));
    }

    [Fact]
    public async Task WS_08_review_navigation_preserves_validated_filter_and_page_on_validation_conflict_and_commit()
    {
        using var keys = new AccessIssuer();
        using var google = new TestGoogleIssuer();
        await using var harness = await OriginAsync(keys, google);
        using var admin = Admin(harness, keys.Token());
        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, "/admin/review/new", ProductForm())).StatusCode);
        var listed = await Tool(admin, "list_drafts", new { barcode = "1234567890128" });
        var id = Assert.Single(listed.GetProperty("drafts").EnumerateArray()).GetProperty("id").GetString()!;
        const string query = "?q=masala&source=admin&action=add";
        const string encoded = "?q=masala&amp;source=admin&amp;action=add";
        var queue = await admin.GetStringAsync("/admin/review" + query);
        Assert.Contains(ReviewUrl + encoded, queue);
        var group = await admin.GetStringAsync(ReviewUrl + query);
        Assert.Contains("/admin/review" + encoded, group);
        var edit = ReviewUrl + "/edit/" + id;
        Assert.Contains(edit + encoded, group);
        var invalid = ProductForm();
        invalid["name"] = "";
        invalid["reason"] = "Preserve this reason";
        var failed = await PostForm(admin, edit + query, invalid);
        Assert.Equal(HttpStatusCode.BadRequest, failed.StatusCode);
        var html = await failed.Content.ReadAsStringAsync();
        Assert.Contains("Preserve this reason", html);
        Assert.Contains(edit + encoded, html);
        Assert.Contains(ReviewUrl + encoded, html);
        var confirm = await admin.GetStringAsync(ReviewUrl + "/reject" + query + "&page=3");
        Assert.Contains(ReviewUrl + encoded + "&amp;page=3", confirm);
        var malformed = await admin.GetStringAsync(ReviewUrl + "/reject?source=https%3A%2F%2Fevil.example&returnUrl=https%3A%2F%2Fevil.example");
        Assert.DoesNotContain("evil.example", malformed);
        var unconfirmed = await PostForm(admin, ReviewUrl + query, new() { ["reason"] = "Keep this reason" });
        Assert.Equal(HttpStatusCode.BadRequest, unconfirmed.StatusCode);
        var confirmationHtml = await unconfirmed.Content.ReadAsStringAsync();
        Assert.Contains("Keep this reason", confirmationHtml);
        Assert.Contains(ReviewUrl + encoded, confirmationHtml);
        Assert.Contains("Confirm rejection and enter a reason.", confirmationHtml);
        var reject = await PostForm(admin, ReviewUrl + query, new() { ["reject"] = "yes", ["reason"] = "Fixture complete" });
        Assert.Equal(HttpStatusCode.Found, reject.StatusCode);
        Assert.StartsWith("/admin/review" + query + "&receipt=", reject.Headers.Location?.ToString());
        var receipt = reject.Headers.Location!.ToString();
        Assert.DoesNotContain("Group rejected.", await admin.GetStringAsync("/admin/review?notice=group-rejected"));
        Assert.DoesNotContain("Group rejected.", await admin.GetStringAsync(receipt.Replace("q=masala", "q=other")));
        var returned = await admin.GetStringAsync(receipt);
        Assert.Contains("No drafts match these filters.", returned);
        Assert.Contains("Group rejected.", returned);
        Assert.DoesNotContain("Group rejected.", await admin.GetStringAsync(receipt));
        var stale = await PostForm(admin, ReviewUrl + "/approve/" + id + query, new());
        Assert.Equal(HttpStatusCode.Conflict, stale.StatusCode);
        Assert.Contains("/admin/review" + encoded, await stale.Content.ReadAsStringAsync());
    }

    [Fact]
    public async Task SC_07_SC_10_android_retry_reuses_pending_draft_and_only_admin_approval_publishes()
    {
        using var keys = new AccessIssuer();
        using var google = new TestGoogleIssuer();
        await using var harness = await OriginAsync(keys, google);
        using var admin = Admin(harness, keys.Token());
        using var phone = await PhoneAsync(harness, google);

        var input = CatalogFixtures.Product with { AppVersion = "0.3.0", LabelReader = "claude_image" };
        using var first = await phone.PostAsJsonAsync("/api/v1/catalog/drafts", input);
        using var repeated = await phone.PostAsJsonAsync("/api/v1/catalog/drafts", input);
        Assert.Equal(HttpStatusCode.Accepted, first.StatusCode);
        Assert.Equal(HttpStatusCode.Accepted, repeated.StatusCode);
        var id = (await first.Content.ReadFromJsonAsync<JsonElement>()).GetProperty("id").GetString()!;
        Assert.Equal(id, (await repeated.Content.ReadFromJsonAsync<JsonElement>()).GetProperty("id").GetString());
        Assert.Equal(HttpStatusCode.NotFound, (await phone.GetAsync(ProductUrl)).StatusCode);

        Assert.Equal(HttpStatusCode.Unauthorized, (await PostForm(phone, ReviewUrl + "/approve/" + id, new())).StatusCode);
        Assert.Equal(HttpStatusCode.Forbidden, (await phone.PostAsJsonAsync("/admin/mcp", new
        {
            jsonrpc = "2.0", id = 1, method = "tools/call", @params = new
            {
                name = "approve_draft", arguments = new { draft_id = id },
            },
        })).StatusCode);
        var pending = await Tool(admin, "get_draft", new { draft_id = id });
        Assert.Equal("android", pending.GetProperty("channel").GetString());
        Assert.False(pending.TryGetProperty("submitterId", out _));
        var withdrawal = await Rpc(admin, "tools/call", new
        {
            name = "delete_draft",
            arguments = new { draft_id = id, reason = "Test withdrawing a phone draft" },
        });
        Assert.True(withdrawal.GetProperty("isError").GetBoolean());
        var corrected = await Tool(admin, "update_draft", new
        {
            draft_id = id, changes = new { name = "Corrected label name" }, reason = "Verified against the pack",
        });
        var newId = corrected.GetProperty("draftId").GetString()!;
        Assert.NotEqual(id, newId);
        var oldApproval = await Rpc(admin, "tools/call", new { name = "approve_draft", arguments = new { draft_id = id } });
        Assert.True(oldApproval.GetProperty("isError").GetBoolean());
        Assert.Equal(HttpStatusCode.NotFound, (await phone.GetAsync(ProductUrl)).StatusCode);
        var approval = await Tool(admin, "approve_draft", new { draft_id = newId });
        Assert.Equal("published", approval.GetProperty("status").GetString());
        var live = await phone.GetFromJsonAsync<JsonElement>(ProductUrl);
        Assert.Equal("Corrected label name", live.GetProperty("product").GetProperty("name").GetString());

        using var scope = harness.Factory.Services.CreateScope();
        var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
        var reviewed = await db.Drafts.SingleAsync(draft => draft.Id == Guid.Parse(newId));
        Assert.Null(reviewed.SubmitterId);
        Assert.Equal("approved", reviewed.Decision);
        Assert.True(await db.Drafts.AllAsync(draft => draft.SubmitterId == null));
        Assert.True(await db.Audit.AnyAsync(entry => entry.Action == "approve_draft" && entry.Channel == "via_mcp"));
    }

    [Fact]
    public async Task SC_17_signed_in_seeders_can_submit_multiple_drafts_and_products_stay_pending()
    {
        using var keys = new AccessIssuer();
        using var google = new TestGoogleIssuer();
        await using var harness = await OriginAsync(keys, google);
        using var ordinary = await PhoneAsync(harness, google);
        using var invited = await PhoneAsync(harness, google, "invite", "seeder@example.com");
        using var operatorPhone = await PhoneAsync(harness, google, "operator", Operator);
        using var anonymous = harness.Factory.CreateClient();

        const string capabilities = "/api/v1/catalog/capabilities";
        Assert.Equal(HttpStatusCode.Unauthorized, (await anonymous.GetAsync(capabilities)).StatusCode);
        Assert.False((await ordinary.GetFromJsonAsync<JsonElement>(capabilities)).GetProperty("canSeed").GetBoolean());
        Assert.True((await invited.GetFromJsonAsync<JsonElement>(capabilities)).GetProperty("canSeed").GetBoolean());
        Assert.True((await operatorPhone.GetFromJsonAsync<JsonElement>(capabilities)).GetProperty("canSeed").GetBoolean());

        var product = CatalogFixtures.Product with { AppVersion = "0.3.0", LabelReader = "claude_image" };
        Assert.Equal(HttpStatusCode.Forbidden, await SubmitSeed(ordinary, product));
        Assert.Equal(HttpStatusCode.Accepted, await SubmitSeed(invited, product));
        Assert.Equal(HttpStatusCode.Accepted, await SubmitSeed(invited,
            product with { Barcode = "00000096385074", Name = "Second synthetic product" }));
        Assert.Equal(HttpStatusCode.NotFound, (await invited.GetAsync(ProductUrl)).StatusCode);
        using var scope = harness.Factory.Services.CreateScope();
        var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
        Assert.Equal(2, await db.Drafts.CountAsync(draft => draft.ReviewedAt == null));
        Assert.True(await db.Drafts.AllAsync(draft => draft.Operator == null));

        static async Task<HttpStatusCode> SubmitSeed(HttpClient client, ProductData data)
        {
            using var request = new HttpRequestMessage(HttpMethod.Post, "/api/v1/catalog/drafts")
                { Content = JsonContent.Create(data) };
            request.Headers.Add("X-Ahaarly-Catalog-Seeding", "1");
            using var result = await client.SendAsync(request);
            return result.StatusCode;
        }
    }

    [Fact]
    public async Task SC_22_browser_preview_publishes_from_the_admin_form()
    {
        var previewDirectory = Environment.GetEnvironmentVariable("AHAARLY_ADMIN_PREVIEW_DIR");
        if (string.IsNullOrWhiteSpace(previewDirectory))
            return;

        using var keys = new AccessIssuer();
        using var google = new TestGoogleIssuer();
        await using var harness = await OriginAsync(keys, google, browser: true);
        var baseAddress = harness.Factory.Services.GetRequiredService<IServer>()
            .Features.Get<IServerAddressesFeature>()!.Addresses.Single();
        harness.Factory.Services.GetRequiredService<IConfiguration>()["Admin:Origin"] = baseAddress;
        var root = AppContext.BaseDirectory;
        while (!Directory.Exists(Path.Combine(root, "backend", "tests", "e2e")))
            root = Directory.GetParent(root)?.FullName ?? throw new DirectoryNotFoundException("Ahaarly repository root");
        var process = new ProcessStartInfo("node", Path.Combine(root, "backend/tests/e2e/admin-preview.mjs"))
        {
            UseShellExecute = false,
        };
        process.Environment["CATALOG_PREVIEW_BASE"] = baseAddress;
        process.Environment["CATALOG_PREVIEW_ASSERTION"] = keys.Token();
        process.Environment["CATALOG_PREVIEW_OUTPUT"] = Path.GetFullPath(previewDirectory);
        using var browser = Process.Start(process)!;
        await browser.WaitForExitAsync();
        Assert.Equal(0, browser.ExitCode);
    }

    [Fact]
    public async Task PB_13_PB_14_PB_15_tables_use_area_schemas_UUIDv7_keys_and_context_row_metadata()
    {
        using (var design = new CatalogDb(new DbContextOptionsBuilder<CatalogDb>().UseNpgsql("Host=unused").Options))
        {
            var tables = design.Model.GetEntityTypes().Select(entity => $"{entity.GetSchema()}.{entity.GetTableName()}")
                .Order().ToArray();
            Assert.Equal([
                "catalog.admin_ai_checks", "catalog.admin_ai_keys", "catalog.audit_entries", "catalog.demand_counters",
                "catalog.draft_quotas", "catalog.drafts", "catalog.hosted_ai_keys", "catalog.products", "catalog.revisions",
                "credits.accounts_credit", "credits.admin_adjustments", "credits.ai_requests", "credits.barcode_lookup_counts",
                "credits.daily_pause_counts", "credits.integrity_checks", "credits.integrity_settings_versions",
                "credits.ledger_entries", "credits.lots", "credits.play_account_refs", "credits.play_billing_settings_versions",
                "credits.play_events", "credits.play_pack_versions", "credits.play_packs", "credits.play_purchases", "credits.rate_card_models",
                "credits.rate_card_versions", "credits.settings_versions", "credits.voucher_redemptions", "credits.vouchers",
                "identity.account_deletions", "identity.ai_reply_reports", "identity.sessions", "identity.users"], tables);
            Assert.All(design.Model.GetEntityTypes().Where(entity => entity.ClrType != typeof(AccountDeletion) && entity.ClrType != typeof(CatalogDemandCounter)), entity =>
                Assert.True(typeof(TrackedRow).IsAssignableFrom(entity.ClrType), entity.ClrType.Name));
            var demand = design.Model.FindEntityType(typeof(CatalogDemandCounter))!;
            Assert.Equal(new[] { "Barcode", "Requests", "WindowDay" }, demand.GetProperties().Select(property => property.Name).Order().ToArray());
            var deletion = design.Model.FindEntityType(typeof(AccountDeletion))!;
            Assert.Equal(new[] { "DeletedAt", "Id", "RequestedAt", "ReviewedAt", "SubjectHash", "UserId" },
                deletion.GetProperties().Select(property => property.Name).Order().ToArray());
            Assert.Equal(["Id"], design.Model.FindEntityType(typeof(CatalogProduct))!
                .FindPrimaryKey()!.Properties.Select(property => property.Name));
        }

        using var keys = new AccessIssuer();
        using var google = new TestGoogleIssuer();
        await using var harness = await OriginAsync(keys, google);
        using var admin = Admin(harness, keys.Token());
        using var phone = await PhoneAsync(harness, google);
        var input = CatalogFixtures.Product with { LabelReader = "ocr_rules", AppVersion = "0.3.0" };
        using var accepted = await phone.PostAsJsonAsync("/api/v1/catalog/drafts", input);
        Assert.Equal(HttpStatusCode.Accepted, accepted.StatusCode);
        var draftId = (await accepted.Content.ReadFromJsonAsync<JsonElement>()).GetProperty("id").GetGuid();
        Assert.Equal(7, draftId.Version);
        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, ReviewUrl + "/approve/" + draftId, new())).StatusCode);

        using var scope = harness.Factory.Services.CreateScope();
        var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
        var user = await db.Users.SingleAsync();
        var session = await db.Sessions.SingleAsync();
        var draft = await db.Drafts.SingleAsync();
        var product = await db.Products.SingleAsync();
        var revision = await db.Revisions.SingleAsync();
        var quota = await db.Set<CatalogDraftQuota>().SingleAsync();
        Assert.All(new[] { user.Id, session.Id, draft.Id, product.Id }, id => Assert.Equal(7, id.Version));
        Assert.Equal(CatalogFixtures.Barcode, product.Barcode);
        Assert.Equal(product.Id, revision.ProductId);

        Assert.Equal((RowActor.App, RowActor.App), (user.CreatedBy, session.CreatedBy));
        Assert.Equal((RowActor.App, RowActor.App), (draft.CreatedBy, quota.CreatedBy));
        Assert.Equal((Operator, Operator), (draft.UpdatedBy, product.CreatedBy));
        Assert.Equal(Operator, revision.CreatedBy);
        Assert.True(await db.Audit.AllAsync(entry => entry.CreatedBy == Operator));
        Assert.True(draft.UpdatedAt >= draft.CreatedAt);
        Assert.Equal(product.CreatedAt, product.UpdatedAt);

        TrackedRow[] rows = [user, session, draft, product, revision, quota, .. await db.Audit.ToArrayAsync()];
        string[] forbidden = ["user@example.com", user.Id.ToString()];
        Assert.All(rows.SelectMany(row => new[] { row.CreatedBy, row.UpdatedBy }), actor => Assert.DoesNotContain(actor, forbidden));
    }

    [Fact]
    public async Task RP_05_admin_review_is_allowlisted_origin_checked_anonymized_and_audited()
    {
        using var keys = new AccessIssuer();
        using var google = new TestGoogleIssuer();
        await using var harness = await OriginAsync(keys, google);
        using var phone = await PhoneAsync(harness, google);
        using var admin = Admin(harness, keys.Token());
        using var outsider = Admin(harness, keys.Token("outsider@example.com"));
        var id = Guid.NewGuid();
        var reply = "Invented reply <script>unsafe example</script>";
        Assert.Equal(HttpStatusCode.NoContent, (await phone.PostAsJsonAsync("/api/v1/reports",
            new { id, reply, reason = "unsafe_health", appVersion = "0.0.0-dev" })).StatusCode);
        using var scope = harness.Factory.Services.CreateScope();
        var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
        var userId = (await db.Users.SingleAsync()).Id;
        var html = await admin.GetStringAsync("/admin/reports");
        Assert.Contains("&lt;script&gt;", html);
        Assert.Contains("Reported assistant reply", html);
        Assert.Contains("Reporter comment", html);
        Assert.Contains("report(s) on this page", html);
        Assert.Contains("data-admin-action-bar", html);
        Assert.DoesNotContain("<script>unsafe example</script>", html);
        Assert.DoesNotContain(userId.ToString(), html);
        Assert.DoesNotContain("user@example.com", html);
        Assert.Equal(HttpStatusCode.Forbidden, (await outsider.GetAsync("/admin/reports")).StatusCode);
        var url = "/admin/reports/" + id;
        var form = new Dictionary<string, string> { ["note"] = "Reviewed for prompt correction" };
        Assert.Equal(HttpStatusCode.Forbidden, (await PostForm(admin, url, form, null)).StatusCode);
        Assert.Equal(HttpStatusCode.Found, (await PostForm(admin, url, form)).StatusCode);
        Assert.Equal(HttpStatusCode.Conflict, (await PostForm(admin, url, form)).StatusCode);
        var report = await db.Reports.AsNoTracking().SingleAsync();
        Assert.Null(report.ReporterId);
        Assert.NotNull(report.ReviewedAt);
        Assert.Equal(form["note"], report.ReviewNote);
        var audit = await db.Audit.SingleAsync(row => row.Action == "report_reviewed");
        Assert.Equal(Operator, audit.CreatedBy);
        Assert.Contains(id.ToString(), audit.After!);
        Assert.DoesNotContain(reply, audit.After!);
        Assert.DoesNotContain(userId.ToString(), audit.After!);
        Assert.DoesNotContain(id.ToString(), await admin.GetStringAsync("/admin/reports"));
    }

    [Fact]
    public async Task GA_11_admin_admission_requires_access_and_origin_and_respects_capacity()
    {
        using var keys = new AccessIssuer();
        using var google = new TestGoogleIssuer();
        await using var harness = await OriginAsync(keys, google);
        var config = harness.Factory.Services.GetRequiredService<IConfiguration>();
        config["Accounts:Cap"] = "0";
        using var phone = harness.Factory.CreateClient();
        using var waiting = await phone.PostAsJsonAsync("/api/v1/auth/google",
            new { idToken = google.MintIdToken("waiting", "waiting@example.com") });
        Assert.Equal(HttpStatusCode.Forbidden, waiting.StatusCode);
        using var admin = Admin(harness, keys.Token());
        using var outsider = Admin(harness, keys.Token("outsider@example.com"));
        var html = await admin.GetStringAsync("/admin");
        Assert.Contains("Account cap", html);
        Assert.Contains("Waitlisted accounts", html);
        var form = new Dictionary<string, string> { ["count"] = "1", ["confirm"] = "yes" };
        Assert.Equal(HttpStatusCode.Forbidden, (await PostForm(outsider, "/admin/accounts/admit", form)).StatusCode);
        Assert.Equal(HttpStatusCode.Forbidden, (await PostForm(admin, "/admin/accounts/admit", form, null)).StatusCode);
        using var unchanged = await PostForm(admin, "/admin/accounts/admit", form);
        Assert.Equal(HttpStatusCode.Found, unchanged.StatusCode);
        Assert.StartsWith("/admin?receipt=", unchanged.Headers.Location?.OriginalString);
        Assert.Contains("No accounts were admitted.", await admin.GetStringAsync(unchanged.Headers.Location));
        using (var scope = harness.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            Assert.NotNull((await db.Users.SingleAsync()).WaitlistedAt);
            Assert.Empty(await db.Sessions.ToListAsync());
        }
        config["Accounts:Cap"] = "1";
        using var admitted = await PostForm(admin, "/admin/accounts/admit", form);
        Assert.Equal(HttpStatusCode.Found, admitted.StatusCode);
        Assert.StartsWith("/admin?receipt=", admitted.Headers.Location?.OriginalString);
        Assert.Contains("Waiting accounts were admitted.", await admin.GetStringAsync(admitted.Headers.Location));
        using (var scope = harness.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            Assert.Null((await db.Users.SingleAsync()).WaitlistedAt);
            Assert.Empty(await db.Sessions.ToListAsync());
        }
    }

    private static Task<TestOrigin> OriginAsync(AccessIssuer keys, TestGoogleIssuer google, bool browser = false) => TestOrigin.CreateAsync(
        extraConfig: new Dictionary<string, string?>
        {
            ["CloudflareAccess:Issuer"] = Issuer,
            ["CloudflareAccess:Audience"] = Audience,
            ["Admin:AllowedEmails"] = Operator,
            ["Admin:McpServiceTokens:0:ClientId"] = "fixture.access",
            ["Admin:McpServiceTokens:0:Email"] = Operator,
            ["Catalog:DailyDraftLimit"] = "1",
            ["Catalog:SeederEmails"] = "seeder@example.com",
            ["Admin:Origin"] = Origin,
        }, documentRetriever: keys.Retriever, googleIssuer: google, browser: browser);

    private static HttpClient Admin(TestOrigin harness, string token)
    {
        var client = harness.Factory.CreateClient(new WebApplicationFactoryClientOptions { AllowAutoRedirect = false });
        client.DefaultRequestHeaders.Add("Cf-Access-Jwt-Assertion", token);
        return client;
    }

    private static async Task<HttpClient> PhoneAsync(TestOrigin harness, TestGoogleIssuer google,
        string sub = "user-1", string email = "user@example.com")
    {
        var client = harness.Factory.CreateClient();
        client.DefaultRequestHeaders.Authorization = new AuthenticationHeaderValue("Bearer",
            await harness.SignInAsync(client, google, sub, email));
        return client;
    }

    private static async Task<HttpResponseMessage> PostForm(HttpClient client, string path,
        Dictionary<string, string> values, string? origin = Origin)
    {
        using var request = new HttpRequestMessage(HttpMethod.Post, path) { Content = new FormUrlEncodedContent(values) };
        if (origin is not null)
            request.Headers.Add("Origin", origin);
        return await client.SendAsync(request);
    }

    private static Dictionary<string, string> ProductForm() => new()
    {
        ["barcode"] = "1234567890128", ["name"] = "Masala Chana", ["brand"] = "Kāfi Kitchen",
        ["quantity"] = "180 g", ["basis"] = "g", ["kcal"] = "350", ["protein_g"] = "18",
        ["carbs_g"] = "56", ["fat_g"] = "6", ["sodium"] = "120", ["source"] = "label_photo",
    };

    private static async Task<JsonElement> Tool(HttpClient client, string name, object arguments)
    {
        var result = await Rpc(client, "tools/call", new { name, arguments });
        Assert.False(result.GetProperty("isError").GetBoolean(), result.ToString());
        return result.GetProperty("structuredContent");
    }

    private static async Task<JsonElement> Rpc(HttpClient client, string method, object args)
    {
        using var response = await client.PostAsJsonAsync("/admin/mcp", new { jsonrpc = "2.0", id = 1, method, @params = args });
        response.EnsureSuccessStatusCode();
        var body = await response.Content.ReadFromJsonAsync<JsonElement>();
        Assert.False(body.TryGetProperty("error", out _), body.ToString());
        return body.GetProperty("result");
    }

    internal sealed class AccessIssuer : IDisposable
    {
        private readonly RSA rsa = RSA.Create(2048);

        internal StaticJwksRetriever Retriever
        {
            get
            {
                var key = new RsaSecurityKey(rsa.ExportParameters(false)) { KeyId = "catalog-fixture" };
                var jwks = JsonSerializer.Serialize(new { keys = new[] { JsonWebKeyConverter.ConvertFromRSASecurityKey(key) } });
                return new StaticJwksRetriever(Issuer + "/cdn-cgi/access/certs", jwks);
            }
        }

        internal string Token(string? email = Operator, string? service = null)
        {
            var signing = new SigningCredentials(new RsaSecurityKey(rsa) { KeyId = "catalog-fixture" }, SecurityAlgorithms.RsaSha256);
            var claims = new List<Claim> { new("sub", "catalog-fixture") };
            if (email is not null)
                claims.Add(new("email", email));
            if (service is not null)
                claims.Add(new("common_name", service));
            return new JwtSecurityTokenHandler().WriteToken(new JwtSecurityToken(Issuer, Audience, claims,
                DateTime.UtcNow.AddMinutes(-1), DateTime.UtcNow.AddMinutes(5), signing));
        }

        public void Dispose() => rsa.Dispose();
    }
}
