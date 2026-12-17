using System.Text.Json;
using System.Text.RegularExpressions;
using Microsoft.Extensions.FileProviders;

namespace Ahaarly.Api.Operations;

internal static partial class AndroidCompatibility
{
    internal const string VersionHeader = "X-Ahaarly-Version";

    internal static Version? ParseVersion(string? value)
    {
        var text = value?.Trim();
        return text is not null && VersionPattern().IsMatch(text)
            ? Version.Parse(text.TrimStart('v'))
            : null;
    }

    internal static bool AppliesTo(PathString requestPath)
    {
        var path = new PathString(requestPath.Value?.TrimEnd('/'));
        return path.Equals("/api/v1/auth/google") || path.Equals("/api/v1/me") ||
            path.Equals("/api/v1/me/profile") || path.StartsWithSegments("/api/v1/products") ||
            path.StartsWithSegments("/api/v1/catalog") || path.StartsWithSegments("/api/ai") ||
            path.StartsWithSegments("/api/credits") || path.StartsWithSegments("/api/v1/reports");
    }

    /// <summary>RL-24: v0.18.2 and older send no version on these routes, so a missing version is not a reason to refuse them.</summary>
    internal static bool AllowsUnversioned(PathString requestPath)
    {
        var path = new PathString(requestPath.Value?.TrimEnd('/'));
        return path.StartsWithSegments("/api/ai") || path.StartsWithSegments("/api/credits") ||
            path.StartsWithSegments("/api/v1/reports");
    }

    internal static bool RequiresUpgrade(HttpRequest request, Version minimum, bool allowUnversioned = false)
    {
        var values = request.Headers[VersionHeader];
        if (values.Count > 1)
            return true;
        const string legacyPrefix = "Ahaarly/";
        var userAgent = request.Headers.UserAgent.ToString();
        var version = values.Count == 1 ? values[0] :
            userAgent.StartsWith(legacyPrefix, StringComparison.Ordinal) ? userAgent[legacyPrefix.Length..] : null;
        if (version == "0.0.0-dev")
            return false;
        if (version is null && allowUnversioned)
            return false;
        return ParseVersion(version) is not { } installed || installed < minimum;
    }

    internal static async Task<Version?> ReadMinimum(IFileProvider manifests, CancellationToken cancellation)
    {
        var file = manifests.GetFileInfo("latest.json");
        if (!file.Exists)
            return null;
        try
        {
            await using var stream = file.CreateReadStream();
            using var document = await JsonDocument.ParseAsync(stream, cancellationToken: cancellation);
            var manifest = document.RootElement;
            if (manifest.ValueKind != JsonValueKind.Object ||
                !manifest.TryGetProperty("min_supported", out var floor) || floor.ValueKind != JsonValueKind.String ||
                !manifest.TryGetProperty("version", out var version) || version.ValueKind != JsonValueKind.String)
                return null;
            return ParseVersion(floor.GetString()) is { } minimum && ParseVersion(version.GetString()) is { } latest &&
                minimum <= latest ? minimum : null;
        }
        catch (Exception error) when (error is IOException or JsonException)
        {
            // The initial publication or a rollback can temporarily lack a release manifest.
            return null;
        }
    }

    [GeneratedRegex(@"\Av?[0-9]{1,6}\.[0-9]{1,6}\.[0-9]{1,6}\z", RegexOptions.CultureInvariant)]
    private static partial Regex VersionPattern();
}
