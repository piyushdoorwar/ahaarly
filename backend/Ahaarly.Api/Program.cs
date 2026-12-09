using System.Diagnostics;
using System.Threading.RateLimiting;
using Ahaarly.Api.Catalog;
using Ahaarly.Api.Identity;
using Ahaarly.Api.Operations;
using Microsoft.AspNetCore.Diagnostics;
using Microsoft.AspNetCore.RateLimiting;
using Microsoft.AspNetCore.StaticFiles;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.FileProviders;

var builder = WebApplication.CreateBuilder(new WebApplicationOptions
{
    Args = args,
    WebRootPath = Environment.GetEnvironmentVariable("AHAARLY_SITE_DIRECTORY")
        ?? Path.Combine(AppContext.BaseDirectory, "wwwroot"),
});
builder.Logging.AddFilter("Microsoft.AspNetCore", LogLevel.Warning);
builder.Logging.AddFilter("Microsoft.EntityFrameworkCore.Database.Command", LogLevel.Warning);

builder.Services.AddDbContext<CatalogDb>((provider, options) =>
{
    var connection = provider.GetRequiredService<IConfiguration>().GetConnectionString("Catalog")
        ?? throw new InvalidOperationException("Configure ConnectionStrings__Catalog.");
    options.UseNpgsql(connection);
});
builder.Services.AddScoped<ProductCatalog>();
builder.Services.AddSingleton<LookupLocks>();
builder.Services.AddSingleton<LookupSnapshot>();
builder.Services.AddSingleton<HttpTelemetryBuffer>();
builder.Services.AddSingleton<TelemetryReporter>();
builder.Services.AddHostedService(provider => provider.GetRequiredService<TelemetryReporter>());
builder.Services.AddHttpClient(TelemetryReporter.HttpClientName, client =>
{
    client.Timeout = TimeSpan.FromSeconds(5);
    client.DefaultRequestHeaders.UserAgent.ParseAdd("Ahaarly-Backend/1.0");
}).RemoveAllLoggers();
builder.Services.AddSingleton<UpstreamBudget>();
builder.Services.AddSingleton<GoogleTokenVerifier>();
builder.Services.AddSingleton(TimeProvider.System);
builder.Services.ConfigureHttpJsonOptions(options =>
    options.SerializerOptions.DefaultIgnoreCondition =
        System.Text.Json.Serialization.JsonIgnoreCondition.WhenWritingNull);
builder.Services.AddHttpClient<OpenFoodFacts>((provider, client) =>
{
    var configuration = provider.GetRequiredService<IConfiguration>();
    client.BaseAddress = new Uri(configuration["OpenFoodFacts:BaseAddress"]
        ?? "https://world.openfoodfacts.org/");
    client.Timeout = TimeSpan.FromSeconds(5);
    client.MaxResponseContentBufferSize = 512_000;
    client.DefaultRequestHeaders.UserAgent.ParseAdd("Ahaarly/1.0 (https://ahaarly.piyushdoorwar.com)");
}).RemoveAllLoggers();
builder.Services.AddRateLimiter(options =>
{
    options.RejectionStatusCode = StatusCodes.Status429TooManyRequests;
    options.AddPolicy("public-lookup", http =>
        RateLimitPartition.GetFixedWindowLimiter(ClientPartitionKey(http),
            _ => new FixedWindowRateLimiterOptions
            {
                PermitLimit = 60,
                Window = TimeSpan.FromMinutes(1),
                QueueLimit = 0,
            }));
    options.AddPolicy("public-auth", http =>
        RateLimitPartition.GetFixedWindowLimiter("auth:" + ClientPartitionKey(http),
            _ => new FixedWindowRateLimiterOptions
            {
                PermitLimit = 20,
                Window = TimeSpan.FromMinutes(1),
                QueueLimit = 0,
            }));
});

AdminAccess.Register(builder.Services);
var app = builder.Build();
using (var startup = app.Services.CreateScope())
{
    _ = startup.ServiceProvider.GetRequiredService<CatalogDb>();
}
var adminEnabled = AdminAccess.ReadSettings(app.Configuration) is not null;
app.Use(async (context, next) =>
{
    if (context.Request.Path.StartsWithSegments("/api/health"))
    {
        await next(context);
        return;
    }

    var start = Stopwatch.GetTimestamp();
    await next(context);
    var elapsedMs = Stopwatch.GetElapsedTime(start).TotalMilliseconds;
    context.RequestServices.GetRequiredService<HttpTelemetryBuffer>()
        .Record(context.Response.StatusCode, elapsedMs);
});
app.UseExceptionHandler(error => error.Run(async context =>
{
    var failure = context.Features.Get<IExceptionHandlerFeature>()?.Error;
    context.RequestServices.GetRequiredService<TelemetryReporter>()
        .EnqueueServerError(context, StatusCodes.Status503ServiceUnavailable, failure);
    context.Response.StatusCode = StatusCodes.Status503ServiceUnavailable;
    await context.Response.WriteAsJsonAsync(new { error = "service_unavailable" });
}));
if (adminEnabled)
{
    app.MapGet("/admin", async (
        LookupSnapshot metrics, CatalogDb database, TimeProvider time,
        HttpContext context, CancellationToken cancellation) =>
    {
        context.Response.Headers.CacheControl = "no-store";
        var now = time.GetUtcNow();
        var activeCutoff = now - TimeSpan.FromDays(30);
        var totalUsers = await database.Users.CountAsync(cancellation);
        var activeUsersLast30Days = await database.Users
            .CountAsync(user => user.DisabledAt == null && user.LastSeenAt >= activeCutoff, cancellation);
        var activeSessions = await database.Sessions
            .CountAsync(session => session.RevokedAt == null && session.ExpiresAt > now &&
                session.User.DisabledAt == null, cancellation);
        return Results.Ok(metrics.Read(totalUsers, activeUsersLast30Days, activeSessions));
    }).RequireAuthorization();
}

