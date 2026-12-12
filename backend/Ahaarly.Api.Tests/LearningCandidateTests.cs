using Ahaarly.Api.Learning;
using Microsoft.Data.Sqlite;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Tests;

public sealed class LearningCandidateTests
{
    private static readonly LearningBaseVersion Base = new(new DateOnly(2026, 12, 12), 2, 1);
    private static LearningCandidate Draft(LearningEvidence? evidence = null, LearningBaseVersion? version = null) =>
        LearningCandidate.Create(LearningSkill.FoodProposal, LearningTrigger.MissingInput,
            version ?? Base, evidence ?? LearningEvidence.Synthetic(SyntheticFixture.MissingServing));

    [Fact]
    public void RSI_08_candidates_are_inactive_typed_and_version_scoped()
    {
        var candidate = Draft();
        Assert.Equal(LearningCandidateState.Draft, candidate.State);
        Assert.Equal(LearningGuidance.AskForMissingFacts, candidate.Guidance);
        Assert.Equal(LearningRisk.Low, candidate.Risk);
        Assert.Contains("retain known fields", candidate.Instruction);
        Assert.Equal(64, candidate.Fingerprint.Length);
        Assert.Equal(candidate.Fingerprint, Draft(LearningEvidence.Aggregate(50, 10)).Fingerprint);
        Assert.NotEqual(candidate.Fingerprint, Draft(version: Base with { PromptRevision = 3 }).Fingerprint);
        Assert.NotEqual(candidate.Fingerprint, Draft(version: Base with { SkillVersion = 2 }).Fingerprint);
        Assert.NotEqual(candidate.Fingerprint, LearningCandidate.Create(LearningSkill.MyFoodEditor,
            LearningTrigger.MissingInput, Base, candidate.Evidence).Fingerprint);
    }

    [Theory]
    [InlineData(19, 1)]
    [InlineData(20, 0)]
    [InlineData(20, 21)]
    [InlineData(1000001, 1)]
    public void RSI_02_RSI_08_rejects_invalid_or_small_aggregate(int total, int failed)
        => Assert.Throws<ArgumentOutOfRangeException>(() => LearningEvidence.Aggregate(total, failed));

    [Fact]
    public void RSI_08_unknown_scopes_versions_and_mismatched_synthetic_evidence_fail_closed()
    {
        Assert.Throws<ArgumentException>(() => Draft(version: Base with { SkillVersion = 0 }));
        Assert.Throws<ArgumentException>(() => LearningCandidate.Create((LearningSkill)999,
            LearningTrigger.MissingInput, Base, LearningEvidence.Aggregate(20, 1)));
        Assert.Throws<ArgumentException>(() => LearningCandidate.Create(LearningSkill.FoodProposal,
            LearningTrigger.UncertainMutation, Base, LearningEvidence.Aggregate(20, 1)));
        Assert.Throws<ArgumentOutOfRangeException>(() => LearningEvidence.Synthetic((SyntheticFixture)999));
        Assert.Throws<ArgumentException>(() => Draft(LearningEvidence.Synthetic(SyntheticFixture.InvalidLabel)));
    }

    [Fact]
    public void RSI_05_RSI_06_defect_and_uncertain_mutation_guidance_never_authorize_a_write()
    {
        var uncertain = LearningCandidate.Create(LearningSkill.NutritionSync, LearningTrigger.UncertainMutation,
            Base, LearningEvidence.Synthetic(SyntheticFixture.LostWriteReceipt));
        Assert.Equal(LearningGuidance.ReconcileReceipt, uncertain.Guidance);
        Assert.Equal(LearningRisk.ReviewRequired, uncertain.Risk);
        Assert.Contains("before any explicit retry", uncertain.Instruction);
        var defect = LearningCandidate.Create(LearningSkill.LabelCapture, LearningTrigger.SuspectedDefect,
            Base, LearningEvidence.Synthetic(SyntheticFixture.ContractMismatch));
        Assert.Equal(LearningGuidance.InvestigateContract, defect.Guidance);
        Assert.Contains("never bypass", defect.Instruction);
        Assert.Equal(LearningCandidateState.Draft, defect.State);
    }

