using System.Diagnostics;
using System.Threading.RateLimiting;
using Ahaarly.Api.Catalog;
using Ahaarly.Api.Admin;
using Ahaarly.Api.Credits;
using Ahaarly.Api.Identity;
using Ahaarly.Api.Operations;
using Ahaarly.Api.Learning;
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
builder.Services.AddScoped<RowActor>();
builder.Services.AddSingleton<LookupSnapshot>();
builder.Services.AddSingleton(provider => new CatalogDemandStore(provider.GetRequiredService<TimeProvider>()));
builder.Services.AddHostedService<CatalogDemandRetention>();
builder.Services.AddSingleton<HttpTelemetryBuffer>();
builder.Services.AddSingleton<HealthProbeCache>();
builder.Services.AddSingleton<DownloadTelemetryBuffer>();
builder.Services.AddSingleton<TelemetryReporter>();
builder.Services.AddHostedService(provider => provider.GetRequiredService<TelemetryReporter>());
builder.Services.AddHttpClient(TelemetryReporter.HttpClientName, client =>
{
    client.Timeout = TimeSpan.FromSeconds(5);
    client.DefaultRequestHeaders.UserAgent.ParseAdd("Ahaarly-Backend/1.0");
}).RemoveAllLoggers();
builder.Services.AddSingleton<GoogleTokenVerifier>();
builder.Services.AddSingleton(TimeProvider.System);
builder.Services.AddSingleton<AdminActionReceipts>();
builder.Services.AddSingleton<AdminAiSettings>();
builder.Services.AddSingleton<IAnthropicGateway, AnthropicSdkGateway>();
builder.Services.AddSingleton<AdminAiLocks>();
builder.Services.AddHostedService<AdminAiKeyCleanup>();
builder.Services.AddSingleton<ReportRateLimit>();
builder.Services.AddHostedService<ReportRetention>();
builder.Services.AddHostedService<DeletionRetention>();
builder.Services.AddSingleton<AccountRateLimit>();
builder.Services.AddSingleton<AccountAdmission>();
builder.Services.AddSingleton<AuthNonceStore>();
builder.Services.AddHostedService<AccountAdmissionReconciliation>();
builder.Services.AddSingleton<HostedAiConfigCache>();
builder.Services.AddSingleton<ApproximateActionCostsCache>();
builder.Services.AddSingleton<VoucherRedeemIdempotencyCache>();
builder.Services.AddSingleton<CatalogDraftIdempotencyCache>();
builder.Services.AddSingleton<AdminFormIdempotencyCache>();
builder.Services.AddSingleton<AdminModelListCache>();
builder.Services.AddSingleton<HostedAiKeyStore>();
builder.Services.AddSingleton<CreditsLedger>();
builder.Services.AddHostedService<CreditsMaintenanceService>();
builder.Services.AddSingleton<VoucherAbuseTracker>();
builder.Services.AddSingleton<VoucherService>();
builder.Services.AddSingleton<HostedAiRateLimit>();
builder.Services.AddSingleton<BarcodeLookupRateLimit>();
builder.Services.AddSingleton<CatalogSearchRateLimit>();
builder.Services.AddSingleton<HostedAiProxyOptions>();
builder.Services.AddSingleton<IHostedAnthropicTransport, HttpHostedAnthropicTransport>();
// PI-05, PI-20..PI-26: Play Integrity, log-only. Capture on the request path; decode in the worker.
builder.Services.AddSingleton<PlayIntegritySettingsCache>();
builder.Services.AddSingleton<PlayIntegrityServiceConfig>();
builder.Services.AddSingleton<PlayIntegrityQueue>();
builder.Services.AddSingleton<PlayIntegrityMonitor>();
builder.Services.AddSingleton<PlayIntegrityCollector>();
builder.Services.AddSingleton<IPlayIntegrityDecoder, GooglePlayIntegrityDecoder>();
builder.Services.AddSingleton<PlayIntegrityProcessor>();
builder.Services.AddHostedService<PlayIntegrityWorker>();
builder.Services.AddHttpClient(GooglePlayIntegrityDecoder.HttpClientName, client =>
{
    client.Timeout = TimeSpan.FromSeconds(15);
    client.DefaultRequestHeaders.UserAgent.ParseAdd("Ahaarly-Backend/1.0");
}).RemoveAllLoggers()
  // The request carries a Google access token; never follow a redirect with it.
  .ConfigurePrimaryHttpMessageHandler(() => new SocketsHttpHandler
  {
      AllowAutoRedirect = false,
      PooledConnectionLifetime = TimeSpan.FromMinutes(5),
  });
