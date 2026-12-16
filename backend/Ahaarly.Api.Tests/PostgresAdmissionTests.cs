using System.Diagnostics;
using System.Collections.Concurrent;
using System.Data.Common;
using Microsoft.EntityFrameworkCore.Diagnostics;
using System.Net;
using System.Net.Http.Headers;
using System.Net.Http.Json;
using System.Text.Json;
using Ahaarly.Api.Catalog;
using Ahaarly.Api.Admin;
using Ahaarly.Api.Credits;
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
    public async Task HA_30_HA_31_HA_35_two_origins_serialize_key_and_config_updates_and_ignore_stale_rejection()
    {
        var port = int.Parse(Environment.GetEnvironmentVariable("AHAARLY_TEST_POSTGRES_PORT")!);
        var name = "ahaarly_ha_" + Guid.NewGuid().ToString("N");
        var connection = new NpgsqlConnectionStringBuilder
        {
            Host = "127.0.0.1", Port = port, Username = "postgres", Database = "postgres",
            Pooling = false, Timeout = 5, CommandTimeout = 15,
        };
        await using var owner = new NpgsqlConnection(connection.ConnectionString);
        await owner.OpenAsync();
        await using (var create = new NpgsqlCommand($"CREATE DATABASE {name}", owner))
            await create.ExecuteNonQueryAsync();
        connection.Database = name;
        try
        {
            using var access = new CatalogAdminTests.AccessIssuer();
            var config = new Dictionary<string, string?>
            {
                ["HostedAi:KeyEncryptionKey"] = Convert.ToBase64String(new byte[32]),
            };
            var gateway = new AdminAiReviewTests.FakeAnthropic();
            await using var first = await AdminAiReviewTests.OriginAsync(access, config, gateway.Register, connection.ConnectionString);
            await using var second = await AdminAiReviewTests.OriginAsync(access, config, gateway.Register, connection.ConnectionString);
            using var a = AdminAiReviewTests.Admin(first, access.Token());
            using var b = AdminAiReviewTests.Admin(second, access.Token());
            const string path = "/admin/settings/hosted-ai";
            Dictionary<string, string> Save(string key) => new() { ["intent"] = "save", ["apiKey"] = key, ["reason"] = "Test rotation" };
            var results = await Task.WhenAll(
                AdminAiReviewTests.PostForm(a, path, Save("fixture-hosted-first-origin")),
                AdminAiReviewTests.PostForm(b, path, Save("fixture-hosted-second-origin")));
            Assert.All(results, response => Assert.Equal(HttpStatusCode.Found, response.StatusCode));
            using var scopeA = first.Factory.Services.CreateScope();
            var dbA = scopeA.ServiceProvider.GetRequiredService<CatalogDb>();
            var storeA = scopeA.ServiceProvider.GetRequiredService<HostedAiKeyStore>();
            Assert.Single(await dbA.HostedAiKeys.AsNoTracking().ToListAsync());
            Assert.Equal(2, await dbA.Audit.CountAsync(audit => audit.Action == "hosted_ai_key_saved"));
            var old = (await storeA.ReadCredentialAsync(dbA, default))!;
            const string replacement = "fixture-hosted-key-replacement";
            Assert.Equal(HttpStatusCode.Found, (await AdminAiReviewTests.PostForm(b, path, Save(replacement))).StatusCode);
            await storeA.MarkRejectedAsync(dbA, old, default);
            Assert.Equal(replacement, await storeA.ReadActiveKeyAsync(dbA, default));
            Assert.Null((await storeA.GetStatusAsync(dbA, default)).RejectedAt);
            await storeA.RecordUsedAsync(dbA, old, default);
            Assert.Null((await storeA.GetStatusAsync(dbA, default)).LastUsedAt);
            var configA = scopeA.ServiceProvider.GetRequiredService<HostedAiConfigCache>();
            Assert.True((await configA.GetActiveAsync(dbA, default)).Settings.HostedAiOn);
            var updates = await Task.WhenAll(
                AdminAiReviewTests.PostForm(a, AdminHostedAiConfigTests.Limits, AdminHostedAiConfigTests.LimitForm()),
                AdminAiReviewTests.PostForm(b, AdminHostedAiConfigTests.Limits, AdminHostedAiConfigTests.LimitForm()));
            Assert.Single(updates, response => response.StatusCode == HttpStatusCode.Found);
            Assert.Single(updates, response => response.StatusCode == HttpStatusCode.Conflict);
            Assert.False((await configA.GetActiveAsync(dbA, default)).Settings.HostedAiOn);
            Assert.Equal(2, await dbA.HostedAiSettingsVersions.CountAsync());
            Assert.Equal(1, await dbA.Audit.CountAsync(audit => audit.Action == "hosted_ai_settings_version_created"));

        }
        finally
        {
            await using var drop = new NpgsqlCommand($"DROP DATABASE {name} WITH (FORCE)", owner);
            await drop.ExecuteNonQueryAsync();
        }
    }

    [IsolatedPostgresFact]
    public async Task AV_11_18_two_origins_serialize_quota_key_lifecycle_and_atomic_application()
    {
        var port = int.Parse(Environment.GetEnvironmentVariable("AHAARLY_TEST_POSTGRES_PORT")!);
        var name = "ahaarly_av_" + Guid.NewGuid().ToString("N");
        var connection = new NpgsqlConnectionStringBuilder
        {
            Host = "127.0.0.1", Port = port, Username = "postgres", Database = "postgres",
            Pooling = false, Timeout = 5, CommandTimeout = 15,
        };
        await using var owner = new NpgsqlConnection(connection.ConnectionString);
        await owner.OpenAsync();
        await using (var create = new NpgsqlCommand($"CREATE DATABASE {name}", owner))
            await create.ExecuteNonQueryAsync();
        connection.Database = name;
        try
        {
            using var keys = new CatalogAdminTests.AccessIssuer();
            var config = AdminAiReviewTests.Configured();
            config["AdminAi:DailyChecks"] = "1";
            var entered = new TaskCompletionSource(TaskCreationOptions.RunContinuationsAsynchronously);
            var release = new TaskCompletionSource(TaskCreationOptions.RunContinuationsAsynchronously);
            var anthropic = new AdminAiReviewTests.FakeAnthropic
            {
                Review = async ct =>
                {
                    entered.TrySetResult();
                    await release.Task.WaitAsync(ct);
                    return AdminAiCheckTests.Reply(AdminAiCheckTests.Review("""
                        {"flags":[],"suggestions":[{"field":"protein_g","value":20,"url":"BRAND","quote":"Protein 20 g","basis":"per_100g","servingAmount":0,"servingUnit":"none","barcodeOnPage":"same"}],"identity":{"sameProduct":"yes","reason":"Same pack."}}
                        """));
                }
            };
            await using var first = await AdminAiReviewTests.OriginAsync(keys, config, anthropic.Register, connection.ConnectionString);
            await using var second = await AdminAiReviewTests.OriginAsync(keys, config, anthropic.Register, connection.ConnectionString);
            using var a = AdminAiReviewTests.Admin(first, keys.Token());
            using var b = AdminAiReviewTests.Admin(second, keys.Token());
            Assert.Equal(HttpStatusCode.Found, (await AdminAiReviewTests.PostForm(a, "/admin/settings/ai", AdminAiReviewTests.SaveKey())).StatusCode);
            Assert.Equal(HttpStatusCode.Found, (await AdminAiReviewTests.PostForm(a, "/admin/review/new", AdminAiReviewTests.ProductForm())).StatusCode);
            Guid draftId;
            string barcode;
            await using (var scope = first.Factory.Services.CreateAsyncScope())
            {
                var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
                var draft = await db.Drafts.AsNoTracking().SingleAsync();
                draftId = draft.Id; barcode = draft.Barcode;
            }
            var path = $"/admin/review/{barcode}/check/{draftId}";
            var requestId = Guid.CreateVersion7();
            var form = new Dictionary<string, string> { ["requestId"] = requestId.ToString("D") };
            var running = AdminAiReviewTests.PostForm(a, path, form);
            try
            {
                await entered.Task.WaitAsync(TimeSpan.FromSeconds(10));
                Assert.Equal(HttpStatusCode.Conflict, (await AdminAiReviewTests.PostForm(b, path, form)).StatusCode);
                Assert.Equal(HttpStatusCode.Conflict, (await AdminAiReviewTests.PostForm(b, path, [])).StatusCode);
                Assert.Equal(HttpStatusCode.Conflict, (await AdminAiReviewTests.PostForm(b, "/admin/settings/ai", new() { ["intent"] = "remove" })).StatusCode);
                await using var scope = second.Factory.Services.CreateAsyncScope();
                var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
                Assert.Equal("pending", (await db.AiChecks.AsNoTracking().SingleAsync()).Outcome);
            }
            finally { release.TrySetResult(); }
            Assert.Equal(HttpStatusCode.Found, (await running).StatusCode);
            Assert.Equal(HttpStatusCode.Found, (await AdminAiReviewTests.PostForm(b, path, form)).StatusCode);
            Assert.Equal((HttpStatusCode)429, (await AdminAiReviewTests.PostForm(b, path, [])).StatusCode);
            Assert.Single(anthropic.Requests);

            // Fail the receipt update at the database boundary; the entire revision
            // transaction must roll back, regardless of SQL command ordering.
            await using var fault = new NpgsqlConnection(connection.ConnectionString);
            await fault.OpenAsync();
            await using (var install = new NpgsqlCommand("""
                CREATE FUNCTION catalog.fail_ai_apply() RETURNS trigger LANGUAGE plpgsql AS $$
                BEGIN
                    IF NEW."AppliedAt" IS NOT NULL THEN RAISE EXCEPTION 'synthetic apply failure'; END IF;
                    RETURN NEW;
                END; $$;
                CREATE TRIGGER fail_ai_apply BEFORE UPDATE ON catalog.admin_ai_checks
                FOR EACH ROW EXECUTE FUNCTION catalog.fail_ai_apply();
                """, fault))
                await install.ExecuteNonQueryAsync();
            var apply = $"/admin/review/{barcode}/apply/{requestId}";
            try
            {
                using var failed = await AdminAiReviewTests.PostForm(a, apply, new() { ["apply"] = "0" });
                Assert.Equal(HttpStatusCode.ServiceUnavailable, failed.StatusCode);
                await using var scope = first.Factory.Services.CreateAsyncScope();
                var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
                Assert.Equal(draftId, (await db.Drafts.AsNoTracking().SingleAsync()).Id);
                Assert.Null((await db.AiChecks.AsNoTracking().SingleAsync()).AppliedAt);
                Assert.Empty(await db.Audit.Where(row => row.Action == "update_draft").ToListAsync());
            }
            finally
            {
                await using var remove = new NpgsqlCommand("DROP TRIGGER fail_ai_apply ON catalog.admin_ai_checks; DROP FUNCTION catalog.fail_ai_apply();", fault);
                await remove.ExecuteNonQueryAsync();
            }
            var attempts = await Task.WhenAll(
                AdminAiReviewTests.PostForm(a, apply, new() { ["apply"] = "0" }),
                AdminAiReviewTests.PostForm(b, apply, new() { ["apply"] = "0" }));
            Assert.Single(attempts, result => result.StatusCode == HttpStatusCode.Found);
            Assert.Single(attempts, result => result.StatusCode == HttpStatusCode.Conflict);
            await using (var scope = first.Factory.Services.CreateAsyncScope())
            {
                var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
                var revision = await db.Drafts.AsNoTracking().SingleAsync(row => row.ReviewedAt == null);
                Assert.NotEqual(draftId, revision.Id);
                Assert.Equal(20m, ProductRules.Read(revision.Document).Nutrients!["protein_g"]);
                Assert.NotNull((await db.AiChecks.AsNoTracking().SingleAsync()).AppliedAt);
                Assert.Single(await db.Audit.Where(row => row.Action == "update_draft").ToListAsync());
                Assert.Empty(await db.Products.ToListAsync());
            }
            Assert.Equal(HttpStatusCode.Found, (await AdminAiReviewTests.PostForm(b, "/admin/settings/ai", new() { ["intent"] = "remove" })).StatusCode);
        }
        finally
        {
            await using var drop = new NpgsqlCommand($"DROP DATABASE {name} WITH (FORCE)", owner);
            await drop.ExecuteNonQueryAsync();
        }
    }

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


    [IsolatedPostgresFact]
    public async Task RL_30_SC_09_concurrent_catalog_drafts_respect_daily_quota_and_retry_identity()
    {
        var port = int.Parse(Environment.GetEnvironmentVariable("AHAARLY_TEST_POSTGRES_PORT")!);
        var databaseName = "ahaarly_sc_" + Guid.NewGuid().ToString("N");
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
            const int limit = 3;
            using var issuer = new TestGoogleIssuer();
            var config = new Dictionary<string, string?>
            {
                ["Catalog:DailyDraftLimit"] = limit.ToString(),
                ["RateLimits:AccountPerMinute"] = "200",
            };
            await using var first = await TestOrigin.CreateAsync(googleIssuer: issuer, extraConfig: config,
                isolatedPostgres: connection.ConnectionString);
            await using var second = await TestOrigin.CreateAsync(googleIssuer: issuer, extraConfig: config,
                isolatedPostgres: connection.ConnectionString);
            using var a = first.Factory.CreateClient();
            using var b = second.Factory.CreateClient();
            a.Timeout = b.Timeout = TimeSpan.FromSeconds(30);
            var token = await first.SignInAsync(a, issuer, "quota-fixture", "quota-fixture@example.com");
            a.DefaultRequestHeaders.Authorization = b.DefaultRequestHeaders.Authorization =
                new AuthenticationHeaderValue("Bearer", token);

            // Use distinct valid GTINs so the per-barcode advisory lock cannot serialize
            // all writes. Both origins must contend on the same account/day quota row.
            static ProductData Product(int index)
            {
                var body = $"8901234500{index:D2}";
                var weighted = body.Select((digit, i) => (digit - '0') * (i % 2 == 0 ? 1 : 3)).Sum();
                return CatalogFixtures.Product with
                {
                    Barcode = body + ((10 - weighted % 10) % 10),
                    AppVersion = "0.3.0", LabelReader = "claude_image", Capture = "chat",
                };
            }
            async Task<(int Index, HttpStatusCode Status, JsonElement Body)> Submit(HttpClient client, int index)
            {
                using var response = await client.PostAsJsonAsync("/api/v1/catalog/drafts", Product(index));
                if (response.StatusCode == HttpStatusCode.TooManyRequests)
                    Assert.True(response.Headers.Contains("Retry-After"));
                return (index, response.StatusCode, await response.Content.ReadFromJsonAsync<JsonElement>());
            }

            var batch = await Task.WhenAll(Enumerable.Range(0, 12)
                .Select(i => Submit(i % 2 == 0 ? a : b, i)));
            var accepted = batch.Where(r => r.Status == HttpStatusCode.Accepted).ToArray();
            Assert.Equal(limit, accepted.Length);
            var rejected = batch.Where(r => r.Status != HttpStatusCode.Accepted).ToArray();
            Assert.Equal(12 - limit, rejected.Length);
            Assert.All(rejected, r =>
            {
                Assert.Equal(HttpStatusCode.TooManyRequests, r.Status);
                Assert.Equal("daily_draft_limit", r.Body.GetProperty("error").GetString());
            });
            Assert.Equal(limit, accepted.Select(r => r.Body.GetProperty("id").GetGuid()).Distinct().Count());

            // Retrying an accepted draft after the quota is exhausted must still return
            // the original ID, including across the other API origin.
            var winner = accepted[0];
            var retries = await Task.WhenAll(Submit(a, winner.Index), Submit(b, winner.Index));
            Assert.All(retries, r =>
            {
                Assert.Equal(HttpStatusCode.Accepted, r.Status);
                Assert.Equal(winner.Body.GetProperty("id").GetGuid(), r.Body.GetProperty("id").GetGuid());
            });

            // An unrelated account has its own quota, even when it submits the same barcode.
            using var other = second.Factory.CreateClient();
            var otherToken = await second.SignInAsync(other, issuer, "quota-other", "quota-other@example.com");
            other.DefaultRequestHeaders.Authorization = new AuthenticationHeaderValue("Bearer", otherToken);
            var independent = await Submit(other, winner.Index);
            Assert.Equal(HttpStatusCode.Accepted, independent.Status);
            Assert.NotEqual(winner.Body.GetProperty("id").GetGuid(), independent.Body.GetProperty("id").GetGuid());

            using var scope = first.Factory.Services.CreateScope();
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var userId = await db.Users.Where(x => x.GoogleSub == "quota-fixture").Select(x => x.Id).SingleAsync();
            var otherId = await db.Users.Where(x => x.GoogleSub == "quota-other").Select(x => x.Id).SingleAsync();
            Assert.Equal(limit, await db.Drafts.CountAsync(x => x.SubmitterId == userId && x.ReviewedAt == null));
            Assert.Equal(1, await db.Drafts.CountAsync(x => x.SubmitterId == otherId && x.ReviewedAt == null));
            Assert.Equal(limit, await db.Set<CatalogDraftQuota>().Where(x => x.UserId == userId).Select(x => x.Count).SingleAsync());
            Assert.Equal(1, await db.Set<CatalogDraftQuota>().Where(x => x.UserId == otherId).Select(x => x.Count).SingleAsync());
            Assert.Empty(await db.Products.ToListAsync());
            output.WriteLine($"RL-30/SC-09 concurrent distinct drafts accepted={accepted.Length} rejected={rejected.Length}; retries reused ID");
        }
        finally
        {
            await using var drop = new NpgsqlCommand($"DROP DATABASE {databaseName} WITH (FORCE)", admin);
            await drop.ExecuteNonQueryAsync();
        }
    }


    [IsolatedPostgresFact]
    public async Task RL_30_GA_L2_real_serialization_conflict_rereads_winning_deletion()
    {
        var port = int.Parse(Environment.GetEnvironmentVariable("AHAARLY_TEST_POSTGRES_PORT")!);
        var databaseName = "ahaarly_delete_" + Guid.NewGuid().ToString("N");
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
            using var issuer = new TestGoogleIssuer();
            await using var harness = await TestOrigin.CreateAsync(googleIssuer: issuer,
                isolatedPostgres: connection.ConnectionString);
            using var winner = harness.Factory.CreateClient();
            using var app = harness.Factory.CreateClient();
            winner.Timeout = app.Timeout = TimeSpan.FromSeconds(20);
            const string subject = "deletion-conflict-fixture";
            var token = await harness.SignInAsync(app, issuer, subject, "deletion-conflict@example.com");
            app.DefaultRequestHeaders.Authorization = new AuthenticationHeaderValue("Bearer", token);
            var idToken = issuer.MintIdToken(subject, "deletion-conflict@example.com");

            using var scope = harness.Factory.Services.CreateScope();
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var attempts = 0;
            var observedSerializationFailure = false;
            Guid winningReference = Guid.Empty;
            var resolved = await AccountDeletionEndpoints.RunSerializable(db, async () =>
            {
                if (++attempts == 1)
                {
                    // Establish a serializable snapshot and retain a tracked account.
                    // The independent HTTP transaction commits deletion after that read.
                    var stale = await db.Users.SingleAsync(x => x.GoogleSub == subject);
                    Assert.Null(stale.DisabledAt);
                    using var response = await winner.PostAsJsonAsync("/api/v1/account/deletion-request", new { idToken });
                    Assert.Equal(HttpStatusCode.OK, response.StatusCode);
                    winningReference = (await response.Content.ReadFromJsonAsync<JsonElement>())
                        .GetProperty("reference").GetGuid();
                    Assert.NotEqual(Guid.Empty, winningReference);

                    // A write to the changed row using the old PostgreSQL snapshot must
                    // fail with a real 40001, not an injected exception or SQLite error.
                    stale.DisabledAt = db.Now().AddMinutes(-1);
                    try
                    {
                        await db.SaveChangesAsync();
                    }
                    catch (Exception error) when (error.GetBaseException() is PostgresException
                        { SqlState: PostgresErrorCodes.SerializationFailure })
                    {
                        observedSerializationFailure = true;
                        throw;
                    }
                    throw new InvalidOperationException("Expected PostgreSQL serialization failure");
                }

                Assert.Empty(db.ChangeTracker.Entries());
                var current = await db.Users.SingleAsync(x => x.GoogleSub == subject);
                var deletion = await db.Deletions.SingleAsync(x => x.UserId == current.Id);
                Assert.Equal(deletion.RequestedAt, current.DisabledAt);
                var sessions = await db.Sessions.Where(x => x.UserId == current.Id).ToListAsync();
                Assert.NotEmpty(sessions);
                Assert.All(sessions, session => Assert.Equal(deletion.RequestedAt, session.RevokedAt));
                return deletion.Id;
            }, CancellationToken.None);

            Assert.True(observedSerializationFailure);
            Assert.Equal(2, attempts);
            Assert.Equal(winningReference, resolved);

            // The app's revoked token is accepted only by the narrow idempotent
            // deletion receipt endpoint, never by ordinary authenticated APIs.
            using var retry = await app.PostAsync("/api/v1/me/deletion-request", null);
            Assert.Equal(HttpStatusCode.OK, retry.StatusCode);
            Assert.Equal(winningReference, (await retry.Content.ReadFromJsonAsync<JsonElement>())
                .GetProperty("reference").GetGuid());
            using var profile = await app.GetAsync("/api/v1/me");
            Assert.Equal(HttpStatusCode.Unauthorized, profile.StatusCode);
            Assert.Equal(1, await db.Deletions.CountAsync());
            output.WriteLine("RL-30/GA-L2 observed PostgreSQL 40001, retried once, preserved one deletion receipt");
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
        const int waves = 3;
        const int returnsPerWave = 12;
        const int newcomersPerWave = 3;
        var tokens = Enumerable.Range(0, 3 + waves * newcomersPerWave)
            .Select(i => issuer.MintIdToken($"fixture-{i}", $"fixture-{i}@example.com")).ToArray();
        var config = new Dictionary<string, string?> { ["Accounts:Cap"] = "1", ["RateLimits:SignInPerMinute"] = "200" };
        var lockTimings = new AdmissionLockTimings();
        await using var first = await TestOrigin.CreateAsync(googleIssuer: issuer, extraConfig: config, isolatedPostgres: isolated, commandInterceptor: lockTimings);
        await using var second = await TestOrigin.CreateAsync(googleIssuer: issuer, extraConfig: config, isolatedPostgres: isolated, commandInterceptor: lockTimings);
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

        // Warmed baseline, with matched returning load and three independent waves.
        lockTimings.Clear();
        var baseline = await ObserveAdmissionWaitsAsync(isolated, async () =>
        {
            var durations = new List<double>();
            for (var wave = 0; wave < waves; wave++)
            {
                var batch = await Task.WhenAll(Enumerable.Range(0, returnsPerWave)
                    .Select(i => SignIn(i % 2 == 0 ? a : b, 0)));
                Assert.All(batch, x => Assert.Equal(HttpStatusCode.OK, x.Status));
                durations.AddRange(batch.Select(x => x.Ms));
            }
            return durations;
        });
        var baselineCommands = lockTimings.Snapshot();
        Assert.Equal(waves * returnsPerWave, baselineCommands.Length);
        ReportPhase("returning-only", baseline.Result, baselineCommands, baseline.Waits);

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
        lockTimings.Clear();
        var mixed = await ObserveAdmissionWaitsAsync(isolated, async () =>
        {
            var durations = new List<double>();
            for (var wave = 0; wave < waves; wave++)
            {
                // Release a common start gate so all four traffic classes compete.
                var start = new TaskCompletionSource(TaskCreationOptions.RunContinuationsAsynchronously);
                async Task<T> Together<T>(Func<Task<T>> action) { await start.Task; return await action(); }
                var returning = Enumerable.Range(0, returnsPerWave)
                    .Select(i => Together(() => SignIn(i % 2 == 0 ? a : b, 0))).ToArray();
                var newcomers = Enumerable.Range(3 + wave * newcomersPerWave, newcomersPerWave)
                    .Select(i => Together(() => SignIn(i % 2 == 0 ? a : b, i))).ToArray();
                var laterCheck = Together(() => SignIn(b, 2, laterId));
                var admissionTask = Together(async () => { await Admit(); return true; });
                start.SetResult();
                await Task.WhenAll(returning.Cast<Task>().Concat(newcomers).Append(laterCheck).Append(admissionTask));
                Assert.All(returning, x => Assert.Equal(HttpStatusCode.OK, x.Result.Status));
                Assert.All(newcomers, x =>
                {
                    Assert.Equal(HttpStatusCode.Forbidden, x.Result.Status);
                    Assert.Equal("waitlisted", x.Result.Body.GetProperty("error").GetString());
                    Assert.False(x.Result.Body.TryGetProperty("sessionToken", out _));
                });
                Assert.Equal(HttpStatusCode.Forbidden, laterCheck.Result.Status);
                Assert.Equal(laterId, laterCheck.Result.Body.GetProperty("accountId").GetGuid());
                durations.AddRange(returning.Select(x => x.Result.Ms));
            }
            return durations;
        });
        var mixedCommands = lockTimings.Snapshot();
        Assert.Equal(waves * (returnsPerWave + newcomersPerWave + 2), mixedCommands.Length);
        Assert.Equal(baseline.Result.Count, mixed.Result.Count);
        ReportPhase("mixed", mixed.Result, mixedCommands, mixed.Waits);
        output.WriteLine($"GA-11a synthetic mixed/baseline returning p95 ratio={P95(mixed.Result) / P95(baseline.Result):F3}; not a production threshold");
        var admitted = await SignIn(a, 1, oldest);
        Assert.Equal(HttpStatusCode.OK, admitted.Status);
        Assert.Equal(oldest, admitted.Body.GetProperty("user").GetProperty("id").GetGuid());
        using (var scope = first.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            Assert.Equal(2, await db.Users.CountAsync(x => x.DisabledAt == null && x.WaitlistedAt == null));
            Assert.Equal(1 + waves * newcomersPerWave, await db.Users.CountAsync(x => x.WaitlistedAt != null));
            Assert.Equal(2 + 2 * waves * returnsPerWave, await db.Users.Where(x => x.GoogleSub == "fixture-0").Select(x => x.SignInCount).SingleAsync());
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

    // EF command duration includes server execution and transport, not the process gate
    // or transaction opening. It is an acquisition-latency proxy, NOT exact lock wait.
    private sealed class AdmissionLockTimings : DbCommandInterceptor
    {
        private readonly ConcurrentQueue<double> durations = new();
        public void Clear() => durations.Clear();
        public double[] Snapshot() => durations.ToArray();

        public override ValueTask<int> NonQueryExecutedAsync(DbCommand command, CommandExecutedEventData eventData,
            int result, CancellationToken cancellationToken = default)
        {
            if (command.CommandText.Trim().Equals("LOCK TABLE identity.users IN SHARE ROW EXCLUSIVE MODE",
                StringComparison.OrdinalIgnoreCase))
                durations.Enqueue(eventData.Duration.TotalMilliseconds);
            return base.NonQueryExecutedAsync(command, eventData, result, cancellationToken);
        }
    }

    // Poll only the isolated database's admission relation/mode. PostgreSQL waitstart
    // is the start of a real wait. The last observed age is a lower bound, not the
    // full duration; waits shorter than the polling interval may never be observed.
    private sealed class AdmissionWaitSamples
    {
        private readonly Dictionary<(int Pid, DateTime WaitStart), double> ages = new();
        public int Polls { get; private set; }
        public double[] LowerBounds => ages.Values.ToArray();

        public void Observe(int pid, DateTime waitStart, double ageMs)
        {
            if (!double.IsFinite(ageMs) || ageMs < 0) return;
            var key = (pid, waitStart);
            ages[key] = Math.Max(ages.GetValueOrDefault(key), ageMs);
        }

        public async Task PollAsync(NpgsqlConnection observer)
        {
            await using var cmd = new NpgsqlCommand("""
                SELECT pid, waitstart, EXTRACT(EPOCH FROM (clock_timestamp() - waitstart))::double precision * 1000
                FROM pg_locks
                WHERE locktype = 'relation' AND database = (SELECT oid FROM pg_database WHERE datname = current_database())
                  AND relation = 'identity.users'::regclass
                  AND mode = 'ShareRowExclusiveLock' AND NOT granted AND waitstart IS NOT NULL
                """, observer);
            await using var rows = await cmd.ExecuteReaderAsync();
            while (await rows.ReadAsync())
                Observe(rows.GetInt32(0), rows.GetDateTime(1), rows.GetDouble(2));
            Polls++;
        }
    }

    private static async Task<(T Result, AdmissionWaitSamples Waits)> ObserveAdmissionWaitsAsync<T>(
        string isolated, Func<Task<T>> workload)
    {
        await using var observer = new NpgsqlConnection(isolated);
        await observer.OpenAsync();
        var waits = new AdmissionWaitSamples();
        await waits.PollAsync(observer);
        var work = workload();
        try
        {
            while (!work.IsCompleted)
            {
                await waits.PollAsync(observer);
                await Task.WhenAny(work, Task.Delay(5));
            }
        }
        finally
        {
            // Even if a polling assertion/DB operation fails, finish outstanding work
            // before the fixture disposes its origins and drops the isolated database.
            await work;
        }
        return (await work, waits);
    }

    private void ReportPhase(string phase, IReadOnlyCollection<double> returning,
        double[] commands, AdmissionWaitSamples waits)
    {
        Assert.NotEmpty(returning);
        Assert.NotEmpty(commands);
        Assert.True(waits.Polls >= 1);
        Assert.All(returning.Concat(commands).Concat(waits.LowerBounds), ms => Assert.True(double.IsFinite(ms) && ms >= 0));
        var observed = waits.LowerBounds;
        output.WriteLine($"GA-11a {phase} returning_n={returning.Count} p50_ms={Percentile(returning, .50):F2} p95_ms={P95(returning):F2}");
        output.WriteLine($"GA-11a {phase} acquisition_n={commands.Length} acquisition_p50_ms={Percentile(commands, .50):F2} acquisition_p95_ms={P95(commands):F2} acquisition_max_ms={commands.Max():F2}");
        var distribution = observed.Length == 0 ? "unobserved (not zero wait)" :
            $"observed_wait_lower_bound_p50_ms={Percentile(observed, .50):F2} observed_wait_lower_bound_p95_ms={P95(observed):F2} observed_wait_lower_bound_max_ms={observed.Max():F2}";
        output.WriteLine($"GA-11a {phase} polls={waits.Polls} observed_distinct_waits={observed.Length} {distribution}");
    }

    [Fact]
    public void GA_11a_poll_samples_deduplicate_waits_and_keep_observed_lower_bounds()
    {
        var samples = new AdmissionWaitSamples();
        var t = DateTime.UtcNow;
        samples.Observe(10, t, 2);
        samples.Observe(10, t, 8);
        samples.Observe(10, t, 4);
        samples.Observe(10, t.AddSeconds(1), 3);
        samples.Observe(11, t, 5);
        samples.Observe(12, t, double.NaN);
        samples.Observe(13, t, -1);
        Assert.Equal(new[] {3d, 5d, 8d}, samples.LowerBounds.Order().ToArray());
        Assert.Equal(5d, Percentile(samples.LowerBounds, .50));
        Assert.Equal(8d, P95(samples.LowerBounds));
        Assert.Empty(new AdmissionWaitSamples().LowerBounds);
    }

    private static double P95(IEnumerable<double> samples) => Percentile(samples, .95);

    private static double Percentile(IEnumerable<double> samples, double percentile)
    {
        var sorted = samples.Order().ToArray();
        return sorted[(int)Math.Ceiling(sorted.Length * percentile) - 1];
    }
}
