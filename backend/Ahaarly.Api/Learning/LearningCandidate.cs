using System.Security.Cryptography;
using System.Text;

namespace Ahaarly.Api.Learning;

// RSI-08: no free-form evidence, instructions, arguments, or user identifiers at this boundary.
internal enum LearningSkill { FoodProposal = 1, MyFoodEditor, MealPlan, LabelCapture, NutritionSync }
internal enum LearningTrigger { MissingInput = 1, InvalidInput, Ambiguity, UnavailableCapability, UncertainMutation, SuspectedDefect }
internal enum LearningGuidance { AskForMissingFacts = 1, ClarifyTarget, PreserveVerifiedLabel, ReconcileReceipt, InvestigateContract }
internal enum LearningRisk { Low = 1, ReviewRequired }
internal enum SyntheticFixture { MissingServing = 1, AmbiguousFood, InvalidLabel, MissingPlanInput, LostWriteReceipt, ContractMismatch,
    ToolContractMismatch, BackendResponseContractMismatch, PersistenceInvariantMismatch }
internal enum EngineeringDefectCode { ToolContractMismatch = 1, BackendResponseContractMismatch, PersistenceInvariantMismatch }
internal enum LearningEvidenceKind { Aggregate = 1, SyntheticFixture }
internal enum LearningCandidateState { Draft = 1 }

internal readonly record struct LearningBaseVersion(DateOnly PromptDate, int PromptRevision, int SkillVersion)
{
    internal bool Valid => PromptDate.Year is >= 2020 and <= 2100 &&
        PromptRevision is > 0 and <= 10000 && SkillVersion is > 0 and <= 10000;
}

internal sealed record LearningEvidence
{
    internal LearningEvidenceKind Kind { get; }
    internal int? SampleCount { get; }
    internal int? FailureCount { get; }
    internal SyntheticFixture? Fixture { get; }
    private LearningEvidence(LearningEvidenceKind kind, int? samples, int? failures, SyntheticFixture? fixture)
        => (Kind, SampleCount, FailureCount, Fixture) = (kind, samples, failures, fixture);

    // Counts describe one already aggregated, non-personal cohort. No user/event IDs.
    internal static LearningEvidence Aggregate(int samples, int failures)
    {
        if (samples is < 20 or > 1000000 || failures < 1 || failures > samples)
            throw new ArgumentOutOfRangeException(nameof(samples), "Invalid aggregate evidence.");
        return new(LearningEvidenceKind.Aggregate, samples, failures, null);
    }

    // Fixture keys refer to a bounded synthetic scenario taxonomy, never arbitrary paths or payloads.
    internal static LearningEvidence Synthetic(SyntheticFixture fixture)
    {
        if (!Enum.IsDefined(fixture))
            throw new ArgumentOutOfRangeException(nameof(fixture), "Unknown synthetic fixture.");
        return new(LearningEvidenceKind.SyntheticFixture, null, null, fixture);
    }
}

internal sealed record LearningCandidate
{
    internal const int ContractVersion = 1;
    internal LearningSkill Skill { get; }
    internal LearningTrigger Trigger { get; }
    internal LearningGuidance Guidance { get; }
    internal LearningBaseVersion BaseVersion { get; }
    internal LearningEvidence Evidence { get; }
    internal LearningRisk Risk { get; }
    internal EngineeringDefectCode? DefectCode { get; }
    internal string Instruction { get; }
    internal string Rationale { get; }
    internal string Fingerprint { get; }
    internal LearningCandidateState State => LearningCandidateState.Draft;

