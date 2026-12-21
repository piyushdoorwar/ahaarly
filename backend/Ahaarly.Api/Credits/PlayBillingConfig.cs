using System.Text.Json;
using Ahaarly.Api.Catalog;
using Google.Apis.Auth.OAuth2;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Credits;

/// <summary>BL-05, BL-46: what the VM configuration provides. Never holds or shows the key or the secret.</summary>
internal sealed record PlayBillingServiceStatus(
    bool KeySet,
    bool KeyReadable,
    string? ServiceAccountName,
    bool SecretSet,
    bool SecretValid,
    string? RtdnPushEmail,
    string RtdnAudience)
{
    /// <summary>BL-05: the key parses with a <c>client_email</c> and <c>private_key</c> and the secret decodes to
    /// at least 32 bytes.</summary>
    internal bool Configured => KeyReadable && SecretValid;

    /// <summary>BL-40: notifications are accepted only with a configured push email.</summary>
    internal bool NotificationsConfigured => RtdnPushEmail is not null;

    /// <summary>BL-55: what is missing when the service is not configured.</summary>
    internal IReadOnlyList<string> Missing
    {
        get
        {
            var missing = new List<string>();
            if (!KeySet) missing.Add("Service account key");
            else if (!KeyReadable) missing.Add("Key unreadable");
            if (!SecretValid) missing.Add("Billing secret");
            return missing;
        }
    }
}

/// <summary>BL-05, BL-46: reads <c>PlayBilling:ServiceAccountJson</c> and <c>PlayBilling:Secret</c> (secrets),
/// <c>PlayBilling:RtdnPushEmail</c> and <c>PlayBilling:RtdnAudience</c>. All optional (RL-07a).</summary>
internal sealed class PlayBillingServiceConfig(IConfiguration configuration)
{
    internal const string KeySetting = "PlayBilling:ServiceAccountJson";
    internal const string SecretSetting = "PlayBilling:Secret";
    internal const string RtdnEmailSetting = "PlayBilling:RtdnPushEmail";
    internal const string RtdnAudienceSetting = "PlayBilling:RtdnAudience";
    internal const string DefaultRtdnAudience = "https://ahaarly.com/api/play/rtdn";
    internal const string Scope = "https://www.googleapis.com/auth/androidpublisher";

    private readonly Lock _gate = new();
    private string? _parsedKeyRaw;
    private ParsedKey? _parsedKey;
    private string? _parsedSecretRaw;
    private ParsedSecret? _parsedSecret;

    private sealed class ParsedKey(bool readable, string? accountName, GoogleCredential? credential)
    {
        internal bool Readable { get; } = readable;
        internal string? AccountName { get; } = accountName;
        internal GoogleCredential? Credential { get; } = credential;
    }

    private sealed class ParsedSecret(byte[]? secret)
    {
        internal byte[]? Secret { get; } = secret;
        internal byte[]? RefKey { get; } = secret is null ? null : PlayBillingKeys.RefKey(secret);
        internal byte[]? TokenKey { get; } = secret is null ? null : PlayBillingKeys.TokenKey(secret);
    }

    internal PlayBillingServiceStatus Status
    {
        get
        {
            var raw = configuration[KeySetting];
            var keySet = !string.IsNullOrWhiteSpace(raw);
            var key = keySet ? Key(raw!) : null;
            var secretRaw = configuration[SecretSetting];
            var secretSet = !string.IsNullOrWhiteSpace(secretRaw);
            var secret = secretSet ? Secret(secretRaw!) : null;
            var email = configuration[RtdnEmailSetting]?.Trim();
            var audience = configuration[RtdnAudienceSetting]?.Trim();
            return new PlayBillingServiceStatus(keySet, key?.Readable == true, key?.AccountName, secretSet,
                secret?.Secret is not null, string.IsNullOrEmpty(email) ? null : email,
                string.IsNullOrEmpty(audience) ? DefaultRtdnAudience : audience);
        }
    }

    /// <summary>BL-46: the scoped Google credential, which caches its access token until shortly before it expires.</summary>
    internal GoogleCredential? Credential
    {
        get
        {
            var raw = configuration[KeySetting];
            return string.IsNullOrWhiteSpace(raw) ? null : Key(raw).Credential;
        }
    }

    /// <summary>BL-08: the account reference key, or null when the secret is missing or invalid.</summary>
    internal byte[]? RefKey => SecretValue()?.RefKey;

    /// <summary>BL-38: the token encryption key, or null when the secret is missing or invalid.</summary>
    internal byte[]? TokenKey => SecretValue()?.TokenKey;

    private ParsedSecret? SecretValue()
    {
        var raw = configuration[SecretSetting];
        return string.IsNullOrWhiteSpace(raw) ? null : Secret(raw);
    }

    private ParsedKey Key(string raw)
    {
        lock (_gate)
        {
            if (_parsedKey is not null && string.Equals(_parsedKeyRaw, raw, StringComparison.Ordinal))
                return _parsedKey;
            _parsedKey = ParseKey(raw);
            _parsedKeyRaw = raw;
            return _parsedKey;
        }
    }

