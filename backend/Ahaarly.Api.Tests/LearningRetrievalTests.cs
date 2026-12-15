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
        public Func<Task>? BeforeRecall, BeforeRetain, BeforeRebuild;
        public readonly Dictionary<Guid, LearningRecallScope> Documents = new();
        public readonly HashSet<Guid> Derived = [];
        public async Task RetainAsync(LearningRecallEvidence evidence, CancellationToken ct)
        {
            Retains++;
            if (Unavailable) throw new InvalidOperationException();
            if (BeforeRetain is not null) await BeforeRetain();
            Documents[evidence.SourceId] = evidence.Scope;
            Derived.Add(evidence.SourceId);
        }
        public async Task<IReadOnlyList<Guid>> RecallAsync(LearningRecallQuery query, CancellationToken ct)
        {
            if (Unavailable) throw new InvalidOperationException();
            if (BeforeRecall is not null) await BeforeRecall();
            return Ids;
        }
        public Task RemoveAsync(Guid id, CancellationToken ct)
        {
            Removes++;
            if (Unavailable) return Task.FromException(new InvalidOperationException());
            Documents.Remove(id);
            Derived.Remove(id);
            return Task.CompletedTask;
        }
        public async Task RebuildAsync(LearningRecallScope scope, IReadOnlyList<LearningRecallEvidence> evidence, CancellationToken ct)
        {
            if (Unavailable) throw new InvalidOperationException();
            if (BeforeRebuild is not null) await BeforeRebuild();
            foreach (var id in Documents.Where(x => x.Value == scope).Select(x => x.Key).ToArray())
            { Documents.Remove(id); Derived.Remove(id); }
            Rebuilt = evidence.ToArray();
            foreach (var item in evidence) { Documents[item.SourceId] = scope; Derived.Add(item.SourceId); }
        }
    }

    [Fact]
    public async Task RSI_22_synthetic_only_scoped_recall_reflection_expiry_and_invalidation()
    {
        await using var connection = new SqliteConnection("Data Source=:memory:");
        await connection.OpenAsync();
        var options = new DbContextOptionsBuilder<LearningDraftDb>().UseSqlite(connection).Options;
        await Exercise(options);
        await Lifecycle(options);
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
            var options = new DbContextOptionsBuilder<LearningDraftDb>().UseNpgsql(builder.ConnectionString).Options;
            await Exercise(options);
            await Lifecycle(options);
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

    private static async Task Lifecycle(DbContextOptions<LearningDraftDb> options)
    {
        var clock = new Clock();
        await using var db = new LearningDraftDb(options, clock);
        await db.Database.EnsureCreatedAsync();
        var adapter = new Index();
        var store = new LearningRetrievalStore(db, adapter);
        LearningCandidate Candidate(int version) => LearningCandidate.Create(Scope.Skill, Scope.Trigger,
            Version with { PromptRevision = version }, LearningEvidence.Synthetic(SyntheticFixture.MissingServing));
        LearningRecallQuery For(int version) => Query with { Scope = Scope with { Version = Version with { PromptRevision = version } } };
        async Task<Guid> Add(int version, int days = 90)
        {
            var id = (await new LearningDraftStore(db).SubmitAsync(Candidate(version))).CandidateId;
            Assert.True((await store.RetainAsync(id, TimeSpan.FromDays(days))).SecondarySynchronized);
            return id;
        }
        async Task Review(Guid id, int version, LearningReviewAction action)
        {
            await using var governance = new LearningDraftDb(options, clock);
            Assert.True(await new LearningReviewStore(governance).RecordAsync(id, Candidate(version).Fingerprint, 1,
                null, "synthetic-operator", action, LearningReviewReason.InsufficientEvidence, default));
        }
        var reviewed = await Add(101);
        await Review(reviewed, 101, LearningReviewAction.RequestChanges);
        Assert.True(await db.RecallInvalidations.AnyAsync(x => x.SourceId == reviewed));
        Assert.Empty((await store.RecallAsync(For(101))).Evidence);
        var decision = await db.ReviewDecisions.AsNoTracking().SingleAsync(x => x.CandidateId == reviewed);
        await using (var governance = new LearningDraftDb(options, clock))
        {
            var successor = await new LearningRevisionStore(governance).CreateSuccessorAsync(reviewed,
                Candidate(101).Fingerprint, 1, decision.Id, Candidate(102), "synthetic-operator");
            Assert.NotNull(successor);
            Assert.True((await store.RetainAsync(successor.Value, TimeSpan.FromDays(90))).Accepted);
            Assert.Equal(successor.Value, Assert.Single((await store.RecallAsync(For(102))).Evidence).SourceId);
        }
        var expired = await Add(103, 1);
        var purged = await Add(104);
        var conflict = await Add(105);
        await using (var intake = new LearningDraftDb(options, clock))
        {
            var day = DateOnly.FromDateTime(clock.Now.UtcDateTime).AddDays(-1);
            var writer = new LearningEvidenceStore(intake);
            Assert.Equal(EvidenceAppendStatus.Added, await writer.AppendAsync(conflict, Candidate(105).Fingerprint, day, 30, 3));
            Assert.Equal(EvidenceAppendStatus.Conflict, await writer.AppendAsync(conflict, Candidate(105).Fingerprint, day, 31, 3));
        }
        Assert.True(await db.RecallInvalidations.AnyAsync(x => x.SourceId == conflict));
        Assert.Empty((await store.RecallAsync(For(105))).Evidence);
        var corrupt = await Add(106);
        await db.RecallEnrollments.Where(x => x.SourceId == corrupt)
            .ExecuteUpdateAsync(s => s.SetProperty(x => x.Fingerprint, new string('0', 64)));
        Assert.Empty((await store.RecallAsync(For(106))).Evidence);

        var racing = await Add(107);
        adapter.BeforeRetain = () => Review(racing, 107, LearningReviewAction.Reject);
        Assert.False((await store.RetainAsync(racing, TimeSpan.FromDays(1))).Accepted);
        adapter.BeforeRetain = null;
        Assert.DoesNotContain(racing, adapter.Derived);
        var rebuilding = await Add(108);
        adapter.BeforeRebuild = () => Review(rebuilding, 108, LearningReviewAction.Reject);
        Assert.False((await store.RebuildAsync(For(108).Scope)).SecondarySynchronized);
        adapter.BeforeRebuild = null;
        Assert.DoesNotContain(rebuilding, adapter.Derived);

        clock.Now = clock.Now.AddDays(2);
        adapter.Unavailable = true;
        int? offset = 0;
        var pending = 0;
        do
        {
            var page = await store.ReconcileAsync(offset.Value, 2);
            pending += page.Pending;
            offset = page.NextOffset;
        } while (offset.HasValue);
        Assert.True(pending >= 4);
        Assert.True(await db.RecallInvalidations.AnyAsync(x => x.SourceId == expired));
        Assert.True(await db.RecallInvalidations.AnyAsync(x => x.SourceId == corrupt));
        Assert.Contains(expired, adapter.Derived);

        clock.Now = clock.Now.AddDays(100);
        await using (var maintenance = new LearningDraftDb(options, clock))
        {
            var version = (await maintenance.WorkerControls.AsNoTracking().SingleAsync()).Version;
            Assert.True(await new LearningWorkerControlStore(maintenance).ChangeAsync(LearningWorkerRestriction.Paused, version));
        }
        await using (var maintenance = new LearningDraftDb(options, clock))
            Assert.Equal(LearningRetentionStatus.Completed, (await new LearningRetentionStore(maintenance).PurgeAsync(LearningRetentionPolicy.Default)).Status);
        Assert.False(await db.Candidates.AnyAsync(x => x.Id == purged));
        Assert.True(await db.RecallInvalidations.AnyAsync(x => x.SourceId == purged));
        Assert.Empty((await store.RecallAsync(For(104))).Evidence);
        // Same fingerprint after purge is a new identity, never a resurrection.
        var replacement = (await new LearningDraftStore(db).SubmitAsync(Candidate(104))).CandidateId;
        Assert.NotEqual(purged, replacement);
        Assert.False((await store.RetainAsync(purged, TimeSpan.FromDays(1))).Accepted);
        adapter.Unavailable = false;
        Assert.True((await store.RetainAsync(replacement, TimeSpan.FromDays(1))).SecondarySynchronized);
        adapter.Ids = [purged];
        var recalled = await store.RecallAsync(For(104));
        Assert.False(recalled.UsedSecondary);
        Assert.Equal(replacement, Assert.Single(recalled.Evidence).SourceId);
        offset = 0;
        do
        {
            var page = await store.ReconcileAsync(offset.Value, 2);
            Assert.Equal(0, page.Pending);
            offset = page.NextOffset;
        } while (offset.HasValue);
        Assert.Equal(replacement, Assert.Single(adapter.Derived));
        Assert.True((await store.RebuildAsync(For(104).Scope)).SecondarySynchronized);
        Assert.Equal(replacement, Assert.Single(adapter.Rebuilt).SourceId);
    }
}
