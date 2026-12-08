using Ahaarly.Api.Catalog;

namespace Ahaarly.Api.Operations;

internal sealed class LookupSnapshot
{
    private readonly long[] counts = new long[Enum.GetValues<LookupOutcome>().Length];
    private readonly double[] recentMilliseconds = new double[128];
    private readonly object sync = new();
    private int cursor;
    private int samples;

    internal void Record(LookupOutcome outcome, TimeSpan duration)
    {
        lock (sync)
        {
            counts[(int)outcome]++;
            recentMilliseconds[cursor] = duration.TotalMilliseconds;
            cursor = (cursor + 1) % recentMilliseconds.Length;
            samples = Math.Min(recentMilliseconds.Length, samples + 1);
        }
    }

    internal long[] CountsSnapshot()
    {
        lock (sync)
            return (long[])counts.Clone();
    }

    internal object Read(int totalUsers = 0, int activeUsersLast30Days = 0, int activeSessions = 0)
    {
        lock (sync)
            return new
            {
                outcomes = Enum.GetValues<LookupOutcome>().ToDictionary(value => value.ToString(),
                    value => counts[(int)value]),
                recentSamples = samples,
                meanRecentMilliseconds = samples > 0 ? Math.Round(recentMilliseconds.Sum() / samples, 2) : 0,
                totalUsers,
                activeUsersLast30Days,
                activeSessions,
            };
    }
}
