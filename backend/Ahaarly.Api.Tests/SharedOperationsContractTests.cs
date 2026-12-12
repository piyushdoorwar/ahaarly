using System.Net;
using System.Net.Http.Headers;
using System.Text;
using System.Text.Json.Nodes;
using Ahaarly.Api.Catalog;
using Ahaarly.Api.Identity;
using Microsoft.Extensions.DependencyInjection;

namespace Ahaarly.Api.Tests;

public sealed class SharedOperationsContractTests
{
    private static async Task<JsonObject> Fixture() => JsonNode.Parse(await File.ReadAllTextAsync(
        Path.Combine(AppContext.BaseDirectory, "contracts", "operations.json")))!.AsObject();

    private static StringContent Body(JsonNode value) => new(value.ToJsonString(), Encoding.UTF8, "application/json");

    private static async Task<JsonObject> Read(HttpResponseMessage response, HttpStatusCode status)
    {
        Assert.Equal(status, response.StatusCode);
        return JsonNode.Parse(await response.Content.ReadAsStringAsync())!.AsObject();
    }

    private static void Equal(JsonNode expected, JsonNode actual) =>
        Assert.True(JsonNode.DeepEquals(expected, actual), "Response differs from shared JSON contract.");

    private static void NormalizeGuid(JsonObject actual, JsonObject expected, string field)
    {
        Assert.True(Guid.TryParse(actual[field]!.GetValue<string>(), out var id) && id != Guid.Empty);
        actual[field] = expected[field]!.DeepClone();
    }

    private static void NormalizeDate(JsonObject actual, JsonObject expected, string field)
    {
        Assert.True(DateTimeOffset.TryParse(actual[field]!.GetValue<string>(), out _));
        actual[field] = expected[field]!.DeepClone();
    }

    [Fact]
    public async Task RL_27_shared_catalog_and_report_contracts_match_real_HTTP_endpoints()
    {
        var f = await Fixture();
        using var issuer = new TestGoogleIssuer();
        await using var origin = await TestOrigin.CreateAsync(googleIssuer: issuer,
            extraConfig: new Dictionary<string, string?> { ["Catalog:DailyDraftLimit"] = "1" });
        using var client = origin.Factory.CreateClient();
        var token = await origin.SignInAsync(client, issuer);
        client.DefaultRequestHeaders.Authorization = new AuthenticationHeaderValue("Bearer", token);
        var draft = f["draftRequest"]!.AsObject();
        var barcode = draft["barcode"]!.GetValue<string>();
        var path = "/api/v1/catalog/products/" + barcode;
        Equal(f["missingProduct"]!, await Read(await client.GetAsync(path), HttpStatusCode.NotFound));

        var accepted = await Read(await client.PostAsync("/api/v1/catalog/drafts", Body(draft)), HttpStatusCode.Accepted);
        NormalizeGuid(accepted, f["draftResponse"]!.AsObject(), "id");
        Equal(f["draftResponse"]!, accepted);
        var another = draft.DeepClone().AsObject();
        another["name"] = "Second invented snack";
        Equal(f["draftQuota"]!, await Read(await client.PostAsync("/api/v1/catalog/drafts", Body(another)),
            HttpStatusCode.TooManyRequests));

        using (var scope = origin.Factory.Services.CreateScope())
        {
            var catalog = scope.ServiceProvider.GetRequiredService<ProductCatalog>();
            await catalog.PublishAsync(new("add", ProductRules.Read(draft.ToJsonString()), 0), "operator@example.com", default);
        }
        var lookup = await Read(await client.GetAsync(path), HttpStatusCode.OK);
        NormalizeDate(lookup, f["lookupResponse"]!.AsObject(), "updatedAt");
        Equal(f["lookupResponse"]!, lookup);
        Equal(f["draftConflict"]!, await Read(await client.PostAsync("/api/v1/catalog/drafts", Body(draft)), HttpStatusCode.Conflict));
        Equal(f["capabilitiesResponse"]!, await Read(await client.GetAsync("/api/v1/catalog/capabilities"), HttpStatusCode.OK));
        using var local = await client.PostAsync("/api/v1/catalog/local-match", null);
        Assert.Equal(f["localMatchStatus"]!.GetValue<int>(), (int)local.StatusCode);
        Assert.Empty(await local.Content.ReadAsByteArrayAsync());

        using var report = await client.PostAsync("/api/v1/reports", Body(f["reportRequest"]!));
        Assert.Equal(f["reportStatus"]!.GetValue<int>(), (int)report.StatusCode);
        Assert.Empty(await report.Content.ReadAsByteArrayAsync());
        var invalid = f["reportRequest"]!.DeepClone().AsObject();
        invalid["reason"] = "unsupported";
        Equal(f["invalidReport"]!, await Read(await client.PostAsync("/api/v1/reports", Body(invalid)), HttpStatusCode.BadRequest));
        using var logout = await client.PostAsync("/api/v1/auth/logout", null);
        Assert.Equal(f["logoutStatus"]!.GetValue<int>(), (int)logout.StatusCode);
        Assert.Empty(await logout.Content.ReadAsByteArrayAsync());
        Equal(f["unauthorized"]!, await Read(await client.GetAsync("/api/v1/me"), HttpStatusCode.Unauthorized));
    }