    private ParsedSecret Secret(string raw)
    {
        lock (_gate)
        {
            if (_parsedSecret is not null && string.Equals(_parsedSecretRaw, raw, StringComparison.Ordinal))
                return _parsedSecret;
            _parsedSecret = new ParsedSecret(DecodeSecret(raw));
            _parsedSecretRaw = raw;
            return _parsedSecret;
        }
    }

    /// <summary>BL-05: at least 32 bytes, base64.</summary>
    internal static byte[]? DecodeSecret(string? raw)
    {
        if (string.IsNullOrWhiteSpace(raw))
            return null;
        try
        {
            var bytes = Convert.FromBase64String(raw.Trim());
            return bytes.Length >= PlayBillingKeys.MinSecretBytes ? bytes : null;
        }
        catch (FormatException)
        {
            return null;
        }
    }

    private static ParsedKey ParseKey(string raw)
    {
        string? accountName;
        try
        {
            using (var document = JsonDocument.Parse(raw))
            {
                var root = document.RootElement;
                if (root.ValueKind != JsonValueKind.Object ||
                    !root.TryGetProperty("client_email", out var email) || email.ValueKind != JsonValueKind.String ||
                    email.GetString() is not { } address || address.IndexOf('@', StringComparison.Ordinal) < 1 ||
                    !root.TryGetProperty("private_key", out var privateKey) || privateKey.ValueKind != JsonValueKind.String ||
                    string.IsNullOrEmpty(privateKey.GetString()))
                    return new ParsedKey(false, null, null);
                accountName = address[..address.IndexOf('@', StringComparison.Ordinal)];
            }
            var credential = CredentialFactory.FromJson<ServiceAccountCredential>(raw)
                .ToGoogleCredential()
                .CreateScoped(Scope);
            return new ParsedKey(true, accountName, credential);
        }
        catch (Exception)
        {
            // BL-46: an unreadable key is reported as such; the exception (which may quote the key) is dropped.
            return new ParsedKey(false, null, null);
        }
    }
}

/// <summary>BL-05, BL-60: one immutable version of the Play Billing admin settings.</summary>
internal sealed record PlayBillingSettingsSnapshot(
    int Version,
    string SellMode,
    IReadOnlyList<string> TesterEmails,
    int PurchaseWaitMs,
    DateTimeOffset EffectiveAt,
    string Operator,
    string Reason)
{
    internal const int DefaultPurchaseWaitMs = 2_000;

    /// <summary>BL-05 Defaults (version 1): selling off, no testers, 2,000 ms token wait.</summary>
    internal static PlayBillingSettingsVersion CreateInitialEntity(DateTimeOffset now) => new()
    {
        Version = 1,
        SellMode = PlayBillingModes.Off,
        TesterEmails = "",
        PurchaseWaitMs = DefaultPurchaseWaitMs,
        EffectiveAt = now,
        Operator = RowActor.System,
        Reason = "Initial Play Billing settings (BL-05).",
    };

    internal static PlayBillingSettingsSnapshot FromEntity(PlayBillingSettingsVersion row) => new(
        row.Version, row.SellMode, PlayBillingTesters.Split(row.TesterEmails), row.PurchaseWaitMs, row.EffectiveAt,
        row.Operator, row.Reason);
}

/// <summary>BL-05, BL-06: the settings in force and every pack table version (all small).</summary>
internal sealed class PlayBillingActive(PlayBillingSettingsSnapshot settings, IReadOnlyList<PlayPackTableSnapshot> packVersions)
{
    internal PlayBillingSettingsSnapshot Settings { get; } = settings;
    internal IReadOnlyList<PlayPackTableSnapshot> PackVersions { get; } = packVersions;
    internal PlayPackTableSnapshot ActivePackTable { get; } = PlayPackCatalog.Active(packVersions)
        ?? new PlayPackTableSnapshot(0, DateTimeOffset.MinValue, RowActor.System, "", []);
    internal IReadOnlyList<PlayPackSnapshot> OfferedPacks { get; } = PlayPackCatalog.Offered(packVersions);
    internal IReadOnlySet<string> KnownProductIds { get; } = PlayPackCatalog.KnownProductIds(packVersions);
    internal PlayPackSnapshot? ForGrant(string productId) => PlayPackCatalog.ForGrant(PackVersions, productId);

    internal static PlayPackTableSnapshot ToSnapshot(PlayPackTableVersion row) => new(
        row.Version, row.EffectiveAt, row.Operator, row.Reason,
        row.Packs.OrderBy(pack => pack.Position).ThenBy(pack => pack.ProductId, StringComparer.Ordinal)
            .Select(pack => new PlayPackSnapshot(pack.ProductId, pack.Credits, pack.ValidityDays, pack.Active)).ToArray());

