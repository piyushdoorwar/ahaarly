using System.Text.Json;
using System.Text.RegularExpressions;
using Ahaarly.Api.Catalog;
using Google.Apis.Auth.OAuth2;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Credits;

internal enum PlayIntegrityEffectiveState
{
    Off,
    NotConfigured,
    Logging,
}

internal static class PlayIntegrityModes
{
    internal const string Log = "log";
    internal const string Off = "off";
}

/// <summary>PI-05: one immutable version of the Play Integrity admin settings.</summary>
internal sealed record PlayIntegritySettingsSnapshot(
    int Version,
    string Mode,
    int PerAccountDailyDecodes,
    int ServiceDailyDecodes,
    int AiWaitMs,
    int VoucherWaitMs,
    DateTimeOffset EffectiveAt,
    string Operator,
    string Reason)
{
    internal bool IsLogging => Mode == PlayIntegrityModes.Log;

    /// <summary>PI-05 Defaults (version 1).</summary>
    internal static PlayIntegritySettingsVersion CreateInitialEntity(DateTimeOffset now) => new()
    {
        Version = 1,
        Mode = PlayIntegrityModes.Log,
        PerAccountDailyDecodes = 100,
        ServiceDailyDecodes = 8_000,
        AiWaitMs = 800,
        VoucherWaitMs = 2_000,
        EffectiveAt = now,
        Operator = RowActor.System,
        Reason = "Initial Play Integrity settings (PI-05).",
    };

    internal static PlayIntegritySettingsSnapshot FromEntity(PlayIntegritySettingsVersion row) => new(
        row.Version, row.Mode, row.PerAccountDailyDecodes, row.ServiceDailyDecodes, row.AiWaitMs,
        row.VoucherWaitMs, row.EffectiveAt, row.Operator, row.Reason);
}

/// <summary>PI-05: caches the active settings for at most one minute, so a change applies well within
/// five minutes without a deployment. The capture path reads only <see cref="CaptureEnabled"/>.</summary>
internal sealed class PlayIntegritySettingsCache(TimeProvider time)
{
    internal static readonly TimeSpan CacheTtl = TimeSpan.FromMinutes(1);
    private readonly SemaphoreSlim _mutex = new(1, 1);
    private PlayIntegritySettingsSnapshot? _current;
    private DateTimeOffset _expiresAt = DateTimeOffset.MinValue;

    /// <summary>The last loaded settings, or null before the first load.</summary>
    internal PlayIntegritySettingsSnapshot? Current => Volatile.Read(ref _current);

    /// <summary>PI-20: no database call. Before the first load the default mode (<c>log</c>) applies; the
    /// worker checks the loaded mode again before it stores anything.</summary>
    internal bool CaptureEnabled => Current?.Mode != PlayIntegrityModes.Off;

    internal void Invalidate() => _expiresAt = DateTimeOffset.MinValue;

    internal async Task<PlayIntegritySettingsSnapshot> GetAsync(CatalogDb db, CancellationToken cancellation)
    {
        var now = time.GetUtcNow();
        if (Current is { } cached && now < _expiresAt)
            return cached;
        await _mutex.WaitAsync(cancellation);
        try
        {
            now = time.GetUtcNow();
            if (Current is { } fresh && now < _expiresAt)
                return fresh;
            var row = await LatestAsync(db, cancellation);
            if (row is null)
            {
                await EnsureSeededAsync(db, cancellation);
                row = await LatestAsync(db, cancellation)
                    ?? throw new InvalidOperationException("Play Integrity settings were not seeded.");
            }
            var snapshot = PlayIntegritySettingsSnapshot.FromEntity(row);
            Volatile.Write(ref _current, snapshot);
            _expiresAt = now + CacheTtl;
            return snapshot;
        }
        finally
        {
            _mutex.Release();
        }
    }

    private static Task<PlayIntegritySettingsVersion?> LatestAsync(CatalogDb db, CancellationToken cancellation) =>
        db.PlayIntegritySettingsVersions.AsNoTracking().OrderByDescending(s => s.Version).FirstOrDefaultAsync(cancellation);

