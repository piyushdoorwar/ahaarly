using System.Collections.Concurrent;
using System.Globalization;
using System.Net;
using System.Net.Http.Headers;
using System.Net.Http.Json;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.Json.Nodes;
using System.Text.RegularExpressions;
using Ahaarly.Api.Admin;
using Ahaarly.Api.Catalog;
using Ahaarly.Api.Credits;
using Ahaarly.Api.Identity;
using Microsoft.AspNetCore.Http;
using Microsoft.Data.Sqlite;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.Configuration;
using Microsoft.Extensions.DependencyInjection;
using Microsoft.Extensions.DependencyInjection.Extensions;
using Microsoft.Extensions.Logging;
using Microsoft.Extensions.Primitives;

namespace Ahaarly.Api.Tests;

public sealed class PlayIntegrityTests
{
    private const string Package = PlayIntegrityProcessor.PackageName;
    private const string ProjectNumber = "123456789012";
    private const string ServiceAccountName = "integrity-decoder";
    private const string IntegrityPath = "/admin/settings/hosted-ai/integrity";
    private static readonly DateTimeOffset Start = new(2026, 12, 21, 6, 0, 0, TimeSpan.Zero); // 11:30 IST
    private static readonly Lazy<string> FakeKey = new(CreateFakeServiceAccountJson);
    private static readonly string EncryptionKey =
        Convert.ToBase64String(Enumerable.Range(71, 32).Select(i => (byte)i).ToArray());
    private static readonly string PepperValue =
        Convert.ToBase64String(Enumerable.Range(91, 32).Select(i => (byte)i).ToArray());

    // A throwaway key generated at run time: valid JSON and PKCS#8, never a real credential.
    private static string CreateFakeServiceAccountJson()
    {
        using var rsa = RSA.Create(2048);
        return JsonSerializer.Serialize(new Dictionary<string, string>
        {
            ["type"] = "service_account",
            ["project_id"] = "fixture-project",
            ["private_key_id"] = "fixture-key-id",
            ["private_key"] = rsa.ExportPkcs8PrivateKeyPem(),
            ["client_email"] = ServiceAccountName + "@fixture-project.iam.gserviceaccount.com",
            ["client_id"] = "1",
            ["token_uri"] = "https://oauth2.googleapis.com/token",
        });
    }

    private static Dictionary<string, string?> ConfiguredIntegrity() => new()
    {
        [PlayIntegrityServiceConfig.KeySetting] = FakeKey.Value,
        [PlayIntegrityServiceConfig.ProjectSetting] = ProjectNumber,
    };

    private static PlayIntegrityServiceConfig ServiceConfig(IReadOnlyDictionary<string, string?> values) =>
        new(new ConfigurationBuilder().AddInMemoryCollection(values).Build());

    internal static JsonElement Payload(
        string? requestHash,
        long? timestampMillis,
        string? recognition = "PLAY_RECOGNIZED",
        string? appPackage = Package,
        string[]? labels = null,
        string? licensing = "LICENSED",
        string? requestPackage = Package,
        bool testing = false,
        bool numericTimestamp = false,
        bool extras = false)
    {
        var request = new JsonObject();
        if (requestPackage is not null) request["requestPackageName"] = requestPackage;
        if (requestHash is not null) request["requestHash"] = requestHash;
        if (timestampMillis is { } ts)
            request["timestampMillis"] = numericTimestamp
                ? JsonValue.Create(ts)
                : JsonValue.Create(ts.ToString(CultureInfo.InvariantCulture));
        var app = new JsonObject { ["versionCode"] = "42", ["certificateSha256Digest"] = new JsonArray("fixture-digest") };
        if (recognition is not null) app["appRecognitionVerdict"] = recognition;
        if (appPackage is not null) app["packageName"] = appPackage;
        var deviceLabels = new JsonArray();
        foreach (var label in labels ?? ["MEETS_DEVICE_INTEGRITY", "MEETS_BASIC_INTEGRITY"])
            deviceLabels.Add((JsonNode?)JsonValue.Create(label));
        var root = new JsonObject
        {
            ["requestDetails"] = request,
            ["appIntegrity"] = app,
            ["deviceIntegrity"] = new JsonObject
            {
                ["deviceRecognitionVerdict"] = deviceLabels,
                ["recentDeviceActivity"] = new JsonObject { ["deviceActivityLevel"] = "LEVEL_2" },
            },
            ["accountDetails"] = licensing is null ? new JsonObject() : new JsonObject { ["appLicensingVerdict"] = licensing },
        };
        if (testing)
            root["testingDetails"] = new JsonObject { ["isTestingResponse"] = true };
        if (extras)
        {
            root["environmentDetails"] = new JsonObject { ["playProtectVerdict"] = "NO_ISSUES" };
            root["deviceIntegrity"]!["deviceAttributes"] = new JsonObject { ["sdkVersion"] = 35 };
            root["futureVerdicts"] = new JsonObject { ["something"] = new JsonArray("NEW_VALUE") };
        }
        return JsonSerializer.SerializeToElement(root);
    }

    private sealed class FakeDecoder : IPlayIntegrityDecoder
    {
        public ConcurrentQueue<string> Tokens { get; } = new();
        public Func<string, CancellationToken, Task<PlayIntegrityDecodeResult>> Handler { get; set; } =
            (_, _) => Task.FromResult(new PlayIntegrityDecodeResult(500, null));

        public Task<PlayIntegrityDecodeResult> DecodeAsync(string packageName, string token, CancellationToken cancellation)
        {
            Assert.Equal(Package, packageName);
            Tokens.Enqueue(token);
            return Handler(token, cancellation);
        }
    }

    private sealed class CapturingLoggerProvider : ILoggerProvider
    {
        public ConcurrentQueue<string> Messages { get; } = new();
        public ILogger CreateLogger(string categoryName) => new EntryLogger(categoryName, Messages);
        public void Dispose() { }

        private sealed class EntryLogger(string category, ConcurrentQueue<string> sink) : ILogger
        {
            public IDisposable? BeginScope<TState>(TState state) where TState : notnull => null;
            public bool IsEnabled(LogLevel logLevel) => true;
            public void Log<TState>(LogLevel logLevel, EventId eventId, TState state, Exception? exception,
                Func<TState, Exception?, string> formatter) =>
                sink.Enqueue($"[{category}] {formatter(state, exception)} {exception?.Message}");
        }
    }

    private sealed class FakeHostedTransport : IHostedAnthropicTransport
    {
        public ConcurrentQueue<HostedUpstreamRequest> Received { get; } = new();
        public Func<HostedUpstreamRequest, CancellationToken, Task<HostedUpstreamResponse>> Handler { get; set; } =
            (_, _) => throw new InvalidOperationException("Configure FakeHostedTransport.Handler.");

        public Task<HostedUpstreamResponse> SendAsync(HostedUpstreamRequest request, CancellationToken cancellation)
        {
            Received.Enqueue(request);
            return Handler(request, cancellation);
        }
    }

    private sealed class AlwaysOkAdminGateway : IAnthropicGateway
    {
        public Task<ModelsResult> ListModelsAsync(string candidate, CancellationToken cancellation) =>
            Task.FromResult(new ModelsResult(KeyCheck.Ok, []));

        public Task<AiReply> ReviewAsync(string candidate, JsonObject request, CancellationToken cancellation) =>
            throw new NotSupportedException();
    }

    /// <summary>A private in-memory database with one account, for the worker's own steps.</summary>
    private sealed class Fixture : IAsyncDisposable
    {
        private Fixture(SqliteConnection connection, ManualTimeProvider clock, Guid userId)
        {
            Connection = connection;
            Clock = clock;
            UserId = userId;
            Settings = new PlayIntegritySettingsCache(clock);
        }

        public SqliteConnection Connection { get; }
        public ManualTimeProvider Clock { get; }
        public Guid UserId { get; }
        public PlayIntegritySettingsCache Settings { get; }
        public PlayIntegrityMonitor Monitor { get; } = new();
        public FakeDecoder Decoder { get; } = new();

        public static async Task<Fixture> CreateAsync()
        {
            var connection = new SqliteConnection("Data Source=:memory:");
            await connection.OpenAsync();
            var clock = new ManualTimeProvider(Start);
            var user = new UserAccount { GoogleSub = "integrity-fixture", Email = "integrity@example.com", DisplayName = "Fixture" };
            var fixture = new Fixture(connection, clock, user.Id);
            await using var db = fixture.Db();
            await db.Database.EnsureCreatedAsync();
            db.Users.Add(user);
            await db.SaveChangesAsync();
            return fixture;
        }

