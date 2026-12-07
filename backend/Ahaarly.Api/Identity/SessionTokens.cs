using System.Security.Cryptography;
using System.Text;

namespace Ahaarly.Api.Identity;

internal static class SessionTokens
{
    internal static string Create()
    {
        Span<byte> raw = stackalloc byte[32];
        RandomNumberGenerator.Fill(raw);
        return Convert.ToBase64String(raw)
            .TrimEnd('=')
            .Replace('+', '-')
            .Replace('/', '_');
    }

    internal static string? Hash(string? token)
    {
        if (string.IsNullOrWhiteSpace(token) || token.Length is < 32 or > 128)
            return null;

        foreach (var ch in token)
        {
            if (!char.IsAsciiLetterOrDigit(ch) && ch is not ('-' or '_'))
                return null;
        }

        var bytes = Encoding.ASCII.GetBytes(token);
        return Convert.ToHexStringLower(SHA256.HashData(bytes));
    }
}
