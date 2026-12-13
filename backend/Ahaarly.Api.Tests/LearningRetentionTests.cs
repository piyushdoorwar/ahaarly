using Ahaarly.Api.Learning;
using Microsoft.Data.Sqlite;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Tests;

public sealed class LearningRetentionTests
{
    private static readonly LearningJobBudget Budget = new(3, 300, 0.30m, 3000, 100);
    private sealed class Clock : TimeProvider
    {
        public DateTimeOffset Now = new(2026, 8, 1, 12, 0, 0, TimeSpan.Zero);
        public override DateTimeOffset GetUtcNow() => Now;
    }
    private sealed class Harness : IAsyncDisposable
    {
        private readonly SqliteConnection connection = new("Data Source=:memory:");
        public readonly Clock Time = new();
        public LearningDraftDb Db() => new(new DbContextOptionsBuilder<LearningDraftDb>()
            .UseSqlite(connection).Options, Time);
        public async Task Init()
        {
            await connection.OpenAsync();
            await using var db = Db();
            await db.Database.EnsureCreatedAsync();
        }
        public async Task<(Guid Id, LearningCandidate Candidate)> Draft(int revision)
        {
            var candidate = LearningCandidate.Create(LearningSkill.FoodProposal, LearningTrigger.MissingInput,
                new(new DateOnly(2026, 8, 1), revision, 1), LearningEvidence.Synthetic(SyntheticFixture.MissingServing));
            await using var db = Db();
            var receipt = await new LearningDraftStore(db).SubmitAsync(candidate);
            return (receipt.CandidateId, candidate);
        }
        public async Task<Guid> Evidence((Guid Id, LearningCandidate Candidate) draft)
        {
            await using var db = Db();
            var key = LearningEvaluationRunner.RunKey(draft.Candidate, 1, 1);
            var evidence = new EvaluationEvidence(draft.Candidate.Fingerprint, draft.Candidate.BaseVersion,
                1, 1, db.Now(), [], 0, 1);
            var row = new LearningEvaluationRow(draft.Id, key, 1, evidence,
                new(EvaluationBlock.MissingCoverage, 0, 0), new(1, 1, 2, 1, 1m, 1000, TimeSpan.FromDays(1)));
            db.Evaluations.Add(row);
            await db.SaveChangesAsync();
            return row.Id;
        }
        public async Task Restrict(LearningWorkerRestriction restriction)
        {
            await using var db = Db();
            var version = (await db.WorkerControls.AsNoTracking().SingleAsync()).Version;
            Assert.True(await new LearningWorkerControlStore(db).ChangeAsync(restriction, version));
        }
        public async Task<LearningRetentionResult> Purge(LearningRetentionPolicy? policy = null,
            CancellationToken ct = default)
        {
            await using var db = Db();
            return await new LearningRetentionStore(db).PurgeAsync(policy ?? LearningRetentionPolicy.Default, ct);
        }
        public ValueTask DisposeAsync() => connection.DisposeAsync();
    }

    [Fact]
    public async Task RSI_10_purge_preserves_recent_reviewed_and_freshly_evaluated_drafts_and_all_audit()
    {
        await using var h = new Harness();
        await h.Init();
        var expired = await h.Draft(1);
        var reviewed = await h.Draft(2);
        var recentEvidence = await h.Draft(3);
        var boundary = await h.Draft(4);
        await h.Evidence(expired);
        var reviewedEvaluation = await h.Evidence(reviewed);
        await using (var db = h.Db())
        {
            Assert.True(await new LearningReviewStore(db).RecordAsync(reviewed.Id, reviewed.Candidate.Fingerprint,
                1, reviewedEvaluation, "synthetic-operator", LearningReviewAction.Reject,
                LearningReviewReason.InsufficientEvidence, default));
            var store = new LearningJobStore(db);
            var lease = (await store.AcquireAsync(expired.Candidate, LearningWorkerMode.Enabled,
                Budget, new(100, 0.10m, 1000)))!.Value;
            // Use a different context below for the completion.
            await using var completion = h.Db();
            Assert.True(await new LearningJobStore(completion).FinishAsync(lease, LearningJobOutcome.Succeeded,
                LearningWorkerMode.Enabled, Budget));
        }
        h.Time.Now = h.Time.Now.AddDays(1);
        // New draft exactly at the cutoff is not expired.
        var exact = await h.Draft(5);
        h.Time.Now = h.Time.Now.AddDays(90);
        var recent = await h.Draft(6);
        await h.Evidence(recentEvidence);
        await h.Restrict(LearningWorkerRestriction.Paused);
        var result = await h.Purge();
        Assert.Equal(new LearningRetentionResult(LearningRetentionStatus.Completed, 2, 1), result);
        Assert.Equal(new LearningRetentionResult(LearningRetentionStatus.Completed), await h.Purge());
        await using var check = h.Db();
        var remaining = await check.Candidates.AsNoTracking().Select(x => x.Id).ToArrayAsync();
        Assert.Equal(4, remaining.Length);
        Assert.Contains(reviewed.Id, remaining);
        Assert.Contains(recentEvidence.Id, remaining);
        Assert.Contains(exact.Id, remaining);
        Assert.Contains(recent.Id, remaining);
        Assert.DoesNotContain(expired.Id, remaining);
        Assert.DoesNotContain(boundary.Id, remaining);
        Assert.Equal(2, await check.Evaluations.CountAsync());
        Assert.Single(await check.ReviewDecisions.ToListAsync());
        Assert.Equal(6, await check.Audit.CountAsync(x => x.Action == "draft_created"));
        Assert.Equal(2, await check.Audit.CountAsync(x => x.Action == "draft_expired"));
        Assert.Equal(100, (await check.Checkpoints.SingleAsync()).ReservedTokens);
    }

