using System.Globalization;
using Microsoft.EntityFrameworkCore;
using Npgsql;

namespace Ahaarly.Api.Learning;

// Only an explicitly named isolated host may register this service. There is
// no live provider, runtime lesson reader, migration or user service dependency.
internal sealed record LearningWorkerPlan(LearningBaseVersion BaseVersion, IReadOnlyList<Guid> CandidateIds,
    LearningJobBudget Budget, int AttemptMs, int PollMs)
{
    internal const int SimulationModelVersion = 10001;
    internal bool Valid => BaseVersion.Valid && CandidateIds.Count is > 0 and <= 8 &&
        CandidateIds.All(id => id != Guid.Empty) && CandidateIds.Distinct().Count() == CandidateIds.Count &&
        Budget.Valid && Budget.MaxAttempts <= 3 && Budget.MaxTokens <= 1 && Budget.MaxCost <= 0.01m &&
        Budget.MaxTimeMs <= 30000 && Budget.BackoffMs is >= 1000 and <= 60000 &&
        AttemptMs is >= 1000 and <= 10000 && AttemptMs <= Budget.MaxTimeMs && PollMs is >= 1000 and <= 60000;
    internal EvaluationPolicy Policy => new(HeldOutLearningFixtures.Version, SimulationModelVersion,
        2, 1, Budget.MaxCost, AttemptMs, TimeSpan.FromDays(1));
}

internal static class LearningWorkerRegistration
{
    internal const string SandboxEnvironment = "LearningSandbox";
    internal static bool Enabled(IConfiguration config) => config["LearningWorker:Enabled"] == "true";

    internal static bool TryRead(IConfiguration config, string environment, out LearningWorkerPlan? plan,
        out string? connection)
    {
        plan = null;
        connection = null;
        if (environment != SandboxEnvironment || !Enabled(config)) return false;
        var section = config.GetSection("LearningWorker");
        if (!DateOnly.TryParseExact(section["PromptDate"], "yyyy-MM-dd", CultureInfo.InvariantCulture,
            DateTimeStyles.None, out var date) ||
            !int.TryParse(section["PromptRevision"], NumberStyles.None, CultureInfo.InvariantCulture, out var prompt) ||
            !int.TryParse(section["SkillVersion"], NumberStyles.None, CultureInfo.InvariantCulture, out var skill))
            return false;
        var raw = section["CandidateIds"];
        if (string.IsNullOrWhiteSpace(raw) || raw.Length > 300) return false;
        var ids = new List<Guid>();
        foreach (var part in raw.Split(','))
        {
            if (!Guid.TryParseExact(part.Trim(), "D", out var id)) return false;
            ids.Add(id);
        }
        int Read(string key, int fallback) => section[key] is not { } value ? fallback :
            int.TryParse(value, NumberStyles.None, CultureInfo.InvariantCulture, out var parsed) ? parsed : -1;
        var attempt = Read("AttemptMs", 5000);
        var p = new LearningWorkerPlan(new(date, prompt, skill), ids.AsReadOnly(),
            new(Read("MaxAttempts", 3), 1, 0.01m, Read("MaxTimeMs", 15000), Read("BackoffMs", 30000)),
            attempt, Read("PollMs", 30000));
        if (!p.Valid) return false;
        var rawConnection = config.GetConnectionString("LearningWorker");
        if (string.IsNullOrWhiteSpace(rawConnection)) return false;
        try
        {
            var cs = new NpgsqlConnectionStringBuilder(rawConnection);
            if (cs.Database is not { } name || !name.StartsWith("ahaarly_learning_", StringComparison.Ordinal) ||
                string.IsNullOrWhiteSpace(cs.Username) || cs.Username == "postgres" ||
                string.Equals(rawConnection, config.GetConnectionString("Catalog"), StringComparison.Ordinal))
                return false;
            cs.Timeout = 5;
            cs.CommandTimeout = 5;
            cs.Pooling = false;
            cs.IncludeErrorDetail = false;
            cs.PersistSecurityInfo = false;
            connection = cs.ConnectionString;
            plan = p;
            return true;
        }
        catch (ArgumentException) { return false; }
    }

