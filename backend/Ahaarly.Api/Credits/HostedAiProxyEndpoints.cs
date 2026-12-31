using System.Diagnostics;
using System.Globalization;
using System.Net;
using System.Text;
using System.Text.Json;
using System.Text.RegularExpressions;
using System.Threading.RateLimiting;
using Ahaarly.Api.Catalog;
using Ahaarly.Api.Identity;
using Ahaarly.Api.Operations;
using Microsoft.AspNetCore.Http.Features;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Credits;

internal sealed class HostedAiRateLimit : IDisposable
{
    private readonly PartitionedRateLimiter<Guid> _limiter;

    public HostedAiRateLimit(IConfiguration configuration)
    {
        var permits = AccountRateLimit.ReadLimit(configuration, "AiPerMinute", 20);
        _limiter = PartitionedRateLimiter.Create<Guid, Guid>(id =>
            RateLimitPartition.GetFixedWindowLimiter(id, _ => new FixedWindowRateLimiterOptions
            {
                PermitLimit = permits,
                Window = TimeSpan.FromMinutes(1),
                QueueLimit = 0,
                AutoReplenishment = true,
            }));
    }

    internal RateLimitLease Acquire(Guid accountId) => _limiter.AttemptAcquire(accountId);
    public void Dispose() => _limiter.Dispose();
}

internal sealed record ValidatedMessagesPayload(
    string Model,
    int MaxTokens,
    bool IsStreaming,
    long EstimatedInputTokens,
    bool HasImage);

internal static partial class HostedAiProxyEndpoints
{
    internal const string RequestIdHeader = "Ahaarly-Request-Id";
    internal const string PurposeHeader = "Ahaarly-Purpose";
    internal const int MaxTokensCap = 16_000;

    /// <summary>HA-24a: recorded for a chat request with a photo, for the cost figures only. Never accepted from a client.</summary>
    internal const string ChatPhotoPurpose = "chat_photo";

    internal static readonly IReadOnlySet<string> AllowedPurposes = new HashSet<string>(StringComparer.Ordinal)
    {
        "chat",
        "my_food",
        "chat_label_text",
        "chat_label_image",
        "my_food_label_text",
        "my_food_label_image",
        "barcode_web_search",
        "chat_web_search",
        "title",
        "day_summary",
        "profile",
    };

    internal static readonly IReadOnlySet<string> AllowedClientTools = new HashSet<string>(StringComparer.Ordinal)
    {
        "propose_food_entries",
        "request_app_action",
        "ask_choice",
        "propose_meal_plan",
        "search_my_foods",
        "get_food_log",
        "get_health_data",
        "get_week_digest",
        "draft_my_food",
        "request_label_photo",
        "search_catalog",
        "request_web_search",
    };

    internal static readonly IReadOnlySet<string> AllowedWebSearchToolTypes = new HashSet<string>(StringComparer.Ordinal)
    {
        "web_search_20250305",
        "web_search_20260318",
    };

    internal static readonly IReadOnlySet<string> AllowedAnthropicBetas = new HashSet<string>(StringComparer.Ordinal)
    {
        "server-side-fallback-2026-07-01",
        "structured-outputs-2025-11-13",
        "prompt-caching-2024-07-31",
        "web-search-2025-03-05",
        "interleaved-thinking-2025-05-14",
    };

    private static readonly HashSet<string> AllowedTopLevelFields = new(StringComparer.Ordinal)
    {
        "model", "max_tokens", "messages", "system", "stream", "tools", "tool_choice", "output_config",
        "cache_control", "fallbacks", "thinking", "metadata", "temperature", "top_p", "top_k",
        "stop_sequences", "inference_geo",
    };

    [GeneratedRegex(@"sk-ant-[A-Za-z0-9_-]{8,}", RegexOptions.CultureInvariant)]
    private static partial Regex AnthropicKeyPattern();

    [GeneratedRegex(@"\A20[0-9]{2}-[0-9]{2}-[0-9]{2}\z", RegexOptions.CultureInvariant)]
    private static partial Regex AnthropicVersionPattern();

    internal static void MapHostedAiProxy(this WebApplication app)
    {
        app.MapPost("/api/ai/v1/messages", HandleMessagesAsync)
            .AddEndpointFilter<SessionAuthFilter>();
    }

