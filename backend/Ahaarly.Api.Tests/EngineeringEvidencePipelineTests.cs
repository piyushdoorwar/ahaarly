using Ahaarly.Api.Catalog;
using Ahaarly.Api.Learning;
using Microsoft.AspNetCore.Http;
using Microsoft.Data.Sqlite;
using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Diagnostics;
using System.Data.Common;
using System.Net;
using System.Net.Http.Headers;

namespace Ahaarly.Api.Tests;

public sealed class EngineeringEvidencePipelineTests
{
    private sealed class Clock : TimeProvider
    {
        public DateTimeOffset Now = new(2026, 12, 15, 12, 0, 0, TimeSpan.Zero);
        public override DateTimeOffset GetUtcNow() => Now;
    }
    private sealed class Source : IEngineeringDailyAggregateSource
    {
        public EngineeringDailyAggregate? Row;
        public int Calls;
        public Task<EngineeringDailyAggregate?> ReadAsync(EngineeringCohortKey key, CancellationToken ct)
        {
            ct.ThrowIfCancellationRequested();
            Calls++;
            return Task.FromResult(Row);
        }
    }
    private static readonly EngineeringCohortKey Key = new(LearningSkill.MyFoodEditor,
        EngineeringDefectCode.BackendResponseContractMismatch, new(new DateOnly(2026, 12, 12), 2, 1),
        new DateOnly(2026, 12, 14));

    // Only the catalog product SELECT is faulted: authentication and demand
    // storage still exercise the actual origin. A zero fault count fails the fixture.
    private sealed class LookupFault : DbCommandInterceptor
    {
        internal bool Armed;
        internal int Hits;
        public override ValueTask<InterceptionResult<DbDataReader>> ReaderExecutingAsync(
            DbCommand command, CommandEventData eventData, InterceptionResult<DbDataReader> result,
            CancellationToken cancellationToken = default)
        {
            if (Armed && command.CommandText.Contains("FROM \"products\"", StringComparison.OrdinalIgnoreCase))
            {
                Hits++;
                throw new TimeoutException("Synthetic lookup failure.");
            }
            return base.ReaderExecutingAsync(command, eventData, result, cancellationToken);
        }
    }

    [Fact]
    public async Task RSI_06_08_11_authenticated_route_probe_executes_real_lookup_failure_and_records_v3()
    {
        using var issuer = new TestGoogleIssuer();
        var fault = new LookupFault();
        await using var origin = await TestOrigin.CreateAsync(googleIssuer: issuer, commandInterceptor: fault);
        using var client = origin.Factory.CreateClient();
        const string valid = "/api/v1/catalog/products/4006381333931";
        const string invalid = "/api/v1/catalog/products/1234567890123";
        using (var anonymous = await client.GetAsync(valid))
            Assert.Equal(HttpStatusCode.Unauthorized, anonymous.StatusCode);
        client.DefaultRequestHeaders.Authorization = new AuthenticationHeaderValue("Bearer", await origin.SignInAsync(client, issuer));

        await using var connection = new SqliteConnection("Data Source=:memory:");
        await connection.OpenAsync();
        await using var db = new LearningDraftDb(new DbContextOptionsBuilder<LearningDraftDb>()
            .UseSqlite(connection).Options, new Clock());
        await db.Database.EnsureCreatedAsync();
        var candidate = await new EngineeringDefectIntake(new LearningDraftStore(db))
            .SubmitAggregateAsync(Key.Skill, Key.Code, Key.BaseVersion, 30, 3);
        var item = (await new LearningReviewStore(db).DetailAsync(candidate.CandidateId, default))!;
        var store = new EngineeringReproductionStore(db);
        var fingerprint = item.Candidate.Fingerprint;
        var legacy = await store.RunAsync(candidate.CandidateId, fingerprint);
        Assert.Equal(2, legacy.FixtureVersion);
        var calls = 0;
        async Task<HttpResponseMessage> Send(int status, CancellationToken ct)
        {
            calls++;
            fault.Armed = status == 503;
            try
            {
                var response = await client.GetAsync(status == 400 ? invalid : valid, ct);
                if (status == 503 && fault.Hits != 1)
                {
                    response.Dispose();
                    throw new InvalidOperationException("Fault injection did not reach lookup.");
                }
                return response;
            }
            finally { fault.Armed = false; }
        }
        var result = await store.RunRouteAsync(candidate.CandidateId, fingerprint, Send);
        Assert.Equal(EngineeringProbeStatus.NotReproduced, result.Status);
        Assert.Equal(3, result.FixtureVersion);
        Assert.Equal(3, calls);
        Assert.Equal(1, fault.Hits);
        Assert.Equal(result, await store.RunRouteAsync(candidate.CandidateId, fingerprint, Send));
        Assert.Equal(3, calls);
        Assert.Equal(result, (await new LearningReviewStore(db).DetailAsync(candidate.CandidateId, default))!.EngineeringProbe!.Value);
        Assert.Equal(2, await db.EngineeringReproductions.CountAsync());
        Assert.Equal(3, await db.Audit.CountAsync());
        using var recovered = await client.GetAsync(valid);
        Assert.Equal(HttpStatusCode.NotFound, recovered.StatusCode);
    }

