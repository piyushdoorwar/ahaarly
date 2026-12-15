using Ahaarly.Api.Catalog;
using Ahaarly.Api.Operations;

namespace Ahaarly.Api.Tests;

public sealed class BarcodeUnitTests
{
    [Fact]
    public void OB_L5_canonical_counts_are_concurrent_and_only_authoritative_misses_rank()
    {
        var snapshot = new LookupSnapshot();
        Parallel.For(0, 100, i => snapshot.Record(LookupOutcome.Missing, TimeSpan.Zero,
            i % 2 == 0 ? "96385074" : "00000096385074"));
        snapshot.Record(LookupOutcome.Catalog, TimeSpan.Zero, "96385074");
        snapshot.Record(LookupOutcome.Unavailable, TimeSpan.Zero, "96385074");
        snapshot.Record(LookupOutcome.MyFoods, TimeSpan.Zero);
        snapshot.Record(LookupOutcome.Missing, TimeSpan.Zero, "invalid");
        var row = Assert.Single(snapshot.MissingBarcodes().Rows);
        Assert.Equal("00000096385074", row.Barcode);
        Assert.Equal(100L, row.Requests);
        Assert.Equal(101L, snapshot.CountsSnapshot()[(int)LookupOutcome.Missing]);
        Assert.Equal(1L, snapshot.CountsSnapshot()[(int)LookupOutcome.Unavailable]);
    }

    [Fact]
    public void OB_L5_capacity_and_expiry_are_bounded_without_resetting_heartbeat_totals()
    {
        var clock = new DemandClock();
        var snapshot = new LookupSnapshot(clock);
        for (var i = 1; i <= 4097; i++)
        {
            var prefix = i.ToString("D13", System.Globalization.CultureInfo.InvariantCulture);
            var sum = prefix.Select((digit, index) => (digit - '0') * (index % 2 == 0 ? 3 : 1)).Sum();
            var barcode = prefix + ((10 - sum % 10) % 10).ToString(System.Globalization.CultureInfo.InvariantCulture);
            snapshot.Record(LookupOutcome.Missing, TimeSpan.Zero, barcode);
        }
        var ranking = snapshot.MissingBarcodes();
        Assert.Equal(4096, ranking.Rows.Length);
        Assert.Equal(1L, ranking.Dropped);
        Assert.All(ranking.Rows, row => Assert.Equal(1L, row.Requests));
        clock.Now = clock.Now.AddDays(7);
        Assert.Empty(snapshot.MissingBarcodes().Rows);
        Assert.Equal(0L, snapshot.MissingBarcodes().Dropped);
        Assert.Equal(4097L, snapshot.CountsSnapshot()[(int)LookupOutcome.Missing]);
    }

    private sealed class DemandClock : TimeProvider
    {
        internal DateTimeOffset Now { get; set; } = new(2026, 12, 15, 0, 0, 0, TimeSpan.Zero);
        public override DateTimeOffset GetUtcNow() => Now;
    }

    [Theory]
    [InlineData("96385074", "00000096385074")]
    [InlineData("04210009", "00000004210009")]
    [InlineData("036000291452", "00036000291452")]
    [InlineData("4006381333931", "04006381333931")]
    [InlineData("1234567890128", "01234567890128")]
    [InlineData("10012345678902", "10012345678902")]
    public void PB_01_accepts_gtin_8_12_13_14_and_preserves_leading_zeroes(
        string input, string expectedCanonical)
    {
        var canonical = new ProductLookupRequest(input).CanonicalBarcode();
        Assert.Equal(expectedCanonical, canonical);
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