    private static async Task<IResult> HandleMessagesAsync(
        HttpContext http,
        CatalogDb db,
        HostedAiConfigCache configCache,
        HostedAiKeyStore keyStore,
        CreditsLedger ledger,
        HostedAiRateLimit aiRateLimit,
        IHostedAnthropicTransport transport,
        HostedAiProxyOptions proxyOptions,
        IServiceScopeFactory scopes,
        TelemetryReporter telemetry,
        PlayIntegrityCollector integrity,
        CancellationToken cancellation)
    {
        http.Response.Headers.CacheControl = "no-store";
        var user = SessionAuthFilter.Require(http).User;

        // PI-20: after the session and account check, before every other check. Queues without waiting,
        // adds no database or network call, and never changes the answer. The integrity headers are not
        // forwarded: HostedUpstreamRequest carries only the body, key, version and allowlisted betas.
        integrity.Capture(http.Request.Headers, user.Id, IntegrityAction.AiRequest, SingleHeader(http.Request, RequestIdHeader));

        // HA-17 / PB-10: per-account AI rate limit in addition to general AccountRateLimit.
        using var aiLease = aiRateLimit.Acquire(user.Id);
        if (!aiLease.IsAcquired)
        {
            await RecordPauseCountAsync(db, CreditsUnits.IstDay(db.Now()), "too_many_requests", cancellation);
            AccountRateLimit.SetRetryHeaders(http.Response, aiLease);
            return ProxyError(429, "rate_limited", "Too many requests right now. Try again shortly.");
        }

        // HA-11 check 1: account active and hosted AI not blocked for it (before global pause check).
        var accountRow = await db.AccountCredits.AsNoTracking()
            .SingleOrDefaultAsync(a => a.UserId == user.Id, cancellation);
        if (accountRow is { AiBlocked: true })
        {
            await RecordPauseCountAsync(db, CreditsUnits.IstDay(db.Now()), "ai_blocked", cancellation);
            return ProxyError(403, "ai_blocked", "AI is not available for this account.");
        }

        // HA-11 check 2: hosted AI switched on, active key present, and global daily cap not reached.
        var (rateCard, settings) = await configCache.GetActiveAsync(db, cancellation);
        var activeKey = await keyStore.ReadCredentialAsync(db, cancellation);
        if (!settings.HostedAiOn || activeKey is null)
        {
            await RecordPauseCountAsync(db, CreditsUnits.IstDay(db.Now()), "ai_paused", cancellation);
            return ProxyError(503, "ai_paused", "AI is paused right now.");
        }

        var now = db.Now();
        var dayStart = CreditsUnits.IstDayStart(CreditsUnits.IstDay(now));
        var globalTodayMicro = await ComputeGlobalTodayMicroAsync(db, dayStart, cancellation);
        if (globalTodayMicro >= settings.GlobalDailyCapMicro)
        {
            telemetry.RecordGlobalAiCapReached(CreditsUnits.IstDay(now));
            await RecordPauseCountAsync(db, CreditsUnits.IstDay(now), "ai_paused", cancellation);
            return ProxyError(503, "ai_paused", "AI is paused right now.");
        }

        // HA-11 check 3: request id not seen before for this account (409 duplicate_request).
        var rawRequestId = SingleHeader(http.Request, RequestIdHeader);
        if (Guid.TryParse(rawRequestId, out var parsedEarlyId) && parsedEarlyId != Guid.Empty)
        {
            var alreadySeen = await db.HostedAiRequests.AsNoTracking()
                .AnyAsync(r => r.UserId == user.Id && r.ClientRequestId == parsedEarlyId, cancellation);
            if (alreadySeen)
                return ProxyError(409, "duplicate_request", "Duplicate request id.");
        }

        // HA-11 check 4: headers, body cap, model on rate card, max_tokens <= 16,000, allowlisted tools & region.
        if (!Guid.TryParse(rawRequestId, out var clientRequestId) || clientRequestId == Guid.Empty)
            return ProxyError(400, "invalid_request", "missing_request_id");

        var purpose = SingleHeader(http.Request, PurposeHeader);
        if (string.IsNullOrEmpty(purpose) || !AllowedPurposes.Contains(purpose))
            return ProxyError(400, "invalid_request", "invalid_purpose");

        if (!http.Request.HasJsonContentType())
            return ProxyError(400, "invalid_request", "invalid_content_type");

        if (http.Features.Get<IHttpMaxRequestBodySizeFeature>() is { IsReadOnly: false } bodyFeature)
            // BE-6: the margin must exceed the 16 KB read buffer so ReadBoundedBodyAsync can answer body_too_large.
            bodyFeature.MaxRequestBodySize = settings.RequestBodyCapBytes + 64 * 1024;

        if (http.Request.ContentLength is { } contentLength && contentLength > settings.RequestBodyCapBytes)
            return ProxyError(400, "invalid_request", "body_too_large");

        byte[]? bodyBytes;
        try
        {
            bodyBytes = await ReadBoundedBodyAsync(http.Request.Body, settings.RequestBodyCapBytes, cancellation);
        }
        catch (BadHttpRequestException)
        {
            bodyBytes = null;
        }
        if (bodyBytes is null)
            return ProxyError(400, "invalid_request", "body_too_large");

        var (validated, validationReason) = ValidateRequestPayload(bodyBytes, purpose, rateCard);
        if (validated is null)
            return ProxyError(400, "invalid_request", validationReason ?? "invalid_payload");

        // HA-11 checks 5, 6, 7 + HA-12 hold in one row-locked transaction.
        var estimatedHoldMicro = rateCard.EstimateHoldMicro(
            validated.Model, validated.EstimatedInputTokens, settings.OutputAllowanceTokens);
        var holdAttempt = await ledger.TryPlaceHoldAsync(
            db, user.Id, clientRequestId, RecordedPurpose(purpose, validated.HasImage), validated.Model,
            estimatedHoldMicro, rateCard, settings, cancellation);

        if (!holdAttempt.Succeeded)
        {
            var pauseReason = holdAttempt.Rejection switch
            {
                HoldRejectionKind.AiBlocked => "ai_blocked",
                HoldRejectionKind.GlobalCapReached => "ai_paused",
                HoldRejectionKind.TooManyRequests => "too_many_requests",
                HoldRejectionKind.DailyLimitReached => "daily_limit",
                HoldRejectionKind.InsufficientCredits => "insufficient_credits",
                _ => null,
            };
            if (pauseReason is not null)
                await RecordPauseCountAsync(db, CreditsUnits.IstDay(now), pauseReason, cancellation);
            if (holdAttempt.Rejection == HoldRejectionKind.GlobalCapReached)
                telemetry.RecordGlobalAiCapReached(CreditsUnits.IstDay(now));
            return holdAttempt.Rejection switch
            {
                HoldRejectionKind.AiBlocked => ProxyError(403, "ai_blocked", "AI is not available for this account."),
                HoldRejectionKind.GlobalCapReached => ProxyError(503, "ai_paused", "AI is paused right now."),
                HoldRejectionKind.DuplicateRequest => ProxyError(409, "duplicate_request", "Duplicate request id."),
                HoldRejectionKind.TooManyRequests => ProxyError(429, "too_many_requests", "Too many concurrent AI requests."),
                HoldRejectionKind.DailyLimitReached => DailyLimitError(http, holdAttempt.RetryAfterSeconds ?? 60),
                HoldRejectionKind.InsufficientCredits => InsufficientCreditsError(holdAttempt.BalanceMicro),
                _ => ProxyError(503, "ai_paused", "AI is paused right now."),
            };
        }

        var heldRequest = holdAttempt.Request!;
        var startedTicks = Stopwatch.GetTimestamp();
        var anthropicVersion = ResolveAnthropicVersion(http.Request);
        var anthropicBetas = FilterAnthropicBetas(http.Request);
        var betaQuery = string.Equals(http.Request.Query["beta"], "true", StringComparison.OrdinalIgnoreCase);

        await ForwardAndSettleAsync(
            http, scopes, keyStore, ledger, transport, proxyOptions,
            heldRequest, activeKey, bodyBytes, validated.IsStreaming,
            anthropicVersion, anthropicBetas, betaQuery, startedTicks);

        return Results.Empty;
    }

