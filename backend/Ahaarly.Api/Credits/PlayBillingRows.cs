using Ahaarly.Api.Catalog;

namespace Ahaarly.Api.Credits;

/// <summary>BL-51: purchase states. Final: granted, cancelled, rejected, voided, abandoned (an abandoned row is
/// processed again when the app or a notification sends its token).</summary>
internal static class PlayPurchaseStates
{
    internal const string Received = "received";
    internal const string VerifyFailed = "verify_failed";
    internal const string Pending = "pending";
    internal const string Granted = "granted";
    internal const string Cancelled = "cancelled";
    internal const string Unclaimed = "unclaimed";
    internal const string Rejected = "rejected";
    internal const string Voided = "voided";
    internal const string Abandoned = "abandoned";

    internal static readonly string[] All =
        [Received, VerifyFailed, Pending, Granted, Cancelled, Unclaimed, Rejected, Voided, Abandoned];

    /// <summary>States answered from the row without calling Google (BL-31). Abandoned is final but is
    /// processed again when its token arrives.</summary>
    internal static bool AnswersFromRow(string state) => state is Granted or Cancelled or Rejected or Voided;
}

/// <summary>BL-08: the stored account reference (<c>obfuscatedAccountId</c>). Never recomputed once stored;
/// deleted with the account (BL-52).</summary>
internal sealed class PlayAccountRef : TrackedRow
{
    public Guid UserId { get; init; }
    public required string Reference { get; init; }

    /// <summary>BL-08: base64url (no padding) of HMAC-SHA-256 keyed with
    /// <c>HKDF-SHA-256(secret, salt empty, info "ahaarly-play-account-ref-v1", 32)</c> over the UTF-8 of the
    /// account id as a lowercase hyphenated UUID. 43 characters.</summary>
    internal static string Derive(byte[] secret, Guid accountId) =>
        PlayBillingKeys.AccountRef(PlayBillingKeys.RefKey(secret), accountId);
}

/// <summary>BL-05, BL-60: immutable versioned Play Billing admin settings (selling switch, tester emails and the
/// purchase token wait), stored like HA-35.</summary>
internal sealed class PlayBillingSettingsVersion : TrackedRow
{
    public int Version { get; init; }
    /// <summary><c>off</c>, <c>testers</c> or <c>on</c>.</summary>
    public required string SellMode { get; init; }
    /// <summary>Normalised tester emails (HA-45), one per line.</summary>
    public required string TesterEmails { get; init; }
    public int PurchaseWaitMs { get; init; }
    public DateTimeOffset EffectiveAt { get; init; }
    public required string Operator { get; init; }
    public required string Reason { get; init; }
}

/// <summary>BL-06: one immutable version of the credit pack table.</summary>
internal sealed class PlayPackTableVersion : TrackedRow
{
    public int Version { get; init; }
    public DateTimeOffset EffectiveAt { get; init; }
    public required string Operator { get; init; }
    public required string Reason { get; init; }
    public List<PlayPack> Packs { get; init; } = [];
}

/// <summary>BL-06: what one product id grants in one pack table version.</summary>
internal sealed class PlayPack : TrackedRow
{
    public int PackTableVersion { get; init; }
    public required string ProductId { get; init; }
    /// <summary>Table order (BL-07 lists active packs in this order).</summary>
    public int Position { get; init; }
    public int Credits { get; init; }
    public int ValidityDays { get; init; }
    public bool Active { get; init; }
}

/// <summary>BL-42, BL-44: queued real-time notifications and the voided poll's own records. Deleted after 30
/// days (BL-53). Holds a token only as its hash and, until processed, its ciphertext (BL-38).</summary>
internal sealed class PlayEvent : TrackedRow
{
    public Guid Id { get; init; } = Guid.CreateVersion7();
    /// <summary>Pub/Sub message id; for the server's own records a prefixed key. Unique.</summary>
    public required string MessageId { get; init; }
    /// <summary>One of <see cref="PlayEventKinds"/>.</summary>
    public required string Kind { get; init; }
    public int? NotificationType { get; init; }
    public string? ProductId { get; init; }
    public string? TokenHash { get; init; }
    public byte[]? TokenCiphertext { get; set; }
    public string? OrderId { get; init; }
    public int? ProductType { get; init; }
    public int? RefundType { get; init; }
    /// <summary>A short code: the ignored reason, a poll's entry count or error, a void's source and reason.</summary>
    public string? Detail { get; set; }
    public DateTimeOffset ReceivedAt { get; init; }
    public DateTimeOffset? ProcessedAt { get; set; }
    public int Attempts { get; set; }
    public DateTimeOffset? NextAttemptAt { get; set; }
}

internal static class PlayEventKinds
{
    internal const string OneTime = "one_time";
    internal const string Voided = "voided";
    internal const string Test = "test";
    internal const string Ignored = "ignored";
    /// <summary>BL-44: a voided entry that matched no purchase, recorded once for admin.</summary>
    internal const string VoidUnmatched = "void_unmatched";
    /// <summary>BL-44: a voided poll whose every page succeeded; its received time is the poll's end time.</summary>
    internal const string VoidedPoll = "voided_poll";
    /// <summary>BL-44: a voided poll that failed on a page; the saved end time does not move.</summary>
    internal const string VoidedPollFailed = "voided_poll_failed";
}
