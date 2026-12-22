using System.Text.Json;
using System.Text.Json.Nodes;
using Ahaarly.Api.Credits;
using Microsoft.AspNetCore.Http;
using Microsoft.Extensions.Primitives;

namespace Ahaarly.Api.Tests;

/// <summary>
/// Tester's black-box acceptance tests for spec 42 (Play Integrity, log-only), written from the
/// spec and the public declarations only.
/// </summary>
public sealed class PlayIntegrityAcceptanceTests
{
    private const string TokenHeader = "Ahaarly-Integrity-Token";
    private const string ErrorHeader = "Ahaarly-Integrity-Error";
    private const string MsHeader = "Ahaarly-Integrity-Ms";
    private const string Package = "com.piyushdoorwar.ahaarly";
    private const string Hash = "d32627342b5f46628d7fb392b54f4713605229c37bce9daf5dc5916a94f1bb10";
    private static readonly DateTimeOffset ReceivedAt = new(2026, 12, 21, 10, 0, 0, TimeSpan.Zero);

    private static IHeaderDictionary Headers(params (string Name, StringValues Value)[] values)
    {
        var headers = new HeaderDictionary();
        foreach (var (name, value) in values)
            headers[name] = value;
        return headers;
    }

    // ---------- PI-21 reading the headers ----------

    private static string Reason(IntegrityHeaderResult result) => Assert.IsType<IntegrityHeaderResult.Malformed>(result).Reason;

    [Theory]
    [InlineData("250", 250)]
    [InlineData("0", 0)]
    [InlineData("1", 1)]
    [InlineData("59999", 59999)]
    [InlineData("60000", 60000)]
    [InlineData("60001", null)]
    [InlineData("-1", null)]
    [InlineData("+250", null)]
    [InlineData(" 250", null)]
    [InlineData("250 ", null)]
    [InlineData("250.0", null)]
    [InlineData("1.5", null)]
    [InlineData("1e3", null)]
    [InlineData("abc", null)]
    [InlineData("", null)]
    [InlineData("\u0662\u0665\u0660", null)]
    [InlineData("\uff12\uff15\uff10", null)]
    [InlineData("99999999999", null)]
    [InlineData("99999999999999999999999", null)]
    public void PI_21_token_branch_with_waited_ms(string ms, int? expected)
    {
        var result = PlayIntegrityCapture.Read(Headers((TokenHeader, "abc.DEF-_=+/09"), (MsHeader, ms)));
        var token = Assert.IsType<IntegrityHeaderResult.Token>(result);
        Assert.Equal("abc.DEF-_=+/09", token.Value);
        Assert.Equal(expected, token.WaitedMs);
    }

    [Theory]
    [InlineData("800", 800)]
    [InlineData("+800", null)]
    [InlineData("60001", null)]
    [InlineData("", null)]
    public void PI_21_client_error_branch_with_waited_ms(string ms, int? expected)
    {
        var error = Assert.IsType<IntegrityHeaderResult.ClientError>(
            PlayIntegrityCapture.Read(Headers((ErrorHeader, "TIMEOUT"), (MsHeader, ms))));
        Assert.Equal("TIMEOUT", error.Code);
        Assert.Equal(expected, error.WaitedMs);
    }

    [Fact]
    public void PI_21_a_repeated_ms_header_gives_null_and_never_malformed()
    {
        var token = Assert.IsType<IntegrityHeaderResult.Token>(PlayIntegrityCapture.Read(
            Headers((TokenHeader, "t"), (MsHeader, new StringValues(new[] { "250", "250" })))));
        Assert.Null(token.WaitedMs);
        var error = Assert.IsType<IntegrityHeaderResult.ClientError>(PlayIntegrityCapture.Read(
            Headers((ErrorHeader, "TIMEOUT"), (MsHeader, new StringValues(new[] { "5", "6" })))));
        Assert.Null(error.WaitedMs);
        var joined = Assert.IsType<IntegrityHeaderResult.Token>(PlayIntegrityCapture.Read(
            Headers((TokenHeader, "t"), (MsHeader, "250,250"))));
        Assert.Null(joined.WaitedMs);
    }

    [Fact]
    public void PI_21_token_without_ms_has_null_waited_ms()
    {
        var token = Assert.IsType<IntegrityHeaderResult.Token>(PlayIntegrityCapture.Read(Headers((TokenHeader, "t"))));
        Assert.Equal("t", token.Value);
        Assert.Null(token.WaitedMs);
    }

    [Fact]
    public void PI_21_token_of_every_allowed_character_is_accepted()
    {
        const string all = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_.=+/";
        var token = Assert.IsType<IntegrityHeaderResult.Token>(PlayIntegrityCapture.Read(Headers((TokenHeader, all))));
        Assert.Equal(all, token.Value);
    }

    [Fact]
    public void PI_21_token_of_16384_characters_is_accepted()
    {
        var value = new string('A', 16_383) + "=";
        var token = Assert.IsType<IntegrityHeaderResult.Token>(
            PlayIntegrityCapture.Read(Headers((TokenHeader, value), (MsHeader, "10"))));
        Assert.Equal(16_384, token.Value.Length);
        Assert.Equal(10, token.WaitedMs);
    }

