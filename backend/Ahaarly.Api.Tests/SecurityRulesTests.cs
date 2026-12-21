using System.Text.RegularExpressions;

namespace Ahaarly.Api.Tests;

/// <summary>Spec 40: source-level guards for security rules that a later feature could break.</summary>
public sealed class SecurityRulesTests
{
    private static string ApiRoot()
    {
        var root = AppContext.BaseDirectory;
        while (!Directory.Exists(Path.Combine(root, "backend", "Ahaarly.Api")))
            root = Directory.GetParent(root)?.FullName ?? throw new DirectoryNotFoundException("Ahaarly repository root");
        return Path.Combine(root, "backend", "Ahaarly.Api");
    }

    private static IEnumerable<(string Name, string Text)> Sources() =>
        Directory.EnumerateFiles(ApiRoot(), "*.cs", SearchOption.AllDirectories)
            .Where(path => !path.Contains($"{Path.DirectorySeparatorChar}obj{Path.DirectorySeparatorChar}") &&
                !path.Contains($"{Path.DirectorySeparatorChar}bin{Path.DirectorySeparatorChar}") &&
                !path.Contains($"{Path.DirectorySeparatorChar}Migrations{Path.DirectorySeparatorChar}"))
            .Select(path => (Path.GetRelativePath(ApiRoot(), path).Replace('\\', '/'), File.ReadAllText(path)));

    private static readonly Regex OutboundHttp = new(
        @"\b(HttpClient|IHttpClientFactory|HttpRequestMessage|HttpMessageInvoker|SocketsHttpHandler|WebRequest|HttpDocumentRetriever)\b",
        RegexOptions.CultureInvariant);

    [Fact]
    public void SEC_04_SC_31_outbound_http_lives_only_in_the_known_fixed_destination_clients()
    {
        // Google sign-in keys, Cloudflare Access keys, the hosted AI transport to Anthropic and
        // telemetry, the Play Integrity decode call to Google (PI-26) and the Play Developer API (BL-46). Each calls a fixed,
        // configured destination; none takes a URL from a draft.
        var allowed = new HashSet<string>(StringComparer.Ordinal)
        {
            "Program.cs",
            "Credits/HostedAnthropicTransport.cs",
            "Identity/GoogleTokenVerifier.cs",
            "Operations/TelemetryReporter.cs",
            "Operations/AdminAccess.cs",
            "Credits/PlayIntegrityWorker.cs",
            // BL-32..BL-46: the Google Play Developer API and the RTDN token check, both fixed Google hosts.
            "Credits/PlayBillingGoogle.cs",
        };
        var outbound = Sources().Where(source => OutboundHttp.IsMatch(source.Text)).Select(source => source.Name).ToHashSet();
        Assert.Subset(allowed, outbound);
        foreach (var name in outbound)
        {
            var text = Sources().Single(source => source.Name == name).Text;
            Assert.DoesNotMatch(new Regex(@"SourceUrl|sourceUrl|FieldSources|\.Url\b", RegexOptions.CultureInvariant), text);
        }
    }

    [Fact]
    public void SEC_04_SC_31_admin_external_links_are_escaped_and_open_without_opener_or_referrer()
    {
        var anchors = new Regex(@"<a\b[^>]*>", RegexOptions.CultureInvariant);
        var checkedLinks = 0;
        foreach (var (name, text) in Sources().Where(source => source.Name.StartsWith("Admin/", StringComparison.Ordinal)))
        {
            foreach (Match anchor in anchors.Matches(text))
            {
                var tag = anchor.Value;
                // A URL held in data (a cited page, a source link), not a route built by /admin.
                var external = Regex.IsMatch(tag, @"href=""\{H\([A-Za-z_.?!]*(Url|SourceUrl)\)\}""");
                if (tag.Contains("target=\"_blank\"", StringComparison.Ordinal) || external)
                {
                    Assert.True(tag.Contains("rel=\"noopener noreferrer\"", StringComparison.Ordinal), $"{name}: {tag}");
                    Assert.True(tag.Contains("target=\"_blank\"", StringComparison.Ordinal), $"{name}: {tag}");
                    Assert.Matches(new Regex(@"href=""\{H\("), tag);
                    checkedLinks++;
                }
            }
        }
        Assert.True(checkedLinks >= 2, "expected the cited-page links of the AI review to be checked");
    }
}
