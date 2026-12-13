using Ahaarly.Api.Learning;
using Microsoft.Data.Sqlite;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Tests;

public sealed class LearningJobStoreTests
{
    private static readonly LearningJobBudget Budget = new(3, 300, 0.30m, 3000, 100);
    private static readonly LearningJobReservation Attempt = new(100, 0.10m, 1000);
    private static LearningCandidate Draft() => LearningCandidate.Create(LearningSkill.FoodProposal,
        LearningTrigger.MissingInput, new(new DateOnly(2026, 12, 12), 1, 1),
        LearningEvidence.Synthetic(SyntheticFixture.MissingServing));

    private sealed class Clock : TimeProvider
    {
        private DateTimeOffset now = new(2026, 12, 12, 12, 0, 0, TimeSpan.Zero);
        public override DateTimeOffset GetUtcNow() => now;
        public void Advance(int ms) => now = now.AddMilliseconds(ms);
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
        public async Task<LearningJobLease?> Acquire(LearningWorkerMode mode = LearningWorkerMode.Enabled,
            LearningJobBudget? budget = null, LearningJobReservation? reservation = null)
        {
            await using var db = Db();
            return await new LearningJobStore(db).AcquireAsync(Draft(), mode, budget ?? Budget, reservation ?? Attempt);
        }
        public async Task<bool> Finish(LearningJobLease lease, LearningJobOutcome outcome,
            LearningWorkerMode mode = LearningWorkerMode.Enabled)
        {
            await using var db = Db();
            return await new LearningJobStore(db).FinishAsync(lease, outcome, mode, Budget);
        }
        public async Task<LearningJobCheckpoint> Row()
        {
            await using var db = Db();
            return await db.Checkpoints.AsNoTracking().SingleAsync();
        }
        public ValueTask DisposeAsync() => connection.DisposeAsync();
    }

    [Fact]
    public async Task RSI_09_default_off_pause_and_invalid_budget_do_not_enqueue()
    {
        await using var h = new Harness();
        await h.Init();
        Assert.Null(await h.Acquire(default(LearningWorkerMode)));
        Assert.Null(await h.Acquire(LearningWorkerMode.Paused));
        Assert.Null(await h.Acquire(budget: Budget with { MaxAttempts = 0 }));
        Assert.Null(await h.Acquire(reservation: Attempt with { Tokens = -1 }));
        await using var db = h.Db();
        Assert.Empty(await db.Checkpoints.ToListAsync());
    }

    [Fact]
    public async Task RSI_09_10_checkpoint_deduplicates_across_contexts_and_success_is_terminal()
    {
        await using var h = new Harness();
        await h.Init();
        var lease = (await h.Acquire())!.Value;
        Assert.Null(await h.Acquire());
        Assert.True(await h.Finish(lease, LearningJobOutcome.Succeeded));
        Assert.False(await h.Finish(lease, LearningJobOutcome.Succeeded));
        Assert.Null(await h.Acquire());
        var row = await h.Row();
        Assert.Equal(LearningJobState.Completed, row.State);
        Assert.Equal(1, row.Attempts);
        Assert.Equal(7, row.Id.Version);
        Assert.Equal(100, row.ReservedTokens);
    }

    [Fact]
    public async Task RSI_09_expired_lease_waits_for_backoff_and_fences_old_receipts()
    {
        await using var h = new Harness();
        await h.Init();
        var first = (await h.Acquire())!.Value;
        h.Time.Advance(1000);
        Assert.False(await h.Finish(first, LearningJobOutcome.Succeeded));
        Assert.Null(await h.Acquire());
        h.Time.Advance(100);
        var second = (await h.Acquire())!.Value;
        Assert.Equal(first.JobId, second.JobId);
        Assert.NotEqual(first.Fence, second.Fence);
        Assert.False(await h.Finish(first, LearningJobOutcome.Succeeded));
        Assert.True(await h.Finish(second, LearningJobOutcome.Succeeded));
        Assert.Equal(200, (await h.Row()).ReservedTokens);
    }

    [Fact]
    public async Task RSI_09_retry_reserves_cumulative_budget_without_refunding_failure()
    {
        await using var h = new Harness();
        await h.Init();
        var first = (await h.Acquire())!.Value;
        Assert.True(await h.Finish(first, LearningJobOutcome.RetryableFailure));
        Assert.Null(await h.Acquire());
        h.Time.Advance(100);
        Assert.Null(await h.Acquire(budget: Budget with { MaxCost = 0.15m }));
        var row = await h.Row();
        Assert.Equal(LearningJobState.Halted, row.State);
        Assert.Equal(0.10m, row.ReservedCost);
        Assert.Equal(1000, row.ReservedTimeMs);
        Assert.Null(await h.Acquire());
    }

    [Fact]
    public async Task RSI_09_pause_blocks_new_leases_and_kill_fences_existing_lease()
    {
        await using var h = new Harness();
        await h.Init();
        var lease = (await h.Acquire())!.Value;
        Assert.Null(await h.Acquire(LearningWorkerMode.Paused));
        Assert.Null(await h.Acquire(LearningWorkerMode.Killed));
        Assert.False(await h.Finish(lease, LearningJobOutcome.Succeeded));
        Assert.Equal(LearningJobState.Halted, (await h.Row()).State);
        Assert.Null(await h.Acquire());
    }

