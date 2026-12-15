using System.Security.Cryptography;
using System.Text;

namespace Ahaarly.Api.Learning;

// This is an isolated read-only transport contract, not a telemetry query API.
// The producer attests one canonical, deduplicated logical-execution cohort.
internal enum EngineeringAggregateProvenance
{
    DeduplicatedLogicalExecutionsV1 = 1
}
internal readonly record struct SignedEngineeringCohort(
    int ContractVersion, EngineeringAggregateProvenance Provenance, EngineeringDailyAggregate Aggregate,
    long FinalizedUnixSeconds, byte[] Signature)
{
    internal const int CurrentVersion = 1;

    // Fixed, domain-separated, culture-invariant encoding; all signed fields are typed.
    internal byte[] SigningBytes()
    {
        var key = Aggregate.Key;
        return Encoding.UTF8.GetBytes(FormattableString.Invariant(
            $"ahaarly.engineering-cohort|{ContractVersion}|{(int)Provenance}|{(int)key.Skill}|{(int)key.Code}|{key.BaseVersion.PromptDate.DayNumber}|{key.BaseVersion.PromptRevision}|{key.BaseVersion.SkillVersion}|{key.UtcDay.DayNumber}|{Aggregate.Samples}|{Aggregate.Failures}|{FinalizedUnixSeconds}"));
    }
}

internal interface ISignedEngineeringCohortReader
{
    Task<SignedEngineeringCohort?> ReadAsync(EngineeringCohortKey key, CancellationToken ct);
}

// Explicitly constructed only with a reviewed source and pinned public key.
// No registration, credentials, network access, or production activation.
internal sealed class TrustedEngineeringAggregateSource : IEngineeringDailyAggregateSource
{
    private readonly ISignedEngineeringCohortReader reader;
    private readonly byte[] publicKey;
    private readonly LearningBaseVersion approvedVersion;
    private readonly TimeProvider clock;

    internal TrustedEngineeringAggregateSource(ISignedEngineeringCohortReader reader,
        byte[] subjectPublicKeyInfo, LearningBaseVersion approvedVersion, TimeProvider clock)
    {
        ArgumentNullException.ThrowIfNull(reader);
        ArgumentNullException.ThrowIfNull(subjectPublicKeyInfo);
        ArgumentNullException.ThrowIfNull(clock);
        if (!approvedVersion.Valid || subjectPublicKeyInfo.Length is < 1 or > 512)
            throw new ArgumentException("Invalid aggregate trust configuration.");
        publicKey = subjectPublicKeyInfo.ToArray();
        using var key = ECDsa.Create();
        key.ImportSubjectPublicKeyInfo(publicKey, out var read);
        if (read != publicKey.Length || key.ExportParameters(false).Curve.Oid.Value != "1.2.840.10045.3.1.7")
            throw new ArgumentException("Expected one P-256 public key.");
        this.reader = reader;
        this.approvedVersion = approvedVersion;
        this.clock = clock;
    }

    public async Task<EngineeringDailyAggregate?> ReadAsync(EngineeringCohortKey key, CancellationToken ct)
    {
        ct.ThrowIfCancellationRequested();
        var now = clock.GetUtcNow();
        var today = DateOnly.FromDateTime(now.UtcDateTime);
        if (key.BaseVersion != approvedVersion || key.BaseVersion.PromptDate > key.UtcDay ||
            !Enum.IsDefined(key.Skill) || !Enum.IsDefined(key.Code) ||
            key.UtcDay >= today || key.UtcDay < today.AddDays(-LearningEvidenceStore.LookbackDays))
            return null;

        var response = await reader.ReadAsync(key, ct);
        ct.ThrowIfCancellationRequested();
        if (response is not { } row || row.ContractVersion != SignedEngineeringCohort.CurrentVersion ||
            row.Provenance != EngineeringAggregateProvenance.DeduplicatedLogicalExecutionsV1 ||
            row.Aggregate.Key != key || row.Signature is not { Length: 64 })
            return null;

        var completedAt = new DateTimeOffset(key.UtcDay.AddDays(1).ToDateTime(TimeOnly.MinValue, DateTimeKind.Utc));
        if (row.FinalizedUnixSeconds < completedAt.ToUnixTimeSeconds() ||
            row.FinalizedUnixSeconds > now.ToUnixTimeSeconds())
            return null;

        LearningEvidence evidence;
        try { evidence = LearningEvidence.Aggregate(row.Aggregate.Samples, row.Aggregate.Failures); }
        catch (ArgumentException) { return null; }
        if (!EngineeringDefectIntake.Accepts(key.Skill, key.Code, evidence)) return null;

        using var verifier = ECDsa.Create();
        verifier.ImportSubjectPublicKeyInfo(publicKey, out _);
        if (!verifier.VerifyData(row.SigningBytes(), row.Signature.ToArray(),
                HashAlgorithmName.SHA256, DSASignatureFormat.IeeeP1363FixedFieldConcatenation))
            return null;
        ct.ThrowIfCancellationRequested();
        return row.Aggregate;
    }
}
