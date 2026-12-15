using System.Collections.Concurrent;
using System.Diagnostics;
using System.Globalization;
using System.Net;
using System.Net.Http.Headers;
using System.Net.Http.Json;
using System.Text.Json;
using Ahaarly.Api.Catalog;
using Microsoft.Extensions.DependencyInjection;
using Npgsql;
using Xunit.Abstractions;

namespace Ahaarly.Api.Tests;

// PB-11a: mixed real HTTP endpoints on a disposable loopback PostgreSQL database.
// Google verification uses the existing synthetic issuer; no external services,
// production connection strings, accounts, backups or AI credentials are accepted.
public sealed class PostgresCapacityTests(ITestOutputHelper output)
{
    private sealed record Settings(int Clients, int RequestsPerClient, int CatalogRows, int AccountLimit, int SignInLimit,
        double P95TargetMs, double MaxErrorRate, double MaxThrottleRate, double MinimumRps, bool Backup)
    {
        internal static Settings Read() => new(
            Number("CLIENTS", 4, 1, 128), Number("REQUESTS", 12, 8, 2000), Number("CATALOG_ROWS", 1, 1, 40001),
            Number("ACCOUNT_LIMIT", 60, 1, 10000), Number("SIGNIN_LIMIT", 10000, 1, 10000),
            Number("P95_MS", 2000, 1, 30000), Number("ERROR_PERCENT", 0, 0, 100) / 100d,
            Number("THROTTLE_PERCENT", 0, 0, 100) / 100d,
            Number("MIN_RPS", 0, 0, 100000), Environment.GetEnvironmentVariable("AHAARLY_CAPACITY_BACKUP") == "1");

        private static int Number(string key, int fallback, int min, int max)
        {
            var raw = Environment.GetEnvironmentVariable("AHAARLY_CAPACITY_" + key);
            if (raw is null) return fallback;
            if (!int.TryParse(raw, NumberStyles.None, CultureInfo.InvariantCulture, out var value) || value < min || value > max)
                throw new ArgumentException("Invalid capacity setting: " + key);
            return value;
        }
    }

    private sealed record Sample(string Operation, double Ms, int Status, bool Expected, bool Throttled,
        bool ValidThrottle, bool DuringBackup);
    private sealed record Resources(long WorkingSetBytes, long ManagedHeapBytes, int Connections, int Active, int LockWaits);
    private sealed record Stats(int Count, double P50Ms, double P95Ms, int Errors, int Throttled, int InvalidThrottle);
    private sealed record Phase(string Name, int Clients, int Requests, double Seconds, double RequestsPerSecond,
        Stats Total, Dictionary<string, Stats> Operations, int Samples, long PeakWorkingSetBytes,
        long PeakManagedHeapBytes, double ProcessCpuSeconds, int PeakConnections, int PeakActive,
        int PeakLockWaits, int BackupOverlappingRequests, bool MeetsTargets);

    internal static double Percentile(IEnumerable<double> source, double percentile)
    {
        if (percentile <= 0 || percentile > 1) throw new ArgumentOutOfRangeException(nameof(percentile));
        var values = source.Order().ToArray();
        return values.Length == 0 ? 0 : values[(int)Math.Ceiling(values.Length * percentile) - 1];
    }

    [Fact]
    public void PB_11a_nearest_rank_percentiles_are_reproducible()
    {
        Assert.Equal(2d, Percentile(new double[] { 4, 2, 1, 3 }, .5));
        Assert.Equal(19d, Percentile(Enumerable.Range(1, 20).Select(x => (double)x), .95));
        Assert.Equal(0d, Percentile(Array.Empty<double>(), .95));
        Assert.Equal("1234567890128", HitBarcode(1, 0, 0));
        Assert.Equal("00000000000017", HitBarcode(2, 0, 0));
        Assert.Throws<ArgumentOutOfRangeException>(() => Percentile(new double[] { 1 }, 0));
    }