// BL-04..BL-46: Google Play Billing. Everything is optional until the operator's console steps are done.
builder.Services.AddSingleton<PlayBillingServiceConfig>();
builder.Services.AddSingleton<PlayBillingSettingsCache>();
builder.Services.AddSingleton<PlayBillingMonitor>();
builder.Services.AddSingleton<PlayPurchaseLocks>();
builder.Services.AddSingleton<PlayPurchaseRateLimit>();
builder.Services.AddSingleton<PlayBillingSignal>();
builder.Services.AddSingleton<IPlayDeveloperApi, GooglePlayDeveloperApi>();
builder.Services.AddSingleton<IRtdnSignatureVerifier, GoogleRtdnSignatureVerifier>();
builder.Services.AddSingleton<PlayPurchaseProcessor>();
builder.Services.AddSingleton<PlayBillingJobs>();
builder.Services.AddHostedService<PlayBillingWorker>();
builder.Services.AddHttpClient(GooglePlayDeveloperApi.HttpClientName, client =>
{
    client.Timeout = TimeSpan.FromSeconds(15);
    client.DefaultRequestHeaders.UserAgent.ParseAdd("Ahaarly-Backend/1.0");
}).RemoveAllLoggers()
  // The request carries a Google access token and a purchase token; never follow a redirect with them.
  .ConfigurePrimaryHttpMessageHandler(() => new SocketsHttpHandler
  {
      AllowAutoRedirect = false,
      PooledConnectionLifetime = TimeSpan.FromMinutes(5),
  });
builder.Services.AddHttpClient(HttpHostedAnthropicTransport.HttpClientName, client =>
{
    client.Timeout = Timeout.InfiniteTimeSpan;
    client.DefaultRequestHeaders.UserAgent.ParseAdd("Ahaarly-HostedAi/1.0");
}).RemoveAllLoggers()
  // The request carries Ahaarly's Anthropic key in a custom header, which .NET does not strip on a
  // redirect, so never follow one.
  .ConfigurePrimaryHttpMessageHandler(() => new SocketsHttpHandler
  {
      AllowAutoRedirect = false,
      PooledConnectionLifetime = TimeSpan.FromMinutes(5),
  });
LearningWorkerRegistration.Register(builder.Services, builder.Configuration, builder.Environment.EnvironmentName);
builder.Services.ConfigureHttpJsonOptions(options =>
    options.SerializerOptions.DefaultIgnoreCondition =
        System.Text.Json.Serialization.JsonIgnoreCondition.WhenWritingNull);
