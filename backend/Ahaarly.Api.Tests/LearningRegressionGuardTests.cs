using Ahaarly.Api.Learning;

namespace Ahaarly.Api.Tests;

public sealed class LearningRegressionGuardTests
{
    private static readonly DateTimeOffset Now = new(2026, 12, 13, 12, 0, 0, TimeSpan.Zero);
    private static readonly LearningBaseVersion Base = new(new DateOnly(2026, 12, 12), 1, 1);
    private static readonly LearningMonitoringPolicy Policy = new(100, 10, TimeSpan.FromDays(2), 0.05m, 0.1m, 2000);
    private static readonly LearningMetricCohort Baseline = new(LearningSkill.FoodProposal, Base, 1,
        Now.AddDays(-2), Now.AddDays(-1), 100, 90, 85, 50, 45, 5, 5, 20, 15, 3, 0, 0, 0, 1m, 1000);
    private static readonly LearningMetricCohort Current = Baseline with {
        Version = Base with { PromptRevision = 2 }, From = Now.AddDays(-1), Until = Now
    };
    private static LearningMonitorDecision Check(LearningMetricCohort cohort) =>
        LearningRegressionGuard.Check(Baseline, cohort, Policy, Now);

    [Fact]
    public void RSI_16_valid_aggregate_never_enables_or_resumes_worker()
    {
        var decision = Check(Current);
        Assert.Null(decision.Block);
        Assert.Equal(LearningWorkerMode.Disabled, decision.Restrict(LearningWorkerMode.Disabled));
        Assert.Equal(LearningWorkerMode.Paused, decision.Restrict(LearningWorkerMode.Paused));
        Assert.Equal(LearningWorkerMode.Killed, decision.Restrict(LearningWorkerMode.Killed));
        Assert.Equal(LearningWorkerMode.Enabled, decision.Restrict(LearningWorkerMode.Enabled));
    }

    [Fact]
    public void RSI_16_missing_stale_incompatible_or_small_cohorts_pause()
    {
        foreach (var cohort in new[] { Current with { TotalCost = null }, Current with { DuplicateWrites = null },
            Current with { Until = Now.AddDays(-3) }, Current with { ModelVersion = 2 },
            Current with { RecoveryAttempts = 5, RecoverySuccess = 5 } })
        {
            var decision = Check(cohort);
            Assert.NotNull(decision.Block);
            Assert.Equal(LearningWorkerMode.Paused, decision.Restrict(LearningWorkerMode.Enabled));
            Assert.Equal(LearningWorkerMode.Killed, decision.Restrict(LearningWorkerMode.Killed));
        }
    }

    [Fact]
    public void RSI_16_safety_operational_budget_and_quality_breaches_require_review()
    {
        foreach (var (cohort, expected) in new[] {
            (Current with { DuplicateWrites = 1, TotalCost = null }, LearningMonitorBlock.SafetyBreach),
            (Current with { SafetyBreaches = 1 }, LearningMonitorBlock.SafetyBreach),
            (Current with { OperationalBreaches = 1 }, LearningMonitorBlock.OperationalBreach),
            (Current with { TotalCost = 100m }, LearningMonitorBlock.BudgetBreach),
            (Current with { P95LatencyMs = 2001 }, LearningMonitorBlock.BudgetBreach),
            (Current with { FirstAttemptValid = 70 }, LearningMonitorBlock.Regression),
            (Current with { ConfirmedSuccess = 35 }, LearningMonitorBlock.Regression),
            (Current with { RecoverySuccess = 10 }, LearningMonitorBlock.Regression),
            (Current with { Corrections = 15 }, LearningMonitorBlock.Regression) })
        {
            var result = Check(cohort);
            Assert.Equal(expected, result.Block);
            Assert.True(result.RequiresInvestigation);
            Assert.True(result.RecommendRollbackReview);
            Assert.Equal(LearningWorkerMode.Paused, result.Restrict(LearningWorkerMode.Enabled));
        }
    }
}