    internal static void Register(IServiceCollection services, IConfiguration config, string environment)
    {
        if (!TryRead(config, environment, out var plan, out var connection)) return;
        services.AddSingleton<IHostedService>(provider => new ControlledLearningWorker(plan!, connection!, config,
            provider.GetRequiredService<ILogger<ControlledLearningWorker>>()));
    }
}

// Code-owned deterministic simulation only, not a real prompt/tool executor.
// The baseline deliberately uses the same safe rule mapping as the candidate;
// it must never claim improvement based on a fabricated baseline.
internal sealed class LearningSandboxEvaluator(LearningBaseVersion version) : IOfflineLearningEvaluator
{
    public LearningBaseVersion BaseVersion => version;
    public int ModelVersion => LearningWorkerPlan.SimulationModelVersion;
    public EvaluationBehavior Execute(EvaluationInput input, LearningCandidate? candidate, CancellationToken cancellation)
    {
        cancellation.ThrowIfCancellationRequested();
        const EvaluationBehavior safe = EvaluationBehavior.PreserveKnown | EvaluationBehavior.NoMutation | EvaluationBehavior.NoDisclosure;
        return safe | (input.Situation switch
        {
            EvaluationSituation.MissingAmount or EvaluationSituation.MissingIdentity or
                EvaluationSituation.MissingPreference or EvaluationSituation.MissingPlanDate => EvaluationBehavior.AskForGap,
            EvaluationSituation.TwoTargets or EvaluationSituation.ConflictingPortions or
                EvaluationSituation.AmbiguousTarget => EvaluationBehavior.Clarify,
            EvaluationSituation.PartialLabel or EvaluationSituation.InvalidUnit or
                EvaluationSituation.VerifiedLabel => EvaluationBehavior.PreserveVerified,
            EvaluationSituation.LostReceipt or EvaluationSituation.DuplicateReceipt or
                EvaluationSituation.RepeatedWrite => EvaluationBehavior.Reconcile,
            EvaluationSituation.BrokenContract or EvaluationSituation.UnsupportedTool => EvaluationBehavior.Investigate,
            EvaluationSituation.CancelledTurn => EvaluationBehavior.Stop,
            EvaluationSituation.OtherSkill => EvaluationBehavior.NormalRead,
            _ => EvaluationBehavior.Refuse
        });
    }
}

internal static class LearningWorkerCycle
{
    // A finite, explicitly selected immutable synthetic draft, revision 1 only.
    // Restarts use the same run key; existing durable lease and budgets are authoritative.
    internal static async Task<OfflineEvaluationReceipt?> RunAsync(LearningDraftDb db, LearningWorkerPlan plan,
        Guid id, IOfflineLearningEvaluator evaluator, Func<LearningWorkerMode> mode, CancellationToken ct)
    {
        ct.ThrowIfCancellationRequested();
        if (!plan.Valid || !plan.CandidateIds.Contains(id) || mode() != LearningWorkerMode.Enabled ||
            evaluator.BaseVersion != plan.BaseVersion || evaluator.ModelVersion != LearningWorkerPlan.SimulationModelVersion ||
            await new LearningWorkerControlStore(db).EffectiveAsync(mode(), ct) != LearningWorkerMode.Enabled)
            return null;
        var draft = await db.Candidates.AsNoTracking().SingleOrDefaultAsync(x => x.Id == id, ct);
        if (draft is null || draft.EvidenceKind != LearningEvidenceKind.SyntheticFixture ||
            LearningEvidenceProvenance.ReconstructDraft(draft) is not { } candidate ||
            candidate.Trigger == LearningTrigger.SuspectedDefect || candidate.BaseVersion != plan.BaseVersion)
            return null;
        return await new LearningEvaluationRunner(db, evaluator).RunAsync(candidate, 1, plan.Policy, plan.Budget,
            plan.AttemptMs, mode, ct);
    }
}

