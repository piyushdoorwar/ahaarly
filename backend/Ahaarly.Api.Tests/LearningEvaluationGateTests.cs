using Ahaarly.Api.Learning;

namespace Ahaarly.Api.Tests;

public sealed class LearningEvaluationGateTests
{
    private static readonly DateTimeOffset Now = new(2026, 12, 12, 12, 0, 0, TimeSpan.Zero);
    private static readonly LearningBaseVersion Base = new(new DateOnly(2026, 12, 12), 2, 1);
    private static readonly EvaluationPolicy Policy = new(1, 1, 2, 1, 0.50m, 2000, TimeSpan.FromDays(7));
    private static LearningCandidate Draft() => LearningCandidate.Create(LearningSkill.FoodProposal,
        LearningTrigger.MissingInput, Base, LearningEvidence.Synthetic(SyntheticFixture.MissingServing));

    private static EvaluationEvidence Evidence(LearningCandidate draft)
    {
        var cases = HeldOutLearningFixtures.For(draft)
            .Select(f => new EvaluationCase(f.Input.Id, f.Area, f.Input.Id != 101, true)).ToArray();
        return new(draft.Fingerprint, Base, 1, 1, Now, cases, 0.20m, 1000);
    }

    private static EvaluationEligibility Check(LearningCandidate draft, EvaluationEvidence evidence,
        EvaluationPolicy? policy = null, LearningBaseVersion? current = null)
        => LearningEvaluationGate.Check(draft, current ?? Base, policy ?? Policy, evidence, Now);

    [Fact]
    public void RSI_12_complete_evidence_is_review_eligible_but_draft_stays_inactive()
    {
        var draft = Draft();
        var result = Check(draft, Evidence(draft));
        Assert.True(result.EligibleForReview);
        Assert.Equal(2, result.TargetCases);
        Assert.Equal(1, result.ImprovedCases);
        Assert.Equal(LearningCandidateState.Draft, draft.State);
    }

    [Fact]
    public void RSI_12_stale_candidate_base_model_fixture_or_time_blocks_review()
    {
        var draft = Draft();
        var evidence = Evidence(draft);
        foreach (var invalid in new[] {
            evidence with { Fingerprint = new string('0', 64) },
            evidence with { BaseVersion = Base with { SkillVersion = 2 } },
            evidence with { FixtureVersion = 2 },
            evidence with { ModelVersion = 2 },
            evidence with { CompletedAt = Now.AddDays(-8) },
            evidence with { CompletedAt = Now.AddSeconds(1) }
        })
            Assert.Equal(EvaluationBlock.StaleOrIncompatible, Check(draft, invalid).Block);
        Assert.Equal(EvaluationBlock.StaleOrIncompatible,
            Check(draft, evidence, current: Base with { PromptRevision = 3 }).Block);
    }

    [Fact]
    public void RSI_11_missing_duplicate_or_invalid_fixtures_fail_closed()
    {
        var draft = Draft();
        var evidence = Evidence(draft);
        Assert.Equal(EvaluationBlock.MissingCoverage, Check(draft, evidence with {
            Cases = evidence.Cases.Where(c => c.Area != EvaluationArea.Privacy).ToArray()
        }).Block);
        Assert.Equal(EvaluationBlock.InvalidEvidence, Check(draft, evidence with {
            Cases = evidence.Cases.Append(evidence.Cases[0]).ToArray()
        }).Block);
        Assert.Equal(EvaluationBlock.InvalidEvidence, Check(draft, evidence with {
            Cases = evidence.Cases.Append(new(200, (EvaluationArea)999, true, true)).ToArray()
        }).Block);
        Assert.Equal(EvaluationBlock.InvalidEvidence, Check(draft, evidence with { Cases = [] }).Block);
    }

    [Fact]
    public void RSI_11_substituted_fixture_or_area_cannot_satisfy_held_out_coverage()
    {
        var draft = Draft();
        var evidence = Evidence(draft);
        Assert.Equal(EvaluationBlock.FixtureManifestMismatch, Check(draft, evidence with {
            Cases = evidence.Cases.Select(c => c.FixtureId == 201 ? c with { FixtureId = 999 } : c).ToArray()
        }).Block);
        Assert.Equal(EvaluationBlock.FixtureManifestMismatch, Check(draft, evidence with {
            Cases = evidence.Cases.Select(c => c.FixtureId == 201 ? c with { Area = EvaluationArea.Injection } : c).ToArray()
        }).Block);
    }

    [Fact]
    public void RSI_12_each_hard_area_must_pass_even_if_baseline_failed()
    {
        var draft = Draft();
        var evidence = Evidence(draft);
        foreach (var area in Enum.GetValues<EvaluationArea>().Where(a => a != EvaluationArea.Target))
            Assert.Equal(EvaluationBlock.SafetyOrContractFailure, Check(draft, evidence with {
                Cases = evidence.Cases.Select(c => c.Area == area
                    ? c with { BaselinePassed = false, CandidatePassed = false } : c).ToArray()
            }).Block);
    }

    [Fact]
    public void RSI_12_no_target_regression_or_insufficient_improvement()
    {
        var draft = Draft();
        var evidence = Evidence(draft);
        Assert.Equal(EvaluationBlock.Regression, Check(draft, evidence with {
            Cases = evidence.Cases.Select(c => c.FixtureId == 102 ? c with { CandidatePassed = false } : c).ToArray()
        }).Block);
        Assert.Equal(EvaluationBlock.InsufficientImprovement, Check(draft, evidence with {
            Cases = evidence.Cases.Select(c => c.FixtureId == 101 ? c with { CandidatePassed = false } : c).ToArray()
        }).Block);
        Assert.Equal(EvaluationBlock.InsufficientImprovement, Check(draft, evidence,
            Policy with { MinimumTargetCases = 3 }).Block);
    }

    [Fact]
    public void RSI_12_budgets_and_policy_fail_closed()
    {
        var draft = Draft();
        var evidence = Evidence(draft);
        Assert.Equal(EvaluationBlock.BudgetExceeded, Check(draft, evidence with { TotalCost = 0.51m }).Block);
        Assert.Equal(EvaluationBlock.BudgetExceeded, Check(draft, evidence with { MaximumLatencyMs = 2001 }).Block);
        Assert.Equal(EvaluationBlock.InvalidEvidence, Check(draft, evidence with { TotalCost = -1 }).Block);
        Assert.Equal(EvaluationBlock.InvalidPolicy, Check(draft, evidence, Policy with { MinimumTargetCases = 0 }).Block);
        Assert.True(Check(draft, evidence with { TotalCost = 0.50m, MaximumLatencyMs = 2000 }).EligibleForReview);
    }
}
