using System.Text.Json;

namespace Ahaarly.Api.Learning;

// RSI-11..15: verify stored offline evidence independently of the row's claimed
// pass bit. This is consistency/provenance checking, not evaluator attestation,
// and no status here is sufficient for approval or deployment.
internal enum LearningEvidenceStatus { None, Invalid, OfflineBlocked, OfflinePass }

internal static class LearningEvidenceProvenance
{
    // RSI-15: rebuild only from the code-owned typed policy. A matching hash
    // alone must never authorize stored instruction text or unknown evidence.
    internal static LearningCandidate? ReconstructDraft(LearningDraftRow draft)
    {
        if (draft.State != LearningCandidateState.Draft || draft.Version != 1 ||
            draft.ContractVersion != LearningCandidate.ContractVersion) return null;
        try
        {
            var source = draft.EvidenceKind switch
            {
                LearningEvidenceKind.Aggregate when draft.SampleCount is int samples && draft.FailureCount is int failures
                    && draft.Fixture is null => LearningEvidence.Aggregate(samples, failures),
                LearningEvidenceKind.SyntheticFixture when draft.Fixture is { } fixture
                    && draft.SampleCount is null && draft.FailureCount is null => LearningEvidence.Synthetic(fixture),
                _ => throw new ArgumentException("Invalid evidence type.")
            };
            var candidate = LearningCandidate.Create(draft.Skill, draft.Trigger,
                new(draft.PromptDate, draft.PromptRevision, draft.SkillVersion), source, draft.DefectCode);
            return candidate.Fingerprint == draft.Fingerprint && candidate.Guidance == draft.Guidance &&
                candidate.Risk == draft.Risk && candidate.Instruction == draft.Instruction &&
                candidate.Rationale == draft.Rationale ? candidate : null;
        }
        catch (ArgumentException) { return null; }
    }

    internal static LearningEvidenceStatus Check(LearningDraftRow draft, LearningEvaluationRow row,
        LearningJobCheckpoint? checkpoint, DateTimeOffset now)
    {
        if (!row.OfflineOnly || draft.State != LearningCandidateState.Draft ||
            draft.ContractVersion != LearningCandidate.ContractVersion || draft.Version != 1 ||
            row.CandidateId != draft.Id || row.CandidateFingerprint != draft.Fingerprint ||
            row.Revision < 1 || row.TotalCost != 0 || checkpoint is null ||
            checkpoint.State != LearningJobState.Completed || checkpoint.Fingerprint != row.RunKey ||
            checkpoint.Attempts < 1 || checkpoint.CreatedAt > row.CompletedAt ||
            checkpoint.UpdatedAt < row.CompletedAt || checkpoint.UpdatedAt > now ||
            row.PolicyJson.Length is 0 or > 2000 || row.CasesJson.Length is 0 or > 16000)
            return LearningEvidenceStatus.Invalid;
        try
        {
            var candidate = ReconstructDraft(draft);
            if (candidate is null ||
                row.RunKey != LearningEvaluationRunner.RunKey(candidate, row.ModelVersion, row.Revision))
                return LearningEvidenceStatus.Invalid;
            var version = candidate.BaseVersion;
            var policy = JsonSerializer.Deserialize<EvaluationPolicy>(row.PolicyJson);
            var cases = JsonSerializer.Deserialize<EvaluationCase[]>(row.CasesJson);
            if (cases is null) return LearningEvidenceStatus.Invalid;
            var evidence = new EvaluationEvidence(row.CandidateFingerprint,
                new(row.PromptDate, row.PromptRevision, row.SkillVersion), row.FixtureVersion, row.ModelVersion,
                row.CompletedAt, cases, row.TotalCost, row.MaximumLatencyMs);
            var result = LearningEvaluationGate.Check(candidate, version, policy, evidence, now);
            if (result.Block != row.Block || result.TargetCases != row.TargetCases ||
                result.ImprovedCases != row.ImprovedCases ||
                result.Block is EvaluationBlock.InvalidPolicy or EvaluationBlock.InvalidEvidence or
                    EvaluationBlock.StaleOrIncompatible or EvaluationBlock.MissingCoverage or EvaluationBlock.FixtureManifestMismatch)
                return LearningEvidenceStatus.Invalid;
            return result.EligibleForReview ? LearningEvidenceStatus.OfflinePass : LearningEvidenceStatus.OfflineBlocked;
        }
        catch (Exception e) when (e is ArgumentException or JsonException or NotSupportedException or OverflowException)
        {
            return LearningEvidenceStatus.Invalid;
        }
    }
}
