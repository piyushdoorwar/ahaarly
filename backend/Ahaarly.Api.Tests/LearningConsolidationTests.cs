using Ahaarly.Api.Learning;
using Microsoft.Data.Sqlite;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Tests;

public sealed class LearningConsolidationTests
{
    private static readonly LearningBaseVersion Base = new(new DateOnly(2026, 12, 12), 1, 1);
    private static LearningCandidate Label(LearningTrigger trigger, LearningBaseVersion? version = null) =>
        LearningCandidate.Create(LearningSkill.LabelCapture, trigger, version ?? Base,
            LearningEvidence.Aggregate(30, 4));

    [Fact]
    public async Task RSI_08_equivalent_typed_guidance_is_grouped_without_pooling_evidence()
    {
        await using var connection = new SqliteConnection("Data Source=:memory:");
        await connection.OpenAsync();
        var options = new DbContextOptionsBuilder<LearningDraftDb>().UseSqlite(connection).Options;
        await using var db = new LearningDraftDb(options);
        await db.Database.EnsureCreatedAsync();
        var store = new LearningDraftStore(db);
        var a = Label(LearningTrigger.InvalidInput);
        var b = Label(LearningTrigger.UnavailableCapability);
        var first = await store.SubmitAsync(a);
        var second = await store.SubmitAsync(b);
        var older = await store.SubmitAsync(Label(LearningTrigger.InvalidInput, Base with { PromptRevision = 2 }));
        var unrelated = await store.SubmitAsync(LearningCandidate.Create(LearningSkill.FoodProposal,
            LearningTrigger.MissingInput, Base, LearningEvidence.Aggregate(30, 4)));
        var day = DateOnly.FromDateTime(db.Now().UtcDateTime).AddDays(-1);
        var evidence = new LearningEvidenceStore(db);
        Assert.Equal(EvidenceAppendStatus.Added, await evidence.AppendAsync(first.CandidateId, a.Fingerprint, day, 40, 4));
        Assert.Equal(EvidenceAppendStatus.Added, await evidence.AppendAsync(second.CandidateId, b.Fingerprint, day, 40, 4));
        var item = await new LearningReviewStore(db).DetailAsync(first.CandidateId, default);
        var group = Assert.IsType<LearningConsolidation>(item!.Consolidation);
        Assert.Equal(new[] { first.CandidateId, second.CandidateId }.Min(), group.RepresentativeId);
        Assert.Contains(group.Related, r => r.Id == second.CandidateId && r.Relation == LearningRelation.EquivalentGuidance);
        Assert.Contains(group.Related, r => r.Id == older.CandidateId && r.Relation == LearningRelation.DifferentBaseVersion);
        Assert.DoesNotContain(group.Related, r => r.Id == unrelated.CandidateId);
        Assert.Equal(1, group.OverlappingUtcDays);
        Assert.False(group.BlocksEvaluation);
        Assert.Equal(40L, item.Evidence.Samples);
        Assert.Equal(4, await db.Candidates.CountAsync());
        var other = await new LearningReviewStore(db).DetailAsync(second.CandidateId, default);
        Assert.Equal(group.RepresentativeId, other!.Consolidation!.RepresentativeId);
        Assert.Equal(40L, other.Evidence.Samples);
    }

    [Fact]
    public async Task RSI_08_invalid_peer_blocks_evaluation_until_explicit_retirement()
    {
        await using var connection = new SqliteConnection("Data Source=:memory:");
        await connection.OpenAsync();
        var options = new DbContextOptionsBuilder<LearningDraftDb>().UseSqlite(connection).Options;
        await using var db = new LearningDraftDb(options);
        await db.Database.EnsureCreatedAsync();
        var store = new LearningDraftStore(db);
        var a = Label(LearningTrigger.InvalidInput);
        var b = Label(LearningTrigger.UnavailableCapability);
        var first = await store.SubmitAsync(a);
        var second = await store.SubmitAsync(b);
        // Simulate a legacy/corrupt row from outside the immutable intake contract.
        await db.Candidates.Where(x => x.Id == second.CandidateId)
            .ExecuteUpdateAsync(s => s.SetProperty(x => x.Instruction, "Invented invalid guidance"));
        db.ChangeTracker.Clear();
        var review = new LearningReviewStore(db);
        var item = await review.DetailAsync(first.CandidateId, default);
        Assert.True(item!.Consolidation!.HasPolicyConflict);
        Assert.Equal(LearningLifecycle.PolicyConflict, item.Lifecycle);
        var key = LearningEvaluationRunner.RunKey(a, 1, 1);
        Assert.Null(await new LearningJobStore(db).AcquireKeyAsync(key, LearningWorkerMode.Enabled,
            new(3, 100, 1m, 30000, 10), new(0, 0, 1000), requiredDraftId: first.CandidateId));
        Assert.True(await review.RecordAsync(second.CandidateId, b.Fingerprint, 1, null, "synthetic-operator",
            LearningReviewAction.Reject, LearningReviewReason.UnsafeGuidance, default));
        var after = await review.DetailAsync(first.CandidateId, default);
        Assert.False(after!.Consolidation!.HasPolicyConflict);
        Assert.Contains(after.Consolidation.Related, r => r.Id == second.CandidateId && r.Reviewed);
        Assert.Equal(2, await db.Candidates.CountAsync());
    }
}
