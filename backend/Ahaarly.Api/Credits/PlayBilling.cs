using System.Globalization;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.RegularExpressions;

namespace Ahaarly.Api.Credits;

// Spec 43: the pure parts of Google Play Billing (no database, network or clock of their own).

internal static class PlayBillingModes
{
    internal const string Off = "off";
    internal const string Testers = "testers";
    internal const string On = "on";

    internal static bool IsValid(string? mode) => mode is Off or Testers or On;
}

internal enum PlayBillingEffectiveState
{
    Off,
    NotConfigured,
    Testers,
    On,
}

/// <summary>BL-05, BL-05a: the effective state and who is offered packs.</summary>
internal static class PlayBillingState
{
    internal static PlayBillingEffectiveState Effective(string setting, bool serviceAccountReadable, bool secretValid) =>
        setting switch
        {
            PlayBillingModes.Testers or PlayBillingModes.On when !serviceAccountReadable || !secretValid =>
                PlayBillingEffectiveState.NotConfigured,
            PlayBillingModes.Testers => PlayBillingEffectiveState.Testers,
            PlayBillingModes.On => PlayBillingEffectiveState.On,
            _ => PlayBillingEffectiveState.Off,
        };

    /// <summary>True only when selling is on, or testers-only with the account's sign-in email in the list
    /// (both normalised as HA-45), and the account's hosted AI is not blocked.</summary>
    internal static bool IsOffered(PlayBillingEffectiveState effective, string? accountEmail,
        IEnumerable<string> testerEmails, bool aiBlocked)
    {
        if (aiBlocked)
            return false;
        if (effective == PlayBillingEffectiveState.On)
            return true;
        if (effective != PlayBillingEffectiveState.Testers || VoucherService.NormalizeEmail(accountEmail) is not { } email)
            return false;
        return testerEmails.Any(entry => string.Equals(VoucherService.NormalizeEmail(entry), email, StringComparison.Ordinal));
    }
}

/// <summary>BL-06, BL-30: product id and purchase token shapes.</summary>
internal static partial class PlayPurchaseRules
{
    internal const int MaxTokenLength = 4_096;
    internal const string PackageName = "com.piyushdoorwar.ahaarly";

    [GeneratedRegex(@"\A[a-z0-9][a-z0-9_.]{0,63}\z", RegexOptions.CultureInvariant)]
    private static partial Regex ProductIdPattern();

    internal static bool IsValidProductId(string? productId) => productId is not null && ProductIdPattern().IsMatch(productId);

    /// <summary>BL-30 Default (BL-Q2): 1 to 4,096 characters from 0x21 to 0x7E.</summary>
    internal static bool IsValidToken(string? token)
    {
        if (string.IsNullOrEmpty(token) || token.Length > MaxTokenLength)
            return false;
        foreach (var c in token)
        {
            if (c is < '\x21' or > '\x7e')
                return false;
        }
        return true;
    }
}

/// <summary>BL-06: what one product grants in one version.</summary>
internal sealed record PlayPackSnapshot(string ProductId, int Credits, int ValidityDays, bool Active);

/// <summary>BL-06: one version of the credit pack table, packs in table order.</summary>
internal sealed record PlayPackTableSnapshot(
    int Version,
    DateTimeOffset EffectiveAt,
    string Operator,
    string Reason,
    IReadOnlyList<PlayPackSnapshot> Packs);

/// <summary>BL-06: validation and grant lookup over every pack table version.</summary>
internal static class PlayPackCatalog
{
    internal const int MinCredits = 1;
    internal const int MaxCredits = 10_000;
    internal static readonly int[] ValidityChoices = [30, 60, 90];

    /// <summary>Version 1 is HA-51.</summary>
    internal static readonly PlayPackSnapshot[] Initial =
    [
        new("credits_trial_30", 30, 30, true),
        new("credits_200", 200, 60, true),
        new("credits_500", 500, 90, true),
    ];