        public CatalogDb Db() => new(new DbContextOptionsBuilder<CatalogDb>().UseSqlite(Connection).Options, Clock);

        public PlayIntegrityProcessor Processor(bool configured = true) => new(Settings,
            ServiceConfig(configured ? ConfiguredIntegrity() : new Dictionary<string, string?>()), Decoder, Monitor, Clock);

        public PlayIntegrityCaptureItem Item(IntegrityHeaderResult header, string? requestId = null,
            IntegrityAction action = IntegrityAction.AiRequest, Guid? userId = null) =>
            new(userId ?? UserId, action, header, requestId, Clock.GetUtcNow());

        public async Task SaveSettingsAsync(string mode = "log", int perAccount = 100, int service = 8_000)
        {
            await using var db = Db();
            await PlayIntegritySettingsCache.EnsureSeededAsync(db, default);
            var current = await db.PlayIntegritySettingsVersions.MaxAsync(s => s.Version);
            Assert.True(await HostedAiConfigEditor.SavePlayIntegritySettingsAsync(db, current, new PlayIntegritySettingsVersion
            {
                Version = current + 1, Mode = mode, PerAccountDailyDecodes = perAccount, ServiceDailyDecodes = service,
                AiWaitMs = 800, VoucherWaitMs = 2_000, EffectiveAt = db.Now(), Operator = "op@example.com", Reason = "Test",
            }, default));
            Settings.Invalidate();
        }

        public async Task<string?> HandleAsync(PlayIntegrityCaptureItem item, bool configured = true)
        {
            await using var db = Db();
            return await Processor(configured).HandleAsync(db, item, default);
        }

        public async Task<List<PlayIntegrityCheck>> ChecksAsync()
        {
            await using var db = Db();
            return await db.PlayIntegrityChecks.AsNoTracking().ToListAsync();
        }

        public ValueTask DisposeAsync() => Connection.DisposeAsync();
    }

    private static IntegrityHeaderResult.Token Token(string value = "fixture.token-AB_c=+/", int? waited = 120) => new(value, waited);

    private static string Hash(string action, Guid id) => PlayIntegrityRequestHash.Compute(action, id.ToString("D"))!;

    // ---------- PI-12 ----------

    [Theory]
    [InlineData("ai_request", "3f2b8c1e-5d4a-4e7b-9c0d-1a2b3c4d5e6f", "d32627342b5f46628d7fb392b54f4713605229c37bce9daf5dc5916a94f1bb10")]
    [InlineData("ai_request", "3F2B8C1E-5D4A-4E7B-9C0D-1A2B3C4D5E6F", "d32627342b5f46628d7fb392b54f4713605229c37bce9daf5dc5916a94f1bb10")]
    [InlineData("voucher_redeem", "3f2b8c1e-5d4a-4e7b-9c0d-1a2b3c4d5e6f", "84899424662fb0a6e515dd200308472578e47a82a3863cbb97d060799699fcf1")]
    [InlineData("ai_request", "00000000-0000-4000-8000-000000000001", "fc8e732bc9c09f7634e0be29d522ee9ec197b9e4c1238c3319c3a15cecebe1c2")]
    [InlineData("ai_request", "not-a-uuid", null)]
    [InlineData("ai_request", "", null)]
    public void PI_12_server_request_hash_matches_the_shared_vectors(string action, string requestId, string? expected) =>
        Assert.Equal(expected, PlayIntegrityRequestHash.Compute(action, requestId));

    [Fact]
    public void PI_12_null_request_id_has_no_hash_and_wire_values_match_the_spec()
    {
        Assert.Null(PlayIntegrityRequestHash.Compute(IntegrityActions.AiRequest, null));
        Assert.Equal("ai_request", IntegrityActions.Wire(IntegrityAction.AiRequest));
        Assert.Equal("voucher_redeem", IntegrityActions.Wire(IntegrityAction.VoucherRedeem));
        Assert.Matches("^[0-9a-f]{64}$", PlayIntegrityRequestHash.Compute("ai_request", Guid.NewGuid().ToString("D"))!);
    }

    // ---------- PI-21 ----------

    private static IntegrityHeaderResult Read(params (string Name, StringValues Value)[] headers)
    {
        var dictionary = new HeaderDictionary();
        foreach (var (name, value) in headers)
            dictionary[name] = value;
        return PlayIntegrityCapture.Read(dictionary);
    }

    [Fact]
    public void PI_21_reads_exactly_one_result_per_branch()
    {
        const string tokenHeader = PlayIntegrityCapture.TokenHeader;
        const string errorHeader = PlayIntegrityCapture.ErrorHeader;
        const string waitHeader = PlayIntegrityCapture.WaitHeader;

        var token = Assert.IsType<IntegrityHeaderResult.Token>(Read((tokenHeader, "abcXYZ019-_.=+/"), (waitHeader, "312")));
        Assert.Equal("abcXYZ019-_.=+/", token.Value);
        Assert.Equal(312, token.WaitedMs);
        Assert.DoesNotContain("abcXYZ", token.ToString(), StringComparison.Ordinal);

        var error = Assert.IsType<IntegrityHeaderResult.ClientError>(Read((errorHeader, "TIMEOUT"), (waitHeader, "800")));
        Assert.Equal("TIMEOUT", error.Code);
        Assert.Equal(800, error.WaitedMs);

        Assert.IsType<IntegrityHeaderResult.Absent>(Read());
        Assert.IsType<IntegrityHeaderResult.Absent>(Read((waitHeader, "5")));

        void Malformed(string reason, params (string, StringValues)[] headers) =>
            Assert.Equal(reason, Assert.IsType<IntegrityHeaderResult.Malformed>(Read(headers)).Reason);
        Malformed(PlayIntegrityCapture.ReasonBothHeaders, (tokenHeader, "abc"), (errorHeader, "TIMEOUT"));
        Malformed(PlayIntegrityCapture.ReasonRepeatedHeader, (tokenHeader, new StringValues(["abc", "def"])));
        Malformed(PlayIntegrityCapture.ReasonRepeatedHeader, (errorHeader, new StringValues(["TIMEOUT", "UNKNOWN"])));
        Malformed(PlayIntegrityCapture.ReasonEmptyValue, (tokenHeader, ""));
        Malformed(PlayIntegrityCapture.ReasonEmptyValue, (errorHeader, ""));
        Malformed(PlayIntegrityCapture.ReasonTokenTooLarge, (tokenHeader, new string('a', PlayIntegrityCapture.MaxTokenLength + 1)));
        Malformed(PlayIntegrityCapture.ReasonTokenCharacters, (tokenHeader, "abc def"));
        // PI-21: a comma-joined value is two header values folded into one line.
        Malformed(PlayIntegrityCapture.ReasonRepeatedHeader, (tokenHeader, "abc,def"));
        Malformed(PlayIntegrityCapture.ReasonTokenCharacters, (tokenHeader, "abc;def"));
        Malformed(PlayIntegrityCapture.ReasonErrorCode, (errorHeader, "network_error"));
        Malformed(PlayIntegrityCapture.ReasonErrorCode, (errorHeader, new string('A', 65)));

        // The 16,384-character cap is inclusive.
        Assert.IsType<IntegrityHeaderResult.Token>(Read((tokenHeader, new string('a', PlayIntegrityCapture.MaxTokenLength))));
        Assert.IsType<IntegrityHeaderResult.ClientError>(Read((errorHeader, new string('A', 64))));
    }

    [Theory]
    [InlineData("0", 0)]
    [InlineData("60000", 60_000)]
    [InlineData("60001", null)]
    [InlineData("-1", null)]
    [InlineData("12.5", null)]
    [InlineData("abc", null)]
    [InlineData("", null)]
    public void PI_21_waited_ms_is_kept_only_from_0_to_60000(string raw, int? expected)
    {
        var result = Assert.IsType<IntegrityHeaderResult.ClientError>(
            Read((PlayIntegrityCapture.ErrorHeader, "TIMEOUT"), (PlayIntegrityCapture.WaitHeader, raw)));
        Assert.Equal(expected, result.WaitedMs);
        var missing = Assert.IsType<IntegrityHeaderResult.Token>(Read((PlayIntegrityCapture.TokenHeader, "abc")));
        Assert.Null(missing.WaitedMs);
    }

    // ---------- PI-23 ----------

