using System.IdentityModel.Tokens.Jwt;
using System.Security.Claims;
using Microsoft.IdentityModel.Protocols;
using Microsoft.IdentityModel.Protocols.OpenIdConnect;
using Microsoft.IdentityModel.Tokens;

namespace Ahaarly.Api.Identity;

internal sealed record GoogleIdentity(
    string Sub,
    string Email,
    string DisplayName,
    string? PictureUrl);

internal interface IGoogleJwksRetriever
{
    IDocumentRetriever Retriever { get; }
}

internal sealed class HttpGoogleJwksRetriever : IGoogleJwksRetriever
{
    public IDocumentRetriever Retriever { get; } = new HttpDocumentRetriever { RequireHttps = true };
}

internal sealed class GoogleTokenVerifier
{
    private static readonly string[] Issuers = ["https://accounts.google.com", "accounts.google.com"];
    private static readonly TimeSpan Skew = TimeSpan.FromMinutes(1);
    private readonly string webClientId;
    private readonly ConfigurationManager<OpenIdConnectConfiguration> configuration;
    private readonly TimeProvider time;

    public GoogleTokenVerifier(
        IConfiguration config,
        TimeProvider timeProvider,
        IGoogleJwksRetriever? jwksRetriever = null)
    {
        webClientId = config["GoogleAuth:WebClientId"]?.Trim() ?? "";
        if (string.IsNullOrWhiteSpace(webClientId))
            throw new InvalidOperationException("Configure GoogleAuth__WebClientId.");

        var certsUrl = config["GoogleAuth:CertsUrl"]?.Trim();
        if (string.IsNullOrWhiteSpace(certsUrl))
            certsUrl = "https://www.googleapis.com/oauth2/v3/certs";
        if (!Uri.TryCreate(certsUrl, UriKind.Absolute, out var certsUri) ||
            certsUri.Scheme != Uri.UriSchemeHttps &&
            !(certsUri.Scheme == Uri.UriSchemeHttp && (certsUri.IsLoopback || certsUri.Host == "provider")))
            throw new InvalidOperationException("GoogleAuth:CertsUrl must use HTTPS.");

        time = timeProvider;
        var retriever = jwksRetriever?.Retriever
            ?? new HttpDocumentRetriever { RequireHttps = certsUri.Scheme == Uri.UriSchemeHttps };
        configuration = new ConfigurationManager<OpenIdConnectConfiguration>(
            certsUrl, new GoogleSigningKeys(), retriever);
    }

    internal async Task<GoogleIdentity?> VerifyAsync(string? idToken, CancellationToken cancellation)
    {
        if (string.IsNullOrWhiteSpace(idToken) || idToken.Length > 8192)
            return null;

        OpenIdConnectConfiguration oidc;
        try
        {
            oidc = await configuration.GetConfigurationAsync(cancellation);
        }
        catch (Exception ex) when (ex is not OperationCanceledException || !cancellation.IsCancellationRequested)
        {
            throw new HttpRequestException("Google signing keys are unavailable.", ex);
        }

        var handler = new JwtSecurityTokenHandler { MapInboundClaims = false };
        var parameters = new TokenValidationParameters
        {
            ValidateIssuer = true,
            ValidIssuers = Issuers,
            ValidateAudience = true,
            ValidAudience = webClientId,
            ValidateIssuerSigningKey = true,
            IssuerSigningKeys = oidc.SigningKeys,
            RequireSignedTokens = true,
            RequireExpirationTime = true,
            ValidateLifetime = true,
            ValidAlgorithms = [SecurityAlgorithms.RsaSha256],
            LifetimeValidator = (notBefore, expires, _, _) =>
            {
                if (expires is null)
                    return false;
                var now = time.GetUtcNow().UtcDateTime;
                if (notBefore is { } start && now + Skew < start)
                    return false;
                return now - Skew < expires.Value;
            },
        };

        var result = await handler.ValidateTokenAsync(idToken, parameters);
        if (!result.IsValid || result.ClaimsIdentity is not { } claims)
            return null;

        var sub = Claim(claims, "sub");
        var email = Claim(claims, "email");
        var verified = Claim(claims, "email_verified");
        if (sub is null || sub.Length > 128 || email is null || email.Length > 320 ||
            !string.Equals(verified, "true", StringComparison.OrdinalIgnoreCase))
            return null;

        var name = Claim(claims, "name");
        if (string.IsNullOrWhiteSpace(name))
            name = email.Split('@')[0];
        if (name.Length > 200)
            name = name[..200];

        var picture = Claim(claims, "picture");
        if (picture is not null && (picture.Length > 1024 ||
            !Uri.TryCreate(picture, UriKind.Absolute, out var uri) || uri.Scheme != Uri.UriSchemeHttps))
            picture = null;

        return new GoogleIdentity(sub, email, name, picture);
    }

    private static string? Claim(ClaimsIdentity identity, string type)
    {
        var value = identity.FindFirst(type)?.Value?.Trim();
        return string.IsNullOrEmpty(value) ? null : value;
    }

    private sealed class GoogleSigningKeys : IConfigurationRetriever<OpenIdConnectConfiguration>
    {
        public async Task<OpenIdConnectConfiguration> GetConfigurationAsync(
            string address, IDocumentRetriever retriever, CancellationToken cancellation)
        {
            var jwks = new JsonWebKeySet(await retriever.GetDocumentAsync(address, cancellation));
            var config = new OpenIdConnectConfiguration();
            foreach (var key in jwks.GetSigningKeys())
                config.SigningKeys.Add(key);
            return config;
        }
    }
}