    /// <summary>One error per invalid field, or none. Product ids appear once per version.</summary>
    internal static IReadOnlyList<string> Validate(IReadOnlyList<PlayPackSnapshot> packs)
    {
        var errors = new List<string>();
        var seen = new HashSet<string>(StringComparer.Ordinal);
        for (var i = 0; i < packs.Count; i++)
        {
            var pack = packs[i];
            var row = (i + 1).ToString(CultureInfo.InvariantCulture);
            if (!PlayPurchaseRules.IsValidProductId(pack.ProductId))
                errors.Add($"Row {row}: product id must match [a-z0-9][a-z0-9_.]{{0,63}}.");
            else if (!seen.Add(pack.ProductId))
                errors.Add($"Row {row}: product id {pack.ProductId} appears more than once.");
            if (pack.Credits is < MinCredits or > MaxCredits)
                errors.Add($"Row {row}: credits must be a whole number from 1 to 10,000.");
            if (!ValidityChoices.Contains(pack.ValidityDays))
                errors.Add($"Row {row}: validity must be 30, 60 or 90 days.");
        }
        return errors;
    }

    /// <summary>The newest version (highest number), whose active packs are offered (BL-07).</summary>
    internal static PlayPackTableSnapshot? Active(IReadOnlyList<PlayPackTableSnapshot> versions) =>
        versions.Count == 0 ? null : versions.MaxBy(version => version.Version);

    internal static IReadOnlyList<PlayPackSnapshot> Offered(IReadOnlyList<PlayPackTableSnapshot> versions) =>
        Active(versions)?.Packs.Where(pack => pack.Active).ToArray() ?? [];

    /// <summary>Every product id defined in any version (BL-33 <c>knownProductIds</c>).</summary>
    internal static IReadOnlySet<string> KnownProductIds(IReadOnlyList<PlayPackTableSnapshot> versions) =>
        versions.SelectMany(version => version.Packs).Select(pack => pack.ProductId).ToHashSet(StringComparer.Ordinal);

    /// <summary>BL-06: the product's row in the newest version that lists it, active or not (the active flag only
    /// decides what is offered), so a withdrawn pack bought earlier still grants; null when never defined.</summary>
    internal static PlayPackSnapshot? ForGrant(IReadOnlyList<PlayPackTableSnapshot> versions, string productId)
    {
        foreach (var version in versions.OrderByDescending(v => v.Version))
        {
            if (version.Packs.FirstOrDefault(pack => pack.ProductId == productId) is { } defined)
                return defined;
        }
        return null;
    }
}

/// <summary>BL-05a: the tester list, entered one per line or comma separated, normalised as HA-45.</summary>
internal static class PlayBillingTesters
{
    internal const int MaxEntries = 200;

    internal static IReadOnlyList<string> Split(string? stored) =>
        string.IsNullOrEmpty(stored) ? [] : stored.Split('\n', StringSplitOptions.RemoveEmptyEntries);

    /// <summary>The normalised, de-duplicated list, or null when an entry is not a plausible address or there are
    /// more than <see cref="MaxEntries"/>.</summary>
    internal static IReadOnlyList<string>? Parse(string? input)
    {
        var list = new List<string>();
        foreach (var raw in (input ?? "").Split(['\n', '\r', ','], StringSplitOptions.RemoveEmptyEntries))
        {
            if (string.IsNullOrWhiteSpace(raw))
                continue;
            if (VoucherService.NormalizeEmail(raw) is not { } email)
                return null;
            if (!list.Contains(email, StringComparer.Ordinal))
                list.Add(email);
        }
        return list.Count > MaxEntries ? null : list;
    }
}

/// <summary>BL-08, BL-31, BL-38: keys, hashes and the token cipher.</summary>
internal static class PlayBillingKeys
{
    internal const int MinSecretBytes = 32;
    private static readonly byte[] RefInfo = Encoding.UTF8.GetBytes("ahaarly-play-account-ref-v1");
    private static readonly byte[] TokenInfo = Encoding.UTF8.GetBytes("ahaarly-play-token-v1");
    private const int NonceBytes = 12;
    private const int TagBytes = 16;

    internal static byte[] RefKey(byte[] secret) =>
        HKDF.DeriveKey(HashAlgorithmName.SHA256, secret, 32, Array.Empty<byte>(), RefInfo);