    private static async Task ForwardAndSettleAsync(
        HttpContext http,
        IServiceScopeFactory scopes,
        HostedAiKeyStore keyStore,
        CreditsLedger ledger,
        IHostedAnthropicTransport transport,
        HostedAiProxyOptions proxyOptions,
        HostedAiRequest heldRequest,
        HostedAiCredential activeKey,
        byte[] bodyBytes,
        bool isStreaming,
        string anthropicVersion,
        IReadOnlyList<string> anthropicBetas,
        bool betaQuery,
        long startedTicks)
    {
        var terminalStatus = "upstream_error";
        TokenUsageCounts finalUsage = default;
        string? anthropicRequestId = null;
        var markKeyRejected = false;
        var markKeyUsed = false;
        string? safeKeyError = null;

        using var upstreamCts = CancellationTokenSource.CreateLinkedTokenSource(http.RequestAborted);
        // BE-33: a total deadline shorter than the 15 minute sweeper, so slow live streams settle on real usage.
        upstreamCts.CancelAfter(proxyOptions.TotalDeadline);
        try
        {
            HostedUpstreamResponse? upstream = null;
            var initialTimeout = isStreaming ? proxyOptions.IdleTimeout : proxyOptions.NonStreamingTimeout;
            using (var connectIdleCts = CancellationTokenSource.CreateLinkedTokenSource(upstreamCts.Token))
            {
                connectIdleCts.CancelAfter(initialTimeout);
                try
                {
                    upstream = await transport.SendAsync(new HostedUpstreamRequest(
                        bodyBytes, activeKey.Key, anthropicVersion, anthropicBetas, isStreaming, betaQuery),
                        connectIdleCts.Token);
                }
                catch (OperationCanceledException) when (http.RequestAborted.IsCancellationRequested)
                {
                    terminalStatus = "cancelled";
                    return;
                }
                catch (OperationCanceledException)
                {
                    terminalStatus = "timeout";
                    if (!http.Response.HasStarted)
                        await WriteErrorJsonAsync(http, 504, "upstream_timeout", "AI provider timed out.");
                    return;
                }
                catch (HttpRequestException)
                {
                    terminalStatus = "upstream_error";
                    safeKeyError = "Upstream connection failed";
                    if (!http.Response.HasStarted)
                        await WriteErrorJsonAsync(http, 502, "upstream_unavailable", "Could not reach AI provider.");
                    return;
                }
            }

            await using (upstream)
            {
                anthropicRequestId = upstream.AnthropicRequestId;
                var statusInt = (int)upstream.StatusCode;

                // HA-14, HA-31: upstream error before any output releases the hold with no charge.
                if (statusInt is < 200 or >= 300)
                {
                    terminalStatus = "upstream_error";
                    if (upstream.StatusCode is HttpStatusCode.Unauthorized or HttpStatusCode.Forbidden)
                    {
                        // HA-31, BE-4: a 401 or an authentication_error rejects the hosted key and pauses
                        // hosted AI. Any other 403 can come from this request's content, so it fails only
                        // this request and never pauses AI for everyone.
                        var authBytes = await ReadBoundedErrorBodyAsync(upstream.BodyStream, proxyOptions.IdleTimeout, http.RequestAborted);
                        if (upstream.StatusCode == HttpStatusCode.Unauthorized || IsAuthenticationError(authBytes))
                        {
                            markKeyRejected = true;
                            await WriteErrorJsonAsync(http, 503, "ai_paused", "AI is paused right now.");
                        }
                        else
                        {
                            await WriteErrorJsonAsync(http, 502, "upstream_rejected", "AI provider rejected this request.");
                        }
                        return;
                    }

                    if (statusInt >= 500 || statusInt == 429)
                        safeKeyError = $"Upstream HTTP {statusInt}";

                    var errorBytes = await ReadBoundedErrorBodyAsync(upstream.BodyStream, proxyOptions.IdleTimeout, http.RequestAborted);
                    http.Response.StatusCode = statusInt;
                    http.Response.ContentType = "application/json; charset=utf-8";
                    if (anthropicRequestId is not null)
                        http.Response.Headers["request-id"] = anthropicRequestId;
                    await http.Response.Body.WriteAsync(ScrubSecrets(errorBytes), http.RequestAborted);
                    return;
                }

                markKeyUsed = true;

                if (!isStreaming)
                {
                    using var readCts = CancellationTokenSource.CreateLinkedTokenSource(upstreamCts.Token);
                    readCts.CancelAfter(proxyOptions.NonStreamingTimeout);
                    using var buffer = new MemoryStream();
                    try
                    {
                        await upstream.BodyStream.CopyToAsync(buffer, readCts.Token);
                    }
                    catch (OperationCanceledException) when (http.RequestAborted.IsCancellationRequested)
                    {
                        terminalStatus = "cancelled";
                        return;
                    }
                    catch (OperationCanceledException)
                    {
                        terminalStatus = "timeout";
                        if (!http.Response.HasStarted)
                            await WriteErrorJsonAsync(http, 504, "upstream_timeout", "AI provider timed out.");
                        return;
                    }

                    var payload = buffer.ToArray();
                    finalUsage = SseUsageTap.ParseMessageResponseUsage(payload);
                    terminalStatus = "completed";

                    http.Response.StatusCode = statusInt;
                    http.Response.ContentType = upstream.ContentType;
                    if (anthropicRequestId is not null)
                        http.Response.Headers["request-id"] = anthropicRequestId;
                    await http.Response.Body.WriteAsync(payload, http.RequestAborted);
                    return;
                }

                // HA-13, HA-14: streaming SSE response forwarded unchanged while tapping usage events.
                http.Response.StatusCode = statusInt;
                http.Response.ContentType = "text/event-stream; charset=utf-8";
                if (anthropicRequestId is not null)
                    http.Response.Headers["request-id"] = anthropicRequestId;

                var tap = new SseUsageTap();
                var chunk = new byte[8192];
                while (true)
                {
                    int read;
                    using var idleCts = CancellationTokenSource.CreateLinkedTokenSource(upstreamCts.Token);
                    idleCts.CancelAfter(proxyOptions.IdleTimeout);
                    try
                    {
                        read = await upstream.BodyStream.ReadAsync(chunk.AsMemory(), idleCts.Token);
                    }
                    catch (OperationCanceledException) when (http.RequestAborted.IsCancellationRequested)
                    {
                        await upstreamCts.CancelAsync();
                        tap.Finish();
                        terminalStatus = "cancelled";
                        finalUsage = tap.BuildInterruptedUsage();
                        return;
                    }
                    catch (OperationCanceledException)
                    {
                        // HA-14: no upstream byte for IdleTimeout (120s) cancels and settles the same way.
                        await upstreamCts.CancelAsync();
                        await TryWriteSseErrorAsync(http, "timeout_error", "AI provider timed out.");
                        tap.Finish();
                        terminalStatus = "timeout";
                        finalUsage = tap.BuildInterruptedUsage();
                        return;
                    }
                    catch (IOException) when (http.RequestAborted.IsCancellationRequested)
                    {
                        await upstreamCts.CancelAsync();
                        tap.Finish();
                        terminalStatus = "cancelled";
                        finalUsage = tap.BuildInterruptedUsage();
                        return;
                    }
                    catch (Exception)
                    {
                        await TryWriteSseErrorAsync(http, "api_error", "AI provider connection failed.");
                        tap.Finish();
                        if (!tap.SawContentOutput)
                        {
                            terminalStatus = "upstream_error";
                            finalUsage = default;
                        }
                        else
                        {
                            terminalStatus = "cancelled";
                            finalUsage = tap.BuildInterruptedUsage();
                        }
                        return;
                    }

                    if (read == 0)
                        break;

                    tap.Push(chunk.AsSpan(0, read));
                    try
                    {
                        await http.Response.Body.WriteAsync(chunk.AsMemory(0, read), http.RequestAborted);
                        await http.Response.Body.FlushAsync(http.RequestAborted);
                    }
                    catch (Exception)
                    {
                        await upstreamCts.CancelAsync();
                        tap.Finish();
                        terminalStatus = "cancelled";
                        finalUsage = tap.BuildInterruptedUsage();
                        return;
                    }
                }

                tap.Finish();
                if (tap.SawUpstreamError && !tap.SawContentOutput)
                {
                    terminalStatus = "upstream_error";
                    finalUsage = default;
                }
                else if (tap.SawMessageStop || tap.SawMessageDelta)
                {
                    terminalStatus = "completed";
                    finalUsage = tap.BuildCompletedUsage();
                }
                else if (tap.SawMessageStart)
                {
                    terminalStatus = "cancelled";
                    finalUsage = tap.BuildInterruptedUsage();
                }
                else
                {
                    terminalStatus = "upstream_error";
                    finalUsage = default;
                }
            }
        }
        finally
        {
            // HA-14: always settle in a fresh non-cancelled scope so disconnects never orphan a hold.
            var durationMs = (int)Math.Clamp(Stopwatch.GetElapsedTime(startedTicks).TotalMilliseconds, 0, int.MaxValue);
            using var settleScope = scopes.CreateScope();
            var settleDb = settleScope.ServiceProvider.GetRequiredService<CatalogDb>();
            settleScope.ServiceProvider.GetRequiredService<RowActor>().Name = RowActor.App;

            // BE-7: settle first so real usage is never lost, and keep each step independent so one
            // failure neither skips settlement nor hides the original exception.
            for (var attempt = 1; attempt <= 3; attempt++)
            {
                try
                {
                    await ledger.SettleRequestAsync(
                        settleDb, heldRequest.Id, terminalStatus, finalUsage,
                        anthropicRequestId, durationMs, CancellationToken.None);
                    break;
                }
                catch (Exception) when (attempt < 3)
                {
                    await Task.Delay(TimeSpan.FromMilliseconds(100 * attempt));
                    settleDb.ChangeTracker.Clear();
                }
                catch (Exception)
                {
                    // The sweeper charges the hold estimate if every retry fails.
                }
            }

            try
            {
                if (markKeyRejected)
                    await keyStore.MarkRejectedAsync(settleDb, activeKey, CancellationToken.None);
                else if (safeKeyError is not null)
                    await keyStore.RecordErrorAsync(settleDb, activeKey, safeKeyError, CancellationToken.None);
                else if (markKeyUsed)
                    await keyStore.RecordUsedAsync(settleDb, activeKey, CancellationToken.None);
            }
            catch (Exception)
            {
                // Key bookkeeping is best effort once the request is settled.
            }
        }
    }

