using System.Diagnostics;
using System.Net;
using System.Net.Http.Headers;
using System.Net.Http.Json;
using System.Text.Json;
using Ahaarly.Api.Catalog;
using Ahaarly.Api.Identity;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.Configuration;
using Microsoft.Extensions.DependencyInjection;
using Npgsql;
using Xunit.Abstractions;

namespace Ahaarly.Api.Tests;

// No production connection string accepted: the runner provides only a loopback port.
// Each run owns a freshly created database; the default SQLite suite remains unchanged.
public sealed class IsolatedPostgresFactAttribute : FactAttribute
{
    public IsolatedPostgresFactAttribute()
    {
        if (string.IsNullOrEmpty(Environment.GetEnvironmentVariable("AHAARLY_TEST_POSTGRES_PORT")))
            Skip = "Run against the isolated loopback PostgreSQL fixture.";
    }
}

public sealed class PostgresAdmissionTests(ITestOutputHelper output)
{
    [IsolatedPostgresFact]
    public async Task GA_11a_RL_30_returning_signins_lock_waits_fifo_capacity_and_session_lifecycle()
    {
        var port = int.Parse(Environment.GetEnvironmentVariable("AHAARLY_TEST_POSTGRES_PORT")!);
        var databaseName = "ahaarly_ga_" + Guid.NewGuid().ToString("N");
        var connection = new NpgsqlConnectionStringBuilder
        {
            Host = "127.0.0.1", Port = port, Username = "postgres", Database = "postgres",
            Pooling = false, Timeout = 5, CommandTimeout = 15,
        };
        await using var admin = new NpgsqlConnection(connection.ConnectionString);
        await admin.OpenAsync();
        await using (var create = new NpgsqlCommand($"CREATE DATABASE {databaseName}", admin))
            await create.ExecuteNonQueryAsync();
        connection.Database = databaseName;
        try
        {
            await ExerciseAsync(connection.ConnectionString);
        }
        finally
        {
            await using var drop = new NpgsqlCommand($"DROP DATABASE {databaseName} WITH (FORCE)", admin);
            await drop.ExecuteNonQueryAsync();
        }
    }