    /// <summary>BL-06: version 1 is HA-51.</summary>
    internal static PlayPackTableVersion CreateInitialPackTable(DateTimeOffset now) => new()
    {
        Version = 1,
        EffectiveAt = now,
        Operator = RowActor.System,
        Reason = "Initial credit pack table (HA-51, BL-06).",
        Packs = PlayPackCatalog.Initial.Select((pack, index) => new PlayPack
        {
            PackTableVersion = 1,
            ProductId = pack.ProductId,
            Position = index,
            Credits = pack.Credits,
            ValidityDays = pack.ValidityDays,
            Active = pack.Active,
        }).ToList(),
    };
}

/// <summary>BL-05: caches the settings and pack tables for at most one minute, so a change applies well within
/// five minutes without a deployment.</summary>
internal sealed class PlayBillingSettingsCache(TimeProvider time)
{
    internal static readonly TimeSpan CacheTtl = TimeSpan.FromMinutes(1);
    private readonly SemaphoreSlim _mutex = new(1, 1);
    private PlayBillingActive? _current;
    private DateTimeOffset _expiresAt = DateTimeOffset.MinValue;

    internal void Invalidate() => _expiresAt = DateTimeOffset.MinValue;

    internal async Task<PlayBillingActive> GetAsync(CatalogDb db, CancellationToken cancellation)
    {
        var now = time.GetUtcNow();
        if (Volatile.Read(ref _current) is { } cached && now < _expiresAt)
            return cached;
        await _mutex.WaitAsync(cancellation);
        try
        {
            now = time.GetUtcNow();
            if (Volatile.Read(ref _current) is { } fresh && now < _expiresAt)
                return fresh;
            await EnsureSeededAsync(db, cancellation);
            var settings = await db.PlayBillingSettingsVersions.AsNoTracking()
                .OrderByDescending(row => row.Version).FirstAsync(cancellation);
            var tables = await db.PlayPackTableVersions.AsNoTracking().Include(row => row.Packs).ToListAsync(cancellation);
            var active = new PlayBillingActive(PlayBillingSettingsSnapshot.FromEntity(settings),
                tables.Select(PlayBillingActive.ToSnapshot).OrderBy(table => table.Version).ToArray());
            Volatile.Write(ref _current, active);
            _expiresAt = now + CacheTtl;
            return active;
        }
        finally
        {
            _mutex.Release();
        }
    }

    internal static async Task EnsureSeededAsync(CatalogDb db, CancellationToken cancellation)
    {
        if (!await db.PlayBillingSettingsVersions.AnyAsync(cancellation))
            await SeedAsync(db, () => db.PlayBillingSettingsVersions.Add(PlayBillingSettingsSnapshot.CreateInitialEntity(db.Now())),
                cancellation);
        if (!await db.PlayPackTableVersions.AnyAsync(cancellation))
            await SeedAsync(db, () => db.PlayPackTableVersions.Add(PlayBillingActive.CreateInitialPackTable(db.Now())),
                cancellation);
    }

    private static async Task SeedAsync(CatalogDb db, Action add, CancellationToken cancellation)
    {
        add();
        try
        {
            await db.SaveChangesAsync(cancellation);
        }
        catch (DbUpdateException)
        {
            // Another caller seeded version 1 first.
            db.ChangeTracker.Clear();
        }
    }
}

/// <summary>BL-43, BL-55: in-process state shown in admin: the pause after a 401, 403 or 429 from Google, the last
/// Google error and the count of refused notifications. Cleared by an API restart.</summary>
internal sealed class PlayBillingMonitor
{
    internal static readonly TimeSpan PauseAfterGoogleError = TimeSpan.FromMinutes(15);
    private readonly Lock _gate = new();
    private DateTimeOffset? _pausedUntil;
    private int? _lastErrorStatus;
    private DateTimeOffset? _lastErrorAt;
    private long _rejectedNotifications;

    internal long RejectedNotifications => Interlocked.Read(ref _rejectedNotifications);

    internal void CountRejectedNotification() => Interlocked.Increment(ref _rejectedNotifications);

    internal bool IsPaused(DateTimeOffset now)
    {
        lock (_gate)
            return _pausedUntil is { } until && now < until;
    }

    internal DateTimeOffset? PausedUntil(DateTimeOffset now)
    {
        lock (_gate)
            return _pausedUntil is { } until && now < until ? until : null;
    }

    internal (int? Status, DateTimeOffset? At) LastError
    {
        get
        {
            lock (_gate)
                return (_lastErrorStatus, _lastErrorAt);
        }
    }

    /// <summary>Records one Google answer (0 for none); a 401, 403 or 429 pauses every billing call for 15 minutes.
    /// A 404 or 410 is an answer about the token (BL-32), not a Google error.</summary>
    internal void Record(int status, DateTimeOffset at)
    {
        if (status is >= 200 and < 300 or 404 or 410)
            return;
        lock (_gate)
        {
            _lastErrorStatus = status;
            _lastErrorAt = at;
            if (status is 401 or 403 or 429)
                _pausedUntil = at + PauseAfterGoogleError;
        }
    }
}