    private static string RecordedPurpose(string purpose, bool hasImage) =>
        purpose == "chat" && hasImage ? ChatPhotoPurpose : purpose;

    /// <summary>HA-24a: only whether a message carries an image block; nothing about the image is kept.</summary>
    private static bool CarriesImage(JsonElement messages) =>
        messages.EnumerateArray().Any(message => message.ValueKind == JsonValueKind.Object &&
            message.TryGetProperty("content", out var content) && ContentHasImage(content));

    private static bool ContentHasImage(JsonElement content) =>
        content.ValueKind == JsonValueKind.Array && content.EnumerateArray().Any(block =>
            block.ValueKind == JsonValueKind.Object &&
            block.TryGetProperty("type", out var type) && type.ValueKind == JsonValueKind.String &&
            (type.GetString() == "image" ||
             type.GetString() == "tool_result" && block.TryGetProperty("content", out var nested) && ContentHasImage(nested)));

    internal static (ValidatedMessagesPayload? Payload, string? ErrorReason) ValidateRequestPayload(
        ReadOnlyMemory<byte> jsonBytes, string purpose, RateCardSnapshot rateCard)
    {
        JsonDocument doc;
        try
        {
            doc = JsonDocument.Parse(jsonBytes);
        }
        catch (JsonException)
        {
            return (null, "malformed_json");
        }

        using (doc)
        {
            var root = doc.RootElement;
            if (root.ValueKind != JsonValueKind.Object)
                return (null, "invalid_json_root");

            // HA-11.4: only fields the app sends. Others (service_tier, speed, mcp_servers, container...)
            // can change Anthropic's price or reach beyond Ahaarly's tools.
            foreach (var property in root.EnumerateObject())
            {
                if (!AllowedTopLevelFields.Contains(property.Name))
                    return (null, "disallowed_field");
            }

            if (!root.TryGetProperty("model", out var modelEl) || modelEl.ValueKind != JsonValueKind.String ||
                string.IsNullOrWhiteSpace(modelEl.GetString()))
                return (null, "missing_model");

            var model = modelEl.GetString()!;
            if (!rateCard.AllowsModel(model))
                return (null, "unsupported_model");

            if (!root.TryGetProperty("max_tokens", out var maxTokensEl) ||
                maxTokensEl.ValueKind != JsonValueKind.Number ||
                !maxTokensEl.TryGetInt32(out var maxTokens) ||
                maxTokens < 1 || maxTokens > MaxTokensCap)
                return (null, "invalid_max_tokens");

            if (root.TryGetProperty("inference_geo", out var geoEl) &&
                geoEl.ValueKind != JsonValueKind.Null &&
                !(geoEl.ValueKind == JsonValueKind.String && geoEl.GetString() == "global"))
                return (null, "invalid_region");

            // BE-5: validate any explicit fallback models against the active rate card.
            if (root.TryGetProperty("fallbacks", out var fallbacksEl) && fallbacksEl.ValueKind != JsonValueKind.Null)
            {
                if (fallbacksEl.ValueKind == JsonValueKind.String)
                {
                    var fb = fallbacksEl.GetString();
                    if (fb != "default" && (string.IsNullOrWhiteSpace(fb) || !rateCard.AllowsModel(fb)))
                        return (null, "unsupported_model");
                }
                else if (fallbacksEl.ValueKind == JsonValueKind.Array)
                {
                    foreach (var item in fallbacksEl.EnumerateArray())
                    {
                        var fbModel = item.ValueKind == JsonValueKind.String
                            ? item.GetString()
                            : item.ValueKind == JsonValueKind.Object && item.TryGetProperty("model", out var mProp) && mProp.ValueKind == JsonValueKind.String
                                ? mProp.GetString()
                                : null;
                        if (string.IsNullOrWhiteSpace(fbModel) || !rateCard.AllowsModel(fbModel))
                            return (null, "unsupported_model");
                    }
                }
                else if (fallbacksEl.ValueKind == JsonValueKind.Object)
                {
                    if (fallbacksEl.TryGetProperty("models", out var modelsEl) && modelsEl.ValueKind == JsonValueKind.Array)
                    {
                        foreach (var item in modelsEl.EnumerateArray())
                        {
                            var fbModel = item.ValueKind == JsonValueKind.String ? item.GetString() : null;
                            if (string.IsNullOrWhiteSpace(fbModel) || !rateCard.AllowsModel(fbModel))
                                return (null, "unsupported_model");
                        }
                    }
                }
                else
                {
                    return (null, "invalid_fallbacks");
                }
            }

            if (!root.TryGetProperty("messages", out var messagesEl) ||
                messagesEl.ValueKind != JsonValueKind.Array ||
                messagesEl.GetArrayLength() == 0)
                return (null, "missing_messages");

            var isStreaming = false;
            if (root.TryGetProperty("stream", out var streamEl))
            {
                if (streamEl.ValueKind is not (JsonValueKind.True or JsonValueKind.False))
                    return (null, "invalid_stream_flag");
                isStreaming = streamEl.ValueKind == JsonValueKind.True;
            }

            if (root.TryGetProperty("tools", out var toolsEl) && toolsEl.ValueKind != JsonValueKind.Null)
            {
                if (toolsEl.ValueKind != JsonValueKind.Array)
                    return (null, "invalid_tools");

                var chatSearchTools = 0;
                foreach (var tool in toolsEl.EnumerateArray())
                {
                    if (tool.ValueKind != JsonValueKind.Object)
                        return (null, "invalid_tool_entry");

                    var toolType = tool.TryGetProperty("type", out var typeProp) && typeProp.ValueKind == JsonValueKind.String
                        ? typeProp.GetString()
                        : null;
                    var toolName = tool.TryGetProperty("name", out var nameProp) && nameProp.ValueKind == JsonValueKind.String
                        ? nameProp.GetString()
                        : null;

                    var isServerTool = toolType is not null && toolType != "custom";
                    if (isServerTool)
                    {
                        if (toolName != "web_search" ||
                            !AllowedWebSearchToolTypes.Contains(toolType!) ||
                            purpose is not ("barcode_web_search" or "chat_web_search"))
                        {
                            return (null, "disallowed_server_tool");
                        }
                        // LT-15: a chat web search states its limit, and it is one use.
                        if (purpose == "chat_web_search" && !(tool.TryGetProperty("max_uses", out var uses) &&
                            uses.ValueKind == JsonValueKind.Number && uses.TryGetInt32(out var limit) && limit == 1 &&
                            // Two tools of one use each are two searches.
                            ++chatSearchTools == 1))
                        {
                            return (null, "invalid_search_limit");
                        }
                    }
                    else
                    {
                        if (string.IsNullOrEmpty(toolName) || !AllowedClientTools.Contains(toolName))
                            return (null, "disallowed_tool");
                    }
                }
            }

            var estimatedInputTokens = EstimateInputTokens(root);
            return (new ValidatedMessagesPayload(model, maxTokens, isStreaming, estimatedInputTokens, CarriesImage(messagesEl)), null);
        }
    }