    private async Task ExerciseAsync(string isolated)
    {
        using var issuer = new TestGoogleIssuer();
        var tokens = Enumerable.Range(0, 6)
            .Select(i => issuer.MintIdToken($"fixture-{i}", $"fixture-{i}@example.com")).ToArray();
        var config = new Dictionary<string, string?> { ["Accounts:Cap"] = "1", ["RateLimits:SignInPerMinute"] = "200" };
        await using var first = await TestOrigin.CreateAsync(googleIssuer: issuer, extraConfig: config, isolatedPostgres: isolated);
        await using var second = await TestOrigin.CreateAsync(googleIssuer: issuer, extraConfig: config, isolatedPostgres: isolated);
        using var a = first.Factory.CreateClient();
        using var b = second.Factory.CreateClient();
        a.Timeout = b.Timeout = TimeSpan.FromSeconds(20);

        async Task<(HttpStatusCode Status, JsonElement Body, double Ms)> SignIn(HttpClient client, int i, Guid? expected = null)
        {
            var start = Stopwatch.GetTimestamp();
            using var response = await client.PostAsJsonAsync("/api/v1/auth/google", new { idToken = tokens[i], expectedAccountId = expected });
            var body = await response.Content.ReadFromJsonAsync<JsonElement>();
            return (response.StatusCode, body, Stopwatch.GetElapsedTime(start).TotalMilliseconds);
        }
        var active = await SignIn(a, 0);
        Assert.Equal(HttpStatusCode.OK, active.Status);
        var waiting = await SignIn(b, 1);
        Assert.Equal(HttpStatusCode.Forbidden, waiting.Status);
        Assert.Equal("waitlisted", waiting.Body.GetProperty("error").GetString());
        var oldest = waiting.Body.GetProperty("accountId").GetGuid();
        Assert.Equal(1, waiting.Body.GetProperty("position").GetInt32());
        Assert.False(waiting.Body.TryGetProperty("sessionToken", out _));
        var later = await SignIn(a, 2);
        Assert.Equal(HttpStatusCode.Forbidden, later.Status);
        Assert.Equal(2, later.Body.GetProperty("position").GetInt32());
        var laterId = later.Body.GetProperty("accountId").GetGuid();

        // Warmed HTTP baseline, same concurrency and returning account across two origins.
        var baseline = await Task.WhenAll(Enumerable.Range(0, 12).Select(i => SignIn(i % 2 == 0 ? a : b, 0)));
        Assert.All(baseline, x => Assert.Equal(HttpStatusCode.OK, x.Status));
        output.WriteLine($"GA-11a returning-only n={baseline.Length} p95_ms={P95(baseline.Select(x => x.Ms)):F2}");

        // Prove the real DB lock blocks a returning request, not only the local semaphore.
        await using (var blocker = new NpgsqlConnection(isolated))
        await using (var observer = new NpgsqlConnection(isolated))
        {
            await blocker.OpenAsync();
            await observer.OpenAsync();
            await using var tx = await blocker.BeginTransactionAsync();
            await using var command = new NpgsqlCommand("LOCK TABLE identity.users IN SHARE ROW EXCLUSIVE MODE", blocker, tx);
            await command.ExecuteNonQueryAsync();
            var pending = SignIn(b, 0);
            var observed = false;
            var start = Stopwatch.GetTimestamp();
            try
            {
                for (var attempt = 0; attempt < 100 && !pending.IsCompleted; attempt++)
                {
                    await using var sample = new NpgsqlCommand(
                        "SELECT EXISTS (SELECT 1 FROM pg_stat_activity WHERE datname = current_database() AND wait_event_type = 'Lock' AND query LIKE 'LOCK TABLE identity.users%')", observer);
                    if ((bool)(await sample.ExecuteScalarAsync())!) { observed = true; break; }
                    await Task.Delay(25);
                }
            }
            finally { await tx.RollbackAsync(); }
            var blocked = await pending;
            Assert.True(observed, "Expected PostgreSQL lock wait on returning sign-in");
            Assert.Equal(HttpStatusCode.OK, blocked.Status);
            output.WriteLine($"GA-11a controlled lock observed={observed} observation_ms={Stopwatch.GetElapsedTime(start).TotalMilliseconds:F2} request_ms={blocked.Ms:F2}");
        }

        // The same returning load overlaps new signups, queue checks and the exact
        // admission operation used by the operator/reconciliation path.
        first.Factory.Services.GetRequiredService<IConfiguration>()["Accounts:Cap"] = "2";
        second.Factory.Services.GetRequiredService<IConfiguration>()["Accounts:Cap"] = "2";
        async Task Admit()
        {
            using var scope = second.Factory.Services.CreateScope();
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var admission = scope.ServiceProvider.GetRequiredService<AccountAdmission>();
            await admission.RunAsync(db, () => admission.AdmitAvailableAsync(db, 1, CancellationToken.None), CancellationToken.None);
        }
        var mixed = Enumerable.Range(0, 12).Select(i => SignIn(i % 2 == 0 ? a : b, 0)).ToArray();
        var newcomers = Enumerable.Range(3, 3).Select(i => SignIn(i % 2 == 0 ? a : b, i)).ToArray();
        var laterCheck = SignIn(b, 2, laterId);
        var admissionTask = Admit();
        await Task.WhenAll(mixed.Cast<Task>().Concat(newcomers.Cast<Task>()).Append(laterCheck).Append(admissionTask));
        Assert.All(mixed, x => Assert.Equal(HttpStatusCode.OK, x.Result.Status));
        Assert.All(newcomers, x => { Assert.Equal(HttpStatusCode.Forbidden, x.Result.Status); Assert.False(x.Result.Body.TryGetProperty("sessionToken", out _)); });
        Assert.Equal(HttpStatusCode.Forbidden, laterCheck.Result.Status);
        var admitted = await SignIn(a, 1, oldest);
        Assert.Equal(HttpStatusCode.OK, admitted.Status);
        Assert.Equal(oldest, admitted.Body.GetProperty("user").GetProperty("id").GetGuid());
        output.WriteLine($"GA-11a mixed n={mixed.Length} p95_ms={P95(mixed.Select(x => x.Result.Ms)):F2}");
        using (var scope = first.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            Assert.Equal(2, await db.Users.CountAsync(x => x.DisabledAt == null && x.WaitlistedAt == null));
            Assert.Equal(4, await db.Users.CountAsync(x => x.WaitlistedAt != null));
            Assert.Equal(26, await db.Users.Where(x => x.GoogleSub == "fixture-0").Select(x => x.SignInCount).SingleAsync());
            Assert.Equal(0, await db.Sessions.CountAsync(x => x.User.WaitlistedAt != null));
            Assert.Equal(await db.Sessions.CountAsync(), await db.Sessions.Select(x => x.TokenHash).Distinct().CountAsync());
        }

        // Same real PostgreSQL lifecycle: revoke session, block suspended sign-in,
        // cancel deletion, then confirm the restored account and queue still agree.
        var oldSession = active.Body.GetProperty("sessionToken").GetString();
        using var authenticated = first.Factory.CreateClient();
        authenticated.DefaultRequestHeaders.Authorization = new AuthenticationHeaderValue("Bearer", oldSession);
        using var requested = await authenticated.PostAsync("/api/v1/me/deletion-request", null);
        Assert.Equal(HttpStatusCode.OK, requested.StatusCode);
        var reference = (await requested.Content.ReadFromJsonAsync<JsonElement>()).GetProperty("reference").GetGuid();
        using var revoked = await authenticated.GetAsync("/api/v1/me");
        Assert.Equal(HttpStatusCode.Unauthorized, revoked.StatusCode);
        var suspended = await SignIn(b, 0);
        Assert.Equal(HttpStatusCode.Forbidden, suspended.Status);
        Assert.Equal("deletion_pending", suspended.Body.GetProperty("error").GetString());
        using var restored = await b.PostAsJsonAsync("/api/v1/auth/google", new { idToken = tokens[0], cancelDeletion = true, deletionReference = reference });
        Assert.Equal(HttpStatusCode.OK, restored.StatusCode);
        var restoredUser = (await restored.Content.ReadFromJsonAsync<JsonElement>()).GetProperty("user");
        Assert.Equal(active.Body.GetProperty("user").GetProperty("id").GetGuid(), restoredUser.GetProperty("id").GetGuid());
        using var final = first.Factory.Services.CreateScope();
        var finalDb = final.ServiceProvider.GetRequiredService<CatalogDb>();
        Assert.Empty(await finalDb.Deletions.ToListAsync());
        Assert.Equal(2, await finalDb.Users.CountAsync(x => x.DisabledAt == null && x.WaitlistedAt == null));
    }

    private static double P95(IEnumerable<double> samples)
    {
        var sorted = samples.Order().ToArray();
        return sorted[(int)Math.Ceiling(sorted.Length * .95) - 1];
    }
}
