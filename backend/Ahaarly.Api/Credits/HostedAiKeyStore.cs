using System.Security.Cryptography;
using System.Text;
using Ahaarly.Api.Admin;
using Ahaarly.Api.Catalog;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Credits;

internal enum HostedKeySaveOutcome { Saved, NotConfigured, Rejected, Unavailable }

internal sealed record HostedKeyStatus(
    bool Configured,
    bool HasKey,
    DateTimeOffset? SetAt,
    string? SetBy,
    DateTimeOffset? LastUsedAt,
    string? LastError,
    DateTimeOffset? LastErrorAt,
    DateTimeOffset? RejectedAt);

/// <summary>HA-30, HA-31: manages the single production Anthropic key for hosted AI, sealed with
/// AES-256-GCM under <c>HostedAi:KeyEncryptionKey</c> and cached in memory for at most 5 minutes.</summary>
internal sealed class HostedAiKeyStore(IConfiguration configuration, TimeProvider time)
{
    internal const string NotConfiguredMessage = "Hosted AI key encryption is not configured.";
    private static readonly TimeSpan CacheTtl = TimeSpan.FromMinutes(5);
    private static readonly byte[] SealContext = Encoding.UTF8.GetBytes("ahaarly-hosted-ai-key:v1");
    private const int NonceSize = 12;
    private const int TagSize = 16;

    private readonly Lock _cacheLock = new();
    private string? _cachedKey;
    private bool _hasCachedState;
    private DateTimeOffset _cacheExpiresAt;

    internal byte[]? EncryptionKey
    {
        get
        {
            var raw = configuration["HostedAi:KeyEncryptionKey"];
            if (string.IsNullOrWhiteSpace(raw))
                return null;
            try
            {
                var bytes = Convert.FromBase64String(raw.Trim());
                return bytes.Length == 32 ? bytes : null;
            }
            catch (FormatException)
            {
                return null;
            }
        }
    }

    internal bool Configured => EncryptionKey is not null;

    internal void InvalidateCache()
    {
        lock (_cacheLock)
        {
            _cachedKey = null;
            _hasCachedState = false;
            _cacheExpiresAt = DateTimeOffset.MinValue;
        }
    }

    internal async Task<HostedKeyStatus> GetStatusAsync(CatalogDb db, CancellationToken cancellation)
    {
        var row = await db.HostedAiKeys.AsNoTracking()
            .SingleOrDefaultAsync(k => k.Id == HostedAiKey.SingletonId, cancellation);
        return row is null
            ? new HostedKeyStatus(Configured, false, null, null, null, null, null, null)
            : new HostedKeyStatus(Configured, true, row.SetAt, row.SetBy, row.LastUsedAt,
                row.LastError, row.LastErrorAt, row.RejectedAt);
    }

    /// <summary>HA-30, HA-31: returns the active decrypted key, or null when unset, unconfigured or rejected.</summary>
    internal async Task<string?> ReadActiveKeyAsync(CatalogDb db, CancellationToken cancellation)
    {
        if (EncryptionKey is not { } sealKey)
            return null;

        var now = time.GetUtcNow();
        lock (_cacheLock)
        {
            if (_hasCachedState && now < _cacheExpiresAt)
                return _cachedKey;
        }

        var row = await db.HostedAiKeys.AsNoTracking()
            .SingleOrDefaultAsync(k => k.Id == HostedAiKey.SingletonId, cancellation);
        string? opened = null;
        if (row is { RejectedAt: null })
            opened = Open(sealKey, row.Ciphertext);

        lock (_cacheLock)
        {
            _cachedKey = opened;
            _hasCachedState = true;
            _cacheExpiresAt = time.GetUtcNow() + CacheTtl;
        }
        return opened;
    }

