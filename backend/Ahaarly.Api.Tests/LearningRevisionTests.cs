using Ahaarly.Api.Learning;
using Microsoft.Data.Sqlite;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Tests;

public sealed class LearningRevisionTests
{
    private static LearningCandidate Draft(int revision, LearningSkill skill = LearningSkill.FoodProposal) =>
        LearningCandidate.Create(skill, LearningTrigger.MissingInput,
            new(new DateOnly(2026, 12, 12), revision, 1), LearningEvidence.Synthetic(SyntheticFixture.MissingServing));

    [Theory]
    [InlineData(false)]
    [InlineData(true)]
    public async Task RSI_14_successor_requires_a_bound_change_request_and_preserves_immutable_lineage(bool reject)
    {
        await using var connection = new SqliteConnection("Data Source=:memory:");
        await connection.OpenAsync();
        var options = new DbContextOptionsBuilder<LearningDraftDb>().UseSqlite(connection).Options;
        Guid id, decisionId;
        var original = Draft(1);
        await using (var db = new LearningDraftDb(options))
        {
            await db.Database.EnsureCreatedAsync();
            id = (await new LearningDraftStore(db).SubmitAsync(original)).CandidateId;
            Assert.True(await new LearningReviewStore(db).RecordAsync(id, original.Fingerprint, 1, null,
                "synthetic-operator", reject ? LearningReviewAction.Reject : LearningReviewAction.RequestChanges,
                LearningReviewReason.InsufficientEvidence, default));
            decisionId = (await db.ReviewDecisions.AsNoTracking().SingleAsync()).Id;
        }
        await using (var db = new LearningDraftDb(options))
        {
            var store = new LearningRevisionStore(db);
            Assert.Null(await store.CreateSuccessorAsync(id, original.Fingerprint, 1, Guid.NewGuid(),
                Draft(2), "synthetic-operator"));
            Assert.Null(await store.CreateSuccessorAsync(id, original.Fingerprint, 1, decisionId,
                original, "synthetic-operator"));
            Assert.Null(await store.CreateSuccessorAsync(id, original.Fingerprint, 1, decisionId,
                Draft(2, LearningSkill.MyFoodEditor), "synthetic-operator"));
            var successor = await store.CreateSuccessorAsync(id, original.Fingerprint, 1, decisionId,
                Draft(2), "synthetic-operator");
            if (reject) Assert.Null(successor);
            else
            {
                Assert.NotNull(successor);
                Assert.Null(await store.CreateSuccessorAsync(id, original.Fingerprint, 1, decisionId,
                    Draft(3), "synthetic-operator"));
                var old = (await new LearningReviewStore(db).DetailAsync(id, default))!;
                var next = (await new LearningReviewStore(db).DetailAsync(successor.Value, default))!;
                Assert.Equal(successor, old.SuccessorId);
                Assert.Equal((Guid?)id, next.PredecessorId);
                Assert.Equal(LearningLifecycle.ChangesRequested, old.Lifecycle);
                Assert.Equal(LearningLifecycle.Draft, next.Lifecycle);
                Assert.Equal(2, next.Candidate.PromptRevision);
                Assert.Null(next.Evaluation);
                Assert.Null(next.Decision);
                Assert.Equal(2, await db.Audit.CountAsync());
                var link = await db.RevisionLinks.SingleAsync();
                Assert.Equal(decisionId, link.DecisionId);
                db.Entry(link).Property(x => x.Actor).IsModified = true;
                await Assert.ThrowsAsync<InvalidOperationException>(() => db.SaveChangesAsync());
            }
        }
        await using var check = new LearningDraftDb(options);
        Assert.Equal(reject ? 1 : 2, await check.Candidates.CountAsync());
        Assert.Equal(reject ? 0 : 1, await check.RevisionLinks.CountAsync());
        Assert.Single(await check.ReviewDecisions.ToListAsync());
        Assert.Empty(await check.Evaluations.ToListAsync());
    }
}
