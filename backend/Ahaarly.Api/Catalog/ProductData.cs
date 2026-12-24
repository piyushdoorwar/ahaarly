using System.Globalization;
using System.Text;
using System.Text.Json;
using System.Text.Json.Serialization;
using System.Text.RegularExpressions;

namespace Ahaarly.Api.Catalog;

[JsonUnmappedMemberHandling(JsonUnmappedMemberHandling.Disallow)]
internal sealed record ProductData(
    string? Barcode,
    string? Name,
    string? Brand,
    string? Quantity,
    string? Basis,
    Dictionary<string, decimal>? Nutrients,
    string? ServingSize,
    string? Ingredients,
    string? FssaiLicense,
    string? Source,
    string? SourceUrl,
    string? BarcodeMatch,
    string? LabelReader,
    string? AppVersion,
    [property: JsonIgnore(Condition = JsonIgnoreCondition.WhenWritingNull)] string? Capture = null,
    string? NutritionClassification = null,
    string? NutritionClassificationEvidence = null,
    [property: JsonIgnore(Condition = JsonIgnoreCondition.WhenWritingNull)] Dictionary<string, FieldSource>? FieldSources = null,
    // Spec 15 LT-12a: whether the cited page of a chat web draft showed its barcode.
    [property: JsonIgnore(Condition = JsonIgnoreCondition.WhenWritingNull)] bool? BarcodeOnPage = null);

/// <summary>AV-16: a nutrient value that came from a cited page rather than the product's
/// main source. Written only by the admin's Apply selected; never taken from a client.</summary>
internal sealed record FieldSource(string Url, string AppliedOn);

internal sealed record ProductVersion(ProductData Product, int Version, DateTimeOffset UpdatedAt, bool Retired)
{
    internal static ProductVersion Read(CatalogProduct row) =>
        new(ProductRules.Read(row.Document), row.Version, row.UpdatedAt, row.Retired);
}

internal sealed record CatalogNutrient(string Key, string Label, string Unit, decimal Max, bool Required)
{
    internal string Symbol => Unit.ToLowerInvariant();
}

internal static class ProductRules
{
    internal static readonly JsonSerializerOptions Json = new(JsonSerializerDefaults.Web)
    {
        DefaultIgnoreCondition = JsonIgnoreCondition.WhenWritingNull,
    };

    internal static readonly IReadOnlyList<CatalogNutrient> Nutrients = LoadNutrients();

    private static IReadOnlyList<CatalogNutrient> LoadNutrients()
    {
        using var stream = typeof(ProductRules).Assembly.GetManifestResourceStream("ahaarly-nutrients.json")
            ?? throw new InvalidOperationException("Missing shared nutrient catalog.");
        return JsonSerializer.Deserialize<CatalogNutrient[]>(stream, Json)!;
    }

    internal static ProductData Read(string document) => JsonSerializer.Deserialize<ProductData>(document, Json)!;
    internal static string Encode<T>(T value) => JsonSerializer.Serialize(value, Json);

    private static readonly Regex SugarFreeName =
        new(@"\bsugar[\s-]*free\b", RegexOptions.IgnoreCase | RegexOptions.CultureInvariant);

    private static readonly Regex SugarAlcohol = new(
        @"\b(sorbitol|mannitol|isomalt|maltitol|lactitol|xylitol|erythritol|INS\s*(420|421|953|965|966|967|968))\b",
        RegexOptions.IgnoreCase | RegexOptions.CultureInvariant);

