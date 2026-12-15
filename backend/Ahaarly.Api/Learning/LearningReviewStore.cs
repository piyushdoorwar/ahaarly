using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Learning;

// Only non-promoting decisions exist in this slice. Free-form report/chat
// contents never enter the learning store via the review surface.
internal enum LearningReviewAction { RequestChanges = 1, Reject }
internal enum LearningReviewReason { InsufficientEvidence = 1, Regression, UnsafeGuidance, ScopeMismatch, Duplicate, EngineeringReview, StaleVersion, ConflictingEvidence }
internal sealed class LearningReviewDecision : LearningDraftMetadata
{
    public Guid Id { get; private set; } = Guid.CreateVersion7();
    public Guid CandidateId { get; private set; }
    public Guid? EvaluationId { get; private set; }
    public string Fingerprint { get; private set; } = "";
    public int CandidateVersion { get; private set; }
    public string Actor { get; private set; } = "";
    public LearningReviewAction Action { get; private set; }
    public LearningReviewReason Reason { get; private set; }
    private LearningReviewDecision() { }
    internal LearningReviewDecision(LearningDraftRow draft, Guid? evaluationId, string actor,
        LearningReviewAction action, LearningReviewReason reason)
    {
        CandidateId = draft.Id;
        Fingerprint = draft.Fingerprint;
        CandidateVersion = draft.Version;
        EvaluationId = evaluationId;
        Actor = actor;
        Action = action;
        Reason = reason;
    }
}

internal enum LearningLifecycle
{
    Draft, Evaluating, AwaitingTrustedEvaluation, EvaluationBlocked, StaleEvidence, ChangesRequested, Rejected,
    EngineeringInvestigation, EvidenceConflict, Retired, PolicyConflict
}

internal sealed record LearningReviewItem(LearningDraftRow Candidate,
    LearningEvaluationRow? Evaluation, LearningReviewDecision? Decision,
    LearningEvidenceStatus EvidenceStatus, bool Evaluating = false,
    Guid? PredecessorId = null, Guid? SuccessorId = null, LearningEvidenceSummary Evidence = default,
    LearningConsolidation? Consolidation = null, EngineeringProbeObservation? EngineeringProbe = null)
{
    internal LearningLifecycle Lifecycle => Decision?.Action switch
    {
        LearningReviewAction.Reject when Decision?.Reason is LearningReviewReason.StaleVersion or LearningReviewReason.ConflictingEvidence => LearningLifecycle.Retired,
        LearningReviewAction.Reject => LearningLifecycle.Rejected,
        LearningReviewAction.RequestChanges => LearningLifecycle.ChangesRequested,
        _ when Evidence.HasConflict => LearningLifecycle.EvidenceConflict,
        _ when Consolidation?.BlocksEvaluation == true => LearningLifecycle.PolicyConflict,
        _ when Candidate.Trigger == LearningTrigger.SuspectedDefect => LearningLifecycle.EngineeringInvestigation,
        _ when Evaluating => LearningLifecycle.Evaluating,
        _ => EvidenceStatus switch
        {
            LearningEvidenceStatus.OfflinePass => LearningLifecycle.AwaitingTrustedEvaluation,
            LearningEvidenceStatus.OfflineBlocked => LearningLifecycle.EvaluationBlocked,
            LearningEvidenceStatus.Invalid => LearningLifecycle.StaleEvidence,
            _ => LearningLifecycle.Draft
        }
    };
}

internal sealed class LearningReviewStore(LearningDraftDb db)
{
    internal async Task<LearningReviewItem?> DetailAsync(Guid id, CancellationToken ct)
    {
        var draft = await db.Candidates.AsNoTracking().SingleOrDefaultAsync(x => x.Id == id, ct);
        if (draft is null) return null;
        var evaluation = await LatestAsync(id, ct);
        var decision = await db.ReviewDecisions.AsNoTracking().SingleOrDefaultAsync(x => x.CandidateId == id, ct);
        return await ProjectAsync(draft, evaluation, decision, ct);
    }

    internal async Task<LearningReviewItem[]> QueueAsync(int page, CancellationToken ct)
    {
        var drafts = await db.Candidates.AsNoTracking().OrderBy(x => x.Id)
            .Skip((page - 1) * 50).Take(51).ToArrayAsync(ct);
        var ids = drafts.Select(x => x.Id).ToArray();
        var decisions = await db.ReviewDecisions.AsNoTracking().Where(x => ids.Contains(x.CandidateId))
            .ToDictionaryAsync(x => x.CandidateId, ct);
        // A bounded per-draft latest query avoids loading unbounded historical case JSON.
        var items = new List<LearningReviewItem>();
        foreach (var draft in drafts)
        {
            var evaluation = await LatestAsync(draft.Id, ct);
            items.Add(await ProjectAsync(draft, evaluation, decisions.GetValueOrDefault(draft.Id), ct));
        }
        return items.ToArray();
    }