    [Fact]
    public async Task RL_27_shared_deletion_and_waitlist_contracts_match_real_HTTP_endpoints()
    {
        var f = await Fixture();
        using var issuer = new TestGoogleIssuer();
        await using var origin = await TestOrigin.CreateAsync(googleIssuer: issuer);
        using var client = origin.Factory.CreateClient();
        var token = await origin.SignInAsync(client, issuer, "delete-contract", "delete@example.com");
        client.DefaultRequestHeaders.Authorization = new AuthenticationHeaderValue("Bearer", token);
        var receipt = await Read(await client.PostAsync("/api/v1/me/deletion-request", null), HttpStatusCode.OK);
        var reference = Guid.Parse(receipt["reference"]!.GetValue<string>());
        NormalizeGuid(receipt, f["deletionResponse"]!.AsObject(), "reference");
        NormalizeDate(receipt, f["deletionResponse"]!.AsObject(), "requestedAt");
        Equal(f["deletionResponse"]!, receipt);

        var login = new JsonObject { ["idToken"] = issuer.MintIdToken("delete-contract", "delete@example.com") };
        var pending = await Read(await client.PostAsync("/api/v1/auth/google", Body(login)), HttpStatusCode.Forbidden);
        NormalizeGuid(pending, f["pendingDeletion"]!.AsObject(), "reference");
        NormalizeDate(pending, f["pendingDeletion"]!.AsObject(), "requestedAt");
        Equal(f["pendingDeletion"]!, pending);
        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            Assert.Equal("delete@example.com", await AccountDeletionEndpoints.Complete(db, reference, default));
        }
        var completed = await Read(await client.PostAsync("/api/v1/auth/google", Body(login)), HttpStatusCode.Conflict);
        NormalizeGuid(completed, f["completedDeletion"]!.AsObject(), "reference");
        NormalizeDate(completed, f["completedDeletion"]!.AsObject(), "deletedAt");
        Equal(f["completedDeletion"]!, completed);

        await using var capped = await TestOrigin.CreateAsync(googleIssuer: issuer,
            extraConfig: new Dictionary<string, string?> { ["Accounts:Cap"] = "0" });
        using var waiting = capped.Factory.CreateClient();
        var signIn = new JsonObject { ["idToken"] = issuer.MintIdToken("wait-contract", "wait@example.com") };
        var wait = await Read(await waiting.PostAsync("/api/v1/auth/google", Body(signIn)), HttpStatusCode.Forbidden);
        NormalizeGuid(wait, f["waitlisted"]!.AsObject(), "accountId");
        Equal(f["waitlisted"]!, wait);
    }
}
