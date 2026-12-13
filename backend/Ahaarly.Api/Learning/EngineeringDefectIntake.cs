namespace Ahaarly.Api.Learning;

// RSI-06: internal, isolated intake for already aggregated signals or operator-reviewed
// synthetic reproductions. There is no request endpoint, telemetry reader or runtime
// activation. This boundary accepts no text, arguments, identifiers or exception payloads.
internal sealed class EngineeringDefectIntake(LearningDraftStore drafts)
{
    // Engineering triage threshold only, not a statistical confidence or release gate.
    // LearningEvidence.Aggregate additionally enforces 20..1,000,000 samples.
    internal const int MinimumRepeatedFailures = 3;

    internal static SyntheticFixture FixtureFor(EngineeringDefectCode code) => code switch
    {
        EngineeringDefectCode.ToolContractMismatch => SyntheticFixture.ToolContractMismatch,
        EngineeringDefectCode.BackendResponseContractMismatch => SyntheticFixture.BackendResponseContractMismatch,
        EngineeringDefectCode.PersistenceInvariantMismatch => SyntheticFixture.PersistenceInvariantMismatch,
        _ => throw new ArgumentOutOfRangeException(nameof(code))
    };

    internal static bool Accepts(LearningSkill skill, EngineeringDefectCode code, LearningEvidence evidence)
    {
        var scoped = code switch
        {
            EngineeringDefectCode.ToolContractMismatch => skill is LearningSkill.FoodProposal or LearningSkill.MyFoodEditor
                or LearningSkill.MealPlan or LearningSkill.LabelCapture,
            EngineeringDefectCode.BackendResponseContractMismatch => skill is LearningSkill.LabelCapture or LearningSkill.MyFoodEditor,
            EngineeringDefectCode.PersistenceInvariantMismatch => skill is LearningSkill.NutritionSync or LearningSkill.MyFoodEditor,
            _ => false
        };
        return scoped && (evidence.Kind switch
        {
            LearningEvidenceKind.Aggregate => evidence.FailureCount >= MinimumRepeatedFailures,
            LearningEvidenceKind.SyntheticFixture => evidence.Fixture == FixtureFor(code),
            _ => false
        });
    }

    internal Task<LearningDraftReceipt> SubmitAggregateAsync(LearningSkill skill, EngineeringDefectCode code,
        LearningBaseVersion version, int samples, int failures, CancellationToken ct = default)
        => drafts.SubmitAsync(LearningCandidate.Create(skill, LearningTrigger.SuspectedDefect, version,
            LearningEvidence.Aggregate(samples, failures), code), ct);

    // A trusted caller is responsible for reviewing the synthetic reproduction first.
    // The fixture is a code-owned scenario key, not proof that a test actually ran.
    internal Task<LearningDraftReceipt> SubmitReviewedSyntheticAsync(LearningSkill skill, EngineeringDefectCode code,
        LearningBaseVersion version, SyntheticFixture reviewedFixture, CancellationToken ct = default)
        => drafts.SubmitAsync(LearningCandidate.Create(skill, LearningTrigger.SuspectedDefect, version,
            LearningEvidence.Synthetic(reviewedFixture), code), ct);
}