    [IsolatedPostgresFact]
    public async Task PB_11a_mixed_catalog_session_capacity()
    {
        var settings = Settings.Read();
        var port = int.Parse(Environment.GetEnvironmentVariable("AHAARLY_TEST_POSTGRES_PORT")!);
        Assert.InRange(port, 1, 65535);
        var database = "ahaarly_capacity_" + Guid.NewGuid().ToString("N");
        var builder = new NpgsqlConnectionStringBuilder
        {
            Host = "127.0.0.1", Port = port, Username = "postgres", Database = "postgres",
            Pooling = false, Timeout = 5, CommandTimeout = 30,
        };
        await using var admin = new NpgsqlConnection(builder.ConnectionString);
        await admin.OpenAsync();
        await using (var create = new NpgsqlCommand($"CREATE DATABASE {database}", admin))
            await create.ExecuteNonQueryAsync();
        builder.Database = database;
        builder.Pooling = true;
        var connection = builder.ConnectionString;
        var phases = new List<Phase>();
        try
        {
            using var issuer = new TestGoogleIssuer();
            var configuration = new Dictionary<string, string?>
            {
                ["Accounts:Cap"] = (settings.Clients + 10).ToString(CultureInfo.InvariantCulture),
                ["RateLimits:AccountPerMinute"] = settings.AccountLimit.ToString(CultureInfo.InvariantCulture),
                ["RateLimits:SignInPerMinute"] = settings.SignInLimit.ToString(CultureInfo.InvariantCulture),
                ["Logging:LogLevel:Default"] = "Warning",
            };
            // Seed before starting the measured origin so the first measured lookup
            // is cold at the API process/cache level, not a claim of cold disk cache.
            await using (var seed = await TestOrigin.CreateAsync(googleIssuer: issuer, extraConfig: configuration, isolatedPostgres: connection))
            {
                using var scope = seed.Factory.Services.CreateScope();
                await scope.ServiceProvider.GetRequiredService<ProductCatalog>()
                    .PublishAsync(new("add", CatalogFixtures.Product, 0), "capacity-fixture", default);
            }
            if (settings.CatalogRows > 1)
                await PostgresCatalogDiscoveryTests.Seed(connection, 1, settings.CatalogRows - 1);
            await using (var pool = new NpgsqlConnection(connection))
                NpgsqlConnection.ClearPool(pool);
            await using var origin = await TestOrigin.CreateAsync(googleIssuer: issuer, extraConfig: configuration,
                isolatedPostgres: connection, browser: true);
            var clients = new HttpClient[settings.Clients];
            var tokens = new string[settings.Clients];
            try
            {
                for (var i = 0; i < clients.Length; i++)
                {
                    clients[i] = origin.Factory.CreateClient();
                    clients[i].Timeout = TimeSpan.FromSeconds(30);
                    tokens[i] = issuer.MintIdToken("capacity-" + i, "capacity-" + i + "@example.com");
                }
                phases.Add(await RunAsync("cold-api-mixed", clients, tokens, settings, connection));
                // Same origin, same authenticated accounts, no artificial cache flush.
                phases.Add(await RunAsync("warm-api-mixed", clients, tokens, settings, connection));
                if (settings.Backup)
                    phases.Add(await RunAsync("warm-with-pg-dump", clients, tokens, settings, connection, port, database));
            }
            finally { foreach (var client in clients) client?.Dispose(); }
        }
        finally
        {
            await using var pool = new NpgsqlConnection(connection);
            NpgsqlConnection.ClearPool(pool);
            await using var drop = new NpgsqlCommand($"DROP DATABASE {database} WITH (FORCE)", admin);
            await drop.ExecuteNonQueryAsync();
        }
        var report = JsonSerializer.Serialize(new
        {
            contract = "PB-11a-v1", settings, environment = new
            {
                processorCount = Environment.ProcessorCount,
                runtime = Environment.Version.ToString(), os = Environment.OSVersion.ToString(),
                transport = "loopback Kestrel", database = "isolated PostgreSQL",
                catalogRows = settings.CatalogRows, google = "synthetic signed tokens",
                resources = "testhost including API and clients; sampled database activity, not VM-wide telemetry",
            }, phases
        }, new JsonSerializerOptions { WriteIndented = true });
        output.WriteLine(report);
        var reportPath = Environment.GetEnvironmentVariable("AHAARLY_CAPACITY_REPORT");
        if (!string.IsNullOrWhiteSpace(reportPath))
        {
            var fullPath = Path.GetFullPath(reportPath);
            Directory.CreateDirectory(Path.GetDirectoryName(fullPath)!);
            await File.WriteAllTextAsync(fullPath, report);
        }
        Assert.All(phases, phase => Assert.True(phase.MeetsTargets, "Capacity targets not met: " + phase.Name));
    }

