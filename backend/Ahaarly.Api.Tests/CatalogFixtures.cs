using Ahaarly.Api.Catalog;

namespace Ahaarly.Api.Tests;

internal static class CatalogFixtures
{
    internal const string Barcode = "01234567890128";
    internal static ProductData Product => new(Barcode, "Masala Chana", "Kāfi Kitchen", "180 g", "g",
        new() { ["kcal"] = 350, ["protein_g"] = 18, ["carbs_g"] = 56, ["fat_g"] = 6, ["sodium"] = 120 },
        "30 g", null, null, "label_photo", null, "matched", null, null);
}
