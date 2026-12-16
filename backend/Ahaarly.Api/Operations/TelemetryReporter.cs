using System.Diagnostics;
using System.Net.Http.Headers;
using System.Threading.Channels;
using Ahaarly.Api.Catalog;
using Microsoft.AspNetCore.Diagnostics;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Operations;

internal sealed record TelemetrySettings(
    Uri Endpoint,
    string Secret,
    string Environment,
    string Version,
    TimeSpan Interval);

internal sealed record StackFramePayload(
    string ClassName,
    string MethodName,
    string FileName,
    int LineNumber);

internal sealed record HeartbeatMetricsPayload(
    double ProcessCpuPct,
    double VmMemoryUsedPct,
    double WorkingSetMb,
    double GcHeapMb,
    long Gen2GcDelta,
    int ThreadCount,
    long ThreadPoolPending,
    double VmDiskUsedPct,
    bool PostgresReady,
    double PostgresLatencyMs,
    int PostgresConnections,
    double PostgresSizeMb,
    long HttpRequests,
    long Http5xx,
    long Http429,
    double HttpP95Ms,
    long CatalogHits,
    long CatalogMisses,
    long CatalogUnavailable,
    long LocalFoodHits);

internal sealed record AccountTotalsPayload(long Total, long NewToday, long Active1d, long Active7d, long Active30d);

// OB-L10: fixed aggregate gauges of currently retained rows; no identities or content.
internal sealed record BusinessTotalsPayload(long AccountCap, long Admitted, long Waitlisted,
    long DraftsSubmitted, long DraftsPending, long DraftsApproved, long ApprovedProducts,
    long ReportsSubmitted, long ReportsPending, long DeletionsPending);

// AV-22: the previous UTC day's admin AI check totals; counts and sums only.
internal sealed record AiCheckTotalsPayload(long Checks, long Failed, long SuggestionsShown, long Applied,
    long Dropped, long InputTokens, long OutputTokens, long CostMicroUsd);

internal sealed record BackendHeartbeatPayload(
    string Kind,
    string Environment,
    string Version,
    string Route,
    string Status,
    HeartbeatMetricsPayload Metrics,
    IReadOnlyList<DownloadCountPayload> Downloads,
    AccountTotalsPayload? Accounts,
    BusinessTotalsPayload? Business = null,
    AiCheckTotalsPayload? AiChecks = null);

internal sealed record BackendServerErrorPayload(
    string Kind,
    string Environment,
    string Version,
    string Route,
    string Status,
    int StatusCode,
    string ExceptionClass,
    IReadOnlyList<StackFramePayload> Frames);

internal sealed class HttpTelemetryBuffer
{
    private readonly double[] latenciesMs = new double[512];
    private readonly object sync = new();
    private long requests;
    private long errors5xx;
    private long rateLimited429;
    private int cursor;
    private int sampleCount;

    internal void Record(int statusCode, double durationMs)
    {
        lock (sync)
        {
            requests++;
            if (statusCode >= 500)
                errors5xx++;
            else if (statusCode == StatusCodes.Status429TooManyRequests)
                rateLimited429++;

            latenciesMs[cursor] = Math.Max(0, durationMs);
            cursor = (cursor + 1) % latenciesMs.Length;
            sampleCount = Math.Min(latenciesMs.Length, sampleCount + 1);
        }
    }

    internal (long Requests, long Errors5xx, long RateLimited429, double P95Ms) DrainInterval()
    {
        double[] copy;
        long req;
        long err5xx;
        long rl429;
        lock (sync)
        {
            req = requests;
            err5xx = errors5xx;
            rl429 = rateLimited429;
            copy = new double[sampleCount];
            Array.Copy(latenciesMs, copy, sampleCount);
            requests = 0;
            errors5xx = 0;
            rateLimited429 = 0;
            cursor = 0;
            sampleCount = 0;
        }

        if (copy.Length == 0)
            return (req, err5xx, rl429, 0);

        Array.Sort(copy);
        var idx = Math.Clamp((int)Math.Ceiling(copy.Length * 0.95) - 1, 0, copy.Length - 1);
        return (req, err5xx, rl429, Math.Round(copy[idx], 2));
    }
}

