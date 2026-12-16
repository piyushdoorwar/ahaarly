using System.Globalization;
using Ahaarly.Api.Catalog;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Credits;

internal static class CreditsUnits
{
    internal const long MicroPerCredit = 1_000_000L;
    internal static readonly TimeSpan IstOffset = TimeSpan.FromMinutes(330);

    internal static DateOnly IstDay(DateTimeOffset instant) =>
        DateOnly.FromDateTime(instant.ToOffset(IstOffset).DateTime);

    internal static DateTimeOffset IstDayStart(DateOnly istDay) =>
        new DateTimeOffset(istDay.Year, istDay.Month, istDay.Day, 0, 0, 0, IstOffset).ToUniversalTime();

    internal static DateTimeOffset IstNextMidnight(DateTimeOffset instant) =>
        IstDayStart(IstDay(instant).AddDays(1));

    /// <summary>HA-26: expires at 23:59:59 IST on the last day of validity (stored in UTC for PostgreSQL timestamptz).</summary>
    internal static DateTimeOffset LotExpiry(DateTimeOffset grantedAt, int validityDays)
    {
        ArgumentOutOfRangeException.ThrowIfLessThan(validityDays, 1);
        var lastDay = IstDay(grantedAt).AddDays(validityDays);
        return new DateTimeOffset(lastDay.Year, lastDay.Month, lastDay.Day, 23, 59, 59, IstOffset).ToUniversalTime();
    }

    /// <summary>HA-28: balance displayed as a whole number rounded down (never more than the user has).</summary>
    internal static long DisplayWholeCredits(long balanceMicro) =>
        balanceMicro >= 0
            ? balanceMicro / MicroPerCredit
            : -((-balanceMicro + MicroPerCredit - 1) / MicroPerCredit);

    /// <summary>HA-28, HA-72: each call's credits formatted with two decimals.</summary>
    internal static string FormatTwoDecimals(long microCredits) =>
        decimal.Round((decimal)microCredits / MicroPerCredit, 2, MidpointRounding.AwayFromZero)
            .ToString("0.00", CultureInfo.InvariantCulture);
}

internal readonly record struct TokenUsageCounts(
    long InputTokens,
    long CacheWrite5mTokens,
    long CacheWrite1hTokens,
    long CacheReadTokens,
    long OutputTokens,
    int WebSearchRequests = 0)
{
    /// <summary>HA-21: prompt length counts uncached input, cache writes and cache reads together.</summary>
    internal long PromptTokens => InputTokens + CacheWrite5mTokens + CacheWrite1hTokens + CacheReadTokens;
}

internal sealed record ModelRateSnapshot(
    string ModelId,
    string Tier,
    decimal InputUsdPerMillion,
    decimal CacheWrite5mUsdPerMillion,
    decimal CacheWrite1hUsdPerMillion,
    decimal CacheReadUsdPerMillion,
    decimal OutputUsdPerMillion,
    long? PromptThresholdTokens = null,
    decimal? LongInputUsdPerMillion = null,
    decimal? LongCacheWrite5mUsdPerMillion = null,
    decimal? LongCacheWrite1hUsdPerMillion = null,
    decimal? LongCacheReadUsdPerMillion = null,
    decimal? LongOutputUsdPerMillion = null)
{
    internal (decimal Input, decimal Write5m, decimal Write1h, decimal Read, decimal Output) SelectTier(long promptTokens)
    {
        if (PromptThresholdTokens is { } threshold && promptTokens > threshold &&
            LongInputUsdPerMillion is { } li &&
            LongCacheWrite5mUsdPerMillion is { } lw5 &&
            LongCacheWrite1hUsdPerMillion is { } lw1 &&
            LongCacheReadUsdPerMillion is { } lr &&
            LongOutputUsdPerMillion is { } lo)
        {
            return (li, lw5, lw1, lr, lo);
        }
        return (InputUsdPerMillion, CacheWrite5mUsdPerMillion, CacheWrite1hUsdPerMillion, CacheReadUsdPerMillion, OutputUsdPerMillion);
    }
}

