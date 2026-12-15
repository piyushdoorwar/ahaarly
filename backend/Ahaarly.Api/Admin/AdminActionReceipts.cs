using System.Security.Cryptography;
using Ahaarly.Api.Operations;

namespace Ahaarly.Api.Admin;

// WS-08/10: a short-lived notification, not an authorization or mutation token.
// Process-local for the single origin; restart/eviction loses the notice,
// never manufactures success or affects the committed catalog/audit record.
internal sealed class AdminActionReceipts(TimeProvider time)
{
    private const int Capacity = 1024;
    private static readonly TimeSpan Lifetime = TimeSpan.FromMinutes(5);
    private sealed record Receipt(string Actor, string Destination, string Code, DateTimeOffset Until);
    private readonly object gate = new();
    private readonly Dictionary<string, Receipt> receipts = new(StringComparer.Ordinal);

    internal string Issue(string actor, string destination, string code)
    {
        lock (gate)
        {
            var now = time.GetUtcNow();
            foreach (var expired in receipts.Where(x => x.Value.Until <= now).Select(x => x.Key).ToArray())
                receipts.Remove(expired);
            if (receipts.Count >= Capacity)
                receipts.Remove(receipts.MinBy(x => x.Value.Until).Key);
            string token;
            do { token = Convert.ToHexString(RandomNumberGenerator.GetBytes(24)).ToLowerInvariant(); }
            while (receipts.ContainsKey(token));
            receipts.Add(token, new(actor, destination, code, now.Add(Lifetime)));
            return token;
        }
    }

    internal string? Consume(string token, string actor, string destination)
    {
        if (token.Length != 48 || !token.All(c => char.IsAsciiHexDigit(c))) return null;
        lock (gate)
        {
            if (!receipts.TryGetValue(token, out var receipt)) return null;
            if (receipt.Until <= time.GetUtcNow()) { receipts.Remove(token); return null; }
            if (receipt.Actor != actor || receipt.Destination != destination) return null;
            receipts.Remove(token);
            return receipt.Code;
        }
    }

    internal static string? Consume(HttpContext http)
    {
        if (!HttpMethods.IsGet(http.Request.Method) || http.Request.Query["receipt"].Count != 1) return null;
        var token = http.Request.Query["receipt"].ToString();
        var query = http.Request.QueryString.Value ?? "";
        // Issue appends the opaque token as the final query parameter. Bind to
        // the exact original destination, including validated queue filters/page.
        var suffix = (query.StartsWith("?receipt=", StringComparison.Ordinal) ? "?receipt=" : "&receipt=") + token;
        if (!query.EndsWith(suffix, StringComparison.Ordinal)) return null;
        var destination = (http.Request.Path.Value ?? "") + query[..^suffix.Length];
        return http.RequestServices.GetRequiredService<AdminActionReceipts>()
            .Consume(token, AdminAccess.Actor(http), destination);
    }
}
