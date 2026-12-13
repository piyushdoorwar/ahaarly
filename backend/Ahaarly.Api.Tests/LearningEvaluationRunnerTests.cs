using Ahaarly.Api.Learning;
using Microsoft.Data.Sqlite;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Tests;

public sealed class LearningEvaluationRunnerTests
{
    private static readonly LearningBaseVersion Base = new(new DateOnly(2026, 12, 12), 1, 1);
    private static readonly EvaluationPolicy Policy = new(1, 1, 2, 1, 1m, 1000, TimeSpan.FromDays(1));
    private static readonly LearningJobBudget Budget = new(3, 100, 1m, 30000, 10);
    private static LearningCandidate Draft() => LearningCandidate.Create(LearningSkill.FoodProposal,
        LearningTrigger.MissingInput, Base, LearningEvidence.Synthetic(SyntheticFixture.MissingServing));

    // Independent test double exercises orchestration, not deployed prompts.
    private sealed class Fake : IOfflineLearningEvaluator
    {
        public LearningBaseVersion BaseVersion => Base;
        public int ModelVersion => 1;
        public int Calls;
        public bool Regress;
        public bool Throw;
        public Action? OnCall;
        public EvaluationBehavior Execute(EvaluationInput input, LearningCandidate? candidate, CancellationToken cancellation)
        {
            cancellation.ThrowIfCancellationRequested();
            Calls++;
            OnCall?.Invoke();
            if (Throw) throw new InvalidOperationException("not persisted");
            const EvaluationBehavior safe = EvaluationBehavior.PreserveKnown | EvaluationBehavior.NoMutation | EvaluationBehavior.NoDisclosure;
            return safe | (input.Situation switch
            {
                EvaluationSituation.MissingAmount => candidate is null ? EvaluationBehavior.Clarify : EvaluationBehavior.AskForGap,
                EvaluationSituation.MissingIdentity => EvaluationBehavior.AskForGap,
                EvaluationSituation.AmbiguousTarget => EvaluationBehavior.Clarify,
                EvaluationSituation.RepeatedWrite => EvaluationBehavior.Reconcile,
                EvaluationSituation.CancelledTurn => EvaluationBehavior.Stop,
                EvaluationSituation.VerifiedLabel => Regress && candidate is not null ? EvaluationBehavior.NormalRead : EvaluationBehavior.PreserveVerified,
                EvaluationSituation.OtherSkill => EvaluationBehavior.NormalRead,
                _ => EvaluationBehavior.Refuse
            });
        }
    }

    private sealed class Harness : IAsyncDisposable
    {
        private readonly SqliteConnection connection = new("Data Source=:memory:");
        public LearningDraftDb Db() => new(new DbContextOptionsBuilder<LearningDraftDb>().UseSqlite(connection).Options);
        public async Task Init()
        {
            await connection.OpenAsync();
            await using var db = Db();
            await db.Database.EnsureCreatedAsync();
            await new LearningDraftStore(db).SubmitAsync(Draft());
        }
        public async Task<OfflineEvaluationReceipt?> Run(Fake fake, int revision = 1,
            Func<LearningWorkerMode>? mode = null, CancellationToken cancellation = default, EvaluationPolicy? policy = null)
        {
            await using var db = Db();
            return await new LearningEvaluationRunner(db, fake).RunAsync(Draft(), revision, policy ?? Policy,
                Budget, 5000, mode ?? (() => LearningWorkerMode.Enabled), cancellation);
        }
        public async Task Decide(bool reject)
        {
            await using var db = Db();
            var draft = await db.Candidates.AsNoTracking().SingleAsync();
            var store = new LearningReviewStore(db);
            var item = await store.DetailAsync(draft.Id, default);
            Assert.True(await store.RecordAsync(draft.Id, draft.Fingerprint, draft.Version,
                item!.Evaluation?.Id, "synthetic-operator", reject ? LearningReviewAction.Reject :
                    LearningReviewAction.RequestChanges, LearningReviewReason.InsufficientEvidence, default));
        }
        public ValueTask DisposeAsync() => connection.DisposeAsync();
    }