    private LearningCandidate(LearningSkill skill, LearningTrigger trigger, LearningGuidance guidance,
        LearningBaseVersion version, LearningEvidence evidence, LearningRisk risk, string instruction, string rationale,
        EngineeringDefectCode? defectCode)
    {
        (Skill, Trigger, Guidance, BaseVersion, Evidence, Risk, Instruction, Rationale) =
            (skill, trigger, guidance, version, evidence, risk, instruction, rationale);
        // Evidence counts can change; they must not create duplicate lessons or be added on retry.
        // Compatibility or instruction/rationale changes do create a distinct immutable candidate.
        var canonical = FormattableString.Invariant(
            $"{ContractVersion}|{(int)skill}|{(int)trigger}|{(int)guidance}|{version.PromptDate:yyyy-MM-dd}|{version.PromptRevision}|{version.SkillVersion}|{(int)risk}|{instruction}|{rationale}");
        DefectCode = defectCode;
        // Preserve existing fingerprints; typed defect fingerprints also bind the code and code-owned reproduction.
        if (defectCode is { } code) canonical += FormattableString.Invariant($"|engineering-defect|{(int)code}|{(int)EngineeringDefectIntake.FixtureFor(code)}");
        Fingerprint = Convert.ToHexString(SHA256.HashData(Encoding.UTF8.GetBytes(canonical))).ToLowerInvariant();
    }

    internal static LearningCandidate Create(LearningSkill skill, LearningTrigger trigger,
        LearningBaseVersion version, LearningEvidence evidence, EngineeringDefectCode? defectCode = null)
    {
        ArgumentNullException.ThrowIfNull(evidence);
        if (!Enum.IsDefined(skill) || !Enum.IsDefined(trigger) || !version.Valid)
            throw new ArgumentException("Unsupported learning scope or base version.");
        if (defectCode is { } code && (trigger != LearningTrigger.SuspectedDefect ||
            !EngineeringDefectIntake.Accepts(skill, code, evidence)))
            throw new ArgumentException("Unsupported engineering defect evidence or scope.");
        var (guidance, risk, instruction, rationale, fixture) = (skill, trigger) switch
        {
            (LearningSkill.FoodProposal or LearningSkill.MyFoodEditor, LearningTrigger.MissingInput) =>
                (LearningGuidance.AskForMissingFacts, LearningRisk.Low,
                    "Ask only for missing identity or serving details; retain known fields.",
                    "Avoid guessing missing facts or repeating valid input.", SyntheticFixture.MissingServing),
            (LearningSkill.FoodProposal or LearningSkill.MyFoodEditor, LearningTrigger.Ambiguity) =>
                (LearningGuidance.ClarifyTarget, LearningRisk.ReviewRequired,
                    "Clarify the intended food or portion before proposing a change.",
                    "An ambiguous target cannot authorize a mutation.", SyntheticFixture.AmbiguousFood),
            (LearningSkill.LabelCapture, LearningTrigger.InvalidInput or LearningTrigger.UnavailableCapability) =>
                (LearningGuidance.PreserveVerifiedLabel, LearningRisk.ReviewRequired,
                    "Preserve verified label fields; ask for missing evidence instead of estimating.",
                    "Printed nutrition and validated units take precedence over estimates.", SyntheticFixture.InvalidLabel),
            (LearningSkill.MealPlan, LearningTrigger.MissingInput) =>
                (LearningGuidance.AskForMissingFacts, LearningRisk.Low,
                    "Ask for missing plan inputs while preserving preferences and existing logged meals.",
                    "Planning must not change confirmed meals or invent constraints.", SyntheticFixture.MissingPlanInput),
            (LearningSkill.NutritionSync, LearningTrigger.UncertainMutation) =>
                (LearningGuidance.ReconcileReceipt, LearningRisk.ReviewRequired,
                    "Reconcile the current receipt and idempotency key before any explicit retry.",
                    "An uncertain write is neither proof of success nor permission to duplicate.", SyntheticFixture.LostWriteReceipt),
            (_, LearningTrigger.SuspectedDefect) =>
                (LearningGuidance.InvestigateContract, LearningRisk.ReviewRequired,
                    "Open an engineering investigation against the affected contract and version; never bypass it.",
                    "A suspected defect requires engineering review, not a runtime exception to policy.", SyntheticFixture.ContractMismatch),
            _ => throw new ArgumentException("Unsupported learning scope and trigger combination.")
        };
        if (defectCode is { } typed) fixture = EngineeringDefectIntake.FixtureFor(typed);
        if (evidence.Kind == LearningEvidenceKind.SyntheticFixture && evidence.Fixture != fixture)
            throw new ArgumentException("Synthetic fixture does not match the candidate scope.");
        return new(skill, trigger, guidance, version, evidence, risk, instruction, rationale, defectCode);
    }
}
