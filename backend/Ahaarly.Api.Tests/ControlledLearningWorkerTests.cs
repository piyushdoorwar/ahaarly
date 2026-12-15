using Ahaarly.Api.Learning;
using Microsoft.Data.Sqlite;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.Configuration;
using Microsoft.Extensions.DependencyInjection;
using Microsoft.Extensions.Hosting;
using Microsoft.Extensions.Logging;

namespace Ahaarly.Api.Tests;

public sealed class ControlledLearningWorkerTests
{
    private static readonly LearningBaseVersion Base = new(new DateOnly(2026, 12, 12), 2, 1);
    private static LearningCandidate Draft() => LearningCandidate.Create(LearningSkill.FoodProposal,
        LearningTrigger.MissingInput, Base, LearningEvidence.Synthetic(SyntheticFixture.MissingServing));
    private static LearningWorkerPlan Plan(Guid id) => new(Base, new[] { id },
        new(2, 1, 0.01m, 4000, 1000), 2000, 1000);

    private sealed class Clock : TimeProvider
    {
        public DateTimeOffset Now = new(2026, 12, 15, 12, 0, 0, TimeSpan.Zero);
        public override DateTimeOffset GetUtcNow() => Now;
    }

    private sealed class Harness : IAsyncDisposable
    {
        private readonly SqliteConnection connection = new("Data Source=:memory:");
        public readonly Clock Time = new();
        public Guid Id;
        public LearningDraftDb Db() => new(new DbContextOptionsBuilder<LearningDraftDb>().UseSqlite(connection).Options, Time);
        public async Task Init()
        {
            await connection.OpenAsync();
            await using var db = Db();
            await db.Database.EnsureCreatedAsync();
            Id = (await new LearningDraftStore(db).SubmitAsync(Draft())).CandidateId;
        }
        public async Task<OfflineEvaluationReceipt?> Run(IOfflineLearningEvaluator evaluator,
            LearningWorkerMode mode = LearningWorkerMode.Enabled, CancellationToken ct = default)
        {
            await using var db = Db();
            return await LearningWorkerCycle.RunAsync(db, Plan(Id), Id, evaluator, () => mode, ct);
        }
        public async Task Restrict(LearningWorkerRestriction restriction)
        {
            await using var db = Db();
            var version = (await db.WorkerControls.AsNoTracking().SingleAsync()).Version;
            Assert.True(await new LearningWorkerControlStore(db).ChangeAsync(restriction, version));
        }
        public ValueTask DisposeAsync() => connection.DisposeAsync();
    }
    private sealed class Executor : IOfflineLearningEvaluator
    {
        private readonly LearningSandboxEvaluator inner = new(Base);
        public LearningBaseVersion BaseVersion => Base;
        public int ModelVersion => LearningWorkerPlan.SimulationModelVersion;
        public int Calls;
        public bool Fail;
        public Action? OnCall;
        public EvaluationBehavior Execute(EvaluationInput input, LearningCandidate? candidate, CancellationToken cancellation)
        {
            Calls++;
            OnCall?.Invoke();
            if (Fail) throw new InvalidOperationException("synthetic failure");
            return inner.Execute(input, candidate, cancellation);
        }
    }

    [Fact]
    public void RSI_09_registration_requires_explicit_sandbox_and_bounded_plan_never_catalog_credentials()
    {
        var config = new ConfigurationBuilder().AddInMemoryCollection(new Dictionary<string, string?>
        {
            ["LearningWorker:Enabled"] = "true",
            ["LearningWorker:PromptDate"] = "2026-12-12",
            ["LearningWorker:PromptRevision"] = "2",
            ["LearningWorker:SkillVersion"] = "1",
            ["LearningWorker:CandidateIds"] = Guid.NewGuid().ToString("D"),
            ["ConnectionStrings:LearningWorker"] = "Host=127.0.0.1;Database=ahaarly_learning_fixture;Username=fixture_worker",
        }).Build();
        var services = new ServiceCollection();
        LearningWorkerRegistration.Register(services, config, "Production");
        Assert.Empty(services);
        LearningWorkerRegistration.Register(services, new ConfigurationBuilder().Build(), LearningWorkerRegistration.SandboxEnvironment);
        Assert.Empty(services);
        config["LearningWorker:MaxAttempts"] = "100";
        LearningWorkerRegistration.Register(services, config, LearningWorkerRegistration.SandboxEnvironment);
        Assert.Empty(services);
        config["LearningWorker:MaxAttempts"] = "2";
        config["ConnectionStrings:Catalog"] = config["ConnectionStrings:LearningWorker"];
        LearningWorkerRegistration.Register(services, config, LearningWorkerRegistration.SandboxEnvironment);
        Assert.Empty(services);
        config["ConnectionStrings:Catalog"] = "Host=127.0.0.1;Database=catalog;Username=fixture";
        LearningWorkerRegistration.Register(services, config, LearningWorkerRegistration.SandboxEnvironment);
        Assert.Single(services, service => service.ServiceType == typeof(IHostedService));
        Assert.DoesNotContain(services, service => service.ServiceType == typeof(LearningDraftDb));
        // Resolving the service does not connect or migrate.
        services.AddLogging();
        using var provider = services.BuildServiceProvider();
        Assert.IsType<ControlledLearningWorker>(provider.GetRequiredService<IHostedService>());
    }

