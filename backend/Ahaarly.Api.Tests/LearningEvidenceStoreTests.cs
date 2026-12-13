using Ahaarly.Api.Learning;
using Microsoft.Data.Sqlite;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Tests;

public sealed class LearningEvidenceStoreTests
{
    private sealed class Clock : TimeProvider
    {
        public DateTimeOffset Now = new(2026, 12, 13, 12, 0, 0, TimeSpan.Zero);
        public override DateTimeOffset GetUtcNow() => Now;
    }
    private static LearningCandidate Draft() => LearningCandidate.Create(LearningSkill.FoodProposal,
        LearningTrigger.MissingInput, new(new DateOnly(2026, 12, 1), 1, 1), LearningEvidence.Aggregate(30, 5));
    private sealed class Harness : IAsyncDisposable
    {
        private readonly SqliteConnection connection = new("Data Source=:memory:");
        public readonly Clock Time = new();
        public readonly LearningCandidate Candidate = Draft();
        public Guid Id;
        public LearningDraftDb Db() => new(new DbContextOptionsBuilder<LearningDraftDb>().UseSqlite(connection).Options, Time);
        public async Task Init()
        {
            await connection.OpenAsync();
            await using var db = Db();
            await db.Database.EnsureCreatedAsync();
            Id = (await new LearningDraftStore(db).SubmitAsync(Candidate)).CandidateId;
        }
        public async Task<EvidenceAppendStatus> Add(int day, int samples, int failures)
        {
            await using var db = Db();
            return await new LearningEvidenceStore(db).AppendAsync(Id, Candidate.Fingerprint,
                new DateOnly(2026, 12, day), samples, failures);
        }
        public ValueTask DisposeAsync() => connection.DisposeAsync();
    }

    [Fact]
    public async Task RSI_08_disjoint_days_consolidate_without_recounting_legacy_snapshot_or_retries()
    {
        await using var h = new Harness();
        await h.Init();
        Assert.Equal(EvidenceAppendStatus.Added, await h.Add(10, 40, 4));
        Assert.Equal(EvidenceAppendStatus.Duplicate, await h.Add(10, 40, 4));
        Assert.Equal(EvidenceAppendStatus.Added, await h.Add(11, 50, 6));
        await using var db = h.Db();
        Assert.Equal(new LearningEvidenceSummary(2, 90, 10, false),
            await new LearningEvidenceStore(db).SummaryAsync(h.Id, default));
        Assert.Equal(30, (await db.Candidates.SingleAsync()).SampleCount);
        Assert.Equal(2, await db.EvidenceWindows.CountAsync());
        Assert.Equal(3, await db.Audit.CountAsync());
    }

    [Fact]
    public async Task RSI_08_conflicting_day_is_excluded_and_blocks_jobs_until_operator_retires()
    {
        await using var h = new Harness();
        await h.Init();
        Assert.Equal(EvidenceAppendStatus.Added, await h.Add(10, 40, 4));
        Assert.Equal(EvidenceAppendStatus.Added, await h.Add(11, 50, 6));
        Assert.Equal(EvidenceAppendStatus.Conflict, await h.Add(10, 40, 5));
        Assert.Equal(EvidenceAppendStatus.Conflict, await h.Add(10, 60, 9));
        await using var db = h.Db();
        var store = new LearningReviewStore(db);
        var item = await store.DetailAsync(h.Id, default);
        Assert.Equal(LearningLifecycle.EvidenceConflict, item!.Lifecycle);
        Assert.Equal(new LearningEvidenceSummary(1, 50, 6, true), item.Evidence);
        Assert.Equal(3, await db.EvidenceWindows.CountAsync());
        var key = LearningEvaluationRunner.RunKey(h.Candidate, 1, 1);
        Assert.Null(await new LearningJobStore(db).AcquireKeyAsync(key, LearningWorkerMode.Enabled,
            new(3, 100, 1m, 30000, 10), new(0, 0, 1000), requiredDraftId: h.Id));
        Assert.True(await store.RecordAsync(h.Id, h.Candidate.Fingerprint, 1, null, "synthetic-operator",
            LearningReviewAction.Reject, LearningReviewReason.ConflictingEvidence, default));
        Assert.Equal(LearningLifecycle.Retired, (await store.DetailAsync(h.Id, default))!.Lifecycle);
        Assert.Equal(EvidenceAppendStatus.Closed, await h.Add(12, 20, 2));
    }

    [Fact]
    public async Task RSI_08_invalid_window_stale_version_and_cancelled_input_fail_closed()
    {
        await using var h = new Harness();
        await h.Init();
        Assert.Equal(EvidenceAppendStatus.Invalid, await h.Add(13, 40, 4));
        Assert.Equal(EvidenceAppendStatus.Invalid, await h.Add(10, 19, 4));
        await using var db = h.Db();
        var store = new LearningEvidenceStore(db);
        Assert.Equal(EvidenceAppendStatus.Invalid, await store.AppendAsync(h.Id, "wrong", new(2026, 12, 10), 40, 4));
        Assert.Equal(EvidenceAppendStatus.Invalid, await store.AppendAsync(h.Id, h.Candidate.Fingerprint, new(2026, 8, 1), 40, 4));
        using var cancel = new CancellationTokenSource();
        cancel.Cancel();
        await Assert.ThrowsAnyAsync<OperationCanceledException>(() => store.AppendAsync(h.Id, h.Candidate.Fingerprint,
            new(2026, 12, 10), 40, 4, cancel.Token));
        Assert.Empty(await db.EvidenceWindows.ToListAsync());
        Assert.True(await new LearningReviewStore(db).RecordAsync(h.Id, h.Candidate.Fingerprint, 1, null,
            "synthetic-operator", LearningReviewAction.Reject, LearningReviewReason.StaleVersion, default));
        Assert.Equal(LearningLifecycle.Retired, (await new LearningReviewStore(db).DetailAsync(h.Id, default))!.Lifecycle);
    }

    [Fact]
    public async Task RSI_10_retention_protects_recent_evidence_then_purges_old_unreviewed_candidate_atomically()
    {
        await using var h = new Harness();
        await h.Init();
        h.Time.Now = h.Time.Now.AddDays(80);
        await using (var db = h.Db())
        {
            var day = DateOnly.FromDateTime(h.Time.Now.UtcDateTime).AddDays(-1);
            Assert.Equal(EvidenceAppendStatus.Added, await new LearningEvidenceStore(db).AppendAsync(
                h.Id, h.Candidate.Fingerprint, day, 40, 4));
            var version = (await db.WorkerControls.AsNoTracking().SingleAsync()).Version;
            Assert.True(await new LearningWorkerControlStore(db).ChangeAsync(LearningWorkerRestriction.Paused, version));
        }
        h.Time.Now = h.Time.Now.AddDays(20);
        await using (var db = h.Db())
            Assert.Equal(0, (await new LearningRetentionStore(db).PurgeAsync(new(90, 100))).CandidatesDeleted);
        h.Time.Now = h.Time.Now.AddDays(80);
        await using (var db = h.Db())
            Assert.Equal(1, (await new LearningRetentionStore(db).PurgeAsync(new(90, 100))).CandidatesDeleted);
        await using var check = h.Db();
        Assert.Empty(await check.EvidenceWindows.ToListAsync());
        Assert.Empty(await check.Candidates.ToListAsync());
        Assert.Equal(3, await check.Audit.CountAsync());
    }
}
