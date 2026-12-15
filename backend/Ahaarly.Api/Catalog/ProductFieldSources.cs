namespace Ahaarly.Api.Catalog;

/// <summary>Spec 35 AV-16: keeps the server-owned <c>fieldSources</c> map in step with the values.</summary>
internal static class ProductFieldSources
{
    /// <summary>Keeps an entry from <paramref name="before"/> only while its value is unchanged,
    /// drops every entry when a new label-photo draft supplies the field, and adds the
    /// operator's applied values. Whatever the candidate itself carried is ignored.</summary>
    internal static ProductData Carry(ProductData candidate, ProductData? before, bool newDraft,
        IReadOnlyDictionary<string, FieldSource>? applied = null)
    {
        var values = candidate.Nutrients ?? [];
        var earlier = before?.Nutrients ?? [];
        var map = new SortedDictionary<string, FieldSource>(StringComparer.Ordinal);
        foreach (var (field, source) in before?.FieldSources ?? [])
        {
            if (!values.TryGetValue(field, out var value) || !earlier.TryGetValue(field, out var previous) || value != previous)
                continue;
            if (newDraft && candidate.Source == "label_photo")
                continue;
            map[field] = source;
        }
        foreach (var (field, source) in applied ?? new Dictionary<string, FieldSource>())
            if (values.ContainsKey(field))
                map[field] = source;
        return candidate with { FieldSources = map.Count == 0 ? null : new Dictionary<string, FieldSource>(map, StringComparer.Ordinal) };
    }
}