    private static long EstimateInputTokens(JsonElement root)
    {
        long nonImageChars = 0;
        long imageBlocks = 0;
        MeasureElement(root, ref nonImageChars, ref imageBlocks);
        return Math.Max(1L, (nonImageChars + 3) / 4 + imageBlocks * 1_600L);
    }

    private static void MeasureElement(JsonElement el, ref long nonImageChars, ref long imageBlocks)
    {
        switch (el.ValueKind)
        {
            case JsonValueKind.Object:
                if (el.TryGetProperty("type", out var t) && t.ValueKind == JsonValueKind.String && t.GetString() == "image")
                {
                    imageBlocks += 1;
                    return;
                }
                foreach (var prop in el.EnumerateObject())
                {
                    nonImageChars += prop.Name.Length;
                    MeasureElement(prop.Value, ref nonImageChars, ref imageBlocks);
                }
                break;

            case JsonValueKind.Array:
                foreach (var item in el.EnumerateArray())
                    MeasureElement(item, ref nonImageChars, ref imageBlocks);
                break;

            case JsonValueKind.String:
                nonImageChars += el.GetString()?.Length ?? 0;
                break;

            case JsonValueKind.Number:
            case JsonValueKind.True:
            case JsonValueKind.False:
                nonImageChars += 4;
                break;
        }
    }

