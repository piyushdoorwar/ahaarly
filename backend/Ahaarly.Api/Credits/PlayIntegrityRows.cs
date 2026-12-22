using Ahaarly.Api.Catalog;

namespace Ahaarly.Api.Credits;

/// <summary>PI-24: one Play Integrity capture, decoded or not. Holds only the summarised verdict fields;
/// never the token, the request hash, certificate digests, device recall, device attributes, environment
/// details, bodies or voucher codes. Deleted with the account (PI-25) and after 90 days (PI-24a).</summary>
internal sealed class PlayIntegrityCheck : TrackedRow
{
    public Guid Id { get; init; } = Guid.CreateVersion7();
    public Guid UserId { get; init; }
    /// <summary><c>ai_request</c>, <c>voucher_redeem</c> or <c>play_purchase</c> (PI-03, BL-61).</summary>
    public required string Action { get; init; }
    /// <summary>The usable request id (PI-22), or null; always null for <c>play_purchase</c>.</summary>
    public Guid? RequestId { get; init; }
    /// <summary>BL-61: for <c>play_purchase</c>, the purchase's token hash (BL-31) so admin can show the verdict
    /// beside the purchase. Never the request hash.</summary>
    public string? PurchaseTokenHash { get; init; }
    public DateTimeOffset ReceivedAt { get; init; }
    /// <summary>One of <see cref="PlayIntegrityOutcomes"/>.</summary>
    public required string Outcome { get; init; }
    public string? ClientErrorCode { get; init; }
    public string? MalformedReason { get; init; }
    public int? AppWaitMs { get; init; }
    public int? DecodeLatencyMs { get; init; }
    /// <summary>Google's HTTP status for <c>decode_failed</c> (0 for no answer).</summary>
    public int? GoogleHttpStatus { get; init; }
    public string? AppRecognitionVerdict { get; init; }
    public long? AppVersionCode { get; init; }
    /// <summary>Device recognition labels as a comma-separated list, in Google's order.</summary>
    public string? DeviceRecognitionLabels { get; init; }
    public string? DeviceActivityLevel { get; init; }
    public string? AppLicensingVerdict { get; init; }
    public long? TokenAgeMs { get; init; }
    public bool IsTestingResponse { get; init; }
}

/// <summary>PI-05: immutable versioned Play Integrity admin settings, stored like HA-35.</summary>
internal sealed class PlayIntegritySettingsVersion : TrackedRow
{
    public int Version { get; init; }
    /// <summary><c>log</c> or <c>off</c>.</summary>
    public required string Mode { get; init; }
    public int PerAccountDailyDecodes { get; init; }
    public int ServiceDailyDecodes { get; init; }
    public int AiWaitMs { get; init; }
    public int VoucherWaitMs { get; init; }
    public DateTimeOffset EffectiveAt { get; init; }
    public required string Operator { get; init; }
    public required string Reason { get; init; }
}