    internal static byte[] TokenKey(byte[] secret) =>
        HKDF.DeriveKey(HashAlgorithmName.SHA256, secret, 32, Array.Empty<byte>(), TokenInfo);

    internal static string AccountRef(byte[] refKey, Guid accountId)
    {
        var mac = HMACSHA256.HashData(refKey,
            Encoding.UTF8.GetBytes(accountId.ToString("D", CultureInfo.InvariantCulture)));
        return Convert.ToBase64String(mac).TrimEnd('=').Replace('+', '-').Replace('/', '_');
    }

    /// <summary>BL-31: lowercase hex SHA-256 of the token's UTF-8 bytes.</summary>
    internal static string TokenHash(string token) =>
        Convert.ToHexStringLower(SHA256.HashData(Encoding.UTF8.GetBytes(token)));

    /// <summary>BL-38: AES-256-GCM, a random 96-bit nonce, the token hash as associated data.
    /// Layout: nonce, ciphertext, tag.</summary>
    internal static byte[] Encrypt(byte[] tokenKey, string tokenHash, string token)
    {
        var plain = Encoding.UTF8.GetBytes(token);
        var output = new byte[NonceBytes + plain.Length + TagBytes];
        var nonce = output.AsSpan(0, NonceBytes);
        RandomNumberGenerator.Fill(nonce);
        using var aes = new AesGcm(tokenKey, TagBytes);
        aes.Encrypt(nonce, plain, output.AsSpan(NonceBytes, plain.Length),
            output.AsSpan(NonceBytes + plain.Length, TagBytes), Encoding.UTF8.GetBytes(tokenHash));
        return output;
    }

    /// <summary>The token, or null when the ciphertext does not open with this key and associated data.</summary>
    internal static string? Decrypt(byte[] tokenKey, string tokenHash, byte[]? sealedToken)
    {
        if (sealedToken is null || sealedToken.Length <= NonceBytes + TagBytes)
            return null;
        var length = sealedToken.Length - NonceBytes - TagBytes;
        var plain = new byte[length];
        try
        {
            using var aes = new AesGcm(tokenKey, TagBytes);
            aes.Decrypt(sealedToken.AsSpan(0, NonceBytes), sealedToken.AsSpan(NonceBytes, length),
                sealedToken.AsSpan(NonceBytes + length, TagBytes), plain, Encoding.UTF8.GetBytes(tokenHash));
            return Encoding.UTF8.GetString(plain);
        }
        catch (CryptographicException)
        {
            return null;
        }
    }
}

/// <summary>BL-32: one line item of Google's <c>productLineItem</c>.</summary>
internal sealed record PlayLineItem(string? ProductId, int Quantity);

/// <summary>BL-32: the fields read from <c>purchases.productsv2.getproductpurchasev2</c>.</summary>
internal sealed record PlayPurchaseView(
    string PurchaseState,
    IReadOnlyList<PlayLineItem> LineItems,
    string? ObfuscatedAccountId,
    string? OrderId,
    string? RegionCode,
    DateTimeOffset? PurchaseCompletedAt,
    bool IsTestPurchase,
    string? AcknowledgementState)
{
    internal const string Purchased = "PURCHASED";
    internal const string PendingState = "PENDING";
    internal const string CancelledState = "CANCELLED";

    /// <summary>The view, or null when the answer has no purchase state (BL-32: rejects the token). Unknown fields
    /// are ignored. A line item without a quantity counts as quantity 1.</summary>
    internal static PlayPurchaseView? Parse(JsonElement root)
    {
        if (root.ValueKind != JsonValueKind.Object ||
            PlayJson.Text(PlayJson.Child(root, "purchaseStateContext"), "purchaseState") is not { Length: > 0 } state)
            return null;
        var items = new List<PlayLineItem>();
        if (PlayJson.Child(root, "productLineItem") is { ValueKind: JsonValueKind.Array } lines)
        {
            foreach (var line in lines.EnumerateArray())
            {
                var quantity = PlayJson.Integer(PlayJson.Child(line, "productOfferDetails"), "quantity");
                items.Add(new PlayLineItem(PlayJson.Text(line, "productId"),
                    quantity is { } q ? (int)Math.Clamp(q, int.MinValue, int.MaxValue) : 1));
            }
        }
        DateTimeOffset? completed = DateTimeOffset.TryParse(PlayJson.Text(root, "purchaseCompletionTime"),
            CultureInfo.InvariantCulture, DateTimeStyles.AssumeUniversal, out var at) ? at.ToUniversalTime() : null;
        var region = PlayJson.Text(root, "regionCode");
        var orderId = PlayJson.Text(root, "orderId");
        return new PlayPurchaseView(
            state,
            items,
            // BL-32: missing, null, empty or only spaces counts as absent.
            PlayJson.Text(root, "obfuscatedExternalAccountId") is { } reference && !string.IsNullOrWhiteSpace(reference)
                ? reference : null,
            orderId is { Length: > 0 and <= 128 } ? orderId : null,
            region is { Length: > 0 and <= 8 } ? region : null,
            completed,
            PlayJson.Child(root, "testPurchaseContext") is { ValueKind: JsonValueKind.Object },
            PlayJson.Text(root, "acknowledgementState"));
    }
}