    [Fact]
    public async Task RSI_10_isolated_store_persists_one_immutable_draft_and_audit_across_contexts()
    {
        await using var connection = new SqliteConnection("Data Source=:memory:");
        await connection.OpenAsync();
        var options = new DbContextOptionsBuilder<LearningDraftDb>().UseSqlite(connection).Options;
        Guid id;
        await using (var db = new LearningDraftDb(options))
        {
            await db.Database.EnsureCreatedAsync();
            Assert.All(db.Model.GetEntityTypes(), type => Assert.Equal("learning", type.GetSchema()));
            var receipt = await new LearningDraftStore(db).SubmitAsync(Draft(LearningEvidence.Aggregate(30, 2)));
            Assert.True(receipt.Created);
            id = receipt.CandidateId;
            Assert.Equal(7, id.Version);
        }
        await using (var db = new LearningDraftDb(options))
        {
            var receipt = await new LearningDraftStore(db).SubmitAsync(Draft(LearningEvidence.Aggregate(40, 5)));
            Assert.False(receipt.Created);
            Assert.Equal(id, receipt.CandidateId);
            var row = Assert.Single(await db.Candidates.ToListAsync());
            Assert.Equal(LearningCandidateState.Draft, row.State);
            Assert.Equal(1, row.Version);
            Assert.Equal(30, row.SampleCount);
            Assert.Equal(2, row.FailureCount);
            Assert.Equal("system", row.CreatedBy);
            Assert.Equal(row.CreatedAt, row.UpdatedAt);
            var audit = Assert.Single(await db.Audit.ToListAsync());
            Assert.Equal(id, audit.CandidateId);
            Assert.Equal(7, audit.Id.Version);
            Assert.Equal("draft_created", audit.Action);
            db.Entry(row).Property(x => x.State).IsModified = true;
            await Assert.ThrowsAsync<InvalidOperationException>(() => db.SaveChangesAsync());
        }
    }

    [Fact]
    public async Task RSI_10_unique_fingerprint_blocks_duplicate_rows_and_rolled_back_audits()
    {
        await using var connection = new SqliteConnection("Data Source=:memory:");
        await connection.OpenAsync();
        var options = new DbContextOptionsBuilder<LearningDraftDb>().UseSqlite(connection).Options;
        await using var db = new LearningDraftDb(options);
        await db.Database.EnsureCreatedAsync();
        await new LearningDraftStore(db).SubmitAsync(Draft());
        var duplicate = new LearningDraftRow(Draft());
        db.Candidates.Add(duplicate);
        db.Audit.Add(new LearningDraftAuditRow(duplicate.Id));
        await Assert.ThrowsAsync<DbUpdateException>(() => db.SaveChangesAsync());
        db.ChangeTracker.Clear();
        Assert.Single(await db.Candidates.ToListAsync());
        Assert.Single(await db.Audit.ToListAsync());
    }

    [Fact]
    public async Task RSI_09_cancelled_draft_submission_never_writes()
    {
        await using var connection = new SqliteConnection("Data Source=:memory:");
        await connection.OpenAsync();
        await using var db = new LearningDraftDb(new DbContextOptionsBuilder<LearningDraftDb>().UseSqlite(connection).Options);
        await db.Database.EnsureCreatedAsync();
        using var cancelled = new CancellationTokenSource();
        cancelled.Cancel();
        await Assert.ThrowsAnyAsync<OperationCanceledException>(() => new LearningDraftStore(db).SubmitAsync(Draft(), cancelled.Token));
        Assert.Empty(await db.Candidates.ToListAsync());
        Assert.Empty(await db.Audit.ToListAsync());
    }
}