    [Fact]
    public void PI_23_budget_checks_the_service_before_the_account()
    {
        Assert.Equal(PlayIntegrityBudgetDecision.SkipService, PlayIntegrityBudget.Decide(0, 0, 100, 0));
        Assert.Equal(PlayIntegrityBudgetDecision.SkipAccount, PlayIntegrityBudget.Decide(0, 0, 0, 100));
        Assert.Equal(PlayIntegrityBudgetDecision.SkipService, PlayIntegrityBudget.Decide(100, 8_000, 100, 8_000));
        Assert.Equal(PlayIntegrityBudgetDecision.SkipAccount, PlayIntegrityBudget.Decide(100, 7_999, 100, 8_000));
        Assert.Equal(PlayIntegrityBudgetDecision.Decode, PlayIntegrityBudget.Decide(99, 7_999, 100, 8_000));
        Assert.Equal(PlayIntegrityBudgetDecision.SkipService, PlayIntegrityBudget.Decide(500, 9_000, 100, 8_000));
    }

    // ---------- PI-23a ----------

    [Fact]
    public void PI_23a_one_payload_per_outcome_in_order()
    {
        var id = Guid.NewGuid();
        var hash = Hash("ai_request", id);
        var received = Start;
        var now = received.ToUnixTimeMilliseconds();
        string Outcome(JsonElement payload) => PlayIntegrityVerdict.Summarise(payload, Package, hash, received).Outcome;

        Assert.Equal("pass", Outcome(Payload(hash, now)));
        Assert.Equal("request_mismatch", Outcome(Payload(Hash("voucher_redeem", id), now)));
        Assert.Equal("request_mismatch", Outcome(Payload(hash.ToUpperInvariant(), now)));
        Assert.Equal("request_mismatch", Outcome(Payload(null, now)));
        Assert.Equal("request_mismatch", Outcome(Payload(hash, now, requestPackage: "com.example.other")));
        Assert.Equal("request_mismatch", Outcome(Payload(hash, now, requestPackage: null)));
        Assert.Equal("stale", Outcome(Payload(hash, null)));
        Assert.Equal("stale", Outcome(Payload(hash, now - 120_001)));
        Assert.Equal("stale", Outcome(Payload(hash, now + 60_001)));
        Assert.Equal("unevaluated", Outcome(Payload(hash, now, recognition: "UNEVALUATED")));
        Assert.Equal("unevaluated", Outcome(Payload(hash, now, recognition: null)));
        Assert.Equal("app_unrecognized", Outcome(Payload(hash, now, recognition: "UNRECOGNIZED_VERSION")));
        Assert.Equal("app_unrecognized", Outcome(Payload(hash, now, recognition: "SOMETHING_NEW")));
        Assert.Equal("app_unrecognized", Outcome(Payload(hash, now, appPackage: "com.example.other")));
        Assert.Equal("app_unrecognized", Outcome(Payload(hash, now, appPackage: null)));
        Assert.Equal("device_failed", Outcome(Payload(hash, now, labels: [])));
        Assert.Equal("device_failed", Outcome(Payload(hash, now, labels: ["MEETS_VIRTUAL_INTEGRITY"])));
        Assert.Equal("device_basic_only", Outcome(Payload(hash, now, labels: ["MEETS_BASIC_INTEGRITY"])));
        Assert.Equal("pass", Outcome(Payload(hash, now, labels: ["MEETS_DEVICE_INTEGRITY"])));
        Assert.Equal("unlicensed", Outcome(Payload(hash, now, licensing: "UNLICENSED")));
        Assert.Equal("unlicensed", Outcome(Payload(hash, now, licensing: null)));

        // Order: the first rule that applies wins.
        Assert.Equal("request_mismatch", Outcome(Payload(null, null, recognition: null, labels: [], licensing: null)));
        Assert.Equal("stale", Outcome(Payload(hash, now - 200_000, recognition: null, labels: [])));
        Assert.Equal("unevaluated", Outcome(Payload(hash, now, recognition: "UNEVALUATED", labels: [], licensing: null)));
        Assert.Equal("app_unrecognized", Outcome(Payload(hash, now, recognition: "UNRECOGNIZED_VERSION", labels: [])));
        Assert.Equal("device_failed", Outcome(Payload(hash, now, labels: [], licensing: "UNLICENSED")));
        Assert.Equal("device_basic_only", Outcome(Payload(hash, now, labels: ["MEETS_BASIC_INTEGRITY"], licensing: "UNLICENSED")));
    }

    [Fact]
    public void PI_23a_window_edges_unknown_fields_testing_flag_and_numeric_timestamps()
    {
        var hash = Hash("ai_request", Guid.NewGuid());
        var received = Start;
        var now = received.ToUnixTimeMilliseconds();

        Assert.Equal("pass", PlayIntegrityVerdict.Summarise(Payload(hash, now - 120_000), Package, hash, received).Outcome);
        Assert.Equal("pass", PlayIntegrityVerdict.Summarise(Payload(hash, now + 60_000), Package, hash, received).Outcome);
        Assert.Equal("pass", PlayIntegrityVerdict.Summarise(Payload(hash, now, numericTimestamp: true), Package, hash, received).Outcome);

        var extra = PlayIntegrityVerdict.Summarise(Payload(hash, now - 1_500, extras: true, testing: true), Package, hash, received);
        Assert.Equal("pass", extra.Outcome);
        Assert.True(extra.IsTestingResponse);
        Assert.Equal("PLAY_RECOGNIZED", extra.AppRecognitionVerdict);
        Assert.Equal(42L, extra.AppVersionCode);
        Assert.Equal(["MEETS_DEVICE_INTEGRITY", "MEETS_BASIC_INTEGRITY"], extra.DeviceLabels);
        Assert.Equal("LEVEL_2", extra.DeviceActivityLevel);
        Assert.Equal("LICENSED", extra.AppLicensingVerdict);
        Assert.Equal(1_500L, extra.TokenAgeMs);

        var notTesting = PlayIntegrityVerdict.Summarise(Payload(hash, now), Package, hash, received);
        Assert.False(notTesting.IsTestingResponse);
        Assert.Equal("device_basic_only", PlayIntegrityVerdict.Summarise(
            Payload(hash, now, labels: ["MEETS_BASIC_INTEGRITY"], testing: true), Package, hash, received).Outcome);
    }

    // ---------- PI-05, PI-26 ----------

    [Fact]
    public void PI_05_PI_26_each_combination_of_mode_and_vm_values_gives_the_stated_effective_state()
    {
        var key = FakeKey.Value;
        PlayIntegrityServiceStatus Status(string? json, string? project) => ServiceConfig(new Dictionary<string, string?>
        {
            [PlayIntegrityServiceConfig.KeySetting] = json,
            [PlayIntegrityServiceConfig.ProjectSetting] = project,
        }).Status;
        PlayIntegrityEffectiveState Effective(string mode, string? json, string? project) =>
            PlayIntegrityServiceConfig.Effective(mode, Status(json, project).Configured);

        foreach (var json in new[] { null, key, "{not json" })
            foreach (var project in new[] { null, ProjectNumber })
                Assert.Equal(PlayIntegrityEffectiveState.Off, Effective("off", json, project));

        Assert.Equal(PlayIntegrityEffectiveState.Logging, Effective("log", key, ProjectNumber));
        Assert.Equal(PlayIntegrityEffectiveState.Logging, Effective("log", key, "1"));
        Assert.Equal(PlayIntegrityEffectiveState.Logging, Effective("log", key, new string('9', 18)));
        Assert.Equal(PlayIntegrityEffectiveState.Logging, Effective("log", key, " 123456789012 "));
        Assert.Equal(PlayIntegrityEffectiveState.NotConfigured, Effective("log", key, new string('9', 19)));
        Assert.Equal(PlayIntegrityEffectiveState.NotConfigured, Effective("log", key, "0123"));
        Assert.Equal(PlayIntegrityEffectiveState.NotConfigured, Effective("log", key, "0"));
        Assert.Equal(PlayIntegrityEffectiveState.NotConfigured, Effective("log", key, "12a4"));
        Assert.Equal(PlayIntegrityEffectiveState.NotConfigured, Effective("log", key, null));
        Assert.Equal(PlayIntegrityEffectiveState.NotConfigured, Effective("log", null, ProjectNumber));
        Assert.Equal(PlayIntegrityEffectiveState.NotConfigured, Effective("log", null, null));

        // PI-26: missing secret, invalid JSON and a valid fake key.
        Assert.Equal(["Service account key", "Cloud project number"], Status(null, null).Missing);
        var missingKey = Status(null, ProjectNumber);
        Assert.False(missingKey.KeySet);
        Assert.Equal(["Service account key"], missingKey.Missing);
        var unreadable = Status("{not json", ProjectNumber);
        Assert.True(unreadable.KeySet);
        Assert.False(unreadable.KeyReadable);
        Assert.Equal(["Key unreadable"], unreadable.Missing);
        Assert.False(Status("{\"type\":\"service_account\",\"client_email\":\"a@b.example\"}", ProjectNumber).KeyReadable);
        var valid = Status(key, ProjectNumber);
        Assert.True(valid.Configured);
        Assert.Equal(ServiceAccountName, valid.ServiceAccountName);
        Assert.Equal(ProjectNumber, valid.CloudProjectNumber);
        Assert.Empty(valid.Missing);
        Assert.Equal(["Cloud project number"], Status(key, "abc").Missing);
    }

