using System.Globalization;
using System.Text.RegularExpressions;
using Ahaarly.Api.Credits;

namespace Ahaarly.Api.Tests;

public sealed class TermsVersionTests
{
    [Fact]
    public void HA_70b_default_terms_version_is_the_date_on_the_published_terms_page()
    {
        var directory = new DirectoryInfo(AppContext.BaseDirectory);
        while (directory is not null && !File.Exists(Path.Combine(directory.FullName, "site", "terms", "index.html")))
            directory = directory.Parent;
        Assert.NotNull(directory);

        var html = File.ReadAllText(Path.Combine(directory!.FullName, "site", "terms", "index.html"));
        var match = Regex.Match(html, "class=\"updated\">Version: (\\d{1,2}) ([A-Z][a-z]+) (\\d{4})<");
        Assert.True(match.Success, "The Terms page has no visible version date.");
        var published = DateOnly.ParseExact(
            $"{match.Groups[1].Value} {match.Groups[2].Value} {match.Groups[3].Value}",
            "d MMMM yyyy", CultureInfo.InvariantCulture);

        Assert.Equal(VoucherService.DefaultTermsVersion, published.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture));
    }
}