    [Fact]
    public async Task RSI_11_route_receipt_is_fenced_by_pause_and_cancellation()
    {
        await using var connection = new SqliteConnection("Data Source=:memory:");
        await connection.OpenAsync();
        var options = new DbContextOptionsBuilder<LearningDraftDb>().UseSqlite(connection).Options;
        var clock = new Clock();
        await using var db = new LearningDraftDb(options, clock);
        await db.Database.EnsureCreatedAsync();
        var receipt = await new EngineeringDefectIntake(new LearningDraftStore(db))
            .SubmitAggregateAsync(Key.Skill, Key.Code, Key.BaseVersion, 30, 3);
        var fingerprint = (await new LearningReviewStore(db).DetailAsync(receipt.CandidateId, default))!.Candidate.Fingerprint;
        var store = new EngineeringReproductionStore(db);
        using var cancelled = new CancellationTokenSource();
        await Assert.ThrowsAnyAsync<OperationCanceledException>(() =>
            store.RunRouteAsync(receipt.CandidateId, fingerprint, (_, token) =>
            {
                cancelled.Cancel();
                token.ThrowIfCancellationRequested();
                throw new InvalidOperationException("Unreachable.");
            }, cancelled.Token));
        Assert.Empty(await db.EngineeringReproductions.ToListAsync());

        async Task<HttpResponseMessage> Pause(int _, CancellationToken ct)
        {
            await using var other = new LearningDraftDb(options, clock);
            var control = await other.WorkerControls.AsNoTracking().SingleAsync(ct);
            if (!await new LearningWorkerControlStore(other).ChangeAsync(LearningWorkerRestriction.Paused, control.Version, ct))
                throw new InvalidOperationException("Fixture could not pause.");
            return new HttpResponseMessage(HttpStatusCode.OK);
        }

        Assert.Equal(EngineeringProbeStatus.Retry,
            (await store.RunRouteAsync(receipt.CandidateId, fingerprint, Pause)).Status);
        Assert.Empty(await db.EngineeringReproductions.ToListAsync());
        Assert.Single(await db.Audit.ToListAsync());
        Assert.Equal(EngineeringProbeStatus.Closed,
            (await store.RunRouteAsync(receipt.CandidateId, fingerprint, Pause)).Status);
    }

