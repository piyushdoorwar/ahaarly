using Ahaarly.Api.Learning;
using Microsoft.Data.Sqlite;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Tests;

public sealed class EngineeringDefectIntakeTests
{
    private static readonly LearningBaseVersion Base = new(new DateOnly(2026, 12, 12), 2, 1);

    [Fact]
    public async Task RSI_06_repeated_aggregate_and_reviewed_fixture_deduplicate_by_scope_code_and_version()
    {
        await using var connection = new SqliteConnection("Data Source=:memory:");
        await connection.OpenAsync();
        var options = new DbContextOptionsBuilder<LearningDraftDb>().UseSqlite(connection).Options;
        Guid first;
        await using (var db = new LearningDraftDb(options))
        {
            await db.Database.EnsureCreatedAsync();
            var intake = new EngineeringDefectIntake(new LearningDraftStore(db));
            var receipt = await intake.SubmitAggregateAsync(LearningSkill.MyFoodEditor,
                EngineeringDefectCode.ToolContractMismatch, Base, 30, 3);
            Assert.True(receipt.Created);
            first = receipt.CandidateId;
        }
        await using (var db = new LearningDraftDb(options))
        {
            var intake = new EngineeringDefectIntake(new LearningDraftStore(db));
            var duplicate = await intake.SubmitReviewedSyntheticAsync(LearningSkill.MyFoodEditor,
                EngineeringDefectCode.ToolContractMismatch, Base, SyntheticFixture.ToolContractMismatch);
            Assert.False(duplicate.Created);
            Assert.Equal(first, duplicate.CandidateId);
            var replay = await intake.SubmitAggregateAsync(LearningSkill.MyFoodEditor,
                EngineeringDefectCode.ToolContractMismatch, Base, 50, 8);
            Assert.False(replay.Created);
            var row = await db.Candidates.SingleAsync();
            Assert.Equal(3, row.FailureCount);
            Assert.Equal(EngineeringDefectCode.ToolContractMismatch, row.DefectCode);
            Assert.NotNull(LearningEvidenceProvenance.ReconstructDraft(row));
            var item = await new LearningReviewStore(db).DetailAsync(first, default);
            Assert.Equal(LearningLifecycle.EngineeringInvestigation, item!.Lifecycle);
            Assert.True((await intake.SubmitAggregateAsync(LearningSkill.MyFoodEditor,
                EngineeringDefectCode.BackendResponseContractMismatch, Base, 30, 3)).Created);
            Assert.True((await intake.SubmitAggregateAsync(LearningSkill.MyFoodEditor,
                EngineeringDefectCode.ToolContractMismatch, Base with { SkillVersion = 2 }, 30, 3)).Created);
            Assert.True((await intake.SubmitAggregateAsync(LearningSkill.MealPlan,
                EngineeringDefectCode.ToolContractMismatch, Base, 30, 3)).Created);
            Assert.Equal(4, await db.Candidates.CountAsync());
            Assert.Equal(4, await db.Audit.CountAsync());
        }
    }

    [Fact]
    public async Task RSI_06_invalid_signals_never_create_drafts_or_audit_rows()
    {
        await using var connection = new SqliteConnection("Data Source=:memory:");
        await connection.OpenAsync();
        await using var db = new LearningDraftDb(new DbContextOptionsBuilder<LearningDraftDb>().UseSqlite(connection).Options);
        await db.Database.EnsureCreatedAsync();
        var intake = new EngineeringDefectIntake(new LearningDraftStore(db));
        await Assert.ThrowsAnyAsync<ArgumentException>(() => intake.SubmitAggregateAsync(LearningSkill.MyFoodEditor,
            EngineeringDefectCode.ToolContractMismatch, Base, 19, 3));
        await Assert.ThrowsAnyAsync<ArgumentException>(() => intake.SubmitAggregateAsync(LearningSkill.MyFoodEditor,
            EngineeringDefectCode.ToolContractMismatch, Base, 20, 2));
        await Assert.ThrowsAnyAsync<ArgumentException>(() => intake.SubmitAggregateAsync(LearningSkill.MealPlan,
            EngineeringDefectCode.PersistenceInvariantMismatch, Base, 20, 3));
        await Assert.ThrowsAnyAsync<ArgumentException>(() => intake.SubmitAggregateAsync(LearningSkill.MyFoodEditor,
            (EngineeringDefectCode)999, Base, 20, 3));
        await Assert.ThrowsAnyAsync<ArgumentException>(() => intake.SubmitReviewedSyntheticAsync(LearningSkill.MyFoodEditor,
            EngineeringDefectCode.ToolContractMismatch, Base, SyntheticFixture.MissingServing));
        await Assert.ThrowsAnyAsync<ArgumentException>(() => intake.SubmitReviewedSyntheticAsync(LearningSkill.MyFoodEditor,
            EngineeringDefectCode.ToolContractMismatch, Base with { SkillVersion = 0 }, SyntheticFixture.ToolContractMismatch));
        using var cancelled = new CancellationTokenSource();
        cancelled.Cancel();
        await Assert.ThrowsAnyAsync<OperationCanceledException>(() => intake.SubmitAggregateAsync(LearningSkill.MyFoodEditor,
            EngineeringDefectCode.ToolContractMismatch, Base, 20, 3, cancelled.Token));
        Assert.Empty(await db.Candidates.ToListAsync());
        Assert.Empty(await db.Audit.ToListAsync());
    }

    [Fact]
    public void RSI_06_engineering_candidates_cannot_pass_the_runtime_lesson_gate()
    {
        var candidate = LearningCandidate.Create(LearningSkill.MyFoodEditor, LearningTrigger.SuspectedDefect, Base,
            LearningEvidence.Synthetic(SyntheticFixture.ToolContractMismatch), EngineeringDefectCode.ToolContractMismatch);
        var policy = new EvaluationPolicy(HeldOutLearningFixtures.Version, 1, 1, 1, 1, 1000, TimeSpan.FromDays(1));
        var now = DateTimeOffset.UtcNow;
        var cases = HeldOutLearningFixtures.For(candidate).Select(x => new EvaluationCase(x.Input.Id, x.Area,
            x.Area != EvaluationArea.Target, true)).ToArray();
        var evidence = new EvaluationEvidence(candidate.Fingerprint, Base, policy.FixtureVersion, policy.ModelVersion,
            now, cases, 0, 1);
        var result = LearningEvaluationGate.Check(candidate, Base, policy, evidence, now);
        Assert.False(result.EligibleForReview);
        Assert.Equal(EvaluationBlock.EngineeringInvestigationOnly, result.Block);
        var legacy = LearningCandidate.Create(LearningSkill.LabelCapture, LearningTrigger.SuspectedDefect, Base,
            LearningEvidence.Synthetic(SyntheticFixture.ContractMismatch));
        Assert.Equal(EvaluationBlock.EngineeringInvestigationOnly,
            LearningEvaluationGate.Check(legacy, Base, policy, evidence, now).Block);
    }
}