    [Fact]
    public void PI_21_token_of_16385_characters_is_token_too_large()
    {
        Assert.Equal("token_too_large", Reason(PlayIntegrityCapture.Read(Headers((TokenHeader, new string('A', 16_385))))));
    }

    [Theory]
    [InlineData("abc def")]
    [InlineData(" abc")]
    [InlineData(" ")]
    [InlineData("abc%3D")]
    [InlineData("abc~")]
    [InlineData("abc;def")]
    [InlineData("abc\"")]
    [InlineData("abc\n")]
    [InlineData("abc\t")]
    [InlineData("\u00e9t\u00e9")]
    [InlineData("abc\u0661")]
    [InlineData("abc\uff21")]
    public void PI_21_token_with_other_characters_is_token_characters(string value)
    {
        Assert.Equal("token_characters", Reason(PlayIntegrityCapture.Read(Headers((TokenHeader, value)))));
    }

    [Theory]
    [InlineData("TIMEOUT")]
    [InlineData("NETWORK_ERROR")]
    [InlineData("PROVIDER_NOT_READY")]
    [InlineData("UNKNOWN")]
    [InlineData("A")]
    [InlineData("_9")]
    public void PI_21_client_error_branch(string code)
    {
        var error = Assert.IsType<IntegrityHeaderResult.ClientError>(
            PlayIntegrityCapture.Read(Headers((ErrorHeader, code), (MsHeader, "800"))));
        Assert.Equal(code, error.Code);
        Assert.Equal(800, error.WaitedMs);
    }

    [Fact]
    public void PI_21_client_error_of_64_characters_is_accepted_and_65_is_error_code()
    {
        var code64 = new string('X', 64);
        var error = Assert.IsType<IntegrityHeaderResult.ClientError>(PlayIntegrityCapture.Read(Headers((ErrorHeader, code64))));
        Assert.Equal(code64, error.Code);
        Assert.Null(error.WaitedMs);
        Assert.Equal("error_code", Reason(PlayIntegrityCapture.Read(Headers((ErrorHeader, new string('X', 65))))));
    }

    [Theory]
    [InlineData("timeout")]
    [InlineData("Network_Error")]
    [InlineData("A-B")]
    [InlineData("ERR 1")]
    [InlineData(" TIMEOUT")]
    [InlineData(" ")]
    [InlineData("TIMEOUT\n")]
    [InlineData("\u00c9RROR")]
    [InlineData("ERR\u0661")]
    public void PI_21_client_error_that_does_not_match_is_error_code(string code)
    {
        Assert.Equal("error_code", Reason(PlayIntegrityCapture.Read(Headers((ErrorHeader, code)))));
    }

    [Fact]
    public void PI_21_both_headers()
    {
        Assert.Equal("both_headers", Reason(PlayIntegrityCapture.Read(
            Headers((TokenHeader, "abc"), (ErrorHeader, "TIMEOUT"), (MsHeader, "5")))));
        Assert.Equal("both_headers", Reason(PlayIntegrityCapture.Read(
            Headers((TokenHeader, "abc"), (ErrorHeader, "TIMEOUT")))));
    }

    [Fact]
    public void PI_21_repeated_header_for_two_values()
    {
        Assert.Equal("repeated_header", Reason(PlayIntegrityCapture.Read(
            Headers((TokenHeader, new StringValues(new[] { "abc", "def" }))))));
        Assert.Equal("repeated_header", Reason(PlayIntegrityCapture.Read(
            Headers((TokenHeader, new StringValues(new[] { "abc", "abc" }))))));
        Assert.Equal("repeated_header", Reason(PlayIntegrityCapture.Read(
            Headers((ErrorHeader, new StringValues(new[] { "TIMEOUT", "TIMEOUT" }))))));
    }

    [Theory]
    [InlineData("abc,def")]
    [InlineData("abc, def")]
    public void PI_21_a_comma_joined_token_is_repeated_header(string value)
    {
        Assert.Equal("repeated_header", Reason(PlayIntegrityCapture.Read(Headers((TokenHeader, value)))));
    }

    [Theory]
    [InlineData("TIMEOUT,TIMEOUT")]
    [InlineData("TIMEOUT, NETWORK_ERROR")]
    public void PI_21_a_comma_joined_error_is_repeated_header(string value)
    {
        Assert.Equal("repeated_header", Reason(PlayIntegrityCapture.Read(Headers((ErrorHeader, value)))));
    }

    [Fact]
    public void PI_21_empty_value()
    {
        Assert.Equal("empty_value", Reason(PlayIntegrityCapture.Read(Headers((TokenHeader, "")))));
        Assert.Equal("empty_value", Reason(PlayIntegrityCapture.Read(Headers((ErrorHeader, "")))));
        Assert.Equal("empty_value", Reason(PlayIntegrityCapture.Read(Headers((TokenHeader, ""), (MsHeader, "250")))));
    }