    [Fact]
    public async Task PI_05_settings_are_versioned_with_defaults_and_a_change_applies_within_five_minutes()
    {
        await using var fixture = await Fixture.CreateAsync();
        var cache = new PlayIntegritySettingsCache(fixture.Clock);
        Assert.True(cache.CaptureEnabled);
        Assert.Null(cache.Current);
        await using (var db = fixture.Db())
        {
            var first = await cache.GetAsync(db, default);
            Assert.Equal((1, "log", 100, 8_000, 800, 2_000),
                (first.Version, first.Mode, first.PerAccountDailyDecodes, first.ServiceDailyDecodes, first.AiWaitMs, first.VoucherWaitMs));
        }

        // Another session saves version 2 (mode off); this cache picks it up after its TTL, well within 5 minutes.
        await using (var db = fixture.Db())
        {
            Assert.False(await HostedAiConfigEditor.SavePlayIntegritySettingsAsync(db, 5, new PlayIntegritySettingsVersion
            {
                Version = 6, Mode = "off", AiWaitMs = 800, VoucherWaitMs = 2_000, PerAccountDailyDecodes = 1,
                ServiceDailyDecodes = 1, EffectiveAt = db.Now(), Operator = "op@example.com", Reason = "Stale form",
            }, default));
            Assert.True(await HostedAiConfigEditor.SavePlayIntegritySettingsAsync(db, 1, new PlayIntegritySettingsVersion
            {
                Version = 2, Mode = "off", AiWaitMs = 800, VoucherWaitMs = 2_000, PerAccountDailyDecodes = 1,
                ServiceDailyDecodes = 1, EffectiveAt = db.Now(), Operator = "op@example.com", Reason = "Pause logging",
            }, default));
            Assert.Equal(1, await db.Audit.CountAsync(a => a.Action == "play_integrity_settings_version_created"));
        }
        await using (var db = fixture.Db())
        {
            Assert.Equal("log", (await cache.GetAsync(db, default)).Mode);
            fixture.Clock.Advance(TimeSpan.FromMinutes(5));
            var later = await cache.GetAsync(db, default);
            Assert.Equal((2, "off"), (later.Version, later.Mode));
            Assert.False(cache.CaptureEnabled);
            Assert.Equal(2, await db.PlayIntegritySettingsVersions.CountAsync());
        }
    }

    // ---------- PI-20, PI-22 (queue and capture) ----------

    [Fact]
    public async Task PI_20_capture_queues_without_waiting_and_mode_off_ignores_the_headers()
    {
        await using var fixture = await Fixture.CreateAsync();
        var queue = new PlayIntegrityQueue();
        var collector = new PlayIntegrityCollector(queue, fixture.Settings, fixture.Clock);
        var headers = new HeaderDictionary { [PlayIntegrityCapture.TokenHeader] = "secret-token-value" };

        var pending = collector.Begin(headers, fixture.UserId, IntegrityAction.VoucherRedeem);
        Assert.NotNull(pending);
        pending.Submit("3f2b8c1e-5d4a-4e7b-9c0d-1a2b3c4d5e6f");
        pending.Submit("ignored-second-submit");
        Assert.True(queue.Reader.TryRead(out var item));
        Assert.NotNull(item);
        Assert.False(queue.Reader.TryRead(out _));
        Assert.Equal(IntegrityAction.VoucherRedeem, item.Action);
        Assert.Equal("3f2b8c1e-5d4a-4e7b-9c0d-1a2b3c4d5e6f", item.RequestIdCandidate);
        Assert.Equal(Start, item.ReceivedAt);
        Assert.DoesNotContain("secret-token-value", item.ToString(), StringComparison.Ordinal);

        await fixture.SaveSettingsAsync(mode: "off");
        await using (var db = fixture.Db())
            await fixture.Settings.GetAsync(db, default);
        Assert.Null(collector.Begin(headers, fixture.UserId, IntegrityAction.AiRequest));
        collector.Capture(headers, fixture.UserId, IntegrityAction.AiRequest, Guid.NewGuid().ToString());
        Assert.False(queue.Reader.TryRead(out _));

        // An item queued before the switch is not stored once the worker sees the mode off.
        Assert.Null(await fixture.HandleAsync(fixture.Item(Token(), Guid.NewGuid().ToString())));
        Assert.Empty(await fixture.ChecksAsync());
    }

    [Fact]
    public void PI_22_a_full_queue_drops_the_item_and_counts_it()
    {
        var queue = new PlayIntegrityQueue();
        var item = new PlayIntegrityCaptureItem(Guid.NewGuid(), IntegrityAction.AiRequest,
            IntegrityHeaderResult.Absent.Instance, null, Start);
        for (var i = 0; i < PlayIntegrityQueue.Capacity; i++)
            Assert.True(queue.TryEnqueue(item));
        Assert.Equal(0, queue.Dropped);
        Assert.False(queue.TryEnqueue(item));
        Assert.False(queue.TryEnqueue(item));
        Assert.Equal(2, queue.Dropped);
    }

    // ---------- PI-22 (worker steps), PI-24 ----------

    [Fact]
    public async Task PI_22_one_case_per_step_with_a_fake_decoder()
    {
        await using var fixture = await Fixture.CreateAsync();

        // Step 1: absent, client error and malformed are stored without a decode.
        var absentId = Guid.NewGuid();
        Assert.Equal("absent", await fixture.HandleAsync(fixture.Item(IntegrityHeaderResult.Absent.Instance, absentId.ToString())));
        Assert.Equal("client_error", await fixture.HandleAsync(fixture.Item(new IntegrityHeaderResult.ClientError("NETWORK_ERROR", 640))));
        Assert.Equal("malformed", await fixture.HandleAsync(fixture.Item(new IntegrityHeaderResult.Malformed("token_too_large"))));
        // Step 2: no usable request id (checked before configuration).
        Assert.Equal("no_request_id", await fixture.HandleAsync(fixture.Item(Token(), "not-a-uuid"), configured: false));
        Assert.Equal("no_request_id", await fixture.HandleAsync(fixture.Item(Token(), null)));
        // Step 3: not configured.
        Assert.Equal("not_configured", await fixture.HandleAsync(fixture.Item(Token(), Guid.NewGuid().ToString()), configured: false));
        Assert.Empty(fixture.Decoder.Tokens);

        var rows = await fixture.ChecksAsync();
        var absent = rows.Single(r => r.Outcome == "absent");
        Assert.Equal(absentId, absent.RequestId);
        Assert.Equal("ai_request", absent.Action);
        var clientError = rows.Single(r => r.Outcome == "client_error");
        Assert.Equal("NETWORK_ERROR", clientError.ClientErrorCode);
        Assert.Equal(640, clientError.AppWaitMs);
        Assert.Equal("token_too_large", rows.Single(r => r.Outcome == "malformed").MalformedReason);

        // Step 6: a successful decode is summarised (PI-23a).
        var passId = Guid.NewGuid();
        fixture.Decoder.Handler = (_, _) => Task.FromResult(new PlayIntegrityDecodeResult(200,
            Payload(Hash("ai_request", passId), Start.ToUnixTimeMilliseconds() - 2_000)));
        Assert.Equal("pass", await fixture.HandleAsync(fixture.Item(Token("pass-token"), passId.ToString().ToUpperInvariant())));
        Assert.Equal(["pass-token"], fixture.Decoder.Tokens);
        Assert.Equal(Start, fixture.Monitor.Snapshot.LastSuccessAt);

        // A Google error other than 401/403/429 is decode_failed and does not pause.
        fixture.Decoder.Handler = (_, _) => Task.FromResult(new PlayIntegrityDecodeResult(500, null));
        Assert.Equal("decode_failed", await fixture.HandleAsync(fixture.Item(Token("failed-token"), Guid.NewGuid().ToString())));
        // No answer (the call throws) is decode_failed with status 0.
        fixture.Decoder.Handler = (_, _) => throw new HttpRequestException("unreachable");
        Assert.Equal("decode_failed", await fixture.HandleAsync(fixture.Item(Token("no-answer-token"), Guid.NewGuid().ToString())));
        Assert.False(fixture.Monitor.IsPaused(fixture.Clock.GetUtcNow()));

        // A 403 pauses decoding for 15 minutes (step 4), then decoding resumes.
        fixture.Decoder.Handler = (_, _) => Task.FromResult(new PlayIntegrityDecodeResult(403, null));
        Assert.Equal("decode_failed", await fixture.HandleAsync(fixture.Item(Token("forbidden-token"), Guid.NewGuid().ToString())));
        var calls = fixture.Decoder.Tokens.Count;
        fixture.Clock.Advance(TimeSpan.FromMinutes(14));
        Assert.Equal("decode_paused", await fixture.HandleAsync(fixture.Item(Token("paused-token"), Guid.NewGuid().ToString())));
        Assert.Equal(calls, fixture.Decoder.Tokens.Count);
        Assert.Equal(403, fixture.Monitor.Snapshot.LastErrorStatus);
        fixture.Clock.Advance(TimeSpan.FromMinutes(2));
        fixture.Decoder.Handler = (_, _) => Task.FromResult(new PlayIntegrityDecodeResult(429, null));
        Assert.Equal("decode_failed", await fixture.HandleAsync(fixture.Item(Token("after-pause-token"), Guid.NewGuid().ToString())));
        Assert.True(fixture.Monitor.IsPaused(fixture.Clock.GetUtcNow()));

        rows = await fixture.ChecksAsync();
        Assert.Equal([0, 403, 429, 500], rows.Where(r => r.Outcome == "decode_failed")
            .Select(r => r.GoogleHttpStatus ?? -1).Order().ToArray());
        Assert.All(rows.Where(r => r.Outcome == "decode_failed"), r => Assert.NotNull(r.DecodeLatencyMs));
        var pass = rows.Single(r => r.Outcome == "pass");
        Assert.Equal(passId, pass.RequestId);
        Assert.Equal("PLAY_RECOGNIZED", pass.AppRecognitionVerdict);
        Assert.Equal(42L, pass.AppVersionCode);
        Assert.Equal("MEETS_DEVICE_INTEGRITY,MEETS_BASIC_INTEGRITY", pass.DeviceRecognitionLabels);
        Assert.Equal("LEVEL_2", pass.DeviceActivityLevel);
        Assert.Equal("LICENSED", pass.AppLicensingVerdict);
        Assert.Equal(2_000L, pass.TokenAgeMs);
        Assert.Equal(120, pass.AppWaitMs);
        Assert.False(pass.IsTestingResponse);
        Assert.NotNull(pass.DecodeLatencyMs);
        Assert.Null(pass.GoogleHttpStatus);
    }