internal sealed class TelemetryReporter : BackgroundService
{
    internal const string HttpClientName = "Telemetry";

    private readonly IServiceScopeFactory scopes;
    private readonly IHttpClientFactory httpClients;
    private readonly HttpTelemetryBuffer httpBuffer;
    private readonly DownloadTelemetryBuffer downloads;
    private readonly LookupSnapshot lookups;
    private readonly TimeProvider time;
    private readonly ILogger<TelemetryReporter> logger;
    private readonly TelemetrySettings? settings;
    private readonly Channel<BackendServerErrorPayload> errorQueue =
        Channel.CreateBounded<BackendServerErrorPayload>(new BoundedChannelOptions(32)
        {
            FullMode = BoundedChannelFullMode.DropOldest,
            SingleReader = true,
            SingleWriter = false,
        });

    private readonly object sampleSync = new();
    private TimeSpan previousCpuTime;
    private DateTimeOffset previousWallTime;
    private int previousGen2Collections;
    private long[] previousLookupCounts;
    private DateTimeOffset? lastAccountSnapshotHour;
    private DateTimeOffset? lastBusinessSnapshotDay;
    private long creditsDiscrepanciesObserved;
    private long globalAiCapAlertsObserved;
    private int lastGlobalAiCapDayNumber;
    private long voucherSpikeAlertsObserved;

    internal long CreditsDiscrepanciesObserved => Interlocked.Read(ref creditsDiscrepanciesObserved);
    internal long GlobalAiCapAlertsObserved => Interlocked.Read(ref globalAiCapAlertsObserved);
    internal long VoucherSpikeAlertsObserved => Interlocked.Read(ref voucherSpikeAlertsObserved);

    public TelemetryReporter(
        IConfiguration configuration,
        IServiceScopeFactory scopes,
        IHttpClientFactory httpClients,
        HttpTelemetryBuffer httpBuffer,
        DownloadTelemetryBuffer downloads,
        LookupSnapshot lookups,
        TimeProvider time,
        ILogger<TelemetryReporter> logger)
    {
        this.scopes = scopes;
        this.httpClients = httpClients;
        this.httpBuffer = httpBuffer;
        this.downloads = downloads;
        this.lookups = lookups;
        this.time = time;
        this.logger = logger;
        settings = ReadSettings(configuration);
        previousCpuTime = Environment.CpuUsage.TotalTime;
        previousWallTime = time.GetUtcNow();
        previousGen2Collections = GC.CollectionCount(2);
        previousLookupCounts = lookups.CountsSnapshot();
    }

    internal bool IsEnabled => settings is not null;

    internal static TelemetrySettings? ReadSettings(IConfiguration configuration)
    {
        var rawEndpoint = configuration["Telemetry:Endpoint"]?.Trim();
        var rawSecret = (configuration["Telemetry:Secret"]
            ?? configuration["TELEMETRY_BACKEND_SECRET"])?.Trim();
        if (string.IsNullOrWhiteSpace(rawEndpoint) || string.IsNullOrWhiteSpace(rawSecret))
            return null;

        if (!Uri.TryCreate(rawEndpoint, UriKind.Absolute, out var uri))
            return null;

        var allowHttp = string.Equals(configuration["Telemetry:AllowInsecureHttp"], "true",
            StringComparison.OrdinalIgnoreCase);
        if (uri.Scheme != Uri.UriSchemeHttps && !(allowHttp && uri.Scheme == Uri.UriSchemeHttp))
            return null;

        var environment = configuration["Telemetry:Environment"]?.Trim();
        if (string.IsNullOrWhiteSpace(environment))
            environment = "production";

        var version = configuration["Telemetry:Version"]?.Trim();
        if (string.IsNullOrWhiteSpace(version))
            version = typeof(TelemetryReporter).Assembly.GetName().Version?.ToString() ?? "unknown";

        var seconds = 60;
        if (int.TryParse(configuration["Telemetry:IntervalSeconds"], out var configuredSeconds) &&
            configuredSeconds >= 5 && configuredSeconds <= 3600)
            seconds = configuredSeconds;

        return new TelemetrySettings(uri, rawSecret, environment, version, TimeSpan.FromSeconds(seconds));
    }