    [Fact]
    public async Task RSI_11_route_verifier_rejects_wrong_wire_contract_and_does_not_claim_transport_failure()
    {
        static Task<HttpResponseMessage> Wrong(int _, CancellationToken ct)
        {
            ct.ThrowIfCancellationRequested();
            return Task.FromResult(new HttpResponseMessage(HttpStatusCode.BadRequest)
            {
                Content = new StringContent("{\"error\":\"invalid_barcode\"}", System.Text.Encoding.UTF8, "application/json")
            });
        }
        Assert.Equal(EngineeringProbeStatus.Reproduced, await EngineeringReproductionStore.ExecuteRouteAsync(Wrong, default));
        Assert.Equal(EngineeringProbeStatus.Inconclusive, await EngineeringReproductionStore.ExecuteRouteAsync(
            (_, _) => throw new HttpRequestException("Synthetic transport failure."), default));
        using var stopped = new CancellationTokenSource();
        stopped.Cancel();
        await Assert.ThrowsAnyAsync<OperationCanceledException>(() =>
            EngineeringReproductionStore.ExecuteRouteAsync(Wrong, stopped.Token));
    }

    [Fact]
    public async Task RSI_06_08_canonical_cohort_import_is_bounded_deduplicated_and_conflicts_fail_closed()
    {
        await using var connection = new SqliteConnection("Data Source=:memory:");
        await connection.OpenAsync();
        await using var db = new LearningDraftDb(new DbContextOptionsBuilder<LearningDraftDb>()
            .UseSqlite(connection).Options, new Clock());
        await db.Database.EnsureCreatedAsync();
        var source = new Source { Row = new(Key, 30, 3) };
        var intake = new EngineeringEvidencePipeline(db, source);
        Assert.Equal(EvidenceAppendStatus.Invalid, (await intake.ImportAsync(Key with { UtcDay = new(2026, 12, 15) })).Status);
        Assert.Equal(0, source.Calls);
        Assert.Equal(EvidenceAppendStatus.Invalid, (await intake.ImportAsync(Key with { Skill = LearningSkill.LabelCapture })).Status);
        source.Row = new(Key, 19, 3);
        Assert.Equal(EvidenceAppendStatus.Invalid, (await intake.ImportAsync(Key)).Status);
        Assert.Empty(await db.Candidates.ToListAsync());
        source.Row = new(Key, 30, 3);
        var first = await intake.ImportAsync(Key);
        Assert.Equal(EvidenceAppendStatus.Added, first.Status);
        Assert.Equal(new EngineeringIntakeResult(first.CandidateId, EvidenceAppendStatus.Duplicate), await intake.ImportAsync(Key));
        var id = first.CandidateId!.Value;
        Assert.Equal(new LearningEvidenceSummary(1, 30, 3, false),
            await new LearningEvidenceStore(db).SummaryAsync(id, default));
        source.Row = new(Key, 30, 4);
        Assert.Equal(EvidenceAppendStatus.Conflict, (await intake.ImportAsync(Key)).Status);
        var item = await new LearningReviewStore(db).DetailAsync(id, default);
        Assert.Equal(LearningLifecycle.EvidenceConflict, item!.Lifecycle);
        Assert.Equal(EngineeringProbeStatus.Closed, (await new EngineeringReproductionStore(db)
            .RunAsync(id, item.Candidate.Fingerprint)).Status);
        Assert.Equal(1, await db.Candidates.CountAsync());
        Assert.Equal(2, await db.EvidenceWindows.CountAsync());
        Assert.Empty(await db.EngineeringReproductions.ToListAsync());
    }

