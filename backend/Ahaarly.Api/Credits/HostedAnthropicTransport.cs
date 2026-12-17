using System.Net;
using System.Net.Http.Headers;
using System.Text;
using System.Text.Json;

namespace Ahaarly.Api.Credits;

internal sealed class HostedAiProxyOptions
{
    public TimeSpan IdleTimeout { get; set; } = TimeSpan.FromSeconds(120);
    public TimeSpan NonStreamingTimeout { get; set; } = TimeSpan.FromSeconds(300);
    public TimeSpan TotalDeadline { get; set; } = TimeSpan.FromMinutes(10);
    public Uri UpstreamMessagesUri { get; set; } = new("https://api.anthropic.com/v1/messages");
}

internal sealed record HostedUpstreamRequest(
    ReadOnlyMemory<byte> Body,
    string ApiKey,
    string AnthropicVersion,
    IReadOnlyList<string> AnthropicBetas,
    bool IsStreaming,
    bool BetaQuery);

internal sealed class HostedUpstreamResponse : IAsyncDisposable
{
    public required HttpStatusCode StatusCode { get; init; }
    public required string ContentType { get; init; }
    public string? AnthropicRequestId { get; init; }
    public required Stream BodyStream { get; init; }
    public IDisposable? Owner { get; init; }

    public ValueTask DisposeAsync()
    {
        BodyStream.Dispose();
        Owner?.Dispose();
        return ValueTask.CompletedTask;
    }
}

/// <summary>HA-13: outbound HTTP transport to Anthropic's Messages API. Never logs keys, headers or bodies.</summary>
internal interface IHostedAnthropicTransport
{
    Task<HostedUpstreamResponse> SendAsync(HostedUpstreamRequest request, CancellationToken cancellation);
}

internal sealed class HttpHostedAnthropicTransport(
    IHttpClientFactory httpClients,
    HostedAiProxyOptions options) : IHostedAnthropicTransport
{
    internal const string HttpClientName = "HostedAnthropic";

    public async Task<HostedUpstreamResponse> SendAsync(HostedUpstreamRequest request, CancellationToken cancellation)
    {
        var client = httpClients.CreateClient(HttpClientName);
        var targetUri = request.BetaQuery
            ? new Uri(options.UpstreamMessagesUri + "?beta=true")
            : options.UpstreamMessagesUri;

        var message = new HttpRequestMessage(HttpMethod.Post, targetUri)
        {
            Content = new ReadOnlyMemoryContent(request.Body),
        };
        message.Content.Headers.ContentType = new MediaTypeHeaderValue("application/json") { CharSet = "utf-8" };
        message.Headers.TryAddWithoutValidation("x-api-key", request.ApiKey);
        message.Headers.TryAddWithoutValidation("anthropic-version", request.AnthropicVersion);
        if (request.AnthropicBetas.Count > 0)
            message.Headers.TryAddWithoutValidation("anthropic-beta", string.Join(",", request.AnthropicBetas));
        message.Headers.Accept.Add(new MediaTypeWithQualityHeaderValue(
            request.IsStreaming ? "text/event-stream" : "application/json"));

        HttpResponseMessage response;
        try
        {
            response = await client.SendAsync(message, HttpCompletionOption.ResponseHeadersRead, cancellation);
        }
        catch
        {
            message.Dispose();
            throw;
        }

        var contentType = response.Content.Headers.ContentType?.ToString()
            ?? (request.IsStreaming && response.IsSuccessStatusCode ? "text/event-stream; charset=utf-8" : "application/json; charset=utf-8");
        var requestId = response.Headers.TryGetValues("request-id", out var values) ? values.FirstOrDefault() : null;
        var stream = await response.Content.ReadAsStreamAsync(cancellation);

        return new HostedUpstreamResponse
        {
            StatusCode = response.StatusCode,
            ContentType = contentType,
            AnthropicRequestId = requestId,
            BodyStream = stream,
            Owner = new CompositeDisposable(message, response),
        };
    }

    private sealed class CompositeDisposable(params IDisposable[] items) : IDisposable
    {
        public void Dispose()
        {
            foreach (var item in items)
                item.Dispose();
        }
    }
}

/// <summary>HA-13, HA-14, HA-16: inspects streamed SSE lines in memory purely to extract token and
/// web-search usage counts and estimate output on disconnects, discarding every line immediately.</summary>
internal sealed class SseUsageTap
{
    private readonly StringBuilder _lineBuffer = new(256);
    private readonly Decoder _decoder = Encoding.UTF8.GetDecoder();
    private readonly char[] _charScratch = new char[1024];