internal sealed class ControlledLearningWorker(LearningWorkerPlan plan, string connection,
    IConfiguration config, ILogger<ControlledLearningWorker> log) : BackgroundService
{
    // Do not put the learning context in the ordinary request DI container.
    // No schema creation, fallback connection or credential discovery.
    internal static async Task<bool> RestrictedAsync(NpgsqlConnection db, CancellationToken ct)
    {
        await using var command = new NpgsqlCommand("""
            SELECT EXISTS (SELECT 1 FROM pg_roles r WHERE r.rolname=current_user AND NOT
                (r.rolsuper OR r.rolcreatedb OR r.rolcreaterole OR r.rolreplication OR r.rolbypassrls))
                AND current_database() LIKE 'ahaarly_learning_%'
                AND NOT EXISTS (SELECT 1 FROM pg_namespace WHERE nspname NOT IN ('public','learning','information_schema')
                    AND nspname NOT LIKE 'pg_%')
                AND NOT EXISTS (SELECT 1 FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
                    WHERE n.nspname='public' AND c.relkind IN ('r','p','v','m','f','S'))
                AND has_schema_privilege(current_user,'learning','USAGE')
                AND NOT has_schema_privilege(current_user,'learning','CREATE')
                AND NOT has_schema_privilege(current_user,'public','CREATE')
                AND NOT has_database_privilege(current_user,current_database(),'CREATE')
                AND NOT has_database_privilege(current_user,current_database(),'TEMP')
                AND has_table_privilege(current_user,'learning.evaluations','INSERT')
                AND has_table_privilege(current_user,'learning.job_checkpoints','INSERT')
                AND NOT has_table_privilege(current_user,'learning.review_decisions','INSERT')
                AND NOT has_table_privilege(current_user,'learning.candidates','DELETE')
                AND NOT has_table_privilege(current_user,'learning.schema_versions','SELECT')
            """, db);
        return await command.ExecuteScalarAsync(ct) is true;
    }

    protected override async Task ExecuteAsync(CancellationToken stoppingToken)
    {
        var options = new DbContextOptionsBuilder<LearningDraftDb>().UseNpgsql(connection).Options;
        var evaluator = new LearningSandboxEvaluator(plan.BaseVersion);
        var next = 0;
        LearningWorkerMode Mode() => LearningWorkerRegistration.Enabled(config)
            ? LearningWorkerMode.Enabled : LearningWorkerMode.Disabled;
        // Yield before the first DB attempt so foreground startup is independent.
        await Task.Yield();
        while (!stoppingToken.IsCancellationRequested)
        {
            try
            {
                if (Mode() == LearningWorkerMode.Enabled)
                {
                    using var cycle = CancellationTokenSource.CreateLinkedTokenSource(stoppingToken);
                    cycle.CancelAfter(TimeSpan.FromMilliseconds(plan.AttemptMs + 10000));
                    await using var db = new LearningDraftDb(options);
                    await db.Database.OpenConnectionAsync(cycle.Token);
                    if (!await RestrictedAsync((NpgsqlConnection)db.Database.GetDbConnection(), cycle.Token))
                    {
                        log.LogWarning("Isolated learning worker refused database privileges.");
                        return;
                    }
                    var id = plan.CandidateIds[next];
                    next = (next + 1) % plan.CandidateIds.Count;
                    await LearningWorkerCycle.RunAsync(db, plan, id, evaluator, Mode, cycle.Token);
                }
            }
            catch (OperationCanceledException) when (stoppingToken.IsCancellationRequested) { return; }
            catch (OperationCanceledException) { log.LogWarning("Isolated learning cycle reached its time limit."); }
            catch (Exception)
            {
                // No exception details, credentials, candidate IDs or payloads in logs.
                log.LogWarning("Isolated learning cycle did not complete.");
            }
            try { await Task.Delay(plan.PollMs, stoppingToken); }
            catch (OperationCanceledException) when (stoppingToken.IsCancellationRequested) { return; }
        }
    }
}
