using System.Data;
using System.Security.Cryptography;
using System.Text;
using Ahaarly.Api.Admin;
using Ahaarly.Api.Catalog;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Credits;

internal enum HostedKeySaveOutcome { Saved, NotConfigured, Rejected, Unavailable }

// A request retains the exact encrypted generation it was forwarded with. This type
// deliberately has no generated ToString containing the secret.
internal sealed class HostedAiCredential(string key, byte[] generation)
{
    internal string Key { get; } = key;
    internal byte[] Generation { get; } = generation;
}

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

    private readonly SemaphoreSlim _gate = new(1, 1);
    private HostedAiCredential? _cachedKey;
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

    // All cache fills and mutations hold the same gate. A read started before a
    // rotation cannot repopulate the cache after that rotation commits.
    private void InvalidateCache()
    {
        _cachedKey = null;
        _hasCachedState = false;
        _cacheExpiresAt = DateTimeOffset.MinValue;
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

    /// <summary>HA-30, HA-31: returns the active key and its encrypted generation, or null.</summary>
    internal async Task<HostedAiCredential?> ReadCredentialAsync(CatalogDb db, CancellationToken cancellation)
    {
        if (EncryptionKey is not { } sealKey)
            return null;

        await _gate.WaitAsync(cancellation);
        try
        {
            if (_hasCachedState && time.GetUtcNow() < _cacheExpiresAt)
                return _cachedKey;

            var row = await db.HostedAiKeys.AsNoTracking()
                .SingleOrDefaultAsync(k => k.Id == HostedAiKey.SingletonId, cancellation);
            _cachedKey = row is { RejectedAt: null } && Open(sealKey, row.Ciphertext) is { } key
                ? new HostedAiCredential(key, SHA256.HashData(row.Ciphertext)) : null;
            _hasCachedState = true;
            _cacheExpiresAt = time.GetUtcNow() + CacheTtl;
            return _cachedKey;
        }
        finally
        {
            _gate.Release();
        }
    }

    internal async Task<string?> ReadActiveKeyAsync(CatalogDb db, CancellationToken cancellation) =>
        (await ReadCredentialAsync(db, cancellation))?.Key;

    /// <summary>HA-30: validate before storing, atomically audit, and invalidate after commit.</summary>
    internal async Task<HostedKeySaveOutcome> SaveKeyAsync(
        CatalogDb db, IAnthropicGateway gateway, string operatorEmail, string candidate, string reason,
        CancellationToken cancellation)
    {
        if (EncryptionKey is not { } sealKey)
            return HostedKeySaveOutcome.NotConfigured;

        var check = await gateway.CheckHostedKeyAsync(candidate, cancellation);
        if (check == KeyCheck.Rejected)
            return HostedKeySaveOutcome.Rejected;
        if (check != KeyCheck.Ok)
            return HostedKeySaveOutcome.Unavailable;

        return await MutateAsync(db, row =>
        {
            var now = db.Now();
            var ciphertext = Seal(sealKey, candidate);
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
                row.LastUsedAt = null;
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
            return HostedKeySaveOutcome.Saved;
        }, invalidate: true, cancellation);
    }

    internal Task<bool> RemoveKeyAsync(CatalogDb db, string reason, CancellationToken cancellation) =>
        MutateAsync(db, row =>
        {
            if (row is null)
                return false;
            db.HostedAiKeys.Remove(row);
            db.Audit.Add(new CatalogAudit
            {
                Action = "hosted_ai_key_removed",
                Channel = "admin",
                Reason = reason,
            });
            return true;
        }, invalidate: true, cancellation);

    /// <summary>HA-31: reject only the credential actually used by the failing request.</summary>
    internal Task MarkRejectedAsync(CatalogDb db, HostedAiCredential used, CancellationToken cancellation) =>
        RecordAsync(db, used, row =>
        {
            row.RejectedAt = db.Now();
            row.LastError = "Key rejected";
            row.LastErrorAt = row.RejectedAt;
        }, invalidate: true, cancellation);

    internal Task RecordUsedAsync(CatalogDb db, HostedAiCredential used, CancellationToken cancellation) =>
        RecordAsync(db, used, row => row.LastUsedAt = db.Now(), invalidate: false, cancellation);

    internal Task RecordErrorAsync(CatalogDb db, HostedAiCredential used, string safeError, CancellationToken cancellation) =>
        RecordAsync(db, used, row =>
        {
            // A parallel non-auth error must not overwrite the rejection diagnosis.
            if (row.RejectedAt is not null)
                return;
            row.LastError = safeError.Length <= 300 ? safeError : safeError[..300];
            row.LastErrorAt = db.Now();
        }, invalidate: false, cancellation);

    private Task RecordAsync(CatalogDb db, HostedAiCredential used, Action<HostedAiKey> change,
        bool invalidate, CancellationToken cancellation) =>
        MutateAsync(db, row =>
        {
            if (row is not null &&
                CryptographicOperations.FixedTimeEquals(used.Generation, SHA256.HashData(row.Ciphertext)))
                change(row);
            return true;
        }, invalidate, cancellation);

    private async Task<T> MutateAsync<T>(CatalogDb db, Func<HostedAiKey?, T> change,
        bool invalidate, CancellationToken cancellation)
    {
        await _gate.WaitAsync(cancellation);
        try
        {
            await using var tx = await db.Database.BeginTransactionAsync(IsolationLevel.ReadCommitted, cancellation);
            // Serialize across origin processes too, including creation when no singleton row exists.
            if (db.Database.IsNpgsql())
                await db.Database.ExecuteSqlRawAsync("SELECT pg_advisory_xact_lock(24, 30)", cancellation);
            if (db.HostedAiKeys.Local.SingleOrDefault(k => k.Id == HostedAiKey.SingletonId) is { } tracked)
                await db.Entry(tracked).ReloadAsync(cancellation);
            var row = await db.HostedAiKeys.SingleOrDefaultAsync(k => k.Id == HostedAiKey.SingletonId, cancellation);
            var result = change(row);
            await db.SaveChangesAsync(cancellation);
            await tx.CommitAsync(cancellation);
            if (invalidate)
                InvalidateCache();
            return result;
        }
        finally
        {
            _gate.Release();
        }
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
