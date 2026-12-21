using System.Globalization;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.RegularExpressions;

namespace Ahaarly.Api.Credits;

/// <summary>PI-03: the actions that carry an integrity token.</summary>
internal enum IntegrityAction
{
    AiRequest,
    VoucherRedeem,
    /// <summary>BL-61, PI-40: bound to the purchase token, not a UUID.</summary>
    PlayPurchase,
}

internal static class IntegrityActions
{
    internal const string AiRequest = "ai_request";
    internal const string VoucherRedeem = "voucher_redeem";
    internal const string PlayPurchase = "play_purchase";

    internal static string Wire(IntegrityAction action) => action switch
    {
        IntegrityAction.AiRequest => AiRequest,
        IntegrityAction.VoucherRedeem => VoucherRedeem,
        IntegrityAction.PlayPurchase => PlayPurchase,
        _ => throw new ArgumentOutOfRangeException(nameof(action)),
    };
}

/// <summary>PI-22, PI-23a: the outcome stored with each check.</summary>
internal static class PlayIntegrityOutcomes
{
    internal const string Absent = "absent";
    internal const string ClientError = "client_error";
    internal const string Malformed = "malformed";
    internal const string NoRequestId = "no_request_id";
    internal const string NotConfigured = "not_configured";
    internal const string DecodePaused = "decode_paused";
    internal const string BudgetAccount = "budget_account";
    internal const string BudgetGlobal = "budget_global";
    internal const string DecodeFailed = "decode_failed";
    internal const string RequestMismatch = "request_mismatch";
    internal const string Stale = "stale";
    internal const string Unevaluated = "unevaluated";
    internal const string AppUnrecognized = "app_unrecognized";
    internal const string DeviceFailed = "device_failed";
    internal const string DeviceBasicOnly = "device_basic_only";
    internal const string Unlicensed = "unlicensed";
    internal const string Pass = "pass";

    /// <summary>PI-23: outcomes that came from a Google call; these count against the decode budget.</summary>
    internal static readonly string[] Decoded =
    [
        DecodeFailed, RequestMismatch, Stale, Unevaluated, AppUnrecognized,
        DeviceFailed, DeviceBasicOnly, Unlicensed, Pass,
    ];

    internal static readonly string[] BudgetSkips = [BudgetAccount, BudgetGlobal];
}

/// <summary>PI-21: the one result of reading the three integrity headers.</summary>
internal abstract record IntegrityHeaderResult
{
    /// <summary>A token to decode. <see cref="ToString"/> never prints the token.</summary>
    internal sealed record Token(string Value, int? WaitedMs) : IntegrityHeaderResult
    {
        public override string ToString() => "IntegrityToken";
    }

    internal sealed record ClientError(string Code, int? WaitedMs) : IntegrityHeaderResult;

    internal sealed record Absent : IntegrityHeaderResult
    {
        internal static readonly Absent Instance = new();
    }

    internal sealed record Malformed(string Reason) : IntegrityHeaderResult;
}

/// <summary>PI-21: reads the <c>Ahaarly-Integrity-*</c> headers without any database or network call.</summary>
internal static partial class PlayIntegrityCapture
{
    internal const string TokenHeader = "Ahaarly-Integrity-Token";
    internal const string ErrorHeader = "Ahaarly-Integrity-Error";
    internal const string WaitHeader = "Ahaarly-Integrity-Ms";
    /// <summary>PI-21 Default (PI-Q4).</summary>
    internal const int MaxTokenLength = 16_384;
    internal const int MaxWaitMs = 60_000;

    internal const string ReasonBothHeaders = "both_headers";
    internal const string ReasonRepeatedHeader = "repeated_header";
    internal const string ReasonEmptyValue = "empty_value";
    internal const string ReasonTokenTooLarge = "token_too_large";
    internal const string ReasonTokenCharacters = "token_characters";
    internal const string ReasonErrorCode = "error_code";

    [GeneratedRegex(@"\A[A-Z0-9_]{1,64}\z", RegexOptions.CultureInvariant)]
    internal static partial Regex ErrorCodePattern();