internal sealed record RateCardSnapshot(
    int Version,
    long CreditsPerUsd,
    decimal WebSearchUsd,
    DateTimeOffset EffectiveAt,
    string Operator,
    string Reason,
    IReadOnlyDictionary<string, ModelRateSnapshot> Models)
{
    internal bool AllowsModel(string modelId) => Models.ContainsKey(modelId);

    /// <summary>HA-21: USD price × credits per USD; credits per million tokens == micro-credits per token.
    /// Rounded up to a whole micro-credit, with no binary floating point.</summary>
    internal long PriceMicro(string modelId, TokenUsageCounts usage)
    {
        if (!Models.TryGetValue(modelId, out var rate))
            throw new InvalidOperationException($"Model '{modelId}' is not on rate card version {Version}.");

        ArgumentOutOfRangeException.ThrowIfNegative(usage.InputTokens);
        ArgumentOutOfRangeException.ThrowIfNegative(usage.CacheWrite5mTokens);
        ArgumentOutOfRangeException.ThrowIfNegative(usage.CacheWrite1hTokens);
        ArgumentOutOfRangeException.ThrowIfNegative(usage.CacheReadTokens);
        ArgumentOutOfRangeException.ThrowIfNegative(usage.OutputTokens);
        ArgumentOutOfRangeException.ThrowIfNegative(usage.WebSearchRequests);

        var (input, write5m, write1h, read, output) = rate.SelectTier(usage.PromptTokens);
        var exactMicro = (
            usage.InputTokens * input +
            usage.CacheWrite5mTokens * write5m +
            usage.CacheWrite1hTokens * write1h +
            usage.CacheReadTokens * read +
            usage.OutputTokens * output +
            usage.WebSearchRequests * WebSearchUsd * CreditsUnits.MicroPerCredit
        ) * CreditsPerUsd;

        return (long)decimal.Ceiling(exactMicro);
    }

    /// <summary>HA-12: estimated hold = body input at uncached input rate + output allowance at output rate.</summary>
    internal long EstimateHoldMicro(string modelId, long estimatedInputTokens, int outputAllowanceTokens, int estimatedWebSearches = 0) =>
        PriceMicro(modelId, new TokenUsageCounts(
            InputTokens: Math.Max(0, estimatedInputTokens),
            CacheWrite5mTokens: 0,
            CacheWrite1hTokens: 0,
            CacheReadTokens: 0,
            OutputTokens: Math.Max(0, outputAllowanceTokens),
            WebSearchRequests: Math.Max(0, estimatedWebSearches)));

    /// <summary>HA-64: Anthropic list cost in USD for reporting against credits charged.</summary>
    internal decimal ListCostUsd(string modelId, TokenUsageCounts usage)
    {
        if (!Models.TryGetValue(modelId, out var rate))
            return 0m;
        var (input, write5m, write1h, read, output) = rate.SelectTier(usage.PromptTokens);
        var tokenUsd = (
            usage.InputTokens * input +
            usage.CacheWrite5mTokens * write5m +
            usage.CacheWrite1hTokens * write1h +
            usage.CacheReadTokens * read +
            usage.OutputTokens * output
        ) / 1_000_000m;
        return tokenUsd + usage.WebSearchRequests * WebSearchUsd;
    }

    /// <summary>HA-23: starting rate card (version 1).</summary>
    internal static RateCardVersion CreateInitialEntity(DateTimeOffset now) => new()
    {
        Version = 1,
        CreditsPerUsd = 100,
        WebSearchUsd = 0.01m,
        EffectiveAt = now,
        Operator = RowActor.System,
        Reason = "Initial hosted AI rate card (HA-23).",
        Models =
        [
            new RateCardModel
            {
                RateCardVersion = 1,
                ModelId = "claude-haiku-5-5",
                Tier = "fast",
                InputUsdPerMillion = 0.10m,
                CacheWrite5mUsdPerMillion = 0.125m,
                CacheWrite1hUsdPerMillion = 0.20m,
                CacheReadUsdPerMillion = 0.01m,
                OutputUsdPerMillion = 0.50m,
                PromptThresholdTokens = 100_000,
                LongInputUsdPerMillion = 0.50m,
                LongCacheWrite5mUsdPerMillion = 0.625m,
                LongCacheWrite1hUsdPerMillion = 1.00m,
                LongCacheReadUsdPerMillion = 0.05m,
                LongOutputUsdPerMillion = 2.50m,
            },
            new RateCardModel
            {
                RateCardVersion = 1,
                ModelId = "claude-sonnet-5-5",
                Tier = "deep",
                InputUsdPerMillion = 2.00m,
                CacheWrite5mUsdPerMillion = 2.50m,
                CacheWrite1hUsdPerMillion = 4.00m,
                CacheReadUsdPerMillion = 0.10m,
                OutputUsdPerMillion = 10.00m,
            },
        ],
    };

    internal static RateCardSnapshot FromEntity(RateCardVersion row) => new(
        row.Version,
        row.CreditsPerUsd,
        row.WebSearchUsd,
        row.EffectiveAt,
        row.Operator,
        row.Reason,
        row.Models
            .OrderBy(m => m.ModelId, StringComparer.Ordinal)
            .ToDictionary(
                m => m.ModelId,
                m => new ModelRateSnapshot(
                    m.ModelId, m.Tier,
                    m.InputUsdPerMillion, m.CacheWrite5mUsdPerMillion, m.CacheWrite1hUsdPerMillion,
                    m.CacheReadUsdPerMillion, m.OutputUsdPerMillion,
                    m.PromptThresholdTokens,
                    m.LongInputUsdPerMillion, m.LongCacheWrite5mUsdPerMillion, m.LongCacheWrite1hUsdPerMillion,
                    m.LongCacheReadUsdPerMillion, m.LongOutputUsdPerMillion),
                StringComparer.Ordinal));
}