    internal static async Task EnsureSeededAsync(CatalogDb db, CancellationToken cancellation)
    {
        if (await db.PlayIntegritySettingsVersions.AnyAsync(cancellation))
            return;
        db.PlayIntegritySettingsVersions.Add(PlayIntegritySettingsSnapshot.CreateInitialEntity(db.Now()));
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

/// <summary>PI-05, PI-26: what the VM configuration provides. Never holds or shows the key itself.</summary>
internal sealed record PlayIntegrityServiceStatus(
    bool KeySet,
    bool KeyReadable,
    string? ServiceAccountName,
    bool ProjectNumberSet,
    string? CloudProjectNumber)
{
    /// <summary>PI-05: both VM values present, the key readable and the project number 1 to 18 digits with no leading zero.</summary>
    internal bool Configured => KeyReadable && CloudProjectNumber is not null;

    /// <summary>PI-30: what is missing when the service is not configured.</summary>
    internal IReadOnlyList<string> Missing
    {
        get
        {
            var missing = new List<string>();
            if (!KeySet) missing.Add("Service account key");
            else if (!KeyReadable) missing.Add("Key unreadable");
            if (CloudProjectNumber is null) missing.Add("Cloud project number");
            return missing;
        }
    }
}

/// <summary>PI-05, PI-26: reads <c>PlayIntegrity:ServiceAccountJson</c> (secret) and
/// <c>PlayIntegrity:CloudProjectNumber</c> from configuration.</summary>
internal sealed partial class PlayIntegrityServiceConfig(IConfiguration configuration)
{
    internal const string KeySetting = "PlayIntegrity:ServiceAccountJson";
    internal const string ProjectSetting = "PlayIntegrity:CloudProjectNumber";

    private readonly Lock _gate = new();
    private string? _parsedRaw;
    private ParsedKey? _parsed;

    [GeneratedRegex(@"\A[1-9][0-9]{0,17}\z", RegexOptions.CultureInvariant)]
    private static partial Regex ProjectNumberPattern();

    private sealed class ParsedKey(bool readable, string? accountName, GoogleCredential? credential)
    {
        internal bool Readable { get; } = readable;
        internal string? AccountName { get; } = accountName;
        internal GoogleCredential? Credential { get; } = credential;
    }

    internal static PlayIntegrityEffectiveState Effective(string mode, bool configured) =>
        mode == PlayIntegrityModes.Off ? PlayIntegrityEffectiveState.Off
        : configured ? PlayIntegrityEffectiveState.Logging
        : PlayIntegrityEffectiveState.NotConfigured;

    internal PlayIntegrityServiceStatus Status
    {
        get
        {
            var raw = configuration[KeySetting];
            var keySet = !string.IsNullOrWhiteSpace(raw);
            var key = keySet ? Parse(raw!) : null;
            var project = configuration[ProjectSetting]?.Trim();
            var projectSet = !string.IsNullOrEmpty(project);
            var validProject = projectSet && ProjectNumberPattern().IsMatch(project!) ? project : null;
            return new PlayIntegrityServiceStatus(keySet, key?.Readable == true, key?.AccountName, projectSet, validProject);
        }
    }

    /// <summary>PI-26: the scoped Google credential for the configured key, or null. Google's credential
    /// caches its access token until shortly before it expires.</summary>
    internal GoogleCredential? Credential
    {
        get
        {
            var raw = configuration[KeySetting];
            return string.IsNullOrWhiteSpace(raw) ? null : Parse(raw).Credential;
        }
    }

    private ParsedKey Parse(string raw)
    {
        lock (_gate)
        {
            if (_parsed is not null && string.Equals(_parsedRaw, raw, StringComparison.Ordinal))
                return _parsed;
            _parsed = ParseKey(raw);
            _parsedRaw = raw;
            return _parsed;
        }
    }

    private static ParsedKey ParseKey(string raw)
    {
        string? accountName = null;
        try
        {
            using (var document = JsonDocument.Parse(raw))
            {
                if (document.RootElement.ValueKind != JsonValueKind.Object ||
                    !document.RootElement.TryGetProperty("client_email", out var email) ||
                    email.ValueKind != JsonValueKind.String ||
                    email.GetString() is not { } address || address.IndexOf('@', StringComparison.Ordinal) < 1)
                    return new ParsedKey(false, null, null);
                accountName = address[..address.IndexOf('@', StringComparison.Ordinal)];
            }
            var credential = CredentialFactory.FromJson<ServiceAccountCredential>(raw)
                .ToGoogleCredential()
                .CreateScoped(GooglePlayIntegrityDecoder.Scope);
            return new ParsedKey(true, accountName, credential);
        }
        catch (Exception)
        {
            // PI-26: an unreadable key is reported as such; the exception (which may quote the key) is dropped.
            return new ParsedKey(false, null, null);
        }
    }
}