    private static async Task<long> ComputeGlobalTodayMicroAsync(
        CatalogDb db, DateTimeOffset istDayStartUtc, CancellationToken cancellation)
    {
        return await db.HostedAiRequests.AsNoTracking()
            .Where(r => r.StartedAt >= istDayStartUtc)
            .SumAsync(r => r.Status == "held" ? r.HeldMicro : r.ChargedMicro, cancellation);
    }

    private static async Task<byte[]?> ReadBoundedBodyAsync(Stream body, long maxBytes, CancellationToken cancellation)
    {
        using var ms = new MemoryStream();
        var buffer = new byte[16 * 1024];
        long total = 0;
        while (true)
        {
            var read = await body.ReadAsync(buffer.AsMemory(), cancellation);
            if (read == 0)
                break;
            total += read;
            if (total > maxBytes)
                return null;
            ms.Write(buffer, 0, read);
        }
        return ms.ToArray();
    }

    private static async Task<byte[]> ReadBoundedErrorBodyAsync(Stream stream, TimeSpan timeout, CancellationToken requestAborted)
    {
        using var cts = CancellationTokenSource.CreateLinkedTokenSource(requestAborted);
        cts.CancelAfter(timeout);
        using var ms = new MemoryStream();
        var buffer = new byte[4096];
        try
        {
            while (ms.Length < 16 * 1024)
            {
                var read = await stream.ReadAsync(buffer.AsMemory(0, (int)Math.Min(buffer.Length, 16 * 1024 - ms.Length)), cts.Token);
                if (read == 0)
                    break;
                ms.Write(buffer, 0, read);
            }
        }
        catch (Exception)
        {
        }
        return ms.Length > 0
            ? ms.ToArray()
            : Encoding.UTF8.GetBytes("{\"type\":\"error\",\"error\":{\"type\":\"api_error\",\"message\":\"Upstream error.\"}}");
    }

