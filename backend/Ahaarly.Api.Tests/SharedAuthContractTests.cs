using System.Net;
using System.Net.Http.Headers;
using System.Net.Http.Json;
using System.Text;
using System.Text.Json.Nodes;

namespace Ahaarly.Api.Tests;

public sealed class SharedAuthContractTests
{
    [Fact]
    public async Task RL_27_shared_auth_and_profile_examples_match_real_HTTP_contract()
    {
        var fixture = JsonNode.Parse(await File.ReadAllTextAsync(
            Path.Combine(AppContext.BaseDirectory, "contracts", "auth.json")))!.AsObject();
        using var issuer = new TestGoogleIssuer();
        await using var harness = await TestOrigin.CreateAsync(googleIssuer: issuer);
        using var client = harness.Factory.CreateClient();

        var request = fixture["signInRequest"]!.DeepClone().AsObject();
        request["idToken"] = issuer.MintIdToken("contract-subject", "contract@example.invalid",
            name: "Contract User", picture: "https://lh3.googleusercontent.com/a/avatar");
        using var login = await client.PostAsync("/api/v1/auth/google", JsonBody(request));
        Assert.Equal(HttpStatusCode.OK, login.StatusCode);
        var actual = JsonNode.Parse(await login.Content.ReadAsStringAsync())!.AsObject();
        var token = actual["sessionToken"]!.GetValue<string>();
        Assert.True(token.Length >= 42);
        Assert.True(DateTimeOffset.TryParse(actual["expiresAt"]!.GetValue<string>(), out _));
        var expected = fixture["signInResponse"]!.DeepClone().AsObject();
        actual["sessionToken"] = expected["sessionToken"]!.DeepClone();
        actual["expiresAt"] = expected["expiresAt"]!.DeepClone();
        NormalizeUser(actual["user"]!.AsObject(), expected["user"]!.AsObject());
        Assert.True(JsonNode.DeepEquals(expected, actual), "Sign-in response differs from shared contract.");

        client.DefaultRequestHeaders.Authorization = new AuthenticationHeaderValue("Bearer", token);
        using var update = await client.PutAsync("/api/v1/me/profile", JsonBody(fixture["profileRequest"]!));
        Assert.Equal(HttpStatusCode.OK, update.StatusCode);
        var expectedProfile = fixture["profileResponse"]!.AsObject();
        await AssertUserResponse(update, expectedProfile);
        using var me = await client.GetAsync("/api/v1/me");
        Assert.Equal(HttpStatusCode.OK, me.StatusCode);
        await AssertUserResponse(me, expectedProfile);
    }

    private static StringContent JsonBody(JsonNode value) =>
        new(value.ToJsonString(), Encoding.UTF8, "application/json");

    private static async Task AssertUserResponse(HttpResponseMessage response, JsonObject expected)
    {
        var actual = JsonNode.Parse(await response.Content.ReadAsStringAsync())!.AsObject();
        NormalizeUser(actual, expected);
        Assert.True(JsonNode.DeepEquals(expected, actual), "User response differs from shared contract.");
    }

    // Server-generated values must exist with their real wire types before normalization.
    private static void NormalizeUser(JsonObject actual, JsonObject expected)
    {
        Assert.True(Guid.TryParse(actual["id"]!.GetValue<string>(), out _));
        Assert.True(DateTimeOffset.TryParse(actual["createdAt"]!.GetValue<string>(), out _));
        Assert.True(DateTimeOffset.TryParse(actual["lastSeenAt"]!.GetValue<string>(), out _));
        Assert.Matches("^[0-9a-f]{64}$", actual["googleSubjectHash"]!.GetValue<string>());
        foreach (var field in new[] { "id", "createdAt", "lastSeenAt", "googleSubjectHash" })
            actual[field] = expected[field]!.DeepClone();
    }
}