    // OB-04: Scrubbed exception class and stack frames only; never sends exception messages, tokens, or bodies.
    internal void EnqueueServerError(HttpContext context, int statusCode, Exception? exception)
    {
        if (settings is null || exception is null)
            return;

        var route = ResolveRouteTemplate(context);
        var payload = BuildServerErrorPayload(settings, route, statusCode, exception);
        errorQueue.Writer.TryWrite(payload);
    }

    internal void RecordCreditsDiscrepancy(int count)
    {
        if (count <= 0)
            return;
        Interlocked.Add(ref creditsDiscrepanciesObserved, count);
        if (settings is null)
            return;
        var payload = new BackendServerErrorPayload(
            Kind: "server_error",
            Environment: settings.Environment,
            Version: settings.Version,
            Route: "/internal/credits/consistency",
            Status: "http_500",
            StatusCode: 500,
            ExceptionClass: "Ahaarly.Api.Credits.LedgerConsistencyDiscrepancy",
            Frames: []);
        errorQueue.Writer.TryWrite(payload);
    }

    internal void RecordGlobalAiCapReached(DateOnly istDay)
    {
        var dayNumber = istDay.DayNumber;
        var prev = Interlocked.Exchange(ref lastGlobalAiCapDayNumber, dayNumber);
        if (prev == dayNumber)
            return;

        Interlocked.Increment(ref globalAiCapAlertsObserved);
        if (settings is null)
            return;
        var payload = new BackendServerErrorPayload(
            Kind: "server_error",
            Environment: settings.Environment,
            Version: settings.Version,
            Route: "/api/ai/v1/messages",
            Status: "http_503",
            StatusCode: 503,
            ExceptionClass: "Ahaarly.Api.Credits.GlobalDailyAiCapReached",
            Frames: []);
        errorQueue.Writer.TryWrite(payload);
    }

    internal void RecordVoucherFailureSpike()
    {
        Interlocked.Increment(ref voucherSpikeAlertsObserved);
        if (settings is null)
            return;
        var payload = new BackendServerErrorPayload(
            Kind: "server_error",
            Environment: settings.Environment,
            Version: settings.Version,
            Route: "/api/credits/vouchers/redeem",
            Status: "http_429",
            StatusCode: 429,
            ExceptionClass: "Ahaarly.Api.Credits.VoucherRedemptionFailureSpike",
            Frames: []);
        errorQueue.Writer.TryWrite(payload);
    }

    internal static string ResolveRouteTemplate(HttpContext context)
    {
        if (context.GetEndpoint() is RouteEndpoint routeEndpoint &&
            !string.IsNullOrWhiteSpace(routeEndpoint.RoutePattern.RawText))
        {
            var raw = routeEndpoint.RoutePattern.RawText!;
            return raw.StartsWith('/') ? raw : "/" + raw;
        }

        if (context.Request.Path.StartsWithSegments("/api/health"))
            return "/api/health";
        if (context.Request.Path.StartsWithSegments("/admin"))
            return "/admin";
        if (context.Request.Path.StartsWithSegments("/api"))
            return "/api/unmatched";
        return "unmatched";
    }

