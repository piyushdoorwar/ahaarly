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
}