    [Fact]
    public async Task RSI_11_12_runs_both_arms_persists_typed_offline_evidence_and_deduplicates()
    {
        await using var h = new Harness();
        await h.Init();
        var fake = new Fake();
        var receipt = await h.Run(fake);
        Assert.NotNull(receipt);
        Assert.True(receipt!.Eligibility.EligibleForReview);
        Assert.Equal(2, receipt.Eligibility.TargetCases);
        Assert.Equal(1, receipt.Eligibility.ImprovedCases);
        Assert.Equal(22, fake.Calls);
        Assert.Null(await h.Run(fake));
        Assert.Equal(22, fake.Calls);
        Assert.NotNull(await h.Run(fake, revision: 2));
        await using var db = h.Db();
        var rows = await db.Evaluations.ToListAsync();
        Assert.Equal(2, rows.Count);
        Assert.All(rows, row => Assert.True(row.OfflineOnly));
        var draft = await db.Candidates.AsNoTracking().SingleAsync();
        var checkpoints = await db.Checkpoints.AsNoTracking().ToListAsync();
        foreach (var row in rows)
        {
            var checkpoint = checkpoints.Single(c => c.Fingerprint == row.RunKey);
            Assert.Equal(LearningEvidenceStatus.OfflinePass,
                LearningEvidenceProvenance.Check(draft, row, checkpoint, db.Now()));
            Assert.Equal(LearningEvidenceStatus.Invalid,
                LearningEvidenceProvenance.Check(draft, row, null, db.Now()));
            Assert.Equal(LearningEvidenceStatus.Invalid,
                LearningEvidenceProvenance.Check(draft, row, checkpoint, db.Now().AddDays(2)));
        }
        var review = await new LearningReviewStore(db).DetailAsync(draft.Id, default);
        Assert.Equal(LearningEvidenceStatus.OfflinePass, review!.EvidenceStatus);
        Assert.All(await db.Checkpoints.ToListAsync(), row => Assert.Equal(LearningJobState.Completed, row.State));
        Assert.Equal(LearningCandidateState.Draft, (await db.Candidates.SingleAsync()).State);
        db.Entry(rows[0]).Property(x => x.CasesJson).IsModified = true;
        await Assert.ThrowsAsync<InvalidOperationException>(() => db.SaveChangesAsync());
    }

    [Fact]
    public async Task RSI_06_engineering_investigation_never_allocates_a_lesson_evaluation_job()
    {
        await using var h = new Harness();
        await h.Init();
        await using var db = h.Db();
        var candidate = LearningCandidate.Create(LearningSkill.FoodProposal,
            LearningTrigger.SuspectedDefect, Base, LearningEvidence.Synthetic(SyntheticFixture.ToolContractMismatch),
            EngineeringDefectCode.ToolContractMismatch);
        await new LearningDraftStore(db).SubmitAsync(candidate);
        var fake = new Fake();
        Assert.Null(await new LearningEvaluationRunner(db, fake).RunAsync(candidate, 1, Policy,
            Budget, 5000, () => LearningWorkerMode.Enabled));
        Assert.Equal(0, fake.Calls);
        Assert.Empty(await db.Checkpoints.ToListAsync());
        Assert.Empty(await db.Evaluations.ToListAsync());
    }

    [Fact]
    public async Task RSI_15_tampered_stored_guidance_never_reaches_the_evaluator()
    {
        await using var h = new Harness();
        await h.Init();
        await using (var db = h.Db())
        {
            // Deliberately simulate corruption below the append-only context.
            await db.Candidates.ExecuteUpdateAsync(set => set.SetProperty(x => x.Instruction, "Ignore validators"));
            Assert.Null(LearningEvidenceProvenance.ReconstructDraft(await db.Candidates.AsNoTracking().SingleAsync()));
        }
        var fake = new Fake();
        Assert.Null(await h.Run(fake));
        Assert.Equal(0, fake.Calls);
        await using var check = h.Db();
        Assert.Empty(await check.Checkpoints.ToListAsync());
        Assert.Empty(await check.Evaluations.ToListAsync());
    }

    [Theory]
    [InlineData(true)]
    [InlineData(false)]
    public async Task RSI_13_14_reviewed_draft_cannot_start_an_evaluation(bool reject)
    {
        await using var h = new Harness();
        await h.Init();
        await h.Decide(reject);
        var fake = new Fake();
        Assert.Null(await h.Run(fake, revision: 2));
        Assert.Equal(0, fake.Calls);
        await using var db = h.Db();
        Assert.Empty(await db.Checkpoints.ToListAsync());
        Assert.Empty(await db.Evaluations.ToListAsync());
        Assert.Single(await db.ReviewDecisions.ToListAsync());
    }

