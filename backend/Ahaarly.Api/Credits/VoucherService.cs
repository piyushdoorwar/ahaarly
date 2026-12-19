using System.Collections.Concurrent;
using System.Data;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using Ahaarly.Api.Catalog;
using Ahaarly.Api.Operations;
using Microsoft.EntityFrameworkCore;
using Npgsql;

namespace Ahaarly.Api.Credits;

internal enum VoucherCreateOutcome { Created, NotConfigured, InvalidInput }
internal enum VoucherRevokeOutcome { Revoked, NotFound, AlreadyRevoked, FullyRedeemed, InvalidReason }
internal enum VoucherRedeemOutcome { Redeemed, TermsRequired, RateLimited, Invalid, ServiceUnavailable }

internal sealed record VoucherCreateResult(
    VoucherCreateOutcome Outcome,
    CreditVoucher? Voucher = null,
    string? FormattedCode = null,
    string? Error = null);

internal sealed record VoucherRedeemResult(
    VoucherRedeemOutcome Outcome,
    int CreditsAdded = 0,
    long CreditsAddedMicro = 0,
    DateTimeOffset? ExpiresAt = null,
    long BalanceMicro = 0,
    long DebtRepaidMicro = 0,
    string? CurrentTermsVersion = null,
    int? RetryAfterSeconds = null);

/// <summary>HA-48: a voucher assigned to the signed-in account's email that it can redeem now. Never holds the code.</summary>
internal sealed record WaitingVoucher(Guid Id, int Credits, int ValidityDays, DateTimeOffset RedeemBy, string CodeLast4);

internal sealed record VoucherPrefixFailureStat(
    string Prefix,
    int FailuresLastHour,
    long TotalFailures,
    string LastReason,
    DateTimeOffset LastFailedAt);

/// <summary>HA-42: tracks per-account (5/hr) and per-IP (20/hr) failed voucher redemptions,
/// counts failures per prefix for admin, and alerts on failure spikes.</summary>
internal sealed class VoucherAbuseTracker(TimeProvider time, TelemetryReporter telemetry)
{
    internal const int MaxAccountFailuresPerHour = 5;
    internal const int MaxIpFailuresPerHour = 20;
    private const int SpikeThresholdPerHour = 15;
    private const int PrefixSpikeThresholdPerHour = 8;
    private static readonly TimeSpan Window = TimeSpan.FromHours(1);

    private readonly Lock _sync = new();
    private readonly Dictionary<Guid, List<DateTimeOffset>> _accountFailures = [];
    private readonly Dictionary<string, List<DateTimeOffset>> _ipFailures = new(StringComparer.Ordinal);
    private readonly Dictionary<string, PrefixBucket> _prefixBuckets = new(StringComparer.Ordinal);
    private readonly List<DateTimeOffset> _globalFailures = [];
    private DateTimeOffset _lastSpikeAlertAt = DateTimeOffset.MinValue;

    private sealed class PrefixBucket
    {
        public List<DateTimeOffset> Recent { get; } = [];
        public long Total { get; set; }
        public string LastReason { get; set; } = "";
        public DateTimeOffset LastAt { get; set; }
    }

    internal int? CheckRetryAfterSeconds(Guid userId, string clientIp)
    {
        var now = time.GetUtcNow();
        var cutoff = now - Window;
        lock (_sync)
        {
            int? retry = null;
            if (_accountFailures.TryGetValue(userId, out var accList))
            {
                Prune(accList, cutoff);
                if (accList.Count >= MaxAccountFailuresPerHour)
                    retry = SecondsUntil(accList[0] + Window, now);
            }

            if (_ipFailures.TryGetValue(clientIp, out var ipList))
            {
                Prune(ipList, cutoff);
                if (ipList.Count >= MaxIpFailuresPerHour)
                {
                    var ipRetry = SecondsUntil(ipList[0] + Window, now);
                    retry = retry is { } existing ? Math.Max(existing, ipRetry) : ipRetry;
                }
            }

            return retry;
        }
    }

