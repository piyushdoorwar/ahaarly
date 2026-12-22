using Ahaarly.Api.Catalog;

namespace Ahaarly.Api.Credits;

/// <summary>HA-30, HA-31: the single production Anthropic API key for hosted AI, sealed with
/// <c>HostedAi:KeyEncryptionKey</c> in the admin/catalog schema.</summary>
internal sealed class HostedAiKey : TrackedRow
{
    public const int SingletonId = 1;

    public int Id { get; init; } = SingletonId;
    public required byte[] Ciphertext { get; set; }
    public DateTimeOffset SetAt { get; set; }
    public required string SetBy { get; set; }
    public DateTimeOffset? LastUsedAt { get; set; }
    public string? LastError { get; set; }
    public DateTimeOffset? LastErrorAt { get; set; }
    public DateTimeOffset? RejectedAt { get; set; }
}

/// <summary>HA-21, HA-22: immutable versioned rate card header.</summary>
internal sealed class RateCardVersion : TrackedRow
{
    public int Version { get; init; }
    public long CreditsPerUsd { get; init; }
    public decimal WebSearchUsd { get; init; }
    public DateTimeOffset EffectiveAt { get; init; }
    public required string Operator { get; init; }
    public required string Reason { get; init; }
    public List<RateCardModel> Models { get; init; } = [];
}

/// <summary>HA-21, HA-23: per-model USD prices per million tokens for one rate card version.</summary>
internal sealed class RateCardModel : TrackedRow
{
    public int RateCardVersion { get; init; }
    public required string ModelId { get; init; }
    /// <summary><c>fast</c> or <c>deep</c>, for display and reporting only (HA-21).</summary>
    public required string Tier { get; init; }
    public decimal InputUsdPerMillion { get; init; }
    public decimal CacheWrite5mUsdPerMillion { get; init; }
    public decimal CacheWrite1hUsdPerMillion { get; init; }
    public decimal CacheReadUsdPerMillion { get; init; }
    public decimal OutputUsdPerMillion { get; init; }
    public long? PromptThresholdTokens { get; init; }
    public decimal? LongInputUsdPerMillion { get; init; }
    public decimal? LongCacheWrite5mUsdPerMillion { get; init; }
    public decimal? LongCacheWrite1hUsdPerMillion { get; init; }
    public decimal? LongCacheReadUsdPerMillion { get; init; }
    public decimal? LongOutputUsdPerMillion { get; init; }
}

/// <summary>HA-35: immutable versioned limits and switches for hosted AI.</summary>
internal sealed class HostedAiSettingsVersion : TrackedRow
{
    public int Version { get; init; }
    public bool HostedAiOn { get; init; }
    public long GlobalDailyCapMicro { get; init; }
    public long PerUserDailyCapMicro { get; init; }
    public int PerUserConcurrentRequests { get; init; }
    public long MinBalanceToStartMicro { get; init; }
    public int OutputAllowanceTokens { get; init; }
    public long RequestBodyCapBytes { get; init; }
    public DateTimeOffset EffectiveAt { get; init; }
    public required string Operator { get; init; }
    public required string Reason { get; init; }
}

/// <summary>HA-12, HA-27, HA-33, HA-35: per-account balance cache, debt, overrides and row lock target.</summary>
internal sealed class AccountCredit : TrackedRow
{
    public Guid UserId { get; init; }
    public long BalanceMicro { get; set; }
    public long OpenHoldsMicro { get; set; }
    public long DebtMicro { get; set; }
    public long? DailyCapOverrideMicro { get; set; }
    public bool AiBlocked { get; set; }
    public string? OverrideReason { get; set; }
    public int DailyCapHits { get; set; }
    public DateTimeOffset? LastCapHitAt { get; set; }
    public string? AcceptedTermsVersion { get; set; }
    public DateTimeOffset? AcceptedTermsAt { get; set; }
}