    [Fact]
    public async Task RSI_06_11_executed_probe_is_distinct_from_fixture_key_and_persists_once()
    {
        await using var connection = new SqliteConnection("Data Source=:memory:");
        await connection.OpenAsync();
        var options = new DbContextOptionsBuilder<LearningDraftDb>().UseSqlite(connection).Options;
        var clock = new Clock();
        Guid id;
        string fingerprint;
        await using (var db = new LearningDraftDb(options, clock))
        {
            await db.Database.EnsureCreatedAsync();
            var receipt = await new EngineeringDefectIntake(new LearningDraftStore(db))
                .SubmitReviewedSyntheticAsync(Key.Skill, Key.Code, Key.BaseVersion, SyntheticFixture.BackendResponseContractMismatch);
            id = receipt.CandidateId;
            var review = (await new LearningReviewStore(db).DetailAsync(id, default))!;
            fingerprint = review.Candidate.Fingerprint;
            Assert.Equal(EngineeringProbeStatus.NotRun, review.EngineeringProbe!.Value.Status);
            Assert.Equal(EngineeringProbeStatus.Invalid,
                (await new EngineeringReproductionStore(db).RunAsync(id, "wrong")).Status);
            using var cancelled = new CancellationTokenSource();
            cancelled.Cancel();
            await Assert.ThrowsAnyAsync<OperationCanceledException>(() =>
                new EngineeringReproductionStore(db).RunAsync(id, fingerprint, cancelled.Token));
            Assert.Empty(await db.EngineeringReproductions.ToListAsync());
            var result = await new EngineeringReproductionStore(db).RunAsync(id, fingerprint);
            Assert.Equal(EngineeringProbeStatus.NotReproduced, result.Status);
            Assert.NotNull(result.RecordedAt);
        }
        await using (var db = new LearningDraftDb(options, clock))
        {
            var store = new EngineeringReproductionStore(db);
            var item = (await new LearningReviewStore(db).DetailAsync(id, default))!;
            Assert.Equal(LearningLifecycle.EngineeringInvestigation, item.Lifecycle);
            Assert.Equal(EngineeringProbeStatus.NotReproduced, item.EngineeringProbe!.Value.Status);
            Assert.Equal(item.EngineeringProbe.Value, await store.RunAsync(id, fingerprint));
            Assert.Single(await db.EngineeringReproductions.ToListAsync());
            Assert.Equal(2, await db.Audit.CountAsync());
            var unsupported = await new EngineeringDefectIntake(new LearningDraftStore(db))
                .SubmitAggregateAsync(Key.Skill, EngineeringDefectCode.ToolContractMismatch, Key.BaseVersion, 30, 3);
            var other = (await new LearningReviewStore(db).DetailAsync(unsupported.CandidateId, default))!;
            Assert.Equal(EngineeringProbeStatus.Unsupported, other.EngineeringProbe!.Value.Status);
            Assert.Equal(EngineeringProbeStatus.Unsupported,
                (await store.RunAsync(other.Candidate.Id, other.Candidate.Fingerprint)).Status);
            Assert.Single(await db.EngineeringReproductions.ToListAsync());
            var version = (await db.WorkerControls.AsNoTracking().SingleAsync()).Version;
            Assert.True(await new LearningWorkerControlStore(db).ChangeAsync(LearningWorkerRestriction.Paused, version));
            Assert.Equal(EngineeringProbeStatus.Closed, (await store.RunAsync(id, fingerprint)).Status);
        }
    }

    [Fact]
    public async Task RSI_11_new_fixture_does_not_reuse_legacy_constructor_receipt()
    {
        await using var connection = new SqliteConnection("Data Source=:memory:");
        await connection.OpenAsync();
        await using var db = new LearningDraftDb(new DbContextOptionsBuilder<LearningDraftDb>()
            .UseSqlite(connection).Options, new Clock());
        await db.Database.EnsureCreatedAsync();
        var candidate = await new EngineeringDefectIntake(new LearningDraftStore(db))
            .SubmitAggregateAsync(Key.Skill, Key.Code, Key.BaseVersion, 30, 3);
        var item = (await new LearningReviewStore(db).DetailAsync(candidate.CandidateId, default))!;
        var store = new EngineeringReproductionStore(db);
        Assert.Equal(EngineeringProbeStatus.NotReproduced,
            (await store.RunAsync(candidate.CandidateId, item.Candidate.Fingerprint)).Status);
        // Synthetic upgrade fixture: simulate an existing v1 observation without
        // changing the production receipt writer or immutable-history guard.
        await db.Database.ExecuteSqlRawAsync("UPDATE engineering_reproductions SET \"FixtureVersion\" = 1");
        db.ChangeTracker.Clear();
        var before = await db.EngineeringReproductions.AsNoTracking().SingleAsync();
        var upgraded = (await new LearningReviewStore(db).DetailAsync(candidate.CandidateId, default))!;
        Assert.Equal(EngineeringProbeStatus.NotRun, upgraded.EngineeringProbe!.Value.Status);
        Assert.Equal(EngineeringProbeStatus.NotReproduced,
            (await store.RunAsync(candidate.CandidateId, item.Candidate.Fingerprint)).Status);
        var rows = await db.EngineeringReproductions.AsNoTracking().ToListAsync();
        Assert.Equal(2, rows.Count);
        var legacy = Assert.Single(rows, row => row.FixtureVersion == 1);
        Assert.Equal(before.Id, legacy.Id);
        Assert.Equal(before.Result, legacy.Result);
        Assert.Equal(before.CreatedAt, legacy.CreatedAt);
        Assert.Single(rows, row => row.FixtureVersion == 2);
        Assert.Equal(3, await db.Audit.CountAsync());
    }

