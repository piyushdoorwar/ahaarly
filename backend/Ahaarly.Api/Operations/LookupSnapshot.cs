using Ahaarly.Api.Catalog;

namespace Ahaarly.Api.Operations;

internal sealed class LookupSnapshot(TimeProvider? time = null)
{
    private readonly TimeProvider clock = time ?? TimeProvider.System;
    private const int MissCapacity = 4096;
    private static readonly TimeSpan MissWindow = TimeSpan.FromDays(7);
    private readonly Dictionary<string, long> missing = new(StringComparer.Ordinal);
    private DateTimeOffset? windowStart;
    private long dropped;

    private readonly long[] counts = new long[Enum.GetValues<LookupOutcome>().Length];
    private readonly double[] recentMilliseconds = new double[128];
    private readonly object sync = new();
    private int cursor;
    private int samples;

    internal void Record(LookupOutcome outcome, TimeSpan duration, string? barcode = null)
    {
        lock (sync)
        {
            counts[(int)outcome]++;
            if (outcome == LookupOutcome.Missing && barcode is not null &&
                new ProductLookupRequest(barcode).CanonicalBarcode() is { } canonical)
            {
                AdvanceWindow();
                if (missing.TryGetValue(canonical, out var count))
                    missing[canonical] = count == long.MaxValue ? count : count + 1;
                else if (missing.Count < MissCapacity)
                    missing.Add(canonical, 1);
                else if (dropped < long.MaxValue)
                    dropped++;
            }
            recentMilliseconds[cursor] = duration.TotalMilliseconds;
            cursor = (cursor + 1) % recentMilliseconds.Length;
            samples = Math.Min(recentMilliseconds.Length, samples + 1);
        }
    }

    // Aggregate only; no user, session, event timestamps or request history.
    // Fixed, bounded process-local window; an origin restart loses it.
    private void AdvanceWindow()
    {
        var now = clock.GetUtcNow();
        if (windowStart is null || now < windowStart.Value || now - windowStart.Value >= MissWindow)
        {
            missing.Clear();
            dropped = 0;
            windowStart = now;
        }
    }

    internal BarcodeMissRanking MissingBarcodes()
    {
        lock (sync)
        {
            AdvanceWindow();
            return new(windowStart!.Value, dropped, missing
                .OrderByDescending(pair => pair.Value).ThenBy(pair => pair.Key, StringComparer.Ordinal)
                .Select(pair => new BarcodeMissCount(pair.Key, pair.Value)).ToArray());
        }
    }

    internal long[] CountsSnapshot()
    {
        lock (sync)
            return (long[])counts.Clone();
    }

    internal LookupStats Read()
    {
        lock (sync)
            return new(
                Enum.GetValues<LookupOutcome>().ToDictionary(value => value.ToString(),
                    value => counts[(int)value]),
                samples, samples > 0 ? Math.Round(recentMilliseconds.Sum() / samples, 2) : 0);
    }
}

internal sealed record LookupStats(Dictionary<string, long> Outcomes, int RecentSamples, double MeanRecentMilliseconds);

internal sealed record BarcodeMissCount(string Barcode, long Requests);
internal sealed record BarcodeMissRanking(DateTimeOffset WindowStart, long Dropped, BarcodeMissCount[] Rows);