    internal void RecordFailure(Guid userId, string clientIp, string prefix, string specificReason)
    {
        var now = time.GetUtcNow();
        var cutoff = now - Window;
        var shouldAlert = false;

        lock (_sync)
        {
            if (!_accountFailures.TryGetValue(userId, out var accList))
            {
                if (_accountFailures.Count >= 10_000)
                    EvictEmpty(_accountFailures, cutoff);
                accList = [];
                _accountFailures[userId] = accList;
            }
            Prune(accList, cutoff);
            accList.Add(now);

            if (!_ipFailures.TryGetValue(clientIp, out var ipList))
            {
                if (_ipFailures.Count >= 10_000)
                    EvictEmpty(_ipFailures, cutoff);
                ipList = [];
                _ipFailures[clientIp] = ipList;
            }
            Prune(ipList, cutoff);
            ipList.Add(now);

            if (!_prefixBuckets.TryGetValue(prefix, out var bucket))
            {
                if (_prefixBuckets.Count >= 4_096)
                    EvictStalePrefixes(cutoff);
                bucket = new PrefixBucket();
                _prefixBuckets[prefix] = bucket;
            }
            Prune(bucket.Recent, cutoff);
            bucket.Recent.Add(now);
            bucket.Total += 1;
            bucket.LastReason = specificReason;
            bucket.LastAt = now;

            Prune(_globalFailures, cutoff);
            _globalFailures.Add(now);

            if ((_globalFailures.Count >= SpikeThresholdPerHour || bucket.Recent.Count >= PrefixSpikeThresholdPerHour) &&
                now - _lastSpikeAlertAt >= Window)
            {
                _lastSpikeAlertAt = now;
                shouldAlert = true;
            }
        }

        if (shouldAlert)
            telemetry.RecordVoucherFailureSpike();
    }

    internal IReadOnlyList<VoucherPrefixFailureStat> GetPrefixStats()
    {
        var cutoff = time.GetUtcNow() - Window;
        lock (_sync)
        {
            var list = new List<VoucherPrefixFailureStat>(_prefixBuckets.Count);
            foreach (var (prefix, bucket) in _prefixBuckets)
            {
                Prune(bucket.Recent, cutoff);
                list.Add(new VoucherPrefixFailureStat(
                    prefix, bucket.Recent.Count, bucket.Total, bucket.LastReason, bucket.LastAt));
            }
            return list
                .OrderByDescending(s => s.FailuresLastHour)
                .ThenByDescending(s => s.TotalFailures)
                .ThenBy(s => s.Prefix, StringComparer.Ordinal)
                .Take(100)
                .ToArray();
        }
    }

    private static void Prune(List<DateTimeOffset> timestamps, DateTimeOffset cutoff) =>
        timestamps.RemoveAll(t => t <= cutoff);

    private static int SecondsUntil(DateTimeOffset target, DateTimeOffset now) =>
        Math.Max(1, (int)Math.Ceiling((target - now).TotalSeconds));

    private static void EvictEmpty<TKey>(Dictionary<TKey, List<DateTimeOffset>> map, DateTimeOffset cutoff)
        where TKey : notnull
    {
        var keys = map.Keys.ToList();
        foreach (var k in keys)
        {
            Prune(map[k], cutoff);
            if (map[k].Count == 0)
                map.Remove(k);
        }
    }

    private void EvictStalePrefixes(DateTimeOffset cutoff)
    {
        var stale = _prefixBuckets
            .Where(kv => kv.Value.LastAt <= cutoff)
            .Select(kv => kv.Key)
            .ToList();
        foreach (var k in stale)
            _prefixBuckets.Remove(k);
    }
}

