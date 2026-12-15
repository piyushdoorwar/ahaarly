using Ahaarly.Api.Learning;
using Microsoft.Data.Sqlite;
using Microsoft.EntityFrameworkCore;
using Npgsql;

namespace Ahaarly.Api.Tests;

public sealed class LearningRetrievalTests
{
    private sealed class Clock : TimeProvider
    {
        public DateTimeOffset Now = new(2026, 12, 15, 12, 0, 0, TimeSpan.Zero);
        public override DateTimeOffset GetUtcNow() => Now;
    }
    private static readonly LearningBaseVersion Version = new(new DateOnly(2026, 12, 12), 1, 1);
    private static readonly LearningRecallScope Scope = new(LearningSkill.FoodProposal, LearningTrigger.MissingInput, Version);
    private static readonly LearningRecallQuery Query = new(Scope, LearningRecallTerm.Missing, 10);
    private sealed class Index : ILearningRecallIndex
    {
        public bool Unavailable;
        public Guid[] Ids = [];
        public LearningRecallEvidence[] Rebuilt = [];
        public int Retains, Removes;
        public Func<Task>? BeforeRecall;
        public Task RetainAsync(LearningRecallEvidence evidence, CancellationToken ct)
        { Retains++; return Unavailable ? Task.FromException(new InvalidOperationException()) : Task.CompletedTask; }
        public async Task<IReadOnlyList<Guid>> RecallAsync(LearningRecallQuery query, CancellationToken ct)
        {
            if (Unavailable) throw new InvalidOperationException();
            if (BeforeRecall is not null) await BeforeRecall();
            return Ids;
        }
        public Task RemoveAsync(Guid id, CancellationToken ct)
        { Removes++; return Unavailable ? Task.FromException(new InvalidOperationException()) : Task.CompletedTask; }
        public Task RebuildAsync(LearningRecallScope scope, IReadOnlyList<LearningRecallEvidence> evidence, CancellationToken ct)
        { Rebuilt = evidence.ToArray(); return Task.CompletedTask; }
    }

    [Fact]
    public async Task RSI_22_synthetic_only_scoped_recall_reflection_expiry_and_invalidation()
    {
        await using var connection = new SqliteConnection("Data Source=:memory:");
        await connection.OpenAsync();
        var options = new DbContextOptionsBuilder<LearningDraftDb>().UseSqlite(connection).Options;
        await Exercise(options);
    }

    // Same contract against actual PostgreSQL when the existing isolated fixture is enabled.
    [IsolatedPostgresFact]
    public async Task RSI_22_postgres_structured_recall()
    {
        var port = int.Parse(Environment.GetEnvironmentVariable("AHAARLY_TEST_POSTGRES_PORT")!);
        var name = "ahaarly_recall_" + Guid.NewGuid().ToString("N");
        var builder = new NpgsqlConnectionStringBuilder
        { Host = "127.0.0.1", Port = port, Username = "postgres", Database = "postgres", Pooling = false, Timeout = 5 };
        await using var admin = new NpgsqlConnection(builder.ConnectionString);
        await admin.OpenAsync();
        await using (var create = new NpgsqlCommand($"CREATE DATABASE {name}", admin))
            await create.ExecuteNonQueryAsync();
        try
        {
            builder.Database = name;
            await Exercise(new DbContextOptionsBuilder<LearningDraftDb>().UseNpgsql(builder.ConnectionString).Options);
        }
        finally
        {
            await using var drop = new NpgsqlCommand($"DROP DATABASE {name} WITH (FORCE)", admin);
            await drop.ExecuteNonQueryAsync();
        }
    }

