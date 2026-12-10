using System.Text.Json;
using System.Text.RegularExpressions;
using Ahaarly.Api.Catalog;

namespace Ahaarly.Api.Identity;

internal sealed record GoogleSignInRequest(string? IdToken, bool CancelDeletion = false, bool StartNew = false,
    Guid? DeletionReference = null, Guid? ExpectedAccountId = null);

internal sealed record UserProfilePayload(
    int? BirthYear = null,
    string? Sex = null,
    string? Goal = null,
    int? CalorieTarget = null,
    int? ProteinTarget = null,
    int? FluidsTarget = null,
    int? StepsTarget = null,
    string? Notes = null)
{
    private static readonly HashSet<string> Sexes = ["female", "male", "other"];
    private static readonly HashSet<string> Goals = ["lose", "maintain", "gain"];

    internal bool IsValid(int currentYear) =>
        (BirthYear is null || BirthYear >= 1900 && BirthYear <= currentYear) &&
        (Sex is null || Sexes.Contains(Sex)) &&
        (Goal is null || Goals.Contains(Goal)) &&
        (CalorieTarget is null || CalorieTarget is >= 500 and <= 10_000) &&
        (ProteinTarget is null || ProteinTarget is >= 1 and <= 1_000) &&
        (FluidsTarget is null || FluidsTarget is >= 1 and <= 20_000) &&
        (StepsTarget is null || StepsTarget is >= 1 and <= 200_000) &&
        (Notes is null || Notes.Length <= 500);

    internal UserProfilePayload Normalized() => this with
    {
        Notes = string.IsNullOrWhiteSpace(Notes) ? null : Notes.Trim(),
    };
}

internal sealed record UpdateProfileRequest(
    string? DisplayName = null,
    UserProfilePayload? Profile = null,
    IReadOnlyList<string>? SeenNotices = null);

internal sealed record UserSummaryResponse(
    Guid Id,
    string Email,
    string DisplayName,
    string? PictureUrl,
    UserProfilePayload? Profile,
    IReadOnlyList<string> SeenNotices,
    DateTimeOffset CreatedAt,
    DateTimeOffset LastSeenAt,
    string GoogleSubjectHash);

internal sealed record GoogleSignInResponse(
    string SessionToken,
    DateTimeOffset ExpiresAt,
    bool IsNewUser,
    UserSummaryResponse User);

internal static partial class UserSerialization
{
    private static readonly JsonSerializerOptions Json = new(JsonSerializerDefaults.Web)
    {
        DefaultIgnoreCondition = System.Text.Json.Serialization.JsonIgnoreCondition.WhenWritingNull,
    };

    [GeneratedRegex("^[a-z0-9_.-]{1,64}$", RegexOptions.CultureInvariant)]
    private static partial Regex NoticePattern();

    internal static bool TryMergeNotices(
        IReadOnlyList<string> existing,
        IReadOnlyList<string>? incoming,
        out List<string> merged)
    {
        merged = [.. existing];
        if (incoming is null)
            return true;

        if (incoming.Count > 64)
            return false;

        var seen = new HashSet<string>(existing, StringComparer.Ordinal);
        foreach (var raw in incoming)
        {
            if (raw is null || !NoticePattern().IsMatch(raw))
                return false;
            if (seen.Add(raw))
                merged.Add(raw);
        }

        return merged.Count <= 64;
    }

    internal static string SerializeProfile(UserProfilePayload profile) =>
        JsonSerializer.Serialize(profile.Normalized(), Json);

    internal static UserProfilePayload? DeserializeProfile(string? json) =>
        string.IsNullOrWhiteSpace(json) ? null : JsonSerializer.Deserialize<UserProfilePayload>(json, Json);

    internal static string SerializeNotices(IReadOnlyList<string> notices) =>
        JsonSerializer.Serialize(notices, Json);

    internal static List<string> DeserializeNotices(string? json) =>
        string.IsNullOrWhiteSpace(json)
            ? []
            : JsonSerializer.Deserialize<List<string>>(json, Json) ?? [];

    internal static UserSummaryResponse ToSummary(UserAccount user) =>
        new(
            user.Id,
            user.Email,
            user.DisplayName,
            user.PictureUrl,
            DeserializeProfile(user.ProfileJson),
            DeserializeNotices(user.SeenNoticesJson),
            user.CreatedAt,
            user.LastSeenAt,
            AccountDeletionEndpoints.HashSubject(user.GoogleSub));
}