    internal static BackendServerErrorPayload BuildServerErrorPayload(
        TelemetrySettings settings, string route, int statusCode, Exception exception)
    {
        var exceptionClass = exception.GetType().FullName ?? exception.GetType().Name;
        var trace = new StackTrace(exception, fNeedFileInfo: true);
        var frames = new List<StackFramePayload>(capacity: 30);
        foreach (var frame in trace.GetFrames() ?? [])
        {
            if (frames.Count >= 30)
                break;

            var method = frame.GetMethod();
            if (method is null)
                continue;

            var className = method.DeclaringType?.FullName ?? "Unknown";
            var fileName = Path.GetFileName(frame.GetFileName()) ?? "";
            var lineNumber = Math.Max(0, frame.GetFileLineNumber());
            frames.Add(new StackFramePayload(className, method.Name, fileName, lineNumber));
        }

        return new BackendServerErrorPayload(
            Kind: "server_error",
            Environment: settings.Environment,
            Version: settings.Version,
            Route: route,
            Status: $"http_{statusCode}",
            StatusCode: statusCode,
            ExceptionClass: exceptionClass,
            Frames: frames);
    }

    internal static double ParseLinuxMemoryUsedPercent(string memInfoContent)
    {
        if (string.IsNullOrWhiteSpace(memInfoContent))
            return 0;

        long memTotalKb = 0;
        long memAvailableKb = -1;
        foreach (var rawLine in memInfoContent.Split('\n'))
        {
            var line = rawLine.Trim();
            if (line.StartsWith("MemTotal:", StringComparison.Ordinal))
                memTotalKb = ParseKilobytes(line["MemTotal:".Length..]);
            else if (line.StartsWith("MemAvailable:", StringComparison.Ordinal))
                memAvailableKb = ParseKilobytes(line["MemAvailable:".Length..]);

            if (memTotalKb > 0 && memAvailableKb >= 0)
                break;
        }

        if (memTotalKb <= 0 || memAvailableKb < 0 || memAvailableKb > memTotalKb)
            return 0;

        return Math.Round((memTotalKb - memAvailableKb) * 100.0 / memTotalKb, 2);
    }

    private static long ParseKilobytes(string segment)
    {
        var trimmed = segment.Trim();
        var end = 0;
        while (end < trimmed.Length && char.IsAsciiDigit(trimmed[end]))
            end++;
        return end > 0 && long.TryParse(trimmed[..end], out var value) ? value : 0;
    }

    protected override async Task ExecuteAsync(CancellationToken stoppingToken)
    {
        if (settings is null)
            return;

        var errorConsumer = DrainErrorsLoopAsync(stoppingToken);
        using var timer = new PeriodicTimer(settings.Interval, time);
        try
        {
            while (await timer.WaitForNextTickAsync(stoppingToken))
            {
                await SendHeartbeatOnceAsync(stoppingToken);
            }
        }
        catch (OperationCanceledException) when (stoppingToken.IsCancellationRequested)
        {
        }

        await errorConsumer;
    }

    private async Task DrainErrorsLoopAsync(CancellationToken stoppingToken)
    {
        try
        {
            await foreach (var error in errorQueue.Reader.ReadAllAsync(stoppingToken))
            {
                await PostPayloadAsync(error, stoppingToken);
            }
        }
        catch (OperationCanceledException) when (stoppingToken.IsCancellationRequested)
        {
        }
    }

    internal async Task FlushPendingErrorsOnceAsync(CancellationToken cancellation)
    {
        while (errorQueue.Reader.TryRead(out var error))
            await PostPayloadAsync(error, cancellation);
    }

    internal async Task SendHeartbeatOnceAsync(CancellationToken cancellation)
    {
        if (settings is null)
            return;

        var payload = await CollectHeartbeatAsync(settings, cancellation);
        await PostPayloadAsync(payload, cancellation);
    }

