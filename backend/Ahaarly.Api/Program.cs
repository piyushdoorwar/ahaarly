using System.Threading.RateLimiting;
using Ahaarly.Api.Catalog;
using Ahaarly.Api.Operations;
using Microsoft.AspNetCore.RateLimiting;
using Microsoft.AspNetCore.StaticFiles;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.FileProviders;

var builder = WebApplication.CreateBuilder(new WebApplicationOptions
{
    Args = args,
    WebRootPath = Path.Combine(AppContext.BaseDirectory, "wwwroot"),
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
builder.Services.AddSingleton<UpstreamBudget>();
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
    {
        // Production reaches this listener exclusively through the loopback Tunnel.
        var client = http.Request.Headers["CF-Connecting-IP"].ToString();
        if (!System.Net.IPAddress.TryParse(client, out var address))
            address = http.Connection.RemoteIpAddress;
        if (address is { IsIPv4MappedToIPv6: true })
            address = address.MapToIPv4();
        return RateLimitPartition.GetFixedWindowLimiter(address?.ToString() ?? "local",
            _ => new FixedWindowRateLimiterOptions
            {
                PermitLimit = 60,
                Window = TimeSpan.FromMinutes(1),
                QueueLimit = 0,
            });
    });
});

AdminAccess.Register(builder.Services);
var app = builder.Build();
using (var startup = app.Services.CreateScope())
{
    _ = startup.ServiceProvider.GetRequiredService<CatalogDb>();
}
var adminEnabled = AdminAccess.ReadSettings(app.Configuration) is not null;
app.UseExceptionHandler(error => error.Run(async context =>
{
    context.Response.StatusCode = StatusCodes.Status503ServiceUnavailable;
    await context.Response.WriteAsJsonAsync(new { error = "service_unavailable" });
}));
if (adminEnabled)
{
    app.MapGet("/admin", (LookupSnapshot metrics, HttpContext context) =>
    {
        context.Response.Headers.CacheControl = "no-store";
        return Results.Ok(metrics.Read());
    }).RequireAuthorization();
}

app.MapGet("/api/health", async (CatalogDb database, HttpContext context, CancellationToken cancellation) =>
{
    context.Response.Headers.CacheControl = "no-store";
    return await database.Database.CanConnectAsync(cancellation)
        ? Results.Ok(new { status = "ready" })
        : Results.Json(new { status = "unavailable" }, statusCode: 503);
});
app.MapProductLookup();

var published = app.Configuration["ReleaseDirectory"];
if (!string.IsNullOrWhiteSpace(published) && Directory.Exists(published))
{
    var files = new PhysicalFileProvider(published);
    app.MapGet("/latest.json", (HttpContext context) => PublicManifest(files, "latest.json", context));
    app.MapGet("/releases.json", (HttpContext context) => PublicManifest(files, "releases.json", context));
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