    private async Task<LearningReviewItem> ProjectAsync(LearningDraftRow draft,
        LearningEvaluationRow? evaluation, LearningReviewDecision? decision, CancellationToken ct)
    {
        var now = db.Now();
        var running = decision is null && await db.Checkpoints.AsNoTracking().AnyAsync(x =>
            x.CandidateId == draft.Id && x.State == LearningJobState.Leased && x.LeaseUntil > now, ct);
        var predecessor = await db.RevisionLinks.AsNoTracking().Where(x => x.SuccessorId == draft.Id)
            .Select(x => (Guid?)x.PredecessorId).SingleOrDefaultAsync(ct);
        var successor = await db.RevisionLinks.AsNoTracking().Where(x => x.PredecessorId == draft.Id)
            .Select(x => (Guid?)x.SuccessorId).SingleOrDefaultAsync(ct);
        return new(draft, evaluation, decision, await EvidenceStatusAsync(draft, evaluation, ct),
            running, predecessor, successor, await new LearningEvidenceStore(db).SummaryAsync(draft.Id, ct),
            await new LearningConsolidationStore(db).InspectAsync(draft, ct),
            draft.Trigger == LearningTrigger.SuspectedDefect && draft.DefectCode is not null
                ? await new EngineeringReproductionStore(db).ObserveAsync(draft, ct) : null);
    }

    internal Task<LearningEvaluationRow[]> HistoryAsync(Guid id, int page, CancellationToken ct) =>
        db.Evaluations.AsNoTracking().Where(x => x.CandidateId == id)
            .OrderByDescending(x => x.Id).Skip((page - 1) * 50).Take(51).ToArrayAsync(ct);

    private Task<LearningEvaluationRow?> LatestAsync(Guid id, CancellationToken ct) =>
        db.Evaluations.AsNoTracking().Where(x => x.CandidateId == id)
            .OrderByDescending(x => x.Id).FirstOrDefaultAsync(ct);

    private async Task<LearningEvidenceStatus> EvidenceStatusAsync(LearningDraftRow draft,
        LearningEvaluationRow? evaluation, CancellationToken ct)
    {
        if (evaluation is null) return LearningEvidenceStatus.None;
        var checkpoint = await db.Checkpoints.AsNoTracking().SingleOrDefaultAsync(
            x => x.Fingerprint == evaluation.RunKey, ct);
        return LearningEvidenceProvenance.Check(draft, evaluation, checkpoint, db.Now());
    }

    internal async Task<bool> RecordAsync(Guid id, string fingerprint, int version, Guid? evaluationId,
        string actor, LearningReviewAction action, LearningReviewReason reason, CancellationToken ct)
    {
        if (!Enum.IsDefined(action) || !Enum.IsDefined(reason) || string.IsNullOrWhiteSpace(actor) ||
            actor.Length > 254 || actor.Any(char.IsControl)) return false;
        if (reason is LearningReviewReason.StaleVersion or LearningReviewReason.ConflictingEvidence &&
            action != LearningReviewAction.Reject) return false;
        if (!await new LearningWorkerControlStore(db).FenceGovernanceAsync(ct)) return false;
        var item = await DetailAsync(id, ct);
        if (item is null || item.Decision is not null || item.Candidate.Fingerprint != fingerprint ||
            item.Candidate.Version != version || item.Evaluation?.Id != evaluationId)
        {
            db.ChangeTracker.Clear();
            return false;
        }
        db.ReviewDecisions.Add(new(item.Candidate, evaluationId, actor, action, reason));
        await LearningRecallLifecycle.MarkAsync(db, [id], ct);
        var jobs = await db.Checkpoints.Where(x => x.CandidateId == id &&
            (x.State == LearningJobState.Pending || x.State == LearningJobState.Leased)).ToListAsync(ct);
        foreach (var job in jobs) job.Halt(db.Now());
        try { await db.SaveChangesAsync(ct); return true; }
        catch (DbUpdateConcurrencyException) { db.ChangeTracker.Clear(); return false; }
        catch (DbUpdateException)
        {
            db.ChangeTracker.Clear();
            if (await db.ReviewDecisions.AsNoTracking().AnyAsync(x => x.CandidateId == id, ct) ||
                !await db.Candidates.AsNoTracking().AnyAsync(x => x.Id == id, ct)) return false;
            throw;
        }
    }
}