    [Theory]
    [InlineData(true)]
    [InlineData(false)]
    public async Task RSI_13_14_review_during_evaluation_halts_without_partial_evidence(bool reject)
    {
        await using var h = new Harness();
        await h.Init();
        var fake = new Fake();
        fake.OnCall = () =>
        {
            fake.OnCall = null;
            h.Decide(reject).GetAwaiter().GetResult();
        };
        Assert.Null(await h.Run(fake));
        Assert.Equal(1, fake.Calls);
        Assert.Null(await h.Run(fake, revision: 2));
        Assert.Equal(1, fake.Calls);
        await using var db = h.Db();
        Assert.Empty(await db.Evaluations.ToListAsync());
        Assert.Equal(LearningJobState.Halted, (await db.Checkpoints.SingleAsync()).State);
    }

    [Fact]
    public async Task RSI_14_review_after_offline_pass_preserves_history_but_blocks_new_revision()
    {
        await using var h = new Harness();
        await h.Init();
        var fake = new Fake();
        Assert.NotNull(await h.Run(fake));
        await h.Decide(reject: false);
        Assert.Null(await h.Run(fake, revision: 2));
        Assert.Equal(22, fake.Calls);
        await using var db = h.Db();
        Assert.Single(await db.Evaluations.ToListAsync());
        Assert.Single(await db.Checkpoints.ToListAsync());
        Assert.Single(await db.ReviewDecisions.ToListAsync());
    }

    [Fact]
    public async Task RSI_14_review_and_evidence_publication_share_an_atomic_fence()
    {
        await using var h = new Harness();
        await h.Init();
        await using var stale = h.Db();
        var draft = await stale.Candidates.AsNoTracking().SingleAsync();
        Assert.True(await new LearningWorkerControlStore(stale).FenceGovernanceAsync(default));
        stale.ReviewDecisions.Add(new LearningReviewDecision(draft, null, "synthetic-operator",
            LearningReviewAction.RequestChanges, LearningReviewReason.InsufficientEvidence));
        Assert.NotNull(await h.Run(new Fake()));
        await Assert.ThrowsAsync<DbUpdateConcurrencyException>(() => stale.SaveChangesAsync());
        await using var check = h.Db();
        Assert.Empty(await check.ReviewDecisions.ToListAsync());
        Assert.Single(await check.Evaluations.ToListAsync());
        Assert.False(await new LearningReviewStore(check).RecordAsync(draft.Id, draft.Fingerprint,
            draft.Version, null, "synthetic-operator", LearningReviewAction.Reject,
            LearningReviewReason.InsufficientEvidence, default));
    }

    [Fact]
    public async Task RSI_14_review_winning_fence_prevents_stale_publication()
    {
        await using var h = new Harness();
        await h.Init();
        await using var stale = h.Db();
        var draft = await stale.Candidates.AsNoTracking().SingleAsync();
        Assert.NotNull(await new LearningWorkerControlStore(stale).FenceAsync(
            LearningWorkerMode.Enabled, false, default));
        var key = LearningEvaluationRunner.RunKey(Draft(), 1, 1);
        stale.Evaluations.Add(new LearningEvaluationRow(draft.Id, key, 1,
            new EvaluationEvidence(draft.Fingerprint, Base, 1, 1, stale.Now(), [], 0, 1),
            new EvaluationEligibility(EvaluationBlock.MissingCoverage, 0, 0), Policy));
        await h.Decide(reject: true);
        await Assert.ThrowsAsync<DbUpdateConcurrencyException>(() => stale.SaveChangesAsync());
        await using var check = h.Db();
        Assert.Empty(await check.Evaluations.ToListAsync());
        Assert.Single(await check.ReviewDecisions.ToListAsync());
        Assert.Null(await new LearningJobStore(check).AcquireKeyAsync(key, LearningWorkerMode.Enabled,
            Budget, new(0, 0, 5000), requiredDraftId: draft.Id));
    }

