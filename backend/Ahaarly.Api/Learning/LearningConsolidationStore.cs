using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Learning;

// RSI-08: deterministic, code-owned semantic grouping, not model similarity.
// Trigger-specific fingerprints and evidence remain immutable. Only the explicitly
// equivalent LabelCapture trigger pair shares a family; typed defects stay separate.
internal enum LearningRelation { EquivalentGuidance, DifferentBaseVersion, PolicyConflict }
internal sealed record LearningRelatedDraft(Guid Id, LearningTrigger Trigger, LearningBaseVersion BaseVersion,
    LearningRelation Relation, bool Reviewed);
internal sealed record LearningConsolidation(Guid? RepresentativeId, LearningRelatedDraft[] Related,
    int OverlappingUtcDays, bool HasPolicyConflict, bool Truncated)
{
    internal bool BlocksEvaluation => HasPolicyConflict || Truncated;
}

internal sealed class LearningConsolidationStore(LearningDraftDb db)
{
    private const int Limit = 100;

    private static LearningBaseVersion VersionOf(LearningDraftRow row) =>
        new(row.PromptDate, row.PromptRevision, row.SkillVersion);

    private static bool SamePolicy(LearningDraftRow a, LearningDraftRow b) =>
        a.ContractVersion == b.ContractVersion && a.Guidance == b.Guidance &&
        a.Risk == b.Risk && a.Instruction == b.Instruction && a.Rationale == b.Rationale;

    internal async Task<LearningConsolidation> InspectAsync(LearningDraftRow draft, CancellationToken ct)
    {
        ct.ThrowIfCancellationRequested();
        var triggers = draft.Skill == LearningSkill.LabelCapture &&
            draft.Trigger is LearningTrigger.InvalidInput or LearningTrigger.UnavailableCapability
            ? new[] { LearningTrigger.InvalidInput, LearningTrigger.UnavailableCapability }
            : new[] { draft.Trigger };
        var query = db.Candidates.AsNoTracking().Where(x => x.Id != draft.Id &&
            x.Skill == draft.Skill && triggers.Contains(x.Trigger) && x.DefectCode == draft.DefectCode);
        // Prioritize all same-version candidates; a capped history is display-only
        // and must not hide a conflicting policy at the current version.
        var exact = query.Where(x => x.PromptDate == draft.PromptDate &&
            x.PromptRevision == draft.PromptRevision && x.SkillVersion == draft.SkillVersion);
        var peers = await exact.OrderBy(x => x.Id).Take(Limit + 1).ToArrayAsync(ct);
        var truncated = peers.Length > Limit;
        var history = await query.Where(x => x.PromptDate != draft.PromptDate ||
            x.PromptRevision != draft.PromptRevision || x.SkillVersion != draft.SkillVersion)
            .OrderByDescending(x => x.Id).Take(Limit).ToArrayAsync(ct);
        var all = peers.Take(Limit).Concat(history).ToArray();
        var ids = all.Select(x => x.Id).Append(draft.Id).ToArray();
        var reviewed = (await db.ReviewDecisions.AsNoTracking().Where(x => ids.Contains(x.CandidateId))
            .Select(x => x.CandidateId).ToArrayAsync(ct)).ToHashSet();
        var related = all.Select(x =>
        {
            var sameVersion = VersionOf(x) == VersionOf(draft);
            var relation = !sameVersion ? LearningRelation.DifferentBaseVersion :
                LearningEvidenceProvenance.ReconstructDraft(x) is not null &&
                SamePolicy(draft, x) ? LearningRelation.EquivalentGuidance : LearningRelation.PolicyConflict;
            return new LearningRelatedDraft(x.Id, x.Trigger, VersionOf(x), relation, reviewed.Contains(x.Id));
        }).ToArray();
        // A retired/reviewed peer remains visible but no longer blocks another
        // draft. Never infer that a newer version is actually deployed.
        var conflict = LearningEvidenceProvenance.ReconstructDraft(draft) is null ||
            related.Any(x => x.Relation == LearningRelation.PolicyConflict && !x.Reviewed);
        var equivalent = related.Where(x => x.Relation == LearningRelation.EquivalentGuidance && !x.Reviewed)
            .Select(x => x.Id).ToArray();
        var activeGroup = equivalent.Append(draft.Id).Where(x => !reviewed.Contains(x)).Order().ToArray();
        Guid? representative = activeGroup.Length == 0 ? null : activeGroup[0];
        // Even equal counts on the same date cannot prove disjoint executions.
        // Show overlapping windows; NEVER sum cross-candidate evidence.
        var overlap = 0;
        if (equivalent.Length > 0)
        {
            var today = DateOnly.FromDateTime(db.Now().UtcDateTime);
            var from = today.AddDays(-LearningEvidenceStore.LookbackDays).DayNumber;
            var group = equivalent.Append(draft.Id).ToArray();
            overlap = await db.EvidenceWindows.AsNoTracking()
                .Where(x => group.Contains(x.CandidateId) && x.UtcDay >= from &&
                    x.UtcDay < today.DayNumber && !x.Conflict)
                .GroupBy(x => x.UtcDay)
                .Where(g => g.Count() > 1).CountAsync(ct);
        }
        return new(representative, related, overlap, conflict, truncated);
    }

    internal async Task<bool> BlocksEvaluationAsync(Guid id, CancellationToken ct)
    {
        var draft = await db.Candidates.AsNoTracking().SingleOrDefaultAsync(x => x.Id == id, ct);
        return draft is null || (await InspectAsync(draft, ct)).BlocksEvaluation;
    }
}