    /// <summary>HA-30: validates the candidate key via an inexpensive authenticated check, seals it,
    /// audits the change without any key material, and drops the memory cache immediately.</summary>
    internal async Task<HostedKeySaveOutcome> SaveKeyAsync(
        CatalogDb db, IAnthropicGateway gateway, string operatorEmail, string candidate, string reason,
        CancellationToken cancellation)
    {
        if (EncryptionKey is not { } sealKey)
            return HostedKeySaveOutcome.NotConfigured;

        var check = await gateway.ListModelsAsync(candidate, cancellation);
        if (check.Outcome == KeyCheck.Rejected)
            return HostedKeySaveOutcome.Rejected;
        if (check.Outcome != KeyCheck.Ok)
            return HostedKeySaveOutcome.Unavailable;

        var now = db.Now();
        var ciphertext = Seal(sealKey, candidate);
        var row = await db.HostedAiKeys.SingleOrDefaultAsync(k => k.Id == HostedAiKey.SingletonId, cancellation);
        if (row is null)
        {
            db.HostedAiKeys.Add(new HostedAiKey
            {
                Id = HostedAiKey.SingletonId,
                Ciphertext = ciphertext,
                SetAt = now,
                SetBy = operatorEmail,
            });
        }
        else
        {
            row.Ciphertext = ciphertext;
            row.SetAt = now;
            row.SetBy = operatorEmail;
            row.RejectedAt = null;
            row.LastError = null;
            row.LastErrorAt = null;
        }

        db.Audit.Add(new CatalogAudit
        {
            Action = "hosted_ai_key_saved",
            Channel = "admin",
            Reason = reason,
        });
        await db.SaveChangesAsync(cancellation);
        InvalidateCache();
        return HostedKeySaveOutcome.Saved;
    }

    internal async Task<bool> RemoveKeyAsync(CatalogDb db, string reason, CancellationToken cancellation)
    {
        var row = await db.HostedAiKeys.SingleOrDefaultAsync(k => k.Id == HostedAiKey.SingletonId, cancellation);
        if (row is null)
            return false;

        db.HostedAiKeys.Remove(row);
        db.Audit.Add(new CatalogAudit
        {
            Action = "hosted_ai_key_removed",
            Channel = "admin",
            Reason = reason,
        });
        await db.SaveChangesAsync(cancellation);
        InvalidateCache();
        return true;
    }

    /// <summary>HA-31: when Anthropic answers 401 or 403, stop using the key immediately and record "Key rejected".</summary>
    internal async Task MarkRejectedAsync(CatalogDb db, CancellationToken cancellation)
    {
        InvalidateCache();
        var row = await db.HostedAiKeys.SingleOrDefaultAsync(k => k.Id == HostedAiKey.SingletonId, cancellation);
        if (row is null)
            return;

        var now = db.Now();
        row.RejectedAt = now;
        row.LastError = "Key rejected";
        row.LastErrorAt = now;
        await db.SaveChangesAsync(cancellation);
        InvalidateCache();
    }

    internal async Task RecordUsedAsync(CatalogDb db, CancellationToken cancellation)
    {
        var row = await db.HostedAiKeys.SingleOrDefaultAsync(k => k.Id == HostedAiKey.SingletonId, cancellation);
        if (row is null)
            return;
        row.LastUsedAt = db.Now();
        await db.SaveChangesAsync(cancellation);
    }

    internal async Task RecordErrorAsync(CatalogDb db, string safeError, CancellationToken cancellation)
    {
        var row = await db.HostedAiKeys.SingleOrDefaultAsync(k => k.Id == HostedAiKey.SingletonId, cancellation);
        if (row is null)
            return;
        row.LastError = safeError.Length <= 300 ? safeError : safeError[..300];
        row.LastErrorAt = db.Now();
        await db.SaveChangesAsync(cancellation);
    }

    internal static byte[] Seal(byte[] encryptionKey, string plaintext)
    {
        var plainBytes = Encoding.UTF8.GetBytes(plaintext);
        var nonce = RandomNumberGenerator.GetBytes(NonceSize);
        var tag = new byte[TagSize];
        var cipher = new byte[plainBytes.Length];
        using (var aes = new AesGcm(encryptionKey, TagSize))
            aes.Encrypt(nonce, plainBytes, cipher, tag, SealContext);
        CryptographicOperations.ZeroMemory(plainBytes);
        return [.. nonce, .. tag, .. cipher];
    }

    internal static string? Open(byte[] encryptionKey, byte[] sealedBytes)
    {
        if (sealedBytes.Length <= NonceSize + TagSize)
            return null;
        var plainBytes = new byte[sealedBytes.Length - NonceSize - TagSize];
        try
        {
            using var aes = new AesGcm(encryptionKey, TagSize);
            aes.Decrypt(
                sealedBytes.AsSpan(0, NonceSize),
                sealedBytes.AsSpan(NonceSize + TagSize),
                sealedBytes.AsSpan(NonceSize, TagSize),
                plainBytes,
                SealContext);
            return Encoding.UTF8.GetString(plainBytes);
        }
        catch (CryptographicException)
        {
            return null;
        }
        finally
        {
            CryptographicOperations.ZeroMemory(plainBytes);
        }
    }
}
