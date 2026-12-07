namespace Ahaarly.Api.Catalog;

internal sealed record ProductLookupRequest(string Barcode)
{
    internal string? CanonicalBarcode()
    {
        if (Barcode.Length is not (8 or 12 or 13 or 14) ||
            !Barcode.All(char.IsAsciiDigit) || Barcode.All(digit => digit == '0'))
            return null;

        var sum = 0;
        for (var i = Barcode.Length - 2; i >= 0; i--)
            sum += (Barcode[i] - '0') * ((Barcode.Length - i) % 2 == 0 ? 3 : 1);

        return (10 - sum % 10) % 10 == Barcode[^1] - '0' ? Barcode.PadLeft(14, '0') : null;
    }

    internal static string UpstreamBarcode(string canonical)
    {
        var significant = canonical.TrimStart('0');
        var width = significant.Length switch
        {
            <= 8 => 8,
            <= 12 => 12,
            <= 13 => 13,
            _ => 14,
        };
        return significant.PadLeft(width, '0');
    }
}
