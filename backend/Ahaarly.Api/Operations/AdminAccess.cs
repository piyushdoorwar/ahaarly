using Microsoft.AspNetCore.Authentication.JwtBearer;
using Microsoft.IdentityModel.Protocols;
using Microsoft.IdentityModel.Protocols.OpenIdConnect;
using Microsoft.IdentityModel.Tokens;

namespace Ahaarly.Api.Operations;

internal readonly record struct AccessSettings(string Issuer, string Audience);

internal static class AdminAccess
{
    internal static AccessSettings? ReadSettings(IConfiguration configuration)
    {
        var issuer = configuration["CloudflareAccess:Issuer"]?.TrimEnd('/');
        var audience = configuration["CloudflareAccess:Audience"];
        if (!Uri.TryCreate(issuer, UriKind.Absolute, out var team) || team.Scheme != "https" ||
            !team.Host.EndsWith(".cloudflareaccess.com", StringComparison.Ordinal) ||
            team.AbsolutePath != "/" || team.UserInfo != "" || team.Query != "" || team.Fragment != "" ||
            string.IsNullOrWhiteSpace(audience))
            return null;

        return new AccessSettings(issuer, audience);
    }

    internal static void Register(IServiceCollection services)
    {
        services.AddAuthentication(JwtBearerDefaults.AuthenticationScheme)
            .AddJwtBearer();
        services.AddOptions<JwtBearerOptions>(JwtBearerDefaults.AuthenticationScheme)
            .Configure<IConfiguration, IServiceProvider>((options, configuration, provider) =>
            {
                if (ReadSettings(configuration) is not { } settings)
                    return;

                var retriever = provider.GetService<IDocumentRetriever>()
                    ?? new HttpDocumentRetriever { RequireHttps = true };
                options.ConfigurationManager = new ConfigurationManager<OpenIdConnectConfiguration>(
                    settings.Issuer + "/cdn-cgi/access/certs", new SigningKeys(settings.Issuer), retriever);
                options.TokenValidationParameters = new TokenValidationParameters
                {
                    ValidateIssuer = true,
                    ValidIssuer = settings.Issuer,
                    ValidateAudience = true,
                    ValidAudience = settings.Audience,
                    ValidateLifetime = true,
                    RequireExpirationTime = true,
                    RequireSignedTokens = true,
                    ValidateIssuerSigningKey = true,
                    ValidAlgorithms = [SecurityAlgorithms.RsaSha256],
                    ClockSkew = TimeSpan.FromMinutes(1),
                };
                options.Events = new JwtBearerEvents
                {
                    OnMessageReceived = context =>
                    {
                        var assertion = context.Request.Headers["Cf-Access-Jwt-Assertion"];
                        if (assertion.Count == 1)
                            context.Token = assertion[0];
                        else
                            context.NoResult();
                        return Task.CompletedTask;
                    },
                };
            });
        services.AddAuthorization();
    }

    private sealed class SigningKeys(string issuer) : IConfigurationRetriever<OpenIdConnectConfiguration>
    {
        public async Task<OpenIdConnectConfiguration> GetConfigurationAsync(string address,
            IDocumentRetriever retriever, CancellationToken cancellation)
        {
            var jwks = new JsonWebKeySet(await retriever.GetDocumentAsync(address, cancellation));
            var configuration = new OpenIdConnectConfiguration { Issuer = issuer };
            foreach (var key in jwks.GetSigningKeys())
                configuration.SigningKeys.Add(key);

            return configuration;
        }
    }
}