    private static async Task<Phase> RunAsync(string name, HttpClient[] clients, string[] tokens,
        Settings settings, string connection, int? backupPort = null, string? backupDatabase = null)
    {
        var observations = new ConcurrentBag<Sample>();
        var resources = new List<Resources>();
        using var stop = new CancellationTokenSource();
        using var process = Process.GetCurrentProcess();
        var cpuBefore = process.TotalProcessorTime;
        var backupPath = Path.Combine(Path.GetTempPath(), "ahaarly-capacity-" + Guid.NewGuid().ToString("N") + ".dump");
        Process? backup = null;
        Task? backupErrors = null;
        var started = Stopwatch.StartNew();
        var monitor = ObserveAsync(connection, resources, stop.Token);
        try
        {
            if (backupPort is int port && backupDatabase is not null)
            {
                var info = new ProcessStartInfo("pg_dump") { UseShellExecute = false, RedirectStandardError = true };
                foreach (var arg in new[] { "--host", "127.0.0.1", "--port", port.ToString(CultureInfo.InvariantCulture),
                    "--username", "postgres", "--no-password", "--format=custom", "--file", backupPath, backupDatabase })
                    info.ArgumentList.Add(arg);
                backup = Process.Start(info) ?? throw new InvalidOperationException("Could not start isolated pg_dump.");
                backupErrors = backup.StandardError.ReadToEndAsync();
            }
            var work = clients.Select((client, i) => Task.Run(async () =>
            {
                // Each client owns one account. A sign-in refreshes its own token;
                // subsequent requests use the actual bearer-authenticated API.
                for (var j = 0; j < settings.RequestsPerClient; j++)
                {
                    var kind = (j + i) % 8;
                    if (j == 0 || kind == 0) kind = 0;
                    var operation = kind switch { 0 => "sign_in", 1 or 4 or 6 => "catalog_hit", 2 or 5 => "catalog_miss", _ => "session_profile" };
                    var expected = operation == "catalog_miss" ? HttpStatusCode.NotFound : HttpStatusCode.OK;
                    var overlapping = backup is not null && !backup.HasExited;
                    var timer = Stopwatch.StartNew();
                    int status = 0;
                    bool correct = false, throttled = false, validThrottle = true;
                    try
                    {
                        using var response = operation switch
                        {
                            "sign_in" => await client.PostAsJsonAsync("/api/v1/auth/google", new { idToken = tokens[i] }),
                            "catalog_hit" => await client.GetAsync("/api/v1/catalog/products/" + HitBarcode(settings.CatalogRows, i, j)),
                            "catalog_miss" => await client.GetAsync("/api/v1/catalog/products/4006381333931"),
                            _ => await client.GetAsync("/api/v1/me"),
                        };
                        status = (int)response.StatusCode;
                        throttled = response.StatusCode == HttpStatusCode.TooManyRequests;
                        correct = response.StatusCode == expected;
                        if (throttled) validThrottle = response.Headers.RetryAfter is not null;
                        if (correct && operation == "sign_in")
                        {
                            var body = await response.Content.ReadFromJsonAsync<JsonElement>();
                            var token = body.GetProperty("sessionToken").GetString();
                            correct = !string.IsNullOrEmpty(token);
                            if (correct) client.DefaultRequestHeaders.Authorization = new AuthenticationHeaderValue("Bearer", token);
                        }
                        else await response.Content.ReadAsByteArrayAsync();
                    }
                    catch (Exception ex) when (ex is HttpRequestException or OperationCanceledException or JsonException or KeyNotFoundException or InvalidOperationException)
                    { correct = false; }
                    observations.Add(new(operation, timer.Elapsed.TotalMilliseconds, status, correct, throttled, validThrottle, overlapping));
                }
            })).ToArray();
            await Task.WhenAll(work);
            started.Stop();
            if (backup is not null)
            {
                using var deadline = new CancellationTokenSource(TimeSpan.FromMinutes(2));
                await backup.WaitForExitAsync(deadline.Token);
                if (backupErrors is not null) await backupErrors;
                Assert.Equal(0, backup.ExitCode);
            }
        }
        finally
        {
            stop.Cancel();
            try { await monitor; }
            finally
            {
                if (backup is not null)
                {
                    if (!backup.HasExited) { backup.Kill(entireProcessTree: true); await backup.WaitForExitAsync(); }
                    backup.Dispose();
                }
                File.Delete(backupPath);
            }
        }
        process.Refresh();
        var cpu = (process.TotalProcessorTime - cpuBefore).TotalSeconds;
        var rows = observations.ToArray();
        var stats = Summarize(rows);
        var rps = rows.Length / Math.Max(started.Elapsed.TotalSeconds, .001);
        var operations = rows.GroupBy(x => x.Operation).ToDictionary(x => x.Key, x => Summarize(x.ToArray()));
        var overlap = rows.Count(x => x.DuringBackup);
        var meets = stats.Count == settings.Clients * settings.RequestsPerClient &&
            operations.Values.All(x => x.P95Ms <= settings.P95TargetMs) &&
            stats.Errors / (double)stats.Count <= settings.MaxErrorRate &&
            stats.Throttled / (double)stats.Count <= settings.MaxThrottleRate &&
            stats.InvalidThrottle == 0 && rps >= settings.MinimumRps && resources.Count > 0 &&
            (backupPort is null || overlap > 0);
        return new(name, clients.Length, rows.Length, started.Elapsed.TotalSeconds, rps, stats, operations,
            resources.Count, resources.Select(x => x.WorkingSetBytes).DefaultIfEmpty().Max(),
            resources.Select(x => x.ManagedHeapBytes).DefaultIfEmpty().Max(), cpu,
            resources.Select(x => x.Connections).DefaultIfEmpty().Max(),
            resources.Select(x => x.Active).DefaultIfEmpty().Max(),
            resources.Select(x => x.LockWaits).DefaultIfEmpty().Max(), overlap, meets);
    }