    internal static IntegrityHeaderResult Read(IHeaderDictionary headers)
    {
        var tokens = headers.TryGetValue(TokenHeader, out var tokenValues) ? tokenValues : default;
        var errors = headers.TryGetValue(ErrorHeader, out var errorValues) ? errorValues : default;
        if (tokens.Count == 0 && errors.Count == 0)
            return IntegrityHeaderResult.Absent.Instance;
        // PI-21: reasons are checked in the spec's order; both headers wins over everything else.
        if (tokens.Count > 0 && errors.Count > 0)
            return new IntegrityHeaderResult.Malformed(ReasonBothHeaders);
        // A comma-joined value is two header values folded into one line.
        if (tokens.Count > 1 || errors.Count > 1 ||
            (tokens.Count == 1 && tokens[0]?.Contains(',', StringComparison.Ordinal) == true) ||
            (errors.Count == 1 && errors[0]?.Contains(',', StringComparison.Ordinal) == true))
            return new IntegrityHeaderResult.Malformed(ReasonRepeatedHeader);

        var waited = ReadWait(headers);
        if (tokens.Count == 1)
        {
            var token = tokens[0];
            if (string.IsNullOrEmpty(token))
                return new IntegrityHeaderResult.Malformed(ReasonEmptyValue);
            if (token.Length > MaxTokenLength)
                return new IntegrityHeaderResult.Malformed(ReasonTokenTooLarge);
            foreach (var c in token)
            {
                if (!IsTokenChar(c))
                    return new IntegrityHeaderResult.Malformed(ReasonTokenCharacters);
            }
            return new IntegrityHeaderResult.Token(token, waited);
        }

        var code = errors[0];
        if (string.IsNullOrEmpty(code))
            return new IntegrityHeaderResult.Malformed(ReasonEmptyValue);
        if (!ErrorCodePattern().IsMatch(code))
            return new IntegrityHeaderResult.Malformed(ReasonErrorCode);
        return new IntegrityHeaderResult.ClientError(code, waited);
    }

    private static bool IsTokenChar(char c) =>
        char.IsAsciiLetterOrDigit(c) || c is '-' or '_' or '.' or '=' or '+' or '/';

    private static int? ReadWait(IHeaderDictionary headers)
    {
        if (!headers.TryGetValue(WaitHeader, out var values) || values.Count != 1)
            return null;
        return int.TryParse(values[0], NumberStyles.None, CultureInfo.InvariantCulture, out var ms) &&
            ms is >= 0 and <= MaxWaitMs ? ms : null;
    }
}

/// <summary>PI-12: the request hash the app binds into the token, recomputed on the server.</summary>
internal static partial class PlayIntegrityRequestHash
{
    [GeneratedRegex(@"\A[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\z", RegexOptions.CultureInvariant)]
    private static partial Regex UuidPattern();

    internal const string Prefix = "ahaarly-integrity-v1";

    /// <summary>Lowercase hex SHA-256 of <c>ahaarly-integrity-v1|action|requestId</c>, or null when
    /// <paramref name="requestId"/> is not a hyphenated UUID. Input case does not matter.</summary>
    internal static string? Compute(string action, string? requestId)
    {
        if (!TryParseRequestId(requestId, out var id))
            return null;
        var input = $"{Prefix}|{action}|{id.ToString("D", CultureInfo.InvariantCulture)}";
        return Convert.ToHexStringLower(SHA256.HashData(Encoding.UTF8.GetBytes(input)));
    }

    /// <summary>BL-61: lowercase hex SHA-256 of <c>ahaarly-integrity-v1|play_purchase|purchaseToken</c> (the token
    /// exactly as given), or null for a null or empty token.</summary>
    internal static string? ComputeForPurchase(string? purchaseToken)
    {
        if (string.IsNullOrEmpty(purchaseToken))
            return null;
        var input = $"{Prefix}|{IntegrityActions.PlayPurchase}|{purchaseToken}";
        return Convert.ToHexStringLower(SHA256.HashData(Encoding.UTF8.GetBytes(input)));
    }

    internal static bool TryParseRequestId(string? value, out Guid id)
    {
        id = Guid.Empty;
        // PI-12: exactly the 36-character hyphenated form; no surrounding spaces or line breaks,
        // which Guid parsing would otherwise trim.
        return value is not null && UuidPattern().IsMatch(value) && Guid.TryParseExact(value, "D", out id);
    }
}

internal enum PlayIntegrityBudgetDecision
{
    Decode,
    SkipAccount,
    SkipService,
}

/// <summary>PI-23: decode budget; the service limit is checked before the account limit.</summary>
internal static class PlayIntegrityBudget
{
    internal static PlayIntegrityBudgetDecision Decide(
        int accountDecodesToday, int serviceDecodesToday, int perAccountLimit, int serviceLimit)
    {
        if (serviceDecodesToday >= serviceLimit)
            return PlayIntegrityBudgetDecision.SkipService;
        if (accountDecodesToday >= perAccountLimit)
            return PlayIntegrityBudgetDecision.SkipAccount;
        return PlayIntegrityBudgetDecision.Decode;
    }
}

/// <summary>PI-23a, PI-24: the outcome and the few verdict fields that are stored.</summary>
internal sealed record PlayIntegrityVerdictSummary(
    string Outcome,
    string? AppRecognitionVerdict,
    long? AppVersionCode,
    IReadOnlyList<string> DeviceLabels,
    string? DeviceActivityLevel,
    string? AppLicensingVerdict,
    long? TokenAgeMs,
    bool IsTestingResponse);