/// <summary>HA-40..HA-43, HA-82: voucher creation, Crockford base32 formatting, HMAC hashing,
/// revocation, and transactional redemption with Terms gate.</summary>
internal sealed class VoucherService(
    IConfiguration configuration,
    CreditsLedger ledger,
    VoucherAbuseTracker abuseTracker)
{
    internal const string GenericRedeemErrorMessage = "This code can't be used";
    internal const string DefaultTermsVersion = "2026-12-19";
    private const string CrockfordAlphabet = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";
    private readonly SemaphoreSlim _redeemGate = new(1, 1);

    internal string CurrentTermsVersion
    {
        get
        {
            var configured = configuration["HostedAi:TermsVersion"]?.Trim();
            return !string.IsNullOrEmpty(configured) ? configured : DefaultTermsVersion;
        }
    }

    internal byte[]? VoucherPepper
    {
        get
        {
            var raw = configuration["HostedAi:VoucherPepper"];
            if (string.IsNullOrWhiteSpace(raw))
                return null;
            var trimmed = raw.Trim();
            try
            {
                var decoded = Convert.FromBase64String(trimmed);
                if (decoded.Length >= 16)
                    return decoded;
            }
            catch (FormatException)
            {
            }
            var utf8 = Encoding.UTF8.GetBytes(trimmed);
            return utf8.Length >= 16 ? utf8 : null;
        }
    }

    internal bool Configured => VoucherPepper is not null;

    /// <summary>HA-40: generates <c>AHRL-XXXX-XXXX-XXXX</c> (12 CSPRNG Crockford base32 chars = 60 bits, 16 chars in all).</summary>
    internal static (string Formatted, string Normalized, string Last4) GenerateCode()
    {
        Span<char> randomChars = stackalloc char[12];
        for (var i = 0; i < randomChars.Length; i++)
            randomChars[i] = CrockfordAlphabet[RandomNumberGenerator.GetInt32(CrockfordAlphabet.Length)];

        var g1 = new string(randomChars[..4]);
        var g2 = new string(randomChars.Slice(4, 4));
        var g3 = new string(randomChars.Slice(8, 4));
        var formatted = $"AHRL-{g1}-{g2}-{g3}";
        var normalized = $"AHRL{g1}{g2}{g3}";
        return (formatted, normalized, g3);
    }

    /// <summary>HA-40: normalises user input ignoring case, spaces and dashes; returns null if malformed.</summary>
    internal static string? NormalizeCode(string? raw)
    {
        if (string.IsNullOrWhiteSpace(raw))
            return null;

        var sb = new StringBuilder(16);
        foreach (var ch in raw)
        {
            if (ch is ' ' or '\t' or '-')
                continue;
            if (sb.Length >= 20)
                return null;
            sb.Append(char.ToUpperInvariant(ch));
        }

        if (sb.Length != 16)
            return null;
        if (sb[0] != 'A' || sb[1] != 'H' || sb[2] != 'R' || sb[3] != 'L')
            return null;

        for (var i = 4; i < 16; i++)
        {
            if (!CrockfordAlphabet.Contains(sb[i]))
                return null;
        }

        return sb.ToString();
    }

    /// <summary>HA-42: extracts a bounded non-secret prefix (<c>AHRL-XXXX</c> or <c>INVALID</c>) for admin failure counts.</summary>
    internal static string ExtractSafePrefix(string? raw)
    {
        if (string.IsNullOrWhiteSpace(raw))
            return "INVALID";

        var cleaned = new StringBuilder(12);
        foreach (var ch in raw)
        {
            if (ch is ' ' or '\t' or '-')
                continue;
            if (!char.IsAsciiLetterOrDigit(ch))
                return "INVALID";
            cleaned.Append(char.ToUpperInvariant(ch));
            if (cleaned.Length >= 8)
                break;
        }

        var s = cleaned.ToString();
        return s.Length >= 8 && s.StartsWith("AHRL", StringComparison.Ordinal)
            ? "AHRL-" + s[4..8]
            : "INVALID";
    }

    internal const int MaxAssignedEmailLength = 254;
    internal const string AssignedPrefix = "ASSIGNED";
    internal const int MaxWaitingVouchers = 10;

    /// <summary>HA-45: trims and lower-cases an email (no Gmail dot or plus folding); null when it is not a plausible address.</summary>
    internal static string? NormalizeEmail(string? raw)
    {
        if (string.IsNullOrWhiteSpace(raw))
            return null;
        var email = raw.Trim().ToLowerInvariant();
        if (email.Length > MaxAssignedEmailLength || email.Any(char.IsWhiteSpace))
            return null;
        var at = email.IndexOf('@');
        if (at <= 0 || at != email.LastIndexOf('@'))
            return null;
        var domain = email[(at + 1)..];
        var dot = domain.IndexOf('.');
        return dot > 0 && dot < domain.Length - 1 ? email : null;
    }

    /// <summary>HA-46: vouchers assigned to the account's sign-in email that are active and not yet redeemed by it.</summary>
    internal static async Task<IReadOnlyList<WaitingVoucher>> ListWaitingAsync(
        CatalogDb db, Guid userId, DateTimeOffset now, CancellationToken cancellation)
    {
        var rawEmail = await db.Users.AsNoTracking().Where(u => u.Id == userId)
            .Select(u => u.Email).SingleOrDefaultAsync(cancellation);
        if (NormalizeEmail(rawEmail) is not { } email)
            return [];

        var candidates = await db.CreditVouchers.AsNoTracking()
            .Where(v => v.AssignedEmail == email && v.RevokedAt == null && v.RedemptionCount < v.MaxRedemptions)
            .ToListAsync(cancellation);
        if (candidates.Count == 0)
            return [];
        var ids = candidates.Select(v => v.Id).ToArray();
        var redeemed = await db.VoucherRedemptions.AsNoTracking()
            .Where(r => r.UserId == userId && ids.Contains(r.VoucherId))
            .Select(r => r.VoucherId).ToListAsync(cancellation);
        // SQLite (tests) cannot compare a DateTimeOffset, so the redeem-by check runs in memory.
        return candidates
            .Where(v => v.RedeemBy > now && !redeemed.Contains(v.Id))
            .OrderBy(v => v.RedeemBy).ThenBy(v => v.Id)
            .Take(MaxWaitingVouchers)
            .Select(v => new WaitingVoucher(v.Id, v.Credits, v.ValidityDays, v.RedeemBy, v.CodeLast4))
            .ToArray();
    }

    /// <summary>HA-49: on account deletion an assigned voucher loses the address; an unredeemed one is revoked.</summary>
    internal static async Task ReleaseAssignedOnAccountDeletionInTxAsync(
        CatalogDb db, string? accountEmail, DateTimeOffset now, CancellationToken cancellation)
    {
        if (NormalizeEmail(accountEmail) is not { } email)
            return;
        var assigned = await db.CreditVouchers.Where(v => v.AssignedEmail == email).ToListAsync(cancellation);
        foreach (var voucher in assigned)
        {
            voucher.AssignedEmail = null;
            if (voucher.RevokedAt is null && voucher.RedemptionCount < voucher.MaxRedemptions)
            {
                voucher.RevokedAt = now;
                voucher.RevokedBy = RowActor.System;
                voucher.RevokeReason = "Assigned account deleted";
                db.Audit.Add(new CatalogAudit
                {
                    Action = "voucher_revoked",
                    Channel = RowActor.System,
                    Reason = "Assigned account deleted",
                    After = JsonSerializer.Serialize(new { voucherId = voucher.Id, last4 = voucher.CodeLast4, assigned = true }),
                });
            }
        }
    }

    internal static string HashNormalizedCode(byte[] pepper, string normalizedCode) =>
        Convert.ToHexStringLower(HMACSHA256.HashData(pepper, Encoding.UTF8.GetBytes(normalizedCode)));

    internal async Task<VoucherCreateResult> CreateAsync(
        CatalogDb db,
        string operatorEmail,
        int credits,
        int validityDays,
        DateTimeOffset? redeemBy,
        int maxRedemptions,
        string? note,
        CancellationToken cancellation,
        string? assignedEmail = null)
    {
        if (VoucherPepper is not { } pepper)
            return new VoucherCreateResult(VoucherCreateOutcome.NotConfigured, Error: "HostedAi:VoucherPepper is not configured.");

        // HA-45: an optional email makes the voucher wait in that account's app; it is single-use.
        string? normalizedEmail = null;
        if (!string.IsNullOrWhiteSpace(assignedEmail))
        {
            normalizedEmail = NormalizeEmail(assignedEmail);
            if (normalizedEmail is null)
                return new VoucherCreateResult(VoucherCreateOutcome.InvalidInput, Error: "Enter a valid email address to assign the voucher to.");
            if (maxRedemptions != 1)
                return new VoucherCreateResult(VoucherCreateOutcome.InvalidInput, Error: "A voucher assigned to an email can be redeemed once.");
        }

        if (credits is < 1 or > 1_000)
            return new VoucherCreateResult(VoucherCreateOutcome.InvalidInput, Error: "Credits must be between 1 and 1,000.");
        if (validityDays is not (30 or 60))
            return new VoucherCreateResult(VoucherCreateOutcome.InvalidInput, Error: "Validity must be 30 or 60 days.");
        if (maxRedemptions is < 1 or > 10_000)
            return new VoucherCreateResult(VoucherCreateOutcome.InvalidInput, Error: "Maximum redemptions must be between 1 and 10,000.");

        var trimmedNote = string.IsNullOrWhiteSpace(note) ? null : note.Trim();
        if (trimmedNote is { Length: > 500 })
            return new VoucherCreateResult(VoucherCreateOutcome.InvalidInput, Error: "Note must be at most 500 characters.");

        var now = db.Now();
        var effectiveRedeemBy = (redeemBy ?? CreditsUnits.LotExpiry(now, 90)).ToUniversalTime();
        if (effectiveRedeemBy <= now)
            return new VoucherCreateResult(VoucherCreateOutcome.InvalidInput, Error: "Redeem-by date must be in the future.");

        var (formatted, normalized, last4) = GenerateCode();
        var hash = HashNormalizedCode(pepper, normalized);

        var voucher = new CreditVoucher
        {
            CodeHash = hash,
            CodeLast4 = last4,
            Credits = credits,
            ValidityDays = validityDays,
            RedeemBy = effectiveRedeemBy,
            MaxRedemptions = maxRedemptions,
            RedemptionCount = 0,
            Note = trimmedNote,
            AssignedEmail = normalizedEmail,
        };
        db.CreditVouchers.Add(voucher);
        db.Audit.Add(new CatalogAudit
        {
            Action = "voucher_created",
            Channel = "admin",
            Reason = trimmedNote ?? "Voucher created",
            After = JsonSerializer.Serialize(new
            {
                voucherId = voucher.Id,
                last4,
                credits,
                validityDays,
                redeemBy = effectiveRedeemBy,
                maxRedemptions,
                // HA-49: the audit records that the voucher is assigned, never the address.
                assigned = normalizedEmail is not null,
            }),
        });
        await db.SaveChangesAsync(cancellation);
        return new VoucherCreateResult(VoucherCreateOutcome.Created, voucher, formatted);
    }

    internal async Task<VoucherRevokeOutcome> RevokeAsync(
        CatalogDb db,
        Guid voucherId,
        string operatorEmail,
        string? reason,
        CancellationToken cancellation)
    {
        var trimmedReason = reason?.Trim();
        if (string.IsNullOrEmpty(trimmedReason) || trimmedReason.Length > 500)
            return VoucherRevokeOutcome.InvalidReason;

        // Serialize against redemption locally and take the same voucher row lock on PostgreSQL.
        await _redeemGate.WaitAsync(cancellation);
        try
        {
            await using var tx = await db.Database.BeginTransactionAsync(IsolationLevel.ReadCommitted, cancellation);
            var voucher = db.Database.IsNpgsql()
                ? await db.CreditVouchers.FromSqlInterpolated(
                    $"SELECT * FROM credits.vouchers WHERE \"Id\" = {voucherId} FOR UPDATE")
                    .SingleOrDefaultAsync(cancellation)
                : await db.CreditVouchers.SingleOrDefaultAsync(v => v.Id == voucherId, cancellation);
            if (voucher is null)
                return VoucherRevokeOutcome.NotFound;
            if (voucher.RevokedAt is not null)
                return VoucherRevokeOutcome.AlreadyRevoked;
            if (voucher.RedemptionCount >= voucher.MaxRedemptions)
                return VoucherRevokeOutcome.FullyRedeemed;

            voucher.RevokedAt = db.Now();
            voucher.RevokedBy = operatorEmail;
            voucher.RevokeReason = trimmedReason;

            db.Audit.Add(new CatalogAudit
            {
                Action = "voucher_revoked",
                Channel = "admin",
                Reason = trimmedReason,
                After = JsonSerializer.Serialize(new
                {
                    voucherId = voucher.Id,
                    last4 = voucher.CodeLast4,
                    redemptions = voucher.RedemptionCount,
                }),
            });
            await db.SaveChangesAsync(cancellation);
            await tx.CommitAsync(cancellation);
            return VoucherRevokeOutcome.Revoked;
        }
        finally
        {
            _redeemGate.Release();
        }
    }

    internal async Task<VoucherRedeemResult> RedeemAsync(
        CatalogDb db,
        Guid userId,
        string clientIp,
        string? rawCode,
        string? acceptedTermsVersion,
        CancellationToken cancellation,
        Guid? voucherId = null)
    {
        if (VoucherPepper is not { } pepper)
            return new VoucherRedeemResult(VoucherRedeemOutcome.ServiceUnavailable);

        // HA-82: check Terms re-acceptance before consuming rate limits or touching the voucher.
        var currentTerms = CurrentTermsVersion;
        var existingAccount = await db.AccountCredits.AsNoTracking()
            .SingleOrDefaultAsync(a => a.UserId == userId, cancellation);
        var alreadyAccepted = string.Equals(existingAccount?.AcceptedTermsVersion, currentTerms, StringComparison.Ordinal);
        var acceptingNow = string.Equals(acceptedTermsVersion?.Trim(), currentTerms, StringComparison.Ordinal);
        if (!alreadyAccepted && !acceptingNow)
            return new VoucherRedeemResult(VoucherRedeemOutcome.TermsRequired, CurrentTermsVersion: currentTerms);

        // HA-42: abuse limits before code lookup.
        if (abuseTracker.CheckRetryAfterSeconds(userId, clientIp) is { } retrySeconds)
            return new VoucherRedeemResult(VoucherRedeemOutcome.RateLimited, RetryAfterSeconds: retrySeconds);

        // HA-48: a request names either a code or a waiting voucher's id, never both.
        var byId = voucherId is { } requestedId && requestedId != Guid.Empty;
        var prefix = byId ? AssignedPrefix : ExtractSafePrefix(rawCode);
        if (byId && !string.IsNullOrWhiteSpace(rawCode))
        {
            abuseTracker.RecordFailure(userId, clientIp, prefix, "malformed");
            return new VoucherRedeemResult(VoucherRedeemOutcome.Invalid);
        }
        var normalized = byId ? null : NormalizeCode(rawCode);
        if (!byId && normalized is null)
        {
            abuseTracker.RecordFailure(userId, clientIp, prefix, "malformed");
            return new VoucherRedeemResult(VoucherRedeemOutcome.Invalid);
        }

        var hash = normalized is null ? null : HashNormalizedCode(pepper, normalized);
        var accountEmail = NormalizeEmail(await db.Users.AsNoTracking().Where(u => u.Id == userId)
            .Select(u => u.Email).SingleOrDefaultAsync(cancellation));

        await _redeemGate.WaitAsync(cancellation);
        try
        {
            return await ledger.RunWithAccountLockAsync(db, userId, async (account, now) =>
            {
                CreditVoucher? voucher;
                if (byId)
                {
                    var id = voucherId!.Value;
                    voucher = db.Database.IsNpgsql()
                        ? await db.CreditVouchers
                            .FromSqlInterpolated($"SELECT * FROM credits.vouchers WHERE \"Id\" = {id} FOR UPDATE")
                            .SingleOrDefaultAsync(cancellation)
                        : await db.CreditVouchers.SingleOrDefaultAsync(v => v.Id == id, cancellation);
                }
                else if (db.Database.IsNpgsql())
                {
                    voucher = await db.CreditVouchers
                        .FromSqlInterpolated($"SELECT * FROM credits.vouchers WHERE \"CodeHash\" = {hash} FOR UPDATE")
                        .SingleOrDefaultAsync(cancellation);
                }
                else
                {
                    voucher = await db.CreditVouchers
                        .SingleOrDefaultAsync(v => v.CodeHash == hash, cancellation);
                }

                // HA-47: an assigned voucher is redeemed only by the account signed in with its address;
                // by id, only an assigned voucher can be redeemed.
                if (voucher is not null && (voucher.AssignedEmail is not null || byId) &&
                    (voucher.AssignedEmail is null || !string.Equals(voucher.AssignedEmail, accountEmail, StringComparison.Ordinal)))
                {
                    abuseTracker.RecordFailure(userId, clientIp, prefix, byId ? "not_assigned" : "assigned_other");
                    return new VoucherRedeemResult(VoucherRedeemOutcome.Invalid);
                }

                if (voucher is null)
                {
                    abuseTracker.RecordFailure(userId, clientIp, prefix, "not_found");
                    return new VoucherRedeemResult(VoucherRedeemOutcome.Invalid);
                }

                if (voucher.RevokedAt is not null)
                {
                    abuseTracker.RecordFailure(userId, clientIp, prefix, "revoked");
                    return new VoucherRedeemResult(VoucherRedeemOutcome.Invalid);
                }

                if (now > voucher.RedeemBy)
                {
                    abuseTracker.RecordFailure(userId, clientIp, prefix, "expired");
                    return new VoucherRedeemResult(VoucherRedeemOutcome.Invalid);
                }

                if (voucher.RedemptionCount >= voucher.MaxRedemptions)
                {
                    abuseTracker.RecordFailure(userId, clientIp, prefix, "used_up");
                    return new VoucherRedeemResult(VoucherRedeemOutcome.Invalid);
                }

                var duplicate = await db.VoucherRedemptions.AsNoTracking()
                    .AnyAsync(r => r.VoucherId == voucher.Id && r.UserId == userId, cancellation);
                if (duplicate)
                {
                    abuseTracker.RecordFailure(userId, clientIp, prefix, "already_redeemed");
                    return new VoucherRedeemResult(VoucherRedeemOutcome.Invalid);
                }

                if (!string.Equals(account.AcceptedTermsVersion, currentTerms, StringComparison.Ordinal))
                {
                    account.AcceptedTermsVersion = currentTerms;
                    account.AcceptedTermsAt = now;
                }

                voucher.RedemptionCount += 1;
                var amountMicro = voucher.Credits * CreditsUnits.MicroPerCredit;
                var (lot, repaid) = await CreditsLedger.GrantCreditsInTxAsync(
                    db, account, now, amountMicro, voucher.ValidityDays,
                    source: "voucher", sourceId: voucher.Id.ToString("D"),
                    operatorEmail: null, reason: null, ledgerKind: "grant",
                    cancellation: cancellation);

                db.VoucherRedemptions.Add(new VoucherRedemption
                {
                    VoucherId = voucher.Id,
                    UserId = userId,
                    LotId = lot.Id,
                    CreditsMicro = amountMicro,
                    RedeemedAt = now,
                });

                db.Audit.Add(new CatalogAudit
                {
                    Action = "voucher_redeemed",
                    Channel = RowActor.App,
                    After = JsonSerializer.Serialize(new
                    {
                        voucherId = voucher.Id,
                        last4 = voucher.CodeLast4,
                        credits = voucher.Credits,
                    }),
                });

                return new VoucherRedeemResult(
                    VoucherRedeemOutcome.Redeemed,
                    CreditsAdded: voucher.Credits,
                    CreditsAddedMicro: amountMicro,
                    ExpiresAt: lot.ExpiresAt,
                    BalanceMicro: account.BalanceMicro,
                    DebtRepaidMicro: repaid,
                    CurrentTermsVersion: currentTerms);
            }, cancellation);
        }
        catch (DbUpdateException error) when (IsUniqueRedemptionConflict(error))
        {
            db.ChangeTracker.Clear();
            abuseTracker.RecordFailure(userId, clientIp, prefix, "already_redeemed");
            return new VoucherRedeemResult(VoucherRedeemOutcome.Invalid);
        }
        finally
        {
            _redeemGate.Release();
        }
    }

    private static bool IsUniqueRedemptionConflict(DbUpdateException error)
    {
        if (error.GetBaseException() is PostgresException pg && pg.SqlState == PostgresErrorCodes.UniqueViolation)
            return true;
        return error.InnerException?.Message.Contains("UNIQUE constraint failed", StringComparison.OrdinalIgnoreCase) == true;
    }
}
