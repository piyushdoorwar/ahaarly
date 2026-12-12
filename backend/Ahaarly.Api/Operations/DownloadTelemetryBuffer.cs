using System.Text.RegularExpressions;

namespace Ahaarly.Api.Operations;

internal sealed record DownloadCountPayload(string Version, string Country, long Count);

// OB-L16: only bounded interval aggregates; never retains individual request data.
internal sealed class DownloadTelemetryBuffer
{
    private const int MaxPairs = 256;
    private const long MaxCount = 100_000_000;
    private static readonly Regex ReleaseName = new(
        @"\Aahaarly-([0-9]{1,10}\.[0-9]{1,10}\.[0-9]{1,10})\.apk\z",
        RegexOptions.CultureInvariant | RegexOptions.NonBacktracking);
    private readonly object sync = new();
    private readonly Dictionary<(string Version, string Country), long> counts = new();
    private long overflow;

    internal void Record(string method, int statusCode, string fileName, string? edgeCountry)
    {
        if (!HttpMethods.IsGet(method) || statusCode is not (200 or 206))
            return;
        var match = ReleaseName.Match(fileName);
        if (!match.Success)
            return;

        var country = edgeCountry is { Length: 2 } && edgeCountry != "XX" &&
            edgeCountry.All(c => c is >= 'A' and <= 'Z') ? edgeCountry : "";
        var key = (match.Groups[1].Value, country);
        lock (sync)
        {
            if (counts.TryGetValue(key, out var count))
                counts[key] = Math.Min(MaxCount, count + 1);
            else if (counts.Count < MaxPairs)
                counts[key] = 1;
            else
                overflow = Math.Min(MaxCount, overflow + 1);
        }
    }

    internal IReadOnlyList<DownloadCountPayload> DrainInterval()
    {
        lock (sync)
        {
            var result = counts.Select(pair =>
                new DownloadCountPayload(pair.Key.Version, pair.Key.Country, pair.Value)).ToList();
            if (overflow > 0)
                result.Add(new DownloadCountPayload("other", "", overflow));
            counts.Clear();
            overflow = 0;
            return result;
        }
    }
}