    [Fact]
    public void PI_21_reason_order_both_headers_first()
    {
        // both_headers wins over a repeated, empty, over-size, bad-character or bad-code value.
        Assert.Equal("both_headers", Reason(PlayIntegrityCapture.Read(
            Headers((TokenHeader, new StringValues(new[] { "abc", "def" })), (ErrorHeader, "TIMEOUT")))));
        Assert.Equal("both_headers", Reason(PlayIntegrityCapture.Read(
            Headers((TokenHeader, "abc"), (ErrorHeader, "TIMEOUT,TIMEOUT")))));
        Assert.Equal("both_headers", Reason(PlayIntegrityCapture.Read(
            Headers((TokenHeader, ""), (ErrorHeader, "TIMEOUT")))));
        Assert.Equal("both_headers", Reason(PlayIntegrityCapture.Read(
            Headers((TokenHeader, "abc"), (ErrorHeader, "")))));
        Assert.Equal("both_headers", Reason(PlayIntegrityCapture.Read(
            Headers((TokenHeader, new string('A', 16_385)), (ErrorHeader, "TIMEOUT")))));
        Assert.Equal("both_headers", Reason(PlayIntegrityCapture.Read(
            Headers((TokenHeader, "a b"), (ErrorHeader, "bad code")))));
    }

    [Fact]
    public void PI_21_reason_order_repeated_header_before_empty_size_and_characters()
    {
        Assert.Equal("repeated_header", Reason(PlayIntegrityCapture.Read(
            Headers((TokenHeader, new StringValues(new[] { "", "" }))))));
        Assert.Equal("repeated_header", Reason(PlayIntegrityCapture.Read(
            Headers((TokenHeader, new StringValues(new[] { "abc", "" }))))));
        Assert.Equal("repeated_header", Reason(PlayIntegrityCapture.Read(
            Headers((TokenHeader, new StringValues(new[] { new string('A', 16_385), "a b" }))))));
        Assert.Equal("repeated_header", Reason(PlayIntegrityCapture.Read(
            Headers((TokenHeader, new string('A', 16_385) + ",abc")))));
        Assert.Equal("repeated_header", Reason(PlayIntegrityCapture.Read(
            Headers((ErrorHeader, new StringValues(new[] { "bad code", "" }))))));
        Assert.Equal("repeated_header", Reason(PlayIntegrityCapture.Read(
            Headers((ErrorHeader, "bad,code")))));
    }

    [Fact]
    public void PI_21_reason_order_token_too_large_before_token_characters()
    {
        Assert.Equal("token_too_large", Reason(PlayIntegrityCapture.Read(
            Headers((TokenHeader, new string(' ', 16_385))))));
        Assert.Equal("token_too_large", Reason(PlayIntegrityCapture.Read(
            Headers((TokenHeader, new string('A', 16_384) + "~")))));
    }

    [Fact]
    public void PI_21_a_bad_ms_header_never_makes_the_read_malformed()
    {
        Assert.Equal("token_characters", Reason(PlayIntegrityCapture.Read(Headers((TokenHeader, "a b"), (MsHeader, "-1")))));
        Assert.IsType<IntegrityHeaderResult.Absent>(PlayIntegrityCapture.Read(Headers((MsHeader, "not a number"))));
        Assert.IsType<IntegrityHeaderResult.Absent>(PlayIntegrityCapture.Read(
            Headers((MsHeader, new StringValues(new[] { "1", "2" })))));
    }

    [Fact]
    public void PI_21_neither_header_is_absent()
    {
        Assert.IsType<IntegrityHeaderResult.Absent>(PlayIntegrityCapture.Read(new HeaderDictionary()));
        Assert.IsType<IntegrityHeaderResult.Absent>(PlayIntegrityCapture.Read(Headers((MsHeader, "250"))));
        Assert.IsType<IntegrityHeaderResult.Absent>(PlayIntegrityCapture.Read(
            Headers(("Ahaarly-Request-Id", "3f2b8c1e-5d4a-4e7b-9c0d-1a2b3c4d5e6f"), ("Authorization", "Bearer x"))));
    }

    [Fact]
    public void PI_21_header_names_are_case_insensitive()
    {
        var token = Assert.IsType<IntegrityHeaderResult.Token>(PlayIntegrityCapture.Read(
            Headers(("ahaarly-integrity-token", "abc"), ("AHAARLY-INTEGRITY-MS", "12"))));
        Assert.Equal("abc", token.Value);
        Assert.Equal(12, token.WaitedMs);
    }

    [Fact]
    public void PI_20_token_result_does_not_print_its_value()
    {
        var token = Assert.IsType<IntegrityHeaderResult.Token>(
            PlayIntegrityCapture.Read(Headers((TokenHeader, "secretTokenValue123"))));
        Assert.DoesNotContain("secretTokenValue123", token.ToString(), StringComparison.Ordinal);
    }

    // ---------- PI-12 request hash (same vectors as the app) ----------