    private long _inputTokens;
    private long _cacheWrite5mTokens;
    private long _cacheWrite1hTokens;
    private long _cacheReadTokens;
    private long _outputTokens;
    private int _webSearchRequests;
    private long _streamedOutputUtf8Bytes;
    private long _rawBytesAfterStart;

    public bool SawMessageStart { get; private set; }
    public bool SawMessageDelta { get; private set; }
    public bool SawMessageStop { get; private set; }
    public bool SawContentOutput { get; private set; }
    public bool SawUpstreamError { get; private set; }

    public void Push(ReadOnlySpan<byte> chunk)
    {
        if (SawMessageStart)
            _rawBytesAfterStart += chunk.Length;

        var offset = 0;
        while (offset < chunk.Length)
        {
            var slice = chunk.Slice(offset, Math.Min(512, chunk.Length - offset));
            var charsWritten = _decoder.GetChars(slice, _charScratch, flush: false);
            for (var i = 0; i < charsWritten; i++)
            {
                var ch = _charScratch[i];
                if (ch == '\n')
                {
                    ProcessLine(_lineBuffer.ToString());
                    _lineBuffer.Clear();
                }
                else if (ch != '\r')
                {
                    // Cap single-line buffering so huge tool-input deltas never accumulate unbounded memory.
                    if (_lineBuffer.Length < 65_536)
                        _lineBuffer.Append(ch);
                    else if (SawMessageStart)
                        _streamedOutputUtf8Bytes += 1;
                }
            }
            offset += slice.Length;
        }
    }

    public void Finish()
    {
        var charsWritten = _decoder.GetChars([], _charScratch, flush: true);
        for (var i = 0; i < charsWritten; i++)
        {
            if (_charScratch[i] is not ('\r' or '\n') && _lineBuffer.Length < 65_536)
                _lineBuffer.Append(_charScratch[i]);
        }
        if (_lineBuffer.Length > 0)
        {
            ProcessLine(_lineBuffer.ToString());
            _lineBuffer.Clear();
        }
    }

    public TokenUsageCounts BuildCompletedUsage() => new(
        InputTokens: _inputTokens,
        CacheWrite5mTokens: _cacheWrite5mTokens,
        CacheWrite1hTokens: _cacheWrite1hTokens,
        CacheReadTokens: _cacheReadTokens,
        OutputTokens: _outputTokens,
        WebSearchRequests: _webSearchRequests);

    /// <summary>HA-14: on client disconnect or idle timeout, charges input from <c>message_start</c>
    /// plus output estimated from streamed bytes, rounded up.</summary>
    public TokenUsageCounts BuildInterruptedUsage()
    {
        if (!SawMessageStart)
            return default;

        var estimatedFromContent = (_streamedOutputUtf8Bytes + 3) / 4;
        var estimatedFromRaw = _streamedOutputUtf8Bytes == 0 && _rawBytesAfterStart > 0
            ? (_rawBytesAfterStart + 15) / 16
            : 0;
        var estimatedOutput = Math.Max(_outputTokens, Math.Max(estimatedFromContent, estimatedFromRaw));

        return new TokenUsageCounts(
            InputTokens: _inputTokens,
            CacheWrite5mTokens: _cacheWrite5mTokens,
            CacheWrite1hTokens: _cacheWrite1hTokens,
            CacheReadTokens: _cacheReadTokens,
            OutputTokens: estimatedOutput,
            WebSearchRequests: _webSearchRequests);
    }