    internal static string HitBarcode(int catalogRows, int client, int request)
    {
        if (catalogRows == 1) return "1234567890128";
        // Deterministic distribution over the same synthetic sequence as Seed.
        var n = 1 + (client * 2003 + request * 17) % (catalogRows - 1);
        var prefix = n.ToString("D13", CultureInfo.InvariantCulture);
        var weighted = prefix.Select((digit, i) => (digit - '0') * (i % 2 == 0 ? 3 : 1)).Sum();
        return prefix + ((10 - weighted % 10) % 10).ToString(CultureInfo.InvariantCulture);
    }

    private static Stats Summarize(Sample[] rows) => new(rows.Length, Percentile(rows.Select(x => x.Ms), .5),
        Percentile(rows.Select(x => x.Ms), .95), rows.Count(x => !x.Expected && !x.Throttled),
        rows.Count(x => x.Throttled), rows.Count(x => x.Throttled && !x.ValidThrottle));

    private static async Task ObserveAsync(string connection, List<Resources> samples, CancellationToken ct)
    {
        try
        {
            await using var db = new NpgsqlConnection(connection);
            await db.OpenAsync(ct);
            using var process = Process.GetCurrentProcess();
            while (true)
            {
                await using var cmd = new NpgsqlCommand("""
                    SELECT count(*)::int, count(*) FILTER (WHERE state = 'active')::int,
                           count(*) FILTER (WHERE wait_event_type = 'Lock')::int
                    FROM pg_stat_activity WHERE datname = current_database() AND pid <> pg_backend_pid()
                    """, db);
                await using (var reader = await cmd.ExecuteReaderAsync(ct))
                {
                    await reader.ReadAsync(ct);
                    process.Refresh();
                    samples.Add(new(process.WorkingSet64, GC.GetTotalMemory(false), reader.GetInt32(0),
                        reader.GetInt32(1), reader.GetInt32(2)));
                }
                await Task.Delay(100, ct);
            }
        }
        catch (OperationCanceledException) when (ct.IsCancellationRequested) { }
    }
}