internal sealed record HostedAiSettingsSnapshot(
    int Version,
    bool HostedAiOn,
    long GlobalDailyCapMicro,
    long PerUserDailyCapMicro,
    int PerUserConcurrentRequests,
    long MinBalanceToStartMicro,
    int OutputAllowanceTokens,
    long RequestBodyCapBytes,
    DateTimeOffset EffectiveAt,
    string Operator,
    string Reason)
{
    /// <summary>HA-35: starting limits and switches (version 1).</summary>
    internal static HostedAiSettingsVersion CreateInitialEntity(DateTimeOffset now) => new()
    {
        Version = 1,
        HostedAiOn = true,
        GlobalDailyCapMicro = 500 * CreditsUnits.MicroPerCredit,
        PerUserDailyCapMicro = 25 * CreditsUnits.MicroPerCredit,
        PerUserConcurrentRequests = 2,
        MinBalanceToStartMicro = 1 * CreditsUnits.MicroPerCredit,
        OutputAllowanceTokens = 4_000,
        RequestBodyCapBytes = 20L * 1024 * 1024,
        EffectiveAt = now,
        Operator = RowActor.System,
        Reason = "Initial hosted AI settings (HA-35).",
    };

    internal static HostedAiSettingsSnapshot FromEntity(HostedAiSettingsVersion row) => new(
        row.Version,
        row.HostedAiOn,
        row.GlobalDailyCapMicro,
        row.PerUserDailyCapMicro,
        row.PerUserConcurrentRequests,
        row.MinBalanceToStartMicro,
        row.OutputAllowanceTokens,
        row.RequestBodyCapBytes,
        row.EffectiveAt,
        row.Operator,
        row.Reason);
}

/// <summary>In-process cache of the active rate card and hosted AI settings, invalidated immediately on save.</summary>
internal sealed class HostedAiConfigCache(TimeProvider time)
{
    private static readonly TimeSpan CacheTtl = TimeSpan.FromMinutes(5);
    private readonly SemaphoreSlim _mutex = new(1, 1);
    private RateCardSnapshot? _rateCard;
    private DateTimeOffset _expiresAt;

    internal void Invalidate() => Interlocked.Exchange(ref _rateCard, null);

    internal async Task<(RateCardSnapshot RateCard, HostedAiSettingsSnapshot Settings)> GetActiveAsync(
        CatalogDb db, CancellationToken cancellation)
    {
        await _mutex.WaitAsync(cancellation);
        try
        {
            // Version checks are authoritative across origins; never cache the global pause.
            var settings = await db.HostedAiSettingsVersions.AsNoTracking()
                .OrderByDescending(s => s.Version).FirstOrDefaultAsync(cancellation);
            var version = await db.RateCardVersions.AsNoTracking()
                .OrderByDescending(r => r.Version).Select(r => (int?)r.Version).FirstOrDefaultAsync(cancellation);
            if (settings is null || version is null)
            {
                await EnsureSeededAsync(db, cancellation);
                settings = await db.HostedAiSettingsVersions.AsNoTracking()
                    .OrderByDescending(s => s.Version).FirstAsync(cancellation);
                version = await db.RateCardVersions.AsNoTracking().MaxAsync(r => r.Version, cancellation);
            }
            var now = time.GetUtcNow();
            if (_rateCard is not { } card || card.Version != version || now >= _expiresAt)
            {
                var row = await db.RateCardVersions.AsNoTracking().Include(r => r.Models)
                    .SingleAsync(r => r.Version == version, cancellation);
                card = RateCardSnapshot.FromEntity(row);
                _rateCard = card;
                _expiresAt = now + CacheTtl;
            }
            return (card, HostedAiSettingsSnapshot.FromEntity(settings));
        }
        finally
        {
            _mutex.Release();
        }
    }

    internal static async Task EnsureSeededAsync(CatalogDb db, CancellationToken cancellation)
    {
        var hasCard = await db.RateCardVersions.AnyAsync(cancellation);
        var hasSettings = await db.HostedAiSettingsVersions.AnyAsync(cancellation);
        if (hasCard && hasSettings)
            return;

        var now = db.Now();
        if (!hasCard)
            db.RateCardVersions.Add(RateCardSnapshot.CreateInitialEntity(now));
        if (!hasSettings)
            db.HostedAiSettingsVersions.Add(HostedAiSettingsSnapshot.CreateInitialEntity(now));

        try
        {
            await db.SaveChangesAsync(cancellation);
        }
        catch (DbUpdateException)
        {
            // Another concurrent caller seeded version 1 first.
            db.ChangeTracker.Clear();
        }
    }
}