    [Fact]
    public async Task RSI_11_wire_probe_checks_serialized_response_and_classifies_failures()
    {
        Assert.Equal(2, EngineeringReproductionStore.FixtureVersion);
        Assert.Equal(EngineeringProbeStatus.NotReproduced,
            await EngineeringReproductionStore.ExecuteAsync(ProductLookupEndpoint.LookupFailure, default));
        Assert.Equal(EngineeringProbeStatus.Reproduced,
            await EngineeringReproductionStore.ExecuteAsync(_ => Results.Ok(new { error = "invalid_barcode" }), default));
        Assert.Equal(EngineeringProbeStatus.Reproduced,
            await EngineeringReproductionStore.ExecuteAsync(_ => Results.BadRequest(new { error = "wrong" }), default));
        Assert.Equal(EngineeringProbeStatus.Reproduced,
            await EngineeringReproductionStore.ExecuteAsync(_ => Results.BadRequest(new { error = "invalid_barcode", extra = true }), default));
        Assert.False(await EngineeringReproductionStore.MatchesCatalogResponseAsync(
            Results.Text("not JSON", "application/json", statusCode: 400), 400, "invalid_barcode", default));
        Assert.False(await EngineeringReproductionStore.MatchesCatalogResponseAsync(
            Results.Text("{\"error\":\"invalid_barcode\"}", "text/plain", statusCode: 400), 400, "invalid_barcode", default));
        Assert.Equal(EngineeringProbeStatus.Inconclusive,
            await EngineeringReproductionStore.ExecuteAsync(_ => throw new InvalidOperationException("fixture"), default));
        using var cancelled = new CancellationTokenSource();
        cancelled.Cancel();
        await Assert.ThrowsAnyAsync<OperationCanceledException>(() =>
            EngineeringReproductionStore.ExecuteAsync(ProductLookupEndpoint.LookupFailure, cancelled.Token));
    }

    [Fact]
    public void RSI_11_lookup_probe_checks_actual_status_and_exact_error_payload()
    {
        Assert.True(EngineeringReproductionStore.MatchesCatalogFailure(ProductLookupEndpoint.LookupFailure(400), 400, "invalid_barcode"));
        Assert.True(EngineeringReproductionStore.MatchesCatalogFailure(ProductLookupEndpoint.LookupFailure(404), 404, "product_not_found"));
        Assert.True(EngineeringReproductionStore.MatchesCatalogFailure(ProductLookupEndpoint.LookupFailure(503), 503, "product_lookup_unavailable"));
        Assert.False(EngineeringReproductionStore.MatchesCatalogFailure(Results.Ok(new { error = "product_not_found" }), 404, "product_not_found"));
        Assert.False(EngineeringReproductionStore.MatchesCatalogFailure(Results.NotFound(new { error = "wrong" }), 404, "product_not_found"));
        Assert.False(EngineeringReproductionStore.MatchesCatalogFailure(Results.NotFound(new { error = "product_not_found", extra = "synthetic" }), 404, "product_not_found"));
    }
}