    [Theory]
    [InlineData("ai_request", "3f2b8c1e-5d4a-4e7b-9c0d-1a2b3c4d5e6f", "d32627342b5f46628d7fb392b54f4713605229c37bce9daf5dc5916a94f1bb10")]
    [InlineData("ai_request", "3F2B8C1E-5D4A-4E7B-9C0D-1A2B3C4D5E6F", "d32627342b5f46628d7fb392b54f4713605229c37bce9daf5dc5916a94f1bb10")]
    [InlineData("voucher_redeem", "3f2b8c1e-5d4a-4e7b-9c0d-1a2b3c4d5e6f", "84899424662fb0a6e515dd200308472578e47a82a3863cbb97d060799699fcf1")]
    [InlineData("ai_request", "00000000-0000-4000-8000-000000000001", "fc8e732bc9c09f7634e0be29d522ee9ec197b9e4c1238c3319c3a15cecebe1c2")]
    public void PI_12_spec_vectors(string action, string requestId, string expected)
    {
        Assert.Equal(expected, PlayIntegrityRequestHash.Compute(action, requestId));
    }

    [Theory]
    [InlineData("not-a-uuid")]
    [InlineData("")]
    [InlineData(null)]
    [InlineData("3f2b8c1e-5d4a-4e7b-9c0d-1a2b3c4d5e6")]
    [InlineData("zf2b8c1e-5d4a-4e7b-9c0d-1a2b3c4d5e6f")]
    [InlineData("3f2b8c1e-5d4a-4e7b-9c0d-1a2b3c4d5e6f0")]
    [InlineData("{3f2b8c1e-5d4a-4e7b-9c0d-1a2b3c4d5e6f}")]
    [InlineData("(3f2b8c1e-5d4a-4e7b-9c0d-1a2b3c4d5e6f)")]
    [InlineData("3f2b8c1e5d4a4e7b9c0d1a2b3c4d5e6f")]
    [InlineData("urn:uuid:3f2b8c1e-5d4a-4e7b-9c0d-1a2b3c4d5e6f")]
    [InlineData(" 3f2b8c1e-5d4a-4e7b-9c0d-1a2b3c4d5e6f")]
    [InlineData("3f2b8c1e-5d4a-4e7b-9c0d-1a2b3c4d5e6f ")]
    [InlineData("3f2b8c1e-5d4a-4e7b-9c0d-1a2b3c4d5e6f\n")]
    [InlineData("3f2b8c1e-5d4a4e7b-9c0d-1a2b3c4d5e6f")]
    [InlineData("{0x3f2b8c1e,0x5d4a,0x4e7b,{0x9c,0x0d,0x1a,0x2b,0x3c,0x4d,0x5e,0x6f}}")]
    public void PI_12_not_a_uuid_gives_null(string? requestId)
    {
        Assert.Null(PlayIntegrityRequestHash.Compute("ai_request", requestId));
        Assert.Null(PlayIntegrityRequestHash.Compute("voucher_redeem", requestId));
    }

    [Theory]
    [InlineData("3f2b8c1e-5d4a-0e7b-0c0d-1a2b3c4d5e6f")]
    [InlineData("00000000-0000-0000-0000-000000000000")]
    [InlineData("FFFFFFFF-FFFF-FFFF-FFFF-FFFFFFFFFFFF")]
    public void PI_12_version_and_variant_digits_are_not_checked(string requestId)
    {
        var expected = Convert.ToHexStringLower(System.Security.Cryptography.SHA256.HashData(
            System.Text.Encoding.UTF8.GetBytes("ahaarly-integrity-v1|ai_request|" + requestId.ToLowerInvariant())));
        Assert.Equal(expected, PlayIntegrityRequestHash.Compute("ai_request", requestId));
    }

    // ---------- PI-23 decode budget ----------

    [Theory]
    [InlineData(0, 0, 100, 8000, "Decode")]
    [InlineData(99, 7999, 100, 8000, "Decode")]
    [InlineData(100, 7999, 100, 8000, "SkipAccount")]
    [InlineData(101, 0, 100, 8000, "SkipAccount")]
    [InlineData(99, 8000, 100, 8000, "SkipService")]
    [InlineData(0, 8001, 100, 8000, "SkipService")]
    [InlineData(100, 8000, 100, 8000, "SkipService")]
    [InlineData(0, 0, 0, 8000, "SkipAccount")]
    [InlineData(0, 0, 100, 0, "SkipService")]
    [InlineData(0, 0, 0, 0, "SkipService")]
    public void PI_23_budget_limits_and_service_checked_before_account(
        int accountToday, int serviceToday, int accountLimit, int serviceLimit, string expected)
    {
        Assert.Equal(expected, PlayIntegrityBudget.Decide(accountToday, serviceToday, accountLimit, serviceLimit).ToString());
    }

    // ---------- PI-23a verdict summary ----------

    private static long Millis(DateTimeOffset at) => at.ToUnixTimeMilliseconds();

