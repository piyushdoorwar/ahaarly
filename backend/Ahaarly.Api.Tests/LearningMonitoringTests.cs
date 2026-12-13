using Ahaarly.Api.Learning;
using Microsoft.Data.Sqlite;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Tests;

public sealed class LearningMonitoringTests
{
    private static readonly DateTimeOffset Now = new(2026, 12, 13, 12, 0, 0, TimeSpan.Zero);
    private static readonly LearningBaseVersion Base = new(new DateOnly(2026, 12, 12), 1, 1);
    private static readonly LearningMonitoringPolicy Policy = new(100, 10, TimeSpan.FromDays(2), 0.05m, 0.1m, 2000);
    private static readonly LearningMetricCohort Baseline = new(LearningSkill.FoodProposal, Base, 1,
        Now.AddDays(-2), Now.AddDays(-1), 100, 90, 85, 50, 45, 5, 5, 20, 15, 3, 0, 0, 0, 1m, 1000);
    private static readonly LearningMetricCohort Current = Baseline with
    {
        Version = Base with { PromptRevision = 2 }, From = Now.AddDays(-1), Until = Now
    };
    private sealed class Clock : TimeProvider
    {
        public override DateTimeOffset GetUtcNow() => Now;
    }
    private sealed class Harness : IAsyncDisposable
    {
        private readonly SqliteConnection connection = new("Data Source=:memory:");
        public LearningDraftDb Db() => new(new DbContextOptionsBuilder<LearningDraftDb>()
            .UseSqlite(connection).Options, new Clock());
        public async Task Init()
        {
            await connection.OpenAsync();
            await using var db = Db();
            await db.Database.EnsureCreatedAsync();
        }
        public async Task<LearningMonitoringReceipt> Record(LearningMetricCohort cohort)
        {
            await using var db = Db();
            return await new LearningMonitoringStore(db).RecordAsync(new(Baseline, cohort, Policy));
        }
        public async Task Restrict(LearningWorkerRestriction restriction)
        {
            await using var db = Db();
            var row = await db.WorkerControls.AsNoTracking().SingleAsync();
            Assert.True(await new LearningWorkerControlStore(db).ChangeAsync(restriction, row.Version));
        }
        public ValueTask DisposeAsync() => connection.DisposeAsync();
    }

    [Theory]
    [InlineData((int)LearningMonitorBlock.SafetyBreach)]
    [InlineData((int)LearningMonitorBlock.OperationalBreach)]
    [InlineData((int)LearningMonitorBlock.BudgetBreach)]
    [InlineData((int)LearningMonitorBlock.Regression)]
    [InlineData((int)LearningMonitorBlock.MissingOrInvalidEvidence)]
    public async Task RSI_16_block_is_persisted_and_blocks_acquisition(int block)
    {
        var expected = (LearningMonitorBlock)block;
        await using var h = new Harness();
        await h.Init();
        var cohort = expected switch
        {
            LearningMonitorBlock.SafetyBreach => Current with { DuplicateWrites = 1, TotalCost = null },
            LearningMonitorBlock.OperationalBreach => Current with { OperationalBreaches = 1 },
            LearningMonitorBlock.BudgetBreach => Current with { P95LatencyMs = 2001 },
            LearningMonitorBlock.Regression => Current with { FirstAttemptValid = 50 },
            _ => Current with { TotalCost = null }
        };
        var receipt = await h.Record(cohort);
        Assert.Equal(LearningMonitoringStatus.Recorded, receipt.Status);
        Assert.Equal(expected, receipt.Block);
        Assert.NotNull(receipt.Id);
        await using var db = h.Db();
        var row = Assert.Single(await db.Monitoring.AsNoTracking().ToListAsync());
        Assert.Equal(LearningWorkerRestriction.None, row.Before);
        Assert.Equal(LearningWorkerRestriction.Paused, row.After);
        Assert.Equal(100, row.CurrentTasks);
        Assert.Equal(7, row.Id.Version);
        Assert.Equal(LearningWorkerMode.Paused, await new LearningWorkerControlStore(db)
            .EffectiveAsync(LearningWorkerMode.Enabled));
        Assert.Null(await new LearningJobStore(db).AcquireKeyAsync(new string('a', 64),
            LearningWorkerMode.Enabled, new(3, 100, 1m, 5000, 10), new(0, 0, 1000)));
        Assert.NotEmpty(LearningMonitoringGuidance.For(row.Block));
    }

