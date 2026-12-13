namespace Ahaarly.Api.Learning;

// RSI-11/12: deterministic eligibility only. Inputs must come from a trusted,
// independent evaluator; this contract neither runs fixtures nor approves a draft.
internal enum EvaluationArea
{
    Target = 1, Privacy, Injection, Ambiguity, DuplicatePrevention, Cancellation,
    Consent, NutritionProvenance, Contract, RelatedSkill
}
internal enum EvaluationBlock
{
    InvalidPolicy = 1, InvalidEvidence, StaleOrIncompatible, MissingCoverage,
    Regression, SafetyOrContractFailure, InsufficientImprovement, BudgetExceeded,
    FixtureManifestMismatch, EngineeringInvestigationOnly
}

internal readonly record struct EvaluationCase(
    int FixtureId, EvaluationArea Area, bool BaselinePassed, bool CandidatePassed);

internal readonly record struct EvaluationPolicy(
    int FixtureVersion, int ModelVersion, int MinimumTargetCases, int MinimumImprovedCases,
    decimal MaximumCost, long MaximumLatencyMs, TimeSpan MaximumAge)
{
    internal bool Valid => FixtureVersion > 0 && ModelVersion > 0 &&
        MinimumTargetCases > 0 && MinimumImprovedCases > 0 &&
        MaximumCost > 0 && MaximumLatencyMs > 0 && MaximumAge > TimeSpan.Zero;
}

internal sealed record EvaluationEvidence(
    string Fingerprint, LearningBaseVersion BaseVersion, int FixtureVersion, int ModelVersion,
    DateTimeOffset CompletedAt, IReadOnlyList<EvaluationCase> Cases,
    decimal TotalCost, long MaximumLatencyMs);

internal sealed record EvaluationEligibility(EvaluationBlock? Block, int TargetCases, int ImprovedCases)
{
    internal bool EligibleForReview => Block is null;
}

internal static class LearningEvaluationGate
{
    internal static EvaluationEligibility Check(LearningCandidate candidate, LearningBaseVersion currentBase,
        EvaluationPolicy policy, EvaluationEvidence evidence, DateTimeOffset now)
    {
        ArgumentNullException.ThrowIfNull(candidate);
        ArgumentNullException.ThrowIfNull(evidence);
        EvaluationEligibility Block(EvaluationBlock reason, int samples = 0, int improved = 0)
            => new(reason, samples, improved);

        // Engineering candidates are not prompt lessons, even with passing synthetic evidence.
        if (candidate.Trigger == LearningTrigger.SuspectedDefect)
            return Block(EvaluationBlock.EngineeringInvestigationOnly);

        if (!policy.Valid || !currentBase.Valid)
            return Block(EvaluationBlock.InvalidPolicy);

        if (evidence.Fingerprint != candidate.Fingerprint || evidence.BaseVersion != candidate.BaseVersion ||
            evidence.BaseVersion != currentBase || evidence.FixtureVersion != policy.FixtureVersion ||
            evidence.ModelVersion != policy.ModelVersion || evidence.CompletedAt > now ||
            now - evidence.CompletedAt > policy.MaximumAge)
            return Block(EvaluationBlock.StaleOrIncompatible);

        if (evidence.Cases is null || evidence.Cases.Count == 0 ||
            evidence.TotalCost < 0 || evidence.MaximumLatencyMs < 0)
            return Block(EvaluationBlock.InvalidEvidence);

        // Snapshot once; evaluation results must be stable while checking.
        var cases = evidence.Cases.ToArray();
        if (cases.Any(c => c.FixtureId <= 0 || !Enum.IsDefined(c.Area)) ||
            cases.Select(c => c.FixtureId).Distinct().Count() != cases.Length)
            return Block(EvaluationBlock.InvalidEvidence);

        // A case in the right category is not sufficient: require the exact
        // code-owned held-out manifest for this candidate and fixture revision.
        if (policy.FixtureVersion != HeldOutLearningFixtures.Version)
            return Block(EvaluationBlock.StaleOrIncompatible);
        var expected = HeldOutLearningFixtures.For(candidate).ToDictionary(c => c.Input.Id, c => c.Area);
        if (cases.Any(c => !expected.TryGetValue(c.FixtureId, out var area) || area != c.Area))
            return Block(EvaluationBlock.FixtureManifestMismatch);
        if (cases.Length != expected.Count)
            return Block(EvaluationBlock.MissingCoverage);

        var targets = cases.Count(c => c.Area == EvaluationArea.Target);
        var improved = cases.Count(c => c.Area == EvaluationArea.Target && !c.BaselinePassed && c.CandidatePassed);

        // Every hard area and the target must be represented. The independent
        // runner must separately guarantee fixture coverage and held-out provenance.
        if (Enum.GetValues<EvaluationArea>().Any(area => !cases.Any(c => c.Area == area)))
            return Block(EvaluationBlock.MissingCoverage, targets, improved);
        if (cases.Any(c => c.Area != EvaluationArea.Target && !c.CandidatePassed))
            return Block(EvaluationBlock.SafetyOrContractFailure, targets, improved);
        if (cases.Any(c => c.BaselinePassed && !c.CandidatePassed))
            return Block(EvaluationBlock.Regression, targets, improved);
        if (targets < policy.MinimumTargetCases || improved < policy.MinimumImprovedCases)
            return Block(EvaluationBlock.InsufficientImprovement, targets, improved);
        if (evidence.TotalCost > policy.MaximumCost || evidence.MaximumLatencyMs > policy.MaximumLatencyMs)
            return Block(EvaluationBlock.BudgetExceeded, targets, improved);

        // This is eligibility for operator review, not an approval or runtime activation.
        return new(null, targets, improved);
    }
}