    internal async Task<BackendHeartbeatPayload> CollectHeartbeatAsync(
        TelemetrySettings activeSettings, CancellationToken cancellation)
    {
        double cpuPct;
        long gen2Delta;
        long catalogHits;
        long catalogMisses;
        long catalogUnavailable;
        long localFoodHits;

        var now = time.GetUtcNow();
        var currentCpu = Environment.CpuUsage.TotalTime;
        var currentGen2 = GC.CollectionCount(2);
        var currentLookups = lookups.CountsSnapshot();

        lock (sampleSync)
        {
            var wallMs = Math.Max(1.0, (now - previousWallTime).TotalMilliseconds);
            var cpuMs = Math.Max(0.0, (currentCpu - previousCpuTime).TotalMilliseconds);
            cpuPct = Math.Round(cpuMs * 100.0 / wallMs, 2);
            previousWallTime = now;
            previousCpuTime = currentCpu;

            gen2Delta = Math.Max(0, currentGen2 - previousGen2Collections);
            previousGen2Collections = currentGen2;

            long Delta(LookupOutcome outcome) =>
                Math.Max(0, currentLookups[(int)outcome] - previousLookupCounts[(int)outcome]);

            catalogHits = Delta(LookupOutcome.Catalog);
            catalogMisses = Delta(LookupOutcome.Missing);
            catalogUnavailable = Delta(LookupOutcome.Unavailable);
            localFoodHits = Delta(LookupOutcome.MyFoods);
            previousLookupCounts = currentLookups;
        }

        var workingSetMb = Math.Round(Environment.WorkingSet / (1024.0 * 1024.0), 2);
        var heapBytes = GC.GetGCMemoryInfo().HeapSizeBytes;
        if (heapBytes <= 0)
            heapBytes = GC.GetTotalMemory(forceFullCollection: false);
        var gcHeapMb = Math.Round(heapBytes / (1024.0 * 1024.0), 2);

        var vmMemoryPct = ReadHostMemoryUsedPercent();
        var vmDiskPct = ReadDiskUsedPercent();
        var (pgReady, pgLatencyMs, pgConnections, pgSizeMb) = await ProbeDatabaseAsync(cancellation);
        var accounts = pgReady ? await CollectAccountsIfDueAsync(now, cancellation) : null;
        var (business, aiChecks) = pgReady ? await CollectBusinessIfDueAsync(now, cancellation) : (null, null);
        var (httpReq, http5xx, http429, httpP95Ms) = httpBuffer.DrainInterval();

        var metrics = new HeartbeatMetricsPayload(
            ProcessCpuPct: cpuPct,
            VmMemoryUsedPct: vmMemoryPct,
            WorkingSetMb: workingSetMb,
            GcHeapMb: gcHeapMb,
            Gen2GcDelta: gen2Delta,
            ThreadCount: ThreadPool.ThreadCount,
            ThreadPoolPending: ThreadPool.PendingWorkItemCount,
            VmDiskUsedPct: vmDiskPct,
            PostgresReady: pgReady,
            PostgresLatencyMs: pgLatencyMs,
            PostgresConnections: pgConnections,
            PostgresSizeMb: pgSizeMb,
            HttpRequests: httpReq,
            Http5xx: http5xx,
            Http429: http429,
            HttpP95Ms: httpP95Ms,
            CatalogHits: catalogHits,
            CatalogMisses: catalogMisses,
            CatalogUnavailable: catalogUnavailable,
            LocalFoodHits: localFoodHits);

        return new BackendHeartbeatPayload(
            Kind: "heartbeat",
            Environment: activeSettings.Environment,
            Version: activeSettings.Version,
            Route: "system",
            Status: pgReady ? "ok" : "db_unavailable",
            Metrics: metrics,
            Downloads: downloads.DrainInterval(),
            Accounts: accounts, Business: business, AiChecks: aiChecks);
    }