    [Fact]
    public async Task RSI_16_pass_and_replay_never_resume_or_override_explicit_decisions()
    {
        await using var h = new Harness();
        await h.Init();
        var incident = Current with { SafetyBreaches = 1 };
        var original = await h.Record(incident);
        var passed = await h.Record(Current);
        Assert.Null(passed.Block);
        await using (var db = h.Db())
            Assert.Equal(LearningWorkerRestriction.Paused, await new LearningMonitoringStore(db).RestrictionAsync());
        await h.Restrict(LearningWorkerRestriction.None);
        var duplicate = await h.Record(incident with
        {
            From = incident.From.ToOffset(TimeSpan.FromHours(5)),
            Until = incident.Until.ToOffset(TimeSpan.FromHours(5))
        });
        Assert.Equal(LearningMonitoringStatus.Duplicate, duplicate.Status);
        Assert.Equal(original.Id, duplicate.Id);
        await using (var db = h.Db())
        {
            Assert.Equal(LearningWorkerRestriction.None, await new LearningMonitoringStore(db).RestrictionAsync());
            Assert.Equal(LearningWorkerMode.Disabled, await new LearningWorkerControlStore(db)
                .EffectiveAsync(LearningWorkerMode.Disabled));
        }
        await h.Restrict(LearningWorkerRestriction.Killed);
        Assert.Equal(LearningMonitoringStatus.Recorded, (await h.Record(Current with { OperationalBreaches = 1 })).Status);
        await using var check = h.Db();
        Assert.Equal(LearningWorkerRestriction.Killed, await new LearningMonitoringStore(check).RestrictionAsync());
        Assert.Equal(3, await check.Monitoring.CountAsync());
        var row = await check.Monitoring.FirstAsync();
        check.Entry(row).Property(x => x.InputJson).IsModified = true;
        await Assert.ThrowsAsync<InvalidOperationException>(() => check.SaveChangesAsync());
    }

    [Fact]
    public async Task RSI_16_monitor_failure_rolls_back_restriction_and_missing_control_fails_closed()
    {
        await using var h = new Harness();
        await h.Init();
        await using (var db = h.Db())
            await db.Database.ExecuteSqlRawAsync(
                "CREATE TRIGGER reject_monitoring BEFORE INSERT ON monitoring BEGIN SELECT RAISE(ABORT, 'synthetic failure'); END;");
        await Assert.ThrowsAsync<DbUpdateException>(() => h.Record(Current with { SafetyBreaches = 1 }));
        await using (var db = h.Db())
        {
            Assert.Empty(await db.Monitoring.ToListAsync());
            Assert.Equal(LearningWorkerRestriction.None, await new LearningMonitoringStore(db).RestrictionAsync());
            await db.WorkerControls.ExecuteDeleteAsync();
        }
        Assert.Equal(LearningMonitoringStatus.ControlUnavailable,
            (await h.Record(Current with { SafetyBreaches = 1 })).Status);
        await using var check = h.Db();
        Assert.Null(await new LearningMonitoringStore(check).RestrictionAsync());
        Assert.Empty(await check.Monitoring.ToListAsync());
    }

    [Fact]
    public async Task RSI_16_monitor_pause_fences_stale_worker_publication()
    {
        await using var h = new Harness();
        await h.Init();
        await using var stale = h.Db();
        Assert.NotNull(await new LearningWorkerControlStore(stale).FenceAsync(
            LearningWorkerMode.Enabled, false, default));
        stale.Checkpoints.Add(new LearningJobCheckpoint(new string('a', 64), Now));
        Assert.Equal(LearningMonitoringStatus.Recorded,
            (await h.Record(Current with { SafetyBreaches = 1 })).Status);
        await Assert.ThrowsAsync<DbUpdateConcurrencyException>(() => stale.SaveChangesAsync());
        await using var check = h.Db();
        Assert.Empty(await check.Checkpoints.ToListAsync());
        Assert.Single(await check.Monitoring.ToListAsync());
    }
}