    /// <summary>A passing payload in Google's JSON shape (int64 fields as strings).</summary>
    private static JsonObject Passing(long? timestampMillis = null) => new()
    {
        ["requestDetails"] = new JsonObject
        {
            ["requestPackageName"] = Package,
            ["requestHash"] = Hash,
            ["timestampMillis"] = (timestampMillis ?? Millis(ReceivedAt) - 1_500).ToString(System.Globalization.CultureInfo.InvariantCulture),
        },
        ["appIntegrity"] = new JsonObject
        {
            ["appRecognitionVerdict"] = "PLAY_RECOGNIZED",
            ["packageName"] = Package,
            ["certificateSha256Digest"] = new JsonArray("6a6a1474b5cbbb2b1aa57e0bc3"),
            ["versionCode"] = "42",
        },
        ["deviceIntegrity"] = new JsonObject
        {
            ["deviceRecognitionVerdict"] = new JsonArray("MEETS_DEVICE_INTEGRITY", "MEETS_BASIC_INTEGRITY"),
            ["recentDeviceActivity"] = new JsonObject { ["deviceActivityLevel"] = "LEVEL_1" },
        },
        ["accountDetails"] = new JsonObject { ["appLicensingVerdict"] = "LICENSED" },
    };

    private static PlayIntegrityVerdictSummary Summarise(JsonObject payload, DateTimeOffset? receivedAt = null)
    {
        using var document = JsonDocument.Parse(payload.ToJsonString());
        return PlayIntegrityVerdict.Summarise(document.RootElement.Clone(), Package, Hash, receivedAt ?? ReceivedAt);
    }

    private static string Outcome(JsonObject payload, DateTimeOffset? receivedAt = null) => Summarise(payload, receivedAt).Outcome;

    private static JsonObject Part(JsonObject payload, string name) => (JsonObject)payload[name]!;

    [Fact]
    public void PI_23a_pass_and_the_stored_fields()
    {
        var summary = Summarise(Passing());
        Assert.Equal("pass", summary.Outcome);
        Assert.Equal("PLAY_RECOGNIZED", summary.AppRecognitionVerdict);
        Assert.Equal(42L, summary.AppVersionCode);
        Assert.Equal(new[] { "MEETS_DEVICE_INTEGRITY", "MEETS_BASIC_INTEGRITY" }, summary.DeviceLabels);
        Assert.Equal("LEVEL_1", summary.DeviceActivityLevel);
        Assert.Equal("LICENSED", summary.AppLicensingVerdict);
        Assert.Equal(1_500L, summary.TokenAgeMs);
        Assert.False(summary.IsTestingResponse);
    }

    [Fact]
    public void PI_23a_request_mismatch_on_package()
    {
        var payload = Passing();
        Part(payload, "requestDetails")["requestPackageName"] = "com.example.fake";
        Assert.Equal("request_mismatch", Outcome(payload));
    }

    [Fact]
    public void PI_23a_request_mismatch_on_hash_is_case_sensitive()
    {
        var other = Passing();
        Part(other, "requestDetails")["requestHash"] = "84899424662fb0a6e515dd200308472578e47a82a3863cbb97d060799699fcf1";
        Assert.Equal("request_mismatch", Outcome(other));
        var upper = Passing();
        Part(upper, "requestDetails")["requestHash"] = Hash.ToUpperInvariant();
        Assert.Equal("request_mismatch", Outcome(upper));
    }

    [Fact]
    public void PI_23a_request_mismatch_when_package_hash_or_details_are_missing()
    {
        var noHash = Passing();
        Part(noHash, "requestDetails").Remove("requestHash");
        Assert.Equal("request_mismatch", Outcome(noHash));
        var noPackage = Passing();
        Part(noPackage, "requestDetails").Remove("requestPackageName");
        Assert.Equal("request_mismatch", Outcome(noPackage));
        var noDetails = Passing();
        noDetails.Remove("requestDetails");
        Assert.Equal("request_mismatch", Outcome(noDetails));
    }

    [Fact]
    public void PI_23a_stale_window_edges_at_exactly_120_and_60_seconds()
    {
        Assert.Equal("pass", Outcome(Passing(Millis(ReceivedAt) - 120_000)));
        Assert.Equal("stale", Outcome(Passing(Millis(ReceivedAt) - 120_001)));
        Assert.Equal("pass", Outcome(Passing(Millis(ReceivedAt) + 60_000)));
        Assert.Equal("stale", Outcome(Passing(Millis(ReceivedAt) + 60_001)));
        Assert.Equal("pass", Outcome(Passing(Millis(ReceivedAt))));
    }

    [Fact]
    public void PI_23a_token_age_is_received_at_minus_timestamp()
    {
        Assert.Equal(120_000L, Summarise(Passing(Millis(ReceivedAt) - 120_000)).TokenAgeMs);
        Assert.Equal(-60_000L, Summarise(Passing(Millis(ReceivedAt) + 60_000)).TokenAgeMs);
    }

    [Fact]
    public void PI_23a_stale_when_timestamp_is_missing()
    {
        var payload = Passing();
        Part(payload, "requestDetails").Remove("timestampMillis");
        Assert.Equal("stale", Outcome(payload));
    }