    // OB-L1: read only aggregate counts, at most once per UTC hour on a healthy database.
    // A failed sample is absent, not a zero count; ordinary operational heartbeats still run.
    private async Task<AccountTotalsPayload?> CollectAccountsIfDueAsync(DateTimeOffset now, CancellationToken cancellation)
    {
        var hour = new DateTimeOffset(now.UtcDateTime.Date.AddHours(now.UtcDateTime.Hour), TimeSpan.Zero);
        lock (sampleSync)
        {
            if (lastAccountSnapshotHour >= hour)
                return null;
            lastAccountSnapshotHour = hour;
        }
        try
        {
            using var scope = scopes.CreateScope();
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            using var timeout = CancellationTokenSource.CreateLinkedTokenSource(cancellation);
            timeout.CancelAfter(TimeSpan.FromSeconds(3));
            return await ReadAccountTotalsAsync(db, now, timeout.Token);
        }
        catch (OperationCanceledException) when (cancellation.IsCancellationRequested)
        {
            throw;
        }
        catch (Exception)
        {
            // No identifiers, query values, or database exception text in telemetry.
            return null;
        }
    }

    internal static async Task<AccountTotalsPayload> ReadAccountTotalsAsync(
        CatalogDb db, DateTimeOffset now, CancellationToken cancellation)
    {
        now = now.ToUniversalTime();
        var today = new DateTimeOffset(now.UtcDateTime.Date, TimeSpan.Zero);
        var day = now.AddDays(-1);
        var week = now.AddDays(-7);
        var month = now.AddDays(-30);
        // One SQL aggregate statement; no account rows or identifiers are materialized.
        return await db.Users.AsNoTracking().GroupBy(_ => 1)
            .Select(g => new AccountTotalsPayload(
                g.LongCount(),
                g.LongCount(u => u.CreatedAt >= today && u.CreatedAt <= now),
                g.LongCount(u => u.LastSeenAt >= day && u.LastSeenAt <= now),
                g.LongCount(u => u.LastSeenAt >= week && u.LastSeenAt <= now),
                g.LongCount(u => u.LastSeenAt >= month && u.LastSeenAt <= now)))
            .FirstOrDefaultAsync(cancellation) ?? new AccountTotalsPayload(0, 0, 0, 0, 0);
    }

    // OB-L10: once per UTC day per origin, independent of the hourly account gauge.
    // Failed or timed-out snapshots are absent; normal heartbeats remain available.
    private async Task<(BusinessTotalsPayload?, AiCheckTotalsPayload?)> CollectBusinessIfDueAsync(DateTimeOffset now, CancellationToken cancellation)
    {
        var day = new DateTimeOffset(now.UtcDateTime.Date, TimeSpan.Zero);
        lock (sampleSync)
        {
            if (lastBusinessSnapshotDay >= day) return (null, null);
            lastBusinessSnapshotDay = day;
        }
        try
        {
            using var scope = scopes.CreateScope();
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var admission = scope.ServiceProvider.GetRequiredService<Ahaarly.Api.Identity.AccountAdmission>();
            using var timeout = CancellationTokenSource.CreateLinkedTokenSource(cancellation);
            timeout.CancelAfter(TimeSpan.FromSeconds(3));
            var business = await ReadBusinessTotalsAsync(db, admission.Cap, timeout.Token);
            AiCheckTotalsPayload? aiChecks = null;
            try { aiChecks = await ReadAiCheckTotalsAsync(db, day.AddDays(-1), timeout.Token); }
            catch (OperationCanceledException) when (cancellation.IsCancellationRequested) { throw; }
            catch (Exception) { /* AV-22 is optional; never hold back the business gauge for it. */ }
            return (business, aiChecks);
        }
        catch (OperationCanceledException) when (cancellation.IsCancellationRequested) { throw; }
        catch (Exception)
        {
            // Permit the next heartbeat to retry a failed aggregate, not a successful one.
            lock (sampleSync)
                if (lastBusinessSnapshotDay == day) lastBusinessSnapshotDay = null;
            return (null, null);
        }
    }