/// <summary>HA-25, HA-26: one credit grant lot with IST expiry. UserId becomes null on account deletion (HA-81).</summary>
internal sealed class CreditLot : TrackedRow
{
    public Guid Id { get; init; } = Guid.CreateVersion7();
    public Guid? UserId { get; set; }
    public long InitialMicro { get; init; }
    public long RemainingMicro { get; set; }
    /// <summary><c>voucher</c>, <c>play</c> or <c>admin</c>.</summary>
    public required string Source { get; init; }
    public string? SourceId { get; init; }
    public DateTimeOffset GrantedAt { get; init; }
    public DateTimeOffset ExpiresAt { get; init; }
    public DateTimeOffset? ExpiredWrittenOffAt { get; set; }
}

/// <summary>HA-27: append-only credit ledger entry. Amounts are positive integer micro-credits.</summary>
internal sealed class CreditLedgerEntry : TrackedRow
{
    public Guid Id { get; init; } = Guid.CreateVersion7();
    public Guid? UserId { get; set; }
    /// <summary><c>grant</c>, <c>hold</c>, <c>release</c>, <c>debit</c>, <c>expired</c>,
    /// <c>refund_clawback</c>, <c>adjustment</c>, or <c>debt_repaid</c>.</summary>
    public required string Kind { get; init; }
    /// <summary>Signed direction for <c>adjustment</c> (<c>credit</c> or <c>debit</c>); null for fixed-direction kinds.</summary>
    public string? Direction { get; init; }
    public long AmountMicro { get; init; }
    public Guid? LotId { get; init; }
    public Guid? RequestId { get; init; }
    public string? SourceId { get; init; }
    public string? Operator { get; init; }
    public string? Reason { get; init; }
}

/// <summary>HA-10..HA-16: per-request metadata and settlement record; never holds bodies, prompts or images.
/// Deleted with the account (HA-81).</summary>
internal sealed class HostedAiRequest : TrackedRow
{
    public Guid Id { get; init; } = Guid.CreateVersion7();
    public Guid UserId { get; init; }
    /// <summary>HA-10: client-supplied <c>Ahaarly-Request-Id</c>, unique per account.</summary>
    public Guid ClientRequestId { get; init; }
    public required string Purpose { get; init; }
    public required string Model { get; init; }
    /// <summary><c>held</c>, <c>completed</c>, <c>upstream_error</c>, <c>cancelled</c>, <c>timeout</c>, or <c>abandoned</c>.</summary>
    public required string Status { get; set; }
    public long InputTokens { get; set; }
    public long OutputTokens { get; set; }
    public long CacheWrite5mTokens { get; set; }
    public long CacheWrite1hTokens { get; set; }
    public long CacheReadTokens { get; set; }
    public int WebSearchRequests { get; set; }
    public int RateCardVersion { get; init; }
    public long HeldMicro { get; init; }
    public long ChargedMicro { get; set; }
    public string? AnthropicRequestId { get; set; }
    public DateTimeOffset StartedAt { get; init; }
    public int? DurationMs { get; set; }
}

/// <summary>HA-40..HA-43: voucher definition storing only HMAC-SHA-256 of the normalised code and its last 4 chars.</summary>
internal sealed class CreditVoucher : TrackedRow
{
    public Guid Id { get; init; } = Guid.CreateVersion7();
    public required string CodeHash { get; init; }
    public required string CodeLast4 { get; init; }
    public int Credits { get; init; }
    public int ValidityDays { get; init; }
    public DateTimeOffset RedeemBy { get; init; }
    public int MaxRedemptions { get; init; }
    public int RedemptionCount { get; set; }
    public DateTimeOffset? RevokedAt { get; set; }
    public string? RevokedBy { get; set; }
    public string? RevokeReason { get; set; }
    public string? Note { get; init; }
    /// <summary>HA-45: normalised email the voucher waits for; null for a plain code. Cleared on account deletion (HA-49).</summary>
    public string? AssignedEmail { get; set; }
}

/// <summary>HA-41: one redemption of a voucher by an account. UserId becomes null on account deletion (HA-81).</summary>
internal sealed class VoucherRedemption : TrackedRow
{
    public Guid Id { get; init; } = Guid.CreateVersion7();
    public Guid VoucherId { get; init; }
    public Guid? UserId { get; set; }
    public Guid LotId { get; init; }
    public long CreditsMicro { get; init; }
    public DateTimeOffset RedeemedAt { get; init; }
}

