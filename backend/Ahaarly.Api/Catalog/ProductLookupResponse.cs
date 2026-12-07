namespace Ahaarly.Api.Catalog;

internal sealed record ProductFacts(
    string? Name,
    string? Brand,
    string? Quantity,
    string? Ingredients,
    string? Basis,
    IReadOnlyDictionary<string, decimal>? Nutrients);

internal sealed record ProductLookupResponse(
    string Barcode,
    ProductFacts Product,
    string Source,
    string SourceUrl,
    string DataLicense,
    DateTimeOffset LastCheckedAt,
    bool Stale);