/// <summary>BL-33: the decision for one verified purchase.</summary>
internal abstract record PlayDecision
{
    internal sealed record Pending : PlayDecision;
    internal sealed record Cancelled : PlayDecision;
    internal sealed record VerifyFailed : PlayDecision;
    internal sealed record Reject(string Reason) : PlayDecision;
    internal sealed record Grant(Guid AccountId, string ProductId, int Quantity, bool OtherAccount) : PlayDecision;
    internal sealed record Unclaimed : PlayDecision;
}

internal static class PlayRejectReasons
{
    internal const string NoAccount = "no_account";
    internal const string UnknownProduct = "unknown_product";
    internal const string MultipleLineItems = "multiple_line_items";
    internal const string InvalidQuantity = "invalid_quantity";
    internal const string InvalidToken = "invalid_token";
}

/// <summary>BL-33: pure; the first rule that applies.</summary>
internal static class PlayPurchaseDecision
{
    internal static PlayDecision Decide(PlayPurchaseView view, Guid? submitterAccountId, Guid? refOwnerAccountId,
        IReadOnlySet<string> knownProductIds)
    {
        if (view.PurchaseState == PlayPurchaseView.PendingState)
            return new PlayDecision.Pending();
        if (view.PurchaseState == PlayPurchaseView.CancelledState)
            return new PlayDecision.Cancelled();
        if (view.PurchaseState != PlayPurchaseView.Purchased)
            return new PlayDecision.VerifyFailed();
        if (view.LineItems.Count != 1)
            return new PlayDecision.Reject(PlayRejectReasons.MultipleLineItems);
        var item = view.LineItems[0];
        if (item.ProductId is not { } productId || !knownProductIds.Contains(productId))
            return new PlayDecision.Reject(PlayRejectReasons.UnknownProduct);
        if (item.Quantity < 1)
            return new PlayDecision.Reject(PlayRejectReasons.InvalidQuantity);
        if (!string.IsNullOrWhiteSpace(view.ObfuscatedAccountId))
        {
            return refOwnerAccountId is { } owner
                ? new PlayDecision.Grant(owner, productId, item.Quantity,
                    OtherAccount: submitterAccountId is { } submitter && submitter != owner)
                : new PlayDecision.Reject(PlayRejectReasons.NoAccount);
        }
        return submitterAccountId is { } promoSubmitter
            ? new PlayDecision.Grant(promoSubmitter, productId, item.Quantity, OtherAccount: false)
            : new PlayDecision.Unclaimed();
    }
}

/// <summary>BL-40: the claims of a Pub/Sub push token after its signature was verified.</summary>
internal sealed record RtdnClaims(
    IReadOnlyList<string> Audiences,
    string? Issuer,
    string? Email,
    bool? EmailVerified,
    long? ExpiresAtUnixSeconds);

/// <summary>BL-40: the claim checks after Google's library verified the signature.</summary>
internal static class RtdnTokenCheck
{
    internal static readonly TimeSpan ExpirySkew = TimeSpan.FromSeconds(60);