builder.Services.AddRateLimiter(options =>
{
    options.RejectionStatusCode = StatusCodes.Status429TooManyRequests;
    options.OnRejected = async (context, cancellation) =>
    {
        AccountRateLimit.SetRetryHeaders(context.HttpContext.Response, context.Lease);
        await context.HttpContext.Response.WriteAsJsonAsync(new { error = "rate_limited" }, cancellation);
    };
    options.AddPolicy("public-auth", http =>
        RateLimitPartition.GetFixedWindowLimiter("auth:" + ClientPartitionKey(http),
            _ => new FixedWindowRateLimiterOptions
            {
                PermitLimit = AccountRateLimit.ReadLimit(builder.Configuration, "SignInPerMinute", 20),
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
// PB-15: writes caused by a phone request are attributed to "app"; /admin and MCP override this
// with the operator's email in AdminAccess.Filter, and everything else stays "system".
app.Use((context, next) =>
{
    if (context.Request.Path.StartsWithSegments("/api"))
        context.RequestServices.GetRequiredService<RowActor>().Name = RowActor.App;
    return next(context);
});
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
    // BE-6: a malformed or oversize request is the client's fault, not a server error.
    if (failure is BadHttpRequestException bad)
    {
        context.Response.StatusCode = bad.StatusCode;
        await context.Response.WriteAsJsonAsync(new
        {
            error = bad.StatusCode == StatusCodes.Status413PayloadTooLarge ? "body_too_large" : "bad_request",
        });
        return;
    }

    // BE-26: only database and transient failures are 503 (retryable); anything else is a bug and a 500.
    var transient = failure is System.Data.Common.DbException or TimeoutException or Microsoft.EntityFrameworkCore.DbUpdateException ||
        failure?.InnerException is System.Data.Common.DbException;
    var status = transient ? StatusCodes.Status503ServiceUnavailable : StatusCodes.Status500InternalServerError;
    context.RequestServices.GetRequiredService<TelemetryReporter>()
        .EnqueueServerError(context, status, failure);
    context.Response.StatusCode = status;
    await context.Response.WriteAsJsonAsync(new { error = transient ? "service_unavailable" : "internal_error" });
}));
if (adminEnabled)
    app.MapAdmin();

app.MapGet("/api/health", async (CatalogDb database, HealthProbeCache healthCache, HttpContext context, CancellationToken cancellation) =>
{
    context.Response.Headers.CacheControl = "no-store";
    // BE-31: this is anonymous, so reuse one DB probe for a few seconds.
    var ready = await healthCache.GetAsync(() => database.Database.CanConnectAsync(cancellation));
    return ready
        ? Results.Ok(new { status = "ready" })
        : Results.Json(new { status = "unavailable" }, statusCode: 503);
});
app.MapUserAuth();
app.MapAiReports();
app.MapAccountDeletion();
app.MapProductLookup();
app.MapHostedAiProxy();
app.MapCreditsEndpoints();
app.MapPlayBillingNotifications();

// WS-03: no indexing even for unauthorized, missing or disabled admin routes.
app.Use((context, next) =>
{
    if (context.Request.Path.StartsWithSegments("/admin"))
    {
        context.Response.Headers["X-Robots-Tag"] = "noindex";
    }
    else
    {
        // SITE-2: the admin sets its own strict CSP; everywhere else forbid framing (the deletion page
        // is otherwise clickjackable) and MIME sniffing. frame-ancestors alone cannot break page scripts.
        var headers = context.Response.Headers;
        headers.ContentSecurityPolicy = "frame-ancestors 'none'";
        headers.XFrameOptions = "DENY";
        headers.XContentTypeOptions = "nosniff";
        headers["Referrer-Policy"] = "strict-origin-when-cross-origin";
        // DM-04: HSTS is set at Cloudflare after the operator's one-week wait (checklist D12), never by the origin.
    }
    return next(context);
});

// SU-08: never let a missing or failed versioned download become a cached response.
app.Use(async (context, next) =>
{
    if (context.Request.Path.StartsWithSegments("/downloads"))
    {
        context.Response.OnStarting(() =>
        {
            if (context.Response.StatusCode >= 400)
                context.Response.Headers.CacheControl = "no-store";
            return Task.CompletedTask;
        });
    }
    await next(context);
});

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
        contentTypes.Mappings.Clear();
        contentTypes.Mappings[".apk"] = "application/vnd.android.package-archive";
        app.UseStaticFiles(new StaticFileOptions
        {
            FileProvider = new PhysicalFileProvider(downloads),
            RequestPath = "/downloads",
            ContentTypeProvider = contentTypes,
            OnPrepareResponse = response =>
            {
                var headers = response.Context.Response.Headers;
                headers.CacheControl = "public, max-age=31536000, immutable, no-transform";
                headers.ContentDisposition = "attachment";
                // OB-L16: only actual release-file responses; no raw requests are retained.
                var context = response.Context;
                if (context.RequestServices.GetRequiredService<TelemetryReporter>().IsEnabled)
                    context.RequestServices.GetRequiredService<DownloadTelemetryBuffer>().Record(
                        context.Request.Method, context.Response.StatusCode, response.File.Name,
                        context.Request.Headers["CF-IPCountry"].ToString());
            },
        });
    }
}

// Only release storage may serve the download namespace.
app.UseWhen(context => !context.Request.Path.StartsWithSegments("/downloads"), website =>
{
    website.UseDefaultFiles();
    website.UseStaticFiles();
});
app.UseRouting();
app.UseRateLimiter();
if (releaseManifests is { } activeManifests)
{
    app.Use(async (context, next) =>
    {
        if (!AndroidCompatibility.AppliesTo(context.Request.Path) ||
            await AndroidCompatibility.ReadMinimum(activeManifests, context.RequestAborted) is not { } minimum ||
            !AndroidCompatibility.RequiresUpgrade(context.Request, minimum,
                AndroidCompatibility.AllowsUnversioned(context.Request.Path)))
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
