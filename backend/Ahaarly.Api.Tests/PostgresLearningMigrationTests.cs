using Ahaarly.Api.Learning;
using Microsoft.EntityFrameworkCore;
using Npgsql;

namespace Ahaarly.Api.Tests;

public sealed class PostgresLearningMigrationTests
{
    private static LearningCandidate Candidate() => LearningCandidate.Create(LearningSkill.MyFoodEditor,
        LearningTrigger.SuspectedDefect, new(new DateOnly(2026, 12, 12), 2, 1),
        LearningEvidence.Aggregate(30, 3), EngineeringDefectCode.BackendResponseContractMismatch);

    private static async Task Execute(NpgsqlConnection connection, string sql)
    {
        await using var cmd = new NpgsqlCommand(sql, connection);
        await cmd.ExecuteNonQueryAsync();
    }

    private static async Task<long> Count(NpgsqlConnection connection, string sql)
    {
        await using var cmd = new NpgsqlCommand(sql, connection);
        return Convert.ToInt64(await cmd.ExecuteScalarAsync());
    }

    [IsolatedPostgresFact]
    public async Task RSI_09_10_PB_13_15_migrate_upgrade_rollback_and_deduplicate_under_postgres()
    {
        var port = int.Parse(Environment.GetEnvironmentVariable("AHAARLY_TEST_POSTGRES_PORT")!);
        var suffix = Guid.NewGuid().ToString("N");
        var name = "ahaarly_learning_" + suffix;
        var cs = new NpgsqlConnectionStringBuilder { Host = "127.0.0.1", Port = port,
            Username = "postgres", Database = "postgres", Pooling = false, Timeout = 5, CommandTimeout = 15 };
        await using var admin = new NpgsqlConnection(cs.ConnectionString);
        await admin.OpenAsync();
        await Assert.ThrowsAsync<InvalidOperationException>(() => LearningPostgresMigration.MigrateAsync(admin));
        await Execute(admin, $"CREATE DATABASE {name}");
        cs.Database = name;
        try
        {
            await using var owner = new NpgsqlConnection(cs.ConnectionString);
            await owner.OpenAsync();
            await LearningPostgresMigration.MigrateAsync(owner, 1);
            Assert.Equal(1L, await Count(owner, "SELECT count(*) FROM learning.schema_versions"));
            // Force failure after version 2 has created its table, at index creation.
            await Execute(owner, "CREATE INDEX learning_reproduction_candidate_fixture ON learning.candidates (\"Version\")");
            await Assert.ThrowsAsync<PostgresException>(() => LearningPostgresMigration.MigrateAsync(owner));
            Assert.Equal(1L, await Count(owner, "SELECT count(*) FROM learning.schema_versions"));
            Assert.Equal(0L, await Count(owner, "SELECT CASE WHEN to_regclass('learning.engineering_reproductions') IS NULL THEN 0 ELSE 1 END"));
            await Execute(owner, "DROP INDEX learning.learning_reproduction_candidate_fixture");
            await LearningPostgresMigration.MigrateAsync(owner);
            await LearningPostgresMigration.MigrateAsync(owner);
            Assert.Equal(2L, await Count(owner, "SELECT count(*) FROM learning.schema_versions"));
            await Assert.ThrowsAsync<InvalidOperationException>(() => LearningPostgresMigration.MigrateAsync(owner, 1));
            await using (var second = new NpgsqlConnection(cs.ConnectionString))
            {
                await second.OpenAsync();
                await Task.WhenAll(LearningPostgresMigration.MigrateAsync(owner), LearningPostgresMigration.MigrateAsync(second));
            }

            var options = new DbContextOptionsBuilder<LearningDraftDb>().UseNpgsql(cs.ConnectionString).Options;
            async Task<LearningDraftReceipt> Submit()
            {
                await using var db = new LearningDraftDb(options);
                return await new LearningDraftStore(db).SubmitAsync(Candidate());
            }
            var receipts = await Task.WhenAll(Submit(), Submit());
            Assert.Single(receipts, r => r.Created);
            Assert.Equal(receipts[0].CandidateId, receipts[1].CandidateId);
            await using var check = new LearningDraftDb(options);
            var draft = await check.Candidates.SingleAsync();
            Assert.Equal(Candidate().Fingerprint, draft.Fingerprint);
            Assert.Equal('7', draft.Id.ToString("N")[12]);
            Assert.Equal("system", draft.CreatedBy);
            Assert.Equal(draft.CreatedAt, draft.UpdatedAt);
            Assert.Single(await check.Audit.ToListAsync());
            var probe = await new EngineeringReproductionStore(check).RunAsync(draft.Id, draft.Fingerprint);
            Assert.Equal(EngineeringProbeStatus.NotReproduced, probe.Status);
            Assert.Single(await check.EngineeringReproductions.ToListAsync());
            Assert.Equal(2, await check.Audit.CountAsync());
            var version = (await check.WorkerControls.AsNoTracking().SingleAsync()).Version;
            async Task<bool> Pause()
            {
                await using var db = new LearningDraftDb(options);
                return await new LearningWorkerControlStore(db).ChangeAsync(LearningWorkerRestriction.Paused, version);
            }
            var pauses = await Task.WhenAll(Pause(), Pause());
            Assert.Single(pauses, x => x);
            Assert.Equal(EngineeringProbeStatus.Closed,
                (await new EngineeringReproductionStore(check).RunAsync(draft.Id, draft.Fingerprint)).Status);
        }
        finally { await Execute(admin, $"DROP DATABASE {name} WITH (FORCE)"); }
    }