    internal static bool Validate(RtdnClaims claims, string expectedAudience, string? expectedEmail, DateTimeOffset now)
    {
        if (string.IsNullOrWhiteSpace(expectedEmail) || string.IsNullOrEmpty(expectedAudience))
            return false;
        // A single value or a list (OpenID Connect allows several); it must contain the configured audience exactly.
        if (!claims.Audiences.Any(audience => string.Equals(audience, expectedAudience, StringComparison.Ordinal)))
            return false;
        if (claims.Issuer is not ("accounts.google.com" or "https://accounts.google.com"))
            return false;
        if (!string.Equals(claims.Email, expectedEmail.Trim(), StringComparison.OrdinalIgnoreCase))
            return false;
        if (claims.EmailVerified != true)
            return false;
        return claims.ExpiresAtUnixSeconds is { } exp &&
               DateTimeOffset.FromUnixTimeSeconds(Math.Clamp(exp, -62_135_596_800L, 253_402_300_799L)) > now - ExpirySkew;
    }
}

internal enum RtdnOneTimeKind
{
    Purchased,
    Canceled,
    Other,
}

/// <summary>BL-41: one parsed push. <see cref="object.ToString"/> never prints a purchase token.</summary>
internal abstract record RtdnNotification
{
    internal sealed record OneTime(string MessageId, RtdnOneTimeKind Type, int RawType, string Token, string Sku)
        : RtdnNotification
    {
        public override string ToString() => $"OneTime({Type}, {RawType})";
    }

    internal sealed record Voided(string MessageId, string Token, string? OrderId, int? ProductType, int? RefundType)
        : RtdnNotification
    {
        public override string ToString() => $"Voided({ProductType}, {RefundType})";
    }

    internal sealed record Test(string MessageId) : RtdnNotification;

    internal sealed record Ignored(string MessageId, string Reason) : RtdnNotification;

    internal sealed record Invalid(string Reason) : RtdnNotification;
}

/// <summary>BL-41: pure parser of the Pub/Sub push wrapper and the developer notification inside it.</summary>
internal static class RtdnParser
{
    internal const int MaxMessageIdLength = 128;
    /// <summary>Google's <c>productType</c> for subscriptions in voided purchase notifications.</summary>
    internal const int SubscriptionProductType = 1;

    internal static RtdnNotification Parse(ReadOnlySpan<byte> body)
    {
        JsonDocument wrapper;
        try
        {
            wrapper = JsonDocument.Parse(body.ToArray());
        }
        catch (JsonException)
        {
            return new RtdnNotification.Invalid("wrapper");
        }
        using (wrapper)
        {
            var message = PlayJson.Child(wrapper.RootElement, "message");
            if (message is not { ValueKind: JsonValueKind.Object })
                return new RtdnNotification.Invalid("wrapper");
            if (PlayJson.Text(message, "messageId") is not { Length: > 0 and <= MaxMessageIdLength } messageId)
                return new RtdnNotification.Invalid("message_id");
            if (PlayJson.Text(message, "data") is not { Length: > 0 } data)
                return new RtdnNotification.Invalid("data");
            var bytes = new byte[data.Length];
            if (!Convert.TryFromBase64String(data, bytes, out var written))
                return new RtdnNotification.Invalid("data");
            JsonDocument inner;
            try
            {
                inner = JsonDocument.Parse(bytes.AsMemory(0, written));
            }
            catch (JsonException)
            {
                return new RtdnNotification.Invalid("data");
            }
            using (inner)
                return ParseDeveloperNotification(messageId, inner.RootElement);
        }
    }