app.MapGet("/api/health", async (CatalogDb database, HttpContext context, CancellationToken cancellation) =>
{
    context.Response.Headers.CacheControl = "no-store";
    return await database.Database.CanConnectAsync(cancellation)
        ? Results.Ok(new { status = "ready" })
        : Results.Json(new { status = "unavailable" }, statusCode: 503);
});
app.MapUserAuth();
app.MapProductLookup();

var published = app.Configuration["ReleaseDirectory"];
PhysicalFileProvider? releaseManifests = null;
if (!string.IsNullOrWhiteSpace(published) && Directory.Exists(published))
{
    var manifestDirectory = app.Configuration["ReleaseManifestDirectory"] ?? published;
    var manifests = new PhysicalFileProvider(manifestDirectory);
    releaseManifests = manifests;
    app.MapGet("/latest.json", (HttpContext context) => PublicManifest(manifests, "latest.json", context));
    app.MapGet("/releases.json", (HttpContext context) => PublicManifest(manifests, "releases.json", context));
    var downloads = Path.Combine(published, "downloads");
    if (Directory.Exists(downloads))
    {
        var contentTypes = new FileExtensionContentTypeProvider();
        contentTypes.Mappings[".apk"] = "application/vnd.android.package-archive";
        app.UseStaticFiles(new StaticFileOptions
        {
            FileProvider = new PhysicalFileProvider(downloads),
            RequestPath = "/downloads",
            ContentTypeProvider = contentTypes,
            OnPrepareResponse = response =>
                response.Context.Response.Headers.CacheControl = "public, max-age=31536000, immutable",
        });
    }
}

app.UseDefaultFiles();
app.UseStaticFiles();
app.UseRouting();
app.UseRateLimiter();
if (releaseManifests is { } activeManifests)
{
    app.Use(async (context, next) =>
    {
        if (!AndroidCompatibility.AppliesTo(context.Request.Path) ||
            await AndroidCompatibility.ReadMinimum(activeManifests, context.RequestAborted) is not { } minimum ||
            !AndroidCompatibility.RequiresUpgrade(context.Request, minimum))
        {
            await next(context);
            return;
        }
        context.Response.Headers.CacheControl = "no-store";
        context.Response.StatusCode = StatusCodes.Status426UpgradeRequired;
        await context.Response.WriteAsJsonAsync(new
        {
            error = "update_required",
            min_supported = minimum.ToString(),
        });
    });
}
if (adminEnabled)
{
    app.UseAuthentication();
    app.UseAuthorization();
}

var notFound = Path.Combine(app.Environment.WebRootPath, "404.html");
app.MapFallback((HttpContext context) =>
{
    if (context.Request.Path.StartsWithSegments("/api") ||
        context.Request.Path.StartsWithSegments("/admin") || !File.Exists(notFound))
        return Results.NotFound();

    context.Response.StatusCode = StatusCodes.Status404NotFound;
    return Results.File(notFound, "text/html; charset=utf-8");
});
app.Run();

static string ClientPartitionKey(HttpContext http)
{
    // Production reaches this listener exclusively through the loopback Tunnel.
    var client = http.Request.Headers["CF-Connecting-IP"].ToString();
    if (!System.Net.IPAddress.TryParse(client, out var address))
        address = http.Connection.RemoteIpAddress;
    if (address is { IsIPv4MappedToIPv6: true })
        address = address.MapToIPv4();
    return address?.ToString() ?? "local";
}

static IResult PublicManifest(IFileProvider provider, string name, HttpContext context)
{
    context.Response.Headers.CacheControl = "no-cache";
    var file = provider.GetFileInfo(name);
    if (!file.Exists)
        return Results.Json(new { }, statusCode: StatusCodes.Status503ServiceUnavailable);
    return Results.File(file.PhysicalPath!, "application/json; charset=utf-8",
        lastModified: file.LastModified);
}

public partial class Program;
