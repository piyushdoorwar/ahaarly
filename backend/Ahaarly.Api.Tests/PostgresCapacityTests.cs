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
        double P95TargetMs, double MaxErrorRate, double MaxThrottleRate, double MinimumRps, bool Backup,
        int DurationSeconds, int[] Ramp, int TimedRequestCap, int PaceMs, bool Handover)
    {
        internal static Settings Read()
        {
            var clients = Number("CLIENTS", 4, 1, 128);
            var duration = Number("SECONDS", 0, 0, 1200);
            var handover = Environment.GetEnvironmentVariable("AHAARLY_CAPACITY_HANDOVER") == "1";
            var rampRaw = Environment.GetEnvironmentVariable("AHAARLY_CAPACITY_RAMP");
            if (duration == 0 && (rampRaw is not null || handover))
                throw new ArgumentException("Ramp and handover require a timed phase.");
            return new(clients, Number("REQUESTS", 12, 8, 2000), Number("CATALOG_ROWS", 1, 1, 40001),
                Number("ACCOUNT_LIMIT", 60, 1, 10000), Number("SIGNIN_LIMIT", 10000, 1, 10000),
                Number("P95_MS", 2000, 1, 30000), Number("ERROR_PERCENT", 0, 0, 100) / 100d,
                Number("THROTTLE_PERCENT", 0, 0, 100) / 100d,
                Number("MIN_RPS", 0, 0, 100000), Environment.GetEnvironmentVariable("AHAARLY_CAPACITY_BACKUP") == "1",
                duration, duration == 0 ? [] : ParseRamp(rampRaw, clients),
                Number("TIMED_REQUEST_CAP", 2000, 8, 10000), Number("PACE_MS", 0, 0, 5000), handover);
        }

        private static int Number(string key, int fallback, int min, int max)
        {
            var raw = Environment.GetEnvironmentVariable("AHAARLY_CAPACITY_" + key);
            if (raw is null) return fallback;
            if (!int.TryParse(raw, NumberStyles.None, CultureInfo.InvariantCulture, out var value) || value < min || value > max)
                throw new ArgumentException("Invalid capacity setting: " + key);
            return value;
        }
    }

    internal static int[] ParseRamp(string? raw, int clients)
    {
        if (raw is null) return [clients];
        var parts = raw.Split(',');
        if (parts.Length is < 1 or > 8) throw new ArgumentException("Ramp requires 1–8 stages.");
        var values = new List<int>();
        foreach (var part in parts)
        {
            if (!int.TryParse(part, NumberStyles.None, CultureInfo.InvariantCulture, out var value) ||
                value < 1 || value > clients || (values.Count > 0 && value <= values[^1]))
                throw new ArgumentException("Ramp stages must be strictly increasing and within the client limit.");
            values.Add(value);
        }
        if (values[^1] != clients) throw new ArgumentException("Ramp must end at the configured client limit.");
        return values.ToArray();
    }

    private sealed record Sample(string Operation, double Ms, int Status, bool Expected, bool Throttled,
        bool ValidThrottle, long Started, long Finished, bool Replacement, bool CarriedSession);
    private sealed record Resources(long WorkingSetBytes, long ManagedHeapBytes, int Connections, int Active, int LockWaits);
    private sealed record Stats(int Count, double P50Ms, double P95Ms, int Errors, int Throttled, int InvalidThrottle);
    private sealed record Phase(string Name, int Clients, int Requests, double Seconds, double RequestsPerSecond,
        Stats Total, Dictionary<string, Stats> Operations, int Samples, long PeakWorkingSetBytes,
        long PeakManagedHeapBytes, double ProcessCpuSeconds, int PeakConnections, int PeakActive,
        int PeakLockWaits, int BackupOverlappingRequests, bool MeetsTargets,
        int TargetSeconds, bool RequestBudgetExhausted, double SuccessfulRequestsPerSecond,
        long BackupBytes, double BackupSeconds, double ReplacementReadyMs, int ReplacementRequests,
        int CarriedSessions, int MinimumClientRequests);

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

    [Fact]
    public void PB_11a_ramp_and_payload_validation_reject_wrong_data()
    {
        Assert.Equal(new[] { 4 }, ParseRamp(null, 4));
        Assert.Equal(new[] { 1, 2, 4 }, ParseRamp("1,2,4", 4));
        foreach (var invalid in new[] { "", "0,4", "4,2", "2,2,4", "2", "2,5", "1, 4" })
            Assert.Throws<ArgumentException>(() => ParseRamp(invalid, 4));
        var account = Guid.NewGuid();
        var profile = JsonSerializer.SerializeToElement(new { id = account, email = "synthetic@example.com" });
        Assert.True(ValidateResponse("session_profile", profile, "", account, "synthetic@example.com"));
        Assert.False(ValidateResponse("session_profile", profile, "", Guid.NewGuid(), "synthetic@example.com"));
        Assert.False(ValidateResponse("session_profile", profile, "", account, "wrong@example.com"));
        var hit = JsonSerializer.SerializeToElement(new { barcode = CatalogFixtures.Barcode, version = 1,
            product = new { barcode = CatalogFixtures.Barcode, name = "Fixture", nutrients = new { kcal = 350 } } });
        Assert.True(ValidateResponse("catalog_hit", hit, "1234567890128", account, ""));
        Assert.False(ValidateResponse("catalog_hit", hit, "00000000000017", account, ""));
        Assert.True(ValidateResponse("catalog_miss", JsonSerializer.SerializeToElement(new { error = "product_not_found" }), "", account, ""));
        Assert.False(ValidateResponse("catalog_miss", JsonSerializer.SerializeToElement(new { error = "unavailable" }), "", account, ""));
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
                // SEC-01: the capacity run measures load, not the per-account barcode lookup limit.
                ["RateLimits:BarcodeLookupPerMinute"] = "10000",
                ["RateLimits:BarcodeLookupPerDay"] = "10000",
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
                foreach (var count in settings.Ramp)
                    phases.Add(await RunAsync("sustained-" + count.ToString(CultureInfo.InvariantCulture),
                        clients.Take(count).ToArray(), tokens.Take(count).ToArray(), settings, connection,
                        settings.DurationSeconds));
                if (settings.Backup)
                    phases.Add(await RunAsync("warm-with-pg-dump", clients, tokens, settings, connection,
                        settings.DurationSeconds, port, database));
                if (settings.Handover)
                    phases.Add(await RunAsync("loopback-origin-handover", clients, tokens, settings, connection,
                        settings.DurationSeconds, startReplacement: () => TestOrigin.CreateAsync(
                            googleIssuer: issuer, extraConfig: configuration, isolatedPostgres: connection, browser: true)));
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
            contract = "PB-11a-v2", settings, environment = new
            {
                processorCount = Environment.ProcessorCount,
                runtime = Environment.Version.ToString(), os = Environment.OSVersion.ToString(),
                transport = "loopback Kestrel", database = "isolated PostgreSQL",
                catalogRows = settings.CatalogRows, google = "synthetic signed tokens",
                resources = "testhost including API and clients; sampled database activity, not VM-wide telemetry",
            }, phases,
            comparisons = phases.Where(p => p.Name is "warm-with-pg-dump" or "loopback-origin-handover")
                .Select(p =>
                {
                    var baseline = phases.FirstOrDefault(b => b.Clients == p.Clients && b.TargetSeconds == p.TargetSeconds &&
                        (b.Name.StartsWith("sustained-", StringComparison.Ordinal) || b.Name == "warm-api-mixed"));
                    return new
                    {
                        phase = p.Name, baseline = baseline?.Name,
                        successfulRpsRatio = baseline is { SuccessfulRequestsPerSecond: > 0 }
                            ? p.SuccessfulRequestsPerSecond / baseline.SuccessfulRequestsPerSecond : (double?)null,
                        p95Ratio = baseline is { Total.P95Ms: > 0 } ? p.Total.P95Ms / baseline.Total.P95Ms : (double?)null,
                    };
                }).ToArray()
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
        Settings settings, string connection, int durationSeconds = 0, int? backupPort = null,
        string? backupDatabase = null, Func<Task<TestOrigin>>? startReplacement = null)
    {
        var observations = new ConcurrentBag<Sample>();
        var resources = new List<Resources>();
        using var stop = new CancellationTokenSource();
        using var process = Process.GetCurrentProcess();
        var ready = new TaskCompletionSource(TaskCreationOptions.RunContinuationsAsynchronously);
        var monitor = ObserveAsync(connection, resources, ready, stop.Token);
        var firstRequest = new TaskCompletionSource(TaskCreationOptions.RunContinuationsAsynchronously);
        var counts = new int[clients.Length];
        var budgetExhausted = 0;
        TestOrigin? replacementOrigin = null;
        HttpClient[]? replacementClients = null;
        double replacementReadyMs = 0;
        var backupPath = Path.Combine(Path.GetTempPath(), "ahaarly-capacity-" + Guid.NewGuid().ToString("N") + ".dump");
        long dumpStart = 0, dumpEnd = 0, backupBytes = 0;
        Task? dumpTask = null;
        Task? replacementTask = null;
        var started = new Stopwatch();
        var cpuBefore = TimeSpan.Zero;
        try
        {
            // Don't race short workloads against the first monitor connection/sample.
            var initial = await Task.WhenAny(ready.Task, monitor);
            await initial;
            if (!ready.Task.IsCompletedSuccessfully) throw new InvalidOperationException("Resource monitor did not start.");
            cpuBefore = process.TotalProcessorTime;
            started.Start();
            if (backupPort is int port && backupDatabase is not null)
                dumpTask = DumpDuringLoadAsync(port, backupDatabase);
            if (startReplacement is not null)
                replacementTask = StartReplacementAsync();

            var work = clients.Select((original, i) => Task.Run(async () =>
            {
                var client = original;
                Guid account = Guid.Empty;
                bool switched = false;
                var email = "capacity-" + i + "@example.com";
                var cap = durationSeconds == 0 ? settings.RequestsPerClient : settings.TimedRequestCap;
                for (var j = 0; j < cap && (durationSeconds == 0 || started.Elapsed.TotalSeconds < durationSeconds); j++)
                {
                    var carry = !switched && account != Guid.Empty && replacementTask?.IsCompletedSuccessfully == true;
                    if (carry)
                    {
                        client = replacementClients![i];
                        client.DefaultRequestHeaders.Authorization = original.DefaultRequestHeaders.Authorization;
                        switched = true;
                    }
                    var kind = j == 0 ? 0 : (j + i) % 8;
                    var operation = carry ? "session_profile" : kind switch
                    {
                        0 => "sign_in", 1 or 4 or 6 => "catalog_hit", 2 or 5 => "catalog_miss", _ => "session_profile",
                    };
                    var barcode = HitBarcode(settings.CatalogRows, i, j);
                    var expected = operation == "catalog_miss" ? HttpStatusCode.NotFound : HttpStatusCode.OK;
                    var tick = Stopwatch.GetTimestamp();
                    int status = 0;
                    bool correct = false, throttled = false, validThrottle = true;
                    firstRequest.TrySetResult();
                    try
                    {
                        using var response = operation switch
                        {
                            "sign_in" => await client.PostAsJsonAsync("/api/v1/auth/google", new { idToken = tokens[i] }),
                            "catalog_hit" => await client.GetAsync("/api/v1/catalog/products/" + barcode),
                            "catalog_miss" => await client.GetAsync("/api/v1/catalog/products/4006381333931"),
                            _ => await client.GetAsync("/api/v1/me"),
                        };
                        status = (int)response.StatusCode;
                        throttled = response.StatusCode == HttpStatusCode.TooManyRequests;
                        var body = await response.Content.ReadFromJsonAsync<JsonElement>();
                        if (throttled)
                        {
                            validThrottle = response.Headers.RetryAfter?.Delta is { TotalSeconds: > 0 } &&
                                body.GetProperty("error").GetString() == "rate_limited";
                        }
                        else if (response.StatusCode == expected)
                        {
                            if (operation == "sign_in")
                            {
                                var token = body.GetProperty("sessionToken").GetString();
                                var user = body.GetProperty("user");
                                var id = user.GetProperty("id").GetGuid();
                                correct = id != Guid.Empty && (account == Guid.Empty || account == id) &&
                                    user.GetProperty("email").GetString() == email && !string.IsNullOrWhiteSpace(token) &&
                                    body.GetProperty("expiresAt").GetDateTimeOffset() > DateTimeOffset.UtcNow;
                                if (correct)
                                {
                                    account = id;
                                    client.DefaultRequestHeaders.Authorization = new AuthenticationHeaderValue("Bearer", token);
                                }
                            }
                            else correct = ValidateResponse(operation, body, barcode, account, email);
                        }
                    }
                    catch (Exception ex) when (ex is HttpRequestException or OperationCanceledException or JsonException or
                        KeyNotFoundException or InvalidOperationException or FormatException or NotSupportedException)
                    { correct = false; if (throttled) validThrottle = false; }
                    var finished = Stopwatch.GetTimestamp();
                    observations.Add(new(operation, Stopwatch.GetElapsedTime(tick, finished).TotalMilliseconds,
                        status, correct, throttled, validThrottle, tick, finished, switched, carry && correct));
                    counts[i]++;
                    if (durationSeconds > 0 && settings.PaceMs > 0 && started.Elapsed.TotalSeconds < durationSeconds)
                        await Task.Delay(settings.PaceMs);
                }
                if (durationSeconds > 0 && counts[i] == cap && started.Elapsed.TotalSeconds < durationSeconds)
                    Interlocked.Exchange(ref budgetExhausted, 1);
            })).ToArray();
            await Task.WhenAll(work);
            started.Stop();
            if (dumpTask is not null) await dumpTask;
            if (replacementTask is not null) await replacementTask;
        }
        finally
        {
            // Both overlap tasks must settle before the temporary database is dropped.
            firstRequest.TrySetCanceled();
            try
            {
                if (dumpTask is not null) await dumpTask;
                if (replacementTask is not null) await replacementTask;
            }
            finally
            {
                stop.Cancel();
                try { await monitor; }
                finally
                {
                    if (replacementClients is not null)
                        foreach (var client in replacementClients) client?.Dispose();
                    if (replacementOrigin is not null) await replacementOrigin.DisposeAsync();
                    File.Delete(backupPath);
                }
            }
        }

        process.Refresh();
        var cpu = (process.TotalProcessorTime - cpuBefore).TotalSeconds;
        var rows = observations.ToArray();
        var stats = Summarize(rows);
        var seconds = Math.Max(started.Elapsed.TotalSeconds, .001);
        var rps = rows.Length / seconds;
        var successfulRps = rows.Count(x => x.Expected) / seconds;
        var operations = rows.GroupBy(x => x.Operation).ToDictionary(x => x.Key, x => Summarize(x.ToArray()));
        var overlap = dumpStart == 0 || dumpEnd == 0 ? 0 : rows.Count(x => x.Started < dumpEnd && x.Finished > dumpStart);
        var replacementRequests = rows.Count(x => x.Replacement);
        var carried = rows.Count(x => x.CarriedSession);
        var budgetHit = Volatile.Read(ref budgetExhausted) != 0;
        var workloadComplete = durationSeconds == 0
            ? stats.Count == clients.Length * settings.RequestsPerClient
            : started.Elapsed.TotalSeconds >= durationSeconds && !budgetHit && counts.Min() >= 8;
        var meets = workloadComplete && stats.Count > 0 && operations.Count == 4 &&
            operations.Values.All(x => x.P95Ms <= settings.P95TargetMs) &&
            stats.Errors / (double)stats.Count <= settings.MaxErrorRate &&
            stats.Throttled / (double)stats.Count <= settings.MaxThrottleRate &&
            stats.InvalidThrottle == 0 && successfulRps >= settings.MinimumRps && resources.Count > 0 &&
            (backupPort is null || (overlap > 0 && backupBytes > 5)) &&
            (startReplacement is null || (replacementRequests > 0 && carried == clients.Length));
        return new(name, clients.Length, rows.Length, started.Elapsed.TotalSeconds, rps, stats, operations,
            resources.Count, resources.Select(x => x.WorkingSetBytes).DefaultIfEmpty().Max(),
            resources.Select(x => x.ManagedHeapBytes).DefaultIfEmpty().Max(), cpu,
            resources.Select(x => x.Connections).DefaultIfEmpty().Max(),
            resources.Select(x => x.Active).DefaultIfEmpty().Max(),
            resources.Select(x => x.LockWaits).DefaultIfEmpty().Max(), overlap, meets, durationSeconds, budgetHit,
            successfulRps, backupBytes, dumpStart == 0 || dumpEnd == 0 ? 0 : Stopwatch.GetElapsedTime(dumpStart, dumpEnd).TotalSeconds,
            replacementReadyMs, replacementRequests, carried, counts.Min());

        async Task StartReplacementAsync()
        {
            await firstRequest.Task;
            var timer = Stopwatch.StartNew();
            replacementOrigin = await startReplacement!();
            replacementClients = new HttpClient[clients.Length];
            for (var i = 0; i < clients.Length; i++)
            {
                replacementClients[i] = replacementOrigin.Factory.CreateClient();
                replacementClients[i].Timeout = TimeSpan.FromSeconds(30);
            }
            using var readiness = await replacementClients[0].GetAsync("/api/health");
            readiness.EnsureSuccessStatusCode();
            var body = await readiness.Content.ReadFromJsonAsync<JsonElement>();
            Assert.Equal("ready", body.GetProperty("status").GetString());
            replacementReadyMs = timer.Elapsed.TotalMilliseconds;
        }

        async Task DumpDuringLoadAsync(int port, string database)
        {
            await firstRequest.Task;
            // CI uses the matching client inside the disposable PG17 service.
            // Local experiments use a compatible pg_dump on PATH. Never accept a DSN.
            var container = Environment.GetEnvironmentVariable("AHAARLY_CAPACITY_PG_CONTAINER");
            if (container is not null && (container.Length != 64 || !container.All(char.IsAsciiHexDigit)))
                throw new ArgumentException("Invalid disposable PostgreSQL service container ID.");
            var info = new ProcessStartInfo(container is null ? "pg_dump" : "docker")
            {
                UseShellExecute = false, RedirectStandardError = true, RedirectStandardOutput = true,
            };
            if (container is not null)
                foreach (var arg in new[] { "exec", container, "pg_dump" }) info.ArgumentList.Add(arg);
            foreach (var arg in new[] { "--host", "127.0.0.1", "--port",
                (container is null ? port : 5432).ToString(CultureInfo.InvariantCulture),
                "--username", "postgres", "--no-password", "--format=custom", database })
                info.ArgumentList.Add(arg);
            using var backup = Process.Start(info) ?? throw new InvalidOperationException("Could not start isolated pg_dump.");
            dumpStart = Stopwatch.GetTimestamp();
            var errors = backup.StandardError.ReadToEndAsync();
            using var deadline = new CancellationTokenSource(TimeSpan.FromMinutes(2));
            try
            {
                await using (var file = File.Create(backupPath))
                {
                    await backup.StandardOutput.BaseStream.CopyToAsync(file, deadline.Token);
                    backupBytes = file.Length;
                }
                await backup.WaitForExitAsync(deadline.Token);
                await errors;
                dumpEnd = Stopwatch.GetTimestamp();
                Assert.Equal(0, backup.ExitCode);
                await using var check = File.OpenRead(backupPath);
                var header = new byte[5];
                await check.ReadExactlyAsync(header, deadline.Token);
                Assert.Equal("PGDMP", System.Text.Encoding.ASCII.GetString(header));
            }
            finally
            {
                if (!backup.HasExited) { backup.Kill(entireProcessTree: true); await backup.WaitForExitAsync(); }
            }
        }
    }

    internal static bool ValidateResponse(string operation, JsonElement body, string barcode, Guid account, string email)
    {
        if (operation == "catalog_miss") return body.GetProperty("error").GetString() == "product_not_found";
        if (operation == "session_profile") return account != Guid.Empty &&
            body.GetProperty("id").GetGuid() == account && body.GetProperty("email").GetString() == email;
        if (operation != "catalog_hit") return false;
        var canonical = new ProductLookupRequest(barcode).CanonicalBarcode();
        var product = body.GetProperty("product");
        return canonical is not null && body.GetProperty("barcode").GetString() == canonical &&
            product.GetProperty("barcode").GetString() == canonical &&
            !string.IsNullOrWhiteSpace(product.GetProperty("name").GetString()) &&
            body.GetProperty("version").GetInt32() == 1 &&
            product.GetProperty("nutrients").GetProperty("kcal").GetDouble() == 350;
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

    private static async Task ObserveAsync(string connection, List<Resources> samples, TaskCompletionSource ready, CancellationToken ct)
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
                    ready.TrySetResult();
                }
                await Task.Delay(100, ct);
            }
        }
        catch (OperationCanceledException) when (ct.IsCancellationRequested) { }
    }
}