/// <summary>HA-58, BL-50, BL-51: one Google Play purchase, keyed on the hash of its purchase token (BL-31).
/// UserId becomes null on account deletion (HA-81, BL-52). Never holds the token itself, only its hash and,
/// while Google still has to be called, its ciphertext (BL-38).</summary>
internal sealed class PlayPurchase : TrackedRow
{
    public Guid Id { get; init; } = Guid.CreateVersion7();
    /// <summary>The account the purchase is for (granted, pending or cancelled), or null.</summary>
    public Guid? UserId { get; set; }
    /// <summary>One of <see cref="PlayPurchaseStates"/>.</summary>
    public string State { get; set; } = PlayPurchaseStates.Received;
    /// <summary>For <c>rejected</c>: <c>no_account</c>, <c>unknown_product</c>, <c>multiple_line_items</c>,
    /// <c>invalid_quantity</c> or <c>invalid_token</c> (BL-37).</summary>
    public string? RejectReason { get; set; }
    public required string ProductId { get; set; }
    public int Quantity { get; set; }
    public long? CreditsGrantedMicro { get; set; }
    public Guid? LotId { get; set; }
    /// <summary>BL-31: lowercase hex SHA-256 of the token's UTF-8 bytes.</summary>
    public required string TokenHash { get; init; }
    /// <summary>BL-38: AES-256-GCM ciphertext of the token, only while Google still has to be called.</summary>
    public byte[]? TokenCiphertext { get; set; }
    /// <summary>Not unique: not every purchase has one (BL-50).</summary>
    public string? OrderId { get; set; }
    public string? RegionCode { get; set; }
    public bool IsTestPurchase { get; set; }
    /// <summary>Google Play's <c>purchaseCompletionTime</c>.</summary>
    public DateTimeOffset? PurchaseCompletedAt { get; set; }
    public DateTimeOffset FirstSeenAt { get; init; }
    public DateTimeOffset? GrantedAt { get; set; }
    public DateTimeOffset? ConsumedAt { get; set; }
    public DateTimeOffset? VoidedAt { get; set; }
    /// <summary>Google's <c>voidedSource</c> number, when the void came from the Voided Purchases API.</summary>
    public int? VoidedSource { get; set; }
    /// <summary>Google's <c>voidedReason</c> number, when the void came from the Voided Purchases API.</summary>
    public int? VoidedReason { get; set; }
    public int? VoidedQuantity { get; set; }
    public long ClawedBackMicro { get; set; }
    public long DebtAddedMicro { get; set; }
    /// <summary>BL-36: the order's total and currency from <c>orders.get</c>; null until read.</summary>
    public decimal? PriceAmount { get; set; }
    public string? Currency { get; set; }
    public int Attempts { get; set; }
    public DateTimeOffset? NextAttemptAt { get; set; }
    public int? LastGoogleStatus { get; set; }
    public DateTimeOffset? LastGoogleAt { get; set; }
}

/// <summary>HA-63: operator credit adjustment record. UserId becomes null on account deletion (HA-81).</summary>
internal sealed class AdminAdjustment : TrackedRow
{
    public Guid Id { get; init; } = Guid.CreateVersion7();
    public Guid? UserId { get; set; }
    /// <summary>Signed micro-credits: positive grants a lot, negative debits.</summary>
    public long SignedAmountMicro { get; init; }
    public int? ValidityDays { get; init; }
    public Guid? LotId { get; init; }
    public required string Reason { get; init; }
    public required string Operator { get; init; }
}

/// <summary>HA-63, HA-83, RL-16: per-account daily barcode lookup count (count only, never barcode values).
/// Deleted with the account (HA-81).</summary>
internal sealed class AccountLookupCount : TrackedRow
{
    public Guid UserId { get; init; }
    public DateOnly Day { get; init; }
    public int Count { get; set; }
    /// <summary>SC-29: catalog searches that day; counts only, never the query.</summary>
    public int SearchCount { get; set; }
}

/// <summary>HA-64: bounded daily aggregate of hosted-AI requests rejected or paused by reason.</summary>
internal sealed class HostedAiPauseCount : TrackedRow
{
    public DateOnly Day { get; init; }
    public required string Reason { get; init; }
    public long Count { get; set; }
}