/// <summary>PI-23a: summarises Google's decoded <c>tokenPayloadExternal</c>. Unknown fields are ignored.</summary>
internal static partial class PlayIntegrityVerdict
{
    internal static readonly TimeSpan MaxAge = TimeSpan.FromSeconds(120);
    internal static readonly TimeSpan MaxFuture = TimeSpan.FromSeconds(60);
    private const int MaxLabels = 8;

    [GeneratedRegex(@"\A[A-Z0-9_]{1,64}\z", RegexOptions.CultureInvariant)]
    private static partial Regex VerdictPattern();

    internal static PlayIntegrityVerdictSummary Summarise(
        JsonElement payload, string expectedPackage, string expectedHash, DateTimeOffset receivedAt)
    {
        var request = Child(payload, "requestDetails");
        var app = Child(payload, "appIntegrity");
        var device = Child(payload, "deviceIntegrity");
        var account = Child(payload, "accountDetails");
        var testing = Child(payload, "testingDetails");

        var requestPackage = Text(request, "requestPackageName");
        var requestHash = Text(request, "requestHash");
        var timestamp = Integer(request, "timestampMillis");
        var rawRecognition = Text(app, "appRecognitionVerdict");
        var appPackage = Text(app, "packageName");
        var versionCode = Integer(app, "versionCode");
        var labels = Labels(device);
        var activity = Safe(Text(Child(device, "recentDeviceActivity"), "deviceActivityLevel"));
        var licensing = Safe(Text(account, "appLicensingVerdict"));
        var isTesting = Child(testing, "isTestingResponse") is { ValueKind: JsonValueKind.True };
        long? tokenAge = timestamp is { } ts ? receivedAt.ToUnixTimeMilliseconds() - ts : null;

        string outcome;
        if (requestPackage is null || requestHash is null ||
            !string.Equals(requestPackage, expectedPackage, StringComparison.Ordinal) ||
            !string.Equals(requestHash, expectedHash, StringComparison.Ordinal))
            outcome = PlayIntegrityOutcomes.RequestMismatch;
        else if (tokenAge is not { } age || age > (long)MaxAge.TotalMilliseconds || -age > (long)MaxFuture.TotalMilliseconds)
            outcome = PlayIntegrityOutcomes.Stale;
        else if (rawRecognition is null or "UNEVALUATED")
            outcome = PlayIntegrityOutcomes.Unevaluated;
        else if (rawRecognition != "PLAY_RECOGNIZED" || !string.Equals(appPackage, expectedPackage, StringComparison.Ordinal))
            outcome = PlayIntegrityOutcomes.AppUnrecognized;
        else if (!labels.Contains("MEETS_DEVICE_INTEGRITY") && !labels.Contains("MEETS_BASIC_INTEGRITY"))
            outcome = PlayIntegrityOutcomes.DeviceFailed;
        else if (!labels.Contains("MEETS_DEVICE_INTEGRITY"))
            outcome = PlayIntegrityOutcomes.DeviceBasicOnly;
        else if (licensing != "LICENSED")
            outcome = PlayIntegrityOutcomes.Unlicensed;
        else
            outcome = PlayIntegrityOutcomes.Pass;

        return new PlayIntegrityVerdictSummary(outcome, Safe(rawRecognition), versionCode, labels, activity,
            licensing, tokenAge, isTesting);
    }

    private static JsonElement? Child(JsonElement? parent, string name) =>
        parent is { ValueKind: JsonValueKind.Object } p && p.TryGetProperty(name, out var value) ? value : null;

    private static string? Text(JsonElement? parent, string name) =>
        Child(parent, name) is { ValueKind: JsonValueKind.String } value ? value.GetString() : null;

    // Google's REST encoding writes int64 values as JSON strings; accept either form.
    private static long? Integer(JsonElement? parent, string name) => Child(parent, name) switch
    {
        { ValueKind: JsonValueKind.Number } n when n.TryGetInt64(out var number) => number,
        { ValueKind: JsonValueKind.String } s when long.TryParse(s.GetString(), NumberStyles.AllowLeadingSign,
            CultureInfo.InvariantCulture, out var parsed) => parsed,
        _ => null,
    };

    private static List<string> Labels(JsonElement? device)
    {
        var labels = new List<string>();
        if (Child(device, "deviceRecognitionVerdict") is not { ValueKind: JsonValueKind.Array } array)
            return labels;
        foreach (var item in array.EnumerateArray())
        {
            if (item.ValueKind == JsonValueKind.String && Safe(item.GetString()) is { } label &&
                !labels.Contains(label) && labels.Count < MaxLabels)
                labels.Add(label);
        }
        return labels;
    }

    /// <summary>Stores only enum-like values, so nothing free-form from Google reaches the database.</summary>
    private static string? Safe(string? value) => value is not null && VerdictPattern().IsMatch(value) ? value : null;
}