    private static RtdnNotification ParseDeveloperNotification(string messageId, JsonElement root)
    {
        if (root.ValueKind != JsonValueKind.Object)
            return new RtdnNotification.Invalid("data");
        if (!string.Equals(PlayJson.Text(root, "packageName"), PlayPurchaseRules.PackageName, StringComparison.Ordinal))
            return new RtdnNotification.Ignored(messageId, "package");
        if (PlayJson.Child(root, "subscriptionNotification") is { ValueKind: JsonValueKind.Object })
            return new RtdnNotification.Ignored(messageId, "subscription");
        if (PlayJson.Child(root, "oneTimeProductNotification") is { ValueKind: JsonValueKind.Object } oneTime)
        {
            var token = PlayJson.Text(oneTime, "purchaseToken");
            var sku = PlayJson.Text(oneTime, "sku");
            if (PlayJson.Integer(oneTime, "notificationType") is not { } type || type is < int.MinValue or > int.MaxValue ||
                !PlayPurchaseRules.IsValidToken(token) || !PlayPurchaseRules.IsValidProductId(sku))
                return new RtdnNotification.Invalid("one_time");
            var kind = type switch { 1 => RtdnOneTimeKind.Purchased, 2 => RtdnOneTimeKind.Canceled, _ => RtdnOneTimeKind.Other };
            return new RtdnNotification.OneTime(messageId, kind, (int)type, token!, sku!);
        }
        if (PlayJson.Child(root, "voidedPurchaseNotification") is { ValueKind: JsonValueKind.Object } voided)
        {
            var token = PlayJson.Text(voided, "purchaseToken");
            if (!PlayPurchaseRules.IsValidToken(token))
                return new RtdnNotification.Invalid("voided");
            var productType = PlayJson.SmallInteger(voided, "productType");
            if (productType == SubscriptionProductType)
                return new RtdnNotification.Ignored(messageId, "subscription");
            var orderId = PlayJson.Text(voided, "orderId");
            return new RtdnNotification.Voided(messageId, token!, orderId is { Length: > 0 and <= 128 } ? orderId : null,
                productType, PlayJson.SmallInteger(voided, "refundType"));
        }
        if (PlayJson.Child(root, "testNotification") is { ValueKind: JsonValueKind.Object })
            return new RtdnNotification.Test(messageId);
        return new RtdnNotification.Ignored(messageId, "unknown");
    }
}

internal enum PlayRetryKind
{
    Consume,
    Verify,
    Pending,
    Price,
}

/// <summary>BL-43: when the retry job tries a purchase again. <c>attempts</c> counts the attempts already made
/// (the last one at <c>lastAttemptAt</c>); <c>firstSeenAt</c> is the start of the kind's window: the grant for
/// <c>consume</c>, the first sight for <c>verify</c> and <c>pending</c>, the consume for <c>price</c>.
/// Null means stop (for <c>verify</c> and <c>pending</c> the row becomes <c>abandoned</c>).</summary>
internal static class PlayRetrySchedule
{
    internal static readonly TimeSpan ConsumeWindow = TimeSpan.FromDays(3);
    internal static readonly TimeSpan VerifyWindow = TimeSpan.FromDays(3);
    internal static readonly TimeSpan PendingHourlyWindow = TimeSpan.FromDays(3);
    internal static readonly TimeSpan PendingWindow = TimeSpan.FromDays(14);
    internal static readonly TimeSpan PriceWindow = TimeSpan.FromDays(7);

    internal static DateTimeOffset? Next(PlayRetryKind kind, int attempts, DateTimeOffset firstSeenAt, DateTimeOffset lastAttemptAt)
    {
        var (delay, limit) = kind switch
        {
            PlayRetryKind.Consume => (attempts switch
            {
                <= 1 => TimeSpan.FromMinutes(1),
                2 => TimeSpan.FromMinutes(5),
                3 => TimeSpan.FromMinutes(15),
                _ => TimeSpan.FromMinutes(30),
            }, firstSeenAt + ConsumeWindow),
            PlayRetryKind.Verify => (attempts switch
            {
                <= 1 => TimeSpan.FromMinutes(1),
                2 => TimeSpan.FromMinutes(5),
                3 => TimeSpan.FromMinutes(15),
                _ => TimeSpan.FromMinutes(60),
            }, firstSeenAt + VerifyWindow),
            PlayRetryKind.Pending => (lastAttemptAt - firstSeenAt < PendingHourlyWindow
                ? TimeSpan.FromHours(1) : TimeSpan.FromHours(6), firstSeenAt + PendingWindow),
            PlayRetryKind.Price => (TimeSpan.FromDays(1), firstSeenAt + PriceWindow),
            _ => throw new ArgumentOutOfRangeException(nameof(kind)),
        };
        var next = lastAttemptAt + delay;
        return next <= limit ? next : null;
    }
}