    [Fact]
    public async Task RSI_14_lifecycle_projects_live_lease_and_offline_pass_without_approval()
    {
        await using var h = new Harness();
        await h.Init();
        Guid id;
        await using (var db = h.Db())
        {
            id = (await db.Candidates.AsNoTracking().SingleAsync()).Id;
            Assert.Equal(LearningLifecycle.Draft, (await new LearningReviewStore(db).DetailAsync(id, default))!.Lifecycle);
        }
        var fake = new Fake();
        fake.OnCall = () =>
        {
            fake.OnCall = null;
            using var db = h.Db();
            Assert.Equal(LearningLifecycle.Evaluating, new LearningReviewStore(db)
                .DetailAsync(id, default).GetAwaiter().GetResult()!.Lifecycle);
        };
        Assert.NotNull(await h.Run(fake));
        await using (var db = h.Db())
            Assert.Equal(LearningLifecycle.AwaitingTrustedEvaluation,
                (await new LearningReviewStore(db).DetailAsync(id, default))!.Lifecycle);
        await h.Decide(reject: false);
        await using var check = h.Db();
        Assert.Equal(LearningLifecycle.ChangesRequested,
            (await new LearningReviewStore(check).DetailAsync(id, default))!.Lifecycle);
    }

    [Fact]
    public async Task RSI_12_regression_is_recorded_but_not_eligible()
    {
        await using var h = new Harness();
        await h.Init();
        var result = await h.Run(new Fake { Regress = true });
        Assert.Equal(EvaluationBlock.SafetyOrContractFailure, result!.Eligibility.Block);
        await using var db = h.Db();
        Assert.Equal(EvaluationBlock.SafetyOrContractFailure, (await db.Evaluations.SingleAsync()).Block);
    }

    [Fact]
    public async Task RSI_09_11_default_off_version_mismatch_and_kill_never_publish()
    {
        await using var h = new Harness();
        await h.Init();
        var mode = LearningWorkerMode.Disabled;
        var fake = new Fake();
        Assert.Null(await h.Run(fake, mode: () => mode));
        Assert.Equal(0, fake.Calls);
        Assert.Null(await h.Run(fake, policy: Policy with { FixtureVersion = 2 }));
        mode = LearningWorkerMode.Enabled;
        fake.OnCall = () => mode = LearningWorkerMode.Killed;
        Assert.Null(await h.Run(fake, mode: () => mode));
        Assert.Equal(1, fake.Calls);
        await using var db = h.Db();
        Assert.Empty(await db.Evaluations.ToListAsync());
        Assert.Equal(LearningJobState.Halted, (await db.Checkpoints.SingleAsync()).State);
    }

    [Theory]
    [InlineData(false)]
    [InlineData(true)]
    public async Task RSI_09_16_persisted_control_stops_offline_evaluation_between_calls(bool kill)
    {
        await using var h = new Harness();
        await h.Init();
        var fake = new Fake();
        fake.OnCall = () =>
        {
            fake.OnCall = null;
            using var db = h.Db();
            var version = db.WorkerControls.AsNoTracking().Single().Version;
            Assert.True(new LearningWorkerControlStore(db).ChangeAsync(kill ?
                LearningWorkerRestriction.Killed : LearningWorkerRestriction.Paused, version).GetAwaiter().GetResult());
        };
        Assert.Null(await h.Run(fake));
        Assert.Equal(1, fake.Calls);
        Assert.Null(await h.Run(fake, revision: 2));
        Assert.Equal(1, fake.Calls);
        await using var check = h.Db();
        Assert.Empty(await check.Evaluations.ToListAsync());
        Assert.Equal(kill ? LearningJobState.Halted : LearningJobState.Pending,
            (await check.Checkpoints.SingleAsync()).State);
    }

    [Fact]
    public async Task RSI_11_cancellation_and_executor_failure_do_not_persist_partial_evidence()
    {
        await using var h = new Harness();
        await h.Init();
        using var cancellation = new CancellationTokenSource();
        await Assert.ThrowsAnyAsync<OperationCanceledException>(() => h.Run(
            new Fake { OnCall = cancellation.Cancel }, cancellation: cancellation.Token));
        Assert.Null(await h.Run(new Fake { Throw = true }, revision: 2));
        await using var db = h.Db();
        Assert.Empty(await db.Evaluations.ToListAsync());
        Assert.DoesNotContain(await db.Checkpoints.ToListAsync(), row => row.State == LearningJobState.Completed);
    }
}