    [Fact]
    public async Task PI_22_PI_23_budget_skips_count_only_google_calls_today()
    {
        await using var fixture = await Fixture.CreateAsync();
        await fixture.SaveSettingsAsync(perAccount: 1, service: 2);
        fixture.Decoder.Handler = (_, _) => Task.FromResult(new PlayIntegrityDecodeResult(500, null));

        // Records with no Google call do not count against the budget.
        Assert.Equal("absent", await fixture.HandleAsync(fixture.Item(IntegrityHeaderResult.Absent.Instance)));
        Assert.Equal("decode_failed", await fixture.HandleAsync(fixture.Item(Token("first"), Guid.NewGuid().ToString())));
        Assert.Equal("budget_account", await fixture.HandleAsync(fixture.Item(Token("second"), Guid.NewGuid().ToString())));

        Guid other;
        await using (var db = fixture.Db())
        {
            var account = new UserAccount { GoogleSub = "integrity-other", Email = "other@example.com", DisplayName = "Other" };
            db.Users.Add(account);
            await db.SaveChangesAsync();
            other = account.Id;
        }
        Assert.Equal("decode_failed", await fixture.HandleAsync(fixture.Item(Token("third"), Guid.NewGuid().ToString(), userId: other)));
        // The service limit (2) is reached; it is checked before the account limit.
        Assert.Equal("budget_global", await fixture.HandleAsync(fixture.Item(Token("fourth"), Guid.NewGuid().ToString(), userId: other)));
        Assert.Equal(["first", "third"], fixture.Decoder.Tokens);

        // A new IST day starts a new budget (midnight IST is 18:30 UTC).
        fixture.Clock.Advance(TimeSpan.FromHours(13));
        Assert.Equal("decode_failed", await fixture.HandleAsync(fixture.Item(Token("next-day"), Guid.NewGuid().ToString())));
    }

    [Fact]
    public async Task PI_24_no_column_holds_the_token_or_the_request_hash_after_a_decode()
    {
        await using var fixture = await Fixture.CreateAsync();
        const string token = "eyJ0b2tlbiI6ImZpeHR1cmUifQ.fixture-token_value=";
        var id = Guid.NewGuid();
        var hash = Hash("voucher_redeem", id);
        fixture.Decoder.Handler = (_, _) => Task.FromResult(new PlayIntegrityDecodeResult(200,
            Payload(hash, Start.ToUnixTimeMilliseconds(), extras: true)));
        Assert.Equal("pass", await fixture.HandleAsync(fixture.Item(Token(token), id.ToString(), IntegrityAction.VoucherRedeem)));

        var dump = JsonSerializer.Serialize(await fixture.ChecksAsync());
        Assert.DoesNotContain(token, dump, StringComparison.Ordinal);
        Assert.DoesNotContain(hash, dump, StringComparison.OrdinalIgnoreCase);
        Assert.DoesNotContain("fixture-digest", dump, StringComparison.Ordinal);
        Assert.DoesNotContain("NO_ISSUES", dump, StringComparison.Ordinal);
        Assert.DoesNotContain("sdkVersion", dump, StringComparison.Ordinal);
        Assert.Contains("voucher_redeem", dump, StringComparison.Ordinal);
    }

    [Fact]
    public async Task PI_24a_records_older_than_90_days_are_deleted()
    {
        await using var fixture = await Fixture.CreateAsync();
        await using (var db = fixture.Db())
        {
            foreach (var days in new[] { 91, 90.01, 89 })
                db.PlayIntegrityChecks.Add(new PlayIntegrityCheck
                {
                    UserId = fixture.UserId, Action = "ai_request", Outcome = "absent",
                    ReceivedAt = Start - TimeSpan.FromDays(days),
                });
            await db.SaveChangesAsync();
            Assert.Equal(2, await PlayIntegrityRetention.PurgeExpiredAsync(db, Start, default));
        }
        var left = Assert.Single(await fixture.ChecksAsync());
        Assert.Equal(Start - TimeSpan.FromDays(89), left.ReceivedAt);
    }

    [Fact]
    public async Task PI_25_queued_items_for_a_deleted_account_are_discarded()
    {
        await using var fixture = await Fixture.CreateAsync();
        Assert.Null(await fixture.HandleAsync(fixture.Item(Token(), Guid.NewGuid().ToString(), userId: Guid.NewGuid())));
        Assert.Null(await fixture.HandleAsync(fixture.Item(IntegrityHeaderResult.Absent.Instance, userId: Guid.NewGuid())));
        Assert.Empty(await fixture.ChecksAsync());
        Assert.Empty(fixture.Decoder.Tokens);
    }

    [Fact]
    public async Task PI_25_account_deletion_deletes_integrity_records_in_the_same_transaction()
    {
        using var issuer = new TestGoogleIssuer();
        await using var harness = await TestOrigin.CreateAsync(googleIssuer: issuer);
        using var client = harness.Factory.CreateClient();
        var idToken = issuer.MintIdToken("integrity-deleted-sub", "integrity-deleted@example.com");
        (await client.PostAsJsonAsync("/api/v1/auth/google", new { idToken })).EnsureSuccessStatusCode();
        var request = await client.PostAsJsonAsync("/api/v1/account/deletion-request", new { idToken });
        var reference = (await request.Content.ReadFromJsonAsync<JsonElement>()).GetProperty("reference").GetGuid();

        using var scope = harness.Factory.Services.CreateScope();
        var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
        var user = await db.Users.SingleAsync();
        db.PlayIntegrityChecks.Add(new PlayIntegrityCheck
        {
            UserId = user.Id, Action = "ai_request", Outcome = "pass", ReceivedAt = db.Now(),
            AppRecognitionVerdict = "PLAY_RECOGNIZED",
        });
        await db.SaveChangesAsync();
        db.ChangeTracker.Clear();

        Assert.Equal("integrity-deleted@example.com", await AccountDeletionEndpoints.Complete(db, reference, default));
        Assert.Empty(await db.PlayIntegrityChecks.AsNoTracking().ToListAsync());
        Assert.Empty(await db.Users.AsNoTracking().ToListAsync());
    }

    // ---------- PI-04, PI-06, PI-20 over HTTP ----------