/// <summary>BL-45: the credits to take back from one voided purchase.</summary>
internal static class PlayClawback
{
    internal static (long ClawbackMicro, long DebtMicro) Compute(long initialMicro, long remainingMicro, long expiredMicro,
        int grantedQuantity, int? voidedQuantity)
    {
        var initial = Math.Max(0, initialMicro);
        long voided;
        if (voidedQuantity is not { } quantity || grantedQuantity <= 0)
            voided = initial;
        else
            voided = (long)((Int128)initial * Math.Clamp(quantity, 0, grantedQuantity) / grantedQuantity);
        var clawback = Math.Max(0, Math.Min(Math.Max(0, remainingMicro), voided));
        var spent = Math.Max(0, initial - Math.Max(0, remainingMicro) - Math.Max(0, expiredMicro));
        var debt = Math.Max(0, Math.Min(spent, voided - clawback));
        return (clawback, debt);
    }
}

/// <summary>BL-53: purchase rows are kept for 8 years after the end of the Indian financial year (1 April to
/// 31 March, IST) in which the purchase was made.</summary>
internal static class PlayRetention
{
    internal const int Years = 8;
    internal static readonly TimeSpan EventsKeep = TimeSpan.FromDays(30);
    internal static readonly TimeSpan UnclaimedTokenKeep = TimeSpan.FromDays(3);

    /// <summary>The first instant at which a purchase made at <paramref name="purchasedAt"/> is deleted.</summary>
    internal static DateTimeOffset DeleteFrom(DateTimeOffset purchasedAt)
    {
        var day = CreditsUnits.IstDay(purchasedAt);
        var financialYearEnd = day.Month >= 4 ? day.Year + 1 : day.Year;
        return CreditsUnits.IstDayStart(new DateOnly(financialYearEnd + Years, 4, 1));
    }

    /// <summary>Purchases made before this instant are past retention at <paramref name="now"/>.</summary>
    internal static DateTimeOffset PurgeCutoff(DateTimeOffset now)
    {
        var day = CreditsUnits.IstDay(now);
        var financialYearStart = day.Month >= 4 ? day.Year : day.Year - 1;
        return CreditsUnits.IstDayStart(new DateOnly(financialYearStart - Years, 4, 1));
    }
}

/// <summary>BL-35, BL-36, BL-44: reading Google's other answers.</summary>
internal static partial class PlayGoogleAnswers
{
    [GeneratedRegex(@"\A[A-Z]{3}\z", RegexOptions.CultureInvariant)]
    private static partial Regex CurrencyPattern();

    /// <summary>BL-35: a 2xx, or an error that says the purchase is already consumed, counts as consumed.</summary>
    internal static bool IsConsumed(int status, JsonElement? body)
    {
        if (status is >= 200 and < 300)
            return true;
        if (status is < 400 or >= 500 || PlayJson.Child(body, "error") is not { ValueKind: JsonValueKind.Object } error)
            return false;
        static bool SaysConsumed(string? text) =>
            text is not null && text.Contains("consumed", StringComparison.OrdinalIgnoreCase) &&
            !text.Contains("not consumed", StringComparison.OrdinalIgnoreCase);
        if (SaysConsumed(PlayJson.Text(error, "message")) || SaysConsumed(PlayJson.Text(error, "status")))
            return true;
        if (PlayJson.Child(error, "errors") is { ValueKind: JsonValueKind.Array } errors)
        {
            foreach (var item in errors.EnumerateArray())
            {
                if (SaysConsumed(PlayJson.Text(item, "reason")) || SaysConsumed(PlayJson.Text(item, "message")))
                    return true;
            }
        }
        return false;
    }

    /// <summary>BL-36: the order's <c>total</c> (Money) and currency, or null.</summary>
    internal static (decimal Amount, string Currency)? OrderTotal(JsonElement order)
    {
        var total = PlayJson.Child(order, "total");
        if (PlayJson.Text(total, "currencyCode") is not { } currency || !CurrencyPattern().IsMatch(currency) ||
            PlayJson.Integer(total, "units") is not { } units)
            return null;
        var nanos = PlayJson.Integer(total, "nanos") ?? 0;
        if (units is < 0 or >= 1_000_000 || nanos is < 0 or >= 1_000_000_000)
            return null;
        var amount = decimal.Round(units + nanos / 1_000_000_000m, 6, MidpointRounding.AwayFromZero);
        return (amount, currency);
    }