    [IsolatedPostgresFact]
    public async Task RSI_09_worker_reviewer_readonly_roles_are_separated_from_owner_and_each_other()
    {
        var port = int.Parse(Environment.GetEnvironmentVariable("AHAARLY_TEST_POSTGRES_PORT")!);
        var suffix = Guid.NewGuid().ToString("N");
        var name = "ahaarly_learning_" + suffix;
        var worker = "learn_w_" + suffix;
        var reviewer = "learn_r_" + suffix;
        var reader = "learn_v_" + suffix;
        var cs = new NpgsqlConnectionStringBuilder { Host = "127.0.0.1", Port = port,
            Username = "postgres", Database = "postgres", Pooling = false, Timeout = 5, CommandTimeout = 15 };
        await using var admin = new NpgsqlConnection(cs.ConnectionString);
        await admin.OpenAsync();
        await Execute(admin, $"CREATE DATABASE {name}");
        await Execute(admin, $"CREATE ROLE {worker} NOLOGIN; CREATE ROLE {reviewer} NOLOGIN; CREATE ROLE {reader} NOLOGIN");
        cs.Database = name;
        try
        {
            await using var owner = new NpgsqlConnection(cs.ConnectionString);
            await owner.OpenAsync();
            await LearningPostgresMigration.MigrateAsync(owner);
            await LearningPostgresMigration.GrantAsync(owner, worker, reviewer, reader);
            await LearningPostgresMigration.GrantAsync(owner, worker, reviewer, reader);
            async Task Denied(string sql)
            {
                var error = await Assert.ThrowsAsync<PostgresException>(() => Execute(owner, sql));
                Assert.Equal("42501", error.SqlState);
            }
            async Task<long> Privilege(string table, string action)
                => await Count(owner, $"SELECT CASE WHEN has_table_privilege('learning.{table}','{action}') THEN 1 ELSE 0 END");
            await Execute(owner, $"SET ROLE {worker}");
            Assert.Equal(1L, await Privilege("candidates", "INSERT"));
            Assert.Equal(1L, await Privilege("evaluations", "INSERT"));
            Assert.Equal(0L, await Privilege("review_decisions", "INSERT"));
            await Denied("DELETE FROM learning.candidates");
            await Denied("UPDATE learning.candidates SET \"Instruction\"='changed'");
            await Denied("CREATE TABLE learning.forbidden (id int)");
            await Denied("SELECT * FROM learning.schema_versions");
            await Execute(owner, "RESET ROLE");
            await Execute(owner, $"SET ROLE {reviewer}");
            Assert.Equal(1L, await Privilege("review_decisions", "INSERT"));
            Assert.Equal(0L, await Privilege("evaluations", "INSERT"));
            Assert.Equal(0L, await Privilege("engineering_reproductions", "INSERT"));
            await Denied("DELETE FROM learning.audit_entries");
            await Execute(owner, "RESET ROLE");
            await Execute(owner, $"SET ROLE {reader}");
            Assert.Equal(1L, await Privilege("candidates", "SELECT"));
            Assert.Equal(0L, await Privilege("candidates", "INSERT"));
            await Denied("UPDATE learning.worker_control SET \"Version\"=1");
            await Denied("CREATE TABLE public.forbidden (id int)");
            await Execute(owner, "RESET ROLE");
            Assert.Equal(2L, await Count(owner, "SELECT count(*) FROM learning.schema_versions"));
        }
        finally
        {
            await Execute(admin, $"DROP DATABASE {name} WITH (FORCE)");
            await Execute(admin, $"DROP ROLE {worker}, {reviewer}, {reader}");
        }
    }

