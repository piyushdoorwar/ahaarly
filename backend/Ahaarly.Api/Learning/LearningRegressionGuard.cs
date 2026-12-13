namespace Ahaarly.Api.Learning;

// RSI-16: aggregate-only policy foundation, not a release registry or worker.
// Cohorts must be produced by a trusted, independent monitoring adapter.
internal readonly record struct LearningMetricCohort(
    LearningSkill Skill, LearningBaseVersion Version, int ModelVersion,
    DateTimeOffset From, DateTimeOffset Until, long Tasks, long? SuccessfulTasks,
    long? FirstAttemptValid, long? ConfirmedAttempts, long? ConfirmedSuccess,
    long? ValidationFailures, long? Corrections, long? RecoveryAttempts, long? RecoverySuccess,
    long? RepeatedFailures, long? DuplicateWrites, long? SafetyBreaches,
    long? OperationalBreaches, decimal? TotalCost, long? P95LatencyMs)
{
    private bool CountInRange(long? count) => count is null || count >= 0 && count <= Tasks;
    internal bool Complete => SuccessfulTasks.HasValue && FirstAttemptValid.HasValue &&
        ConfirmedAttempts.HasValue && ConfirmedSuccess.HasValue && ValidationFailures.HasValue &&
        Corrections.HasValue && RecoveryAttempts.HasValue && RecoverySuccess.HasValue &&
        RepeatedFailures.HasValue && DuplicateWrites.HasValue && SafetyBreaches.HasValue &&
        OperationalBreaches.HasValue && TotalCost.HasValue && P95LatencyMs.HasValue;
    internal bool Valid =>
        Enum.IsDefined(Skill) && Version.Valid && ModelVersion > 0 && From < Until &&
        Tasks > 0 && Tasks <= 1000000000 &&
        new long?[] { SuccessfulTasks, FirstAttemptValid, ConfirmedAttempts, ValidationFailures,
            Corrections, RecoveryAttempts, RepeatedFailures }.All(CountInRange) &&
        (ConfirmedSuccess is null || ConfirmedAttempts is not null && ConfirmedSuccess >= 0 && ConfirmedSuccess <= ConfirmedAttempts) &&
        (RecoverySuccess is null || RecoveryAttempts is not null && RecoverySuccess >= 0 && RecoverySuccess <= RecoveryAttempts) &&
        (DuplicateWrites is null or >= 0) && (SafetyBreaches is null or >= 0) &&
        (OperationalBreaches is null or >= 0) && (TotalCost is null or >= 0) && (P95LatencyMs is null or >= 0);
}

internal readonly record struct LearningMonitoringPolicy(
    long MinimumTasks, long MinimumSubgroup, TimeSpan MaximumAge,
    decimal MaximumRateRegression, decimal MaximumCostPerSuccess, long MaximumP95LatencyMs)
{
    internal bool Valid => MinimumTasks > 0 && MinimumSubgroup > 0 && MinimumSubgroup <= MinimumTasks &&
        MaximumAge > TimeSpan.Zero && MaximumRateRegression is >= 0 and <= 1 &&
        MaximumCostPerSuccess > 0 && MaximumP95LatencyMs > 0;
}

internal enum LearningMonitorBlock
{
    InvalidPolicy = 1, MissingOrInvalidEvidence, IncompatibleOrStale, InsufficientSamples,
    SafetyBreach, OperationalBreach, BudgetBreach, Regression
}
internal readonly record struct LearningMonitorDecision(LearningMonitorBlock? Block)
{
    // No decision grants approval or enables a disabled/paused/killed worker.
    internal LearningWorkerMode Restrict(LearningWorkerMode mode) => mode switch
    {
        LearningWorkerMode.Enabled when Block is not null => LearningWorkerMode.Paused,
        LearningWorkerMode.Enabled or LearningWorkerMode.Paused or LearningWorkerMode.Killed => mode,
        _ => LearningWorkerMode.Disabled
    };
    internal bool RequiresInvestigation => Block is not null;
    internal bool RecommendRollbackReview => Block is LearningMonitorBlock.SafetyBreach or
        LearningMonitorBlock.OperationalBreach or LearningMonitorBlock.BudgetBreach or LearningMonitorBlock.Regression;
}

internal static class LearningRegressionGuard
{
    internal static LearningMonitorDecision Check(LearningMetricCohort baseline, LearningMetricCohort current,
        LearningMonitoringPolicy policy, DateTimeOffset now)
    {
        if (!policy.Valid) return new(LearningMonitorBlock.InvalidPolicy);
        // Known hard incidents are actionable even when the remaining telemetry is incomplete.
        if (current.DuplicateWrites > 0 || current.SafetyBreaches > 0) return new(LearningMonitorBlock.SafetyBreach);
        if (current.OperationalBreaches > 0) return new(LearningMonitorBlock.OperationalBreach);
        if (!baseline.Valid || !current.Valid || !baseline.Complete || !current.Complete)
            return new(LearningMonitorBlock.MissingOrInvalidEvidence);
        if (baseline.Skill != current.Skill || baseline.ModelVersion != current.ModelVersion ||
            baseline.Version == current.Version || baseline.Until > current.From || current.Until > now ||
            now - current.Until > policy.MaximumAge)
            return new(LearningMonitorBlock.IncompatibleOrStale);
        if (current.SuccessfulTasks == 0 || current.TotalCost!.Value / current.SuccessfulTasks!.Value > policy.MaximumCostPerSuccess ||
            current.P95LatencyMs > policy.MaximumP95LatencyMs)
            return new(LearningMonitorBlock.BudgetBreach);
        if (baseline.Tasks < policy.MinimumTasks || current.Tasks < policy.MinimumTasks ||
            baseline.ConfirmedAttempts < policy.MinimumSubgroup || current.ConfirmedAttempts < policy.MinimumSubgroup ||
            baseline.RecoveryAttempts < policy.MinimumSubgroup || current.RecoveryAttempts < policy.MinimumSubgroup)
            return new(LearningMonitorBlock.InsufficientSamples);

        static decimal Rate(long? numerator, long denominator) => (decimal)numerator!.Value / denominator;
        bool Lower(long? before, long beforeN, long? after, long afterN) =>
            Rate(before, beforeN) - Rate(after, afterN) > policy.MaximumRateRegression;
        bool Higher(long? before, long? after) => Lower(after, current.Tasks, before, baseline.Tasks);
        if (Lower(baseline.SuccessfulTasks, baseline.Tasks, current.SuccessfulTasks, current.Tasks) ||
            Lower(baseline.FirstAttemptValid, baseline.Tasks, current.FirstAttemptValid, current.Tasks) ||
            Lower(baseline.ConfirmedSuccess, baseline.ConfirmedAttempts!.Value, current.ConfirmedSuccess, current.ConfirmedAttempts!.Value) ||
            Lower(baseline.RecoverySuccess, baseline.RecoveryAttempts!.Value, current.RecoverySuccess, current.RecoveryAttempts!.Value) ||
            Higher(baseline.ValidationFailures, current.ValidationFailures) ||
            Higher(baseline.Corrections, current.Corrections) || Higher(baseline.RepeatedFailures, current.RepeatedFailures))
            return new(LearningMonitorBlock.Regression);
        return new(null);
    }
}