    /// <summary>BL-44: one page of <c>purchases.voidedpurchases.list</c>.</summary>
    internal static (IReadOnlyList<PlayVoidedEntry> Entries, string? NextPageToken) VoidedPage(JsonElement root)
    {
        var entries = new List<PlayVoidedEntry>();
        if (PlayJson.Child(root, "voidedPurchases") is { ValueKind: JsonValueKind.Array } list)
        {
            foreach (var item in list.EnumerateArray())
            {
                var token = PlayJson.Text(item, "purchaseToken");
                if (!PlayPurchaseRules.IsValidToken(token))
                    continue;
                var orderId = PlayJson.Text(item, "orderId");
                DateTimeOffset? voidedAt = PlayJson.Integer(item, "voidedTimeMillis") is { } millis &&
                    millis is > 0 and < 253_402_300_799_000L
                        ? DateTimeOffset.FromUnixTimeMilliseconds(millis) : null;
                entries.Add(new PlayVoidedEntry(token!, orderId is { Length: > 0 and <= 128 } ? orderId : null, voidedAt,
                    PlayJson.SmallInteger(item, "voidedSource"), PlayJson.SmallInteger(item, "voidedReason"),
                    PlayJson.SmallInteger(item, "voidedQuantity")));
            }
        }
        var next = PlayJson.Text(PlayJson.Child(root, "tokenPagination"), "nextPageToken");
        return (entries, string.IsNullOrEmpty(next) ? null : next);
    }

    /// <summary>Google's names for voided sources and reasons (Voided Purchases API), for admin.</summary>
    internal static string VoidedSourceName(int? source) => source switch
    {
        null => "—",
        0 => "User",
        1 => "Developer",
        2 => "Google",
        _ => "Source " + source.Value.ToString(CultureInfo.InvariantCulture),
    };

    internal static string VoidedReasonName(int? reason) => reason switch
    {
        null => "—",
        0 => "Other",
        1 => "Remorse",
        2 => "Not received",
        3 => "Defective",
        4 => "Accidental purchase",
        5 => "Fraud",
        6 => "Friendly fraud",
        7 => "Chargeback",
        8 => "Unacknowledged purchase",
        _ => "Reason " + reason.Value.ToString(CultureInfo.InvariantCulture),
    };
}

/// <summary>BL-44: one voided purchase. <see cref="object.ToString"/> never prints the token.</summary>
internal sealed record PlayVoidedEntry(
    string Token,
    string? OrderId,
    DateTimeOffset? VoidedAt,
    int? VoidedSource,
    int? VoidedReason,
    int? VoidedQuantity)
{
    public override string ToString() => $"PlayVoidedEntry({VoidedSource}, {VoidedReason}, {VoidedQuantity})";
}

/// <summary>Tolerant JSON readers: a field of the wrong type counts as missing.</summary>
internal static class PlayJson
{
    internal static JsonElement? Child(JsonElement? parent, string name) =>
        parent is { ValueKind: JsonValueKind.Object } p && p.TryGetProperty(name, out var value) ? value : null;

    internal static string? Text(JsonElement? parent, string name) =>
        Child(parent, name) is { ValueKind: JsonValueKind.String } value ? value.GetString() : null;

    // Google's REST encoding writes int64 values as JSON strings; accept either form.
    internal static long? Integer(JsonElement? parent, string name) => Child(parent, name) switch
    {
        { ValueKind: JsonValueKind.Number } n when n.TryGetInt64(out var number) => number,
        { ValueKind: JsonValueKind.String } s when long.TryParse(s.GetString(), NumberStyles.AllowLeadingSign,
            CultureInfo.InvariantCulture, out var parsed) => parsed,
        _ => null,
    };

    internal static int? SmallInteger(JsonElement? parent, string name) =>
        Integer(parent, name) is { } value && value is >= int.MinValue and <= int.MaxValue ? (int)value : null;
}