    [Fact]
    public async Task RSI_10_retention_requires_quiescence_and_respects_configured_cutoff_and_batch()
    {
        await using var h = new Harness();
        await h.Init();
        var first = await h.Draft(1);
        await h.Draft(2);
        h.Time.Now = h.Time.Now.AddDays(31);
        Assert.Equal(LearningRetentionStatus.WorkerNotQuiescent, (await h.Purge(new(30, 1))).Status);
        await using (var db = h.Db())
        {
            Assert.NotNull(await new LearningJobStore(db).AcquireAsync(first.Candidate, LearningWorkerMode.Enabled,
                Budget, new(100, 0.10m, 1000)));
        }
        await h.Restrict(LearningWorkerRestriction.Paused);
        Assert.Equal(LearningRetentionStatus.WorkerNotQuiescent, (await h.Purge(new(30, 1))).Status);
        await h.Restrict(LearningWorkerRestriction.Killed);
        Assert.Equal(0, (await h.Purge(new(90, 1))).CandidatesDeleted);
        Assert.Equal(1, (await h.Purge(new(30, 1))).CandidatesDeleted);
        Assert.Equal(1, (await h.Purge(new(30, 1))).CandidatesDeleted);
        Assert.Equal(0, (await h.Purge(new(30, 1))).CandidatesDeleted);
        await using var check = h.Db();
        Assert.Empty(await check.Candidates.ToListAsync());
        Assert.Equal(LearningJobState.Halted, (await check.Checkpoints.SingleAsync()).State);
    }

    [Fact]
    public async Task RSI_10_expired_draft_identity_cannot_acquire_after_resume_or_recreation()
    {
        await using var h = new Harness();
        await h.Init();
        var draft = await h.Draft(1);
        h.Time.Now = h.Time.Now.AddDays(100);
        await h.Restrict(LearningWorkerRestriction.Paused);
        Assert.Equal(1, (await h.Purge()).CandidatesDeleted);
        await h.Restrict(LearningWorkerRestriction.None);
        var replacement = await h.Draft(1);
        Assert.NotEqual(draft.Id, replacement.Id);
        Assert.Equal(draft.Candidate.Fingerprint, replacement.Candidate.Fingerprint);
        var key = LearningEvaluationRunner.RunKey(draft.Candidate, 1, 1);
        await using (var db = h.Db())
        {
            Assert.Null(await new LearningJobStore(db).AcquireKeyAsync(key, LearningWorkerMode.Enabled,
                Budget, new(100, 0.10m, 1000), requiredDraftId: draft.Id));
            Assert.Empty(await db.Checkpoints.ToListAsync());
        }
        await using (var db = h.Db())
            Assert.NotNull(await new LearningJobStore(db).AcquireKeyAsync(key, LearningWorkerMode.Enabled,
                Budget, new(100, 0.10m, 1000), requiredDraftId: replacement.Id));
    }

    [Fact]
    public async Task RSI_10_retention_invalid_policy_and_cancellation_do_not_delete()
    {
        await using var h = new Harness();
        await h.Init();
        await h.Draft(1);
        h.Time.Now = h.Time.Now.AddDays(100);
        await h.Restrict(LearningWorkerRestriction.Paused);
        Assert.Equal(LearningRetentionStatus.InvalidPolicy, (await h.Purge(new(0, 1))).Status);
        Assert.Equal(LearningRetentionStatus.InvalidPolicy, (await h.Purge(new(30, 101))).Status);
        using var cancelled = new CancellationTokenSource();
        cancelled.Cancel();
        await Assert.ThrowsAnyAsync<OperationCanceledException>(() => h.Purge(ct: cancelled.Token));
        await using var check = h.Db();
        Assert.Single(await check.Candidates.ToListAsync());
        Assert.Single(await check.Audit.ToListAsync());
    }

    [Fact]
    public async Task RSI_10_retention_rolls_back_evidence_and_audit_on_delete_failure()
    {
        await using var h = new Harness();
        await h.Init();
        var draft = await h.Draft(1);
        await h.Evidence(draft);
        h.Time.Now = h.Time.Now.AddDays(100);
        await h.Restrict(LearningWorkerRestriction.Paused);
        await using (var db = h.Db())
            await db.Database.ExecuteSqlRawAsync(
                "CREATE TRIGGER reject_purge BEFORE DELETE ON candidates BEGIN SELECT RAISE(ABORT, 'synthetic failure'); END;");
        await Assert.ThrowsAnyAsync<System.Data.Common.DbException>(() => h.Purge());
        await using var check = h.Db();
        Assert.Single(await check.Candidates.ToListAsync());
        Assert.Single(await check.Evaluations.ToListAsync());
        Assert.Equal("draft_created", (await check.Audit.SingleAsync()).Action);
    }
}