    /// <summary>BE-16: close an interrupted stream with an Anthropic-style error event.</summary>
    private static async Task TryWriteSseErrorAsync(HttpContext http, string type, string message)
    {
        try
        {
            var payload = JsonSerializer.Serialize(new { type = "error", error = new { type, message } });
            await http.Response.Body.WriteAsync(Encoding.UTF8.GetBytes($"event: error\ndata: {payload}\n\n"), http.RequestAborted);
            await http.Response.Body.FlushAsync(http.RequestAborted);
        }
        catch (Exception)
        {
        }
    }

    private static bool IsAuthenticationError(byte[] body)
    {
        try
        {
            using var doc = JsonDocument.Parse(body);
            return doc.RootElement.TryGetProperty("error", out var error) &&
                error.ValueKind == JsonValueKind.Object &&
                error.TryGetProperty("type", out var type) &&
                type.ValueKind == JsonValueKind.String &&
                type.GetString() == "authentication_error";
        }
        catch (JsonException)
        {
            return false;
        }
    }

    private static byte[] ScrubSecrets(byte[] raw)
    {
        var text = Encoding.UTF8.GetString(raw);
        if (!AnthropicKeyPattern().IsMatch(text))
            return raw;
        var scrubbed = AnthropicKeyPattern().Replace(text, "[redacted]");
        return Encoding.UTF8.GetBytes(scrubbed);
    }