    private static async Task<List<PlayIntegrityCheck>> WaitForChecksAsync(TestOrigin origin, int count)
    {
        for (var attempt = 0; attempt < 300; attempt++)
        {
            using (var scope = origin.Factory.Services.CreateScope())
            {
                var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
                var rows = await db.PlayIntegrityChecks.AsNoTracking().ToListAsync();
                if (rows.Count >= count)
                    return rows;
            }
            await Task.Delay(50);
        }
        Assert.Fail($"Expected {count} integrity checks to be stored.");
        return [];
    }

    private static HttpRequestMessage ProxyPost(string bearer, Guid requestId, (string Name, string Value)? integrity)
    {
        var message = new HttpRequestMessage(HttpMethod.Post, "/api/ai/v1/messages")
        {
            Content = new StringContent(
                """{"model":"claude-haiku-5-5","max_tokens":256,"stream":false,"messages":[{"role":"user","content":"2 idlis"}]}""",
                Encoding.UTF8, "application/json"),
        };
        message.Headers.Authorization = new AuthenticationHeaderValue("Bearer", bearer);
        message.Headers.TryAddWithoutValidation(HostedAiProxyEndpoints.RequestIdHeader, requestId.ToString("D"));
        message.Headers.TryAddWithoutValidation(HostedAiProxyEndpoints.PurposeHeader, "chat");
        if (integrity is { } header)
        {
            message.Headers.TryAddWithoutValidation(header.Name, header.Value);
            message.Headers.TryAddWithoutValidation(PlayIntegrityCapture.WaitHeader, "250");
        }
        return message;
    }

    [Fact]
    public async Task PI_04_PI_20_an_ai_request_gives_the_same_answer_and_charge_with_any_integrity_header()
    {
        using var issuer = new TestGoogleIssuer();
        var transport = new FakeHostedTransport();
        var decoder = new FakeDecoder();
        var logs = new CapturingLoggerProvider();
        var hashes = new ConcurrentDictionary<string, string>(StringComparer.Ordinal);
        decoder.Handler = (value, _) => Task.FromResult(hashes.TryGetValue(value, out var hash)
            ? new PlayIntegrityDecodeResult(200, Payload(hash, DateTimeOffset.UtcNow.ToUnixTimeMilliseconds()))
            : new PlayIntegrityDecodeResult(500, null));
        var config = ConfiguredIntegrity();
        config["HostedAi:KeyEncryptionKey"] = EncryptionKey;
        config["RateLimits:AiPerMinute"] = "100";
        await using var origin = await TestOrigin.CreateAsync(extraConfig: config, googleIssuer: issuer,
            configureServices: services =>
            {
                services.AddLogging(b => b.AddProvider(logs).SetMinimumLevel(LogLevel.Trace));
                services.RemoveAll<IHostedAnthropicTransport>();
                services.AddSingleton<IHostedAnthropicTransport>(transport);
                services.RemoveAll<IAnthropicGateway>();
                services.AddSingleton<IAnthropicGateway, AlwaysOkAdminGateway>();
                services.RemoveAll<IPlayIntegrityDecoder>();
                services.AddSingleton<IPlayIntegrityDecoder>(decoder);
            });
        using var authClient = origin.Factory.CreateClient();
        var bearer = await origin.SignInAsync(authClient, issuer, "integrity-proxy", "integrity-proxy@example.com");
        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            await scope.ServiceProvider.GetRequiredService<HostedAiKeyStore>().SaveKeyAsync(db,
                scope.ServiceProvider.GetRequiredService<IAnthropicGateway>(), "op@example.com",
                "hosted-upstream-credential-integrity", "Seed key", default);
            await scope.ServiceProvider.GetRequiredService<CreditsLedger>().GrantCreditsAsync(
                db, (await db.Users.SingleAsync()).Id, 10_000_000, 30, "voucher", "v-integrity", null, null, "grant", default);
        }

        const string upstream = """{"id":"msg_pi","type":"message","model":"claude-haiku-5-5","stop_reason":"end_turn","content":[{"type":"text","text":"ok"}],"usage":{"input_tokens":100,"output_tokens":20}}""";
        transport.Handler = (_, _) => Task.FromResult(new HostedUpstreamResponse
        {
            StatusCode = HttpStatusCode.OK,
            ContentType = "application/json",
            AnthropicRequestId = "req_pi",
            BodyStream = new MemoryStream(Encoding.UTF8.GetBytes(upstream)),
        });

        const string token = "integrity.fixture-TOKEN_value=+/";
        var tokenId = Guid.NewGuid();
        hashes[token] = Hash("ai_request", tokenId);
        var variants = new (Guid Id, (string, string)? Header)[]
        {
            (tokenId, (PlayIntegrityCapture.TokenHeader, token)),
            (Guid.NewGuid(), (PlayIntegrityCapture.ErrorHeader, "TIMEOUT")),
            (Guid.NewGuid(), (PlayIntegrityCapture.ErrorHeader, "not valid")),
            (Guid.NewGuid(), null),
        };
        using var client = origin.Factory.CreateClient();
        var answers = new List<(HttpStatusCode, string)>();
        foreach (var (id, header) in variants)
        {
            using var response = await client.SendAsync(ProxyPost(bearer, id, header));
            answers.Add((response.StatusCode, await response.Content.ReadAsStringAsync()));
        }
        Assert.All(answers, answer => Assert.Equal((HttpStatusCode.OK, upstream), answer));

        // HA-13: the forwarded request carries only body, key, version and betas; never the integrity headers.
        Assert.Equal(4, transport.Received.Count);
        Assert.All(transport.Received, forwarded =>
        {
            Assert.DoesNotContain(token, Encoding.UTF8.GetString(forwarded.Body.Span), StringComparison.Ordinal);
            Assert.DoesNotContain(forwarded.AnthropicBetas, beta => beta.Contains("Integrity", StringComparison.OrdinalIgnoreCase));
            Assert.NotEqual(token, forwarded.ApiKey);
        });

        var checks = await WaitForChecksAsync(origin, 4);
        Assert.Equal("pass", checks.Single(c => c.RequestId == tokenId).Outcome);
        Assert.Equal("client_error", checks.Single(c => c.RequestId == variants[1].Id).Outcome);
        Assert.Equal("malformed", checks.Single(c => c.RequestId == variants[2].Id).Outcome);
        Assert.Equal("absent", checks.Single(c => c.RequestId == variants[3].Id).Outcome);
        Assert.Equal(250, checks.Single(c => c.RequestId == tokenId).AppWaitMs);
        Assert.Equal([token], decoder.Tokens);

