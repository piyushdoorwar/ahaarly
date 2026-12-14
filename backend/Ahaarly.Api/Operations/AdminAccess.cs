using Ahaarly.Api.Admin;
using Microsoft.AspNetCore.Authentication;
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
                options.MapInboundClaims = false;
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
                        if (assertion.Count == 1 && !string.IsNullOrWhiteSpace(assertion[0]))
                            context.Token = assertion[0];
                        else
                            context.NoResult();
                        return Task.CompletedTask;
                    },
                };
            });
        services.AddAuthorization();
    }

    internal static bool IsAllowed(IConfiguration configuration, string key, string? email)
    {
        if (string.IsNullOrWhiteSpace(email))
            return false;
        var section = configuration.GetSection(key);
        return (section.Value ?? "").Split(',', StringSplitOptions.TrimEntries | StringSplitOptions.RemoveEmptyEntries)
            .Concat(section.GetChildren().Select(child => child.Value?.Trim()))
            .Contains(email, StringComparer.OrdinalIgnoreCase);
    }

    internal static bool SameOrigin(HttpRequest request, IConfiguration configuration, bool required)
    {
        var origin = request.Headers.Origin;
        var expected = configuration["Admin:Origin"] ?? "https://ahaarly.piyushdoorwar.com";
        return origin.Count == 0 ? !required : origin.Count == 1 &&
            string.Equals(origin[0], expected, StringComparison.OrdinalIgnoreCase);
    }

    internal static string Actor(HttpContext http) => (string)http.Items[typeof(AdminAccess)]!;

    internal static async ValueTask<object?> Filter(EndpointFilterInvocationContext context,
        EndpointFilterDelegate next)
    {
        var http = context.HttpContext;
        var configuration = http.RequestServices.GetRequiredService<IConfiguration>();
        var mcp = http.Request.Path.Equals("/admin/mcp", StringComparison.OrdinalIgnoreCase) ||
            http.Request.Path.Equals("/admin/mcp/", StringComparison.OrdinalIgnoreCase);
        http.Response.Headers.CacheControl = "no-store";
        http.Response.Headers.ContentSecurityPolicy =
            "default-src 'none'; script-src 'self'; connect-src 'self'; style-src 'self'; img-src 'self'; font-src 'self'; form-action 'self'; base-uri 'none'; frame-ancestors 'none'";
        http.Response.Headers.XContentTypeOptions = "nosniff";
        http.Response.Headers["Referrer-Policy"] = "same-origin";

        var api = mcp || http.Request.Path.Equals("/admin/stats", StringComparison.OrdinalIgnoreCase);
        var auth = await http.AuthenticateAsync(JwtBearerDefaults.AuthenticationScheme);
        if (!auth.Succeeded || auth.Principal is null)
            return api ? Results.StatusCode(mcp ? 403 : 401) : AdminViews.AccessProblem(401);

        var email = auth.Principal.FindFirst("email")?.Value;
        var service = auth.Principal.FindFirst("common_name")?.Value;
        if (string.IsNullOrWhiteSpace(email) && mcp && !string.IsNullOrWhiteSpace(service))
            email = configuration.GetSection("Admin:McpServiceTokens").GetChildren()
                .FirstOrDefault(entry => string.Equals(entry["ClientId"], service, StringComparison.Ordinal))?["Email"];
        if (!IsAllowed(configuration, "Admin:AllowedEmails", email) ||
            !SameOrigin(http.Request, configuration, required: !mcp && HttpMethods.IsPost(http.Request.Method)))
            return api ? Results.StatusCode(403) : AdminViews.AccessProblem(403);
        http.Items[typeof(AdminAccess)] = email!.ToLowerInvariant();
        http.RequestServices.GetRequiredService<Ahaarly.Api.Catalog.RowActor>().Name = email.ToLowerInvariant();
        return await next(context);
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