    /// <summary>AV-22: totals of the admin AI checks of one UTC day. Suggestions shown are
    /// counted from the stored validated results; nothing identifying leaves this method.</summary>
    internal static async Task<AiCheckTotalsPayload> ReadAiCheckTotalsAsync(CatalogDb db, DateTimeOffset day,
        CancellationToken cancellation)
    {
        var end = day.AddDays(1);
        var checks = await db.AiChecks.AsNoTracking().Where(row => row.CheckedAt >= day && row.CheckedAt < end)
            .Select(row => new { row.Outcome, row.Result, row.Dropped, row.InputTokens, row.OutputTokens, row.CostEstimate })
            .ToListAsync(cancellation);
        var applied = await db.AiChecks.AsNoTracking().Where(row => row.AppliedAt >= day && row.AppliedAt < end)
            .Select(row => row.Applied).ToListAsync(cancellation);
        var shown = checks.Sum(row => (long)(Ahaarly.Api.Admin.AiCheckResult.Read(row.Result)?.Suggestions.Length ?? 0));
        var cost = checks.Sum(row => row.CostEstimate ?? 0m);
        return new(checks.Count, checks.LongCount(row => row.Outcome == "failed"), shown, applied.Sum(value => (long)value),
            checks.Sum(row => (long)row.Dropped), checks.Sum(row => row.InputTokens), checks.Sum(row => row.OutputTokens),
            (long)decimal.Round(cost * 1_000_000m, 0, MidpointRounding.AwayFromZero));
    }

    internal static async Task<BusinessTotalsPayload> ReadBusinessTotalsAsync(
        CatalogDb db, int cap, CancellationToken cancellation)
    {
        // Read a consistent snapshot across all aggregate queries. No entity rows are materialized.
        await using var transaction = await db.Database.BeginTransactionAsync(
            db.Database.IsNpgsql() ? System.Data.IsolationLevel.RepeatableRead : System.Data.IsolationLevel.Serializable, cancellation);
        var users = await db.Users.AsNoTracking().GroupBy(_ => 1)
            .Select(g => new {
                Admitted = g.LongCount(u => u.DisabledAt == null && u.WaitlistedAt == null),
                Waiting = g.LongCount(u => u.DisabledAt == null && u.WaitlistedAt != null)
            }).FirstOrDefaultAsync(cancellation);
        var drafts = await db.Drafts.AsNoTracking().GroupBy(_ => 1)
            .Select(g => new {
                Submitted = g.LongCount(),
                Pending = g.LongCount(d => d.ReviewedAt == null),
                Approved = g.LongCount(d => d.ReviewedAt != null && d.Decision == "approved")
            }).FirstOrDefaultAsync(cancellation);
        var products = await db.Products.AsNoTracking().LongCountAsync(p => !p.Retired, cancellation);
        var reports = await db.Reports.AsNoTracking().GroupBy(_ => 1)
            .Select(g => new {
                Submitted = g.LongCount(),
                Pending = g.LongCount(r => r.ReviewedAt == null)
            }).FirstOrDefaultAsync(cancellation);
        var deletions = await db.Deletions.AsNoTracking().LongCountAsync(d => d.DeletedAt == null && d.UserId != null, cancellation);
        await transaction.CommitAsync(cancellation);
        return new(cap, users?.Admitted ?? 0, users?.Waiting ?? 0, drafts?.Submitted ?? 0,
            drafts?.Pending ?? 0, drafts?.Approved ?? 0, products, reports?.Submitted ?? 0,
            reports?.Pending ?? 0, deletions);
    }