        using (var scope = origin.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var charges = await db.HostedAiRequests.AsNoTracking().Select(r => new { r.Status, r.ChargedMicro }).ToListAsync();
            Assert.Equal(4, charges.Count);
            Assert.All(charges, c => Assert.Equal(("completed", charges[0].ChargedMicro), (c.Status, c.ChargedMicro)));
        }
        Assert.All(logs.Messages, line => Assert.DoesNotContain(token, line, StringComparison.Ordinal));
        Assert.All(logs.Messages, line => Assert.DoesNotContain(hashes[token], line, StringComparison.Ordinal));
    }

    [Fact]
    public async Task PI_04_PI_20_a_voucher_redemption_gives_the_same_answer_and_binds_its_idempotency_key()
    {
        using var issuer = new TestGoogleIssuer();
        var decoder = new FakeDecoder();
        var hashes = new ConcurrentDictionary<string, string>(StringComparer.Ordinal);
        decoder.Handler = (value, _) => Task.FromResult(hashes.TryGetValue(value, out var hash)
            ? new PlayIntegrityDecodeResult(200, Payload(hash, DateTimeOffset.UtcNow.ToUnixTimeMilliseconds()))
            : new PlayIntegrityDecodeResult(500, null));
        var config = ConfiguredIntegrity();
        config["HostedAi:KeyEncryptionKey"] = EncryptionKey;
        config["HostedAi:VoucherPepper"] = PepperValue;
        config["HostedAi:TermsVersion"] = "2026-12-16";
        await using var origin = await TestOrigin.CreateAsync(extraConfig: config, googleIssuer: issuer,
            configureServices: services =>
            {
                services.RemoveAll<IPlayIntegrityDecoder>();
                services.AddSingleton<IPlayIntegrityDecoder>(decoder);
            });
        using var authClient = origin.Factory.CreateClient();
        var bearer = await origin.SignInAsync(authClient, issuer, "integrity-voucher", "integrity-voucher@example.com");
        using var client = origin.Factory.CreateClient();
        client.DefaultRequestHeaders.Authorization = new AuthenticationHeaderValue("Bearer", bearer);

        const string token = "voucher.fixture-TOKEN_value=";
        var key = Guid.NewGuid();
        hashes[token] = Hash("voucher_redeem", key);
        var bodyId = Guid.NewGuid();

        async Task<(HttpStatusCode, string)> Redeem(string? idempotencyKey, string? requestId, (string, string)? header)
        {
            using var message = new HttpRequestMessage(HttpMethod.Post, "/api/credits/vouchers/redeem")
            {
                Content = JsonContent.Create(new { code = "AHRL-0000-0000-0000", requestId }),
            };
            if (idempotencyKey is not null) message.Headers.TryAddWithoutValidation("Idempotency-Key", idempotencyKey);
            if (header is { } h) message.Headers.TryAddWithoutValidation(h.Item1, h.Item2);
            using var response = await client.SendAsync(message);
            return (response.StatusCode, await response.Content.ReadAsStringAsync());
        }

        var answers = new[]
        {
            await Redeem(key.ToString("D"), null, (PlayIntegrityCapture.TokenHeader, token)),
            await Redeem(null, bodyId.ToString("D"), (PlayIntegrityCapture.ErrorHeader, "PLAY_STORE_NOT_FOUND")),
            await Redeem(null, null, (PlayIntegrityCapture.TokenHeader, "no-request-id-token")),
            await Redeem(Guid.NewGuid().ToString("D"), null, null),
        };
        Assert.Equal(HttpStatusCode.Conflict, answers[0].Item1);
        Assert.All(answers, answer => Assert.Equal(answers[0], answer));

        var checks = await WaitForChecksAsync(origin, 4);
        Assert.All(checks, c => Assert.Equal("voucher_redeem", c.Action));
        Assert.Equal("pass", checks.Single(c => c.RequestId == key).Outcome);
        Assert.Equal("client_error", checks.Single(c => c.RequestId == bodyId).Outcome);
        Assert.Equal("no_request_id", checks.Single(c => c.RequestId is null).Outcome);
        Assert.Single(checks, c => c.Outcome == "absent");
        Assert.Equal([token], decoder.Tokens);
    }

    [Fact]
    public async Task PI_06_credits_summary_has_integrity_only_while_logging()
    {
        using var issuer = new TestGoogleIssuer();
        using var otherIssuer = new TestGoogleIssuer();
        await using var configured = await TestOrigin.CreateAsync(extraConfig: ConfiguredIntegrity(), googleIssuer: issuer);
        await using var unconfigured = await TestOrigin.CreateAsync(googleIssuer: otherIssuer);

        async Task<JsonElement> Integrity(TestOrigin origin, string sub)
        {
            using var client = origin.Factory.CreateClient();
            var bearer = await origin.SignInAsync(client, origin == configured ? issuer : otherIssuer, sub, sub + "@example.com");
            client.DefaultRequestHeaders.Authorization = new AuthenticationHeaderValue("Bearer", bearer);
            var summary = await client.GetFromJsonAsync<JsonElement>("/api/credits");
            Assert.True(summary.TryGetProperty("integrity", out var integrity));
            return integrity;
        }

        // logging
        var logging = await Integrity(configured, "summary-logging");
        Assert.Equal(JsonValueKind.Object, logging.ValueKind);
        Assert.Equal(ProjectNumber, logging.GetProperty("cloudProjectNumber").GetString());
        Assert.Equal(800, logging.GetProperty("aiWaitMs").GetInt32());
        Assert.Equal(2_000, logging.GetProperty("voucherWaitMs").GetInt32());
        // BL-60: the purchase token wait joins the summary once spec 43 is built.
        Assert.Equal(2_000, logging.GetProperty("purchaseWaitMs").GetInt32());
        Assert.Equal(4, logging.EnumerateObject().Count());

        // not_configured
        Assert.Equal(JsonValueKind.Null, (await Integrity(unconfigured, "summary-unconfigured")).ValueKind);

        // off
        using (var scope = configured.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            await PlayIntegritySettingsCache.EnsureSeededAsync(db, default);
            var current = await db.PlayIntegritySettingsVersions.MaxAsync(s => s.Version);
            Assert.True(await HostedAiConfigEditor.SavePlayIntegritySettingsAsync(db, current, new PlayIntegritySettingsVersion
            {
                Version = current + 1, Mode = "off", PerAccountDailyDecodes = 100, ServiceDailyDecodes = 8_000,
                AiWaitMs = 900, VoucherWaitMs = 2_500, EffectiveAt = db.Now(), Operator = "op@example.com", Reason = "Off",
            }, default));
            scope.ServiceProvider.GetRequiredService<PlayIntegritySettingsCache>().Invalidate();
        }
        Assert.Equal(JsonValueKind.Null, (await Integrity(configured, "summary-off")).ValueKind);
    }

    // ---------- PI-30..PI-32 (admin) ----------

    [Fact]
    public async Task PI_26_PI_30_integrity_tab_renders_each_effective_state_and_never_the_key()
    {
        using var access = new CatalogAdminTests.AccessIssuer();
        await using var unconfigured = await AdminAiReviewTests.OriginAsync(access);
        await using var unreadable = await AdminAiReviewTests.OriginAsync(access, new Dictionary<string, string?>
        {
            [PlayIntegrityServiceConfig.KeySetting] = "{\"type\":\"service_account\",\"private_key\":\"x\"",
            [PlayIntegrityServiceConfig.ProjectSetting] = ProjectNumber,
        });
        await using var configured = await AdminAiReviewTests.OriginAsync(access, ConfiguredIntegrity());

        using var anonymous = unconfigured.Factory.CreateClient();
        Assert.Equal(HttpStatusCode.Unauthorized, (await anonymous.GetAsync(IntegrityPath)).StatusCode);
        using var outsider = AdminAiReviewTests.Admin(unconfigured, access.Token("outsider@example.com"));
        Assert.Equal(HttpStatusCode.Forbidden, (await outsider.GetAsync(IntegrityPath)).StatusCode);

        using var admin = AdminAiReviewTests.Admin(unconfigured, access.Token());
        var page = await admin.GetStringAsync(IntegrityPath);
        Assert.Contains("Not configured", page);
        Assert.Contains("Missing: Service account key, Cloud project number", page);
        Assert.Contains($"Rate card</a><a href=\"{IntegrityPath}\" aria-current=\"page\">Integrity</a>", page);
        Assert.Contains("Decodes today (IST)", page);
        Assert.Contains("0 of 8,000", page);

        using var unreadableAdmin = AdminAiReviewTests.Admin(unreadable, access.Token());
        var unreadablePage = await unreadableAdmin.GetStringAsync(IntegrityPath);
        Assert.Contains("Not configured", unreadablePage);
        Assert.Contains("Key unreadable", unreadablePage);

        using var configuredAdmin = AdminAiReviewTests.Admin(configured, access.Token());
        var logging = await configuredAdmin.GetStringAsync(IntegrityPath);
        Assert.Contains("Logging", logging);
        Assert.DoesNotContain("Not configured", logging);
        Assert.Contains(ServiceAccountName, logging);
        Assert.DoesNotContain("@fixture-project", logging);
        Assert.DoesNotContain("PRIVATE", logging);
        Assert.Contains(ProjectNumber, logging);

        // The editor creates a new version with a required reason (HA-35 style).
        var form = new Dictionary<string, string>
        {
            ["version"] = "1", ["mode"] = "off", ["perAccount"] = "50", ["service"] = "4000",
            ["aiWaitMs"] = "900", ["voucherWaitMs"] = "2500", ["reason"] = "Pause integrity logging",
        };
        Assert.Equal(HttpStatusCode.BadRequest, (await AdminAiReviewTests.PostForm(configuredAdmin, IntegrityPath, new(form) { ["reason"] = "" })).StatusCode);
        Assert.Equal(HttpStatusCode.BadRequest, (await AdminAiReviewTests.PostForm(configuredAdmin, IntegrityPath, new(form) { ["aiWaitMs"] = "99" })).StatusCode);
        Assert.Equal(HttpStatusCode.BadRequest, (await AdminAiReviewTests.PostForm(configuredAdmin, IntegrityPath, new(form) { ["mode"] = "enforce" })).StatusCode);
        Assert.Equal(HttpStatusCode.Found, (await AdminAiReviewTests.PostForm(configuredAdmin, IntegrityPath, form)).StatusCode);
        Assert.Equal(HttpStatusCode.Conflict, (await AdminAiReviewTests.PostForm(configuredAdmin, IntegrityPath, form)).StatusCode);
        var off = await configuredAdmin.GetStringAsync(IntegrityPath);
        Assert.Contains("Version 2 of 2", off);
        Assert.Contains(">Off<", off);
        Assert.Contains("Pause integrity logging", off);
        Assert.Contains("Version 1 of 2", await configuredAdmin.GetStringAsync(IntegrityPath + "?version=1"));
        Assert.Equal(HttpStatusCode.NotFound, (await configuredAdmin.GetAsync(IntegrityPath + "?version=9")).StatusCode);

        using (var scope = configured.Factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var saved = await db.PlayIntegritySettingsVersions.AsNoTracking().SingleAsync(s => s.Version == 2);
            Assert.Equal(("off", 50, 4_000, 900, 2_500, AdminAiReviewTests.Operator),
                (saved.Mode, saved.PerAccountDailyDecodes, saved.ServiceDailyDecodes, saved.AiWaitMs, saved.VoucherWaitMs, saved.Operator));
            Assert.Equal(1, await db.Audit.CountAsync(a => a.Action == "play_integrity_settings_version_created"));
            Assert.False(scope.ServiceProvider.GetRequiredService<PlayIntegritySettingsCache>().CaptureEnabled);
        }

        // Every icon the page uses exists in the admin sprite.
        var sprite = await configuredAdmin.GetStringAsync("/assets/admin-icons.svg");
        foreach (Match use in Regex.Matches(off, "admin-icons\\.svg(?:\\?v=\\d+)?#([a-z0-9_]+)"))
            Assert.Contains($"id=\"{use.Groups[1].Value}\"", sprite);
    }

    [Fact]
    public async Task PI_31_user_detail_shows_30_days_of_integrity_checks_and_an_empty_state()
    {
        using var access = new CatalogAdminTests.AccessIssuer();
        await using var origin = await AdminAiReviewTests.OriginAsync(access);
        using var admin = AdminAiReviewTests.Admin(origin, access.Token());
        var now = DateTimeOffset.UtcNow;
        var latestAt = now.AddMinutes(-5);
        var user = new UserAccount { GoogleSub = "pi31-user", Email = "pi31@example.com", DisplayName = "PI31", LastSeenAt = now };
        var empty = new UserAccount { GoogleSub = "pi31-empty", Email = "pi31-empty@example.com", DisplayName = "Empty", LastSeenAt = now };
        await using (var scope = origin.Factory.Services.CreateAsyncScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            db.Users.AddRange(user, empty);
            db.PlayIntegrityChecks.AddRange(
                new PlayIntegrityCheck
                {
                    UserId = user.Id, Action = "ai_request", Outcome = "pass", ReceivedAt = latestAt,
                    AppRecognitionVerdict = "PLAY_RECOGNIZED", AppVersionCode = 4242,
                    DeviceRecognitionLabels = "MEETS_DEVICE_INTEGRITY,MEETS_BASIC_INTEGRITY",
                    DeviceActivityLevel = "LEVEL_3", AppLicensingVerdict = "LICENSED", AppWaitMs = 321,
                    IsTestingResponse = true,
                },
                new PlayIntegrityCheck { UserId = user.Id, Action = "ai_request", Outcome = "pass", ReceivedAt = now.AddDays(-2) },
                new PlayIntegrityCheck { UserId = user.Id, Action = "voucher_redeem", Outcome = "client_error", ClientErrorCode = "TIMEOUT", ReceivedAt = now.AddDays(-3) },
                new PlayIntegrityCheck { UserId = user.Id, Action = "ai_request", Outcome = "malformed", MalformedReason = "old_row_reason", ReceivedAt = now.AddDays(-31) });
            await db.SaveChangesAsync();
        }

        var html = await admin.GetStringAsync($"/admin/users/{user.Id}?tab=integrity");
        Assert.Contains("Integrity checks", html);
        Assert.Contains("<td>ai_request</td><td>pass</td><td class=\"num\">2</td>", html);
        Assert.Contains("<td>voucher_redeem</td><td>client_error</td><td class=\"num\">1</td>", html);
        Assert.DoesNotContain("<td>malformed</td>", html);
        Assert.Contains(latestAt.ToOffset(TimeSpan.FromMinutes(330)).ToString("dd MMM yyyy HH:mm 'IST'", CultureInfo.InvariantCulture), html);
        Assert.Contains("MEETS_DEVICE_INTEGRITY, MEETS_BASIC_INTEGRITY", html);
        Assert.Contains("Test response", html);
        Assert.Contains("LEVEL_3", html);
        Assert.Contains("4242", html);
        Assert.Contains("321", html);

        var emptyHtml = await admin.GetStringAsync($"/admin/users/{empty.Id}?tab=integrity");
        Assert.Contains("No integrity checks in the last 30 days.", emptyHtml);
    }

    [Fact]
    public async Task PI_32_service_overview_counts_captures_decodes_outcomes_skips_failures_and_passing_accounts()
    {
        await using var fixture = await Fixture.CreateAsync();
        Guid second;
        await using (var db = fixture.Db())
        {
            var account = new UserAccount { GoogleSub = "pi32-second", Email = "pi32@example.com", DisplayName = "Second" };
            db.Users.Add(account);
            await db.SaveChangesAsync();
            second = account.Id;
            var today = Start; // 21 Dec IST
            var yesterday = Start.AddDays(-1);
            void Add(Guid user, string outcome, DateTimeOffset at) => db.PlayIntegrityChecks.Add(new PlayIntegrityCheck
                { UserId = user, Action = "ai_request", Outcome = outcome, ReceivedAt = at });
            Add(fixture.UserId, "pass", today);
            Add(fixture.UserId, "pass", today.AddMinutes(1));
            Add(second, "pass", today.AddMinutes(2));
            Add(second, "absent", today.AddMinutes(3));
            Add(second, "budget_account", today.AddMinutes(4));
            Add(second, "budget_global", today.AddMinutes(5));
            Add(fixture.UserId, "decode_failed", today.AddMinutes(6));
            Add(fixture.UserId, "device_failed", yesterday);
            Add(fixture.UserId, "not_configured", yesterday.AddMinutes(1));
            await db.SaveChangesAsync();
        }

        await using (var db = fixture.Db())
        {
            var days = await AdminPlayIntegrityEndpoints.DailyAsync(db, Start.AddDays(-90), default);
            Assert.Equal(2, days.Count);
            var first = days[0];
            Assert.Equal(new DateOnly(2026, 12, 21), first.Day);
            Assert.Equal((7, 4, 2, 1, 2), (first.Captures, first.Decodes, first.BudgetSkips, first.DecodeFailures, first.AccountsWithPass));
            Assert.Equal([("absent", 1), ("budget_account", 1), ("budget_global", 1), ("decode_failed", 1), ("pass", 3)],
                first.Outcomes.Select(o => (o.Outcome, o.Count)).ToArray());
            var previous = days[1];
            Assert.Equal(new DateOnly(2026, 12, 20), previous.Day);
            Assert.Equal((2, 1, 0, 0, 0), (previous.Captures, previous.Decodes, previous.BudgetSkips, previous.DecodeFailures, previous.AccountsWithPass));
        }

        // The overview page renders the section (read-only).
        using var access = new CatalogAdminTests.AccessIssuer();
        await using var origin = await AdminAiReviewTests.OriginAsync(access);
        using var admin = AdminAiReviewTests.Admin(origin, access.Token());
        Assert.Contains("No integrity checks recorded.", await admin.GetStringAsync("/admin/hosted-ai/overview"));
        await using (var scope = origin.Factory.Services.CreateAsyncScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CatalogDb>();
            var account = new UserAccount { GoogleSub = "pi32-page", Email = "pi32-page@example.com", DisplayName = "Page" };
            db.Users.Add(account);
            db.PlayIntegrityChecks.Add(new PlayIntegrityCheck
                { UserId = account.Id, Action = "voucher_redeem", Outcome = "pass", ReceivedAt = DateTimeOffset.UtcNow });
            await db.SaveChangesAsync();
        }
        var overview = await admin.GetStringAsync("/admin/hosted-ai/overview");
        Assert.Contains("Integrity checks by day", overview);
        Assert.Contains("Accounts with a pass", overview);
        Assert.Contains("pass 1", overview);
    }

    // ---------- PI-24 migration ----------

    [Fact]
    public void PI_24_migration_snapshot_matches_the_model()
    {
        using var db = new CatalogDb(new DbContextOptionsBuilder<CatalogDb>()
            .UseNpgsql("Host=127.0.0.1;Database=ahaarly_model_check;Username=none").Options);
        Assert.False(db.Database.HasPendingModelChanges());
        Assert.Contains("20261221150000_PlayIntegrityChecks", db.Database.GetMigrations());
    }
}
