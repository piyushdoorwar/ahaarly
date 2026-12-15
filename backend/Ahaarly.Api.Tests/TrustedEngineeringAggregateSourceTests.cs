using System.Security.Cryptography;
using Ahaarly.Api.Learning;
using Microsoft.Data.Sqlite;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Tests;

public sealed class TrustedEngineeringAggregateSourceTests
{
    private sealed class Clock : TimeProvider
    {
        public override DateTimeOffset GetUtcNow() => new(2026, 12, 15, 12, 0, 0, TimeSpan.Zero);
    }
    private sealed class Reader : ISignedEngineeringCohortReader
    {
        internal SignedEngineeringCohort? Row;
        internal int Calls;
        public Task<SignedEngineeringCohort?> ReadAsync(EngineeringCohortKey key, CancellationToken ct)
        {
            ct.ThrowIfCancellationRequested();
            Calls++;
            return Task.FromResult(Row);
        }
    }

    private static readonly EngineeringCohortKey Key = new(LearningSkill.MyFoodEditor,
        EngineeringDefectCode.BackendResponseContractMismatch, new(new DateOnly(2026, 12, 12), 2, 1),
        new DateOnly(2026, 12, 14));
    private static SignedEngineeringCohort Sign(ECDsa signer, SignedEngineeringCohort row) =>
        row with { Signature = signer.SignData(row.SigningBytes(), HashAlgorithmName.SHA256,
            DSASignatureFormat.IeeeP1363FixedFieldConcatenation) };

    private static SignedEngineeringCohort Row(ECDsa signer, int samples = 30, int failures = 3) =>
        Sign(signer, new(1, EngineeringAggregateProvenance.DeduplicatedLogicalExecutionsV1,
            new(Key, samples, failures), new Clock().GetUtcNow().AddHours(-1).ToUnixTimeSeconds(), []));

    [Fact]
    public async Task RSI_06_08_signed_cohorts_fail_closed_on_provenance_scope_time_and_tampering()
    {
        using var signer = ECDsa.Create(ECCurve.NamedCurves.nistP256);
        using var other = ECDsa.Create(ECCurve.NamedCurves.nistP256);
        var reader = new Reader();
        var source = new TrustedEngineeringAggregateSource(reader, signer.ExportSubjectPublicKeyInfo(),
            Key.BaseVersion, new Clock());
        var row = Row(signer);
        Assert.Null(await source.ReadAsync(Key with { UtcDay = new(2026, 12, 15) }, default));
        Assert.Null(await source.ReadAsync(Key with { BaseVersion = Key.BaseVersion with { PromptRevision = 3 } }, default));
        Assert.Null(await source.ReadAsync(Key with { UtcDay = new(2026, 12, 11) }, default));
        Assert.Equal(0, reader.Calls);

        foreach (var invalid in new SignedEngineeringCohort?[]
        {
            null,
            row with { Signature = [] },
            row with { Aggregate = row.Aggregate with { Samples = 31 } },
            Row(other),
            Sign(signer, row with { ContractVersion = 2 }),
            Sign(signer, row with { Provenance = (EngineeringAggregateProvenance)0 }),
            Sign(signer, row with { Aggregate = row.Aggregate with { Key = Key with { Skill = LearningSkill.LabelCapture } } }),
            Sign(signer, row with { FinalizedUnixSeconds = new Clock().GetUtcNow().AddDays(-1).ToUnixTimeSeconds() }),
            Sign(signer, row with { FinalizedUnixSeconds = new Clock().GetUtcNow().AddSeconds(1).ToUnixTimeSeconds() }),
            Row(signer, 19, 3),
            Row(signer, 30, 2),
            Row(signer, 30, 31)
        })
        {
            reader.Row = invalid;
            Assert.Null(await source.ReadAsync(Key, default));
        }
        reader.Row = row;
        Assert.Equal(row.Aggregate, await source.ReadAsync(Key, default));
        using var cancelled = new CancellationTokenSource();
        cancelled.Cancel();
        await Assert.ThrowsAnyAsync<OperationCanceledException>(() => source.ReadAsync(Key, cancelled.Token));
    }

    [Fact]
    public async Task RSI_08_signed_source_integrates_with_atomic_daily_ledger_and_conflict_fence()
    {
        using var signer = ECDsa.Create(ECCurve.NamedCurves.nistP256);
        var reader = new Reader { Row = Row(signer) };
        var clock = new Clock();
        var source = new TrustedEngineeringAggregateSource(reader, signer.ExportSubjectPublicKeyInfo(),
            Key.BaseVersion, clock);
        await using var connection = new SqliteConnection("Data Source=:memory:");
        await connection.OpenAsync();
        await using var db = new LearningDraftDb(new DbContextOptionsBuilder<LearningDraftDb>()
            .UseSqlite(connection).Options, clock);
        await db.Database.EnsureCreatedAsync();
        var pipeline = new EngineeringEvidencePipeline(db, source);

        reader.Row = Row(signer) with { Signature = [] };
        Assert.Equal(EvidenceAppendStatus.Invalid, (await pipeline.ImportAsync(Key)).Status);
        Assert.Empty(await db.Candidates.ToListAsync());
        Assert.Empty(await db.EvidenceWindows.ToListAsync());

        reader.Row = Row(signer);
        var first = await pipeline.ImportAsync(Key);
        Assert.Equal(EvidenceAppendStatus.Added, first.Status);
        Assert.Equal(new EngineeringIntakeResult(first.CandidateId, EvidenceAppendStatus.Duplicate),
            await pipeline.ImportAsync(Key));
        var id = first.CandidateId ?? throw new InvalidOperationException("Missing candidate receipt.");
        Assert.Equal(new LearningEvidenceSummary(1, 30, 3, false),
            await new LearningEvidenceStore(db).SummaryAsync(id, default));

        reader.Row = Row(signer, 30, 4);
        Assert.Equal(EvidenceAppendStatus.Conflict, (await pipeline.ImportAsync(Key)).Status);
        Assert.Equal(1, await db.Candidates.CountAsync());
        Assert.Equal(2, await db.EvidenceWindows.CountAsync());
        var item = await new LearningReviewStore(db).DetailAsync(id, default);
        Assert.Equal(LearningLifecycle.EvidenceConflict, item!.Lifecycle);
    }
}
