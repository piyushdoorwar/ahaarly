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