    [Fact]
    public void PI_23a_unevaluated_when_recognition_is_unevaluated_or_missing()
    {
        var unevaluated = Passing();
        Part(unevaluated, "appIntegrity")["appRecognitionVerdict"] = "UNEVALUATED";
        Assert.Equal("unevaluated", Outcome(unevaluated));
        var missing = Passing();
        Part(missing, "appIntegrity").Remove("appRecognitionVerdict");
        Assert.Equal("unevaluated", Outcome(missing));
        var noApp = Passing();
        noApp.Remove("appIntegrity");
        Assert.Equal("unevaluated", Outcome(noApp));
    }

    [Theory]
    [InlineData("UNRECOGNIZED_VERSION")]
    [InlineData("SOME_FUTURE_VERDICT")]
    [InlineData("play_recognized")]
    public void PI_23a_app_unrecognized_for_any_verdict_but_play_recognized(string verdict)
    {
        var payload = Passing();
        Part(payload, "appIntegrity")["appRecognitionVerdict"] = verdict;
        Assert.Equal("app_unrecognized", Outcome(payload));
    }

    [Fact]
    public void PI_23a_app_unrecognized_when_app_package_differs_or_is_missing()
    {
        var other = Passing();
        Part(other, "appIntegrity")["packageName"] = "com.example.repackaged";
        Assert.Equal("app_unrecognized", Outcome(other));
        var missing = Passing();
        Part(missing, "appIntegrity").Remove("packageName");
        Assert.Equal("app_unrecognized", Outcome(missing));
    }

    [Fact]
    public void PI_23a_device_failed_when_neither_device_nor_basic_integrity()
    {
        var empty = Passing();
        Part(empty, "deviceIntegrity")["deviceRecognitionVerdict"] = new JsonArray();
        Assert.Equal("device_failed", Outcome(empty));
        var virtualOnly = Passing();
        Part(virtualOnly, "deviceIntegrity")["deviceRecognitionVerdict"] = new JsonArray("MEETS_VIRTUAL_INTEGRITY");
        Assert.Equal("device_failed", Outcome(virtualOnly));
        var missing = Passing();
        Part(missing, "deviceIntegrity").Remove("deviceRecognitionVerdict");
        Assert.Equal("device_failed", Outcome(missing));
        var noDevice = Passing();
        noDevice.Remove("deviceIntegrity");
        Assert.Equal("device_failed", Outcome(noDevice));
    }

    [Fact]
    public void PI_23a_device_basic_only()
    {
        var payload = Passing();
        Part(payload, "deviceIntegrity")["deviceRecognitionVerdict"] = new JsonArray("MEETS_BASIC_INTEGRITY");
        Assert.Equal("device_basic_only", Outcome(payload));
    }

    [Fact]
    public void PI_23a_device_integrity_alone_or_with_strong_passes()
    {
        var deviceOnly = Passing();
        Part(deviceOnly, "deviceIntegrity")["deviceRecognitionVerdict"] = new JsonArray("MEETS_DEVICE_INTEGRITY");
        Assert.Equal("pass", Outcome(deviceOnly));
        var strong = Passing();
        Part(strong, "deviceIntegrity")["deviceRecognitionVerdict"] =
            new JsonArray("MEETS_BASIC_INTEGRITY", "MEETS_DEVICE_INTEGRITY", "MEETS_STRONG_INTEGRITY");
        Assert.Equal("pass", Outcome(strong));
    }

    [Theory]
    [InlineData("UNLICENSED")]
    [InlineData("UNEVALUATED")]
    [InlineData("SOME_FUTURE_VERDICT")]
    public void PI_23a_unlicensed_for_any_licensing_verdict_but_licensed(string verdict)
    {
        var payload = Passing();
        Part(payload, "accountDetails")["appLicensingVerdict"] = verdict;
        Assert.Equal("unlicensed", Outcome(payload));
    }

    [Fact]
    public void PI_23a_unlicensed_when_account_details_are_missing()
    {
        var payload = Passing();
        payload.Remove("accountDetails");
        Assert.Equal("unlicensed", Outcome(payload));
    }

    [Fact]
    public void PI_23a_order_between_outcomes()
    {
        // Everything wrong at once: the first rule wins.
        var all = Passing(Millis(ReceivedAt) - 600_000);
        Part(all, "requestDetails")["requestHash"] = "00";
        Part(all, "appIntegrity")["appRecognitionVerdict"] = "UNEVALUATED";
        Part(all, "deviceIntegrity")["deviceRecognitionVerdict"] = new JsonArray();
        Part(all, "accountDetails")["appLicensingVerdict"] = "UNLICENSED";
        Assert.Equal("request_mismatch", Outcome(all));

        Part(all, "requestDetails")["requestHash"] = Hash;
        Assert.Equal("stale", Outcome(all));

        Part(all, "requestDetails")["timestampMillis"] = Millis(ReceivedAt).ToString(System.Globalization.CultureInfo.InvariantCulture);
        Assert.Equal("unevaluated", Outcome(all));

        Part(all, "appIntegrity")["appRecognitionVerdict"] = "UNRECOGNIZED_VERSION";
        Assert.Equal("app_unrecognized", Outcome(all));

        Part(all, "appIntegrity")["appRecognitionVerdict"] = "PLAY_RECOGNIZED";
        Assert.Equal("device_failed", Outcome(all));

        Part(all, "deviceIntegrity")["deviceRecognitionVerdict"] = new JsonArray("MEETS_BASIC_INTEGRITY");
        Assert.Equal("device_basic_only", Outcome(all));

        Part(all, "deviceIntegrity")["deviceRecognitionVerdict"] = new JsonArray("MEETS_DEVICE_INTEGRITY");
        Assert.Equal("unlicensed", Outcome(all));

        Part(all, "accountDetails")["appLicensingVerdict"] = "LICENSED";
        Assert.Equal("pass", Outcome(all));
    }