    private void ProcessLine(string line)
    {
        if (!line.StartsWith("data:", StringComparison.Ordinal))
            return;

        var payload = line[5..].Trim();
        if (payload.Length == 0 || payload == "[DONE]")
            return;

        try
        {
            using var doc = JsonDocument.Parse(payload);
            var root = doc.RootElement;
            if (root.ValueKind != JsonValueKind.Object ||
                !root.TryGetProperty("type", out var typeProp) ||
                typeProp.ValueKind != JsonValueKind.String)
                return;

            var eventType = typeProp.GetString();
            switch (eventType)
            {
                case "message_start":
                    SawMessageStart = true;
                    if (root.TryGetProperty("message", out var msg) &&
                        msg.ValueKind == JsonValueKind.Object &&
                        msg.TryGetProperty("usage", out var startUsage) &&
                        startUsage.ValueKind == JsonValueKind.Object)
                    {
                        MergeUsage(startUsage);
                    }
                    break;

                case "content_block_start":
                    SawContentOutput = true;
                    if (root.TryGetProperty("content_block", out var block) && block.ValueKind == JsonValueKind.Object)
                    {
                        if (block.TryGetProperty("text", out var initialText) && initialText.ValueKind == JsonValueKind.String)
                            _streamedOutputUtf8Bytes += Encoding.UTF8.GetByteCount(initialText.GetString()!);
                    }
                    break;

                case "content_block_delta":
                    SawContentOutput = true;
                    if (root.TryGetProperty("delta", out var delta) && delta.ValueKind == JsonValueKind.Object)
                    {
                        if (delta.TryGetProperty("text", out var deltaText) && deltaText.ValueKind == JsonValueKind.String)
                            _streamedOutputUtf8Bytes += Encoding.UTF8.GetByteCount(deltaText.GetString()!);
                        else if (delta.TryGetProperty("thinking", out var thinking) && thinking.ValueKind == JsonValueKind.String)
                            _streamedOutputUtf8Bytes += Encoding.UTF8.GetByteCount(thinking.GetString()!);
                        else if (delta.TryGetProperty("signature", out var signature) && signature.ValueKind == JsonValueKind.String)
                            _streamedOutputUtf8Bytes += Encoding.UTF8.GetByteCount(signature.GetString()!);
                        else if (delta.TryGetProperty("partial_json", out var partialJson) && partialJson.ValueKind == JsonValueKind.String)
                            _streamedOutputUtf8Bytes += Encoding.UTF8.GetByteCount(partialJson.GetString()!);
                    }
                    break;

                case "message_delta":
                    SawMessageDelta = true;
                    if (root.TryGetProperty("usage", out var deltaUsage) && deltaUsage.ValueKind == JsonValueKind.Object)
                        MergeUsage(deltaUsage);
                    break;

                case "message_stop":
                    SawMessageStop = true;
                    break;

                case "error":
                    SawUpstreamError = true;
                    break;
            }
        }
        catch (JsonException)
        {
            if (SawMessageStart)
                _streamedOutputUtf8Bytes += Encoding.UTF8.GetByteCount(payload);
        }
    }

    internal static TokenUsageCounts ParseMessageResponseUsage(ReadOnlySpan<byte> responseJson)
    {
        try
        {
            using var doc = JsonDocument.Parse(responseJson.ToArray());
            if (doc.RootElement.ValueKind == JsonValueKind.Object &&
                doc.RootElement.TryGetProperty("usage", out var usageEl) &&
                usageEl.ValueKind == JsonValueKind.Object)
            {
                var tap = new SseUsageTap();
                tap.MergeUsage(usageEl);
                return tap.BuildCompletedUsage();
            }
        }
        catch (JsonException)
        {
        }
        return default;
    }

    private void MergeUsage(JsonElement usage)
    {
        if (TryGetLong(usage, "input_tokens", out var input))
            _inputTokens = input;
        if (TryGetLong(usage, "output_tokens", out var output))
            _outputTokens = output;
        if (TryGetLong(usage, "cache_read_input_tokens", out var cacheRead))
            _cacheReadTokens = cacheRead;

        var hasBreakdown = false;
        long write5m = 0;
        long write1h = 0;
        if (usage.TryGetProperty("cache_creation", out var cc) && cc.ValueKind == JsonValueKind.Object)
        {
            if (TryGetLong(cc, "ephemeral_5m_input_tokens", out var e5))
            {
                write5m = e5;
                hasBreakdown = true;
            }
            if (TryGetLong(cc, "ephemeral_1h_input_tokens", out var e1))
            {
                write1h = e1;
                hasBreakdown = true;
            }
        }

        if (TryGetLong(usage, "cache_creation_input_tokens", out var totalWrite))
        {
            if (hasBreakdown)
            {
                var remainder = Math.Max(0, totalWrite - write5m - write1h);
                _cacheWrite5mTokens = write5m + remainder;
                _cacheWrite1hTokens = write1h;
            }
            else
            {
                _cacheWrite5mTokens = totalWrite;
            }
        }
        else if (hasBreakdown)
        {
            _cacheWrite5mTokens = write5m;
            _cacheWrite1hTokens = write1h;
        }

        if (usage.TryGetProperty("server_tool_use", out var serverTools) &&
            serverTools.ValueKind == JsonValueKind.Object &&
            TryGetLong(serverTools, "web_search_requests", out var searches))
        {
            _webSearchRequests = (int)Math.Clamp(searches, 0, int.MaxValue);
        }
    }

    private static bool TryGetLong(JsonElement obj, string property, out long value)
    {
        if (obj.TryGetProperty(property, out var prop) && prop.ValueKind == JsonValueKind.Number && prop.TryGetInt64(out var n) && n >= 0)
        {
            value = n;
            return true;
        }
        value = 0;
        return false;
    }
}