    [IsolatedPostgresFact]
    public async Task RSI_09_11_worker_cycle_runs_under_a_real_restricted_postgres_login()
    {
        var port = int.Parse(Environment.GetEnvironmentVariable("AHAARLY_TEST_POSTGRES_PORT")!);
        var suffix = Guid.NewGuid().ToString("N");
        var name = "ahaarly_learning_" + suffix;
        var worker = "learn_w_" + suffix;
        var reviewer = "learn_r_" + suffix;
        var reader = "learn_v_" + suffix;
        var login = "learn_login_" + suffix;
        var cs = new NpgsqlConnectionStringBuilder { Host = "127.0.0.1", Port = port,
            Username = "postgres", Database = "postgres", Pooling = false, Timeout = 5, CommandTimeout = 15 };
        await using var admin = new NpgsqlConnection(cs.ConnectionString);
        await admin.OpenAsync();
        await Execute(admin, $"CREATE DATABASE {name}");
        await Execute(admin, $"CREATE ROLE {worker} NOLOGIN; CREATE ROLE {reviewer} NOLOGIN; CREATE ROLE {reader} NOLOGIN; CREATE ROLE {login} LOGIN IN ROLE {worker}");
        cs.Database = name;
        try
        {
            await using var owner = new NpgsqlConnection(cs.ConnectionString);
            await owner.OpenAsync();
            await LearningPostgresMigration.MigrateAsync(owner);
            await LearningPostgresMigration.GrantAsync(owner, worker, reviewer, reader);
            Assert.False(await ControlledLearningWorker.RestrictedAsync(owner, default));
            var version = new LearningBaseVersion(new DateOnly(2026, 12, 12), 2, 1);
            var candidate = LearningCandidate.Create(LearningSkill.FoodProposal, LearningTrigger.MissingInput,
                version, LearningEvidence.Synthetic(SyntheticFixture.MissingServing));
            Guid id;
            await using (var db = new LearningDraftDb(new DbContextOptionsBuilder<LearningDraftDb>()
                .UseNpgsql(cs.ConnectionString).Options))
                id = (await new LearningDraftStore(db).SubmitAsync(candidate)).CandidateId;
            cs.Username = login;
            await using var restricted = new NpgsqlConnection(cs.ConnectionString);
            await restricted.OpenAsync();
            Assert.True(await ControlledLearningWorker.RestrictedAsync(restricted, default));
            var plan = new LearningWorkerPlan(version, new[] { id }, new(2, 1, 0.01m, 20000, 1000), 10000, 1000);
            var evaluator = new LearningSandboxEvaluator(version);
            var options = new DbContextOptionsBuilder<LearningDraftDb>().UseNpgsql(restricted).Options;
            await using (var db = new LearningDraftDb(options))
            {
                var receipt = await LearningWorkerCycle.RunAsync(db, plan, id, evaluator,
                    () => LearningWorkerMode.Enabled, default);
                Assert.NotNull(receipt);
                Assert.Equal(EvaluationBlock.InsufficientImprovement, receipt!.Eligibility.Block);
            }
            await using (var db = new LearningDraftDb(options))
            {
                Assert.Null(await LearningWorkerCycle.RunAsync(db, plan, id, evaluator,
                    () => LearningWorkerMode.Enabled, default));
                var row = await db.Checkpoints.SingleAsync();
                Assert.Equal(LearningJobState.Completed, row.State);
                Assert.Equal(1, row.Attempts);
                Assert.True((await db.Evaluations.SingleAsync()).OfflineOnly);
                Assert.Empty(await db.ReviewDecisions.ToListAsync());
            }
        }
        finally
        {
            await Execute(admin, $"DROP DATABASE {name} WITH (FORCE)");
            await Execute(admin, $"DROP ROLE {login}, {worker}, {reviewer}, {reader}");
        }
    }