    [Fact]
    public async Task RSI_09_11_allowlist_default_off_and_simulation_never_claim_prompt_improvement()
    {
        await using var h = new Harness();
        await h.Init();
        var evaluator = new Executor();
        Assert.Null(await h.Run(evaluator, LearningWorkerMode.Disabled));
        await using (var db = h.Db())
        {
            Assert.Null(await LearningWorkerCycle.RunAsync(db, Plan(h.Id), Guid.NewGuid(), evaluator,
                () => LearningWorkerMode.Enabled, default));
            Assert.Empty(await db.Checkpoints.ToListAsync());
        }
        Assert.Equal(0, evaluator.Calls);
        var result = await h.Run(evaluator);
        Assert.NotNull(result);
        Assert.Equal(EvaluationBlock.InsufficientImprovement, result!.Eligibility.Block);
        Assert.Equal(22, evaluator.Calls);
        Assert.Null(await h.Run(evaluator));
        Assert.Equal(22, evaluator.Calls);
        await using var check = h.Db();
        Assert.True((await check.Evaluations.SingleAsync()).OfflineOnly);
        Assert.Equal(LearningCandidateState.Draft, (await check.Candidates.SingleAsync()).State);
        Assert.Equal(LearningJobState.Completed, (await check.Checkpoints.SingleAsync()).State);
    }

    [Fact]
    public async Task RSI_09_12_retry_budget_is_durable_and_exhaustion_is_terminal()
    {
        await using var h = new Harness();
        await h.Init();
        var first = new Executor { Fail = true };
        Assert.Null(await h.Run(first));
        Assert.Equal(1, first.Calls);
        var restarted = new Executor { Fail = true };
        Assert.Null(await h.Run(restarted));
        Assert.Equal(0, restarted.Calls);
        h.Time.Now = h.Time.Now.AddMilliseconds(1000);
        Assert.Null(await h.Run(restarted));
        Assert.Equal(1, restarted.Calls);
        h.Time.Now = h.Time.Now.AddMinutes(1);
        Assert.Null(await h.Run(new Executor()));
        await using var db = h.Db();
        var checkpoint = await db.Checkpoints.SingleAsync();
        Assert.Equal(2, checkpoint.Attempts);
        Assert.Equal(4000L, checkpoint.ReservedTimeMs);
        Assert.Equal(LearningJobState.Halted, checkpoint.State);
        Assert.Empty(await db.Evaluations.ToListAsync());
    }

    [Fact]
    public async Task RSI_09_11_cancelled_run_recovers_only_after_expiry_and_backoff()
    {
        await using var h = new Harness();
        await h.Init();
        using var cancel = new CancellationTokenSource();
        var executor = new Executor { OnCall = cancel.Cancel };
        await Assert.ThrowsAnyAsync<OperationCanceledException>(() => h.Run(executor, ct: cancel.Token));
        await using (var db = h.Db())
        {
            Assert.Equal(LearningJobState.Leased, (await db.Checkpoints.SingleAsync()).State);
            Assert.Empty(await db.Evaluations.ToListAsync());
        }
        var restarted = new Executor();
        h.Time.Now = h.Time.Now.AddMilliseconds(2000);
        Assert.Null(await h.Run(restarted));
        Assert.Equal(0, restarted.Calls);
        h.Time.Now = h.Time.Now.AddMilliseconds(1000);
        Assert.NotNull(await h.Run(restarted));
        await using var check = h.Db();
        var row = await check.Checkpoints.SingleAsync();
        Assert.Equal(2, row.Attempts);
        Assert.Equal(4000L, row.ReservedTimeMs);
        Assert.Equal(LearningJobState.Completed, row.State);
        Assert.Single(await check.Evaluations.ToListAsync());
    }

    [Theory]
    [InlineData(false)]
    [InlineData(true)]
    public async Task RSI_16_pause_or_kill_during_cycle_blocks_publication(bool kill)
    {
        await using var h = new Harness();
        await h.Init();
        var evaluator = new Executor();
        evaluator.OnCall = () =>
        {
            evaluator.OnCall = null;
            h.Restrict(kill ? LearningWorkerRestriction.Killed : LearningWorkerRestriction.Paused).GetAwaiter().GetResult();
        };
        Assert.Null(await h.Run(evaluator));
        Assert.Equal(1, evaluator.Calls);
        Assert.Null(await h.Run(evaluator));
        Assert.Equal(1, evaluator.Calls);
        await using var check = h.Db();
        Assert.Empty(await check.Evaluations.ToListAsync());
        Assert.Equal(kill ? LearningJobState.Halted : LearningJobState.Pending,
            (await check.Checkpoints.SingleAsync()).State);
    }
}