    private static async Task Exercise(DbContextOptions<LearningDraftDb> options)
    {
        var clock = new Clock();
        await using var db = new LearningDraftDb(options, clock);
        await db.Database.EnsureCreatedAsync();
        var drafts = new LearningDraftStore(db);
        var synthetic = LearningCandidate.Create(Scope.Skill, Scope.Trigger, Version, LearningEvidence.Synthetic(SyntheticFixture.MissingServing));
        var aggregate = LearningCandidate.Create(Scope.Skill, Scope.Trigger, Version with { PromptRevision = 2 }, LearningEvidence.Aggregate(30, 5));
        var different = LearningCandidate.Create(LearningSkill.MealPlan, LearningTrigger.MissingInput, Version, LearningEvidence.Synthetic(SyntheticFixture.MissingPlanInput));
        var source = (await drafts.SubmitAsync(synthetic)).CandidateId;
        var privateExcluded = (await drafts.SubmitAsync(aggregate)).CandidateId;
        var other = (await drafts.SubmitAsync(different)).CandidateId;
        var adapter = new Index { Unavailable = true };
        var store = new LearningRetrievalStore(db, adapter);
        Assert.Empty((await store.RecallAsync(Query)).Evidence);
        Assert.False((await store.RetainAsync(privateExcluded, TimeSpan.FromDays(1))).Accepted);
        Assert.False((await store.RetainAsync(source, TimeSpan.FromDays(91))).Accepted);
        Assert.Equal(new LearningRecallWrite(true, false), await store.RetainAsync(source, TimeSpan.FromDays(1)));
        Assert.Equal(new LearningRecallWrite(true, false), await store.RetainAsync(source, TimeSpan.FromDays(3)));
        Assert.True((await store.RetainAsync(other, TimeSpan.FromDays(3))).Accepted);
        Assert.Equal(2, await db.RecallEnrollments.CountAsync());
        var result = await store.RecallAsync(Query);
        var hit = Assert.Single(result.Evidence);
        Assert.False(result.UsedSecondary);
        Assert.Equal(source, hit.SourceId);
        Assert.Equal(synthetic.Fingerprint, hit.Fingerprint);
        Assert.Equal(1, hit.Revision);
        Assert.Equal(clock.Now.AddDays(1), hit.ExpiresAt);
        Assert.Equal(SyntheticFixture.MissingServing, hit.Fixture);
        Assert.Empty((await store.RecallAsync(Query with { Term = LearningRecallTerm.Receipt })).Evidence);
        Assert.Empty((await store.RecallAsync(Query with { Limit = 21 })).Evidence);
        Assert.Empty((await store.RecallAsync(Query with { Scope = Scope with { Version = Version with { PromptRevision = 2 } } })).Evidence);
        adapter.Unavailable = false;
        adapter.Ids = [source];
        Assert.True((await store.RecallAsync(Query)).UsedSecondary);
        adapter.Ids = [other];
        Assert.False((await store.RecallAsync(Query)).UsedSecondary);
        adapter.Ids = [Guid.NewGuid()];
        Assert.Equal(source, Assert.Single((await store.RecallAsync(Query)).Evidence).SourceId);
        var reflection = await store.ReflectAsync(Query);
        Assert.Equal(LearningGuidance.AskForMissingFacts, reflection!.Guidance);
        Assert.Equal(3, await db.Candidates.CountAsync());
        Assert.Empty(await db.ReviewDecisions.ToArrayAsync());
        Assert.True((await store.RebuildAsync(Scope)).SecondarySynchronized);
        Assert.Equal(source, Assert.Single(adapter.Rebuilt).SourceId);
        // Provider was already looking up the source when governance removed it.
        // The failed secondary cleanup cannot make the stale response eligible.
        adapter.Ids = [source];
        adapter.BeforeRecall = async () =>
        {
            adapter.Unavailable = true;
            Assert.Equal(new LearningRecallWrite(true, false), await store.RemoveAsync(source));
            adapter.Unavailable = false;
        };
        Assert.Empty((await store.RecallAsync(Query)).Evidence);
        adapter.BeforeRecall = null;
        Assert.Empty((await store.RecallAsync(Query)).Evidence);
        Assert.False((await store.RetainAsync(source, TimeSpan.FromDays(1))).Accepted);
        Assert.True((await store.InvalidateAsync(source)).SecondarySynchronized);
        Assert.Single(await db.RecallInvalidations.ToArrayAsync());
        Assert.True((await store.RebuildAsync(Scope)).SecondarySynchronized);
        Assert.Empty(adapter.Rebuilt);
        clock.Now = clock.Now.AddDays(4);
        var otherQuery = new LearningRecallQuery(new(LearningSkill.MealPlan, LearningTrigger.MissingInput, Version), LearningRecallTerm.Any, 10);
        Assert.Empty((await store.RecallAsync(otherQuery)).Evidence);
        Assert.Null(await store.ReflectAsync(otherQuery));
        using var cancelled = new CancellationTokenSource();
        cancelled.Cancel();
        await Assert.ThrowsAnyAsync<OperationCanceledException>(() => store.RecallAsync(Query, cancelled.Token));
    }
}