    [IsolatedPostgresFact]
    public async Task RSI_09_13_15_reviewer_login_records_bound_decisions_and_inactive_lineage()
    {
        var port = int.Parse(Environment.GetEnvironmentVariable("AHAARLY_TEST_POSTGRES_PORT")!);
        var suffix = Guid.NewGuid().ToString("N");
        var name = "ahaarly_learning_" + suffix;
        var worker = "learn_w_" + suffix;
        var reviewer = "learn_r_" + suffix;
        var reader = "learn_v_" + suffix;
        var login = "learn_rl_" + suffix;
        var workerLogin = "learn_wl_" + suffix;
        var readerLogin = "learn_vl_" + suffix;
        var mixedLogin = "learn_ml_" + suffix;
        var cs = new NpgsqlConnectionStringBuilder { Host = "127.0.0.1", Port = port,
            Username = "postgres", Database = "postgres", Pooling = false, Timeout = 5, CommandTimeout = 15 };
        await using var admin = new NpgsqlConnection(cs.ConnectionString);
        await admin.OpenAsync();
        await Execute(admin, $"CREATE DATABASE {name}");
        await Execute(admin, $"CREATE ROLE {worker} NOLOGIN; CREATE ROLE {reviewer} NOLOGIN; CREATE ROLE {reader} NOLOGIN; " +
            $"CREATE ROLE {login} LOGIN IN ROLE {reviewer}; CREATE ROLE {workerLogin} LOGIN IN ROLE {worker}; " +
            $"CREATE ROLE {readerLogin} LOGIN IN ROLE {reader}; CREATE ROLE {mixedLogin} LOGIN IN ROLE {reviewer}, {worker}");
        cs.Database = name;
        try
        {
            await using var owner = new NpgsqlConnection(cs.ConnectionString);
            await owner.OpenAsync();
            await LearningPostgresMigration.MigrateAsync(owner);
            await LearningPostgresMigration.GrantAsync(owner, worker, reviewer, reader);
            Assert.False(await LearningReviewerConnection.RestrictedAsync(owner, default));
            string Connection(string role) => new NpgsqlConnectionStringBuilder(cs.ConnectionString)
                { Username = role }.ConnectionString;
            async Task CheckRole(string role, bool permitted, string? denied = null)
            {
                await using var conn = new NpgsqlConnection(Connection(role));
                await conn.OpenAsync();
                Assert.Equal(permitted, await LearningReviewerConnection.RestrictedAsync(conn, default));
                if (denied is not null)
                {
                    var error = await Assert.ThrowsAsync<PostgresException>(() => Execute(conn, denied));
                    Assert.Equal("42501", error.SqlState);
                }
            }
            await CheckRole(workerLogin, false, "INSERT INTO learning.review_decisions SELECT * FROM learning.review_decisions WHERE false");
            await CheckRole(readerLogin, false, "INSERT INTO learning.review_decisions SELECT * FROM learning.review_decisions WHERE false");
            await CheckRole(mixedLogin, false);
            await CheckRole(login, true, "INSERT INTO learning.evaluations SELECT * FROM learning.evaluations WHERE false");
            await CheckRole(login, true, "INSERT INTO learning.evidence_windows SELECT * FROM learning.evidence_windows WHERE false");
            await CheckRole(login, true, "INSERT INTO learning.engineering_reproductions SELECT * FROM learning.engineering_reproductions WHERE false");

            LearningCandidate Draft(int revision, EngineeringDefectCode code = EngineeringDefectCode.BackendResponseContractMismatch)
                => LearningCandidate.Create(LearningSkill.MyFoodEditor, LearningTrigger.SuspectedDefect,
                    new(new DateOnly(2026, 12, 12), revision, 1), LearningEvidence.Aggregate(30, 3), code);
            var workerOptions = new DbContextOptionsBuilder<LearningDraftDb>().UseNpgsql(Connection(workerLogin)).Options;
            var reviewerOptions = new DbContextOptionsBuilder<LearningDraftDb>().UseNpgsql(Connection(login)).Options;
            var first = Draft(1);
            var other = Draft(3);
            Guid id, rejectId;
            await using (var db = new LearningDraftDb(workerOptions))
            {
                id = (await new LearningDraftStore(db).SubmitAsync(first)).CandidateId;
                rejectId = (await new LearningDraftStore(db).SubmitAsync(other)).CandidateId;
            }
            await using (var db = new LearningDraftDb(reviewerOptions))
            {
                Assert.True(await LearningReviewerConnection.CanReviewAsync(db, default));
                var review = new LearningReviewStore(db);
                Assert.Equal(2, (await review.QueueAsync(1, default)).Length);
                Assert.False(await review.RecordAsync(id, first.Fingerprint, 2, null, "fixture-reviewer",
                    LearningReviewAction.RequestChanges, LearningReviewReason.InsufficientEvidence, default));
                Assert.False(await review.RecordAsync(id, first.Fingerprint, 1, null, "fixture-reviewer",
                    (LearningReviewAction)3, LearningReviewReason.InsufficientEvidence, default));
                Assert.Empty(await db.ReviewDecisions.ToListAsync());
                // The review receipt and governance fence must roll back together.
                var before = (await db.WorkerControls.AsNoTracking().SingleAsync()).Version;
                await using (var tx = await db.Database.BeginTransactionAsync())
                {
                    Assert.True(await review.RecordAsync(id, first.Fingerprint, 1, null, "fixture-reviewer",
                        LearningReviewAction.RequestChanges, LearningReviewReason.InsufficientEvidence, default));
                    await tx.RollbackAsync();
                }
                db.ChangeTracker.Clear();
                Assert.Empty(await db.ReviewDecisions.ToListAsync());
                Assert.Equal(before, (await db.WorkerControls.AsNoTracking().SingleAsync()).Version);
            }
            async Task<bool> Decide(Guid candidateId, string fingerprint, LearningReviewAction action)
            {
                await using var db = new LearningDraftDb(reviewerOptions);
                Assert.True(await LearningReviewerConnection.CanReviewAsync(db, default));
                return await new LearningReviewStore(db).RecordAsync(candidateId, fingerprint, 1, null,
                    "fixture-reviewer", action, LearningReviewReason.InsufficientEvidence, default);
            }
            var race = await Task.WhenAll(Decide(id, first.Fingerprint, LearningReviewAction.RequestChanges),
                Decide(id, first.Fingerprint, LearningReviewAction.RequestChanges));
            Assert.Single(race, result => result);
            Assert.True(await Decide(rejectId, other.Fingerprint, LearningReviewAction.Reject));
            await using (var db = new LearningDraftDb(reviewerOptions))
            {
                Assert.True(await LearningReviewerConnection.CanReviewAsync(db, default));
                var review = new LearningReviewStore(db);
                var old = (await review.DetailAsync(id, default))!;
                Assert.Equal(LearningLifecycle.ChangesRequested, old.Lifecycle);
                var decision = Assert.IsType<LearningReviewDecision>(old.Decision);
                Assert.Equal("fixture-reviewer", decision.Actor);
                Assert.Equal(first.Fingerprint, decision.Fingerprint);
                Assert.Equal(1, decision.CandidateVersion);
                var revisions = new LearningRevisionStore(db);
                Assert.Null(await revisions.CreateSuccessorAsync(id, first.Fingerprint, 1, decision.Id,
                    Draft(2, EngineeringDefectCode.ToolContractMismatch), "fixture-reviewer"));
                var successor = await revisions.CreateSuccessorAsync(id, first.Fingerprint, 1, decision.Id,
                    Draft(2), "fixture-reviewer") ?? throw new InvalidOperationException("Missing successor.");
                Assert.Null(await revisions.CreateSuccessorAsync(id, first.Fingerprint, 1, decision.Id,
                    Draft(4), "fixture-reviewer"));
                Assert.Equal(successor, (await review.DetailAsync(id, default))!.SuccessorId);
                var next = (await review.DetailAsync(successor, default))!;
                Assert.Equal(id, next.PredecessorId);
                Assert.Equal(LearningLifecycle.EngineeringInvestigation, next.Lifecycle);
                Assert.Null(next.Decision);
                Assert.Null(next.Evaluation);
                var rejected = (await review.DetailAsync(rejectId, default))!;
                Assert.Equal(LearningLifecycle.Rejected, rejected.Lifecycle);
                Assert.Null(await revisions.CreateSuccessorAsync(rejectId, other.Fingerprint, 1,
                    rejected.Decision!.Id, Draft(4), "fixture-reviewer"));
                Assert.Equal(2, await db.ReviewDecisions.CountAsync());
                Assert.Single(await db.RevisionLinks.ToListAsync());
                Assert.Equal(3, await db.Audit.CountAsync());
                Assert.Empty(await db.Evaluations.ToListAsync());
                Assert.Empty(await db.EvidenceWindows.ToListAsync());
            }
        }
        finally
        {
            await Execute(admin, $"DROP DATABASE {name} WITH (FORCE)");
            await Execute(admin, $"DROP ROLE {login}, {workerLogin}, {readerLogin}, {mixedLogin}, {worker}, {reviewer}, {reader}");
        }
    }

}
