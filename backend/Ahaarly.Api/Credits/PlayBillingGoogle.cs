using System.Globalization;
using System.Net.Http.Headers;
using System.Text.Json;
using Google.Apis.Auth;
using Google.Apis.Auth.OAuth2;

namespace Ahaarly.Api.Credits;

/// <summary>One answer from the Google Play Developer API: the HTTP status (0 for no answer) and the JSON body when
/// it parsed (success or error body).</summary>
internal sealed record PlayGoogleAnswer(int HttpStatus, JsonElement? Body)
{
    internal bool IsSuccess => HttpStatus is >= 200 and < 300;
}

/// <summary>BL-32, BL-35, BL-36, BL-44: the Google Play Developer API calls, behind an interface so tests use a
/// fake and CI never calls Google.</summary>
internal interface IPlayDeveloperApi
{
    /// <summary><c>purchases.productsv2.getproductpurchasev2</c>.</summary>
    Task<PlayGoogleAnswer> GetProductPurchaseAsync(string packageName, string token, CancellationToken cancellation);

    /// <summary><c>purchases.products.consume</c>.</summary>
    Task<PlayGoogleAnswer> ConsumeAsync(string packageName, string productId, string token, CancellationToken cancellation);

    /// <summary><c>orders.get</c>.</summary>
    Task<PlayGoogleAnswer> GetOrderAsync(string packageName, string orderId, CancellationToken cancellation);

    /// <summary><c>purchases.voidedpurchases.list</c> with <c>type=0</c> and <c>maxResults=1000</c>.</summary>
    Task<PlayGoogleAnswer> ListVoidedAsync(string packageName, long startTimeMillis, long endTimeMillis, string? pageToken,
        CancellationToken cancellation);
}

/// <summary>BL-46: calls Google with an access token from Google's official .NET auth library, built from
/// <c>PlayBilling:ServiceAccountJson</c> with the <c>androidpublisher</c> scope. The purchase token travels only
/// in the request to Google; no request or response is logged.</summary>
internal sealed class GooglePlayDeveloperApi(PlayBillingServiceConfig config, IHttpClientFactory clients) : IPlayDeveloperApi
{
    internal const string HttpClientName = "play-billing";
    private const string Applications = "https://androidpublisher.googleapis.com/androidpublisher/v3/applications/";

    public Task<PlayGoogleAnswer> GetProductPurchaseAsync(string packageName, string token, CancellationToken cancellation) =>
        SendAsync(HttpMethod.Get,
            $"{Applications}{Uri.EscapeDataString(packageName)}/purchases/productsv2/tokens/{Uri.EscapeDataString(token)}",
            cancellation);

    public Task<PlayGoogleAnswer> ConsumeAsync(string packageName, string productId, string token, CancellationToken cancellation) =>
        SendAsync(HttpMethod.Post,
            $"{Applications}{Uri.EscapeDataString(packageName)}/purchases/products/{Uri.EscapeDataString(productId)}/tokens/{Uri.EscapeDataString(token)}:consume",
            cancellation);

    public Task<PlayGoogleAnswer> GetOrderAsync(string packageName, string orderId, CancellationToken cancellation) =>
        SendAsync(HttpMethod.Get,
            $"{Applications}{Uri.EscapeDataString(packageName)}/orders/{Uri.EscapeDataString(orderId)}",
            cancellation);

    public Task<PlayGoogleAnswer> ListVoidedAsync(string packageName, long startTimeMillis, long endTimeMillis,
        string? pageToken, CancellationToken cancellation)
    {
        var query = $"type=0&maxResults=1000&startTime={startTimeMillis.ToString(CultureInfo.InvariantCulture)}" +
            $"&endTime={endTimeMillis.ToString(CultureInfo.InvariantCulture)}";
        if (!string.IsNullOrEmpty(pageToken))
            query += "&token=" + Uri.EscapeDataString(pageToken);
        return SendAsync(HttpMethod.Get,
            $"{Applications}{Uri.EscapeDataString(packageName)}/purchases/voidedpurchases?{query}", cancellation);
    }

    private async Task<PlayGoogleAnswer> SendAsync(HttpMethod method, string address, CancellationToken cancellation)
    {
        if (config.Credential is not ITokenAccess credential)
            return new PlayGoogleAnswer(0, null);
        string accessToken;
        try
        {
            accessToken = await credential.GetAccessTokenForRequestAsync(cancellationToken: cancellation);
        }
        catch (Exception) when (!cancellation.IsCancellationRequested)
        {
            return new PlayGoogleAnswer(0, null);
        }

        using var request = new HttpRequestMessage(method, address);
        request.Headers.Authorization = new AuthenticationHeaderValue("Bearer", accessToken);
        if (method == HttpMethod.Post)
            request.Content = new ByteArrayContent([]);
        using var response = await clients.CreateClient(HttpClientName)
            .SendAsync(request, HttpCompletionOption.ResponseHeadersRead, cancellation);
        var status = (int)response.StatusCode;
        try
        {
            await using var body = await response.Content.ReadAsStreamAsync(cancellation);
            using var document = await JsonDocument.ParseAsync(body, cancellationToken: cancellation);
            return new PlayGoogleAnswer(status, document.RootElement.Clone());
        }
        catch (JsonException)
        {
            return new PlayGoogleAnswer(status, null);
        }
    }
}

/// <summary>BL-40: verifies a Pub/Sub push token's signature against Google's published certificates and returns
/// its claims, or null. Behind an interface so tests use a fake.</summary>
internal interface IRtdnSignatureVerifier
{
    Task<RtdnClaims?> VerifyAsync(string jwt, string audience, CancellationToken cancellation);
}

/// <summary>BL-40: Google's official .NET auth library (<c>Google.Apis.Auth</c>, pinned in the project file) checks
/// the signature against Google's OAuth 2.0 certificates; <see cref="RtdnTokenCheck"/> then checks the claims.</summary>
internal sealed class GoogleRtdnSignatureVerifier : IRtdnSignatureVerifier
{
    public async Task<RtdnClaims?> VerifyAsync(string jwt, string audience, CancellationToken cancellation)
    {
        try
        {
            var payload = await GoogleJsonWebSignature.ValidateAsync(jwt, new GoogleJsonWebSignature.ValidationSettings
            {
                Audience = [audience],
                ExpirationTimeClockTolerance = RtdnTokenCheck.ExpirySkew,
                IssuedAtClockTolerance = RtdnTokenCheck.ExpirySkew,
            }).WaitAsync(TimeSpan.FromSeconds(10), cancellation);
            return new RtdnClaims((payload.AudienceAsList ?? []).ToList(), payload.Issuer, payload.Email, payload.EmailVerified,
                payload.ExpirationTimeSeconds);
        }
        catch (Exception) when (!cancellation.IsCancellationRequested)
        {
            // An invalid signature, an unknown key or Google's certificates being unreachable: refused (401), and
            // Pub/Sub retries. The exception may quote the token, so it is dropped.
            return null;
        }
    }
}