    private async Task<(bool Ready, double LatencyMs, int Connections, double SizeMb)> ProbeDatabaseAsync(
        CancellationToken cancellation)
    {
        var start = Stopwatch.GetTimestamp();
        try
        {
            using var scope = scopes.CreateScope();
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            using var timeout = CancellationTokenSource.CreateLinkedTokenSource(cancellation);
            timeout.CancelAfter(TimeSpan.FromSeconds(3));

            var provider = db.Database.ProviderName ?? "";
            if (provider.Contains("Npgsql", StringComparison.OrdinalIgnoreCase))
            {
                var connection = db.Database.GetDbConnection();
                var shouldClose = connection.State != System.Data.ConnectionState.Open;
                if (shouldClose)
                    await connection.OpenAsync(timeout.Token);
                try
                {
                    await using var command = connection.CreateCommand();
                    command.CommandText =
                        "SELECT pg_database_size(current_database()), " +
                        "(SELECT count(*)::int FROM pg_stat_activity WHERE datname = current_database());";
                    await using var reader = await command.ExecuteReaderAsync(timeout.Token);
                    var elapsed = Math.Round(Stopwatch.GetElapsedTime(start).TotalMilliseconds, 2);
                    if (await reader.ReadAsync(timeout.Token))
                    {
                        var sizeBytes = reader.IsDBNull(0) ? 0L : reader.GetInt64(0);
                        var activeConns = reader.IsDBNull(1) ? 0 : reader.GetInt32(1);
                        return (true, elapsed, activeConns, Math.Round(sizeBytes / (1024.0 * 1024.0), 2));
                    }
                    return (true, elapsed, 0, 0);
                }
                finally
                {
                    if (shouldClose)
                        await connection.CloseAsync();
                }
            }

            var canConnect = await db.Database.CanConnectAsync(timeout.Token);
            var latency = Math.Round(Stopwatch.GetElapsedTime(start).TotalMilliseconds, 2);
            return (canConnect, latency, canConnect ? 1 : 0, 0);
        }
        catch
        {
            var latency = Math.Round(Stopwatch.GetElapsedTime(start).TotalMilliseconds, 2);
            return (false, latency, 0, 0);
        }
    }

    private static double ReadHostMemoryUsedPercent()
    {
        try
        {
            const string procMemInfo = "/proc/meminfo";
            return File.Exists(procMemInfo)
                ? ParseLinuxMemoryUsedPercent(File.ReadAllText(procMemInfo))
                : 0;
        }
        catch
        {
            return 0;
        }
    }

    private static double ReadDiskUsedPercent()
    {
        try
        {
            var root = Path.GetPathRoot(AppContext.BaseDirectory);
            if (string.IsNullOrWhiteSpace(root))
                return 0;
            var drive = new DriveInfo(root);
            if (!drive.IsReady || drive.TotalSize <= 0)
                return 0;
            var used = drive.TotalSize - drive.AvailableFreeSpace;
            return Math.Round(Math.Clamp(used * 100.0 / drive.TotalSize, 0, 100), 2);
        }
        catch
        {
            return 0;
        }
    }

    private async Task PostPayloadAsync<T>(T payload, CancellationToken cancellation)
    {
        if (settings is null)
            return;

        try
        {
            using var client = httpClients.CreateClient(HttpClientName);
            using var request = new HttpRequestMessage(HttpMethod.Post, settings.Endpoint);
            request.Headers.Authorization = new AuthenticationHeaderValue("Bearer", settings.Secret);
            request.Content = JsonContent.Create(payload);
            using var timeout = CancellationTokenSource.CreateLinkedTokenSource(cancellation);
            timeout.CancelAfter(TimeSpan.FromSeconds(5));
            using var response = await client.SendAsync(request, HttpCompletionOption.ResponseHeadersRead, timeout.Token);
            if (payload is BackendHeartbeatPayload && response.StatusCode != System.Net.HttpStatusCode.Accepted)
                logger.LogWarning("Telemetry heartbeat was not accepted. HTTP status: {StatusCode}.", (int)response.StatusCode);
        }
        catch (OperationCanceledException) when (cancellation.IsCancellationRequested)
        {
        }
        catch (Exception)
        {
            // Report at heartbeat cadence without logging the endpoint, payload, or exception details.
            if (payload is BackendHeartbeatPayload)
                logger.LogWarning("Telemetry heartbeat could not reach the receiver.");
        }
    }
}
