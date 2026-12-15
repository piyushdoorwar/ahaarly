namespace Ahaarly.Api.Catalog;

/// <summary>AV-01: one operator's Anthropic key, stored only as AES-256-GCM ciphertext.</summary>
internal sealed class AdminAiKey : TrackedRow
{
    public required string Email { get; init; }
    public required byte[] Ciphertext { get; set; }
    public DateTimeOffset SetAt { get; set; }
    public DateTimeOffset? LastUsedAt { get; set; }
    public string? Model { get; set; }
    public bool ModelWebSearch { get; set; }
}

/// <summary>AV-11, AV-21: one AI check of one exact draft revision. It holds product data and
/// the validated result only, never the request or response bodies or the key.</summary>
internal sealed class AdminAiCheck : TrackedRow
{
    public Guid Id { get; init; } = Guid.CreateVersion7();
    public Guid DraftId { get; init; }
    public required string Barcode { get; init; }
    public required string Operator { get; init; }
    public DateTimeOffset CheckedAt { get; init; }
    public required string Model { get; init; }
    public long InputTokens { get; set; }
    public long OutputTokens { get; set; }
    public int Searches { get; set; }
    public decimal? CostEstimate { get; set; }
    /// <summary><c>pending</c>, <c>ok</c> or <c>failed</c>.</summary>
    public required string Outcome { get; set; }
    public string? Failure { get; set; }
    /// <summary>The validated flags, suggestions and identity as JSON (null when failed).</summary>
    public string? Result { get; set; }
    public int Dropped { get; set; }
    public DateTimeOffset? AppliedAt { get; set; }
    public int Applied { get; set; }
}
