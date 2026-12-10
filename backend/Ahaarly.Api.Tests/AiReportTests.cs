using System.Net;
using System.Net.Http.Headers;
using System.Net.Http.Json;
using System.Text.Json;
using Ahaarly.Api.Catalog;
using Ahaarly.Api.Identity;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.DependencyInjection;

namespace Ahaarly.Api.Tests;

public sealed class AiReportTests
{
    [Fact]
    public async Task PB_10_reports_do_not_consume_the_sign_in_ip_bucket()
    {
        using var issuer = new TestGoogleIssuer();
        await using var harness = await TestOrigin.CreateAsync(googleIssuer: issuer);
        using var client = harness.Factory.CreateClient();
        var token = issuer.MintIdToken("report-bucket-sub", "bucket@example.com");
        var login = await (await client.PostAsJsonAsync("/api/v1/auth/google", new { idToken = token })).Content.ReadFromJsonAsync<JsonElement>();
        client.DefaultRequestHeaders.Authorization = new AuthenticationHeaderValue("Bearer", login.GetProperty("sessionToken").GetString());
        var invalid = new ReplyReportRequest(Guid.NewGuid(), "Invented reply", "invalid", null, null, null, "0.0.0-dev");
        for (var i = 0; i < 25; i++)
            Assert.Equal(HttpStatusCode.BadRequest, (await client.PostAsJsonAsync("/api/v1/reports", invalid)).StatusCode);
        client.DefaultRequestHeaders.Authorization = null;
        Assert.Equal(HttpStatusCode.OK, (await client.PostAsJsonAsync("/api/v1/auth/google", new { idToken = token })).StatusCode);
    }

    [Fact]
    public async Task RP_03_report_requires_authentication_limits_per_account_and_deduplicates_retries()
    {
        using var issuer = new TestGoogleIssuer();
        await using var harness = await TestOrigin.CreateAsync(googleIssuer: issuer);
        using var client = harness.Factory.CreateClient();
        var request = new ReplyReportRequest(Guid.NewGuid(), "Invented reply", "misleading", null, "fixture-model", "2026-12-10.1", "0.0.0-dev");
        Assert.Equal(HttpStatusCode.Unauthorized, (await client.PostAsJsonAsync("/api/v1/reports", request)).StatusCode);
        var login = await (await client.PostAsJsonAsync("/api/v1/auth/google", new { idToken = issuer.MintIdToken("report-test-sub", "report@example.com") })).Content.ReadFromJsonAsync<JsonElement>();
        client.DefaultRequestHeaders.Authorization = new AuthenticationHeaderValue("Bearer", login.GetProperty("sessionToken").GetString());
        Assert.Equal(HttpStatusCode.BadRequest, (await client.PostAsJsonAsync("/api/v1/reports", request with { Reason = "invalid" })).StatusCode);
        Assert.Equal(HttpStatusCode.BadRequest, (await client.PostAsJsonAsync("/api/v1/reports", request with { Comment = new string('x', 501) })).StatusCode);
        for (var i = 0; i < 5; i++)
            Assert.Equal(HttpStatusCode.NoContent, (await client.PostAsJsonAsync("/api/v1/reports", request)).StatusCode);
        using var limited = await client.PostAsJsonAsync("/api/v1/reports", request with { Id = Guid.NewGuid() });
        Assert.Equal(HttpStatusCode.TooManyRequests, limited.StatusCode);
        Assert.True(limited.Headers.RetryAfter?.Delta?.TotalSeconds > 0);
        using var scope = harness.Factory.Services.CreateScope();
        var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
        var report = await db.Reports.SingleAsync();
        Assert.Equal(request.Reply, report.Reply);
        Assert.Equal(login.GetProperty("user").GetProperty("id").GetGuid(), report.ReporterId);
    }

    [Fact]
    public void RP_03_report_validation_excludes_credential_like_values()
    {
        var valid = new ReplyReportRequest(Guid.NewGuid(), "Invented reply", "other", null, null, null, "0.0.0-dev");
        Assert.True(ReportRules.Valid(valid));
        Assert.False(ReportRules.Valid(valid with { Reply = "" }));
        Assert.False(ReportRules.Valid(valid with { Comment = "sk-" + "ant-example" }));
    }
}
