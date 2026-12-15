using System.Globalization;
using System.Security.Cryptography;
using System.Text;

namespace Ahaarly.Api.Admin;

/// <summary>Spec 35 configuration. Prices and the default model always come from here,
/// never from code (AV-05, AV-17).</summary>
internal sealed class AdminAiSettings(IConfiguration configuration)
{
    internal const string NotConfigured = "AI checks are not configured.";

    /// <summary>AV-01: a 32-byte key, base64 in <c>AdminAi:KeyEncryptionKey</c>.</summary>
    internal byte[]? EncryptionKey
    {
        get
        {
            var text = configuration["AdminAi:KeyEncryptionKey"];
            if (string.IsNullOrWhiteSpace(text))
                return null;
            try
            {
                var bytes = Convert.FromBase64String(text.Trim());
                return bytes.Length == 32 ? bytes : null;
            }
            catch (FormatException)
            {
                return null;
            }
        }
    }

    internal bool Configured => EncryptionKey is not null;
    internal string? DefaultModel => configuration["AdminAi:DefaultModel"] is { Length: > 0 } model ? model.Trim() : null;
    internal int DailyChecks => Number("AdminAi:DailyChecks", 50, 1, 10_000);
    internal TimeSpan Timeout => TimeSpan.FromSeconds(Number("AdminAi:TimeoutSeconds", 90, 5, 600));
    internal int WebSearchMaxUses => Number("AdminAi:WebSearchMaxUses", 5, 1, 20);
    internal int MaxTokens => Number("AdminAi:MaxTokens", 16_000, 1_000, 128_000);

    /// <summary>AV-17: US dollars per million tokens and per thousand searches, per model.</summary>
    internal ModelPrice? Price(string model)
    {
        var section = configuration.GetSection("AdminAi:Prices:" + model);
        return Decimal(section["InputPerMillion"]) is { } input && Decimal(section["OutputPerMillion"]) is { } output
            ? new ModelPrice(input, output, Decimal(section["SearchesPerThousand"]) ?? 0)
            : null;
    }

    internal bool Allowed(string email) =>
        Ahaarly.Api.Operations.AdminAccess.IsAllowed(configuration, "Admin:AllowedEmails", email);

    private int Number(string key, int fallback, int min, int max) =>
        int.TryParse(configuration[key], NumberStyles.Integer, CultureInfo.InvariantCulture, out var value) &&
        value >= min && value <= max ? value : fallback;

    private static decimal? Decimal(string? text) =>
        decimal.TryParse(text, NumberStyles.Number, CultureInfo.InvariantCulture, out var value) && value >= 0 ? value : null;
}

internal sealed record ModelPrice(decimal InputPerMillion, decimal OutputPerMillion, decimal SearchesPerThousand)
{
    internal decimal Estimate(long input, long output, int searches) =>
        decimal.Round(input * InputPerMillion / 1_000_000m + output * OutputPerMillion / 1_000_000m +
            searches * SearchesPerThousand / 1_000m, 4);
}

/// <summary>AV-01, AV-04: AES-256-GCM bound to the operator's normalised email, so one
/// operator's ciphertext cannot be opened as another's.</summary>
internal static class AdminAiCrypto
{
    private const int NonceSize = 12;
    private const int TagSize = 16;

    internal static string Normalise(string email) => email.Trim().ToLowerInvariant();

    internal static byte[] Seal(byte[] key, string email, string secret)
    {
        var plain = Encoding.UTF8.GetBytes(secret);
        var nonce = RandomNumberGenerator.GetBytes(NonceSize);
        var tag = new byte[TagSize];
        var cipher = new byte[plain.Length];
        using (var aes = new AesGcm(key, TagSize))
            aes.Encrypt(nonce, plain, cipher, tag, Context(email));
        CryptographicOperations.ZeroMemory(plain);
        return [.. nonce, .. tag, .. cipher];
    }

    internal static string? Open(byte[] key, string email, byte[] sealedValue)
    {
        if (sealedValue.Length <= NonceSize + TagSize)
            return null;
        var plain = new byte[sealedValue.Length - NonceSize - TagSize];
        try
        {
            using var aes = new AesGcm(key, TagSize);
            aes.Decrypt(sealedValue.AsSpan(0, NonceSize), sealedValue.AsSpan(NonceSize + TagSize),
                sealedValue.AsSpan(NonceSize, TagSize), plain, Context(email));
            return Encoding.UTF8.GetString(plain);
        }
        catch (CryptographicException)
        {
            return null;
        }
        finally
        {
            CryptographicOperations.ZeroMemory(plain);
        }
    }

    private static byte[] Context(string email) => Encoding.UTF8.GetBytes("ahaarly-admin-ai-key:v1:" + Normalise(email));
}
