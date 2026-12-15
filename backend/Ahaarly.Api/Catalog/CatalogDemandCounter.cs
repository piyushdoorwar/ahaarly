namespace Ahaarly.Api.Catalog;

// Empty barcode is reserved for overflow count; real barcodes are canonical GTINs.
// There is no actor, request timestamp, account or session reference.
internal sealed class CatalogDemandCounter
{
    public string Barcode { get; set; } = "";
    public long Requests { get; set; }
    public int WindowDay { get; set; }
}