    internal static ProductData Validate(ProductData product, Dictionary<string, string> errors)
    {
        var barcode = new ProductLookupRequest(product.Barcode?.Trim() ?? "").CanonicalBarcode();
        if (barcode is null)
            errors["barcode"] = "Enter a valid 8, 12, 13 or 14 digit GTIN with its check digit.";
        if (product.Basis is not ("g" or "ml"))
            errors["basis"] = "Choose grams or millilitres.";
        if (product.Source is not ("label_photo" or "web_search"))
            errors["source"] = "Choose label photo or a cited web page.";

        var url = Field("sourceUrl", product.SourceUrl, 2048, product.Source == "web_search");
        if (url is not null && !AllowedSourceUrl(url))
            errors["sourceUrl"] = "Enter a public HTTPS product page from the brand or retailer.";
        // AV-23: a label_photo row may carry an optional source link; it never changes source.
        var licence = Field("fssaiLicense", product.FssaiLicense, 14);
        if (licence is not null && (licence.Length != 14 || !licence.All(char.IsAsciiDigit)))
            errors["fssaiLicense"] = "Enter the 14 digits printed on the label.";
        if (product.BarcodeMatch is not (null or "matched" or "not_seen") ||
            product.Source == "web_search" && product.BarcodeMatch is not null)
            errors["barcodeMatch"] = "Use matched or not_seen for a label photo. Mismatches cannot be submitted.";
        if (product.LabelReader is not (null or "ocr_rules" or "claude_text" or "claude_image") ||
            product.Source == "web_search" && product.LabelReader is not null)
            errors["labelReader"] = "Choose a label reading method for a label photo.";
        if (product.Capture is not (null or "chat" or "my_foods" or "seeding") ||
            product.Capture is not null && product.Source != "label_photo" &&
            !(product.Source == "web_search" && product.Capture == "chat"))
            errors["capture"] = "Choose a supported label capture channel.";
        if (product.BarcodeOnPage is not null && product.Source != "web_search")
            errors["barcodeOnPage"] = "Only a cited web page has a barcode on the page check.";

        var classification = Field("nutritionClassification", product.NutritionClassification, 32);
        var classificationEvidence = Field("nutritionClassificationEvidence", product.NutritionClassificationEvidence, 300);
        if (classification is not (null or "food" or "drink" or "edible_oil_fat" or "special_purpose"))
            errors["nutritionClassification"] = "Choose a supported classification.";
        if ((classification is null) != (classificationEvidence is null))
            errors["nutritionClassificationEvidence"] = "Supply both classification and evidence, or leave both blank.";

        var values = product.Nutrients ?? [];
        foreach (var key in values.Keys)
            if (!Nutrients.Any(nutrient => nutrient.Key == key))
                errors["nutrients"] = "Use only nutrient keys listed in the catalog.";
        foreach (var nutrient in Nutrients)
        {
            if (!values.TryGetValue(nutrient.Key, out var amount))
            {
                if (nutrient.Required)
                    errors[nutrient.Key] = $"Enter {nutrient.Label.ToLowerInvariant()} per 100 {product.Basis}.";
            }
            else if (amount < 0 || amount > nutrient.Max)
                errors[nutrient.Key] = $"Enter a value from 0 to {nutrient.Max} {nutrient.Symbol}.";
        }
        if (Nutrients.Where(nutrient => nutrient.Required).All(nutrient =>
            values.ContainsKey(nutrient.Key) && !errors.ContainsKey(nutrient.Key)))
        {
            var estimated = 4 * values["protein_g"] + 4 * values["carbs_g"] + 9 * values["fat_g"];
            // SC-09: sugar alcohols count as carbohydrate but carry little or no energy.
            var sugarFree = SugarFreeName.IsMatch(product.Name ?? "") || SugarAlcohol.IsMatch(product.Ingredients ?? "");
            var floor = sugarFree ? 4 * values["protein_g"] + 9 * values["fat_g"] : estimated;
            if (values["kcal"] < floor - Math.Max(25, floor * 0.25m) ||
                values["kcal"] > estimated + Math.Max(25, estimated * 0.25m))
                errors["kcal"] = "Check the energy and macronutrients. All amounts must use the same per-100 basis.";
            if (product.Basis == "g" && values["protein_g"] + values["carbs_g"] + values["fat_g"] > 105)
                errors["carbs_g"] = "Protein, carbohydrate and fat cannot add up to more than 105 g per 100 g.";
        }

        return product with
        {
            Barcode = barcode,
            Name = Field("name", product.Name, 200, required: true),
            Brand = Field("brand", product.Brand, 120),
            Quantity = Field("quantity", product.Quantity, 80),
            Nutrients = values,
            ServingSize = Field("servingSize", product.ServingSize, 80),
            Ingredients = Field("ingredients", product.Ingredients, 5000),
            FssaiLicense = licence,
            SourceUrl = url,
            AppVersion = Field("appVersion", product.AppVersion, 40),
            NutritionClassification = classification,
            NutritionClassificationEvidence = classificationEvidence,
        };

        string? Field(string key, string? value, int max, bool required = false)
        {
            value = value?.Trim();
            if (string.IsNullOrEmpty(value))
            {
                if (required)
                    errors[key] = "This field is required.";
                return null;
            }
            if (value.Length > max || value.Any(character =>
                char.IsControl(character) && (key != "ingredients" || character is not ('\t' or '\r' or '\n'))))
                errors[key] = $"Use at most {max} characters of plain text.";
            return value;
        }
    }

    internal static string? Reason(string? reason) =>
        reason?.Trim() is { Length: > 0 and <= 300 } text && !text.Any(char.IsControl) ? text : null;

    internal static string SearchText(string text) =>
        string.Concat(text.Normalize(NormalizationForm.FormD).Where(character =>
            CharUnicodeInfo.GetUnicodeCategory(character) != UnicodeCategory.NonSpacingMark))
            .Normalize(NormalizationForm.FormC).ToLowerInvariant();

    internal static bool AllowedSourceUrl(string value)
    {
        if (!Uri.TryCreate(value, UriKind.Absolute, out var url) || url.Scheme != "https" ||
            url.UserInfo.Length > 0 || url.HostNameType != UriHostNameType.Dns || !url.IdnHost.Contains('.'))
            return false;

        var host = url.IdnHost.TrimEnd('.');
        // Sources are citations only. The backend never fetches these URLs.
        return !host.EndsWith(".local", StringComparison.OrdinalIgnoreCase) &&
            !host.EndsWith(".localhost", StringComparison.OrdinalIgnoreCase) &&
            !host.Split('.').Any(label => label.Equals("openfoodfacts", StringComparison.OrdinalIgnoreCase) ||
                label.Equals("openbeautyfacts", StringComparison.OrdinalIgnoreCase) ||
                label.Equals("openproductsfacts", StringComparison.OrdinalIgnoreCase) ||
                label.Equals("openpetfoodfacts", StringComparison.OrdinalIgnoreCase));
    }
}