    [Fact]
    public async Task RSI_10_concurrent_checkpoint_updates_use_version_token()
    {
        await using var h = new Harness();
        await h.Init();
        var lease = (await h.Acquire())!.Value;
        await using var left = h.Db();
        await using var right = h.Db();
        var a = await left.Checkpoints.SingleAsync();
        var b = await right.Checkpoints.SingleAsync();
        a.Halt(h.Time.GetUtcNow());
        Assert.True(b.Finish(lease, LearningJobOutcome.Succeeded, Budget, h.Time.GetUtcNow()));
        await left.SaveChangesAsync();
        await Assert.ThrowsAsync<DbUpdateConcurrencyException>(() => right.SaveChangesAsync());
        Assert.Equal(LearningJobState.Halted, (await h.Row()).State);
    }

    [Fact]
    public async Task RSI_09_16_persistent_pause_blocks_new_jobs_and_success_until_explicit_resume()
    {
        await using var h = new Harness();
        await h.Init();
        var lease = (await h.Acquire())!.Value;
        long version;
        await using (var db = h.Db())
        {
            version = (await db.WorkerControls.AsNoTracking().SingleAsync()).Version;
            Assert.True(await new LearningWorkerControlStore(db).ChangeAsync(LearningWorkerRestriction.Paused, version));
        }
        Assert.Null(await h.Acquire());
        Assert.False(await h.Finish(lease, LearningJobOutcome.Succeeded));
        Assert.True(await h.Finish(lease, LearningJobOutcome.RetryableFailure));
        h.Time.Advance(100);
        Assert.Null(await h.Acquire());
        await using (var db = h.Db())
        {
            var store = new LearningWorkerControlStore(db);
            Assert.False(await store.ChangeAsync(LearningWorkerRestriction.None, version));
            Assert.True(await store.ChangeAsync(LearningWorkerRestriction.None,
                (await db.WorkerControls.AsNoTracking().SingleAsync()).Version));
            Assert.Equal(LearningWorkerMode.Disabled, await store.EffectiveAsync(LearningWorkerMode.Disabled));
        }
        Assert.NotNull(await h.Acquire());
    }

    [Fact]
    public async Task RSI_09_16_persistent_kill_halts_all_jobs_and_cannot_be_resumed()
    {
        await using var h = new Harness();
        await h.Init();
        var first = (await h.Acquire())!.Value;
        await using (var db = h.Db())
        {
            Assert.NotNull(await new LearningJobStore(db).AcquireKeyAsync(new string('a', 64),
                LearningWorkerMode.Enabled, Budget, Attempt));
        }
        await using (var db = h.Db())
        {
            var version = (await db.WorkerControls.AsNoTracking().SingleAsync()).Version;
            Assert.True(await new LearningWorkerControlStore(db).ChangeAsync(LearningWorkerRestriction.Killed, version));
        }
        Assert.False(await h.Finish(first, LearningJobOutcome.Succeeded));
        Assert.Null(await h.Acquire());
        await using (var db = h.Db())
        {
            var store = new LearningWorkerControlStore(db);
            Assert.Equal(LearningWorkerMode.Killed, await store.EffectiveAsync(LearningWorkerMode.Enabled));
            Assert.False(await store.ChangeAsync(LearningWorkerRestriction.None,
                (await db.WorkerControls.AsNoTracking().SingleAsync()).Version));
            Assert.All(await db.Checkpoints.AsNoTracking().ToListAsync(), job =>
            {
                Assert.Equal(LearningJobState.Halted, job.State);
                Assert.Null(job.Fence);
                Assert.Equal(100, job.ReservedTokens);
            });
            Assert.Null(await new LearningJobStore(db).AcquireKeyAsync(new string('b', 64),
                LearningWorkerMode.Enabled, Budget, Attempt));
        }
    }

    [Fact]
    public async Task RSI_09_16_concurrent_pause_fences_a_stale_lease_write()
    {
        await using var h = new Harness();
        await h.Init();
        await using var stale = h.Db();
        var guard = await new LearningWorkerControlStore(stale).FenceAsync(LearningWorkerMode.Enabled, false, default);
        Assert.NotNull(guard);
        stale.Checkpoints.Add(new LearningJobCheckpoint(Draft(), h.Time.GetUtcNow()));
        await using (var fresh = h.Db())
        {
            var version = (await fresh.WorkerControls.AsNoTracking().SingleAsync()).Version;
            Assert.True(await new LearningWorkerControlStore(fresh).ChangeAsync(LearningWorkerRestriction.Paused, version));
        }
        await Assert.ThrowsAsync<DbUpdateConcurrencyException>(() => stale.SaveChangesAsync());
        await using var check = h.Db();
        Assert.Empty(await check.Checkpoints.ToListAsync());
    }

    [Fact]
    public async Task RSI_09_missing_persistent_control_fails_closed()
    {
        await using var h = new Harness();
        await h.Init();
        await using (var db = h.Db()) await db.WorkerControls.ExecuteDeleteAsync();
        Assert.Null(await h.Acquire());
        await using var check = h.Db();
        Assert.Empty(await check.Checkpoints.ToListAsync());
    }

    [Fact]
    public async Task RSI_09_cancelled_acquisition_does_not_reserve_budget()
    {
        await using var h = new Harness();
        await h.Init();
        await using var db = h.Db();
        using var cancellation = new CancellationTokenSource();
        cancellation.Cancel();
        await Assert.ThrowsAnyAsync<OperationCanceledException>(() =>
            new LearningJobStore(db).AcquireAsync(Draft(), LearningWorkerMode.Enabled, Budget, Attempt, cancellation.Token));
        Assert.Empty(await db.Checkpoints.ToListAsync());
    }
}