    [Fact]
    public void PI_23a_unknown_fields_are_ignored()
    {
        var payload = Passing();
        payload["environmentDetails"] = new JsonObject
        {
            ["playProtectVerdict"] = "NO_ISSUES",
            ["appAccessRiskVerdict"] = new JsonObject { ["appsDetected"] = new JsonArray("KNOWN_INSTALLED") },
        };
        payload["someFutureSection"] = new JsonObject { ["nested"] = new JsonArray(1, 2, 3) };
        Part(payload, "deviceIntegrity")["deviceAttributes"] = new JsonObject { ["sdkVersion"] = 36 };
        Part(payload, "deviceIntegrity")["deviceRecall"] = new JsonObject { ["values"] = new JsonObject { ["bitFirst"] = true } };
        Part(payload, "appIntegrity")["futureField"] = "x";
        Part(payload, "requestDetails")["futureField"] = 7;
        Part(payload, "accountDetails")["appAccessRiskVerdict"] = new JsonObject();
        Assert.Equal("pass", Outcome(payload));
    }

    [Fact]
    public void PI_23a_testing_response_is_a_flag_and_does_not_change_the_outcome()
    {
        var passing = Passing();
        passing["testingDetails"] = new JsonObject { ["isTestingResponse"] = true };
        var summary = Summarise(passing);
        Assert.Equal("pass", summary.Outcome);
        Assert.True(summary.IsTestingResponse);

        var unlicensed = Passing();
        Part(unlicensed, "accountDetails")["appLicensingVerdict"] = "UNLICENSED";
        unlicensed["testingDetails"] = new JsonObject { ["isTestingResponse"] = true };
        var flagged = Summarise(unlicensed);
        Assert.Equal("unlicensed", flagged.Outcome);
        Assert.True(flagged.IsTestingResponse);

        var notTesting = Passing();
        notTesting["testingDetails"] = new JsonObject { ["isTestingResponse"] = false };
        Assert.False(Summarise(notTesting).IsTestingResponse);
    }

    // ---------- PI-23a field types and device labels (decisions.md 2026-12-21) ----------

    [Fact]
    public void PI_23a_int64_fields_accept_a_json_integer()
    {
        var payload = Passing();
        Part(payload, "requestDetails")["timestampMillis"] = Millis(ReceivedAt) - 2_000;
        Part(payload, "appIntegrity")["versionCode"] = 42;
        var summary = Summarise(payload);
        Assert.Equal("pass", summary.Outcome);
        Assert.Equal(42L, summary.AppVersionCode);
        Assert.Equal(2_000L, summary.TokenAgeMs);
    }

    [Fact]
    public void PI_23a_int64_fields_accept_a_digit_string()
    {
        var payload = Passing(Millis(ReceivedAt) - 3_000);
        Part(payload, "appIntegrity")["versionCode"] = "9007199254740993";
        var summary = Summarise(payload);
        Assert.Equal("pass", summary.Outcome);
        Assert.Equal(9_007_199_254_740_993L, summary.AppVersionCode);
        Assert.Equal(3_000L, summary.TokenAgeMs);
    }

    public static TheoryData<string> WrongTimestampTypes => new()
    {
        "\"abc\"", "\"\"", "\"1.5\"", "\" 1766311198500\"", "\"1766311198500x\"", "true", "null", "{}", "[]",
        "[\"1766311198500\"]", "1766311198500.5",
    };

    [Theory]
    [MemberData(nameof(WrongTimestampTypes))]
    public void PI_23a_a_timestamp_of_the_wrong_type_counts_as_missing_and_is_stale(string json)
    {
        var payload = Passing();
        Part(payload, "requestDetails")["timestampMillis"] = JsonNode.Parse(json);
        var summary = Summarise(payload);
        Assert.Equal("stale", summary.Outcome);
        Assert.Null(summary.TokenAgeMs);
    }

    [Theory]
    [InlineData("\"abc\"")]
    [InlineData("\"4.2\"")]
    [InlineData("true")]
    [InlineData("{}")]
    [InlineData("[42]")]
    [InlineData("4.5")]
    public void PI_23a_a_version_code_of_the_wrong_type_counts_as_missing(string json)
    {
        var payload = Passing();
        Part(payload, "appIntegrity")["versionCode"] = JsonNode.Parse(json);
        var summary = Summarise(payload);
        Assert.Equal("pass", summary.Outcome);
        Assert.Null(summary.AppVersionCode);
    }