    private static string? SingleHeader(HttpRequest request, string headerName) =>
        request.Headers.TryGetValue(headerName, out var values) && values.Count == 1
            ? values[0]?.Trim()
            : null;

    private static string ResolveAnthropicVersion(HttpRequest request)
    {
        var incoming = SingleHeader(request, "anthropic-version");
        return incoming is not null && AnthropicVersionPattern().IsMatch(incoming)
            ? incoming
            : "2023-06-01";
    }

    private static IReadOnlyList<string> FilterAnthropicBetas(HttpRequest request)
    {
        if (!request.Headers.TryGetValue("anthropic-beta", out var values) || values.Count == 0)
            return [];

        var allowed = new List<string>();
        foreach (var raw in values)
        {
            if (string.IsNullOrWhiteSpace(raw))
                continue;
            foreach (var part in raw.Split(',', StringSplitOptions.TrimEntries | StringSplitOptions.RemoveEmptyEntries))
            {
                if (AllowedAnthropicBetas.Contains(part) && !allowed.Contains(part, StringComparer.Ordinal))
                    allowed.Add(part);
            }
        }
        return allowed;
    }

    private static async Task RecordPauseCountAsync(CatalogDb db, DateOnly day, string reason,
        CancellationToken cancellation)
    {
        var now = db.Now();
        if (db.Database.IsNpgsql())
        {
            await db.Database.ExecuteSqlInterpolatedAsync($"""
                INSERT INTO credits.daily_pause_counts
                    ("Day", "Reason", "Count", "CreatedAt", "CreatedBy", "UpdatedAt", "UpdatedBy")
                VALUES ({day}, {reason}, 1, {now}, {db.Actor}, {now}, {db.Actor})
                ON CONFLICT ("Day", "Reason") DO UPDATE
                SET "Count" = credits.daily_pause_counts."Count" + 1,
                    "UpdatedAt" = {now}, "UpdatedBy" = {db.Actor}
                """, cancellation);
            return;
        }

        var aggregate = await db.HostedAiPauseCounts.SingleOrDefaultAsync(
            row => row.Day == day && row.Reason == reason, cancellation);
        if (aggregate is null)
            db.HostedAiPauseCounts.Add(new HostedAiPauseCount { Day = day, Reason = reason, Count = 1 });
        else
            aggregate.Count++;
        await db.SaveChangesAsync(cancellation);
    }

    private static IResult DailyLimitError(HttpContext http, int retryAfterSeconds)
    {
        http.Response.Headers.RetryAfter = retryAfterSeconds.ToString(CultureInfo.InvariantCulture);
        return ProxyError(429, "daily_limit", "Daily AI limit reached. It resets at midnight.");
    }

    private static IResult InsufficientCreditsError(long balanceMicro) =>
        Results.Json(new
        {
            type = "error",
            code = "insufficient_credits",
            balanceMicro,
            balanceCredits = CreditsUnits.DisplayWholeCredits(balanceMicro),
            error = new
            {
                type = "insufficient_credits",
                message = "Not enough credits.",
            },
        }, statusCode: StatusCodes.Status402PaymentRequired);

    private static IResult ProxyError(int statusCode, string code, string reason) =>
        Results.Json(new
        {
            type = "error",
            code,
            reason,
            error = new
            {
                type = code,
                message = reason,
            },
        }, statusCode: statusCode);

    private static Task WriteErrorJsonAsync(HttpContext http, int statusCode, string code, string reason)
    {
        http.Response.StatusCode = statusCode;
        http.Response.Headers.CacheControl = "no-store";
        return http.Response.WriteAsJsonAsync(new
        {
            type = "error",
            code,
            reason,
            error = new
            {
                type = code,
                message = reason,
            },
        });
    }
}
