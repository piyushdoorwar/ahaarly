using Ahaarly.Api.Catalog;

namespace Ahaarly.Api.Tests;

public sealed class BarcodeUnitTests
{
    [Theory]
    [InlineData("96385074", "00000096385074", "96385074")]
    [InlineData("04210009", "00000004210009", "04210009")]
    [InlineData("036000291452", "00036000291452", "036000291452")]
    [InlineData("4006381333931", "04006381333931", "4006381333931")]
    [InlineData("1234567890128", "01234567890128", "1234567890128")]
    [InlineData("10012345678902", "10012345678902", "10012345678902")]
    public void PB_01_accepts_gtin_8_12_13_14_and_preserves_leading_zeroes(
        string input, string expectedCanonical, string expectedUpstream)
    {
        var canonical = new ProductLookupRequest(input).CanonicalBarcode();
        Assert.Equal(expectedCanonical, canonical);
        Assert.Equal(expectedUpstream, ProductLookupRequest.UpstreamBarcode(canonical!));
    }

    [Theory]
    [InlineData("")]
    [InlineData("1234567")]
    [InlineData("123456789")]
    [InlineData("1234567890")]
    [InlineData("12345678901")]
    [InlineData("123456789012345")]
    [InlineData("00000000")]
    [InlineData("000000000000")]
    [InlineData("0000000000000")]
    [InlineData("00000000000000")]
    [InlineData("96385075")]
    [InlineData("036000291453")]
    [InlineData("1234567890123")]
    [InlineData("10012345678903")]
    [InlineData("400638133393a")]
    [InlineData(" 96385074")]
    [InlineData("96385074 ")]
    [InlineData("١٢٣٤٥٦٧٠")]
    public void PB_01_rejects_invalid_gtin_lengths_characters_all_zeroes_and_bad_check_digits(string input)
    {
        Assert.Null(new ProductLookupRequest(input).CanonicalBarcode());
    }
}