    [Fact]
    public void PI_23a_string_fields_of_the_wrong_type_count_as_missing()
    {
        var hashNumber = Passing();
        Part(hashNumber, "requestDetails")["requestHash"] = 12345;
        Assert.Equal("request_mismatch", Outcome(hashNumber));

        var packageArray = Passing();
        Part(packageArray, "requestDetails")["requestPackageName"] = new JsonArray(Package);
        Assert.Equal("request_mismatch", Outcome(packageArray));

        var detailsArray = Passing();
        detailsArray["requestDetails"] = new JsonArray();
        Assert.Equal("request_mismatch", Outcome(detailsArray));

        var verdictNumber = Passing();
        Part(verdictNumber, "appIntegrity")["appRecognitionVerdict"] = 1;
        Assert.Equal("unevaluated", Outcome(verdictNumber));

        var verdictArray = Passing();
        Part(verdictArray, "appIntegrity")["appRecognitionVerdict"] = new JsonArray("PLAY_RECOGNIZED");
        Assert.Equal("unevaluated", Outcome(verdictArray));

        var appPackageObject = Passing();
        Part(appPackageObject, "appIntegrity")["packageName"] = new JsonObject { ["name"] = Package };
        Assert.Equal("app_unrecognized", Outcome(appPackageObject));

        var licensingBool = Passing();
        Part(licensingBool, "accountDetails")["appLicensingVerdict"] = true;
        Assert.Equal("unlicensed", Outcome(licensingBool));

        var accountString = Passing();
        accountString["accountDetails"] = "LICENSED";
        Assert.Equal("unlicensed", Outcome(accountString));
    }

    [Fact]
    public void PI_23a_device_verdict_of_the_wrong_type_counts_as_missing()
    {
        var asString = Passing();
        Part(asString, "deviceIntegrity")["deviceRecognitionVerdict"] = "MEETS_DEVICE_INTEGRITY";
        Assert.Equal("device_failed", Outcome(asString));

        var asObject = Passing();
        Part(asObject, "deviceIntegrity")["deviceRecognitionVerdict"] = new JsonObject { ["MEETS_DEVICE_INTEGRITY"] = true };
        Assert.Equal("device_failed", Outcome(asObject));

        var deviceArray = Passing();
        deviceArray["deviceIntegrity"] = new JsonArray("MEETS_DEVICE_INTEGRITY");
        Assert.Equal("device_failed", Outcome(deviceArray));
    }

    [Fact]
    public void PI_23a_device_labels_keep_only_valid_labels()
    {
        var payload = Passing();
        Part(payload, "deviceIntegrity")["deviceRecognitionVerdict"] = new JsonArray(
            "MEETS_DEVICE_INTEGRITY", "meets_basic_integrity", "BAD LABEL", "", new string('X', 65), 7, true,
            new JsonObject(), "MEETS_BASIC_INTEGRITY", "LABEL-1", new string('Y', 64));
        var summary = Summarise(payload);
        Assert.Equal("pass", summary.Outcome);
        Assert.Equal(new[] { "MEETS_DEVICE_INTEGRITY", "MEETS_BASIC_INTEGRITY", new string('Y', 64) }, summary.DeviceLabels);
    }

    [Fact]
    public void PI_23a_device_labels_keep_at_most_the_first_8_valid_labels()
    {
        var payload = Passing();
        var labels = new JsonArray("bad label", "MEETS_DEVICE_INTEGRITY");
        for (var i = 1; i <= 9; i++)
            labels.Add(JsonValue.Create("L" + i.ToString(System.Globalization.CultureInfo.InvariantCulture)));
        Part(payload, "deviceIntegrity")["deviceRecognitionVerdict"] = labels;
        var summary = Summarise(payload);
        Assert.Equal("pass", summary.Outcome);
        Assert.Equal(new[] { "MEETS_DEVICE_INTEGRITY", "L1", "L2", "L3", "L4", "L5", "L6", "L7" }, summary.DeviceLabels);
    }

    [Fact]
    public void PI_23a_testing_flag_of_the_wrong_type_is_not_set()
    {
        var payload = Passing();
        payload["testingDetails"] = new JsonObject { ["isTestingResponse"] = "true" };
        var summary = Summarise(payload);
        Assert.Equal("pass", summary.Outcome);
        Assert.False(summary.IsTestingResponse);
    }

    [Fact]
    public void PI_24_summary_holds_no_hash_digest_or_device_attributes()
    {
        var payload = Passing();
        Part(payload, "deviceIntegrity")["deviceAttributes"] = new JsonObject { ["sdkVersion"] = 36 };
        var printed = Summarise(payload).ToString();
        Assert.DoesNotContain(Hash, printed, StringComparison.Ordinal);
        Assert.DoesNotContain("6a6a1474b5cbbb2b1aa57e0bc3", printed, StringComparison.Ordinal);
        Assert.DoesNotContain("sdkVersion", printed, StringComparison.Ordinal);
    }
}
